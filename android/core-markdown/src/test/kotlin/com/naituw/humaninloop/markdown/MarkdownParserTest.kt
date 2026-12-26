package com.naituw.humaninloop.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test(timeout = 3_000)
    fun onlyAsciiIndentationStartsAQuoteAndParsingAlwaysAdvances() {
        val paragraph = MarkdownBlock.Paragraph(InlineText.plain("> A"))
        val after = MarkdownBlock.Paragraph(InlineText.plain("B"))
        assertEquals(listOf(paragraph, after), MarkdownParser.parse("\t> A\n\nB"))
        assertEquals(listOf(paragraph, after), MarkdownParser.parse("\u3000> A\n\nB"))
        val quote = MarkdownBlock.Quote(listOf(MarkdownBlock.Paragraph(InlineText.plain("A"))))
        assertEquals(listOf(quote, after), MarkdownParser.parse("   > A\n\nB"))
        assertEquals(listOf("one\n> two"), MarkdownParser.parse("one\n\t> two").map { it.plainText })
    }

    @Test
    fun htmlBreaksBelongToCellAndSurviveCopyRoundTrip() {
        val source = "| A<br>B | C |\n|---|---|\n| one<br/><BR />two | `<br>` |"
        val table = (MarkdownParser.parse(source).first() as MarkdownBlock.Table).table
        assertEquals("A\nB", table.header[0].text)
        assertEquals("one\n\ntwo", table.rows[0][0].text)
        assertEquals("<br>", table.rows[0][1].text)
        val copied = WideBlockHeuristic.markdownTable(table)
        assertTrue(copied.contains("one<br><br>two"))
        assertEquals(listOf(MarkdownBlock.Table(table)), MarkdownParser.parse(copied))
    }

    @Test
    fun htmlFallbackKeepsLiteralTagsAndDisclosureContent() {
        val parsed = MarkdownParser.parse("List<T> &lt;br&gt; \\<br> <kbd>K</kbd> a<br>b")
        assertEquals(listOf("List<T> <br> <br> K a\nb"), parsed.map { it.plainText })
        assertEquals(
            "Title Result",
            MarkdownParser.plainText("<details>\n<summary>Title</summary>\n\n**Result**\n\n</details>"),
        )
    }

    @Test
    fun headingsAndParagraphs() {
        val blocks = MarkdownParser.parse("# Title\n\nFirst paragraph.\n\n## Sub\n\nSecond one.")
        assertEquals(4, blocks.size)
        val h1 = blocks[0] as MarkdownBlock.Heading
        assertEquals(1, h1.level)
        assertEquals("Title", h1.text.text)
        assertEquals("First paragraph.", blocks[1].plainText)
        val h2 = blocks[2] as MarkdownBlock.Heading
        assertEquals(2, h2.level)
        assertEquals("Sub", h2.text.text)
        assertEquals("Second one.", blocks[3].plainText)
    }

    @Test
    fun inlineFormattingStaysInInlineRuns() {
        val blocks = MarkdownParser.parse("Some **bold**, *italic*, `code` and [a link](https://example.com).")
        val paragraph = (blocks.first() as MarkdownBlock.Paragraph).text
        assertEquals("Some bold, italic, code and a link.", paragraph.text)
        assertTrue(paragraph.runs.any { it.style.bold && it.text == "bold" })
        assertTrue(paragraph.runs.any { it.style.italic && it.text == "italic" })
        assertTrue(paragraph.runs.any { it.style.code && it.text == "code" })
        assertEquals(listOf("https://example.com"), paragraph.runs.mapNotNull { it.style.link })
    }

    @Test
    fun listsKeepOrderNestingAndStartNumbers() {
        val blocks = MarkdownParser.parse("- one\n- two\n  - nested\n- three\n\n3. third\n4. fourth")
        val bullets = blocks[0] as MarkdownBlock.ListBlock
        assertFalse(bullets.ordered)
        assertEquals(3, bullets.items.size)
        assertEquals(listOf("one"), bullets.items[0].blocks.map { it.plainText })
        assertEquals(2, bullets.items[1].blocks.size)
        val nested = bullets.items[1].blocks[1] as MarkdownBlock.ListBlock
        assertEquals(listOf("nested"), nested.items.first().blocks.map { it.plainText })

        val numbered = blocks[1] as MarkdownBlock.ListBlock
        assertTrue(numbered.ordered)
        assertEquals(3, numbered.start)
        assertEquals(2, numbered.items.size)
    }

    @Test
    fun blockQuotesCodeBlocksAndRules() {
        val blocks = MarkdownParser.parse("> quoted\n> text\n\n```kotlin\nval x = 1\nprintln(x)\n```\n\n---\n\nafter")
        val quote = blocks[0] as MarkdownBlock.Quote
        assertEquals(listOf("quoted\ntext"), quote.blocks.map { it.plainText })
        assertEquals(MarkdownBlock.Code(language = "kotlin", text = "val x = 1\nprintln(x)"), blocks[1])
        assertEquals(MarkdownBlock.Rule, blocks[2])
        assertEquals("after", blocks[3].plainText)
    }

    @Test
    fun tablesCarryHeaderRowsAndAlignments() {
        val blocks = MarkdownParser.parse("| Name | Count | Note |\n|:--|--:|:-:|\n| a | 1 | x |\n| b | 22 | y |")
        val table = (blocks.first() as MarkdownBlock.Table).table
        assertEquals(listOf("Name", "Count", "Note"), table.header.map { it.text })
        assertEquals(2, table.rows.size)
        assertEquals(listOf("b", "22", "y"), table.rows[1].map { it.text })
        assertEquals(
            listOf(
                MarkdownTable.Alignment.LEADING,
                MarkdownTable.Alignment.TRAILING,
                MarkdownTable.Alignment.CENTER,
            ),
            table.alignments,
        )
    }

    @Test
    fun imagesBecomeBlocksOfTheirOwn() {
        val blocks = MarkdownParser.parse("Before ![diagram](ahasset://abc123) after")
        assertEquals(3, blocks.size)
        assertEquals("Before", blocks[0].plainText.trim())
        assertEquals(MarkdownBlock.Image(source = "ahasset://abc123", alt = "diagram"), blocks[1])
        assertEquals("after", blocks[2].plainText.trim())
    }

    @Test
    fun lineBreakInsideParagraphStaysLineBreak() {
        val blocks = MarkdownParser.parse("first line\nsecond line\n\nnext paragraph\\\nhard break  \nend")
        assertEquals(listOf("first line\nsecond line", "next paragraph\nhard break\nend"), blocks.map { it.plainText })
        val list = MarkdownParser.parse("- item\n  continued").first() as MarkdownBlock.ListBlock
        assertEquals(listOf("item\ncontinued"), list.items.first().blocks.map { it.plainText })
    }

    @Test
    fun plainTextDropsMarkupAndCollapsesWhitespace() {
        assertEquals("first second third", MarkdownParser.plainText("first\nsecond\n\nthird"))
        assertEquals(emptyList<MarkdownBlock>(), MarkdownParser.parse(""))
        assertEquals(listOf("just text"), MarkdownParser.parse("just text").map { it.plainText })
        assertEquals(
            "Heading Some bold text a b",
            MarkdownParser.plainText("# Heading\n\nSome **bold** text\n\n- a\n- b"),
        )
    }
}
