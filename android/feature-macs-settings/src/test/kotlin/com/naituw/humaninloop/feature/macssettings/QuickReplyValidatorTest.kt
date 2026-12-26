package com.naituw.humaninloop.feature.macssettings

import com.naituw.humaninloop.protocol.Wire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickReplyValidatorTest {

    @Test
    fun rejectsEmptyAndWhitespaceOnlyReplies() {
        assertEquals(
            QuickReplyValidationResult.Invalid(QuickReplyValidationError.Empty),
            QuickReplyValidator.validate("", emptyList()),
        )
        assertEquals(
            QuickReplyValidationResult.Invalid(QuickReplyValidationError.Empty),
            QuickReplyValidator.validate("   \n\t  ", emptyList()),
        )
        assertNull(QuickReplyValidator.add(emptyList(), "   "))
    }

    @Test
    fun enforcesMaxCharacterLimitIncludingUnicodeCodePoints() {
        val exactMax = "a".repeat(Wire.QUICK_REPLY_MAX_CHARS)
        val valid = QuickReplyValidator.validate("  $exactMax  ", emptyList())
        assertEquals(QuickReplyValidationResult.Valid(exactMax), valid)

        val overMax = "a".repeat(Wire.QUICK_REPLY_MAX_CHARS + 1)
        assertEquals(
            QuickReplyValidationResult.Invalid(
                QuickReplyValidationError.TooLong(
                    count = Wire.QUICK_REPLY_MAX_CHARS + 1,
                    max = Wire.QUICK_REPLY_MAX_CHARS,
                ),
            ),
            QuickReplyValidator.validate(overMax, emptyList()),
        )

        // Surrogate-pair characters (e.g. U+1F680) count as 1 code point each, not 2 UTF-16 units.
        val rocket = "\uD83D\uDE80"
        val exactEmoji = rocket.repeat(Wire.QUICK_REPLY_MAX_CHARS)
        assertEquals(Wire.QUICK_REPLY_MAX_CHARS, QuickReplyValidator.characterCount(exactEmoji))
        assertTrue(QuickReplyValidator.validate(exactEmoji, emptyList()) is QuickReplyValidationResult.Valid)

        val tooManyEmoji = rocket.repeat(Wire.QUICK_REPLY_MAX_CHARS + 1)
        assertEquals(
            QuickReplyValidationResult.Invalid(
                QuickReplyValidationError.TooLong(
                    count = Wire.QUICK_REPLY_MAX_CHARS + 1,
                    max = Wire.QUICK_REPLY_MAX_CHARS,
                ),
            ),
            QuickReplyValidator.validate(tooManyEmoji, emptyList()),
        )
    }

    @Test
    fun enforcesMaxTemplateCountAndAllowsEditingAtCapacity() {
        val full = (1..Wire.QUICK_REPLIES_MAX).map { "Reply #$it" }
        assertEquals(10, Wire.QUICK_REPLIES_MAX)

        // Adding an 11th template must fail with LimitReached.
        assertEquals(
            QuickReplyValidationResult.Invalid(
                QuickReplyValidationError.LimitReached(max = Wire.QUICK_REPLIES_MAX),
            ),
            QuickReplyValidator.validate("Reply #11", full, editingIndex = null),
        )
        assertNull(QuickReplyValidator.add(full, "Reply #11"))

        // Editing an existing template at capacity must succeed.
        val edited = QuickReplyValidator.update(full, index = 2, raw = "Updated reply #3")
        assertEquals("Updated reply #3", edited?.get(2))
        assertEquals(Wire.QUICK_REPLIES_MAX, edited?.size)
    }

    @Test
    fun rejectsDuplicatesButPermitsUnchangedEditAtSameIndex() {
        val list = listOf("Looks good", "Please revise")

        assertEquals(
            QuickReplyValidationResult.Invalid(QuickReplyValidationError.Duplicate),
            QuickReplyValidator.validate("  Looks good  ", list, editingIndex = null),
        )
        assertEquals(
            QuickReplyValidationResult.Invalid(QuickReplyValidationError.Duplicate),
            QuickReplyValidator.validate("Looks good", list, editingIndex = 1),
        )
        assertEquals(
            QuickReplyValidationResult.Valid("Looks good"),
            QuickReplyValidator.validate("  Looks good ", list, editingIndex = 0),
        )
    }

    @Test
    fun supportsRemoveReorderAndSanitize() {
        val initial = listOf("First", "Second", "Third")

        assertEquals(listOf("Second", "First", "Third"), QuickReplyValidator.move(initial, 0, 1))
        assertEquals(listOf("First", "Third", "Second"), QuickReplyValidator.move(initial, 2, 1))
        assertEquals(initial, QuickReplyValidator.move(initial, -1, 1))
        assertEquals(listOf("First", "Third"), QuickReplyValidator.remove(initial, 1))

        val messy = listOf(
            "  ",
            " Alpha ",
            "Alpha",
            "x".repeat(Wire.QUICK_REPLY_MAX_CHARS + 5),
        ) + (1..15).map { "Item $it" }
        val sanitized = QuickReplyValidator.sanitize(messy)
        assertEquals(Wire.QUICK_REPLIES_MAX, sanitized.size)
        assertEquals("Alpha", sanitized.first())
    }
}
