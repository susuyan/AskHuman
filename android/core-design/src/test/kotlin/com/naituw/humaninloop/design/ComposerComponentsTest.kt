package com.naituw.humaninloop.design

import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.assertEquals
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
}
