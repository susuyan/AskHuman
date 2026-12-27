package com.naituw.humaninloop.design

import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerComponentsTest {
    @Test
    fun anchoredMenuPlacesDirectlyAboveTriggerWhenRoomExists() {
        val offset = computeAnchoredMenuOffset(
            anchorLeft = 40,
            anchorTop = 900,
            anchorBottom = 980,
            containerWidth = 1080,
            containerHeight = 1400,
            menuWidth = 420,
            menuHeight = 360,
            gapPx = 16,
            edgePx = 24,
            topSafePx = 96,
        )
        assertEquals(IntOffset(40, 524), offset)
    }

    @Test
    fun anchoredMenuFlipsBelowTriggerNearTopEdge() {
        val offset = computeAnchoredMenuOffset(
            anchorLeft = 40,
            anchorTop = 180,
            anchorBottom = 260,
            containerWidth = 1080,
            containerHeight = 1400,
            menuWidth = 420,
            menuHeight = 360,
            gapPx = 16,
            edgePx = 24,
            topSafePx = 96,
        )
        assertEquals(IntOffset(40, 276), offset)
    }

    @Test
    fun anchoredMenuClampsHorizontallyWithinViewportMargins() {
        val rightEdge = computeAnchoredMenuOffset(
            anchorLeft = 900,
            anchorTop = 900,
            anchorBottom = 980,
            containerWidth = 1080,
            containerHeight = 1400,
            menuWidth = 420,
            menuHeight = 300,
            gapPx = 16,
            edgePx = 24,
            topSafePx = 96,
        )
        assertEquals(1080 - 420 - 24, rightEdge.x)

        val leftEdge = computeAnchoredMenuOffset(
            anchorLeft = 4,
            anchorTop = 900,
            anchorBottom = 980,
            containerWidth = 1080,
            containerHeight = 1400,
            menuWidth = 420,
            menuHeight = 300,
            gapPx = 16,
            edgePx = 24,
            topSafePx = 96,
        )
        assertEquals(24, leftEdge.x)
    }

    @Test
    fun grabberDragUpExpandsAndDragDownCollapses() {
        assertTrue(composerExpandedAfterDrag(expanded = false, dragYPx = -48f, thresholdPx = 36f))
        assertFalse(composerExpandedAfterDrag(expanded = false, dragYPx = -12f, thresholdPx = 36f))
        assertFalse(composerExpandedAfterDrag(expanded = true, dragYPx = 48f, thresholdPx = 36f))
        assertTrue(composerExpandedAfterDrag(expanded = true, dragYPx = 12f, thresholdPx = 36f))
        assertFalse(composerExpandedAfterDrag(expanded = false, dragYPx = 48f, thresholdPx = 36f))
        assertTrue(composerExpandedAfterDrag(expanded = true, dragYPx = -48f, thresholdPx = 36f))
    }

    @Test
    fun expandedComposerRaisesTextFieldLineLimits() {
        assertEquals(3, composerEffectiveMinLines(minLines = 3, expanded = false))
        assertEquals(COMPOSER_EXPANDED_MIN_LINES, composerEffectiveMinLines(minLines = 3, expanded = true))
        assertEquals(6, composerEffectiveMaxLines(maxLines = 6, expanded = false))
        assertEquals(COMPOSER_EXPANDED_MAX_LINES, composerEffectiveMaxLines(maxLines = 6, expanded = true))
        assertEquals(20, composerEffectiveMaxLines(maxLines = 20, expanded = true))
    }
}
