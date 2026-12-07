package com.nethrlink.app

import com.nethrlink.app.net.IncomingFileSink
import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.net.PlatformBridge
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class NethrClientManagerTest {

    private class TestListener : InputDispatchListener {
        val releases = AtomicInteger(0)
        val cursorEvents = AtomicInteger(0)

        val sessionStarts = AtomicInteger(0)
        val receivedFiles = CopyOnWriteArrayList<String>()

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
        override fun onSessionStarted() {
            sessionStarts.incrementAndGet()
        }

        override fun onFileReceived(fileName: String, savedUriString: String, isPaste: Boolean) {
            receivedFiles.add(fileName)
        }
    }

    private class TestBridge : PlatformBridge {
        val lastWrittenBytes = ByteArrayOutputStream()
        @Volatile var committed = false

        override fun deviceId(): String = "test-sm-x115"
        override fun deviceName(): String = "samsung SM-X115"
        override fun displayMetrics(): NethrProto.DisplayMetricsPayload =
            NethrProto.DisplayMetricsPayload(800, 1340, 240, 0, 90, 1)

        override fun log(msg: String, err: Throwable?) = Unit

        override fun openIncomingFileSink(fileName: String, mimeType: String): IncomingFileSink {
            lastWrittenBytes.reset()
            committed = false
            return object : IncomingFileSink {
                override fun write(bytes: ByteArray, length: Int) {
                    lastWrittenBytes.write(bytes, 0, length)
                }

                override fun commit(): String {
                    committed = true
                    return "content://downloads/NethrLink/$fileName"
                }

                override fun abort() {
                    lastWrittenBytes.reset()
                }
            }
        }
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

    @Test
    fun chunkedFileTransferVerifiesSha256AndCompletes() {
        val listener = TestListener()
        val bridge = TestBridge()
        val manager = NethrClientManager(
            listener = listener,
            bridge = bridge,
            usbListenPort = 0,
            enableDiscovery = false
        )
        try {
            manager.startListeners()
            var port = -1
            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(20L)
            }
            assertTrue(port > 0)

            Socket("127.0.0.1", port).use { sock ->
                val out = sock.getOutputStream()
                val fileData = "Hello NethrLink v1.5.0 chunked transfer!".toByteArray()
                val sha = MessageDigest.getInstance("SHA-256").digest(fileData)
                out.write(
                    NethrProto.encodePacket(
                        NethrProto.MsgType.FILE_OFFER,
                        1L,
                        1000L,
                        NethrProto.serializeFileOffer(
                            NethrProto.FileOfferPayload(5L, fileData.size.toLong(), 8192, 2, "hello.txt", "text/plain")
                        )
                    )
                )
                out.write(
                    NethrProto.encodePacket(
                        NethrProto.MsgType.FILE_CHUNK,
                        2L,
                        1001L,
                        NethrProto.serializeFileChunk(NethrProto.FileChunkPayload(5L, 0L, fileData))
                    )
                )
                out.write(
                    NethrProto.encodePacket(
                        NethrProto.MsgType.FILE_COMPLETE,
                        3L,
                        1002L,
                        NethrProto.serializeFileComplete(NethrProto.FileCompletePayload(5L, fileData.size.toLong(), sha))
                    )
                )
                out.flush()

                val doneDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < doneDeadline && !bridge.committed) {
                    Thread.sleep(20L)
                }
                assertTrue(bridge.committed)
                assertArrayEquals(fileData, bridge.lastWrittenBytes.toByteArray())
                assertEquals(listOf("hello.txt"), listener.receivedFiles)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }
}
