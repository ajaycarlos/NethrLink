package com.nethrlink.app.net

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.nethrlink.app.crypto.NethrCrypto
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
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
    fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int)
    fun onKeyEvent(ev: NethrProto.KeyEventPayload)
    fun onReleaseAll()
    fun onClipboardSync(text: String)
}

internal interface PlatformBridge {
    fun deviceId(): String
    fun deviceName(): String
    fun displayMetrics(): NethrProto.DisplayMetricsPayload
    fun log(msg: String, err: Throwable? = null)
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
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        var width = 1080
        var height = 2400
        var dpi = context.resources.displayMetrics.densityDpi.takeIf { it > 0 } ?: 320
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.currentWindowMetrics.bounds
            if (bounds.width() > 0) width = bounds.width()
            if (bounds.height() > 0) height = bounds.height()
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(dm)
            if (dm.widthPixels > 0) width = dm.widthPixels
            if (dm.heightPixels > 0) height = dm.heightPixels
            if (dm.densityDpi > 0) dpi = dm.densityDpi
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val battery = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100)
        }.getOrNull() ?: 100

        return NethrProto.DisplayMetricsPayload(
            widthPx = width,
            heightPx = height,
            densityDpi = dpi,
            orientation = 0,
            batteryPct = battery,
            active = 1
        )
    }

    override fun log(msg: String, err: Throwable?) {
        if (err != null) Log.w("NethrClientManager", msg, err)
        else Log.i("NethrClientManager", msg)
    }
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
        @Volatile var tcpJob: Job? = null,
        @Volatile var udpJob: Job? = null,
        @Volatile var sessionKey: ByteArray? = null,
        @Volatile var encryptionActive: Boolean = false
    )

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        bridge.log("Unhandled coroutine exception", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private var usbServerJob: Job? = null
    private var discoveryJob: Job? = null
    private var pendingConnectJob: Job? = null

    @Volatile
    private var usbServerSocket: ServerSocket? = null

    @Volatile
    private var discoverySocket: DatagramSocket? = null

    private val sessionLock = Any()
    private val sessionGen = AtomicLong(0L)

    @Volatile
    private var currentSession: ClientSession? = null

    private val txSeq = AtomicLong(1L)

    private val _uiState = MutableStateFlow(ConnectionUiState())
    val uiState: StateFlow<ConnectionUiState> = _uiState

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts

    val deviceId: String
        get() = bridge.deviceId()

    fun startListeners() {
        startUsbAdbServer()
        if (enableDiscovery) {
            startLanDiscoveryListener()
        }
    }

    fun stopAll() {
        synchronized(sessionLock) {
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

    fun disconnect() {
        val old: ClientSession?
        synchronized(sessionLock) {
            pendingConnectJob?.cancel()
            pendingConnectJob = null
            old = currentSession
            currentSession = null
        }
        closeSessionResources(old)
        notifyDisconnectedUi()
    }

    fun connectWifi(hostIp: String, tcpPort: Int, pin: String) {
        val prevConnect: Job?
        val old: ClientSession?
        synchronized(sessionLock) {
            prevConnect = pendingConnectJob
            old = currentSession
            currentSession = null
        }
        prevConnect?.cancel()
        closeSessionResources(old)
        notifyDisconnectedUi("Connecting to $hostIp:$tcpPort...")

        val job = scope.launch {
            var sock: Socket? = null
            try {
                sock = Socket()
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(hostIp, tcpPort), 5000)
                if (!isActive) {
                    runCatching { sock.close() }
                    return@launch
                }
                val session = installNewSession(sock, coroutineContext[Job])
                if (session == null) {
                    runCatching { sock.close() }
                    return@launch
                }
                handleTcpSession(session, isUsb = false, pin = pin, peerHost = hostIp)
            } catch (e: Throwable) {
                runCatching { sock?.close() }
                if (isActive) {
                    bridge.log("Wi-Fi connect failed: ${e.message}", e)
                    _uiState.value = ConnectionUiState(
                        connected = false,
                        transportLabel = "Disconnected",
                        statusMessage = "Wi-Fi connect failed: ${e.message ?: "error"}"
                    )
                }
            }
        }
        synchronized(sessionLock) {
            pendingConnectJob = job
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
                        runCatching { client.tcpNoDelay = true }
                        val session = installNewSession(client, null)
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
                sock = DatagramSocket(55125)
                sock.broadcast = true
                discoverySocket = sock
                val buf = ByteArray(1024)
                val map = LinkedHashMap<String, DiscoveredHost>()
                while (isActive && !sock.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    sock.receive(pkt)
                    val text = String(pkt.data, 0, pkt.length, StandardCharsets.UTF_8)
                    val parts = text.split("|")
                    if (parts.size >= 6 && parts[0] == "NETHRLINK_DISCOVER") {
                        val hostName = parts[2]
                        val ip = parts[3]
                        val tcpP = parts[4].toIntOrNull() ?: 55123
                        val udpP = parts[5].toIntOrNull() ?: 55124
                        map[ip] = DiscoveredHost(hostName, ip, tcpP, udpP, System.currentTimeMillis())
                        val now = System.currentTimeMillis()
                        map.entries.removeIf { now - it.value.lastSeenMs > 8000 }
                        _discoveredHosts.value = map.values.toList()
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

    private fun installNewSession(tcpSocket: Socket, existingTcpJob: Job?): ClientSession? {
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
    }

    private fun cleanupSessionIfCurrent(session: ClientSession) {
        var wasCurrent = false
        synchronized(sessionLock) {
            if (currentSession === session) {
                currentSession = null
                wasCurrent = true
            }
        }
        closeSessionResources(session)
        if (wasCurrent) {
            notifyDisconnectedUi()
        }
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
        try {
            if (currentSession !== session || sock.isClosed) return

            val localUdpPort = udpSock.localPort
            val out = sock.getOutputStream()
            val inp = sock.getInputStream()

            var peerName = if (isUsb) "PC (USB ADB)" else peerHost
            var peerUdpPort = 55124

            val helloBytes = NethrProto.serializeHello(
                NethrProto.HelloPayload(
                    udpPort = localUdpPort,
                    capabilities = 0x0F,
                    deviceId = deviceId,
                    deviceName = bridge.deviceName()
                )
            )
            if (!sendTcpPacket(session, out, NethrProto.MsgType.HELLO_ACK, helloBytes)) {
                return
            }

            if (isUsb && currentSession === session) {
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
                            val plain = decryptPayloadIfNeeded(session, pkt) ?: continue
                            dispatchIncoming(session, pkt.header.msgType, plain, out)
                        }
                    } catch (_: Throwable) {
                        break
                    }
                }
            }

            val acc = ByteArray(32768)
            var accLen = 0
            while (currentSession === session && !sock.isClosed) {
                val n = inp.read(acc, accLen, acc.size - accLen)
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
                                if (h.udpPort > 0) peerUdpPort = h.udpPort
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
                            if (currentSession === session) {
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
                            val hb = NethrProto.encodePacket(
                                NethrProto.MsgType.HEARTBEAT_ACK,
                                txSeq.getAndIncrement(),
                                System.nanoTime() / 1000L,
                                NethrProto.serializeHeartbeat(0L),
                                NethrProto.FLAG_UDP_FRAME
                            )
                            runCatching {
                                udpSock.send(DatagramPacket(hb, hb.size, InetAddress.getByName(peerHost), peerUdpPort))
                            }
                        }
                        NethrProto.MsgType.PAIR_FAIL -> {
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
                            return
                        }
                        else -> dispatchIncoming(session, pkt.header.msgType, plain, out)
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
            cleanupSessionIfCurrent(session)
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
                    runCatching { listener.onPointerScroll(it.deltaX, it.deltaY, it.normX, it.normY) }
                }
            }
            NethrProto.MsgType.KEY_EVENT -> {
                NethrProto.deserializeKeyEvent(payload)?.let {
                    runCatching { listener.onKeyEvent(it) }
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
            NethrProto.MsgType.HEARTBEAT -> {
                NethrProto.deserializeHeartbeat(payload)?.let { ts ->
                    sendTcpPacket(session, tcpOut, NethrProto.MsgType.HEARTBEAT_ACK, NethrProto.serializeHeartbeat(ts))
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
