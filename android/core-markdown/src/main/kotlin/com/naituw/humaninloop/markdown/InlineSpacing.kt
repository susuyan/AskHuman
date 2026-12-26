package com.naituw.humaninloop.markdown

/** Which edges of an inline pill (`<a>` or `<code>`) need breathing room from adjacent text/items. */
enum class InlineGap(val wireName: String) {
    NONE("none"),
    START("start"),
    END("end"),
    BOTH("both"),
    ;

    fun withEdge(edge: InlineEdge): InlineGap = when (edge) {
        InlineEdge.BEFORE -> when (this) {
            NONE -> START
            END -> BOTH
            START, BOTH -> this
        }
        InlineEdge.AFTER -> when (this) {
            NONE -> END
            START -> BOTH
            END, BOTH -> this
        }
    }
}

/** Edge attribute emitted on inline links and code spans (`data-md-before` / `data-md-after`). */
enum class InlineEdge(val htmlAttribute: String) {
    BEFORE("data-md-before"),
    AFTER("data-md-after"),
}

/**
 * Tracks inline boundaries so adjacent CJK/Latin words and inline links/code receive subtle gaps
 * without altering the underlying text. Adjacent items share one gap (only the later item gets
 * [InlineEdge.BEFORE]).
 *
 * Mirrors `inlineSpacing` in `src/lib/markdownInline.ts` and `ios/AskHuman/Resources/WebMarkdown/render.js`,
 * verified against `ios/Fixtures/wire-v1/inline_spacing.json`.
 */
class InlineSpacingTracker<T : Any>(
    private val mark: (item: T, edge: InlineEdge) -> Unit,
) {
    private var previousText: String? = null
    private var previousItem: T? = null

    fun reset() {
        previousText = null
        previousItem = null
    }

    fun text(value: String) {
        if (value.isEmpty()) return
        val prev = previousItem
        if (prev != null && InlineSpacing.startsWithLetterOrNumber(value)) {
            mark(prev, InlineEdge.AFTER)
        }
        previousItem = null
        previousText = value
    }

    fun item(value: T) {
        val prevItem = previousItem
        val prevText = previousText
        if (prevItem != null || (prevText != null && InlineSpacing.endsWithWordOrMark(prevText))) {
            mark(value, InlineEdge.BEFORE)
        }
        previousText = null
        previousItem = value
    }
}

/** Unicode boundary helpers and high-level Markdown inline-spacing analysis. */
object InlineSpacing {
    /** Matches JS `/^[\p{L}\p{N}]/u`. */
    fun startsWithLetterOrNumber(text: String): Boolean {
        if (text.isEmpty()) return false
        return isLetterOrNumber(text.codePointAt(0))
    }

    /** Matches JS `/[\p{L}\p{M}\p{N}]$/u`. */
    fun endsWithWordOrMark(text: String): Boolean {
        if (text.isEmpty()) return false
        return isLetterMarkOrNumber(text.codePointBefore(text.length))
    }

    private fun isLetterOrNumber(cp: Int): Boolean = when (Character.getType(cp)) {
        Character.UPPERCASE_LETTER.toInt(),
        Character.LOWERCASE_LETTER.toInt(),
        Character.TITLECASE_LETTER.toInt(),
        Character.MODIFIER_LETTER.toInt(),
        Character.OTHER_LETTER.toInt(),
        Character.DECIMAL_DIGIT_NUMBER.toInt(),
        Character.LETTER_NUMBER.toInt(),
        Character.OTHER_NUMBER.toInt(),
        -> true
        else -> false
    }

    private fun isLetterMarkOrNumber(cp: Int): Boolean = when (Character.getType(cp)) {
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt(),
        -> true
        else -> isLetterOrNumber(cp)
    }

    /**
     * Result of analyzing a Markdown inline snippet for spacing parity:
     * [text] is the exact visible text and [gaps] lists the [InlineGap] of every `<a>` and `<code>`
     * element in document order (matching `querySelectorAll("a, code")`).
     */
    data class Analysis(
        val text: String,
        val gaps: List<InlineGap>,
    )

    /**
     * Computes exact visible text and inline spacing gaps for Markdown [source], matching
     * desktop `renderMarkdown` and iOS `render.js` across `ios/Fixtures/wire-v1/inline_spacing.json`.
     */
    fun analyze(source: String): Analysis = MarkdownParser.analyzeInlineSpacing(source)
}
