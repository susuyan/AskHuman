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

    @Test
    fun interactiveGrabberSnapHonorsVelocityProgressAndReversal() {
        // Fast upward flick expands even with short displacement.
        assertTrue(
            composerExpandedAfterInteractiveDrag(
                startExpanded = false,
                progress = 0.08f,
                dragYPx = -20f,
                velocityYPx = -900f,
                thresholdPx = 48f,
                flingVelocityPx = 600f,
            ),
        )
        // Fast downward flick collapses back to normal.
        assertFalse(
            composerExpandedAfterInteractiveDrag(
                startExpanded = true,
                progress = 0.92f,
                dragYPx = 20f,
                velocityYPx = 900f,
                thresholdPx = 48f,
                flingVelocityPx = 600f,
            ),
        )
        // Slow drag up past 30% expands.
        assertTrue(
            composerExpandedAfterInteractiveDrag(
                startExpanded = false,
                progress = 0.35f,
                dragYPx = -120f,
                velocityYPx = 0f,
                thresholdPx = 48f,
                flingVelocityPx = 600f,
            ),
        )
        // Dragging up and returning near rest cancels expansion.
        assertFalse(
            composerExpandedAfterInteractiveDrag(
                startExpanded = false,
                progress = 0.05f,
                dragYPx = -12f,
                velocityYPx = 80f,
                thresholdPx = 48f,
                flingVelocityPx = 600f,
            ),
        )
        // Dragging down from normal signals dismiss; dragging down from expanded stops at normal.
        assertTrue(
            shouldDismissComposerAfterDrag(
                startExpanded = false,
                nextExpanded = false,
                dragYPx = 120f,
                velocityYPx = 0f,
                dismissThresholdPx = 88f,
                flingVelocityPx = 600f,
            ),
        )
        assertFalse(
            shouldDismissComposerAfterDrag(
                startExpanded = true,
                nextExpanded = false,
                dragYPx = 220f,
                velocityYPx = 900f,
                dismissThresholdPx = 88f,
                flingVelocityPx = 600f,
            ),
        )
    }

    @Test
    fun expandedCardHeightFillsViewportAboveKeyboardAndClampsSafely() {
        // 3200px tall phone with 140px status bar and 1220px keyboard leaves ~1602px card height.
        val phoneHeight = computeComposerExpandedCardHeightPx(
            windowHeightPx = 3200,
            topInsetPx = 140,
            bottomInsetPx = 1220,
            topClearancePx = 182,
            bottomClearancePx = 56,
            minCardHeightPx = 1260,
        )
        assertEquals(1602, phoneHeight)

        // Compact landscape viewport with keyboard never exceeds remaining window height.
        val compactHeight = computeComposerExpandedCardHeightPx(
            windowHeightPx = 1080,
            topInsetPx = 0,
            bottomInsetPx = 650,
            topClearancePx = 140,
            bottomClearancePx = 40,
            minCardHeightPx = 900,
        )
        assertEquals(430, compactHeight)
    }
}
