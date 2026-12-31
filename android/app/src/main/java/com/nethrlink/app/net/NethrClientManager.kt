package com.nethrlink.app.net

import android.content.Context
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.nethrlink.app.overlay.DisplayBoundsHelper
import com.nethrlink.app.proto.NethrProto
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class ConnectionUiState(
    val connected: Boolean = false,
    val transportLabel: String = "Disconnected",
    val peerName: String = "",
    val latencyMs: Double = 0.0,
    val statusMessage: String = "Waiting for USB cable"
)

interface InputDispatchListener {
    fun onCursorState(normX: Int, normY: Int, visible: Boolean)
    fun onPointerButton(button: Int, pressed: Boolean, normX: Int, normY: Int)
    /** Canonical scroll deltas (120 = 1 notch): deltaX < 0 scrolls left (content right), deltaY > 0 scrolls up (content down). */
    fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int)
    fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int, flags: Int) {
        onPointerScroll(deltaX, deltaY, normX, normY)
    }
    fun onKeyEvent(ev: NethrProto.KeyEventPayload)
    fun onTextUtf8(text: String) {}
    fun onReleaseAll()
    fun onClipboardSync(text: String)
    fun onCursorStyle(style: NethrProto.CursorStylePayload) {}
    fun onSessionStarted() {}
    fun onSessionPeerUpdated(peerName: String) {}
    fun onSessionEnded(reason: String = "") {}
    fun onFileReceived(fileName: String, savedUriString: String, isPaste: Boolean) {}
}

internal interface PlatformBridge {
    fun deviceId(): String
    fun deviceName(): String
    fun displayMetrics(): NethrProto.DisplayMetricsPayload
    fun log(msg: String, err: Throwable? = null)
    fun openIncomingFileSink(fileName: String, mimeType: String): IncomingFileSink? = null
    fun readOutgoingFileSource(uri: Uri): OutgoingFileSource? = null
    fun recordTransferHistory(entry: FileTransferProgress) {}
}

private class AndroidPlatformBridge(private val context: Context) : PlatformBridge {
    private val cachedDeviceId: String by lazy {
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull() ?: "android-${Build.MODEL}"
    }

    override fun deviceId(): String = cachedDeviceId

    override fun deviceName(): String = "${Build.MANUFACTURER} ${Build.MODEL}"

    override fun displayMetrics(): NethrProto.DisplayMetricsPayload {
        val bounds = DisplayBoundsHelper.getRealDisplayBounds(context)
        val (naturalW, naturalH) = DisplayBoundsHelper.toNaturalDisplaySize(
            bounds.widthPx,
            bounds.heightPx,
            bounds.rotationDeg
        )
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val battery = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100)
        }.getOrNull() ?: 100

        return NethrProto.DisplayMetricsPayload(
            widthPx = naturalW,
            heightPx = naturalH,
            densityDpi = bounds.densityDpi,
            orientation = bounds.rotationDeg,
            batteryPct = battery,
            active = 1
        )
    }

    override fun log(msg: String, err: Throwable?) {
        if (err != null) Log.w("NethrClientManager", msg, err)
        else Log.i("NethrClientManager", msg)
    }

    override fun openIncomingFileSink(fileName: String, mimeType: String): IncomingFileSink? =
        FileTransferHelper.openIncomingSink(context, fileName, mimeType)

    override fun readOutgoingFileSource(uri: Uri): OutgoingFileSource? =
        FileTransferHelper.readOutgoingFileSource(context, uri)

    override fun recordTransferHistory(entry: FileTransferProgress) {
        TransferHistoryStore.record(context, entry)
    }
}

class NethrClientManager internal constructor(
    private val listener: InputDispatchListener,
    private val bridge: PlatformBridge,
    private val usbListenPort: Int = 55123
) {
    constructor(context: Context, listener: InputDispatchListener) : this(
        listener = listener,
        bridge = AndroidPlatformBridge(context.applicationContext),
        usbListenPort = 55123
    )

    companion object {
        private const val HANDSHAKE_TIMEOUT_MS = 2500
        private const val HEARTBEAT_READ_TIMEOUT_MS = 6000
        private const val IDLE_DEAD_TIMEOUT_MS = 12_000L
        private const val MAX_PREAUTH_PROBES = 12
        private const val DISPLAY_METRICS_COALESCE_MS = 60L
        private const val DISPLAY_METRICS_SETTLE_MS = 260L

        internal fun metricsGeometrySignature(m: NethrProto.DisplayMetricsPayload): String =
            "${m.widthPx}x${m.heightPx}@${m.densityDpi}:r${DisplayBoundsHelper.normalizeOrientationDegrees(m.orientation)}"
    }

    private class ClientSession(
        val generation: Long,
        val tcpSocket: Socket,
        @Volatile var peerName: String = "PC",
        @Volatile var tcpJob: Job? = null,
        @Volatile var closeReason: String? = null
    ) {
        val metricsLock = Any()
        val metricsWriteLock = Any()
        var metricsDirty = false
        var metricsForceSend = false
        var metricsDrainRunning = false
        var lastSentMetricsSig: String? = null
        @Volatile var metricsSettleJob: Job? = null
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        bridge.log("Unhandled coroutine exception", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private var usbServerJob: Job? = null
    private val stopped = AtomicBoolean(false)
    private val manualDisconnect = AtomicBoolean(false)
    private val activeAuthProbes = AtomicInteger(0)

    @Volatile
    private var usbServerSocket: ServerSocket? = null

    private val sessionLock = Any()
    private val sessionGen = AtomicLong(0L)

    @Volatile
    private var currentSession: ClientSession? = null

    private class IncomingTransfer(
        val transferId: Long,
        val fileName: String,
        val totalBytes: Long,
        val flags: Int,
        val sink: IncomingFileSink,
        val digest: MessageDigest = FileTransferHelper.newSha256(),
        var bytesReceived: Long = 0L
    )

    private class OutgoingTransfer(
        val transferId: Long,
        val fileName: String,
        val totalBytes: Long,
        val cancelled: AtomicBoolean = AtomicBoolean(false)
    )

    private val txSeq = AtomicLong(1L)
    private val nextTransferId = AtomicLong(1L)
    private val incomingTransfers = ConcurrentHashMap<Long, IncomingTransfer>()
    private val outgoingTransfers = ConcurrentHashMap<Long, OutgoingTransfer>()

    private val _uiState = MutableStateFlow(ConnectionUiState())
    val uiState: StateFlow<ConnectionUiState> = _uiState

    private val _transfers = MutableStateFlow<List<FileTransferProgress>>(emptyList())
    val transfers: StateFlow<List<FileTransferProgress>> = _transfers

    val deviceId: String
        get() = bridge.deviceId()

    fun startListeners() {
        stopped.set(false)
        manualDisconnect.set(false)
        startUsbAdbServer()
    }

    fun stopAll() {
        stopped.set(true)
        manualDisconnect.set(true)
        disconnect()
        usbServerJob?.cancel()
        usbServerJob = null
        runCatching { usbServerSocket?.close() }
        usbServerSocket = null
    }

    fun notifyDisplayMetricsChanged(force: Boolean = false) {
        val sess = currentSession ?: return
        if (sess.tcpSocket.isClosed) return
        val shouldStartDrain: Boolean
        synchronized(sess.metricsLock) {
            sess.metricsDirty = true
            if (force) sess.metricsForceSend = true
            shouldStartDrain = !sess.metricsDrainRunning
            if (shouldStartDrain) {
                sess.metricsDrainRunning = true
            }
        }
        sess.metricsSettleJob?.cancel()
        sess.metricsSettleJob = scope.launch {
            delay(DISPLAY_METRICS_SETTLE_MS)
            if (currentSession === sess && !sess.tcpSocket.isClosed) {
                runCatching {
                    val out = sess.tcpSocket.getOutputStream()
                    sendDisplayMetricsIfChanged(sess, out, force = false)
                }
            }
        }
        if (!shouldStartDrain) return
        scope.launch {
            try {
                while (currentSession === sess && !sess.tcpSocket.isClosed) {
                    val doForce: Boolean
                    synchronized(sess.metricsLock) {
                        if (!sess.metricsDirty) {
                            sess.metricsDrainRunning = false
                            return@launch
                        }
                        sess.metricsDirty = false
                        doForce = sess.metricsForceSend
                        sess.metricsForceSend = false
                    }
                    runCatching {
                        val out = sess.tcpSocket.getOutputStream()
                        sendDisplayMetricsIfChanged(sess, out, force = doForce)
                    }
                    val hasMore: Boolean
                    synchronized(sess.metricsLock) {
                        hasMore = sess.metricsDirty
                    }
                    if (hasMore) {
                        delay(DISPLAY_METRICS_COALESCE_MS)
                    }
                }
            } finally {
                synchronized(sess.metricsLock) {
                    sess.metricsDrainRunning = false
                }
            }
        }
    }

    fun sendClipboard(text: String) {
        if (text.isEmpty()) return
        val sess = currentSession ?: return
        if (sess.tcpSocket.isClosed) return
        scope.launch {
            runCatching {
                val out = sess.tcpSocket.getOutputStream()
                sendTcpPacket(
                    sess,
                    out,
                    NethrProto.MsgType.CLIPBOARD_SYNC,
                    NethrProto.serializeText(text)
                )
            }
        }
    }

    fun sendCursorStyle(style: NethrProto.CursorStylePayload) {
        val sess = currentSession ?: return
        if (sess.tcpSocket.isClosed) return
        scope.launch {
            runCatching {
                val out = sess.tcpSocket.getOutputStream()
                sendTcpPacket(
                    sess,
                    out,
                    NethrProto.MsgType.CURSOR_STYLE,
                    NethrProto.serializeCursorStyle(style)
                )
            }
        }
    }

    fun sendFileUri(uri: Uri, flags: Int = 0) {
        val sess = currentSession ?: return
        if (sess.tcpSocket.isClosed) return
        scope.launch {
            val source = bridge.readOutgoingFileSource(uri) ?: return@launch
            sendFileSourceInternal(sess, source, flags)
        }
    }

    internal fun sendFileSource(source: OutgoingFileSource, flags: Int = 0) {
        val sess = currentSession ?: return
        if (sess.tcpSocket.isClosed) return
        scope.launch {
            sendFileSourceInternal(sess, source, flags)
        }
    }

    private fun sendFileSourceInternal(sess: ClientSession, source: OutgoingFileSource, flags: Int) {
        if (source.fileSize < 0L || source.fileSize > FileTransferHelper.MAX_FILE_BYTES) {
            upsertTransfer(
                FileTransferProgress(
                    transferId = nextTransferId.getAndIncrement(),
                    fileName = source.fileName,
                    direction = TransferDirection.OUTGOING,
                    bytesTransferred = 0L,
                    totalBytes = source.fileSize.coerceAtLeast(0L),
                    failed = true,
                    message = "Blocked: exceeds 512 MiB limit"
                )
            )
            return
        }
        val safety = FileTransferHelper.classifyFile(source.fileName, source.mimeType)
        if (safety.level == FileTransferHelper.FileSafetyLevel.BLOCKED) return
        val sendingMsg = if (safety.level == FileTransferHelper.FileSafetyLevel.WARNING) {
            "Sending (${safety.reason})..."
        } else {
            "Sending..."
        }
        val chunkSize = 8192
        val tid = nextTransferId.getAndIncrement()
        val tx = OutgoingTransfer(tid, source.fileName, source.fileSize)
        outgoingTransfers[tid] = tx
        upsertTransfer(
            FileTransferProgress(
                transferId = tid,
                fileName = source.fileName,
                direction = TransferDirection.OUTGOING,
                bytesTransferred = 0L,
                totalBytes = source.fileSize,
                message = sendingMsg
            )
        )
        try {
            val out = sess.tcpSocket.getOutputStream()
            val offerBytes = NethrProto.serializeFileOffer(
                NethrProto.FileOfferPayload(
                    transferId = tid,
                    fileSize = source.fileSize,
                    chunkSize = chunkSize,
                    flags = flags,
                    fileName = source.fileName,
                    mimeType = source.mimeType
                )
            )
            if (!sendTcpPacket(sess, out, NethrProto.MsgType.FILE_OFFER, offerBytes)) {
                throw IllegalStateException("Disconnected")
            }

            val stream = source.openStream() ?: throw IllegalStateException("Cannot open file")
            val digest = FileTransferHelper.newSha256()
            val buf = ByteArray(chunkSize)
            var offset = 0L
            var lastReport = 0L
            stream.use { inp ->
                while (!tx.cancelled.get() && currentSession === sess && !sess.tcpSocket.isClosed) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                    val chunkData = if (n == buf.size) buf else buf.copyOf(n)
                    val chunkBytes = NethrProto.serializeFileChunk(
                        NethrProto.FileChunkPayload(tid, offset, chunkData)
                    )
                    if (!sendTcpPacket(sess, out, NethrProto.MsgType.FILE_CHUNK, chunkBytes)) {
                        throw IllegalStateException("Transfer interrupted")
                    }
                    offset += n
                    if (offset - lastReport >= 65536L || offset >= source.fileSize) {
                        lastReport = offset
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = tid,
                                fileName = source.fileName,
                                direction = TransferDirection.OUTGOING,
                                bytesTransferred = offset,
                                totalBytes = source.fileSize,
                                message = "Sending..."
                            )
                        )
                    }
                }
            }

            if (tx.cancelled.get()) {
                sendTcpPacket(
                    sess,
                    out,
                    NethrProto.MsgType.FILE_CANCEL,
                    NethrProto.serializeFileCancel(NethrProto.FileCancelPayload(tid, "Cancelled"))
                )
                outgoingTransfers.remove(tid)
                upsertTransfer(
                    FileTransferProgress(
                        transferId = tid,
                        fileName = source.fileName,
                        direction = TransferDirection.OUTGOING,
                        bytesTransferred = offset,
                        totalBytes = source.fileSize,
                        failed = true,
                        message = "Cancelled"
                    )
                )
                return
            }

            val completeBytes = NethrProto.serializeFileComplete(
                NethrProto.FileCompletePayload(tid, offset, digest.digest())
            )
            if (!sendTcpPacket(sess, out, NethrProto.MsgType.FILE_COMPLETE, completeBytes)) {
                throw IllegalStateException("Failed to finish transfer")
            }
        } catch (t: Throwable) {
            outgoingTransfers.remove(tid)
            upsertTransfer(
                FileTransferProgress(
                    transferId = tid,
                    fileName = source.fileName,
                    direction = TransferDirection.OUTGOING,
                    bytesTransferred = 0L,
                    totalBytes = source.fileSize,
                    failed = true,
                    message = t.message ?: "Transfer failed"
                )
            )
        }
    }

    private fun upsertTransfer(item: FileTransferProgress) {
        val enriched = if (item.peerName.isBlank()) {
            item.copy(peerName = currentSession?.peerName?.ifBlank { _uiState.value.peerName } ?: _uiState.value.peerName)
        } else {
            item
        }
        val current = _transfers.value.toMutableList()
        val idx = current.indexOfFirst { it.transferId == enriched.transferId && it.direction == enriched.direction }
        val wasTerminal = if (idx >= 0) (current[idx].completed || current[idx].failed) else false
        if (idx >= 0) current[idx] = enriched else current.add(0, enriched)
        if (current.size > 48) {
            _transfers.value = current.take(15)
        } else {
            _transfers.value = current
        }
        if ((enriched.completed || enriched.failed) && !wasTerminal) {
            runCatching { bridge.recordTransferHistory(enriched) }
        }
    }

    fun removeTransfer(transferId: Long, direction: TransferDirection) {
        _transfers.value = _transfers.value.filterNot {
            it.transferId == transferId && it.direction == direction
        }
    }

    fun disconnect() {
        manualDisconnect.set(true)
        val old: ClientSession?
        synchronized(sessionLock) {
            old = currentSession
            currentSession = null
        }
        if (old != null) {
            old.closeReason = "User requested disconnect"
            bridge.log("Session gen=${old.generation} disconnected: User requested disconnect")
        }
        closeSessionResources(old, clearSharedTransfers = true)
        notifyDisconnectedUi("User requested disconnect")
    }

    /** Immediately tears down any active wired session when the USB data cable is unplugged. */
    fun handleUsbCableUnplugged() {
        val old: ClientSession?
        synchronized(sessionLock) {
            old = currentSession
            currentSession = null
        }
        if (old != null) {
            old.closeReason = "USB data cable unplugged"
            bridge.log("Session gen=${old.generation} disconnected: USB data cable unplugged")
        }
        closeSessionResources(old, clearSharedTransfers = true)
        if (old != null || _uiState.value.connected) {
            notifyDisconnectedUi("USB cable unplugged — waiting for ADB")
        }
    }

    /** Exposed for unit tests to bind an ephemeral port (0) and inspect the actual bound port. */
    internal fun activeUsbPort(): Int = usbServerSocket?.localPort ?: -1

    private fun startUsbAdbServer() {
        if (usbServerJob?.isActive == true) return
        usbServerJob = scope.launch {
            while (isActive) {
                var srv: ServerSocket? = null
                try {
                    srv = ServerSocket()
                    srv.reuseAddress = true
                    srv.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), usbListenPort))
                    usbServerSocket = srv
                    bridge.log("USB ADB listener bound on 127.0.0.1:${srv.localPort}")
                    while (isActive && !srv.isClosed) {
                        val client = try {
                            srv.accept()
                        } catch (e: Throwable) {
                            if (!isActive || srv.isClosed) break
                            bridge.log("USB accept error: ${e.message}")
                            continue
                        }
                        if (activeAuthProbes.incrementAndGet() > MAX_PREAUTH_PROBES) {
                            activeAuthProbes.decrementAndGet()
                            bridge.log("Rejected connection on 127.0.0.1:${srv.localPort} from ${client.remoteSocketAddress}: too many pending probes")
                            runCatching { client.close() }
                            continue
                        }
                        scope.launch {
                            var authSlotReleased = false
                            fun releaseAuthSlot() {
                                if (!authSlotReleased) {
                                    authSlotReleased = true
                                    activeAuthProbes.decrementAndGet()
                                }
                            }
                            try {
                                authenticateAndServeTcpClient(client) { releaseAuthSlot() }
                            } finally {
                                releaseAuthSlot()
                            }
                        }
                    }
                } catch (e: Throwable) {
                    if (isActive) {
                        bridge.log("USB server bind/loop error: ${e.message}")
                    }
                } finally {
                    runCatching { srv?.close() }
                    if (usbServerSocket === srv) {
                        usbServerSocket = null
                    }
                }
                if (isActive) {
                    delay(500L)
                }
            }
        }
    }

    private fun installNewSession(
        tcpSocket: Socket,
        existingTcpJob: Job?
    ): ClientSession? {
        if (stopped.get()) return null
        val session = ClientSession(
            generation = sessionGen.incrementAndGet(),
            tcpSocket = tcpSocket,
            tcpJob = existingTcpJob
        )
        val old: ClientSession?
        synchronized(sessionLock) {
            if (stopped.get()) return null
            old = currentSession
            currentSession = session
        }
        if (old != null) {
            old.closeReason = "Replaced by new USB session gen=${session.generation}"
            bridge.log("Session gen=${old.generation} replaced by new authenticated session gen=${session.generation}")
        }
        closeSessionResources(old, clearSharedTransfers = true)
        return session
    }

    private fun closeSessionResources(session: ClientSession?, clearSharedTransfers: Boolean) {
        if (session == null) return
        runCatching { session.metricsSettleJob?.cancel() }
        session.metricsSettleJob = null
        runCatching { session.tcpJob?.cancel() }
        runCatching { session.tcpSocket.close() }
        if (clearSharedTransfers) {
            for ((_, inc) in incomingTransfers) {
                runCatching { inc.sink.abort() }
            }
            incomingTransfers.clear()
            for ((_, tx) in outgoingTransfers) {
                tx.cancelled.set(true)
            }
            outgoingTransfers.clear()
        }
    }

    private fun cleanupSessionIfCurrent(session: ClientSession, disconnectReason: String): Boolean {
        var wasCurrent = false
        synchronized(sessionLock) {
            if (currentSession === session) {
                currentSession = null
                wasCurrent = true
            }
        }
        closeSessionResources(session, clearSharedTransfers = wasCurrent)
        if (wasCurrent) {
            notifyDisconnectedUi(disconnectReason)
        }
        return wasCurrent
    }

    private fun notifyDisconnectedUi(statusMessage: String = "Waiting for USB cable") {
        runCatching { listener.onReleaseAll() }
        runCatching { listener.onCursorState(0, 0, false) }
        runCatching { listener.onSessionEnded(statusMessage) }
        _uiState.value = ConnectionUiState(
            connected = false,
            transportLabel = "Disconnected",
            statusMessage = statusMessage
        )
    }

    private suspend fun authenticateAndServeTcpClient(
        sock: Socket,
        onAuthCompleted: () -> Unit
    ) {
        val remoteDesc = runCatching { sock.remoteSocketAddress?.toString() }.getOrNull() ?: "local-peer"
        runCatching {
            sock.tcpNoDelay = true
            sock.keepAlive = true
            sock.soTimeout = HANDSHAKE_TIMEOUT_MS
        }

        val acc = ByteArray(32768)
        var accLen = 0
        var offset = 0
        var peerName = "PC (USB ADB)"
        var handshakeRejectReason: String? = null

        try {
            val inp = sock.getInputStream()
            var authenticated = false
            while (!stopped.get() && !sock.isClosed && !authenticated) {
                if (accLen >= acc.size) {
                    handshakeRejectReason = "Handshake buffer overflow before HELLO"
                    break
                }
                val n = try {
                    inp.read(acc, accLen, acc.size - accLen)
                } catch (_: SocketTimeoutException) {
                    handshakeRejectReason = "Handshake timeout before HELLO (${HANDSHAKE_TIMEOUT_MS}ms)"
                    break
                } catch (se: SocketException) {
                    handshakeRejectReason = se.message ?: "Socket reset during handshake"
                    break
                }
                if (n <= 0) {
                    handshakeRejectReason = "Peer closed socket before HELLO (EOF)"
                    break
                }
                accLen += n
                val (pkt, consumed) = NethrProto.tryDecode(acc, 0, accLen)
                if (consumed < 0) {
                    handshakeRejectReason = "Protocol framing error before HELLO"
                    break
                }
                if (consumed == 0 || pkt == null) {
                    if (accLen >= 4096) {
                        handshakeRejectReason = "Oversized pre-HELLO frame ($accLen bytes)"
                        break
                    }
                    continue
                }
                if (pkt.header.msgType != NethrProto.MsgType.HELLO) {
                    handshakeRejectReason = "Expected HELLO packet, got msgType=0x${pkt.header.msgType.toString(16)}"
                    break
                }
                val hello = NethrProto.deserializeHello(pkt.payload)
                if (hello == null) {
                    handshakeRejectReason = "Malformed HELLO payload"
                    break
                }
                if (hello.deviceName.isNotEmpty()) {
                    peerName = hello.deviceName
                }
                offset = consumed
                authenticated = true
            }

            if (!authenticated || stopped.get() || sock.isClosed) {
                bridge.log(
                    "Rejected unauthenticated connection on 127.0.0.1:$usbListenPort from $remoteDesc: " +
                        (handshakeRejectReason ?: "stopped")
                )
                runCatching { sock.close() }
                return
            }

            onAuthCompleted()
            runCatching { sock.soTimeout = HEARTBEAT_READ_TIMEOUT_MS }

            val session = installNewSession(sock, currentCoroutineContext()[Job])
            if (session == null) {
                runCatching { sock.close() }
                return
            }
            handleTcpSession(session, peerName, acc, offset, accLen)
        } catch (t: Throwable) {
            bridge.log(
                "Rejected unauthenticated connection on 127.0.0.1:$usbListenPort from $remoteDesc: ${t.message}"
            )
            runCatching { sock.close() }
        }
    }

    private fun handleTcpSession(
        session: ClientSession,
        initialPeerName: String,
        acc: ByteArray,
        initialOffset: Int,
        initialAccLen: Int
    ) {
        val sock = session.tcpSocket
        var disconnectReason = "Session ended"
        try {
            if (currentSession !== session || sock.isClosed) {
                disconnectReason = session.closeReason ?: "Closed before session start"
                return
            }

            val out = sock.getOutputStream()
            val inp = sock.getInputStream()

            var peerName = initialPeerName
            session.peerName = peerName
            bridge.log("Session gen=${session.generation} started with peer='$peerName'")

            val helloBytes = NethrProto.serializeHello(
                NethrProto.HelloPayload(
                    capabilities = 0x1F,
                    deviceId = deviceId,
                    deviceName = bridge.deviceName()
                )
            )
            if (!sendTcpPacket(session, out, NethrProto.MsgType.HELLO_ACK, helloBytes)) {
                disconnectReason = "Failed to send HELLO_ACK"
                return
            }

            if (currentSession === session) {
                manualDisconnect.set(false)
                runCatching { listener.onSessionStarted() }
                runCatching { listener.onSessionPeerUpdated(peerName) }
                _uiState.value = ConnectionUiState(
                    connected = true,
                    transportLabel = "USB ADB",
                    peerName = peerName,
                    statusMessage = "Connected over USB"
                )
                if (!sendDisplayMetrics(session, out)) {
                    disconnectReason = "Failed to send DISPLAY_METRICS"
                    return
                }
            }

            var accLen = initialAccLen
            var offset = initialOffset
            if (offset > 0) {
                System.arraycopy(acc, offset, acc, 0, accLen - offset)
                accLen -= offset
            }

            var lastRxMonoMs = System.nanoTime() / 1_000_000L

            while (currentSession === session && !sock.isClosed) {
                var off = 0
                while (off < accLen && currentSession === session) {
                    val (pkt, consumed) = NethrProto.tryDecode(acc, off, accLen - off)
                    if (consumed < 0) {
                        throw IllegalStateException("Protocol framing error")
                    }
                    if (consumed == 0 || pkt == null) break
                    off += consumed

                    when (pkt.header.msgType) {
                        NethrProto.MsgType.HELLO -> {
                            NethrProto.deserializeHello(pkt.payload)?.let { h ->
                                if (h.deviceName.isNotEmpty()) {
                                    peerName = h.deviceName
                                    session.peerName = peerName
                                    if (currentSession === session) {
                                        _uiState.value = _uiState.value.copy(peerName = peerName)
                                        runCatching { listener.onSessionPeerUpdated(peerName) }
                                    }
                                }
                            }
                        }
                        NethrProto.MsgType.DISCONNECT -> {
                            disconnectReason = "Desktop closed session (Disconnect packet)"
                            return
                        }
                        else -> dispatchIncoming(session, pkt.header.msgType, pkt.payload, out)
                    }
                }
                if (off > 0) {
                    System.arraycopy(acc, off, acc, 0, accLen - off)
                    accLen -= off
                }
                if (currentSession !== session || sock.isClosed) {
                    disconnectReason = session.closeReason ?: "Closed locally"
                    break
                }

                val n = try {
                    inp.read(acc, accLen, acc.size - accLen)
                } catch (_: SocketTimeoutException) {
                    val nowMs = System.nanoTime() / 1_000_000L
                    val idleMs = nowMs - lastRxMonoMs
                    if (idleMs >= IDLE_DEAD_TIMEOUT_MS) {
                        disconnectReason = "Idle heartbeat timeout (${IDLE_DEAD_TIMEOUT_MS}ms without RX)"
                        break
                    }
                    val probeOk = sendTcpPacket(
                        session,
                        out,
                        NethrProto.MsgType.HEARTBEAT,
                        NethrProto.serializeHeartbeat(System.nanoTime() / 1000L)
                    )
                    if (!probeOk) {
                        disconnectReason = "Keepalive heartbeat write failed"
                        break
                    }
                    continue
                }
                if (n <= 0) {
                    disconnectReason = "Desktop closed USB socket (EOF / ADB forward dropped)"
                    break
                }
                lastRxMonoMs = System.nanoTime() / 1_000_000L
                accLen += n
            }
        } catch (t: Throwable) {
            disconnectReason = session.closeReason
                ?: if (manualDisconnect.get()) {
                    "User requested disconnect"
                } else if (t is SocketException && (currentSession !== session || sock.isClosed)) {
                    "Replaced by newer session or closed locally"
                } else {
                    t.message ?: t::class.java.simpleName
                }
        } finally {
            bridge.log("Session gen=${session.generation} closed: $disconnectReason")
            cleanupSessionIfCurrent(session, disconnectReason)
        }
    }

    private fun dispatchIncoming(
        session: ClientSession,
        msgType: Int,
        payload: ByteArray,
        tcpOut: OutputStream
    ) {
        if (currentSession !== session) return
        when (msgType) {
            NethrProto.MsgType.POINTER_MOVE -> {
                NethrProto.deserializePointerMove(payload)?.let {
                    runCatching { listener.onCursorState(it.normX, it.normY, it.visible != 0) }
                }
            }
            NethrProto.MsgType.POINTER_BUTTON -> {
                NethrProto.deserializePointerButton(payload)?.let {
                    runCatching { listener.onPointerButton(it.button, it.pressed, it.normX, it.normY) }
                }
            }
            NethrProto.MsgType.POINTER_SCROLL -> {
                NethrProto.deserializePointerScroll(payload)?.let {
                    runCatching { listener.onPointerScroll(it.deltaX, it.deltaY, it.normX, it.normY, it.flags) }
                }
            }
            NethrProto.MsgType.KEY_EVENT -> {
                NethrProto.deserializeKeyEvent(payload)?.let { ev ->
                    if (ev.keyCode in 1..0xFFFF) {
                        runCatching { listener.onKeyEvent(ev) }
                    }
                }
            }
            NethrProto.MsgType.TEXT_UTF8 -> {
                NethrProto.deserializeText(payload)?.let { txt ->
                    if (txt.isNotEmpty()) {
                        runCatching { listener.onTextUtf8(txt) }
                    }
                }
            }
            NethrProto.MsgType.RELEASE_ALL -> {
                runCatching { listener.onReleaseAll() }
                runCatching { listener.onCursorState(0, 0, false) }
            }
            NethrProto.MsgType.CLIPBOARD_SYNC -> {
                NethrProto.deserializeText(payload)?.let {
                    runCatching { listener.onClipboardSync(it) }
                }
            }
            NethrProto.MsgType.CURSOR_STYLE -> {
                NethrProto.deserializeCursorStyle(payload)?.let {
                    runCatching { listener.onCursorStyle(it) }
                }
            }
            NethrProto.MsgType.FILE_OFFER -> {
                NethrProto.deserializeFileOffer(payload)?.let { offer ->
                    if (offer.fileSize < 0L || offer.fileSize > FileTransferHelper.MAX_FILE_BYTES) {
                        val errMsg = if (offer.fileSize > FileTransferHelper.MAX_FILE_BYTES) {
                            "Rejected: exceeds 512 MiB limit"
                        } else {
                            "Invalid file size"
                        }
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = offer.transferId,
                                fileName = FileTransferHelper.sanitizeFileName(offer.fileName),
                                direction = TransferDirection.INCOMING,
                                bytesTransferred = 0L,
                                totalBytes = offer.fileSize.coerceAtLeast(0L),
                                failed = true,
                                message = errMsg
                            )
                        )
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    offer.transferId,
                                    NethrProto.FileAckStatus.ERROR,
                                    0L,
                                    errMsg
                                )
                            )
                        )
                        return
                    }
                    val safety = FileTransferHelper.classifyFile(
                        FileTransferHelper.sanitizeFileName(offer.fileName),
                        offer.mimeType
                    )
                    if (safety.level == FileTransferHelper.FileSafetyLevel.BLOCKED) {
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    offer.transferId,
                                    NethrProto.FileAckStatus.ERROR,
                                    0L,
                                    safety.reason
                                )
                            )
                        )
                        return
                    }
                    incomingTransfers.remove(offer.transferId)?.let { prev ->
                        runCatching { prev.sink.abort() }
                    }
                    val sink = bridge.openIncomingFileSink(offer.fileName, offer.mimeType)
                    if (sink == null) {
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    offer.transferId,
                                    NethrProto.FileAckStatus.ERROR,
                                    0L,
                                    "Cannot create file in Downloads/NethrLink"
                                )
                            )
                        )
                    } else {
                        val inc = IncomingTransfer(
                            transferId = offer.transferId,
                            fileName = FileTransferHelper.sanitizeFileName(offer.fileName),
                            totalBytes = offer.fileSize,
                            flags = offer.flags,
                            sink = sink
                        )
                        incomingTransfers[offer.transferId] = inc
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = inc.transferId,
                                fileName = inc.fileName,
                                direction = TransferDirection.INCOMING,
                                bytesTransferred = 0L,
                                totalBytes = inc.totalBytes,
                                message = "Receiving..."
                            )
                        )
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    offer.transferId,
                                    NethrProto.FileAckStatus.ACCEPTED,
                                    0L,
                                    "Accepted"
                                )
                            )
                        )
                    }
                }
            }
            NethrProto.MsgType.FILE_CHUNK -> {
                NethrProto.deserializeFileChunk(payload)?.let { chunk ->
                    val inc = incomingTransfers[chunk.transferId] ?: return
                    val chunkSize = chunk.data.size.toLong()
                    if (chunk.offset != inc.bytesReceived || chunkSize > inc.totalBytes - inc.bytesReceived) {
                        incomingTransfers.remove(chunk.transferId)
                        runCatching { inc.sink.abort() }
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = inc.transferId,
                                fileName = inc.fileName,
                                direction = TransferDirection.INCOMING,
                                bytesTransferred = inc.bytesReceived,
                                totalBytes = inc.totalBytes,
                                failed = true,
                                message = "Invalid file chunk bounds"
                            )
                        )
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    chunk.transferId,
                                    NethrProto.FileAckStatus.ERROR,
                                    inc.bytesReceived,
                                    "Invalid file chunk bounds"
                                )
                            )
                        )
                        return
                    }
                    runCatching {
                        inc.sink.write(chunk.data, chunk.data.size)
                        inc.digest.update(chunk.data)
                        inc.bytesReceived += chunk.data.size
                        if ((inc.bytesReceived % 65536L) < chunk.data.size || inc.bytesReceived >= inc.totalBytes) {
                            upsertTransfer(
                                FileTransferProgress(
                                    transferId = inc.transferId,
                                    fileName = inc.fileName,
                                    direction = TransferDirection.INCOMING,
                                    bytesTransferred = inc.bytesReceived,
                                    totalBytes = inc.totalBytes,
                                    message = "Receiving..."
                                )
                            )
                        }
                    }.onFailure { err ->
                        incomingTransfers.remove(chunk.transferId)
                        runCatching { inc.sink.abort() }
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    chunk.transferId,
                                    NethrProto.FileAckStatus.ERROR,
                                    inc.bytesReceived,
                                    err.message ?: "Write error"
                                )
                            )
                        )
                    }
                }
            }
            NethrProto.MsgType.FILE_COMPLETE -> {
                NethrProto.deserializeFileComplete(payload)?.let { comp ->
                    val inc = incomingTransfers.remove(comp.transferId) ?: return
                    val actualHash = inc.digest.digest()
                    val hashOk = comp.sha256.size == 32 && actualHash.contentEquals(comp.sha256)
                    val sizeOk = inc.bytesReceived == comp.totalBytes
                    if (hashOk && sizeOk) {
                        val savedUri = runCatching { inc.sink.commit() }.getOrDefault("")
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = inc.transferId,
                                fileName = inc.fileName,
                                direction = TransferDirection.INCOMING,
                                bytesTransferred = inc.bytesReceived,
                                totalBytes = inc.totalBytes,
                                completed = true,
                                message = "Saved to Downloads/NethrLink",
                                savedUriString = savedUri
                            )
                        )
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    inc.transferId,
                                    NethrProto.FileAckStatus.COMPLETED,
                                    inc.bytesReceived,
                                    "Saved to Downloads/NethrLink"
                                )
                            )
                        )
                        runCatching {
                            listener.onFileReceived(inc.fileName, savedUri, (inc.flags and 0x01) != 0)
                        }
                    } else {
                        runCatching { inc.sink.abort() }
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = inc.transferId,
                                fileName = inc.fileName,
                                direction = TransferDirection.INCOMING,
                                bytesTransferred = inc.bytesReceived,
                                totalBytes = inc.totalBytes,
                                failed = true,
                                message = "Checksum mismatch"
                            )
                        )
                        sendTcpPacket(
                            session,
                            tcpOut,
                            NethrProto.MsgType.FILE_ACK,
                            NethrProto.serializeFileAck(
                                NethrProto.FileAckPayload(
                                    inc.transferId,
                                    NethrProto.FileAckStatus.ERROR,
                                    inc.bytesReceived,
                                    "Checksum mismatch"
                                )
                            )
                        )
                    }
                }
            }
            NethrProto.MsgType.FILE_ACK -> {
                NethrProto.deserializeFileAck(payload)?.let { ack ->
                    val tx = outgoingTransfers[ack.transferId] ?: return
                    val done = ack.status == NethrProto.FileAckStatus.COMPLETED
                    val fail = ack.status == NethrProto.FileAckStatus.ERROR || ack.status == NethrProto.FileAckStatus.CANCELLED
                    if (done || fail) {
                        outgoingTransfers.remove(ack.transferId)
                        if (fail) tx.cancelled.set(true)
                    }
                    upsertTransfer(
                        FileTransferProgress(
                            transferId = tx.transferId,
                            fileName = tx.fileName,
                            direction = TransferDirection.OUTGOING,
                            bytesTransferred = if (done) tx.totalBytes else ack.bytesReceived,
                            totalBytes = tx.totalBytes,
                            completed = done,
                            failed = fail,
                            message = ack.message.ifEmpty { if (done) "Sent to PC" else "Sending..." }
                        )
                    )
                }
            }
            NethrProto.MsgType.FILE_CANCEL -> {
                NethrProto.deserializeFileCancel(payload)?.let { fc ->
                    incomingTransfers.remove(fc.transferId)?.let { inc ->
                        runCatching { inc.sink.abort() }
                        upsertTransfer(
                            FileTransferProgress(
                                transferId = inc.transferId,
                                fileName = inc.fileName,
                                direction = TransferDirection.INCOMING,
                                bytesTransferred = inc.bytesReceived,
                                totalBytes = inc.totalBytes,
                                failed = true,
                                message = fc.reason.ifEmpty { "Cancelled" }
                            )
                        )
                    }
                    outgoingTransfers.remove(fc.transferId)?.cancelled?.set(true)
                }
            }
            NethrProto.MsgType.HEARTBEAT -> {
                NethrProto.deserializeHeartbeat(payload)?.let { ts ->
                    sendTcpPacket(session, tcpOut, NethrProto.MsgType.HEARTBEAT_ACK, NethrProto.serializeHeartbeat(ts))
                }
            }
            NethrProto.MsgType.HEARTBEAT_ACK -> {
                // Keepalive ACK acknowledged; lastRxMonoMs was refreshed upon read.
            }
        }
    }

    private fun sendTcpPacket(
        session: ClientSession,
        out: OutputStream,
        msgType: Int,
        payload: ByteArray
    ): Boolean {
        return try {
            synchronized(out) {
                if (currentSession !== session || session.tcpSocket.isClosed) return false
                val seq = txSeq.getAndIncrement()
                val wire = NethrProto.encodePacket(msgType, seq, System.nanoTime() / 1000L, payload, 0)
                out.write(wire)
                out.flush()
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun sendDisplayMetrics(session: ClientSession, out: OutputStream): Boolean =
        sendDisplayMetricsIfChanged(session, out, force = true)

    private fun sendDisplayMetricsIfChanged(
        session: ClientSession,
        out: OutputStream,
        force: Boolean
    ): Boolean {
        synchronized(session.metricsWriteLock) {
            if (currentSession !== session || session.tcpSocket.isClosed) return false
            val raw = bridge.displayMetrics()
            val normalizedOri = DisplayBoundsHelper.normalizeOrientationDegrees(raw.orientation)
            val metrics = if (normalizedOri == raw.orientation) raw else raw.copy(orientation = normalizedOri)
            val sig = metricsGeometrySignature(metrics)
            if (!force && sig == session.lastSentMetricsSig) {
                return true
            }
            val ok = sendTcpPacket(
                session,
                out,
                NethrProto.MsgType.DISPLAY_METRICS,
                NethrProto.serializeDisplayMetrics(metrics)
            )
            if (ok) {
                session.lastSentMetricsSig = sig
            }
            return ok
        }
    }
}
