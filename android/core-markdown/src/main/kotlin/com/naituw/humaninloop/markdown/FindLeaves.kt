package com.naituw.humaninloop.markdown

/** Path to a leaf inside a [MarkdownBlock] tree, from outermost block index inward. */
typealias FindPath = List<Int>

/**
 * One searchable run of a rendered document's text in reading order.
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHMarkdown/FindLeaves.swift`.
 */
data class FindLeaf(
    val path: FindPath,
    val text: String,
    val collapsesWhitespace: Boolean = true,
)

/** Extracts searchable [FindLeaf] nodes from a parsed [MarkdownBlock] tree in reading order. */
object FindLeaves {
    /**
     * Collects leaves in reading order with stable structural paths:
     * - Top-level block: `[index]`
     * - List item block: `[list, item, block]`
     * - Quote inner block: `[quote, block]`
     * - Table header cell: `[table, 0, column]`
     * - Table body cell: `[table, 1 + row, column]`
     * - Footnote definition block: `[footnote, block]`
     */
    fun of(blocks: List<MarkdownBlock>): List<FindLeaf> {
        val leaves = ArrayList<FindLeaf>()
        collect(blocks, emptyList(), leaves)
        return leaves
    }

    private fun collect(blocks: List<MarkdownBlock>, prefix: FindPath, leaves: MutableList<FindLeaf>) {
        for ((index, block) in blocks.withIndex()) {
            val path = prefix + index
            when (block) {
                is MarkdownBlock.Heading -> append(block.text.text, path, leaves)
                is MarkdownBlock.Paragraph -> append(block.text.text, path, leaves)
                is MarkdownBlock.ListBlock -> {
                    for ((itemIndex, item) in block.items.withIndex()) {
                        collect(item.blocks, path + itemIndex, leaves)
                    }
                }
                is MarkdownBlock.Quote -> collect(block.blocks, path, leaves)
                is MarkdownBlock.Code -> append(block.text, path, leaves, collapsesWhitespace = false)
                is MarkdownBlock.Table -> {
                    for ((column, cell) in block.table.header.withIndex()) {
                        append(cell.text, path + listOf(0, column), leaves)
                    }
                    for ((row, cells) in block.table.rows.withIndex()) {
                        for ((column, cell) in cells.withIndex()) {
                            append(cell.text, path + listOf(1 + row, column), leaves)
                        }
                    }
                }
                is MarkdownBlock.Image -> append(block.alt, path, leaves)
                is MarkdownBlock.FootnoteDefinition -> collect(block.blocks, path, leaves)
                MarkdownBlock.Rule -> Unit
            }
        }
    }

    private fun append(
        text: String,
        path: FindPath,
        leaves: MutableList<FindLeaf>,
        collapsesWhitespace: Boolean = true,
    ) {
        if (text.isEmpty()) return
        leaves.add(FindLeaf(path = path, text = text, collapsesWhitespace = collapsesWhitespace))
    }
}
