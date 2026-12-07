package com.nethrlink.app

import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.net.PlatformBridge
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class NethrClientManagerTest {

    private class TestListener : InputDispatchListener {
        val releases = AtomicInteger(0)
        val cursorEvents = AtomicInteger(0)

        override fun onCursorState(normX: Int, normY: Int, visible: Boolean) {
            cursorEvents.incrementAndGet()
        }

        override fun onPointerButton(button: Int, pressed: Boolean, normX: Int, normY: Int) = Unit
        override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int) = Unit
        override fun onKeyEvent(ev: NethrProto.KeyEventPayload) = Unit
        override fun onReleaseAll() {
            releases.incrementAndGet()
        }

        override fun onClipboardSync(text: String) = Unit
    }

    private class TestBridge : PlatformBridge {
        override fun deviceId(): String = "test-sm-x115"
        override fun deviceName(): String = "samsung SM-X115"
        override fun displayMetrics(): NethrProto.DisplayMetricsPayload =
            NethrProto.DisplayMetricsPayload(800, 1340, 240, 0, 90, 1)

        override fun log(msg: String, err: Throwable?) = Unit
    }

    @Test
    fun repeatedUsbConnectAndDisconnectAreIdempotentAndThreadSafe() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0,
            enableDiscovery = false
        )

        val uncaught = CopyOnWriteArrayList<Throwable>()
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught.add(e) }

        try {
            manager.startListeners()
            var port = -1
            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(20L)
            }
            assertTrue("USB server failed to bind ephemeral port", port > 0)

            // Hammer 20 rapid connections simulating repeated "Connect Portal" clicks
            val clientSockets = mutableListOf<Socket>()
            for (i in 1..20) {
                val s = Socket()
                s.connect(InetSocketAddress("127.0.0.1", port), 1000)
                clientSockets.add(s)
                if (i % 4 == 0) {
                    manager.disconnect()
                }
                Thread.sleep(10L)
            }

            // Final clean connection should become connected
            val finalSock = Socket()
            finalSock.connect(InetSocketAddress("127.0.0.1", port), 1000)
            clientSockets.add(finalSock)

            val connDeadline = System.currentTimeMillis() + 2000L
            while (System.currentTimeMillis() < connDeadline && !manager.uiState.value.connected) {
                Thread.sleep(20L)
            }
            assertTrue("Expected final USB session to reach connected state", manager.uiState.value.connected)

            // Rapidly disconnect multiple times and close peer sockets
            manager.disconnect()
            manager.disconnect()
            assertFalse(manager.uiState.value.connected)

            clientSockets.forEach { runCatching { it.close() } }
            manager.stopAll()
            Thread.sleep(100L)
            assertTrue("Unexpected uncaught exceptions: $uncaught", uncaught.isEmpty())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prevHandler)
            runCatching { manager.stopAll() }
        }
    }
}
