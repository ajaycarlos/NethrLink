package com.nethrlink.app.accessibility

import android.annotation.SuppressLint
import android.hardware.input.InputManager
import android.os.IBinder
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.lang.reflect.Method
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * Lightweight ADB shell input injector daemon listening on 127.0.0.1:55129.
 * Invoked via `CLASSPATH=$(pm path com.nethrlink.app | cut -d: -f2) app_process / com.nethrlink.app.accessibility.NethrInputDaemon`.
 *
 * Injects native [MotionEvent.ACTION_SCROLL] (`AXIS_VSCROLL` / `AXIS_HSCROLL`, `SOURCE_MOUSE`)
 * and [KeyEvent]s directly through Android's `InputManager` / `IInputManager` (scrcpy pattern),
 * bypassing Accessibility gesture touch-slop and enabling silky smooth desktop-grade scrolling.
 */
object NethrInputDaemon {
    private const val BRIDGE_PORT = 55129
    private const val INJECT_INPUT_EVENT_MODE_ASYNC = 0

    @Volatile
    private var running = true

    private val injector: InputInjector by lazy { InputInjector() }
    private val keyCharMap: KeyCharacterMap by lazy {
        KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        // Touch injector lazily on startup so Binder handles initialize early.
        injector
        val server = try {
            ServerSocket(BRIDGE_PORT, 8, InetAddress.getByName("127.0.0.1")).apply {
                reuseAddress = true
            }
        } catch (_: Exception) {
            // Another daemon instance is already bound on 127.0.0.1:55129.
            return
        }

        val pool = Executors.newCachedThreadPool { r ->
            Thread(r, "NethrDaemonClient").apply { isDaemon = true }
        }
        try {
            while (running) {
                val client = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                pool.execute { handleClient(client) }
            }
        } finally {
            runCatching { server.close() }
            pool.shutdownNow()
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching { s.tcpNoDelay = true }
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val writer = PrintWriter(s.getOutputStream(), true)
            while (running) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) continue
                if (line == "PING") {
                    writer.println("PONG")
                    continue
                }
                if (line == "QUIT") {
                    running = false
                    break
                }
                processCommand(line)
            }
        }
    }

    internal fun processCommand(line: String): Boolean {
        val parts = line.split(' ', limit = 5)
        if (parts.isEmpty()) return false
        return when (parts[0]) {
            "KEY" -> handleKey(parts)
            "TEXT" -> handleText(line.removePrefix("TEXT "))
            "SCROLL" -> handleScroll(parts)
            else -> false
        }
    }

    private fun handleKey(parts: List<String>): Boolean {
        if (parts.size < 4) return false
        val action = when (parts[1]) {
            "DOWN" -> KeyEvent.ACTION_DOWN
            "UP" -> KeyEvent.ACTION_UP
            else -> return false
        }
        val keyCode = parts[2].toIntOrNull() ?: return false
        val metaState = parts[3].toIntOrNull() ?: 0
        val now = SystemClock.uptimeMillis()
        val ev = KeyEvent(
            now,
            now,
            action,
            keyCode,
            0,
            metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            KeyEvent.FLAG_FROM_SYSTEM,
            InputDevice.SOURCE_KEYBOARD
        )
        return injector.inject(ev)
    }

    private fun handleText(escaped: String): Boolean {
        if (escaped.isEmpty()) return false
        val text = decodeEscapedText(escaped)
        val chars = text.toCharArray()
        val events = keyCharMap.getEvents(chars)
        if (events != null && events.isNotEmpty()) {
            var allOk = true
            for (ev in events) {
                if (!injector.inject(ev)) allOk = false
            }
            return allOk
        }
        val now = SystemClock.uptimeMillis()
        @Suppress("DEPRECATION")
        val multi = KeyEvent(now, text, KeyCharacterMap.VIRTUAL_KEYBOARD, 0)
        return injector.inject(multi)
    }

    private fun handleScroll(parts: List<String>): Boolean {
        if (parts.size < 5) return false
        val x = parts[1].toFloatOrNull() ?: return false
        val y = parts[2].toFloatOrNull() ?: return false
        val hScroll = parts[3].toFloatOrNull() ?: return false
        val vScroll = parts[4].toFloatOrNull() ?: return false
        if (!x.isFinite() || !y.isFinite() || !hScroll.isFinite() || !vScroll.isFinite()) return false

        val now = SystemClock.uptimeMillis()
        val props = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_MOUSE
            }
        )
        val coords = arrayOf(
            MotionEvent.PointerCoords().apply {
                this.x = x
                this.y = y
                setAxisValue(MotionEvent.AXIS_HSCROLL, hScroll)
                setAxisValue(MotionEvent.AXIS_VSCROLL, vScroll)
            }
        )
        val ev = MotionEvent.obtain(
            now,
            now,
            MotionEvent.ACTION_SCROLL,
            1,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_MOUSE,
            0
        )
        return try {
            injector.inject(ev)
        } finally {
            ev.recycle()
        }
    }

    private fun decodeEscapedText(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2; continue }
                    'n' -> { sb.append('\n'); i += 2; continue }
                    'r' -> { sb.append('\r'); i += 2; continue }
                    't' -> { sb.append('\t'); i += 2; continue }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    @SuppressLint("PrivateApi,DiscouragedPrivateApi")
    private class InputInjector {
        private val targetObj: Any?
        private val injectMethod: Method?

        init {
            var obj: Any? = null
            var method: Method? = null

            // 1) Android 14+ (API 34+): InputManagerGlobal.getInstance().injectInputEvent(InputEvent, int)
            runCatching {
                val imgCls = Class.forName("android.hardware.input.InputManagerGlobal")
                val getInst = imgCls.getDeclaredMethod("getInstance")
                obj = getInst.invoke(null)
                method = imgCls.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            }

            // 2) Binder fallback: IInputManager.Stub.asInterface(ServiceManager.getService("input"))
            if (obj == null || method == null) {
                runCatching {
                    val smCls = Class.forName("android.os.ServiceManager")
                    val getSvc = smCls.getDeclaredMethod("getService", String::class.java)
                    val binder = getSvc.invoke(null, "input") as? IBinder
                    if (binder != null) {
                        val stubCls = Class.forName("android.hardware.input.IInputManager\$Stub")
                        val asIface = stubCls.getDeclaredMethod("asInterface", IBinder::class.java)
                        obj = asIface.invoke(null, binder)
                        val iimCls = Class.forName("android.hardware.input.IInputManager")
                        method = iimCls.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
                    }
                }
            }

            // 3) Legacy Android < 14: InputManager.getInstance().injectInputEvent(InputEvent, int)
            if (obj == null || method == null) {
                runCatching {
                    val getInst = InputManager::class.java.getDeclaredMethod("getInstance")
                    obj = getInst.invoke(null)
                    method = InputManager::class.java.getMethod(
                        "injectInputEvent",
                        InputEvent::class.java,
                        Int::class.javaPrimitiveType
                    )
                }
            }

            targetObj = obj
            injectMethod = method
        }

        fun inject(event: InputEvent): Boolean {
            val obj = targetObj ?: return false
            val m = injectMethod ?: return false
            return runCatching {
                (m.invoke(obj, event, INJECT_INPUT_EVENT_MODE_ASYNC) as? Boolean) ?: false
            }.getOrDefault(false)
        }
    }
}
