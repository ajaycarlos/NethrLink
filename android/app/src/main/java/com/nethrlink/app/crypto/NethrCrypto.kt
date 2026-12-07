package com.nethrlink.app.crypto

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object NethrCrypto {
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    fun computePairingProof(pin: String, challengeNonce: ByteArray, deviceId: String): ByteArray {
        val idBytes = deviceId.toByteArray(StandardCharsets.UTF_8)
        val msg = ByteArray(challengeNonce.size + idBytes.size)
        System.arraycopy(challengeNonce, 0, msg, 0, challengeNonce.size)
        System.arraycopy(idBytes, 0, msg, challengeNonce.size, idBytes.size)
        return hmacSha256(pin.toByteArray(StandardCharsets.UTF_8), msg)
    }

    fun hkdfSha256(salt: ByteArray, ikm: ByteArray, info: ByteArray): ByteArray {
        val prk = hmacSha256(if (salt.isEmpty()) ByteArray(32) else salt, ikm)
        val tIn = ByteArray(info.size + 1)
        System.arraycopy(info, 0, tIn, 0, info.size)
        tIn[info.size] = 0x01
        return hmacSha256(prk, tIn)
    }

    fun aeadEncrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray {
        return try {
            val cipher = Cipher.getInstance("ChaCha20-Poly1305")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "ChaCha20"), IvParameterSpec(nonce))
            if (aad.isNotEmpty()) cipher.updateAAD(aad)
            cipher.doFinal(plaintext)
        } catch (_: Exception) {
            pureChaCha20Poly1305Encrypt(key, nonce, aad, plaintext)
        }
    }

    fun aeadDecrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertextAndTag: ByteArray): ByteArray? {
        return try {
            val cipher = Cipher.getInstance("ChaCha20-Poly1305")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "ChaCha20"), IvParameterSpec(nonce))
            if (aad.isNotEmpty()) cipher.updateAAD(aad)
            cipher.doFinal(ciphertextAndTag)
        } catch (_: javax.crypto.AEADBadTagException) {
            null
        } catch (_: Exception) {
            pureChaCha20Poly1305Decrypt(key, nonce, aad, ciphertextAndTag)
        }
    }

    private fun rotl32(v: Int, n: Int): Int = (v shl n) or (v ushr (32 - n))

    private fun quarterRound(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] += s[b]; s[d] = rotl32(s[d] xor s[a], 16)
        s[c] += s[d]; s[b] = rotl32(s[b] xor s[c], 12)
        s[a] += s[b]; s[d] = rotl32(s[d] xor s[a], 8)
        s[c] += s[d]; s[b] = rotl32(s[b] xor s[c], 7)
    }

    private fun chachaBlock(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        val kb = ByteBuffer.wrap(key).order(ByteOrder.LITTLE_ENDIAN)
        val nb = ByteBuffer.wrap(nonce).order(ByteOrder.LITTLE_ENDIAN)
        val state = intArrayOf(
            0x61707865, 0x3320646e, 0x79622d32, 0x6b206574,
            kb.int, kb.int, kb.int, kb.int,
            kb.int, kb.int, kb.int, kb.int,
            counter, nb.int, nb.int, nb.int
        )
        val w = state.clone()
        repeat(10) {
            quarterRound(w, 0, 4, 8, 12); quarterRound(w, 1, 5, 9, 13)
            quarterRound(w, 2, 6, 10, 14); quarterRound(w, 3, 7, 11, 15)
            quarterRound(w, 0, 5, 10, 15); quarterRound(w, 1, 6, 11, 12)
            quarterRound(w, 2, 7, 8, 13); quarterRound(w, 3, 4, 9, 14)
        }
        val out = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 16) out.putInt(w[i] + state[i])
        return out.array()
    }

    private fun chachaXor(key: ByteArray, counter0: Int, nonce: ByteArray, input: ByteArray): ByteArray {
        val out = ByteArray(input.size)
        var counter = counter0
        var offset = 0
        while (offset < input.size) {
            val ks = chachaBlock(key, counter++, nonce)
            val chunk = minOf(64, input.size - offset)
            for (i in 0 until chunk) out[offset + i] = (input[offset + i].toInt() xor ks[i].toInt()).toByte()
            offset += chunk
        }
        return out
    }

    private fun poly1305Tag(otk: ByteArray, aad: ByteArray, ct: ByteArray): ByteArray {
        val rBytes = otk.copyOfRange(0, 16)
        rBytes[3] = (rBytes[3].toInt() and 15).toByte()
        rBytes[7] = (rBytes[7].toInt() and 15).toByte()
        rBytes[11] = (rBytes[11].toInt() and 15).toByte()
        rBytes[15] = (rBytes[15].toInt() and 15).toByte()
        rBytes[4] = (rBytes[4].toInt() and 252).toByte()
        rBytes[8] = (rBytes[8].toInt() and 252).toByte()
        rBytes[12] = (rBytes[12].toInt() and 252).toByte()

        val p = (java.math.BigInteger.ONE shl 130).subtract(java.math.BigInteger.valueOf(5))
        fun leToBig(b: ByteArray): java.math.BigInteger = java.math.BigInteger(1, b.reversedArray())

        val r = leToBig(rBytes)
        val s = leToBig(otk.copyOfRange(16, 32))
        var acc = java.math.BigInteger.ZERO

        fun feed(chunk: ByteArray) {
            var pos = 0
            while (pos < chunk.size) {
                val end = minOf(chunk.size, pos + 16)
                val block = chunk.copyOfRange(pos, end)
                val padded = ByteArray(block.size + 1)
                System.arraycopy(block, 0, padded, 0, block.size)
                padded[block.size] = 1
                acc = acc.add(leToBig(padded)).multiply(r).mod(p)
                pos = end
            }
        }

        val aadPad = if (aad.size % 16 == 0) aad else aad + ByteArray(16 - (aad.size % 16))
        val ctPad = if (ct.size % 16 == 0) ct else ct + ByteArray(16 - (ct.size % 16))
        val lens = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putLong(aad.size.toLong())
            .putLong(ct.size.toLong())
            .array()

        feed(aadPad)
        feed(ctPad)
        feed(lens)

        val mac = acc.add(s)
        val out = ByteArray(16)
        val macBytes = mac.toByteArray().reversedArray()
        System.arraycopy(macBytes, 0, out, 0, minOf(16, macBytes.size))
        return out
    }

    private fun pureChaCha20Poly1305Encrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, pt: ByteArray): ByteArray {
        val otk = chachaBlock(key, 0, nonce)
        val ct = chachaXor(key, 1, nonce, pt)
        val tag = poly1305Tag(otk, aad, ct)
        return ct + tag
    }

    private fun pureChaCha20Poly1305Decrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, ctAndTag: ByteArray): ByteArray? {
        if (ctAndTag.size < 16) return null
        val ct = ctAndTag.copyOfRange(0, ctAndTag.size - 16)
        val tag = ctAndTag.copyOfRange(ctAndTag.size - 16, ctAndTag.size)
        val otk = chachaBlock(key, 0, nonce)
        val expected = poly1305Tag(otk, aad, ct)
        if (!java.security.MessageDigest.isEqual(tag, expected)) return null
        return chachaXor(key, 1, nonce, ct)
    }

    data class PairingParams(
        val host: String,
        val port: Int,
        val pin: String,
        val token: String
    )

    fun parsePairingUri(uri: String): PairingParams? {
        if (!uri.startsWith("nethrlink://pair?")) return null
        val query = uri.substringAfter("?")
        val map = query.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx > 0) part.substring(0, idx) to part.substring(idx + 1) else null
        }.toMap()
        val host = map["host"] ?: return null
        val port = map["port"]?.toIntOrNull() ?: 55123
        val pin = map["pin"] ?: return null
        val token = map["token"] ?: ""
        return PairingParams(host, port, pin, token)
    }
}
