package com.nethrlink.app

import com.nethrlink.app.net.FileTransferHelper
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NethrProtoTest {
    @Test
    fun packetRoundTripMatchesWireFormat() {
        val hello = NethrProto.serializeHello(
            NethrProto.HelloPayload(
                capabilities = 0x0F,
                deviceId = "pixel-8",
                deviceName = "Pixel 8"
            )
        )
        val wire = NethrProto.encodePacket(NethrProto.MsgType.HELLO, 7L, 999999L, hello)
        val (pkt, consumed) = NethrProto.tryDecode(wire, 0, wire.size)
        assertEquals(wire.size, consumed)
        assertNotNull(pkt)
        assertEquals(NethrProto.MAGIC, pkt!!.header.magic)
        assertEquals(7L, pkt.header.seq)
        val decoded = NethrProto.deserializeHello(pkt.payload)
        assertNotNull(decoded)
        assertEquals("pixel-8", decoded!!.deviceId)
        assertEquals(0x0F, decoded.capabilities)
    }

    @Test
    fun fileTransferPacketsRoundTripCleanly() {
        val offer = NethrProto.FileOfferPayload(
            transferId = 99L,
            fileSize = 123456L,
            chunkSize = 8192,
            flags = 2,
            fileName = "photo.png",
            mimeType = "image/png"
        )
        val decOffer = NethrProto.deserializeFileOffer(NethrProto.serializeFileOffer(offer))
        assertNotNull(decOffer)
        assertEquals(99L, decOffer!!.transferId)
        assertEquals(123456L, decOffer.fileSize)
        assertEquals("photo.png", decOffer.fileName)
        assertEquals("image/png", decOffer.mimeType)

        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val decChunk = NethrProto.deserializeFileChunk(
            NethrProto.serializeFileChunk(NethrProto.FileChunkPayload(99L, 8192L, payload))
        )
        assertNotNull(decChunk)
        assertEquals(99L, decChunk!!.transferId)
        assertEquals(8192L, decChunk.offset)
        assertArrayEquals(payload, decChunk.data)

        val sha = ByteArray(32) { it.toByte() }
        val decComp = NethrProto.deserializeFileComplete(
            NethrProto.serializeFileComplete(NethrProto.FileCompletePayload(99L, 5L, sha))
        )
        assertNotNull(decComp)
        assertArrayEquals(sha, decComp!!.sha256)

        val decAck = NethrProto.deserializeFileAck(
            NethrProto.serializeFileAck(
                NethrProto.FileAckPayload(99L, NethrProto.FileAckStatus.COMPLETED, 5L, "Saved")
            )
        )
        assertNotNull(decAck)
        assertEquals(NethrProto.FileAckStatus.COMPLETED, decAck!!.status)
        assertEquals("Saved", decAck.message)
    }

    @Test
    fun pointerScrollDecodesLegacyAndDiscreteWheelFlags() {
        val legacy = byteArrayOf(
            0x00, 0x00,             // deltaX = 0
            0xFF.toByte(), 0x88.toByte(), // deltaY = -120
            0x80.toByte(), 0x00,    // normX = 32768
            0x40, 0x00              // normY = 16384
        )
        val decLegacy = NethrProto.deserializePointerScroll(legacy)
        assertNotNull(decLegacy)
        assertEquals(-120, decLegacy!!.deltaY)
        assertEquals(0, decLegacy.flags)

        val flagged = legacy + byteArrayOf(NethrProto.SCROLL_FLAG_DISCRETE_WHEEL.toByte())
        val decFlagged = NethrProto.deserializePointerScroll(flagged)
        assertNotNull(decFlagged)
        assertEquals(-120, decFlagged!!.deltaY)
        assertEquals(NethrProto.SCROLL_FLAG_DISCRETE_WHEEL, decFlagged.flags)

        val pinchFrame = legacy.copyOf().also {
            // Append pinch + discrete flags
        } + byteArrayOf((NethrProto.SCROLL_FLAG_DISCRETE_WHEEL or NethrProto.SCROLL_FLAG_PINCH_ZOOM).toByte())
        val decPinch = NethrProto.deserializePointerScroll(pinchFrame)
        assertNotNull(decPinch)
        assertEquals(NethrProto.SCROLL_FLAG_DISCRETE_WHEEL or NethrProto.SCROLL_FLAG_PINCH_ZOOM, decPinch!!.flags)

        val twoFrame = legacy + byteArrayOf(NethrProto.SCROLL_FLAG_TWO_FINGER.toByte())
        val decTwo = NethrProto.deserializePointerScroll(twoFrame)
        assertNotNull(decTwo)
        assertEquals(NethrProto.SCROLL_FLAG_TWO_FINGER, decTwo!!.flags)
    }

    @Test
    fun pointerMoveAndButtonPayloadsDecodeAcrossFullNormalizedRange() {
        val mvPayload = java.nio.ByteBuffer.allocate(9).order(java.nio.ByteOrder.BIG_ENDIAN)
            .putShort(65535.toShort())
            .putShort(0.toShort())
            .putShort((-12).toShort())
            .putShort(25.toShort())
            .put(1.toByte())
            .array()
        val decMv = NethrProto.deserializePointerMove(mvPayload)
        assertNotNull(decMv)
        assertEquals(65535, decMv!!.normX)
        assertEquals(0, decMv.normY)
        assertEquals(-12, decMv.dxPx)
        assertEquals(25, decMv.dyPx)
        assertEquals(1, decMv.visible)
    }

    @Test
    fun heartbeatAndFileCancelPacketsRoundTripCleanly() {
        val hbWire = NethrProto.serializeHeartbeat(987654321L)
        assertEquals(987654321L, NethrProto.deserializeHeartbeat(hbWire))

        val fcWire = NethrProto.encodePacket(
            NethrProto.MsgType.FILE_CANCEL,
            5L,
            200L,
            ByteArray(4).also {
                java.nio.ByteBuffer.wrap(it).order(java.nio.ByteOrder.BIG_ENDIAN).putInt(17)
            }
        )
        val (pkt, consumed) = NethrProto.tryDecode(fcWire, 0, fcWire.size)
        assertEquals(fcWire.size, consumed)
        assertEquals(NethrProto.MsgType.FILE_CANCEL, pkt?.header?.msgType)
    }

    @Test
    fun partialBufferReturnsZeroConsumedAndCorruptMagicReturnsNegativeOne() {
        val hb = NethrProto.encodePacket(NethrProto.MsgType.HEARTBEAT, 1L, 10L)
        val (nullPkt, zero) = NethrProto.tryDecode(hb, 0, 5)
        assertEquals(null, nullPkt)
        assertEquals(0, zero)

        val bad = byteArrayOf(0x00, 0x00) + hb.copyOfRange(2, hb.size)
        val (badPkt, neg) = NethrProto.tryDecode(bad, 0, bad.size)
        assertEquals(null, badPkt)
        assertEquals(-1, neg)
    }

    @Test
    fun serializeDisplayMetricsEncodesExpectedTenByteFrame() {
        val raw = NethrProto.serializeDisplayMetrics(
            NethrProto.DisplayMetricsPayload(
                widthPx = 800,
                heightPx = 1340,
                densityDpi = 213,
                orientation = 90,
                batteryPct = 85,
                active = 1
            )
        )
        assertEquals(10, raw.size)
        val buf = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.BIG_ENDIAN)
        assertEquals(800, buf.short.toInt() and 0xFFFF)
        assertEquals(1340, buf.short.toInt() and 0xFFFF)
        assertEquals(213, buf.short.toInt() and 0xFFFF)
        assertEquals(90, buf.short.toInt() and 0xFFFF)
        assertEquals(85, buf.get().toInt() and 0xFF)
        assertEquals(1, buf.get().toInt() and 0xFF)
    }

    @Test
    fun pointerScrollDecodesNegativeAndPositiveHorizontalDeltas() {
        val buf = java.nio.ByteBuffer.allocate(9).order(java.nio.ByteOrder.BIG_ENDIAN)
            .putShort((-480).toShort())
            .putShort(0.toShort())
            .putShort(32768.toShort())
            .putShort(32768.toShort())
            .put(0.toByte())
            .array()
        val dec = NethrProto.deserializePointerScroll(buf)
        assertNotNull(dec)
        assertEquals(-480, dec!!.deltaX)
        assertEquals(0, dec.deltaY)
        assertEquals(32768, dec.normX)
        assertEquals(0, dec.flags)
    }

    @Test
    fun pointerScrollRejectsTruncatedPayloads() {
        assertEquals(null, NethrProto.deserializePointerScroll(ByteArray(7)))
    }

    @Test
    fun pointerButtonDecodesButtonIdsAndPressedFlag() {
        val raw = java.nio.ByteBuffer.allocate(6).order(java.nio.ByteOrder.BIG_ENDIAN)
            .put(3.toByte())
            .put(1.toByte())
            .putShort(12345.toShort())
            .putShort(54321.toShort())
            .array()
        val dec = NethrProto.deserializePointerButton(raw)
        assertNotNull(dec)
        assertEquals(3, dec!!.button)
        assertEquals(true, dec.pressed)
        assertEquals(12345, dec.normX)
        assertEquals(54321, dec.normY)
    }

    @Test
    fun keyEventDecodesSmpUnicodeAndModifierMask() {
        val raw = java.nio.ByteBuffer.allocate(8).order(java.nio.ByteOrder.BIG_ENDIAN)
            .putShort(40.toShort())
            .put(1.toByte())
            .put(0x03.toByte())
            .putInt(0x1F680)
            .array()
        val dec = NethrProto.deserializeKeyEvent(raw)
        assertNotNull(dec)
        assertEquals(40, dec!!.keyCode)
        assertEquals(true, dec.pressed)
        assertEquals(0x03, dec.modifiers)
        assertEquals(0x1F680, dec.unicodeCp)
    }

    @Test
    fun textPayloadRoundTripsMultibyteUtf8Strings() {
        val raw = NethrProto.serializeText("NethrLink ✓ café 🚀")
        assertEquals("NethrLink ✓ café 🚀", NethrProto.deserializeText(raw))
    }

    @Test
    fun tryDecodeRejectsUnsupportedProtocolVersion() {
        val wire = NethrProto.encodePacket(NethrProto.MsgType.HEARTBEAT, 1L, 1L)
        wire[2] = 99.toByte()
        val (pkt, consumed) = NethrProto.tryDecode(wire, 0, wire.size)
        assertEquals(null, pkt)
        assertEquals(-1, consumed)
    }

    @Test
    fun tryDecodeHandlesNonZeroBufferOffset() {
        val wire = NethrProto.encodePacket(NethrProto.MsgType.HEARTBEAT, 11L, 22L)
        val padded = byteArrayOf(0x11, 0x22, 0x33) + wire
        val (pkt, consumed) = NethrProto.tryDecode(padded, 3, wire.size)
        assertEquals(wire.size, consumed)
        assertEquals(11L, pkt?.header?.seq)
    }

    @Test
    fun textDeserializerRejectsTruncatedLengthPrefix() {
        val bad = byteArrayOf(0x00, 0x10, 0x41, 0x42)
        assertEquals(null, NethrProto.deserializeText(bad))
    }

    @Test
    fun encodePacketRejectsOversizedPayloadAndTextClampPreservesUtf8() {
        var threw = false
        try {
            NethrProto.encodePacket(NethrProto.MsgType.TEXT_UTF8, 1L, 1L, ByteArray(NethrProto.MAX_PAYLOAD_SIZE + 1))
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertEquals(true, threw)

        val str = "a".repeat(4095) + "\u00E9"
        val raw = NethrProto.serializeText(str)
        assertEquals("a".repeat(4095), NethrProto.deserializeText(raw))

        val (pkt, consumed) = NethrProto.tryDecode(ByteArray(24), 20, 10)
        assertEquals(null, pkt)
        assertEquals(-1, consumed)
    }

    @Test
    fun cursorStyleRoundTripsAndEnforcesLastWriterWinsWithScope() {
        val src = NethrProto.CursorStylePayload(
            fillArgb = 0xFFC084FC.toInt(),
            borderArgb = 0xFF000000.toInt(),
            revision = 1735600000123L,
            originId = "desktop-linux",
            scope = "global"
        )
        val wire = NethrProto.serializeCursorStyle(src)
        val dec = NethrProto.deserializeCursorStyle(wire)
        assertNotNull(dec)
        assertEquals(src, dec)

        val older = NethrProto.CursorStylePayload(revision = 100L, originId = "z")
        val newer = NethrProto.CursorStylePayload(revision = 101L, originId = "a")
        assertEquals(true, NethrProto.cursorStyleShouldApply(older, newer, "dev-1"))
        assertEquals(false, NethrProto.cursorStyleShouldApply(newer, older, "dev-1"))

        val tieA = NethrProto.CursorStylePayload(revision = 100L, originId = "a")
        val tieB = NethrProto.CursorStylePayload(revision = 100L, originId = "b")
        assertEquals(true, NethrProto.cursorStyleShouldApply(tieA, tieB, "dev-1"))
        assertEquals(false, NethrProto.cursorStyleShouldApply(tieB, tieA, "dev-1"))
        assertEquals(false, NethrProto.cursorStyleShouldApply(tieB, tieB, "dev-1"))

        val scoped = NethrProto.CursorStylePayload(revision = 200L, originId = "d", scope = "dev-2")
        assertEquals(false, NethrProto.cursorStyleShouldApply(older, scoped, "dev-1"))
        assertEquals(true, NethrProto.cursorStyleShouldApply(older, scoped, "dev-2"))
    }

    @Test
    fun fileTransferGuardrailsSanitizeTraversalAndClassifySafety() {
        assertEquals("passwd", FileTransferHelper.sanitizeFileName("../../etc/passwd"))
        assertEquals("_CON.txt", FileTransferHelper.sanitizeFileName("CON.txt"))
        assertEquals("bad_name_.pdf", FileTransferHelper.sanitizeFileName("bad:name?.pdf  "))
        assertEquals("nethrlink_file", FileTransferHelper.sanitizeFileName(".."))

        assertEquals(FileTransferHelper.FileSafetyLevel.SAFE, FileTransferHelper.classifyFile("notes.txt", "text/plain").level)
        assertEquals(FileTransferHelper.FileSafetyLevel.WARNING, FileTransferHelper.classifyFile("app.apk", "application/octet-stream").level)
        assertEquals(FileTransferHelper.FileSafetyLevel.BLOCKED, FileTransferHelper.classifyFile("", "application/octet-stream").level)
    }
}
