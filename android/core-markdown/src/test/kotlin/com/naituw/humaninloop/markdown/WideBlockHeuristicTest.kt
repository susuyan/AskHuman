package com.naituw.humaninloop.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WideBlockHeuristicTest {
    private fun wrap(text: String): Boolean =
        WideBlockHeuristic.shouldDefaultWrap(language = "text", text = text)

    @Test
    fun languageUsesOnlyFirstToken() {
        val wrappingLanguages = listOf(
            null, "", "  ", "Text", "TXT", "plain", "plaintext", "MARKDOWN linenos",
            "md", "log", " output\tstuff", "prompt", "quote", "note", "doc",
        )
        for (lang in wrappingLanguages) {
            assertTrue("expected wrap for $lang", WideBlockHeuristic.shouldDefaultWrap(lang, "A paragraph."))
        }
        val codeLanguages = listOf("swift", "rs", "JSON", "yaml", "sh", "sql", "diff", "javascript text", "ascii", "mermaid", "mmd")
        for (lang in codeLanguages) {
            assertFalse("expected no-wrap for $lang", WideBlockHeuristic.shouldDefaultWrap(lang, "hi"))
        }
    }

    @Test
    fun entireBoxDrawingRangeDisablesWrap() {
        for (cp in 0x2500..0x257F) {
            assertFalse("U+${cp.toString(16)}", wrap("before${cp.toChar()}after"))
        }
        assertFalse(wrap("Sources\n└── main.kt"))
        assertTrue(wrap("An arrow → and a block ▀."))
    }

    @Test
    fun bordersNeedTwoCompleteLines() {
        assertFalse(wrap("  +---+===+  \r\ntext\r\n +===+ "))
        assertTrue(wrap("+---+\n| x |"))
        assertFalse(wrap("| a |\n\n| b |"))
        assertTrue(wrap("+---+\nsee | x | here"))
    }

    @Test
    fun alignmentNeedsInternalGapsOnThreeDistinctLines() {
        assertFalse(wrap("AAAAA   one\nAAA   two\nAAAAAAA   three"))
        assertFalse(wrap("NAME   AGE\na      123\nlong   4"))
        assertFalse(wrap("🍎a   x\nabc   y\nabc   z"))
        assertTrue(wrap("A   one\nAAAAAA   two\nAAAAAAAAAAA   three"))
        assertTrue(wrap("a   b   c   d\na   b\nnormal"))
        assertTrue(wrap("   indented   \n   indented   \n   indented   "))
        assertTrue(wrap("a  x\na  y\na  z"))
        assertTrue(wrap("word\t   word\nword\t   word\nword\t   word"))
        assertTrue(wrap(""))
    }

    @Test
    fun alignmentUsesTerminalColumnsForCjkHangulAndFullwidthForms() {
        // The second field starts at display column 19 on every line.
        assertFalse(wrap("ID                 x\n服务名称           y\n后台任务部署名称   z"))
        assertFalse(wrap("ＩＤ               x\n서비스명           y\n后台任务部署名称   z"))
        // Equal UTF-16 offsets alone do not imply aligned columns.
        assertTrue(wrap("ID         x\n服务名称       y\n后台任务部署名称    z"))
    }

    @Test
    fun clipboardMarkdownPreservesLiteralEntities() {
        val source = "| Value |\n| --- |\n| &amp;copy; &amp; &amp;#65; |"
        val table = (MarkdownParser.parse(source).first() as MarkdownBlock.Table).table
        val markdown = WideBlockHeuristic.markdownTable(table)
        assertTrue(markdown.contains("| &amp;copy; & &amp;#65; |"))
        assertEquals(listOf(MarkdownBlock.Table(table)), MarkdownParser.parse(markdown))
    }

    @Test
    fun markdownTablePreservesStructureAndInlineMarkup() {
        val source = "| A | B | C |\n| --- | :---: | ---: |\n| **bold** | `x` | [site](https://example.org) |"
        val parsed = (MarkdownParser.parse(source).first() as MarkdownBlock.Table).table
        val table = parsed.copy(
            rows = parsed.rows + listOf(
                listOf(InlineText.plain("a|b\\c\nd"), InlineText.plain("*literal*")),
            ),
        )
        val result = WideBlockHeuristic.markdownTable(table)
        assertEquals(
            """
            | A | B | C |
            | --- | :---: | ---: |
            | **bold** | `x` | [site](<https://example.org>) |
            | a\|b\\c<br>d | \*literal\* |  |
            """.trimIndent(),
            result,
        )
        assertEquals("", WideBlockHeuristic.markdownTable(MarkdownTable(emptyList(), emptyList(), emptyList())))
    }

    @Test
    fun headerOnlyTableAndCodeContainingBackticksRoundTrip() {
        val code = InlineText(listOf(InlineRun("`a|b`", InlineStyle(code = true))))
        val table = MarkdownTable(header = listOf(code), rows = emptyList(), alignments = emptyList())
        val markdown = WideBlockHeuristic.markdownTable(table)
        assertEquals("| `` `a\\|b` `` |\n| --- |", markdown)
        val parsed = (MarkdownParser.parse(markdown).first() as MarkdownBlock.Table).table
        assertEquals(table.header, parsed.header)
    }
}
