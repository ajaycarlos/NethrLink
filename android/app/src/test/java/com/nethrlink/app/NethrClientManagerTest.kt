package com.nethrlink.app

import com.nethrlink.app.crypto.NethrCrypto
import com.nethrlink.app.net.IncomingFileSink
import com.nethrlink.app.net.InputDispatchListener
import com.nethrlink.app.net.NethrClientManager
import com.nethrlink.app.net.PlatformBridge
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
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

    @Test
    fun parsesDiscoveryBeaconBoundPortsAndFormatsActionableWifiErrors() {
        val parsed = NethrClientManager.parseDiscoveryBeacon(
            "NETHRLINK_DISCOVER|1|CarlosPC|10.55.204.145|41234|41235",
            senderAddress = "10.55.204.145",
            nowMs = 1234L
        )
        assertNotNull(parsed)
        assertEquals("CarlosPC", parsed!!.hostName)
        assertEquals("10.55.204.145", parsed.ip)
        assertEquals(41234, parsed.tcpPort)
        assertEquals(41235, parsed.udpPort)

        // Falls back to UDP packet sender IP if beacon carried loopback
        val fallbackIp = NethrClientManager.parseDiscoveryBeacon(
            "NETHRLINK_DISCOVER|1|CarlosPC|127.0.0.1|55123|55124",
            senderAddress = "192.168.93.99",
            nowMs = 1234L
        )
        assertNotNull(fallbackIp)
        assertEquals("192.168.93.99", fallbackIp!!.ip)

        assertNull(NethrClientManager.parseDiscoveryBeacon("INVALID|1|foo", "1.2.3.4", 1234L))

        val timeoutMsg = NethrClientManager.formatWifiConnectError(
            "10.55.204.145",
            55123,
            SocketTimeoutException("failed after 5000ms")
        )
        assertTrue(timeoutMsg.contains("10.55.204.145:55123"))
        assertTrue(timeoutMsg.contains("firewall", ignoreCase = true))

        val refusedMsg = NethrClientManager.formatWifiConnectError(
            "10.55.204.145",
            41234,
            ConnectException("Connection refused")
        )
        assertTrue(refusedMsg.contains("41234"))
        assertTrue(refusedMsg.contains("refused", ignoreCase = true))
    }

    @Test
    fun wifiConnectCompletesHandshakeOnCustomBoundPort() {
        val listener = TestListener()
        val bridge = TestBridge()
        val manager = NethrClientManager(
            listener = listener,
            bridge = bridge,
            usbListenPort = 0,
            enableDiscovery = false
        )
        val pin = "482910"
        val nonce = ByteArray(16) { (it + 1).toByte() }
        val server = ServerSocket(0)
        val port = server.localPort
        val serverErr = CopyOnWriteArrayList<Throwable>()

        val serverThread = Thread {
            try {
                server.accept().use { client ->
                    val out = client.getOutputStream()
                    val inp = client.getInputStream()

                    val hello = NethrProto.serializeHello(
                        NethrProto.HelloPayload(55124, 0x1F, "nethrlink-desktop", "CarlosPC")
                    )
                    out.write(NethrProto.encodePacket(NethrProto.MsgType.HELLO, 1L, 100L, hello))

                    val chBuf = ByteBuffer.allocate(2 + nonce.size).order(ByteOrder.BIG_ENDIAN)
                        .putShort(nonce.size.toShort()).put(nonce).array()
                    out.write(NethrProto.encodePacket(NethrProto.MsgType.PAIR_CHALLENGE, 2L, 101L, chBuf))
                    out.flush()

                    val acc = ByteArray(4096)
                    var accLen = 0
                    var authenticated = false
                    while (!authenticated) {
                        val n = inp.read(acc, accLen, acc.size - accLen)
                        if (n <= 0) break
                        accLen += n
                        var off = 0
                        while (off < accLen) {
                            val (pkt, consumed) = NethrProto.tryDecode(acc, off, accLen - off)
                            if (consumed <= 0 || pkt == null) break
                            off += consumed
                            if (pkt.header.msgType == NethrProto.MsgType.PAIR_RESPONSE) {
                                val buf = ByteBuffer.wrap(pkt.payload).order(ByteOrder.BIG_ENDIAN)
                                val idLen = buf.short.toInt() and 0xFFFF
                                val idBytes = ByteArray(idLen)
                                buf.get(idBytes)
                                val macLen = buf.short.toInt() and 0xFFFF
                                val macBytes = ByteArray(macLen)
                                buf.get(macBytes)
                                val expected = NethrCrypto.computePairingProof(
                                    pin, nonce, String(idBytes)
                                )
                                assertArrayEquals(expected, macBytes)
                                out.write(NethrProto.encodePacket(NethrProto.MsgType.PAIR_OK, 3L, 102L, ByteArray(0)))
                                out.flush()
                                authenticated = true
                            }
                        }
                        if (off > 0) {
                            System.arraycopy(acc, off, acc, 0, accLen - off)
                            accLen -= off
                        }
                    }
                    Thread.sleep(200L)
                }
            } catch (t: Throwable) {
                serverErr.add(t)
            }
        }.apply { isDaemon = true; start() }

        try {
            manager.connectWifi("127.0.0.1", port, pin)
            val deadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < deadline && !manager.uiState.value.connected) {
                Thread.sleep(20L)
            }
            assertTrue("Expected Wi-Fi encrypted session on port $port", manager.uiState.value.connected)
            assertEquals("Wi-Fi Encrypted", manager.uiState.value.transportLabel)
            assertEquals("CarlosPC", manager.uiState.value.peerName)
            assertTrue("Server error: $serverErr", serverErr.isEmpty())
        } finally {
            runCatching { manager.stopAll() }
            runCatching { server.close() }
            serverThread.join(1000L)
        }
    }

    @Test
    fun wifiSessionRepliesToHeartbeatAndAutoReconnectsOnUnexpectedDrop() {
        val listener = TestListener()
        val bridge = TestBridge()
        val manager = NethrClientManager(
            listener = listener,
            bridge = bridge,
            usbListenPort = 0,
            enableDiscovery = false
        )
        val pin = "193847"
        val nonce = ByteArray(16) { (it + 3).toByte() }
        val server = ServerSocket(0)
        val port = server.localPort
        val acceptedCount = AtomicInteger(0)
        val hbAckSeen = AtomicInteger(0)

        val serverThread = Thread {
            try {
                while (acceptedCount.get() < 2) {
                    val client = server.accept()
                    val idx = acceptedCount.incrementAndGet()
                    client.use { c ->
                        val out = c.getOutputStream()
                        val inp = c.getInputStream()
                        val hello = NethrProto.serializeHello(
                            NethrProto.HelloPayload(55124, 0x1F, "nethrlink-desktop", "CarlosPC")
                        )
                        out.write(NethrProto.encodePacket(NethrProto.MsgType.HELLO, 1L, 100L, hello))
                        val chBuf = ByteBuffer.allocate(2 + nonce.size).order(ByteOrder.BIG_ENDIAN)
                            .putShort(nonce.size.toShort()).put(nonce).array()
                        out.write(NethrProto.encodePacket(NethrProto.MsgType.PAIR_CHALLENGE, 2L, 101L, chBuf))
                        out.flush()

                        val acc = ByteArray(4096)
                        var accLen = 0
                        var authed = false
                        var sessionKey: ByteArray? = null
                        while (true) {
                            val n = inp.read(acc, accLen, acc.size - accLen)
                            if (n <= 0) break
                            accLen += n
                            var off = 0
                            while (off < accLen) {
                                val (pkt, consumed) = NethrProto.tryDecode(acc, off, accLen - off)
                                if (consumed <= 0 || pkt == null) break
                                off += consumed
                                if (pkt.header.msgType == NethrProto.MsgType.PAIR_RESPONSE) {
                                    val buf = ByteBuffer.wrap(pkt.payload).order(ByteOrder.BIG_ENDIAN)
                                    val idLen = buf.short.toInt() and 0xFFFF
                                    val idBytes = ByteArray(idLen)
                                    buf.get(idBytes)
                                    sessionKey = NethrCrypto.hkdfSha256(
                                        nonce,
                                        pin.toByteArray(),
                                        "nethrlink-session-v1".toByteArray()
                                    )
                                    out.write(NethrProto.encodePacket(NethrProto.MsgType.PAIR_OK, 3L, 102L, ByteArray(0)))
                                    // Send encrypted heartbeat immediately after PAIR_OK
                                    val hbNonce = ByteArray(12).apply { this[3] = 4 }
                                    val aad = byteArrayOf(NethrProto.MsgType.HEARTBEAT.toByte(), NethrProto.VERSION.toByte())
                                    val encHb = NethrCrypto.aeadEncrypt(
                                        sessionKey!!, hbNonce, aad, NethrProto.serializeHeartbeat(9999L)
                                    )
                                    out.write(
                                        NethrProto.encodePacket(
                                            NethrProto.MsgType.HEARTBEAT, 4L, 103L, encHb, NethrProto.FLAG_ENCRYPTED
                                        )
                                    )
                                    out.flush()
                                    authed = true
                                } else if (pkt.header.msgType == NethrProto.MsgType.HEARTBEAT_ACK) {
                                    hbAckSeen.incrementAndGet()
                                    if (idx == 1 && authed) {
                                        // Simulate unexpected Wi-Fi drop without DISCONNECT frame
                                        return@use
                                    }
                                    if (idx == 2) {
                                        Thread.sleep(300L)
                                        return@Thread
                                    }
                                }
                            }
                            if (off > 0) {
                                System.arraycopy(acc, off, acc, 0, accLen - off)
                                accLen -= off
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }.apply { isDaemon = true; start() }

        try {
            manager.connectWifi("127.0.0.1", port, pin)
            val deadline = System.currentTimeMillis() + 6000L
            while (System.currentTimeMillis() < deadline && acceptedCount.get() < 2) {
                Thread.sleep(30L)
            }
            assertEquals("Expected automatic Wi-Fi reconnect after unexpected drop", 2, acceptedCount.get())
            assertTrue("Expected HEARTBEAT_ACK response", hbAckSeen.get() >= 1)
            val connDeadline = System.currentTimeMillis() + 3000L
            while (System.currentTimeMillis() < connDeadline && !manager.uiState.value.connected) {
                Thread.sleep(20L)
            }
            assertTrue(manager.uiState.value.connected)
        } finally {
            runCatching { manager.stopAll() }
            runCatching { server.close() }
            serverThread.join(1000L)
        }
    }

    @Test
    fun usbSessionDispatchesPointerButtonsAnd2DScrollFlagsAccurately() {
        val listener = TestListener()
        val manager = NethrClientManager(
            listener = listener,
            bridge = TestBridge(),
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
}
