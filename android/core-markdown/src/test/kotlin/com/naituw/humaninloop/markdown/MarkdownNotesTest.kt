package com.naituw.humaninloop.markdown

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownNotesTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun fixtureObject() =
        json.parseToJsonElement(FixtureLoader.readText("wire-v1/markdown-notes.json")).jsonObject

    @Test
    fun footnoteFixtureKeepsDefinitionVisibleAndLinksToId() {
        val source = fixtureObject()["footnote"]!!.jsonPrimitive.content
        val html = MarkdownHtml.renderMarkdownToHtml(source)
        val doc = MiniDom.parse(html)

        val refLink = doc.querySelectorAll(".footnote-reference a").first()
        assertEquals("#note", refLink.attrs["href"])
        assertEquals("1", refLink.textContent())

        val defPara = doc.querySelectorAll("#note p").first()
        assertEquals("此处是脚注的内容。", defPara.textContent())

        val entries = MarkdownNotes.extractFootnotes(source)
        assertEquals(1, entries.size)
        assertEquals("note", entries[0].label)
        assertEquals(1, entries[0].number)
        assertEquals("此处是脚注的内容。", entries[0].content)
    }

    @Test
    fun repeatedFootnoteFixtureSharesNumberAndRendersFormatting() {
        val source = fixtureObject()["repeated"]!!.jsonPrimitive.content
        val html = MarkdownHtml.renderMarkdownToHtml(source)
        val doc = MiniDom.parse(html)

        val refs = doc.querySelectorAll("a[href='#a']")
        assertEquals(listOf("1", "1"), refs.map { it.textContent() })

        val strong = doc.querySelectorAll(".footnote-definition strong").first()
        assertEquals("加粗", strong.textContent())

        // Orphan / unreferenced definitions stay visible in document order.
        val orphan = MiniDom.parse(MarkdownHtml.renderMarkdownToHtml("[^unused]: 仍需显示"))
        assertTrue(orphan.textContent().contains("仍需显示"))
    }

    @Test
    fun footnoteEscapesHtmlInLabel() {
        val html = MarkdownHtml.renderMarkdownToHtml("看[^a\"><b>]。\n\n[^a\"><b>]: 注释")
        val doc = MiniDom.parse(html)
        assertTrue(doc.querySelectorAll("b").isEmpty())
        val def = doc.querySelectorAll(".footnote-definition").first()
        assertEquals("a\"><b>", def.attrs["id"])
    }

    @Test
    fun tasksFixtureRendersNestedReadOnlyCheckboxes() {
        val source = fixtureObject()["tasks"]!!.jsonPrimitive.content
        val html = MarkdownHtml.renderMarkdownToHtml(source)
        val doc = MiniDom.parse(html)

        val boxes = doc.querySelectorAll("li input[type='checkbox']")
        assertEquals(3, boxes.size)
        assertTrue(boxes.all { it.attrs.containsKey("disabled") })
        assertEquals(listOf(true, false, true), boxes.map { it.attrs.containsKey("checked") })

        val tasks = MarkdownNotes.extractTaskItems(source)
        assertEquals(3, tasks.size)
        assertEquals(listOf(true, false, true), tasks.map { it.checked })
        assertEquals(listOf(0, 0, 1), tasks.map { it.depth })
        assertEquals(listOf("检查工具栏", "复测消息提醒", "深色外观"), tasks.map { it.text })
    }

    @Test
    fun literalFixtureKeepsCodeEscapedTasksAndMissingFootnotesPlain() {
        val source = fixtureObject()["literal"]!!.jsonPrimitive.content
        val html = MarkdownHtml.renderMarkdownToHtml(source)
        val doc = MiniDom.parse(html)

        assertTrue(doc.textContent().contains("[^missing]"))
        assertTrue(doc.querySelectorAll("input, .footnote-reference").isEmpty())
        assertTrue(MarkdownNotes.extractTaskItems(source).isEmpty())
        assertTrue(MarkdownNotes.extractFootnotes(source).isEmpty())
    }

    @Test
    fun breaksFixturePreservesLineBreakAndLinkifiesOnlyBareUrlOutsideCode() {
        val source = fixtureObject()["breaks"]!!.jsonPrimitive.content
        val html = MarkdownHtml.renderMarkdownToHtml(source)
        val doc = MiniDom.parse(html)

        assertEquals(1, doc.querySelectorAll("br").size)
        assertEquals(
            listOf("https://example.org/report"),
            doc.querySelectorAll("a").map { it.attrs["href"] },
        )
    }

    @Test
    fun relocateNotesHandlesExactShiftedWhitespaceNormalizedAndMissingQuotes() {
        val text = "Hello   world, hello world again!"
        val notes = listOf(
            NoteAnchor(id = 1, start = 0, end = 5, quote = "Hello"),
            NoteAnchor(id = 2, start = 18, end = 29, quote = "hello world"),
            NoteAnchor(id = 3, start = 0, end = 10, quote = "Hello world"),
            NoteAnchor(id = 4, start = 0, end = 4, quote = "absent"),
        )
        val relocated = MarkdownNotes.relocateNotes(text, notes)
        assertTrue(relocated[0].located)
        assertEquals(0, relocated[0].start)
        assertEquals(5, relocated[0].end)

        // Picks the occurrence closest to original offset (15..26).
        assertTrue(relocated[1].located)
        assertEquals(15, relocated[1].start)
        assertEquals(26, relocated[1].end)

        // Whitespace-collapsed fallback locates "Hello   world" at 0..13.
        assertTrue(relocated[2].located)
        assertEquals(0, relocated[2].start)
        assertEquals(13, relocated[2].end)

        assertFalse(relocated[3].located)

        assertEquals(1, MarkdownNotes.overlappingNoteId(relocated, 3, 8))
        assertNull(MarkdownNotes.overlappingNoteId(relocated, 26, 30))
        assertEquals("a b c", MarkdownNotes.normalizeQuote("  a \n\t b   c  "))
    }
}
