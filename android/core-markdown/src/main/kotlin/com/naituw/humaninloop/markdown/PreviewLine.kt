package com.naituw.humaninloop.markdown

import java.util.regex.Pattern

/**
 * One-line preview of a Markdown text that list rows lead with: flattened to one plain line and
 * clipped after [max] Unicode scalar values.
 *
 * Mirrors `src-tauri/src/preview_line.rs`, `src/lib/previewLine.ts`, and
 * `ios/Packages/AskHumanKit/Sources/AHMarkdown/PreviewLine.swift`, verified against
 * `ios/Fixtures/preview-line/cases.json`.
 */
object PreviewLine {
    /** Default character limit every list row uses (in Unicode scalar values). */
    const val MAX_CHARS: Int = 100

    /** Compact preview limit used by narrow surfaces (tray/banner, in Unicode scalar values). */
    const val COMPACT_MAX_CHARS: Int = 40

    /** One-line preview of [raw]: flattened, then clipped after [max] Unicode scalar values. */
    fun make(raw: String, max: Int = MAX_CHARS): String =
        clip(flatten(raw, stopAfter = max), max = max)

    /**
     * Flattens Markdown to one plain line: the words of every line, without markup around them,
     * joined by a single ASCII space. [stopAfter] bounds the work without altering the prefix.
     */
    internal fun flatten(raw: String, stopAfter: Int = Int.MAX_VALUE): String {
        val parts = ArrayList<String>()
        var length = 0
        var fence = ""
        var pos = 0
        val n = raw.length
        // Lines end at `\n` and `\r` individually; the empty piece inside `\r\n` is blank and skipped.
        while (pos < n) {
            var end = pos
            while (end < n && raw[end] != '\n' && raw[end] != '\r') {
                end++
            }
            val line = trimUnicodeWhitespace(raw.substring(pos, end))
            pos = if (end < n) end + 1 else n
            if (line.isEmpty()) continue

            if (line.startsWith("```") || line.startsWith("~~~")) {
                val markerChar = line[0]
                var markerEnd = 0
                while (markerEnd < line.length && line[markerEnd] == markerChar) {
                    markerEnd++
                }
                val marker = line.substring(0, markerEnd)
                if (fence.isEmpty()) {
                    fence = marker
                    continue
                }
                if (marker.startsWith(fence) && marker == line) {
                    fence = ""
                    continue
                }
            }

            if (fence.isEmpty() && isNoise(line)) continue
            val stripped = if (fence.isEmpty()) plainLine(line) else line
            val words = collapseUnicodeWhitespace(stripped)
            if (words.isEmpty()) continue

            length += words.codePointCount(0, words.length) + if (parts.isEmpty()) 0 else 1
            parts.add(words)
            if (length > stopAfter) break
        }
        return parts.joinToString(" ")
    }

    /**
     * Clips [text] after [max] Unicode scalar values and marks the cut with `…`.
     * Trailing whitespace at the cut point is dropped so there is never a space before `…`.
     */
    internal fun clip(text: String, max: Int): String {
        if (max <= 0) return if (text.isEmpty()) "" else "…"
        val total = text.codePointCount(0, text.length)
        if (total <= max) return text
        val cutIndex = text.offsetByCodePoints(0, max)
        val head = trimEndUnicodeWhitespace(text.substring(0, cutIndex))
        return "$head…"
    }

    private fun isUnicodeWhitespace(cp: Int): Boolean =
        Character.isWhitespace(cp) || Character.isSpaceChar(cp)

    private fun trimUnicodeWhitespace(s: String): String {
        var start = 0
        val len = s.length
        while (start < len) {
            val cp = s.codePointAt(start)
            if (!isUnicodeWhitespace(cp)) break
            start += Character.charCount(cp)
        }
        var end = len
        while (end > start) {
            val cp = s.codePointBefore(end)
            if (!isUnicodeWhitespace(cp)) break
            end -= Character.charCount(cp)
        }
        return s.substring(start, end)
    }

    private fun trimEndUnicodeWhitespace(s: String): String {
        var end = s.length
        while (end > 0) {
            val cp = s.codePointBefore(end)
            if (!isUnicodeWhitespace(cp)) break
            end -= Character.charCount(cp)
        }
        return s.substring(0, end)
    }

    private fun collapseUnicodeWhitespace(s: String): String {
        val sb = StringBuilder(s.length)
        var inSpace = false
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val step = Character.charCount(cp)
            if (isUnicodeWhitespace(cp)) {
                if (sb.isNotEmpty()) inSpace = true
            } else {
                if (inSpace) {
                    sb.append(' ')
                    inSpace = false
                }
                sb.appendCodePoint(cp)
            }
            i += step
        }
        return sb.toString()
    }

    // Explicit Unicode White_Space class compatible with both OpenJDK and Android ART ICU
    // (Android ART rejects Pattern.UNICODE_CHARACTER_CLASS with IllegalArgumentException).
    private const val WS: String = """[\s\p{Z}\u0085]"""

    private val noiseLines: List<Pattern> = listOf(
        Pattern.compile("""^(?:[-*_]$WS*){3,}\z"""),
        Pattern.compile("""^\|?(?:$WS*:?-{3,}:?$WS*\|)+$WS*(?::?-{3,}:?$WS*\|?)?\z"""),
    )

    private fun isNoise(line: String): Boolean =
        noiseLines.any { it.matcher(line).find() }

    private data class MarkupRule(val pattern: Pattern, val replacement: String)

    // Stripped in exact parity order with Rust, TypeScript, and Swift.
    // ASCII word classes are explicit so underscores inside snake_case stay literal while
    // non-ASCII letters act as word boundaries.
    private val markupRules: List<MarkupRule> = listOf(
        MarkupRule(Pattern.compile("""^(?:>$WS*)+"""), ""),
        MarkupRule(Pattern.compile("""^#{1,6}$WS+"""), ""),
        MarkupRule(Pattern.compile("""^[-*+]$WS+(?:\[[ xX]\]$WS+)?"""), ""),
        MarkupRule(Pattern.compile("""!\[([^\]]*)\]\([^)]*\)"""), "$1"),
        MarkupRule(Pattern.compile("""\[([^\]]+)\]\([^)]*\)"""), "$1"),
        MarkupRule(Pattern.compile("""~~([^~]+)~~"""), "$1"),
        MarkupRule(Pattern.compile("""\*\*([^*]+)\*\*"""), "$1"),
        MarkupRule(Pattern.compile("""(^|[^A-Za-z0-9_])__([^_]+)__(?=[^A-Za-z0-9_]|\z)"""), "$1$2"),
        MarkupRule(Pattern.compile("""\*([^*]+)\*"""), "$1"),
        MarkupRule(Pattern.compile("""(^|[^A-Za-z0-9_])_([^_]+)_(?=[^A-Za-z0-9_]|\z)"""), "$1$2"),
        MarkupRule(Pattern.compile("""\*"""), ""),
    )

    // Match inline code spans and escaped angle brackets before `<br>` layout breaks.
    private val inlinePattern: Pattern = Pattern.compile(
        """`+([^`]+)`+|`+|\\<|&lt;([Bb][Rr]$WS*/?)&gt;|<[Bb][Rr](?:$WS(?:[^"'<>]|"[^"]*"|'[^']*')*)?/?>""",
    )

    private val indexPattern: Pattern = Pattern.compile("""`([0-9]+)`""")

    internal val compiledPatternsForTest: List<Pattern>
        get() = noiseLines + markupRules.map { it.pattern } + listOf(inlinePattern, indexPattern)

    private fun plainLine(line: String): String {
        val code = ArrayList<String>()
        val masked = replaceMatches(inlinePattern, line) { matcher ->
            val g1 = matcher.group(1)
            if (g1 != null) {
                code.add(g1)
                return@replaceMatches "`${code.size - 1}`"
            }
            val g2 = matcher.group(2)
            if (g2 != null) {
                return@replaceMatches "<$g2>"
            }
            val token = matcher.group(0)
            when {
                token.startsWith("\\") -> token.substring(1)
                token.startsWith("`") -> ""
                else -> " "
            }
        }
        var text = masked
        for (rule in markupRules) {
            text = rule.pattern.matcher(text).replaceAll(rule.replacement)
        }
        if (code.isEmpty()) return text
        return replaceMatches(indexPattern, text) { matcher ->
            code[matcher.group(1).toInt()]
        }
    }

    private fun replaceMatches(
        pattern: Pattern,
        input: String,
        transform: (java.util.regex.Matcher) -> String,
    ): String {
        val matcher = pattern.matcher(input)
        if (!matcher.find()) return input
        val sb = StringBuilder(input.length)
        var last = 0
        do {
            sb.append(input, last, matcher.start())
            sb.append(transform(matcher))
            last = matcher.end()
        } while (matcher.find())
        sb.append(input, last, input.length)
        return sb.toString()
    }
}
