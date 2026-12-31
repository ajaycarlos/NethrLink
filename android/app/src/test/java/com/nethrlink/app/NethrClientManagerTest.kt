package com.nethrlink.app

import com.nethrlink.app.net.FileTransferHelper
import com.nethrlink.app.net.IncomingFileSink
import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.net.PlatformBridge
import com.nethrlink.app.proto.NethrProto
import com.nethrlink.app.service.NethrLinkService
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class NethrClientManagerTest {

    private class TestListener : InputDispatchListener {
        val releases = AtomicInteger(0)
        val cursorEvents = AtomicInteger(0)
        val cursorHistory = CopyOnWriteArrayList<Triple<Int, Int, Boolean>>()
        val scrollEvents = CopyOnWriteArrayList<Triple<Int, Int, Int>>()
        val buttonEvents = CopyOnWriteArrayList<Pair<Int, Boolean>>()

        val sessionStarts = AtomicInteger(0)
        val sessionEnds = AtomicInteger(0)
        val peerUpdates = CopyOnWriteArrayList<String>()
        val receivedFiles = CopyOnWriteArrayList<String>()

        override fun onCursorState(normX: Int, normY: Int, visible: Boolean) {
            cursorEvents.incrementAndGet()
            cursorHistory.add(Triple(normX, normY, visible))
        }

        override fun onPointerButton(button: Int, pressed: Boolean, normX: Int, normY: Int) {
            buttonEvents.add(Pair(button, pressed))
        }
        override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int) {
            scrollEvents.add(Triple(deltaX, deltaY, 0))
        }
        override fun onPointerScroll(deltaX: Int, deltaY: Int, normX: Int, normY: Int, flags: Int) {
            scrollEvents.add(Triple(deltaX, deltaY, flags))
        }
        override fun onKeyEvent(ev: NethrProto.KeyEventPayload) = Unit
        override fun onReleaseAll() {
            releases.incrementAndGet()
        }

        override fun onClipboardSync(text: String) = Unit
        override fun onSessionStarted() {
            sessionStarts.incrementAndGet()
        }

        override fun onSessionPeerUpdated(peerName: String) {
            peerUpdates.add(peerName)
        }

        override fun onSessionEnded(reason: String) {
            sessionEnds.incrementAndGet()
        }

        override fun onFileReceived(fileName: String, savedUriString: String, isPaste: Boolean) {
            receivedFiles.add(fileName)
        }
    }

    private class TestBridge : PlatformBridge {
        val lastWrittenBytes = ByteArrayOutputStream()
        @Volatile var committed = false
        val abortedCount = AtomicInteger(0)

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
            abortedCount.incrementAndGet()
            lastWrittenBytes.reset()
        }
    }
}
    }

    private fun sendTestHello(sock: Socket, seq: Long = 1L, tsUs: Long = 100L) {
        val hello = NethrProto.serializeHello(NethrProto.HelloPayload(0x1F, "pc-1", "LinuxHost"))
        val out = sock.getOutputStream()
        out.write(NethrProto.encodePacket(NethrProto.MsgType.HELLO, seq, tsUs, hello))
        out.flush()
    }

    @Test
    fun repeatedUsbConnectAndDisconnectAreIdempotentAndThreadSafe() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(s)
                clientSockets.add(s)
                if (i % 4 == 0) {
                    manager.disconnect()
                }
                Thread.sleep(10L)
            }

            // Final clean connection should become connected
            val finalSock = Socket()
            finalSock.connect(InetSocketAddress("127.0.0.1", port), 1000)
            sendTestHello(finalSock)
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
            usbListenPort = 0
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
                sendTestHello(sock, seq = 0L)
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

    @Test
    fun usbSessionDispatchesPointerButtonsAnd2DScrollFlagsAccurately() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val scrollPayload = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    .putShort((-120).toShort())
                    .putShort(240.toShort())
                    .putShort(32768.toShort())
                    .putShort(32768.toShort())
                    .put(NethrProto.SCROLL_FLAG_DISCRETE_WHEEL.toByte())
                    .array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_SCROLL, 1L, 1000L, scrollPayload))

                val btnPayload = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
                    .put(1.toByte())
                    .put(1.toByte())
                    .putShort(16000.toShort())
                    .putShort(24000.toShort())
                    .array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_BUTTON, 2L, 1001L, btnPayload))
                out.flush()

                val rxDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < rxDeadline &&
                    (listener.scrollEvents.isEmpty() || listener.buttonEvents.isEmpty())
                ) {
                    Thread.sleep(20L)
                }
                assertEquals(1, listener.scrollEvents.size)
                assertEquals(Triple(-120, 240, NethrProto.SCROLL_FLAG_DISCRETE_WHEEL), listener.scrollEvents[0])
                assertEquals(listOf(Pair(1, true)), listener.buttonEvents.toList())
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun rapidReEntryClearsPostReleaseSuppressionAndDispatchesDragClicksCleanly() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                fun movePayload(nx: Int, ny: Int, vis: Int = 1): ByteArray =
                    ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                        .putShort(nx.toShort()).putShort(ny.toShort())
                        .putShort(0).putShort(0).put(vis.toByte()).array()
                fun btnPayload(btn: Int, down: Boolean, nx: Int, ny: Int): ByteArray =
                    ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
                        .put(btn.toByte()).put((if (down) 1 else 0).toByte())
                        .putShort(nx.toShort()).putShort(ny.toShort()).array()

                var seq = 1L
                // Simulate rapid exit (RELEASE_ALL) followed immediately by re-entry (POINTER_MOVE) and drag click
                out.write(NethrProto.encodePacket(NethrProto.MsgType.RELEASE_ALL, seq++, 1000L))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_MOVE, seq++, 1005L, movePayload(500, 32768, 1)))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_BUTTON, seq++, 1010L, btnPayload(1, true, 500, 32768)))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_MOVE, seq++, 1020L, movePayload(20000, 32768, 1)))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_BUTTON, seq++, 1030L, btnPayload(1, false, 20000, 32768)))
                out.flush()

                val rxDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < rxDeadline && listener.buttonEvents.size < 2) {
                    Thread.sleep(20L)
                }
                assertTrue("Expected cursor release + re-entry + drag move events", listener.cursorHistory.size >= 3)
                assertEquals(Triple(0, 0, false), listener.cursorHistory.first())
                assertEquals(Triple(20000, 32768, true), listener.cursorHistory.last())
                assertEquals(listOf(Pair(1, true), Pair(1, false)), listener.buttonEvents.toList())
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun disconnectPacketClearsSessionAndResetsCursorState() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val connDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < connDeadline && !manager.uiState.value.connected) {
                    Thread.sleep(15L)
                }
                assertTrue(manager.uiState.value.connected)
                out.write(NethrProto.encodePacket(NethrProto.MsgType.DISCONNECT, 1L, 1000L))
                out.flush()

                val discDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < discDeadline && manager.uiState.value.connected) {
                    Thread.sleep(15L)
                }
                assertFalse(manager.uiState.value.connected)
                assertTrue(listener.releases.get() >= 1)
                assertEquals(Triple(0, 0, false), listener.cursorHistory.last())
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun textUtf8AndClipboardSyncPacketsInvokeListenerCleanly() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
        )
        val receivedText = CopyOnWriteArrayList<String>()
        val receivedClip = CopyOnWriteArrayList<String>()
        val capturingListener = object : InputDispatchListener by listener {
            override fun onTextUtf8(text: String) { receivedText.add(text) }
            override fun onClipboardSync(text: String) { receivedClip.add(text) }
        }
        val capMgr = NethrClientManager(
            listener = capturingListener,
            bridge = TestBridge(),
            usbListenPort = 0
        )
        try {
            capMgr.startListeners()
            var port = -1
            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline) {
                port = capMgr.activeUsbPort()
                if (port > 0) break
                Thread.sleep(20L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.TEXT_UTF8, 1L, 100L, NethrProto.serializeText("Hello Tablet 👍")))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.CLIPBOARD_SYNC, 2L, 101L, NethrProto.serializeText("Copied URL")))
                out.flush()

                val rxDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < rxDeadline && (receivedText.isEmpty() || receivedClip.isEmpty())) {
                    Thread.sleep(15L)
                }
                assertEquals(listOf("Hello Tablet 👍"), receivedText.toList())
                assertEquals(listOf("Copied URL"), receivedClip.toList())
            }
        } finally {
            runCatching { capMgr.stopAll() }
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun malformedPacketHeaderResetsConnectionCleanlyWithoutCrash() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val connDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < connDeadline && !manager.uiState.value.connected) {
                    Thread.sleep(15L)
                }
                assertTrue(manager.uiState.value.connected)
                // Send invalid magic header (0xDEAD)
                out.write(byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0x01, 0x00, 0x20, 0x00, 0x00, 0x00, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1))
                out.flush()

                val discDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < discDeadline && manager.uiState.value.connected) {
                    Thread.sleep(20L)
                }
                assertFalse(manager.uiState.value.connected)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun keyEventAndReleaseAllPacketsDispatchCleanlyOverUsbSession() {
        val listener = TestListener()
        val receivedKeys = CopyOnWriteArrayList<NethrProto.KeyEventPayload>()
        val keyListener = object : InputDispatchListener by listener {
            override fun onKeyEvent(ev: NethrProto.KeyEventPayload) {
                receivedKeys.add(ev)
            }
        }
        val manager = NethrClientManager(
            listener = keyListener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val keyPayload = java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.BIG_ENDIAN)
                    .putShort(0x06.toShort()) // HID 'C'
                    .put(1.toByte())
                    .put(com.nethrlink.app.accessibility.KeyShortcutMapper.MOD_CTRL.toByte())
                    .putInt('c'.code)
                    .array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.KEY_EVENT, 1L, 100L, keyPayload))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.RELEASE_ALL, 2L, 101L))
                out.flush()

                val rxDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < rxDeadline && (receivedKeys.isEmpty() || listener.releases.get() == 0)) {
                    Thread.sleep(15L)
                }
                assertEquals(1, receivedKeys.size)
                assertEquals(0x06, receivedKeys[0].keyCode)
                assertEquals(com.nethrlink.app.accessibility.KeyShortcutMapper.MOD_CTRL, receivedKeys[0].modifiers)
                assertTrue(listener.releases.get() >= 1)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun sendClipboardTransmitsClipboardSyncPacketToConnectedPeer() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
            usbListenPort = 0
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
                sendTestHello(sock)
                val inp = sock.getInputStream()
                val connDeadline = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < connDeadline && !manager.uiState.value.connected) {
                    Thread.sleep(15L)
                }
                assertTrue(manager.uiState.value.connected)

                manager.sendClipboard("clipboard payload from android")
                val buf = ByteArray(4096)
                var len = 0
                val readDeadline = System.currentTimeMillis() + 2000L
                var foundClipboard: String? = null
                while (System.currentTimeMillis() < readDeadline && foundClipboard == null) {
                    if (inp.available() > 0) {
                        val n = inp.read(buf, len, buf.size - len)
                        if (n > 0) {
                            len += n
                            var off = 0
                            while (off < len) {
                                val (pkt, consumed) = NethrProto.tryDecode(buf, off, len - off)
                                if (consumed <= 0 || pkt == null) break
                                off += consumed
                                if (pkt.header.msgType == NethrProto.MsgType.CLIPBOARD_SYNC) {
                                    foundClipboard = NethrProto.deserializeText(pkt.payload)
                                }
                            }
                        }
                    } else {
                        Thread.sleep(15L)
                    }
                }
                assertEquals("clipboard payload from android", foundClipboard)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun dispatchesHorizontalPointerScrollPacketToListenerWithZeroFlags() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val payload = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    .putShort((-240).toShort())
                    .putShort(0.toShort())
                    .putShort(32768.toShort())
                    .putShort(32768.toShort())
                    .put(0.toByte())
                    .array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_SCROLL, 1L, 100L, payload))
                out.flush()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && listener.scrollEvents.isEmpty()) {
                    Thread.sleep(15L)
                }
                assertEquals(1, listener.scrollEvents.size)
                assertEquals(Triple(-240, 0, 0), listener.scrollEvents[0])
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun dispatchesPositiveHorizontalScrollAndPreservesTwoFingerFlag() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val payload = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    .putShort(360.toShort())
                    .putShort(0.toShort())
                    .putShort(16000.toShort())
                    .putShort(32768.toShort())
                    .put(NethrProto.SCROLL_FLAG_TWO_FINGER.toByte())
                    .array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_SCROLL, 2L, 200L, payload))
                out.flush()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && listener.scrollEvents.isEmpty()) {
                    Thread.sleep(15L)
                }
                assertEquals(Triple(360, 0, NethrProto.SCROLL_FLAG_TWO_FINGER), listener.scrollEvents[0])
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun emitsCursorHideAndReleaseAllOnDisconnectPacket() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val mv = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    .putShort(32768.toShort()).putShort(32768.toShort())
                    .putShort(0).putShort(0).put(1.toByte()).array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_MOVE, 1L, 100L, mv))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.DISCONNECT, 2L, 101L))
                out.flush()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && listener.releases.get() == 0) {
                    Thread.sleep(15L)
                }
                assertTrue(listener.releases.get() >= 1)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun dispatchesPointerButtonDownAndUpSequenceInOrder() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                val down = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
                    .put(1.toByte()).put(1.toByte()).putShort(20000.toShort()).putShort(20000.toShort()).array()
                val up = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN)
                    .put(1.toByte()).put(0.toByte()).putShort(20000.toShort()).putShort(20000.toShort()).array()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_BUTTON, 1L, 100L, down))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_BUTTON, 2L, 101L, up))
                out.flush()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && listener.buttonEvents.size < 2) {
                    Thread.sleep(15L)
                }
                assertEquals(listOf(Pair(1, true), Pair(1, false)), listener.buttonEvents.toList())
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun respondsToHelloAckAndDisplayMetricsUponUsbConnect() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock)
                val inp = sock.getInputStream()
                val buf = ByteArray(4096)
                var len = 0
                val types = mutableListOf<Int>()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && types.size < 2) {
                    if (inp.available() > 0) {
                        val n = inp.read(buf, len, buf.size - len)
                        if (n > 0) {
                            len += n
                            var off = 0
                            while (off < len) {
                                val (pkt, consumed) = NethrProto.tryDecode(buf, off, len - off)
                                if (consumed <= 0 || pkt == null) break
                                off += consumed
                                types.add(pkt.header.msgType)
                            }
                        }
                    } else {
                        Thread.sleep(15L)
                    }
                }
                assertTrue(types.contains(NethrProto.MsgType.HELLO_ACK))
                assertTrue(types.contains(NethrProto.MsgType.DISPLAY_METRICS))
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun dispatchesReleaseAllPacketDirectlyToListener() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock, seq = 0L)
                val out = sock.getOutputStream()
                out.write(NethrProto.encodePacket(NethrProto.MsgType.RELEASE_ALL, 1L, 100L))
                out.flush()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && listener.releases.get() == 0) {
                    Thread.sleep(15L)
                }
            assertTrue(listener.releases.get() >= 1)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun usbCableUnplugTearsDownActiveSessionNotifiesListenerAndAllowsReconnect() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)

            Socket("127.0.0.1", port).use { sock ->
                val out = sock.getOutputStream()
                val hello = NethrProto.serializeHello(NethrProto.HelloPayload(0x1F, "pc-1", "LinuxHost"))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.HELLO, 1L, 100L, hello))
                out.flush()
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && (!manager.uiState.value.connected || listener.peerUpdates.isEmpty())) {
                    Thread.sleep(15L)
                }
                assertTrue(manager.uiState.value.connected)
                assertEquals(listOf("LinuxHost"), listener.peerUpdates.toList())

                manager.handleUsbCableUnplugged()
                assertFalse(manager.uiState.value.connected)
                assertTrue(listener.sessionEnds.get() >= 1)
            }

            // Reconnecting after cable plug-back works cleanly without restarting listener
            Socket("127.0.0.1", port).use { reconn ->
                sendTestHello(reconn)
                val w2 = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w2 && !manager.uiState.value.connected) {
                    Thread.sleep(15L)
                }
                assertTrue(manager.uiState.value.connected)
                assertTrue(listener.sessionStarts.get() >= 2)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun unauthenticatedLocalProbesDoNotHijackActiveSessionOrStartForegroundService() {
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = TestBridge(), usbListenPort = 0)
        try {
            manager.startListeners()
            var port = -1
            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)

            // 1) Bare connect + EOF and HTTP probe when idle must NOT start FGS or mark connected
            Socket("127.0.0.1", port).use { probe1 ->
                probe1.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".toByteArray())
                probe1.getOutputStream().flush()
            }
            Socket("127.0.0.1", port).close()
            Thread.sleep(150L)
            assertFalse(manager.uiState.value.connected)
            assertEquals(0, listener.sessionStarts.get())

            // 2) Establish real authenticated Desktop USB session
            Socket("127.0.0.1", port).use { legit ->
                sendTestHello(legit)
                val w = System.currentTimeMillis() + 2000L
                while (System.currentTimeMillis() < w && !manager.uiState.value.connected) {
                    Thread.sleep(15L)
                }
                assertTrue(manager.uiState.value.connected)
                assertEquals(1, listener.sessionStarts.get())

                // 3) Simulate loopback scanner probes (TCP close, HTTP/TLS garbage, silent slow probe)
                Socket("127.0.0.1", port).close()
                Socket("127.0.0.1", port).use { badMagic ->
                    badMagic.getOutputStream().write(byteArrayOf(0x16, 0x03, 0x01, 0x00, 0x2A))
                    badMagic.getOutputStream().flush()
                }
                val silentScanner = Socket("127.0.0.1", port)
                Thread.sleep(250L)

                // Active legitimate session must remain untouched with zero spurious restarts/teardowns
                assertTrue(manager.uiState.value.connected)
                assertEquals(1, listener.sessionStarts.get())
                assertEquals(0, listener.sessionEnds.get())

                // Verify legitimate session still dispatches input cleanly while silent scanner sits idle
                val mv = ByteBuffer.allocate(9).order(ByteOrder.BIG_ENDIAN)
                    .putShort(12345.toShort()).putShort(23456.toShort())
                    .putShort(0).putShort(0).put(1.toByte()).array()
                legit.getOutputStream().write(NethrProto.encodePacket(NethrProto.MsgType.POINTER_MOVE, 2L, 200L, mv))
                legit.getOutputStream().flush()
                val cw = System.currentTimeMillis() + 1500L
                while (System.currentTimeMillis() < cw && listener.cursorEvents.get() == 0) {
                    Thread.sleep(15L)
                }
                assertTrue(listener.cursorEvents.get() >= 1)
                runCatching { silentScanner.close() }
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun usbBroadcastTeardownPolicyDetectsCableUnplugTransitionsCleanly() {
        assertTrue(NethrLinkService.shouldTearDownOnUsbBroadcast(previousUsbConnected = true, currentUsbConnected = false, sessionActive = false))
        assertTrue(NethrLinkService.shouldTearDownOnUsbBroadcast(previousUsbConnected = null, currentUsbConnected = false, sessionActive = true))
        assertFalse(NethrLinkService.shouldTearDownOnUsbBroadcast(previousUsbConnected = false, currentUsbConnected = false, sessionActive = false))
        assertFalse(NethrLinkService.shouldTearDownOnUsbBroadcast(previousUsbConnected = false, currentUsbConnected = true, sessionActive = false))
    }

    @Test
    fun fileTransferRejectsNegativeOfferDuplicateLeakAndOutOfBoundsChunk() {
        val listener = TestListener()
        val bridge = TestBridge()
        val manager = NethrClientManager(listener = listener, bridge = bridge, usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)

            Socket("127.0.0.1", port).use { sock ->
                sock.soTimeout = 2000
                val out = sock.getOutputStream()
                val inp = sock.getInputStream()
                val hello = NethrProto.serializeHello(NethrProto.HelloPayload(0x1F, "pc-1", "LinuxHost"))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.HELLO, 1L, 100L, hello))

                // 1) Negative file size must return FILE_ACK ERROR without opening sink
                val negOffer = NethrProto.serializeFileOffer(
                    NethrProto.FileOfferPayload(101L, -5L, 8192, 0, "bad.bin", "application/octet-stream")
                )
                out.write(NethrProto.encodePacket(NethrProto.MsgType.FILE_OFFER, 2L, 200L, negOffer))

                // 2) Valid offer followed by duplicate offer must abort prior sink, then oversized chunk aborts again
                val validOffer = NethrProto.serializeFileOffer(
                    NethrProto.FileOfferPayload(102L, 4L, 8192, 0, "dup.bin", "application/octet-stream")
                )
                out.write(NethrProto.encodePacket(NethrProto.MsgType.FILE_OFFER, 3L, 300L, validOffer))
                out.write(NethrProto.encodePacket(NethrProto.MsgType.FILE_OFFER, 4L, 400L, validOffer))
                val oversizedChunk = NethrProto.serializeFileChunk(
                    NethrProto.FileChunkPayload(102L, 0L, ByteArray(10) { 0x41 })
                )
                out.write(NethrProto.encodePacket(NethrProto.MsgType.FILE_CHUNK, 5L, 500L, oversizedChunk))
                out.flush()

                val acks = mutableListOf<NethrProto.FileAckPayload>()
                val rxBuf = ByteArray(16384)
                val acc = ByteArrayOutputStream()
                val readDeadline = System.currentTimeMillis() + 2500L
                while (System.currentTimeMillis() < readDeadline && acks.size < 4) {
                    val n = inp.read(rxBuf)
                    if (n <= 0) break
                    acc.write(rxBuf, 0, n)
                    var cur = acc.toByteArray()
                    var off = 0
                    while (true) {
                        val (pkt, consumed) = NethrProto.tryDecode(cur, off, cur.size - off)
                        if (consumed <= 0 || pkt == null) break
                        off += consumed
                        if (pkt.header.msgType == NethrProto.MsgType.FILE_ACK) {
                            NethrProto.deserializeFileAck(pkt.payload)?.let { acks.add(it) }
                        }
                    }
                    if (off > 0) {
                        val rem = cur.copyOfRange(off, cur.size)
                        acc.reset()
                        acc.write(rem)
                    }
                }
                assertTrue(acks.any { it.transferId == 101L && it.status == NethrProto.FileAckStatus.ERROR })
                assertTrue(acks.any { it.transferId == 102L && it.status == NethrProto.FileAckStatus.ERROR })
                assertTrue(bridge.abortedCount.get() >= 2)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }

    @Test
    fun fileTransferHelperBlocksPrivateAppDataPaths() {
        val roots = listOf("/data/user/0/com.nethrlink.app", "/data/data/com.nethrlink.app")
        assertTrue(FileTransferHelper.isPathInsideRoots("/data/user/0/com.nethrlink.app/files/secret.txt", roots))
        assertFalse(FileTransferHelper.isPathInsideRoots("/storage/emulated/0/Download/photo.jpg", roots))
    }

    @Test
    fun rapidUpsideDownToLandscapeRotationCoalescesAndDeliversLatestOrientationLast() {
        val currentMetrics = java.util.concurrent.atomic.AtomicReference(
            NethrProto.DisplayMetricsPayload(720, 1600, 320, 180, 90, 1)
        )
        val bridge = object : PlatformBridge {
            override fun deviceId(): String = "test-m2006"
            override fun deviceName(): String = "Xiaomi M2006C3LII"
            override fun displayMetrics(): NethrProto.DisplayMetricsPayload = currentMetrics.get()
            override fun log(msg: String, err: Throwable?) = Unit
        }
        val listener = TestListener()
        val manager = NethrClientManager(listener = listener, bridge = bridge, usbListenPort = 0)
        try {
            manager.startListeners()
            val deadline = System.currentTimeMillis() + 3000L
            var port = -1
            while (System.currentTimeMillis() < deadline) {
                port = manager.activeUsbPort()
                if (port > 0) break
                Thread.sleep(15L)
            }
            assertTrue(port > 0)
            Socket("127.0.0.1", port).use { sock ->
                sendTestHello(sock)
                val inp = sock.getInputStream()
                val rx = ByteArray(4096)
                val acc = ByteArrayOutputStream()
                val metricsSeen = mutableListOf<NethrProto.DisplayMetricsPayload>()

                fun drainPackets(waitMs: Long) {
                    val end = System.currentTimeMillis() + waitMs
                    while (System.currentTimeMillis() < end) {
                        if (inp.available() > 0) {
                            val n = inp.read(rx)
                            if (n > 0) {
                                acc.write(rx, 0, n)
                                val buf = acc.toByteArray()
                                var off = 0
                                while (off < buf.size) {
                                    val (pkt, consumed) = NethrProto.tryDecode(buf, off, buf.size - off)
                                    if (consumed <= 0 || pkt == null) break
                                    off += consumed
                                    if (pkt.header.msgType == NethrProto.MsgType.DISPLAY_METRICS && pkt.payload.size >= 10) {
                                        val bb = java.nio.ByteBuffer.wrap(pkt.payload).order(java.nio.ByteOrder.BIG_ENDIAN)
                                        val dm = NethrProto.DisplayMetricsPayload(
                                            widthPx = bb.short.toInt() and 0xFFFF,
                                            heightPx = bb.short.toInt() and 0xFFFF,
                                            densityDpi = bb.short.toInt() and 0xFFFF,
                                            orientation = bb.short.toInt() and 0xFFFF,
                                            batteryPct = bb.get().toInt() and 0xFF,
                                            active = bb.get().toInt() and 0xFF
                                        )
                                        metricsSeen.add(dm)
                                    }
                                }
                                if (off > 0) {
                                    val rem = buf.copyOfRange(off, buf.size)
                                    acc.reset()
                                    acc.write(rem)
                                }
                            }
                        } else {
                            Thread.sleep(10L)
                        }
                    }
                }

                // Wait for initial 180-deg upside-down portrait handshake metrics
                drainPackets(250L)
                assertTrue("Expected initial DISPLAY_METRICS", metricsSeen.isNotEmpty())
                assertEquals(180, metricsSeen.first().orientation)

                // Duplicate unchanged notification should not emit redundant packet
                val countBeforeDup = metricsSeen.size
                manager.notifyDisplayMetricsChanged()
                drainPackets(180L)
                assertEquals(countBeforeDup, metricsSeen.size)

                // Rapid 180 -> 90 -> 270 rotation burst (forced-landscape game launch)
                currentMetrics.set(NethrProto.DisplayMetricsPayload(720, 1600, 320, 90, 90, 1))
                manager.notifyDisplayMetricsChanged()
                currentMetrics.set(NethrProto.DisplayMetricsPayload(720, 1600, 320, 270, 90, 1))
                manager.notifyDisplayMetricsChanged()
                drainPackets(420L)

                assertTrue("Expected updated landscape metrics", metricsSeen.size > countBeforeDup)
                assertEquals(270, metricsSeen.last().orientation)
                assertEquals(720, metricsSeen.last().widthPx)
                assertEquals(1600, metricsSeen.last().heightPx)
            }
        } finally {
            runCatching { manager.stopAll() }
        }
    }
}
