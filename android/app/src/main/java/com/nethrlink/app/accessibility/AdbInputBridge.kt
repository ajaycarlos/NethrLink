package com.nethrlink.app.accessibility

import android.util.Log
import com.nethrlink.app.proto.NethrProto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Optional companion bridge for privileged ADB / Wireless Debugging input injection.
 * When a user runs the ADB helper daemon (`adb shell ...`) listening on 127.0.0.1:55129,
 * low-level InputManager / `KeyEvent` commands execute outside standard Accessibility limits.
 */
object AdbInputBridge {
    private const val TAG = "AdbInputBridge"
    private const val BRIDGE_PORT = 55129
    private const val PROBE_TTL_MS = 2500L

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "NethrAdbBridge").apply { isDaemon = true }
    }

    private val bridgeActive = AtomicBoolean(false)
    private val pointerInjectionSupported = AtomicBoolean(false)
    private val lastProbeMs = AtomicLong(0L)
    private val probeInFlight = AtomicBoolean(false)
    private val sessionEpoch = AtomicLong(1L)
    private val verticalScrollEpoch = AtomicLong(1L)
    @Volatile private var lastVerticalScrollSign = 0
    private val socketLock = Any()

    private var persistentSocket: Socket? = null
    private var persistentWriter: PrintWriter? = null

    fun resetSession() {
        sessionEpoch.incrementAndGet()
        verticalScrollEpoch.incrementAndGet()
        lastVerticalScrollSign = 0
        lastProbeMs.set(0L)
        pointerInjectionSupported.set(false)
        closePersistent()
    }

    fun clearVerticalScrollBacklog() {
        verticalScrollEpoch.incrementAndGet()
        lastVerticalScrollSign = 0
    }

    internal fun currentVerticalScrollEpoch(): Long = verticalScrollEpoch.get()

    fun refreshAvailabilityAsync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastProbeMs.get() < PROBE_TTL_MS) return
        if (!probeInFlight.compareAndSet(false, true)) return
        executor.execute {
            try {
                lastProbeMs.set(System.currentTimeMillis())
                val ok = probeSync()
                bridgeActive.set(ok)
                if (!ok) {
                    pointerInjectionSupported.set(false)
                    closePersistent()
                }
            } finally {
                probeInFlight.set(false)
            }
        }
    }

    fun isBridgeActiveCached(): Boolean {
        refreshAvailabilityAsync(force = false)
        return bridgeActive.get()
    }

    fun isPointerInjectionActive(): Boolean =
        isBridgeActiveCached() && pointerInjectionSupported.get()

    suspend fun isBridgeAvailable(): Boolean = withContext(Dispatchers.IO) {
        val ok = probeSync()
        bridgeActive.set(ok)
        lastProbeMs.set(System.currentTimeMillis())
        ok
    }

    suspend fun sendCommand(cmd: String): Boolean = withContext(Dispatchers.IO) {
        sendLineSync(cmd)
    }

    internal fun buildKeyEventCommands(ev: NethrProto.KeyEventPayload): List<String> {
        val cmds = mutableListOf<String>()
        val mappedKey = if (ev.keyCode > 0) KeyShortcutMapper.toAndroidKeyCode(ev.keyCode) else 0
        if (mappedKey != 0) {
            val metaState = KeyShortcutMapper.toAndroidMetaState(ev.modifiers)
            val action = if (ev.pressed) "DOWN" else "UP"
            cmds.add("KEY $action $mappedKey $metaState")
        } else if (ev.pressed && KeyShortcutMapper.isPrintableCodePoint(ev.unicodeCp)) {
            val stroke = KeyShortcutMapper.charToAndroidKeyStroke(ev.unicodeCp)
            if (stroke != null) {
                cmds.add("KEY DOWN ${stroke.first} ${stroke.second}")
                cmds.add("KEY UP ${stroke.first} ${stroke.second}")
            } else {
                val ch = String(Character.toChars(ev.unicodeCp))
                cmds.add("TEXT ${encodeBridgeText(ch)}")
            }
        }
        return cmds
    }

    internal fun buildTextCommands(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return buildList {
            val pendingUnmapped = StringBuilder()
            fun flushUnmapped() {
                if (pendingUnmapped.isNotEmpty()) {
                    add("TEXT ${encodeBridgeText(pendingUnmapped.toString())}")
                    pendingUnmapped.clear()
                }
            }
            for (cp in text.codePoints().toArray()) {
                val stroke = KeyShortcutMapper.charToAndroidKeyStroke(cp)
                if (stroke != null) {
                    flushUnmapped()
                    add("KEY DOWN ${stroke.first} ${stroke.second}")
                    add("KEY UP ${stroke.first} ${stroke.second}")
                } else if (KeyShortcutMapper.isPrintableCodePoint(cp)) {
                    pendingUnmapped.appendCodePoint(cp)
                }
            }
            flushUnmapped()
        }
    }

    /**
     * Dispatches a native Android KeyEvent command over the ADB shell bridge if active.
     * Returns true if queued for bridge delivery (with [onFallback] invoked if delivery fails);
     * returns false immediately when no bridge daemon is active so Accessibility handles it inline.
     */
    fun dispatchKeyEvent(ev: NethrProto.KeyEventPayload, onFallback: () -> Unit): Boolean {
        if (!isBridgeActiveCached()) return false

        val cmds = buildKeyEventCommands(ev)
        if (cmds.isEmpty()) return false

        val epoch = sessionEpoch.get()
        executor.execute {
            if (epoch != sessionEpoch.get()) return@execute
            for (cmd in cmds) {
                if (!sendLineSync(cmd)) {
                    Log.w(TAG, "Bridge key command failed ($cmd); falling back to Accessibility")
                    bridgeActive.set(false)
                    if (epoch == sessionEpoch.get()) {
                        onFallback()
                    }
                    return@execute
                }
            }
        }
        return true
    }

    /**
     * Dispatches text characters over the ADB shell bridge when active, using native keystrokes
     * for mappable ASCII characters (avoiding IME/autocomplete replacement glitches) and `TEXT`
     * commands for other printable sequences.
     */
    fun dispatchText(text: String, onFallback: () -> Unit): Boolean {
        if (text.isEmpty() || !isBridgeActiveCached()) return false
        val cmds = buildTextCommands(text)
        if (cmds.isEmpty()) return false

        val epoch = sessionEpoch.get()
        executor.execute {
            if (epoch != sessionEpoch.get()) return@execute
            for (cmd in cmds) {
                if (!sendLineSync(cmd)) {
                    Log.w(TAG, "Bridge text command failed ($cmd); falling back to Accessibility")
                    bridgeActive.set(false)
                    if (epoch == sessionEpoch.get()) {
                        onFallback()
                    }
                    return@execute
                }
            }
        }
        return true
    }

    internal fun buildPointerCommand(action: String, pxX: Float, pxY: Float): String? {
        if (!pxX.isFinite() || !pxY.isFinite()) return null
        if (action != "DOWN" && action != "MOVE" && action != "UP" && action != "CANCEL") return null
        return String.format(Locale.US, "PTR %s %.1f %.1f", action, pxX, pxY)
    }

    /**
     * Dispatches a scrcpy-style native `MotionEvent` touch (`DOWN` / `MOVE` / `UP` / `CANCEL`)
     * over the ADB shell daemon when protocol v2 is active.
     */
    fun dispatchPointerEvent(
        action: String,
        pxX: Float,
        pxY: Float,
        onFallback: () -> Unit
    ): Boolean {
        if (!isPointerInjectionActive()) return false
        val cmd = buildPointerCommand(action, pxX, pxY) ?: return true

        val epoch = sessionEpoch.get()
        executor.execute {
            if (epoch != sessionEpoch.get()) return@execute
            if (!sendLineSync(cmd)) {
                Log.w(TAG, "Bridge pointer command failed ($cmd); falling back to Accessibility")
                bridgeActive.set(false)
                pointerInjectionSupported.set(false)
                if (epoch == sessionEpoch.get()) {
                    onFallback()
                }
            }
        }
        return true
    }

    /**
     * Applies progressive logarithmic + gentle 0.90x friction damping to rapid vertical scroll notches
     * while preserving 1:1 fidelity on slow/fine trackpad ticks.
     */
    internal fun dampVerticalScrollNotches(vScrollNotches: Float, isHighVelocitySpike: Boolean = false): Float {
        if (!vScrollNotches.isFinite() || vScrollNotches == 0f) return 0f
        val mag = kotlin.math.abs(vScrollNotches)
        if (mag <= 0.35f) return vScrollNotches
        val sign = if (vScrollNotches > 0f) 1f else -1f
        val logDamped = 0.35f + 0.36f * kotlin.math.ln(1f + (mag - 0.35f) / 0.36f)
        val damped = if (isHighVelocitySpike || mag > 0.75f) logDamped * 0.90f else logDamped
        return sign * damped.coerceAtMost(0.95f)
    }

    internal fun buildScrollCommand(pxX: Float, pxY: Float, hScrollNotches: Float, vScrollNotches: Float): String? {
        if (!pxX.isFinite() || !pxY.isFinite() || !hScrollNotches.isFinite() || !vScrollNotches.isFinite()) {
            return null
        }
        if (kotlin.math.abs(hScrollNotches) < 1e-4f && kotlin.math.abs(vScrollNotches) < 1e-4f) {
            return null
        }
        return String.format(
            Locale.US,
            "SCROLL %.1f %.1f %.4f %.4f",
            pxX,
            pxY,
            hScrollNotches,
            vScrollNotches
        )
    }

    /**
     * Dispatches a native `MotionEvent.ACTION_SCROLL` (`AXIS_VSCROLL` / `AXIS_HSCROLL`) command
     * over the ADB shell bridge if active. Returns true if queued for bridge delivery.
     */
    fun dispatchScroll(
        pxX: Float,
        pxY: Float,
        hScrollNotches: Float,
        vScrollNotches: Float,
        applyVerticalDamping: Boolean = true,
        onFallback: () -> Unit
    ): Boolean {
        if (!isBridgeActiveCached()) return false
        val vSign = if (vScrollNotches > 1e-4f) 1 else if (vScrollNotches < -1e-4f) -1 else 0
        if (vSign != 0 && lastVerticalScrollSign != 0 && vSign != lastVerticalScrollSign) {
            clearVerticalScrollBacklog()
        }
        if (vSign != 0) {
            lastVerticalScrollSign = vSign
        }
        val effectiveV = if (applyVerticalDamping) {
            dampVerticalScrollNotches(
                vScrollNotches,
                isHighVelocitySpike = kotlin.math.abs(vScrollNotches) > 0.65f
            )
        } else {
            vScrollNotches
        }
        val cmd = buildScrollCommand(pxX, pxY, hScrollNotches, effectiveV) ?: return true

        val epoch = sessionEpoch.get()
        val vEpoch = verticalScrollEpoch.get()
        executor.execute {
            if (epoch != sessionEpoch.get()) return@execute
            if (vSign != 0 && vEpoch != verticalScrollEpoch.get()) return@execute
            if (!sendLineSync(cmd)) {
                Log.w(TAG, "Bridge scroll command failed ($cmd); falling back to Accessibility")
                bridgeActive.set(false)
                if (epoch == sessionEpoch.get()) {
                    onFallback()
                }
            }
        }
        return true
    }

    internal fun encodeBridgeText(text: String): String =
        text.replace("\\", "\\\\")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")

    private fun probeSync(): Boolean {
        synchronized(socketLock) {
            if (persistentSocket?.let { !it.isClosed && it.isConnected && !it.isInputShutdown } == true) {
                return true
            }
        }
        return try {
            Socket().use { s ->
                s.tcpNoDelay = true
                s.soTimeout = 120
                s.connect(InetSocketAddress("127.0.0.1", BRIDGE_PORT), 80)
                val w = PrintWriter(s.getOutputStream(), true)
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                w.println("PING")
                val reply = runCatching { r.readLine() }.getOrNull()
                pointerInjectionSupported.set(reply == "PONG 2")
                true
            }
        } catch (_: Exception) {
            pointerInjectionSupported.set(false)
            false
        }
    }

    private fun sendLineSync(cmd: String): Boolean {
        synchronized(socketLock) {
            repeat(2) { attempt ->
                try {
                    val writer = ensureWriterLocked() ?: return false
                    writer.println(cmd)
                    if (!writer.checkError()) {
                        return true
                    }
                    closePersistentLocked()
                } catch (_: Exception) {
                    closePersistentLocked()
                }
                if (attempt == 1) return false
            }
            return false
        }
    }

    private fun ensureWriterLocked(): PrintWriter? {
        persistentWriter?.let { w ->
            val s = persistentSocket
            if (s != null && !s.isClosed && s.isConnected) return w
        }
        closePersistentLocked()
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
            closePersistentLocked()
            null
        }
    }

    private fun closePersistent() {
        synchronized(socketLock) {
            closePersistentLocked()
        }
    }

    private fun closePersistentLocked() {
        runCatching { persistentWriter?.close() }
        runCatching { persistentSocket?.close() }
        persistentWriter = null
        persistentSocket = null
    }
}
