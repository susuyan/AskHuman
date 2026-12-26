package com.naituw.humaninloop.feature.macssettings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperGeometryTest {

    private val layout = DeveloperLayout(
        width = 400f,
        height = 800f,
        safeArea = DeveloperInsets(top = 40f, left = 0f, bottom = 30f, right = 0f),
    )

    @Test
    fun snapsToNearestHorizontalEdgeAndClampsVerticalFraction() {
        val leftSnap = DeveloperPlacement.snapped(DeveloperPoint(x = 120f, y = 200f), layout)
        assertEquals(DeveloperEdge.LEFT, leftSnap.edge)
        assertTrue(leftSnap.normalizedY in 0f..1f)

        val rightSnap = DeveloperPlacement.snapped(DeveloperPoint(x = 260f, y = 999f), layout)
        assertEquals(DeveloperEdge.RIGHT, rightSnap.edge)
        assertEquals(1f, rightSnap.normalizedY, 0.0001f)

        val nanPlacement = DeveloperPlacement(edge = DeveloperEdge.LEFT, yFraction = Float.NaN)
        assertEquals(DeveloperPlacement.STANDARD.yFraction, nanPlacement.normalizedY, 0.0001f)
    }

    @Test
    fun ridesAboveKeyboardWithoutChangingRestingPlacement() {
        val bottomPlacement = DeveloperPlacement(edge = DeveloperEdge.RIGHT, yFraction = 1f)
        val resting = bottomPlacement.restingCenter(layout)

        val withIme = layout.copy(keyboardTop = 500f)
        val displayed = bottomPlacement.displayedCenter(withIme)
        val expectedMaxY = 500f - DeveloperMetrics.VERTICAL_MARGIN_DP - DeveloperMetrics.BUTTON_RADIUS_DP

        assertEquals(resting.x, displayed.x, 0.001f)
        assertEquals(expectedMaxY, displayed.y, 0.001f)
        // Resting placement remains unchanged once keyboard hides.
        assertEquals(resting, bottomPlacement.displayedCenter(layout))
    }

    @Test
    fun clampsDragCenterInsideSafeBounds() {
        val clamped = DeveloperPlacement.clampedDragCenter(DeveloperPoint(x = -50f, y = -100f), layout)
        assertEquals(DeveloperPlacement.edgeX(DeveloperEdge.LEFT, layout), clamped.x, 0.001f)
        assertEquals(DeveloperPlacement.verticalRange(layout).first, clamped.y, 0.001f)
    }
}
