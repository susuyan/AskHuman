package com.naituw.humaninloop.protocol

import java.io.File
import java.io.FileInputStream

/**
 * Shared attachment preview-limit table used by Desktop, iOS, and Android.
 * Mirrors `AHProtocol/PreviewLimits.swift` and `src-tauri/src/attachment_preview/limits.rs`,
 * pinned by `ios/Fixtures/preview-limits/cases.json`.
 */
object PreviewLimits {
    const val SOURCE_BYTES = 10 * 1024 * 1024
    const val SOURCE_LINES = 200_000
    const val RENDER_BYTES = 2 * 1024 * 1024
    const val RENDER_LINES = 20_000
    const val DIFF_LINE_BYTES = 16 * 1024
    const val HTML_ELEMENTS = 100_000

    enum class Kind(val wireName: String) {
        HTML("html"),
        MARKDOWN("markdown"),
        DIFF("diff"),
        TEXT("text");

        companion object {
            fun fromWireName(name: String): Kind? = entries.firstOrNull { it.wireName == name }
        }
    }

    enum class Tier(val wireName: String) {
        RICH("rich"),
        SOURCE("source"),
        EXTERNAL("external");

        companion object {
            fun fromWireName(name: String): Tier? = entries.firstOrNull { it.wireName == name }
        }
    }

    data class Measure(
        val bytes: Int = 0,
        val lines: Int = 0,
        val elements: Int = 0,
        val longestLine: Int = 0,
    ) {
        companion object {
            fun of(kind: Kind, utf8: ByteArray): Measure = Measure(
                bytes = utf8.size,
                lines = countLines(utf8),
                elements = if (kind == Kind.HTML) countElements(utf8) else 0,
                longestLine = if (kind == Kind.DIFF) longestLine(utf8) else 0,
            )
        }
    }

    fun decide(kind: Kind, measure: Measure): Tier {
        if (measure.bytes > SOURCE_BYTES) return Tier.EXTERNAL
        val rich = when (kind) {
            Kind.TEXT -> false
            Kind.MARKDOWN -> measure.bytes <= RENDER_BYTES && measure.lines <= RENDER_LINES
            Kind.DIFF -> measure.bytes <= RENDER_BYTES &&
                measure.lines <= RENDER_LINES &&
                measure.longestLine <= DIFF_LINE_BYTES
            Kind.HTML -> measure.elements <= HTML_ELEMENTS
        }
        if (rich) return Tier.RICH
        return if (measure.lines > SOURCE_LINES) Tier.EXTERNAL else Tier.SOURCE
    }

    /**
     * Counts lines: an unterminated final line counts, while a trailing `\n` does not add an empty line.
     */
    fun countLines(data: ByteArray): Int {
        if (data.isEmpty()) return 0
        var newlines = 0
        for (b in data) {
            if (b == 0x0A.toByte()) newlines += 1
        }
        val unterminated = data[data.lastIndex] != 0x0A.toByte()
        return newlines + if (unterminated) 1 else 0
    }

    /**
     * Approximate HTML element count: every `<` followed by an ASCII letter `[A-Za-z]`.
     */
    fun countElements(data: ByteArray): Int {
        var count = 0
        val end = data.size - 1
        var i = 0
        while (i < end) {
            if (data[i] == 0x3C.toByte() && isAsciiLetter(data[i + 1])) {
                count += 1
            }
            i += 1
        }
        return count
    }

    /**
     * Longest line in UTF-8 bytes, excluding a trailing `\r`.
     */
    fun longestLine(data: ByteArray): Int {
        var longest = 0
        var start = 0
        fun close(end: Int) {
            var length = end - start
            if (length > 0 && data[end - 1] == 0x0D.toByte()) length -= 1
            if (length > longest) longest = length
        }
        for (i in data.indices) {
            if (data[i] == 0x0A.toByte()) {
                close(i)
                start = i + 1
            }
        }
        close(data.size)
        return longest
    }

    private fun isAsciiLetter(b: Byte): Boolean {
        val c = b.toInt() and 0xFF
        return (c in 0x41..0x5A) || (c in 0x61..0x7A)
    }
}

/**
 * Reads an attachment for in-app preview under [PreviewLimits] and escapes text for `<pre>`.
 * Mirrors `AHProtocol/PreviewText.swift`.
 */
object PreviewText {
    sealed class Outcome {
        data class Text(val text: String, val tier: PreviewLimits.Tier) : Outcome()
        data object External : Outcome()
    }

    fun load(file: File, kind: PreviewLimits.Kind): Outcome {
        if (!file.isFile) return Outcome.External
        val maxRead = PreviewLimits.SOURCE_BYTES + 1
        val buffer = ByteArray(minOf(maxRead, maxOf(file.length().toInt(), 0).coerceAtMost(maxRead)))
        val readBytes = try {
            FileInputStream(file).use { input ->
                var offset = 0
                while (offset < maxRead) {
                    val target = if (offset < buffer.size) buffer else break
                    val n = input.read(target, offset, target.size - offset)
                    if (n <= 0) break
                    offset += n
                }
                if (offset == buffer.size) buffer else buffer.copyOf(offset)
            }
        } catch (_: Exception) {
            return Outcome.External
        }
        return outcome(readBytes, kind)
    }

    fun outcome(data: ByteArray, kind: PreviewLimits.Kind): Outcome {
        val hasBom = data.size >= 3 &&
            data[0] == 0xEF.toByte() &&
            data[1] == 0xBB.toByte() &&
            data[2] == 0xBF.toByte()
        val body = if (hasBom) data.copyOfRange(3, data.size) else data
        val tier = PreviewLimits.decide(kind, PreviewLimits.Measure.of(kind, body))
        if (tier == PreviewLimits.Tier.EXTERNAL) return Outcome.External
        return Outcome.Text(body.toString(Charsets.UTF_8), tier)
    }

    /**
     * Escapes [text] for `<pre>` and optionally wraps a 1-based inclusive [lineRange] in `<mark>...</mark>`.
     */
    fun escapedForPre(text: String, highlighting: LineRange? = null): String {
        if (highlighting == null) return escapedForPreRaw(text)
        var startIdx = -1
        var endIdx = text.length
        var lineNum = 0
        var i = 0
        while (i <= text.length) {
            if (i == text.length) break
            lineNum += 1
            val lineStart = i
            while (i < text.length && text[i] != '\n' && text[i] != '\r') {
                i += 1
            }
            val lineEnd = i
            if (i < text.length) {
                if (text[i] == '\r' && i + 1 < text.length && text[i + 1] == '\n') {
                    i += 2
                } else {
                    i += 1
                }
            }
            if (lineNum == highlighting.start) startIdx = lineStart
            if (lineNum == highlighting.end) {
                endIdx = lineEnd
                break
            }
        }
        if (startIdx < 0) return escapedForPreRaw(text)
        return escapedForPreRaw(text.substring(0, startIdx)) +
            "<mark>" + escapedForPreRaw(text.substring(startIdx, endIdx)) + "</mark>" +
            escapedForPreRaw(text.substring(endIdx))
    }

    private fun escapedForPreRaw(text: String): String {
        val sb = StringBuilder(text.length + text.length / 32)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }
}
