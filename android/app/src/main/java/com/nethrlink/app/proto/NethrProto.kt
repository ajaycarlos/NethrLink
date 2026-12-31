package com.nethrlink.app.proto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

object NethrProto {
    const val MAGIC: Int = 0x4E4C
    const val VERSION: Int = 1
    const val HEADER_SIZE: Int = 20
    const val MAX_PAYLOAD_SIZE: Int = 16384

    const val FLAG_ACK_REQ: Int = 1 shl 1

    object MsgType {
        const val HELLO = 0x01
        const val HELLO_ACK = 0x02
        const val DISPLAY_METRICS = 0x07
        const val POINTER_MOVE = 0x10
        const val POINTER_BUTTON = 0x11
        const val POINTER_SCROLL = 0x12
        const val KEY_EVENT = 0x13
        const val TEXT_UTF8 = 0x14
        const val CLIPBOARD_SYNC = 0x15
        const val RELEASE_ALL = 0x16
        const val CURSOR_STYLE = 0x17
        const val HEARTBEAT = 0x20
        const val HEARTBEAT_ACK = 0x21
        const val DISCONNECT = 0x30
        const val FILE_OFFER = 0x40
        const val FILE_CHUNK = 0x41
        const val FILE_COMPLETE = 0x42
        const val FILE_ACK = 0x43
        const val FILE_CANCEL = 0x44
    }

    object FileAckStatus {
        const val ACCEPTED = 0
        const val PROGRESS = 1
        const val COMPLETED = 2
        const val ERROR = 3
        const val CANCELLED = 4
    }

    data class Header(
        val magic: Int,
        val version: Int,
        val flags: Int,
        val msgType: Int,
        val reserved: Int,
        val payloadLen: Int,
        val seq: Long,
        val timestampUs: Long
    )

    data class Packet(val header: Header, val payload: ByteArray)

    data class HelloPayload(
        val capabilities: Int,
        val deviceId: String,
        val deviceName: String
    )

    data class DisplayMetricsPayload(
        val widthPx: Int,
        val heightPx: Int,
        val densityDpi: Int,
        val orientation: Int,
        val batteryPct: Int,
        val active: Int
    )

    data class PointerMovePayload(
        val normX: Int,
        val normY: Int,
        val dxPx: Int,
        val dyPx: Int,
        val visible: Int
    )

    data class PointerButtonPayload(
        val button: Int,
        val pressed: Boolean,
        val normX: Int,
        val normY: Int
    )

    const val SCROLL_FLAG_DISCRETE_WHEEL = 0x01
    const val SCROLL_FLAG_PINCH_ZOOM = 0x02
    const val SCROLL_FLAG_TWO_FINGER = 0x04

    data class PointerScrollPayload(
        val deltaX: Int,
        val deltaY: Int,
        val normX: Int,
        val normY: Int,
        val flags: Int = 0
    )

    data class KeyEventPayload(
        val keyCode: Int,
        val pressed: Boolean,
        val modifiers: Int,
        val unicodeCp: Int
    )

    const val DEFAULT_CURSOR_FILL_ARGB: Int = 0xFFFFFFFF.toInt()
    const val DEFAULT_CURSOR_BORDER_ARGB: Int = 0xFF000000.toInt()
    const val MAX_TRANSFER_FILE_BYTES: Long = 512L * 1024L * 1024L // 512 MiB

    data class CursorStylePayload(
        val fillArgb: Int = DEFAULT_CURSOR_FILL_ARGB,
        val borderArgb: Int = DEFAULT_CURSOR_BORDER_ARGB,
        val revision: Long = 0L,
        val originId: String = "",
        val scope: String = "global"
    )

    fun cursorStyleShouldApply(
        current: CursorStylePayload,
        incoming: CursorStylePayload,
        localDeviceId: String = ""
    ): Boolean {
        val scopeMatches = incoming.scope.isEmpty() ||
            incoming.scope == "global" ||
            (localDeviceId.isNotEmpty() && incoming.scope == localDeviceId)
        if (!scopeMatches) return false
        if (incoming.revision > current.revision) return true
        if (incoming.revision < current.revision) return false
        return incoming.originId > current.originId
    }

    data class FileOfferPayload(
        val transferId: Long,
        val fileSize: Long,
        val chunkSize: Int,
        val flags: Int,
        val fileName: String,
        val mimeType: String
    )

    data class FileChunkPayload(
        val transferId: Long,
        val offset: Long,
        val data: ByteArray
    )

    data class FileCompletePayload(
        val transferId: Long,
        val totalBytes: Long,
        val sha256: ByteArray
    )

    data class FileAckPayload(
        val transferId: Long,
        val status: Int,
        val bytesReceived: Long,
        val message: String
    )

    data class FileCancelPayload(
        val transferId: Long,
        val reason: String
    )

    private fun utf8PrefixMaxBytes(text: String, maxBytes: Int = 4096): ByteArray {
        val raw = text.toByteArray(StandardCharsets.UTF_8)
        if (raw.size <= maxBytes) return raw
        var end = maxBytes
        while (end > 0 && (raw[end].toInt() and 0xC0) == 0x80) {
            --end
        }
        return raw.copyOf(end)
    }

    fun encodePacket(
        msgType: Int,
        seq: Long,
        timestampUs: Long,
        payload: ByteArray = ByteArray(0),
        flags: Int = 0
    ): ByteArray {
        require(payload.size <= MAX_PAYLOAD_SIZE) {
            "Payload exceeds MAX_PAYLOAD_SIZE (${payload.size} > $MAX_PAYLOAD_SIZE)"
        }
        val buf = ByteBuffer.allocate(HEADER_SIZE + payload.size).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(MAGIC.toShort())
        buf.put(VERSION.toByte())
        buf.put(flags.toByte())
        buf.put(msgType.toByte())
        buf.put(0.toByte())
        buf.putShort(payload.size.toShort())
        buf.putInt(seq.toInt())
        buf.putLong(timestampUs)
        buf.put(payload)
        return buf.array()
    }

    fun tryDecode(data: ByteArray, offset: Int, length: Int): Pair<Packet?, Int> {
        if (offset < 0 || length < 0 || offset > data.size - length) return Pair(null, -1)
        if (length < HEADER_SIZE) return Pair(null, 0)
        val buf = ByteBuffer.wrap(data, offset, length).order(ByteOrder.BIG_ENDIAN)
        val magic = buf.short.toInt() and 0xFFFF
        val version = buf.get().toInt() and 0xFF
        val flags = buf.get().toInt() and 0xFF
        val msgType = buf.get().toInt() and 0xFF
        val reserved = buf.get().toInt() and 0xFF
        val payloadLen = buf.short.toInt() and 0xFFFF
        val seq = buf.int.toLong() and 0xFFFFFFFFL
        val ts = buf.long

        if (magic != MAGIC || version != VERSION || payloadLen > MAX_PAYLOAD_SIZE) {
            return Pair(null, -1)
        }
        if (length < HEADER_SIZE + payloadLen) {
            return Pair(null, 0)
        }
        val payload = ByteArray(payloadLen)
        buf.get(payload)
        return Pair(
            Packet(Header(magic, version, flags, msgType, reserved, payloadLen, seq, ts), payload),
            HEADER_SIZE + payloadLen
        )
    }

    fun serializeHello(p: HelloPayload): ByteArray {
        val idBytes = utf8PrefixMaxBytes(p.deviceId)
        val nameBytes = utf8PrefixMaxBytes(p.deviceName)
        val buf = ByteBuffer.allocate(4 + 2 + idBytes.size + 2 + nameBytes.size).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.capabilities)
        buf.putShort(idBytes.size.toShort())
        buf.put(idBytes)
        buf.putShort(nameBytes.size.toShort())
        buf.put(nameBytes)
        return buf.array()
    }

    fun deserializeHello(payload: ByteArray): HelloPayload? {
        if (payload.size < 8) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val caps = buf.int
        val idLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < idLen + 2) return null
        val idBytes = ByteArray(idLen)
        buf.get(idBytes)
        val nameLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < nameLen) return null
        val nameBytes = ByteArray(nameLen)
        buf.get(nameBytes)
        return HelloPayload(
            caps,
            String(idBytes, StandardCharsets.UTF_8),
            String(nameBytes, StandardCharsets.UTF_8)
        )
    }

    fun serializeDisplayMetrics(m: DisplayMetricsPayload): ByteArray {
        val buf = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(m.widthPx.toShort())
        buf.putShort(m.heightPx.toShort())
        buf.putShort(m.densityDpi.toShort())
        buf.putShort(m.orientation.toShort())
        buf.put(m.batteryPct.toByte())
        buf.put(m.active.toByte())
        return buf.array()
    }

    fun deserializePointerMove(payload: ByteArray): PointerMovePayload? {
        if (payload.size < 9) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        return PointerMovePayload(
            normX = buf.short.toInt() and 0xFFFF,
            normY = buf.short.toInt() and 0xFFFF,
            dxPx = buf.short.toInt(),
            dyPx = buf.short.toInt(),
            visible = buf.get().toInt() and 0xFF
        )
    }

    fun deserializePointerButton(payload: ByteArray): PointerButtonPayload? {
        if (payload.size < 6) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        return PointerButtonPayload(
            button = buf.get().toInt() and 0xFF,
            pressed = buf.get().toInt() != 0,
            normX = buf.short.toInt() and 0xFFFF,
            normY = buf.short.toInt() and 0xFFFF
        )
    }

    fun deserializePointerScroll(payload: ByteArray): PointerScrollPayload? {
        if (payload.size < 8) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        return PointerScrollPayload(
            deltaX = buf.short.toInt(),
            deltaY = buf.short.toInt(),
            normX = buf.short.toInt() and 0xFFFF,
            normY = buf.short.toInt() and 0xFFFF,
            flags = if (payload.size >= 9) (buf.get().toInt() and 0xFF) else 0
        )
    }

    fun deserializeKeyEvent(payload: ByteArray): KeyEventPayload? {
        if (payload.size < 8) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        return KeyEventPayload(
            keyCode = buf.short.toInt() and 0xFFFF,
            pressed = buf.get().toInt() != 0,
            modifiers = buf.get().toInt() and 0xFF,
            unicodeCp = buf.int
        )
    }

    fun serializeText(text: String): ByteArray {
        val bytes = utf8PrefixMaxBytes(text)
        val buf = ByteBuffer.allocate(2 + bytes.size).order(ByteOrder.BIG_ENDIAN)
        buf.putShort(bytes.size.toShort())
        buf.put(bytes)
        return buf.array()
    }

    fun deserializeText(payload: ByteArray): String? {
        if (payload.size < 2) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val len = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < len) return null
        val bytes = ByteArray(len)
        buf.get(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    fun serializeCursorStyle(p: CursorStylePayload): ByteArray {
        val originBytes = utf8PrefixMaxBytes(p.originId)
        val scopeBytes = utf8PrefixMaxBytes(p.scope.ifEmpty { "global" })
        val buf = ByteBuffer.allocate(4 + 4 + 8 + 2 + originBytes.size + 2 + scopeBytes.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.fillArgb)
        buf.putInt(p.borderArgb)
        buf.putLong(p.revision)
        buf.putShort(originBytes.size.toShort())
        buf.put(originBytes)
        buf.putShort(scopeBytes.size.toShort())
        buf.put(scopeBytes)
        return buf.array()
    }

    fun deserializeCursorStyle(payload: ByteArray): CursorStylePayload? {
        if (payload.size < 20) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val fillArgb = buf.int
        val borderArgb = buf.int
        val revision = buf.long
        val originLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < originLen + 2) return null
        val originBytes = ByteArray(originLen)
        buf.get(originBytes)
        val scopeLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < scopeLen) return null
        val scopeBytes = ByteArray(scopeLen)
        buf.get(scopeBytes)
        val scope = String(scopeBytes, StandardCharsets.UTF_8).ifEmpty { "global" }
        return CursorStylePayload(
            fillArgb = fillArgb,
            borderArgb = borderArgb,
            revision = revision,
            originId = String(originBytes, StandardCharsets.UTF_8),
            scope = scope
        )
    }

    fun serializeHeartbeat(sendTimestampUs: Long): ByteArray {
        return ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(sendTimestampUs).array()
    }

    fun deserializeHeartbeat(payload: ByteArray): Long? {
        if (payload.size < 8) return null
        return ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN).long
    }

    fun serializeFileOffer(p: FileOfferPayload): ByteArray {
        val nameBytes = utf8PrefixMaxBytes(p.fileName)
        val mimeBytes = utf8PrefixMaxBytes(p.mimeType)
        val buf = ByteBuffer.allocate(4 + 8 + 4 + 2 + 2 + nameBytes.size + 2 + mimeBytes.size)
            .order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.transferId.toInt())
        buf.putLong(p.fileSize)
        buf.putInt(p.chunkSize)
        buf.putShort(p.flags.toShort())
        buf.putShort(nameBytes.size.toShort())
        buf.put(nameBytes)
        buf.putShort(mimeBytes.size.toShort())
        buf.put(mimeBytes)
        return buf.array()
    }

    fun deserializeFileOffer(payload: ByteArray): FileOfferPayload? {
        if (payload.size < 22) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val transferId = buf.int.toLong() and 0xFFFFFFFFL
        val fileSize = buf.long
        val chunkSize = buf.int
        val flags = buf.short.toInt() and 0xFFFF
        val nameLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < nameLen + 2) return null
        val nameBytes = ByteArray(nameLen)
        buf.get(nameBytes)
        val mimeLen = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < mimeLen) return null
        val mimeBytes = ByteArray(mimeLen)
        buf.get(mimeBytes)
        return FileOfferPayload(
            transferId = transferId,
            fileSize = fileSize,
            chunkSize = chunkSize,
            flags = flags,
            fileName = String(nameBytes, StandardCharsets.UTF_8),
            mimeType = String(mimeBytes, StandardCharsets.UTF_8)
        )
    }

    fun serializeFileChunk(p: FileChunkPayload): ByteArray {
        val len = p.data.size.coerceAtMost(MAX_PAYLOAD_SIZE - 16)
        val buf = ByteBuffer.allocate(4 + 8 + 2 + len).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.transferId.toInt())
        buf.putLong(p.offset)
        buf.putShort(len.toShort())
        buf.put(p.data, 0, len)
        return buf.array()
    }

    fun deserializeFileChunk(payload: ByteArray): FileChunkPayload? {
        if (payload.size < 14) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val transferId = buf.int.toLong() and 0xFFFFFFFFL
        val offset = buf.long
        val len = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < len) return null
        val bytes = ByteArray(len)
        buf.get(bytes)
        return FileChunkPayload(transferId, offset, bytes)
    }

    fun serializeFileComplete(p: FileCompletePayload): ByteArray {
        val len = p.sha256.size.coerceAtMost(64)
        val buf = ByteBuffer.allocate(4 + 8 + 2 + len).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.transferId.toInt())
        buf.putLong(p.totalBytes)
        buf.putShort(len.toShort())
        buf.put(p.sha256, 0, len)
        return buf.array()
    }

    fun deserializeFileComplete(payload: ByteArray): FileCompletePayload? {
        if (payload.size < 14) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val transferId = buf.int.toLong() and 0xFFFFFFFFL
        val totalBytes = buf.long
        val len = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < len) return null
        val sha = ByteArray(len)
        buf.get(sha)
        return FileCompletePayload(transferId, totalBytes, sha)
    }

    fun serializeFileAck(p: FileAckPayload): ByteArray {
        val msgBytes = utf8PrefixMaxBytes(p.message)
        val buf = ByteBuffer.allocate(4 + 1 + 8 + 2 + msgBytes.size).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.transferId.toInt())
        buf.put(p.status.toByte())
        buf.putLong(p.bytesReceived)
        buf.putShort(msgBytes.size.toShort())
        buf.put(msgBytes)
        return buf.array()
    }

    fun deserializeFileAck(payload: ByteArray): FileAckPayload? {
        if (payload.size < 15) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val transferId = buf.int.toLong() and 0xFFFFFFFFL
        val status = buf.get().toInt() and 0xFF
        val bytesReceived = buf.long
        val len = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < len) return null
        val msgBytes = ByteArray(len)
        buf.get(msgBytes)
        return FileAckPayload(transferId, status, bytesReceived, String(msgBytes, StandardCharsets.UTF_8))
    }

    fun serializeFileCancel(p: FileCancelPayload): ByteArray {
        val msgBytes = utf8PrefixMaxBytes(p.reason)
        val buf = ByteBuffer.allocate(4 + 2 + msgBytes.size).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(p.transferId.toInt())
        buf.putShort(msgBytes.size.toShort())
        buf.put(msgBytes)
        return buf.array()
    }

    fun deserializeFileCancel(payload: ByteArray): FileCancelPayload? {
        if (payload.size < 6) return null
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.BIG_ENDIAN)
        val transferId = buf.int.toLong() and 0xFFFFFFFFL
        val len = buf.short.toInt() and 0xFFFF
        if (buf.remaining() < len) return null
        val msgBytes = ByteArray(len)
        buf.get(msgBytes)
        return FileCancelPayload(transferId, String(msgBytes, StandardCharsets.UTF_8))
    }
}
