package com.naituw.humaninloop.markdown

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class PreviewLineTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun fixtureObject() =
        json.parseToJsonElement(FixtureLoader.readText("preview-line/cases.json")).jsonObject

    @Test
    fun maxCharsMatchesSharedFixture() {
        assertEquals(fixtureObject()["maxChars"]!!.jsonPrimitive.int, PreviewLine.MAX_CHARS)
        assertEquals(40, PreviewLine.COMPACT_MAX_CHARS)
    }

    @Test
    fun everySharedFixtureCaseMatchesExpectedPreview() {
        val cases = fixtureObject()["cases"]!!.jsonArray
        assertFalse(cases.isEmpty())
        for (entry in cases) {
            val obj = entry.jsonObject
            val name = obj["name"]!!.jsonPrimitive.content
            val text = obj["text"]!!.jsonPrimitive.content
            val max = obj["max"]!!.jsonPrimitive.int
            val expected = obj["expected"]!!.jsonPrimitive.content
            assertEquals(name, expected, PreviewLine.make(text, max = max))
        }
    }

    @Test
    fun stoppingEarlyGivesExactSamePreviewAsWholeText() {
        val report = (listOf("## Summary") + (0 until 400).map { "- step $it finished and **checked**" })
            .joinToString("\n")
        val fixtureTexts = fixtureObject()["cases"]!!.jsonArray.map {
            it.jsonObject["text"]!!.jsonPrimitive.content
        }
        for (text in listOf(report) + fixtureTexts) {
            for (max in listOf(1, 5, 20, 40, 100)) {
                assertEquals(
                    "max=$max text=$text",
                    PreviewLine.clip(PreviewLine.flatten(text), max = max),
                    PreviewLine.make(text, max = max),
                )
            }
        }
    }

    @Test
    fun longTextReadsOnlyAsFarAsPreviewNeeds() {
        val lines = (0 until 5_000).joinToString("\n") { "line $it" }
        val read = PreviewLine.flatten(lines, stopAfter = 10)
        val count = read.codePointCount(0, read.length)
        assertTrue("expected 11..39 scalars read, got $count", count in 11..39)
        val full = PreviewLine.flatten(lines)
        assertTrue(full.codePointCount(0, full.length) > 40_000)
    }

    @Test
    fun characterCountsUseUnicodeScalarsNotGraphemeClusters() {
        assertEquals("你好，世界…", PreviewLine.make("你好，世界！再见", max = 5))
        assertEquals("😀😀😀…", PreviewLine.make("😀😀😀😀", max = 3))
        assertEquals("😀😀😀", PreviewLine.make("😀😀😀", max = 3))
        // A flag is two Unicode scalar values (regional indicators), so max=2 keeps one flag.
        assertEquals("🇨🇳…", PreviewLine.make("🇨🇳🇨🇳", max = 2))
    }

    @Test
    fun windowsAndClassicMacLineBreaksEndLines() {
        assertEquals("Title the body an item", PreviewLine.make("## Title\r\nthe body\r\n\r\n- an item"))
        assertEquals("one two", PreviewLine.make("one\rtwo"))
    }

    @Test
    fun compiledPatternsAvoidUnicodeCharacterClassFlagForAndroidArt() {
        val patterns = PreviewLine.compiledPatternsForTest
        assertTrue(patterns.isNotEmpty())
        for (pattern in patterns) {
            assertEquals(
                "Pattern '${pattern.pattern()}' must not use Pattern.UNICODE_CHARACTER_CLASS (unsupported on Android ART)",
                0,
                pattern.flags() and Pattern.UNICODE_CHARACTER_CLASS,
            )
        }
        // Verify Unicode whitespace (NBSP, ideographic space, NEL) still matches Markdown syntax.
        assertEquals("Heading", PreviewLine.make("##\u00A0Heading"))
        assertEquals("Item", PreviewLine.make("-\u3000Item"))
        assertEquals("Quote", PreviewLine.make(">\u0085Quote"))
        assertEquals("", PreviewLine.make("-\u00A0-\u3000-"))
    }
}
