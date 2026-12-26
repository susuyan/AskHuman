package com.naituw.humaninloop.markdown

/** Inline presentation attributes on a run of [InlineText]. */
data class InlineStyle(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strikethrough: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
    val todoRefId: String? = null,
    val footnoteLabel: String? = null,
    val footnoteNumber: Int? = null,
    val gap: InlineGap = InlineGap.NONE,
)

/** A contiguous run of inline text sharing one [InlineStyle]. */
data class InlineRun(
    val text: String,
    val style: InlineStyle = InlineStyle(),
)

/**
 * Pure-JVM rich inline text representation (Android equivalent of Foundation `AttributedString`).
 * UI layers map [runs] straight into Compose `AnnotatedString`.
 */
data class InlineText(
    val runs: List<InlineRun> = emptyList(),
) {
    /** Concatenated plain characters of all runs without markup. */
    val text: String
        get() = buildString {
            for (run in runs) append(run.text)
        }

    fun isEmpty(): Boolean = runs.all { it.text.isEmpty() }

    companion object {
        val EMPTY: InlineText = InlineText(emptyList())

        fun plain(text: String): InlineText =
            if (text.isEmpty()) EMPTY else InlineText(listOf(InlineRun(text)))
    }
}

/**
 * One block of a parsed Markdown document for native Compose fallback rendering and structural
 * text search ([FindLeaves]). Mirrors `ios/Packages/AskHumanKit/Sources/AHMarkdown/MarkdownBlocks.swift`.
 */
sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: InlineText) : MarkdownBlock
    data class Paragraph(val text: InlineText) : MarkdownBlock
    data class ListBlock(
        val ordered: Boolean,
        val start: Int,
        val items: List<MarkdownListItem>,
    ) : MarkdownBlock

    data class Quote(val blocks: List<MarkdownBlock>) : MarkdownBlock
    data class Code(val language: String?, val text: String) : MarkdownBlock
    data class Table(val table: MarkdownTable) : MarkdownBlock

    /** Standalone image block; [source] is the authored destination and [alt] is the description. */
    data class Image(val source: String, val alt: String) : MarkdownBlock

    /** Footnote definition block (`[^label]: ...`) numbered in document order. */
    data class FootnoteDefinition(
        val label: String,
        val number: Int,
        val blocks: List<MarkdownBlock>,
    ) : MarkdownBlock

    data object Rule : MarkdownBlock

    /** Plain text of the block without any markup, for previews and accessibility. */
    val plainText: String
        get() = when (this) {
            is Heading -> text.text
            is Paragraph -> text.text
            is ListBlock -> items.joinToString(" ") { item -> item.blocks.joinToString(" ") { it.plainText } }
            is Quote -> blocks.joinToString(" ") { it.plainText }
            is Code -> text
            is Table -> (table.header + table.rows.flatten()).joinToString(" ") { it.text }
            is Image -> alt
            is FootnoteDefinition -> blocks.joinToString(" ") { it.plainText }
            Rule -> ""
        }
}

/**
 * One item inside a [MarkdownBlock.ListBlock].
 * [checked] is non-null for read-only task-list items (`- [x]` -> `true`, `- [ ]` -> `false`).
 */
data class MarkdownListItem(
    val blocks: List<MarkdownBlock>,
    val checked: Boolean? = null,
)

/** Parsed GFM table block with column alignments. */
data class MarkdownTable(
    val header: List<InlineText>,
    val rows: List<List<InlineText>>,
    val alignments: List<Alignment>,
) {
    enum class Alignment {
        LEADING,
        CENTER,
        TRAILING,
    }
}
