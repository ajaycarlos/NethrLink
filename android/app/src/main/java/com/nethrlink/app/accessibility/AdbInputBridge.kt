package com.nethrlink.app.accessibility

import com.nethrlink.app.proto.NethrProto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Optional companion bridge for privileged ADB / Wireless Debugging input injection.
 * When a user runs the ADB helper daemon (`adb shell ...`) listening on 127.0.0.1:55129,
 * low-level InputManager / `KeyEvent` commands execute outside standard Accessibility limits.
 */
object AdbInputBridge {
    private const val BRIDGE_PORT = 55129
    private const val PROBE_TTL_MS = 2500L

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "NethrAdbBridge").apply { isDaemon = true }
    }

    private val bridgeActive = AtomicBoolean(false)
    private val lastProbeMs = AtomicLong(0L)
    private val probeInFlight = AtomicBoolean(false)
    private val sessionEpoch = AtomicLong(1L)

    private var persistentSocket: Socket? = null
    private var persistentWriter: PrintWriter? = null

    fun resetSession() {
        sessionEpoch.incrementAndGet()
    }

    fun refreshAvailabilityAsync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastProbeMs.get() < PROBE_TTL_MS) return
        if (!probeInFlight.compareAndSet(false, true)) return
        executor.execute {
            try {
                lastProbeMs.set(System.currentTimeMillis())
                val ok = probeSync()
                bridgeActive.set(ok)
                if (!ok) closePersistent()
            } finally {
                probeInFlight.set(false)
            }
        }
    }

    fun isBridgeActiveCached(): Boolean {
        refreshAvailabilityAsync(force = false)
        return bridgeActive.get()
    }

    suspend fun isBridgeAvailable(): Boolean = withContext(Dispatchers.IO) {
        val ok = probeSync()
        bridgeActive.set(ok)
        lastProbeMs.set(System.currentTimeMillis())
        ok
    }

    suspend fun sendCommand(cmd: String): Boolean = withContext(Dispatchers.IO) {
        sendLineSync(cmd)
    }

    /**
     * Dispatches a native Android KeyEvent command over the ADB shell bridge if active.
     * Returns true if queued for bridge delivery (with [onFallback] invoked if delivery fails);
     * returns false immediately when no bridge daemon is active so Accessibility handles it inline.
     */
    fun dispatchKeyEvent(ev: NethrProto.KeyEventPayload, onFallback: () -> Unit): Boolean {
        if (ev.keyCode <= 0) return false
        if (!isBridgeActiveCached()) return false
        val androidKeyCode = KeyShortcutMapper.toAndroidKeyCode(ev.keyCode)
        if (androidKeyCode == 0) return false
        val metaState = KeyShortcutMapper.toAndroidMetaState(ev.modifiers)
        val action = if (ev.pressed) "DOWN" else "UP"
        val cmd = "KEY $action $androidKeyCode $metaState"
        val epoch = sessionEpoch.get()
        executor.execute {
            if (epoch != sessionEpoch.get()) return@execute
            if (!sendLineSync(cmd)) {
                bridgeActive.set(false)
                if (epoch == sessionEpoch.get()) {
                    onFallback()
                }
            }
        }
        return true
    }

    private fun probeSync(): Boolean {
        if (persistentSocket?.let { !it.isClosed && it.isConnected } == true) {
            return true
        }
        return try {
            Socket().use { s ->
                s.tcpNoDelay = true
                s.connect(InetSocketAddress("127.0.0.1", BRIDGE_PORT), 80)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun sendLineSync(cmd: String): Boolean {
        return try {
            val writer = ensureWriter() ?: return false
            writer.println(cmd)
            if (writer.checkError()) {
                closePersistent()
                false
            } else {
                true
            }
        } catch (_: Exception) {
            closePersistent()
            false
        }
    }

    private fun ensureWriter(): PrintWriter? {
        persistentWriter?.let { w ->
            val s = persistentSocket
            if (s != null && !s.isClosed && s.isConnected) return w
        }
        closePersistent()
        return try {
            val s = Socket().apply {
                tcpNoDelay = true
                connect(InetSocketAddress("127.0.0.1", BRIDGE_PORT), 120)
            }
            val pw = PrintWriter(s.getOutputStream(), true)
            persistentSocket = s
            persistentWriter = pw
            pw
        } catch (_: Exception) {
            closePersistent()
            null
        }
    }

    private fun closePersistent() {
        runCatching { persistentWriter?.close() }
        runCatching { persistentSocket?.close() }
        persistentWriter = null
        persistentSocket = null
    }
}
