package com.nethrlink.app

import com.nethrlink.app.crypto.NethrCrypto
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NethrProtoTest {
    @Test
    fun packetRoundTripMatchesWireFormat() {
        val hello = NethrProto.serializeHello(
            NethrProto.HelloPayload(
                udpPort = 55124,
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
        assertEquals(55124, decoded.udpPort)
    }

    @Test
    fun pairingUriAndAeadRoundTrip() {
        val parsed = NethrCrypto.parsePairingUri(
            "nethrlink://pair?host=192.168.1.42&port=55123&pin=482910&token=abcd"
        )
        assertNotNull(parsed)
        assertEquals("192.168.1.42", parsed!!.host)
        assertEquals(55123, parsed.port)
        assertEquals("482910", parsed.pin)

        val key = ByteArray(32) { it.toByte() }
        val nonce = ByteArray(12) { (it + 1).toByte() }
        val aad = byteArrayOf(0x10, 0x01)
        val pt = "NethrLink Kotlin AEAD".toByteArray()
        val ct = NethrCrypto.aeadEncrypt(key, nonce, aad, pt)
        val dec = NethrCrypto.aeadDecrypt(key, nonce, aad, ct)
        assertNotNull(dec)
        assertArrayEquals(pt, dec)

        // Tamper tag
        ct[ct.size - 1] = (ct[ct.size - 1].toInt() xor 0xFF).toByte()
        assertNull(NethrCrypto.aeadDecrypt(key, nonce, aad, ct))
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
    }
}
