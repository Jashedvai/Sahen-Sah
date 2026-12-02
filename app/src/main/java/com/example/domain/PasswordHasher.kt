package com.example.domain

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object PasswordHasher {
    private const val ITERATIONS = 10_000
    private const val STRONG_ITERATIONS = 100_000
    private const val V2_PREFIX = "v2"
    private const val KEY_LENGTH_BITS = 256
    private const val SALT_BYTES = 16

    fun generateSalt(): String {
        val salt = ByteArray(SALT_BYTES)
        SecureRandom().nextBytes(salt)
        return encodeBase64(salt)
    }

    fun hashPassword(password: CharArray, saltBase64: String): String {
        return derivePbkdf2Base64(password, saltBase64, ITERATIONS)
    }

    fun hashPasswordStrong(password: CharArray, saltBase64: String): String {
        val digest = derivePbkdf2Base64(password, saltBase64, STRONG_ITERATIONS)
        return "$V2_PREFIX\$$STRONG_ITERATIONS\$$digest"
    }

    private fun derivePbkdf2Base64(password: CharArray, saltBase64: String, iterations: Int): String {
        val salt = decodeBase64(saltBase64)
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        return try {
            val hash = try {
                val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                factory.generateSecret(spec).encoded
            } catch (_: NoSuchAlgorithmException) {
                // PBKDF2WithHmacSHA256 was added to Android's Conscrypt/BouncyCastle in API 26.
                // Use RFC 2898 PBKDF2-HMAC-SHA256 via HmacSHA256 (API 1+) for bit-for-bit compatibility on API 24-25.
                pbkdf2HmacSha256WithMac(password, salt, iterations, KEY_LENGTH_BITS / 8)
            }
            encodeBase64(hash)
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPassword(password: CharArray, saltBase64: String, expectedStoredHash: String): Boolean {
        return try {
            val trimmed = expectedStoredHash.trim()
            if (trimmed.startsWith("$V2_PREFIX\$")) {
                val parts = trimmed.split('$')
                if (parts.size != 3) return false
                val iters = parts[1].toIntOrNull()?.takeIf { it in 10_000..1_000_000 } ?: return false
                val expectedBytes = decodeBase64(parts[2])
                val actualBase64 = derivePbkdf2Base64(password, saltBase64, iters)
                val actualBytes = decodeBase64(actualBase64)
                MessageDigest.isEqual(actualBytes, expectedBytes)
            } else {
                val actualHash = hashPassword(password, saltBase64)
                val actualBytes = decodeBase64(actualHash)
                val expectedBytes = decodeBase64(trimmed)
                MessageDigest.isEqual(actualBytes, expectedBytes)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(Locale.US, it) }
    }

    fun sha256BytesHex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(bytes)
        return hash.joinToString("") { "%02x".format(Locale.US, it) }
    }

    internal fun pbkdf2HmacSha256WithMac(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        val byteBuffer = Charsets.UTF_8.encode(CharBuffer.wrap(password))
        val passwordBytes = ByteArray(byteBuffer.remaining()).also { byteBuffer.get(it) }
        try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
            val hashLen = mac.macLength
            val blocks = (keyLengthBytes + hashLen - 1) / hashLen
            val output = ByteArray(blocks * hashLen)
            val u = ByteArray(hashLen)
            val t = ByteArray(hashLen)
            val blockIndexBuf = ByteBuffer.allocate(4)

            for (block in 1..blocks) {
                blockIndexBuf.clear()
                blockIndexBuf.putInt(block)
                mac.reset()
                mac.update(salt)
                mac.update(blockIndexBuf.array())
                val initial = mac.doFinal()
                System.arraycopy(initial, 0, u, 0, hashLen)
                System.arraycopy(initial, 0, t, 0, hashLen)

                for (i in 2..iterations) {
                    mac.reset()
                    val next = mac.doFinal(u)
                    System.arraycopy(next, 0, u, 0, hashLen)
                    for (j in 0 until hashLen) {
                        t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                    }
                }
                System.arraycopy(t, 0, output, (block - 1) * hashLen, hashLen)
            }
            return output.copyOf(keyLengthBytes)
        } finally {
            passwordBytes.fill(0)
        }
    }

    private const val BASE64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val BASE64_DECODE_TABLE = IntArray(256) { -1 }.apply {
        for (i in BASE64_ALPHABET.indices) {
            this[BASE64_ALPHABET[i].code] = i
        }
    }

    internal fun encodeBase64(input: ByteArray): String {
        if (input.isEmpty()) return ""
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(BASE64_ALPHABET[(triple ushr 18) and 0x3F])
            out.append(BASE64_ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) BASE64_ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    internal fun decodeBase64(encoded: String): ByteArray {
        val clean = encoded.trim()
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        var padding = 0
        if (clean.endsWith("==")) padding = 2 else if (clean.endsWith("=")) padding = 1
        val out = ByteArray((clean.length / 4) * 3 - padding)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i])
            val c1 = decodeChar(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') 0 else decodeChar(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') 0 else decodeChar(clean[i + 3])
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outIdx++] = ((triple ushr 16) and 0xFF).toByte()
            if (clean[i + 2] != '=' && outIdx < out.size) {
                out[outIdx++] = ((triple ushr 8) and 0xFF).toByte()
            }
            if (clean[i + 3] != '=' && outIdx < out.size) {
                out[outIdx++] = (triple and 0xFF).toByte()
            }
            i += 4
        }
        return out
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        if (code >= 256) throw IllegalArgumentException("Invalid Base64 character")
        val value = BASE64_DECODE_TABLE[code]
        if (value < 0) throw IllegalArgumentException("Invalid Base64 character")
        return value
    }
}
