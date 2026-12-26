package com.naituw.humaninloop.markdown

import java.net.URI

/**
 * A todo reference found inside Markdown text: `[label](askhuman://todo/<id>)`.
 *
 * [label] has Markdown punctuation escapes removed. [range] spans the whole Markdown link
 * in UTF-16 string indices (`start..endInclusive`).
 */
data class FoundTodoRef(
    val label: String,
    val id: String,
    val range: IntRange,
)

/**
 * Parsing, label building, and plain-text flattening of `askhuman://todo/<id>` references.
 *
 * Mirrors `src-tauri/src/todo_refs.rs`, `src/lib/todoRefs.ts`, and
 * `ios/Packages/AskHumanKit/Sources/AHMarkdown/TodoRef.swift`, verified against
 * `ios/Fixtures/wire-v1/todo_refs.json`.
 */
object TodoRef {
    /** Prefix of every todo reference target. */
    const val PREFIX: String = "askhuman://todo/"

    /** Maximum length of a todo reference id. */
    const val MAX_ID_CHARS: Int = 64

    /** Maximum Unicode scalar length of a generated reference label. */
    const val LABEL_CHARS: Int = 30

    /** Number of leading id characters shown in flattened plain-text form. */
    const val SHORT_ID_CHARS: Int = 8

    /** Maximum UTF-8 byte length scanned inside `[...]` before giving up on a link. */
    private const val MAX_LABEL_BYTES: Int = 500

    /** Whether [id] is a valid reference id: 1..64 ASCII letters, digits, `-`, or `_`. */
    fun isValidId(id: String): Boolean {
        if (id.isEmpty() || id.length > MAX_ID_CHARS) return false
        for (i in 0 until id.length) {
            val c = id[i]
            val ok = (c in '0'..'9') || (c in 'A'..'Z') || (c in 'a'..'z') || c == '-' || c == '_'
            if (!ok) return false
        }
        return true
    }

    /** Target href for todo [id]. */
    fun href(id: String): String = "$PREFIX$id"

    /**
     * Whether [target] is aimed at a todo at all, valid id or not.
     * Scheme and host are matched case-insensitively.
     */
    fun isTodoTarget(target: String): Boolean {
        val trimmed = target.trim()
        return trimmed.length >= PREFIX.length &&
            trimmed.regionMatches(0, PREFIX, 0, PREFIX.length, ignoreCase = true)
    }

    /** Returns the todo id named by [target] (case preserved), or `null` if not a valid todo ref. */
    fun idOfHref(target: String): String? {
        val trimmed = target.trim()
        if (!isTodoTarget(trimmed)) return null
        val id = trimmed.substring(PREFIX.length)
        return if (isValidId(id)) id else null
    }

    /** Convenience overload for [URI]. */
    fun idOf(uri: URI): String? = idOfHref(uri.toString())

    /**
     * Returns the todo id if [raw] is either a bare `askhuman://todo/<id>` target or a single
     * `[label](askhuman://todo/<id>)` link spanning the entire trimmed string.
     */
    fun idOfReference(raw: String): String? {
        val trimmed = raw.trim()
        idOfHref(trimmed)?.let { return it }
        val spans = findSpans(trimmed)
        if (spans.size != 1) return null
        val only = spans[0]
        return if (only.start == 0 && only.endExclusive == trimmed.length) {
            trimmed.substring(only.idStart, only.idEnd)
        } else {
            null
        }
    }

    /**
     * Formats a todo's text into a safe, single-line link label of at most [LABEL_CHARS] Unicode
     * scalar values, neutralizing characters that could disrupt Markdown link parsing.
     */
    fun labelFor(text: String): String {
        val sb = StringBuilder()
        var chars = 0
        var pendingSpace = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val step = Character.charCount(cp)
            if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                pendingSpace = sb.isNotEmpty()
                i += step
                continue
            }
            if (chars + (if (pendingSpace) 1 else 0) + 1 > LABEL_CHARS) {
                sb.append('…')
                return sb.toString()
            }
            if (pendingSpace) {
                sb.append(' ')
                chars++
                pendingSpace = false
            }
            when (cp) {
                '['.code -> sb.append('(')
                ']'.code -> sb.append(')')
                '\\'.code -> sb.append('/')
                '`'.code -> sb.append('\'')
                else -> sb.appendCodePoint(cp)
            }
            chars++
            i += step
        }
        return if (sb.isEmpty()) "todo" else sb.toString()
    }

    /** Builds a `[label](askhuman://todo/<id>)` reference link. */
    fun link(text: String, id: String): String = "[${labelFor(text)}](${href(id)})"

    /** Cheap check whether [text] may contain a todo reference at all. */
    fun mayContain(text: String): Boolean {
        if (text.length < PREFIX.length) return false
        val limit = text.length - PREFIX.length
        for (i in 0..limit) {
            if (text.regionMatches(i, PREFIX, 0, PREFIX.length, ignoreCase = true)) return true
        }
        return false
    }

    /** Finds every todo reference in [text] in order, skipping code blocks, code spans, and images. */
    fun find(text: String): List<FoundTodoRef> {
        if (!mayContain(text)) return emptyList()
        return findSpans(text).map { span ->
            FoundTodoRef(
                label = unescape(text.substring(span.labelStart, span.labelEnd)),
                id = text.substring(span.idStart, span.idEnd),
                range = span.start until span.endExclusive,
            )
        }
    }

    /** Plain-text rendering of a todo reference: `📌 label (#shortId)`. */
    fun plain(label: String, id: String): String {
        val clean = label.trim().ifEmpty { "todo" }
        val short = id.take(SHORT_ID_CHARS)
        return "📌 $clean (#$short)"
    }

    /** Replaces every todo reference in [text] with its [plain] representation. */
    fun flatten(text: String): String {
        if (!mayContain(text)) return text
        val found = find(text)
        if (found.isEmpty()) return text
        val sb = StringBuilder(text.length)
        var at = 0
        for (ref in found) {
            sb.append(text, at, ref.range.first)
            sb.append(plain(ref.label, ref.id))
            at = ref.range.last + 1
        }
        sb.append(text, at, text.length)
        return sb.toString()
    }

    /** Distinct todo ids referenced across [texts], in order of first appearance. */
    fun idsIn(texts: Iterable<String>): List<String> {
        val seen = LinkedHashSet<String>()
        for (text in texts) {
            if (!mayContain(text)) continue
            for (ref in find(text)) {
                seen.add(ref.id)
            }
        }
        return seen.toList()
    }

    /**
     * Returns the prefix of [text] of at most [maxChars] Unicode scalar values without cutting
     * inside a todo reference (a split reference is dropped whole).
     */
    fun prefix(text: String, maxChars: Int): String {
        val total = text.codePointCount(0, text.length)
        if (total <= maxChars) return text
        var end = text.offsetByCodePoints(0, maxChars)
        if (end < text.length && mayContain(text)) {
            val split = find(text).firstOrNull { ref -> ref.range.first < end && end <= ref.range.last }
            if (split != null) {
                end = split.range.first
            }
        }
        return text.substring(0, end)
    }

    private data class Span(
        val start: Int,
        val endExclusive: Int,
        val labelStart: Int,
        val labelEnd: Int,
        val idStart: Int,
        val idEnd: Int,
    )

    private fun isAsciiPunctuation(c: Char): Boolean =
        (c in '!'..'/') || (c in ':'..'@') || (c in '['..'`') || (c in '{'..'~')

    private fun unescape(label: String): String {
        val sb = StringBuilder(label.length)
        var i = 0
        while (i < label.length) {
            val c = label[i]
            if (c == '\\' && i + 1 < label.length && isAsciiPunctuation(label[i + 1])) {
                sb.append(label[i + 1])
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun findSpans(text: String): List<Span> {
        val spans = ArrayList<Span>()
        val len = text.length
        var i = 0
        while (i < len) {
            val atLineStart = i == 0 || text[i - 1] == '\n'
            if (atLineStart) {
                val fenceEnd = fencedBlockEnd(text, i)
                if (fenceEnd != null) {
                    i = fenceEnd
                    continue
                }
            }
            when (text[i]) {
                '\\' -> i += 2
                '`' -> i = codeSpanEnd(text, i)
                '[' -> {
                    if (i > 0 && text[i - 1] == '!') {
                        i++
                    } else {
                        val span = referenceAt(text, i)
                        if (span != null) {
                            spans.add(span)
                            i = span.endExclusive
                        } else {
                            i++
                        }
                    }
                }
                else -> i++
            }
        }
        return spans
    }

    private fun fencedBlockEnd(text: String, start: Int): Int? {
        val len = text.length
        var indent = 0
        while (start + indent < len && text[start + indent] == ' ') indent++
        if (indent > 3) return null
        val markerPos = start + indent
        if (markerPos >= len) return null
        val marker = text[markerPos]
        if (marker != '`' && marker != '~') return null
        var markerLen = 0
        while (markerPos + markerLen < len && text[markerPos + markerLen] == marker) markerLen++
        if (markerLen < 3) return null

        val firstNewline = text.indexOf('\n', start)
        var pos = if (firstNewline < 0) len else firstNewline + 1
        while (pos < len) {
            val nl = text.indexOf('\n', pos)
            val next = if (nl < 0) len else nl + 1
            var j = pos
            while (j < next && text[j] == ' ') j++
            var run = 0
            while (j + run < next && text[j + run] == marker) run++
            if (run >= markerLen && text.substring(j + run, next).trim().isEmpty()) {
                return next
            }
            pos = next
        }
        return len
    }

    private fun codeSpanEnd(text: String, start: Int): Int {
        val len = text.length
        var tickCount = 0
        while (start + tickCount < len && text[start + tickCount] == '`') tickCount++
        var i = start + tickCount
        while (i < len) {
            if (text[i] != '`') {
                i++
                continue
            }
            var run = 0
            while (i + run < len && text[i + run] == '`') run++
            if (run == tickCount) return i + run
            i += run
        }
        return start + tickCount
    }

    private fun referenceAt(text: String, open: Int): Span? {
        val len = text.length
        var i = open + 1
        val labelStart = i
        var labelBytes = 0
        while (true) {
            if (i >= len || labelBytes > MAX_LABEL_BYTES) return null
            val c = text[i]
            when (c) {
                '\\' -> {
                    labelBytes += 1
                    if (i + 1 >= len) return null
                    labelBytes += utf8ByteLength(text, i + 1)
                    i += 2
                }
                ']' -> break
                '[', '\n' -> return null
                else -> {
                    val cp = text.codePointAt(i)
                    labelBytes += utf8CodePointLength(cp)
                    i += Character.charCount(cp)
                }
            }
        }
        val labelEnd = i
        i++ // skip ']'
        if (i >= len || text[i] != '(') return null
        i++ // skip '('
        val targetStart = i
        val reach = minOf(len, targetStart + PREFIX.length + MAX_ID_CHARS + 16)
        var close = -1
        for (k in targetStart until reach) {
            if (text[k] == ')') {
                close = k
                break
            }
        }
        if (close < 0) return null
        val target = text.substring(targetStart, close)
        val id = idOfHref(target) ?: return null
        val leadingWs = target.length - target.trimStart().length
        val idStart = targetStart + leadingWs + PREFIX.length
        return Span(
            start = open,
            endExclusive = close + 1,
            labelStart = labelStart,
            labelEnd = labelEnd,
            idStart = idStart,
            idEnd = idStart + id.length,
        )
    }

    private fun utf8ByteLength(text: String, index: Int): Int =
        utf8CodePointLength(text.codePointAt(index))

    private fun utf8CodePointLength(cp: Int): Int = when {
        cp <= 0x7F -> 1
        cp <= 0x7FF -> 2
        cp <= 0xFFFF -> 3
        else -> 4
    }
}
