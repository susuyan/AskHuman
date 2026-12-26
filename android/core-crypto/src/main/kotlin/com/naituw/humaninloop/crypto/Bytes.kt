package com.naituw.humaninloop.crypto

import org.bouncycastle.crypto.digests.SHA256Digest
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64

/**
 * Byte-level encoding, validation, hashing, and secure random helpers for AskHuman wire protocol v1.
 * Mirrors `AHProtocol/Base.swift` and `src-tauri/src/ios/wire.rs`.
 */
object Bytes {
    private val secureRandom = SecureRandom()
    private val base32Alphabet = "abcdefghijklmnopqrstuvwxyz234567".toCharArray()
    private val hexChars = "0123456789abcdef".toCharArray()

    /**
     * Encodes [data] as lowercase RFC 4648 base32 without padding (`macId`, `phoneId`, `ticketId`).
     */
    fun base32Lower(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder((data.size * 8 + 4) / 5)
        var acc = 0
        var bits = 0
        for (byte in data) {
            acc = (acc shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(base32Alphabet[(acc ushr bits) and 0x1F])
            }
        }
        if (bits > 0) {
            out.append(base32Alphabet[(acc shl (5 - bits)) and 0x1F])
        }
        return out.toString()
    }

    /**
     * Strict inverse of [base32Lower]: returns `null` for characters outside `[a-z2-7]`
     * and for non-canonical strings whose unused trailing bits are non-zero.
     */
    fun base32LowerDecode(text: String): ByteArray? {
        if (text.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream((text.length * 5) / 8)
        var acc = 0
        var bits = 0
        for (i in text.indices) {
            val code = text[i].code
            val value = when (code) {
                in 0x61..0x7A -> code - 0x61
                in 0x32..0x37 -> code - 0x32 + 26
                else -> return null
            }
            acc = (acc shl 5) or value
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((acc ushr bits) and 0xFF)
                acc = acc and ((1 shl bits) - 1)
            }
        }
        // Any remaining bits must be fewer than one 5-bit symbol and all zero.
        return if (bits < 5 && acc == 0) out.toByteArray() else null
    }

    /**
     * Checks that [id] is a 26-character lowercase base32 identifier (`[a-z2-7]`).
     */
    fun isValidId(id: String): Boolean {
        if (id.length != 26) return false
        for (i in 0 until 26) {
            val c = id[i].code
            val ok = (c in 0x61..0x7A) || (c in 0x32..0x37)
            if (!ok) return false
        }
        return true
    }

    /**
     * Converts a canonical 26-character identifier (as emitted by [newId]) into its 16 raw bytes.
     * Rejects non-canonical identifiers whose trailing 2 bits are non-zero.
     */
    fun idToBytes(id: String): ByteArray? {
        if (!isValidId(id)) return null
        val decoded = base32LowerDecode(id) ?: return null
        return if (decoded.size == 16) decoded else null
    }

    /**
     * Encodes [data] as unpadded RFC 4648 base64url (`[A-Za-z0-9_-]`).
     */
    fun b64u(data: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(data)

    /**
     * Strict base64url decoding: rejects padding (`=`), standard-alphabet characters (`+`, `/`),
     * whitespace, and invalid lengths (`len % 4 == 1`).
     */
    fun b64uDecode(text: String): ByteArray? {
        if (text.isEmpty()) return ByteArray(0)
        if (text.length % 4 == 1) return null
        for (i in text.indices) {
            if (!isB64uChar(text[i].code)) return null
        }
        return try {
            Base64.getUrlDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun isB64uChar(code: Int): Boolean =
        (code in 0x41..0x5A) || (code in 0x61..0x7A) || (code in 0x30..0x39) || code == 0x2D || code == 0x5F

    /**
     * Standard Base64 encoding with padding (used by `AssetRef.thumb` JPEG thumbnails).
     */
    fun b64Standard(data: ByteArray): String =
        Base64.getEncoder().encodeToString(data)

    /**
     * Standard Base64 decoding (used by `AssetRef.thumb` JPEG thumbnails).
     */
    fun b64StandardDecode(text: String): ByteArray? =
        try {
            Base64.getDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            null
        }

    /**
     * Encodes [data] as lowercase hexadecimal.
     */
    fun hex(data: ByteArray): String {
        val out = CharArray(data.size * 2)
        for (i in data.indices) {
            val v = data[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    /**
     * Decodes a hexadecimal string (case-insensitive, even length) into raw bytes, or `null` if invalid.
     */
    fun fromHex(text: String): ByteArray? {
        if (text.length % 2 != 0) return null
        val out = ByteArray(text.length / 2)
        for (i in out.indices) {
            val hi = hexDigit(text[i * 2].code)
            val lo = hexDigit(text[i * 2 + 1].code)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private fun hexDigit(code: Int): Int = when (code) {
        in 0x30..0x39 -> code - 0x30
        in 0x61..0x66 -> code - 0x61 + 10
        in 0x41..0x46 -> code - 0x41 + 10
        else -> -1
    }

    /**
     * Generates [count] cryptographically secure random bytes.
     */
    fun random(count: Int): ByteArray {
        require(count >= 0) { "count must be non-negative" }
        val bytes = ByteArray(count)
        if (count > 0) secureRandom.nextBytes(bytes)
        return bytes
    }

    /**
     * Generates a random 16-byte identifier encoded as 26 lowercase base32 characters.
     */
    fun newId(): String = base32Lower(random(16))

    /**
     * Generates a random 16-byte message identifier encoded as 22 unpadded base64url characters.
     */
    fun newMsgId(): String = b64u(random(16))

    /**
     * Computes the 32-byte SHA-256 digest of [data].
     */
    fun sha256(data: ByteArray): ByteArray {
        val digest = SHA256Digest()
        digest.update(data, 0, data.size)
        val out = ByteArray(digest.digestSize)
        digest.doFinal(out, 0)
        return out
    }

    /**
     * Computes the 64-character lowercase hex SHA-256 digest of [data].
     */
    fun sha256Hex(data: ByteArray): String = hex(sha256(data))
}
