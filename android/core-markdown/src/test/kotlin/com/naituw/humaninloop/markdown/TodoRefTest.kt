package com.naituw.humaninloop.markdown

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoRefTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val sampleId = "a1b2c3d4-0000-4000-8000-000000000001"

    private fun fixtureObject() =
        json.parseToJsonElement(FixtureLoader.readText("wire-v1/todo_refs.json")).jsonObject

    @Test
    fun everySharedHrefCaseMatchesExpectedId() {
        val cases = fixtureObject()["hrefs"]!!.jsonArray
        assertFalse(cases.isEmpty())
        for (item in cases) {
            val obj = item.jsonObject
            val href = obj["href"]!!.jsonPrimitive.content
            val expected = obj["id"].takeUnless { it is JsonNull }?.jsonPrimitive?.content
            val why = obj["why"]!!.jsonPrimitive.content
            assertEquals("$href ($why)", expected, TodoRef.idOfHref(href))
        }
    }

    @Test
    fun everySharedLabelCaseMatchesExpectedLabel() {
        val cases = fixtureObject()["labels"]!!.jsonArray
        assertFalse(cases.isEmpty())
        for (item in cases) {
            val obj = item.jsonObject
            val text = obj["text"]!!.jsonPrimitive.content
            val expected = obj["label"]!!.jsonPrimitive.content
            assertEquals(text, expected, TodoRef.labelFor(text))
        }
    }

    @Test
    fun everySharedFlattenCaseMatchesExpectedPlainText() {
        val cases = fixtureObject()["flatten"]!!.jsonArray
        assertFalse(cases.isEmpty())
        for (item in cases) {
            val obj = item.jsonObject
            val text = obj["text"]!!.jsonPrimitive.content
            val expected = obj["plain"]!!.jsonPrimitive.content
            val why = obj["why"]!!.jsonPrimitive.content
            assertEquals(why, expected, TodoRef.flatten(text))
        }
    }

    @Test
    fun idsInReturnsDistinctIdsInOrderOfAppearance() {
        val other = "b2c3d4e5-0000-4000-8000-000000000002"
        val first = TodoRef.link("one", sampleId)
        val second = TodoRef.link("two", other)
        val texts = listOf(
            "$second then $first",
            "$first again, `[x](askhuman://todo/in-code)`",
            "no reference here",
        )
        assertEquals(listOf(other, sampleId), TodoRef.idsIn(texts))
        assertTrue(TodoRef.idsIn(listOf("plain", "")).isEmpty())
    }

    @Test
    fun prefixNeverSplitsInsideReference() {
        val reference = TodoRef.link("Fix it", sampleId)
        val text = "ab $reference cd"
        val start = 3
        val end = start + reference.codePointCount(0, reference.length)
        assertEquals("ab", TodoRef.prefix(text, 2))
        assertEquals("ab ", TodoRef.prefix(text, 3))
        for (inside in (start + 1) until end) {
            assertEquals("cut at $inside", "ab ", TodoRef.prefix(text, inside))
        }
        assertEquals("ab $reference", TodoRef.prefix(text, end))
        assertEquals(text, TodoRef.prefix(text, 1_000))
        assertEquals("语言语", TodoRef.prefix("语言语言", 3))
        assertEquals("", TodoRef.prefix("", 5))
    }

    @Test
    fun linkRoundTripsThroughFindAndAwkwardLabelsStayValid() {
        val link = TodoRef.link("Fix the [login] page", sampleId)
        assertEquals("[Fix the (login) page](askhuman://todo/$sampleId)", link)
        val found = TodoRef.find("see $link now")
        assertEquals(1, found.size)
        assertEquals(sampleId, found[0].id)
        assertEquals("Fix the (login) page", found[0].label)

        for (text in listOf(
            "ends with a backslash \\",
            "\\",
            "a \\] b",
            "cut inside `a code span` and `another",
            "`",
            "``",
        )) {
            val message = "see ${TodoRef.link(text, sampleId)} and `code` after"
            val refs = TodoRef.find(message)
            assertEquals("text=$text", 1, refs.size)
            assertEquals(sampleId, refs[0].id)
            assertFalse(TodoRef.labelFor(text).any { it in "\\`[]" })
        }
    }

    @Test
    fun idOfReferenceAcceptsHrefOrSingleWholeLinkOnly() {
        assertEquals(sampleId, TodoRef.idOfReference("askhuman://todo/$sampleId"))
        assertEquals(sampleId, TodoRef.idOfReference(" [Fix it](askhuman://todo/$sampleId) "))
        assertNull(TodoRef.idOfReference(sampleId))
        assertNull(TodoRef.idOfReference("[Fix it](https://example.com)"))
        assertNull(TodoRef.idOfReference("[a](askhuman://todo/$sampleId) [b](askhuman://todo/$sampleId)"))
        assertNull(TodoRef.idOfReference("see [a](askhuman://todo/$sampleId)"))
    }

    @Test
    fun codeBlocksImagesAndMultilineLabelsAreIgnored() {
        assertFalse(TodoRef.mayContain("[x](https://example.com)"))
        assertTrue(TodoRef.mayContain("[x](ASKHUMAN://TODO/abc)"))
        assertTrue(TodoRef.find("`[x](askhuman://todo/$sampleId)`").isEmpty())
        assertTrue(TodoRef.find("![x](askhuman://todo/$sampleId)").isEmpty())
        assertTrue(TodoRef.find("~~~\n[x](askhuman://todo/$sampleId)").isEmpty())
        assertTrue(TodoRef.find("[a\nb](askhuman://todo/$sampleId)").isEmpty())

        val nested = TodoRef.find("[a [b](askhuman://todo/$sampleId)")
        assertEquals(1, nested.size)
        assertEquals("b", nested[0].label)

        val escaped = TodoRef.find("[a \\] b](askhuman://todo/$sampleId)")
        assertEquals(1, escaped.size)
        assertEquals("a ] b", escaped[0].label)
    }
}
