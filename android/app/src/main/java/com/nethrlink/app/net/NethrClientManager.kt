package com.nethrlink.app.net

import android.content.Context
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.nethrlink.app.crypto.NethrCrypto
import com.nethrlink.app.overlay.DisplayBoundsHelper
import com.nethrlink.app.proto.NethrProto
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class DiscoveredHost(
    val hostName: String,
    val ip: String,
    val tcpPort: Int,
    val udpPort: Int,
    val lastSeenMs: Long
)

data class ConnectionUiState(
    val connected: Boolean = false,
    val transportLabel: String = "Disconnected",
    val peerName: String = "",
    val latencyMs: Double = 0.0,
    val statusMessage: String = "Waiting for PC link (USB or Wi-Fi)"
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
    fun onSessionStarted() {}
    fun onFileReceived(fileName: String, savedUriString: String, isPaste: Boolean) {}
}

internal interface PlatformBridge {
    fun deviceId(): String
    fun deviceName(): String
    fun displayMetrics(): NethrProto.DisplayMetricsPayload
    fun log(msg: String, err: Throwable? = null)
    fun setWifiLockEnabled(enabled: Boolean) {}
    fun openIncomingFileSink(fileName: String, mimeType: String): IncomingFileSink? = null
    fun readOutgoingFileSource(uri: Uri): OutgoingFileSource? = null
}

private class AndroidPlatformBridge(private val context: Context) : PlatformBridge {
    private val cachedDeviceId: String by lazy {
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull() ?: "android-${Build.MODEL}"
    }

    private val wifiLock: WifiManager.WifiLock? by lazy {
        runCatching {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wm?.createWifiLock(mode, "NethrLink:WifiPortal")?.apply {
                setReferenceCounted(false)
            }
        }.getOrNull()
    }

    override fun setWifiLockEnabled(enabled: Boolean) {
        runCatching {
            val lock = wifiLock ?: return@runCatching
            if (enabled) {
                if (!lock.isHeld) lock.acquire()
            } else {
                if (lock.isHeld) lock.release()
            }
        }
    }

    override fun deviceId(): String = cachedDeviceId

    override fun deviceName(): String = "${Build.MANUFACTURER} ${Build.MODEL}"

    override fun displayMetrics(): NethrProto.DisplayMetricsPayload {
        val bounds = DisplayBoundsHelper.getRealDisplayBounds(context)
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val battery = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100)
        }.getOrNull() ?: 100

        return NethrProto.DisplayMetricsPayload(
            widthPx = bounds.widthPx,
            heightPx = bounds.heightPx,
            densityDpi = bounds.densityDpi,
            orientation = 0,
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
}

class NethrClientManager internal constructor(
    private val listener: InputDispatchListener,
    private val bridge: PlatformBridge,
    private val usbListenPort: Int = 55123,
    private val enableDiscovery: Boolean = true
) {
    constructor(context: Context, listener: InputDispatchListener) : this(
        listener = listener,
        bridge = AndroidPlatformBridge(context.applicationContext),
        usbListenPort = 55123,
        enableDiscovery = true
    )

    private class ClientSession(
        val generation: Long,
        val tcpSocket: Socket,
        val udpSocket: DatagramSocket,
        val isUsb: Boolean = false,
        @Volatile var peerHost: String = "",
        @Volatile var peerUdpPort: Int = 55124,
        @Volatile var tcpJob: Job? = null,
        @Volatile var udpJob: Job? = null,
        @Volatile var sessionKey: ByteArray? = null,
        @Volatile var encryptionActive: Boolean = false,
        @Volatile var lastUdpSeq: Long = -1L,
        @Volatile var lastReleaseAllAtMs: Long = 0L,
        @Volatile var udpMoveSuppressedAfterRelease: Boolean = false,
        @Volatile var lastPointerTcpTsUs: Long = 0L
    )

    private data class WifiTarget(
        val hostIp: String,
        val tcpPort: Int,
        val pin: String
    )

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        bridge.log("Unhandled coroutine exception", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private var usbServerJob: Job? = null
    private var discoveryJob: Job? = null
    private var pendingConnectJob: Job? = null
    private var reconnectJob: Job? = null
    private val manualDisconnect = AtomicBoolean(false)

    @Volatile
    private var lastWifiTarget: WifiTarget? = null

    @Volatile
    private var usbServerSocket: ServerSocket? = null

    @Volatile
    private var discoverySocket: DatagramSocket? = null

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

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts

    private val _transfers = MutableStateFlow<List<FileTransferProgress>>(emptyList())
    val transfers: StateFlow<List<FileTransferProgress>> = _transfers

    val deviceId: String
        get() = bridge.deviceId()

    fun startListeners() {
        startUsbAdbServer()
        if (enableDiscovery) {
            startLanDiscoveryListener()
        }
    }

    fun stopAll() {
        manualDisconnect.set(true)
        lastWifiTarget = null
        synchronized(sessionLock) {
            reconnectJob?.cancel()
            reconnectJob = null
            pendingConnectJob?.cancel()
            pendingConnectJob = null
        }
        disconnect()
        usbServerJob?.cancel()
        usbServerJob = null
        discoveryJob?.cancel()
        discoveryJob = null
        runCatching { usbServerSocket?.close() }
        usbServerSocket = null
        runCatching { discoverySocket?.close() }
        discoverySocket = null
        bridge.setWifiLockEnabled(false)
    }

    fun notifyDisplayMetricsChanged() {
        val sess = currentSession ?: return
        if (sess.tcpSocket.isClosed) return
        scope.launch {
            runCatching {
                val out = sess.tcpSocket.getOutputStream()
                sendDisplayMetrics(sess, out)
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
                message = "Sending..."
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
        val current = _transfers.value.toMutableList()
        val idx = current.indexOfFirst { it.transferId == item.transferId && it.direction == item.direction }
        if (idx >= 0) current[idx] = item else current.add(0, item)
        if (current.size > 15) {
            _transfers.value = current.take(15)
        } else {
            _transfers.value = current
        }
    }

    fun disconnect() {
        manualDisconnect.set(true)
        lastWifiTarget = null
        val old: ClientSession?
        synchronized(sessionLock) {
            reconnectJob?.cancel()
            reconnectJob = null
            pendingConnectJob?.cancel()
            pendingConnectJob = null
            old = currentSession
            currentSession = null
        }
        closeSessionResources(old)
        bridge.setWifiLockEnabled(false)
        notifyDisconnectedUi()
    }

    fun connectWifi(hostIp: String, tcpPort: Int, pin: String) {
        manualDisconnect.set(false)
        synchronized(sessionLock) {
            reconnectJob?.cancel()
            reconnectJob = null
        }
        connectWifiInternal(hostIp, tcpPort, pin, isReconnect = false)
    }

    private fun connectWifiInternal(hostIp: String, tcpPort: Int, pin: String, isReconnect: Boolean) {
        val prevConnect: Job?
        val old: ClientSession?
        synchronized(sessionLock) {
            prevConnect = pendingConnectJob
            old = currentSession
            currentSession = null
        }
        prevConnect?.cancel()
        closeSessionResources(old)
        notifyDisconnectedUi(
            if (isReconnect) "Reconnecting to $hostIp:$tcpPort..." else "Connecting to $hostIp:$tcpPort..."
        )

        val job = scope.launch {
            var sock: Socket? = null
            try {
                sock = Socket()
                sock.tcpNoDelay = true
                sock.keepAlive = true
                sock.connect(InetSocketAddress(hostIp, tcpPort), 5000)
                sock.soTimeout = 6500
                if (!isActive) {
                    runCatching { sock.close() }
                    return@launch
                }
                val session = installNewSession(sock, coroutineContext[Job], isUsb = false, peerHost = hostIp)
                if (session == null) {
                    runCatching { sock.close() }
                    return@launch
                }
                bridge.setWifiLockEnabled(true)
                handleTcpSession(session, isUsb = false, pin = pin, peerHost = hostIp)
            } catch (e: Throwable) {
                runCatching { sock?.close() }
                if (isActive && !manualDisconnect.get()) {
                    val userMsg = formatWifiConnectError(hostIp, tcpPort, e)
                    bridge.log(userMsg, e)
                    _uiState.value = ConnectionUiState(
                        connected = false,
                        transportLabel = "Disconnected",
                        statusMessage = userMsg
                    )
                }
            }
        }
        synchronized(sessionLock) {
            pendingConnectJob = job
        }
    }

    private fun scheduleWifiAutoReconnect(target: WifiTarget) {
        if (manualDisconnect.get()) return
        synchronized(sessionLock) {
            if (reconnectJob?.isActive == true) return
            reconnectJob = scope.launch {
                val delays = longArrayOf(1000L, 2000L, 4000L, 6000L, 8000L)
                for ((idx, waitMs) in delays.withIndex()) {
                    if (!isActive || manualDisconnect.get() || currentSession != null) return@launch
                    _uiState.value = ConnectionUiState(
                        connected = false,
                        transportLabel = "Reconnecting",
                        statusMessage = "Wi-Fi link interrupted — reconnecting (${idx + 1}/${delays.size})..."
                    )
                    delay(waitMs)
                    if (!isActive || manualDisconnect.get() || currentSession != null) return@launch
                    var sock: Socket? = null
                    try {
                        sock = Socket()
                        sock.tcpNoDelay = true
                        sock.keepAlive = true
                        sock.connect(InetSocketAddress(target.hostIp, target.tcpPort), 4000)
                        sock.soTimeout = 6500
                        if (!isActive || manualDisconnect.get()) {
                            runCatching { sock.close() }
                            return@launch
                        }
                        val session = installNewSession(
                            sock,
                            coroutineContext[Job],
                            isUsb = false,
                            peerHost = target.hostIp
                        )
                        if (session == null) {
                            runCatching { sock.close() }
                            continue
                        }
                        bridge.setWifiLockEnabled(true)
                        handleTcpSession(session, isUsb = false, pin = target.pin, peerHost = target.hostIp)
                        return@launch
                    } catch (e: Throwable) {
                        runCatching { sock?.close() }
                        bridge.log("Wi-Fi reconnect attempt ${idx + 1} failed: ${e.message}")
                    }
                }
                if (isActive && !manualDisconnect.get() && currentSession == null) {
                    notifyDisconnectedUi("Wi-Fi connection lost — tap Scan QR or Connect to retry")
                }
            }
        }
    }

    internal companion object {
        fun parseDiscoveryBeacon(payload: String, senderAddress: String?, nowMs: Long = System.currentTimeMillis()): DiscoveredHost? {
            val parts = payload.trim().split("|")
            if (parts.size < 6 || parts[0] != "NETHRLINK_DISCOVER") return null
            val hostName = parts[2].ifBlank { "NethrLink PC" }
            val rawIp = parts[3].trim()
            val resolvedIp = if (rawIp.isEmpty() || rawIp == "127.0.0.1" || rawIp == "0.0.0.0") {
                senderAddress?.trim().orEmpty()
            } else {
                rawIp
            }
            if (resolvedIp.isEmpty()) return null
            val tcpP = parts[4].trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 55123
            val udpP = parts[5].trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 55124
            return DiscoveredHost(hostName, resolvedIp, tcpP, udpP, nowMs)
        }

        fun formatWifiConnectError(hostIp: String, tcpPort: Int, e: Throwable): String = when (e) {
            is SocketTimeoutException ->
                "Wi-Fi connect timed out to $hostIp:$tcpPort — check desktop firewall (allow TCP $tcpPort in UFW/Windows Firewall), verify same Wi-Fi, or disable router AP isolation."
            is ConnectException ->
                "Wi-Fi connection refused at $hostIp:$tcpPort — ensure NethrLink Desktop is running and listening on TCP $tcpPort."
            is UnknownHostException, is IllegalArgumentException ->
                "Wi-Fi connect failed: invalid host '$hostIp' or port $tcpPort."
            else ->
                "Wi-Fi connect failed ($hostIp:$tcpPort): ${e.message ?: e::class.java.simpleName}"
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
                        runCatching {
                            client.tcpNoDelay = true
                            client.keepAlive = true
                            client.soTimeout = 6500
                        }
                        val session = installNewSession(client, null, isUsb = true, peerHost = "127.0.0.1")
                        if (session == null) {
                            runCatching { client.close() }
                            continue
                        }
                        session.tcpJob = scope.launch {
                            handleTcpSession(session, isUsb = true, pin = "", peerHost = "127.0.0.1")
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

    private fun startLanDiscoveryListener() {
        if (discoveryJob?.isActive == true) return
        discoveryJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(55125))
                }
                discoverySocket = sock
                val buf = ByteArray(1024)
                val map = LinkedHashMap<String, DiscoveredHost>()
                while (isActive && !sock.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                    val now = System.currentTimeMillis()
                    val host = parseDiscoveryBeacon(text, pkt.address?.hostAddress, now)
                    if (host != null) {
                        map[host.ip] = host
                        map.entries.removeIf { now - it.value.lastSeenMs > 8000 }
                        _discoveredHosts.value = map.values.sortedByDescending { it.lastSeenMs }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { sock?.close() }
                if (discoverySocket === sock) {
                    discoverySocket = null
                }
            }
        }
    }

    private fun installNewSession(
        tcpSocket: Socket,
        existingTcpJob: Job?,
        isUsb: Boolean = false,
        peerHost: String = ""
    ): ClientSession? {
        val udpSock = try {
            DatagramSocket()
        } catch (e: Throwable) {
            bridge.log("Failed to allocate UDP socket: ${e.message}", e)
            return null
        }
        val session = ClientSession(
            generation = sessionGen.incrementAndGet(),
            tcpSocket = tcpSocket,
            udpSocket = udpSock,
            isUsb = isUsb,
            peerHost = peerHost,
            tcpJob = existingTcpJob
        )
        val old: ClientSession?
        synchronized(sessionLock) {
            old = currentSession
            currentSession = session
        }
        closeSessionResources(old)
        return session
    }

    private fun closeSessionResources(session: ClientSession?) {
        if (session == null) return
        runCatching { session.udpJob?.cancel() }
        runCatching { session.tcpJob?.cancel() }
        runCatching { session.tcpSocket.close() }
        runCatching { session.udpSocket.close() }
        session.encryptionActive = false
        session.sessionKey = null
        for ((_, inc) in incomingTransfers) {
            runCatching { inc.sink.abort() }
        }
        incomingTransfers.clear()
        for ((_, tx) in outgoingTransfers) {
            tx.cancelled.set(true)
        }
        outgoingTransfers.clear()
    }

    private fun cleanupSessionIfCurrent(session: ClientSession): Boolean {
        var wasCurrent = false
        synchronized(sessionLock) {
            if (currentSession === session) {
                currentSession = null
                wasCurrent = true
            }
        }
        closeSessionResources(session)
        if (wasCurrent) {
            if (!session.isUsb) {
                bridge.setWifiLockEnabled(false)
            }
            notifyDisconnectedUi()
        }
        return wasCurrent
    }

    private fun notifyDisconnectedUi(statusMessage: String = "Waiting for PC link (USB or Wi-Fi)") {
        runCatching { listener.onReleaseAll() }
        runCatching { listener.onCursorState(0, 0, false) }
        _uiState.value = ConnectionUiState(
            connected = false,
            transportLabel = "Disconnected",
            statusMessage = statusMessage
        )
    }

    private fun handleTcpSession(session: ClientSession, isUsb: Boolean, pin: String, peerHost: String) {
        val sock = session.tcpSocket
        val udpSock = session.udpSocket
        var pairCompleted = false
        var suppressReconnect = false
        try {
            if (currentSession !== session || sock.isClosed) return

            val localUdpPort = udpSock.localPort
            val out = sock.getOutputStream()
            val inp = sock.getInputStream()

            var peerName = if (isUsb) "PC (USB ADB)" else peerHost
            var peerUdpPort = 55124
            session.peerHost = peerHost
            session.peerUdpPort = peerUdpPort

            val helloBytes = NethrProto.serializeHello(
                NethrProto.HelloPayload(
                    udpPort = localUdpPort,
                    capabilities = 0x1F,
                    deviceId = deviceId,
                    deviceName = bridge.deviceName()
                )
            )
            if (!sendTcpPacket(session, out, NethrProto.MsgType.HELLO_ACK, helloBytes)) {
                return
            }

            if (isUsb && currentSession === session) {
                pairCompleted = true
                runCatching { listener.onSessionStarted() }
                _uiState.value = ConnectionUiState(
                    connected = true,
                    transportLabel = "USB ADB",
                    peerName = peerName,
                    statusMessage = "Connected over USB"
                )
                if (!sendDisplayMetrics(session, out)) {
                    return
                }
            }

            session.udpJob = scope.launch {
                val uBuf = ByteArray(2048)
                while (isActive && currentSession === session && !udpSock.isClosed) {
                    try {
                        val dp = DatagramPacket(uBuf, uBuf.size)
                        udpSock.receive(dp)
                        if (currentSession !== session) break
                        val (pkt, consumed) = NethrProto.tryDecode(dp.data, 0, dp.length)
                        if (pkt != null && consumed > 0) {
                            if (pkt.header.msgType == NethrProto.MsgType.HEARTBEAT) {
                                val plain = decryptPayloadIfNeeded(session, pkt) ?: continue
                                NethrProto.deserializeHeartbeat(plain)?.let { ts ->
                                    sendUdpHeartbeatAck(session, ts)
                                }
                                continue
                            }
                            val seq = pkt.header.seq
                            if (seq <= session.lastUdpSeq) continue
                            session.lastUdpSeq = seq
                            val plain = decryptPayloadIfNeeded(session, pkt) ?: continue
                            dispatchIncoming(session, pkt.header.msgType, plain, out, fromUdp = true, headerTimestampUs = pkt.header.timestampUs)
                        }
                    } catch (e: Throwable) {
                        if (!isActive || currentSession !== session || udpSock.isClosed) {
                            break
                        }
                        delay(25L)
                    }
                }
            }

            val acc = ByteArray(32768)
            var accLen = 0
            while (currentSession === session && !sock.isClosed) {
                val n = try {
                    inp.read(acc, accLen, acc.size - accLen)
                } catch (_: SocketTimeoutException) {
                    bridge.log("TCP heartbeat timeout on gen=${session.generation}")
                    break
                }
                if (n <= 0) break
                accLen += n

                var offset = 0
                while (offset < accLen && currentSession === session) {
                    val (pkt, consumed) = NethrProto.tryDecode(acc, offset, accLen - offset)
                    if (consumed < 0) {
                        throw IllegalStateException("Protocol framing error")
                    }
                    if (consumed == 0 || pkt == null) break
                    offset += consumed

                    val plain = decryptPayloadIfNeeded(session, pkt) ?: continue
                    when (pkt.header.msgType) {
                        NethrProto.MsgType.HELLO -> {
                            NethrProto.deserializeHello(plain)?.let { h ->
                                if (h.deviceName.isNotEmpty()) peerName = h.deviceName
                                if (h.udpPort > 0) {
                                    peerUdpPort = h.udpPort
                                    session.peerUdpPort = h.udpPort
                                }
                            }
                        }
                        NethrProto.MsgType.PAIR_CHALLENGE -> {
                            val nonce = NethrProto.deserializePairChallenge(plain)
                            if (nonce != null && !isUsb) {
                                val proof = NethrCrypto.computePairingProof(pin, nonce, deviceId)
                                val resp = NethrProto.serializePairResponse(deviceId, proof)
                                if (!sendTcpPacket(session, out, NethrProto.MsgType.PAIR_RESPONSE, resp)) {
                                    return
                                }
                                session.sessionKey = NethrCrypto.hkdfSha256(
                                    nonce,
                                    pin.toByteArray(StandardCharsets.UTF_8),
                                    "nethrlink-session-v1".toByteArray(StandardCharsets.UTF_8)
                                )
                            }
                        }
                        NethrProto.MsgType.PAIR_OK -> {
                            session.encryptionActive = true
                            pairCompleted = true
                            lastWifiTarget = WifiTarget(peerHost, sock.port, pin)
                            if (currentSession === session) {
                                runCatching { listener.onSessionStarted() }
                                _uiState.value = ConnectionUiState(
                                    connected = true,
                                    transportLabel = "Wi-Fi Encrypted",
                                    peerName = peerName,
                                    statusMessage = "Connected to $peerName"
                                )
                            }
                            if (!sendDisplayMetrics(session, out)) {
                                return
                            }
                            sendUdpHeartbeatAck(session, 0L)
                            scope.launch {
                                delay(150L)
                                if (currentSession === session && !udpSock.isClosed) {
                                    sendUdpHeartbeatAck(session, 0L)
                                }
                            }
                        }
                        NethrProto.MsgType.PAIR_FAIL -> {
                            suppressReconnect = true
                            lastWifiTarget = null
                            if (currentSession === session) {
                                _uiState.value = ConnectionUiState(
                                    connected = false,
                                    transportLabel = "Disconnected",
                                    statusMessage = "Invalid 6-digit PIN"
                                )
                            }
                            return
                        }
                        NethrProto.MsgType.DISCONNECT -> {
                            suppressReconnect = true
                            lastWifiTarget = null
                            return
                        }
                        else -> dispatchIncoming(session, pkt.header.msgType, plain, out, fromUdp = false, headerTimestampUs = pkt.header.timestampUs)
                    }
                }
                if (offset > 0) {
                    System.arraycopy(acc, offset, acc, 0, accLen - offset)
                    accLen -= offset
                }
            }
        } catch (t: Throwable) {
            bridge.log("Session gen=${session.generation} closed: ${t.message}")
        } finally {
            val wasCurrent = cleanupSessionIfCurrent(session)
            val target = lastWifiTarget
            if (wasCurrent && !isUsb && pairCompleted && !suppressReconnect && !manualDisconnect.get() && target != null) {
                scheduleWifiAutoReconnect(target)
            }
        }
    }

    private fun decryptPayloadIfNeeded(session: ClientSession, pkt: NethrProto.Packet): ByteArray? {
        val isEnc = (pkt.header.flags and NethrProto.FLAG_ENCRYPTED) != 0
        if (!isEnc || !session.encryptionActive) return pkt.payload
        val key = session.sessionKey ?: return null
        val isUdp = (pkt.header.flags and NethrProto.FLAG_UDP_FRAME) != 0
        val nonce = ByteArray(12)
        val seq = pkt.header.seq
        if (isUdp) {
            nonce[0] = 0x55
            nonce[1] = ((seq ushr 16) and 0xFF).toByte()
            nonce[2] = ((seq ushr 8) and 0xFF).toByte()
            nonce[3] = (seq and 0xFF).toByte()
        } else {
            nonce[0] = ((seq ushr 24) and 0xFF).toByte()
            nonce[1] = ((seq ushr 16) and 0xFF).toByte()
            nonce[2] = ((seq ushr 8) and 0xFF).toByte()
            nonce[3] = (seq and 0xFF).toByte()
        }
        val aad = byteArrayOf(pkt.header.msgType.toByte(), pkt.header.version.toByte())
        return NethrCrypto.aeadDecrypt(key, nonce, aad, pkt.payload)
    }

    private fun dispatchIncoming(
        session: ClientSession,
        msgType: Int,
        payload: ByteArray,
        tcpOut: OutputStream,
        fromUdp: Boolean = false,
        headerTimestampUs: Long = 0L
    ) {
        if (currentSession !== session) return
        when (msgType) {
            NethrProto.MsgType.POINTER_MOVE -> {
                if (fromUdp) {
                    if (session.udpMoveSuppressedAfterRelease &&
                        ((System.nanoTime() / 1_000_000L) - session.lastReleaseAllAtMs) < 40L
                    ) {
                        return
                    }
                    if (headerTimestampUs > 0L && session.lastPointerTcpTsUs > 0L &&
                        headerTimestampUs < session.lastPointerTcpTsUs
                    ) {
                        return
                    }
                } else {
                    session.udpMoveSuppressedAfterRelease = false
                    if (headerTimestampUs > session.lastPointerTcpTsUs) {
                        session.lastPointerTcpTsUs = headerTimestampUs
                    }
                }
                NethrProto.deserializePointerMove(payload)?.let {
                    runCatching { listener.onCursorState(it.normX, it.normY, it.visible != 0) }
                }
            }
            NethrProto.MsgType.POINTER_BUTTON -> {
                if (!fromUdp && headerTimestampUs > session.lastPointerTcpTsUs) {
                    session.lastPointerTcpTsUs = headerTimestampUs
                }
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
                session.lastReleaseAllAtMs = System.nanoTime() / 1_000_000L
                session.udpMoveSuppressedAfterRelease = true
                runCatching { listener.onReleaseAll() }
                runCatching { listener.onCursorState(0, 0, false) }
            }
            NethrProto.MsgType.CLIPBOARD_SYNC -> {
                NethrProto.deserializeText(payload)?.let {
                    runCatching { listener.onClipboardSync(it) }
                }
            }
            NethrProto.MsgType.FILE_OFFER -> {
                NethrProto.deserializeFileOffer(payload)?.let { offer ->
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
                    if (!session.isUsb && session.peerUdpPort > 0) {
                        sendUdpHeartbeatAck(session, ts)
                    }
                }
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
                var finalPayload = payload
                var flags = 0
                val key = session.sessionKey
                if (session.encryptionActive && key != null) {
                    val nonce = ByteArray(12)
                    nonce[0] = ((seq ushr 24) and 0xFF).toByte()
                    nonce[1] = ((seq ushr 16) and 0xFF).toByte()
                    nonce[2] = ((seq ushr 8) and 0xFF).toByte()
                    nonce[3] = (seq and 0xFF).toByte()
                    val aad = byteArrayOf(msgType.toByte(), NethrProto.VERSION.toByte())
                    finalPayload = NethrCrypto.aeadEncrypt(key, nonce, aad, payload)
                    flags = flags or NethrProto.FLAG_ENCRYPTED
                }
                val wire = NethrProto.encodePacket(msgType, seq, System.nanoTime() / 1000L, finalPayload, flags)
                out.write(wire)
                out.flush()
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun sendUdpHeartbeatAck(session: ClientSession, tsUs: Long) {
        if (session.peerHost.isEmpty() || session.peerUdpPort <= 0 || session.udpSocket.isClosed) return
        val hb = NethrProto.encodePacket(
            NethrProto.MsgType.HEARTBEAT_ACK,
            txSeq.getAndIncrement(),
            System.nanoTime() / 1000L,
            NethrProto.serializeHeartbeat(tsUs),
            NethrProto.FLAG_UDP_FRAME
        )
        runCatching {
            session.udpSocket.send(
                DatagramPacket(hb, hb.size, InetAddress.getByName(session.peerHost), session.peerUdpPort)
            )
        }
    }

    private fun sendDisplayMetrics(session: ClientSession, out: OutputStream): Boolean {
        val metrics = bridge.displayMetrics()
        return sendTcpPacket(
            session,
            out,
            NethrProto.MsgType.DISPLAY_METRICS,
            NethrProto.serializeDisplayMetrics(metrics)
        )
    }
}
