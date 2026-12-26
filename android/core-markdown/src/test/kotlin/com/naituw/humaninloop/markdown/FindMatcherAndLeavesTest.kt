package com.naituw.humaninloop.markdown

import org.junit.Assert.assertEquals
import org.junit.Test

class FindMatcherAndLeavesTest {
    private fun ranges(
        query: String,
        text: String,
        caseSensitive: Boolean = false,
        collapsing: Boolean = true,
    ): List<IntRange> = FindMatcher.ranges(query, text, caseSensitive, collapsing)

    @Test
    fun caseIsIgnoredUnlessRequested() {
        assertEquals(listOf(2 until 6, 11 until 15), ranges("fish", "A Fish and fish"))
        assertEquals(listOf(2 until 6), ranges("Fish", "A Fish and fish", caseSensitive = true))
        assertEquals(emptyList<IntRange>(), ranges("FISH", "A Fish and fish", caseSensitive = true))
    }

    @Test
    fun matchesDoNotOverlap() {
        assertEquals(listOf(0 until 2, 2 until 4), ranges("aa", "aaaaa"))
    }

    @Test
    fun emptyQueryOrTextOrLongerQueryReturnsEmpty() {
        assertEquals(emptyList<IntRange>(), ranges("", "abc"))
        assertEquals(emptyList<IntRange>(), ranges("a", ""))
        assertEquals(emptyList<IntRange>(), ranges("abcd", "abc"))
    }

    @Test
    fun whitespaceAndNbspCollapseInProse() {
        assertEquals(listOf(0 until 5), ranges("a b", "a\n  b"))
        assertEquals(listOf(0 until 3), ranges("a    b", "a b"))
        assertEquals(listOf(0 until 3), ranges("a\u00A0b", "a b"))
        assertEquals(listOf(2 until 7), ranges("a b", "x a \t b y"))
        assertEquals(listOf(0 until 4), ranges("a ", "a   b"))
    }

    @Test
    fun codeKeepsExactSpacesAndLineBreaks() {
        assertEquals(emptyList<IntRange>(), ranges("a b", "a\nb", collapsing = false))
        assertEquals(listOf(0 until 3), ranges("a b", "a b", collapsing = false))
        assertEquals(listOf(0 until 3), ranges("a  b", "a b", collapsing = false))
        assertEquals(emptyList<IntRange>(), ranges("a b", "a  b", collapsing = false))
    }

    @Test
    fun graphemeClusterAndUtf16OffsetsStayAccurate() {
        assertEquals(listOf(2 until 4), ranges("世界", "你好世界!"))
        // Emoji + skin-tone modifier is one grapheme cluster.
        assertEquals(listOf(2 until 4), ranges("ok", "👍🏽 ok"))
        // UTF-16 offset maps cleanly to substring("ok") for Compose AnnotatedString.
        val emojiText = "👍🏽 ok"
        val utf16 = FindMatcher.utf16Ranges("ok", emojiText)
        assertEquals(listOf("ok"), utf16.map { emojiText.substring(it) })

        // Decomposed e + combining acute matches precomposed é.
        assertEquals(listOf(3 until 4, 5 until 6), ranges("é", "cafe\u0301 é"))
        val accentText = "cafe\u0301 é"
        val accentUtf16 = FindMatcher.utf16Ranges("é", accentText)
        assertEquals(listOf("e\u0301", "é"), accentUtf16.map { accentText.substring(it) })

        // Dotted capital I keeps offset alignment for characters after it.
        assertEquals(listOf(1 until 2), ranges("x", "İx"))
    }

    @Test
    fun matchCountIsCappedAtLimit() {
        val text = "a".repeat(FindMatcher.LIMIT + 100)
        assertEquals(FindMatcher.LIMIT, ranges("a", text).size)
    }

    @Test
    fun findLeavesCoversDocumentBlocksListsQuotesTablesAndImagesInReadingOrder() {
        val docLeaves = FindLeaves.of(
            MarkdownParser.parse(
                """
                # Title

                First paragraph with `code` in it.

                ```kotlin
                val x = 1
                ```

                Last one.
                """.trimIndent(),
            ),
        )
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3)), docLeaves.map { it.path })
        assertEquals(
            listOf("Title", "First paragraph with code in it.", "val x = 1", "Last one."),
            docLeaves.map { it.text },
        )
        assertEquals(listOf(true, true, false, true), docLeaves.map { it.collapsesWhitespace })

        val listLeaves = FindLeaves.of(MarkdownParser.parse("- one\n- two\n  - nested"))
        assertEquals(listOf("one", "two", "nested"), listLeaves.map { it.text })
        assertEquals(
            listOf(listOf(0, 0, 0), listOf(0, 1, 0), listOf(0, 1, 1, 0, 0)),
            listLeaves.map { it.path },
        )

        val quoteLeaves = FindLeaves.of(MarkdownParser.parse("> quoted\n\nafter"))
        assertEquals(listOf(listOf(0, 0), listOf(1)), quoteLeaves.map { it.path })
        assertEquals(listOf("quoted", "after"), quoteLeaves.map { it.text })

        val tableLeaves = FindLeaves.of(MarkdownParser.parse("| name | size |\n|:--|--:|\n| a | 1 |\n| b | 2 |"))
        assertEquals(listOf("name", "size", "a", "1", "b", "2"), tableLeaves.map { it.text })
        assertEquals(
            listOf(
                listOf(0, 0, 0), listOf(0, 0, 1),
                listOf(0, 1, 0), listOf(0, 1, 1),
                listOf(0, 2, 0), listOf(0, 2, 1),
            ),
            tableLeaves.map { it.path },
        )

        val imageAndRule = FindLeaves.of(MarkdownParser.parse("![the chart](chart.png)\n\n---\n\nend"))
        assertEquals(listOf("the chart", "end"), imageAndRule.map { it.text })
        assertEquals(listOf(listOf(0), listOf(2)), imageAndRule.map { it.path })

        assertEquals(emptyList<FindLeaf>(), FindLeaves.of(MarkdownParser.parse("")))
    }
}
