package com.naituw.humaninloop.markdown

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineSpacingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun everySharedInlineSpacingCasePreservesTextAndMarksExactGaps() {
        val cases = json.parseToJsonElement(FixtureLoader.readText("wire-v1/inline_spacing.json")).jsonArray
        assertFalse(cases.isEmpty())
        for (entry in cases) {
            val obj = entry.jsonObject
            val source = obj["source"]!!.jsonPrimitive.content
            val expectedText = obj["text"]!!.jsonPrimitive.content
            val expectedGaps = obj["gaps"]!!.jsonArray.map { it.jsonPrimitive.content }

            val actual = InlineSpacing.analyze(source)
            assertEquals("text mismatch for: $source", expectedText, actual.text)
            assertEquals(
                "gaps mismatch for: $source",
                expectedGaps,
                actual.gaps.map { it.wireName },
            )
        }
    }

    @Test
    fun trackerAdjacentItemsShareOneGapOnSecondItemOnly() {
        val marks = LinkedHashMap<String, InlineGap>()
        val tracker = InlineSpacingTracker<String> { item, edge ->
            marks[item] = (marks[item] ?: InlineGap.NONE).withEdge(edge)
        }
        tracker.item("first")
        tracker.item("second")
        tracker.text("结束")
        assertEquals(null, marks["first"])
        assertEquals(InlineGap.BOTH, marks["second"])
    }

    @Test
    fun unicodeWordBoundaryHelpersHandleCjkCombiningMarksAndPunctuation() {
        assertTrue(InlineSpacing.startsWithLetterOrNumber("补上"))
        assertTrue(InlineSpacing.startsWithLetterOrNumber("42"))
        assertFalse(InlineSpacing.startsWithLetterOrNumber("，"))
        assertFalse(InlineSpacing.startsWithLetterOrNumber(" "))
        assertTrue(InlineSpacing.endsWithWordOrMark("cafe\u0301"))
        assertTrue(InlineSpacing.endsWithWordOrMark("已在"))
        assertFalse(InlineSpacing.endsWithWordOrMark("（"))
    }
}
