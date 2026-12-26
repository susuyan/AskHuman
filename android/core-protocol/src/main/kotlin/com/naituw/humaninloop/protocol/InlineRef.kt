package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.Bytes
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * One-based inclusive line range parsed from `#L10-L20` fragments or `:10-20` suffixes.
 */
data class LineRange(val start: Int, val end: Int) {
    companion object {
        fun of(start: Int, end: Int): LineRange = LineRange(start, maxOf(start, end))
    }
}

/**
 * Canonicalized local Markdown destination, deterministic 20-character base32 `refKey`,
 * and optional line range.
 */
data class NormalizedInlineHref(
    val canonical: String,
    val refKey: String,
    val lineRange: LineRange?,
)

/**
 * Cross-language local Markdown reference normalization and `refKey` hashing.
 * Mirrors `AHProtocol/InlineRef.swift` and is pinned by `ios/Fixtures/wire-v1/inline_ref_keys.json`.
 */
object InlineRef {
    private val HASH_PREFIX = "askhuman.inline.ref\u0000".toByteArray(Charsets.UTF_8)

    fun parseLineRange(fragment: String): LineRange? {
        val trimmed = fragment.trim()
        if (trimmed.isEmpty()) return null
        var rest = trimmed
        if (rest.startsWith('L') || rest.startsWith('l')) {
            rest = rest.substring(1)
        }
        val dash = rest.indexOf('-')
        return if (dash >= 0) {
            val aStr = rest.substring(0, dash)
            var bStr = rest.substring(dash + 1)
            if (bStr.startsWith('L') || bStr.startsWith('l')) {
                bStr = bStr.substring(1)
            }
            if (!isAsciiDigits(aStr) || !isAsciiDigits(bStr)) return null
            val start = aStr.toIntOrNull() ?: return null
            val end = bStr.toIntOrNull() ?: return null
            if (start < 1) return null
            LineRange.of(start, end)
        } else {
            if (!isAsciiDigits(rest)) return null
            val start = rest.toIntOrNull() ?: return null
            if (start < 1) return null
            LineRange(start, start)
        }
    }

    fun stripTrailingLineCol(input: String): Pair<String, LineRange?> {
        val lastColon = input.lastIndexOf(':')
        if (lastColon < 0) return input to null
        val tail = input.substring(lastColon + 1)
        if (tail.isEmpty()) return input to null

        if (isAsciiDigits(tail)) {
            val beforeLast = input.substring(0, lastColon)
            val prevColon = beforeLast.lastIndexOf(':')
            if (prevColon >= 0) {
                val mid = beforeLast.substring(prevColon + 1)
                if (isAsciiDigits(mid)) {
                    val line = mid.toIntOrNull()
                    if (line != null) {
                        val range = if (line >= 1) LineRange(line, line) else null
                        return beforeLast.substring(0, prevColon) to range
                    }
                }
            }
            val line = tail.toIntOrNull()
            val range = if (line != null && line >= 1) LineRange(line, line) else null
            return beforeLast to range
        }

        val dash = tail.indexOf('-')
        if (dash >= 0) {
            val a = tail.substring(0, dash)
            val b = tail.substring(dash + 1)
            if (isAsciiDigits(a) && isAsciiDigits(b)) {
                val start = a.toIntOrNull()
                val end = b.toIntOrNull()
                if (start != null && end != null) {
                    val range = if (start >= 1) LineRange.of(start, end) else null
                    return input.substring(0, lastColon) to range
                }
            }
        }

        return input to null
    }

    /**
     * Decodes consecutive `%XX` byte runs as strict UTF-8, leaving any invalid UTF-8 run verbatim.
     */
    fun percentDecodeLossy(input: String): String {
        val bytes = input.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(input.length)
        val utf8Decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        var i = 0
        while (i < bytes.size) {
            if (bytes[i] == 0x25.toByte() && i + 2 < bytes.size) {
                val hi = hexVal(bytes[i + 1])
                val lo = hexVal(bytes[i + 2])
                if (hi >= 0 && lo >= 0) {
                    val runStart = i
                    val decoded = ByteArrayOutputStream()
                    decoded.write((hi shl 4) or lo)
                    i += 3
                    while (i + 2 < bytes.size && bytes[i] == 0x25.toByte()) {
                        val h = hexVal(bytes[i + 1])
                        val l = hexVal(bytes[i + 2])
                        if (h < 0 || l < 0) break
                        decoded.write((h shl 4) or l)
                        i += 3
                    }
                    val runBytes = decoded.toByteArray()
                    val validText = try {
                        utf8Decoder.reset()
                        utf8Decoder.decode(ByteBuffer.wrap(runBytes)).toString()
                    } catch (_: CharacterCodingException) {
                        null
                    }
                    if (validText != null) {
                        out.append(validText)
                    } else {
                        out.append(String(bytes, runStart, i - runStart, Charsets.UTF_8))
                    }
                    continue
                }
            }
            val scalarStart = i
            i += 1
            while (i < bytes.size && bytes[i] != 0x25.toByte()) {
                i += 1
            }
            out.append(String(bytes, scalarStart, i - scalarStart, Charsets.UTF_8))
        }
        return out.toString()
    }

    fun normalize(rawDest: String): NormalizedInlineHref? {
        val trimmed = rawDest.trim()
        if (trimmed.isEmpty()) return null
        val hashIdx = trimmed.indexOf('#')
        val beforeHash = if (hashIdx >= 0) trimmed.substring(0, hashIdx) else trimmed
        val frag = if (hashIdx >= 0) trimmed.substring(hashIdx + 1) else null
        val qIdx = beforeHash.indexOf('?')
        val beforeQuery = if (qIdx >= 0) beforeHash.substring(0, qIdx) else beforeHash
        val fragRange = frag?.let { parseLineRange(it) }
        val (noLine, suffixRange) = stripTrailingLineCol(beforeQuery)
        if (noLine.isEmpty()) return null
        val canonical = percentDecodeLossy(noLine)
        if (canonical.isEmpty()) return null
        return NormalizedInlineHref(
            canonical = canonical,
            refKey = refKey(canonical),
            lineRange = fragRange ?: suffixRange,
        )
    }

    /**
     * `base32_lower(SHA-256("askhuman.inline.ref\0" || utf8(canonical))[0..12])` (20 lowercase base32 chars).
     */
    fun refKey(canonical: String): String {
        val canonicalBytes = canonical.toByteArray(Charsets.UTF_8)
        val input = ByteArray(HASH_PREFIX.size + canonicalBytes.size)
        System.arraycopy(HASH_PREFIX, 0, input, 0, HASH_PREFIX.size)
        System.arraycopy(canonicalBytes, 0, input, HASH_PREFIX.size, canonicalBytes.size)
        val digest = Bytes.sha256(input)
        return Bytes.base32Lower(digest.copyOfRange(0, 12))
    }

    private fun isAsciiDigits(s: String): Boolean {
        if (s.isEmpty()) return false
        for (i in s.indices) {
            val c = s[i].code
            if (c !in 0x30..0x39) return false
        }
        return true
    }

    private fun hexVal(b: Byte): Int = when (val c = b.toInt() and 0xFF) {
        in 0x30..0x39 -> c - 0x30
        in 0x61..0x66 -> c - 0x61 + 10
        in 0x41..0x46 -> c - 0x41 + 10
        else -> -1
    }
}
