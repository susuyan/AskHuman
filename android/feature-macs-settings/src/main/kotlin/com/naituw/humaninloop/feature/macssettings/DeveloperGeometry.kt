package com.naituw.humaninloop.feature.macssettings

import androidx.compose.runtime.Immutable

/**
 * Dimensions and animation timing constants for the floating developer hammer button,
 * matching `ios/Packages/AskHumanKit/Sources/AHCore/DeveloperGeometry.swift`.
 */
object DeveloperMetrics {
    const val BUTTON_SIZE_DP: Float = 44f
    const val BUTTON_RADIUS_DP: Float = BUTTON_SIZE_DP / 2f
    const val EDGE_MARGIN_DP: Float = 6f
    const val VERTICAL_MARGIN_DP: Float = 8f
    const val IDLE_DELAY_MS: Long = 2_500L
    const val IDLE_ALPHA: Float = 0.5f
    const val LIFTED_SCALE: Float = 1.12f
    const val TOAST_DURATION_MS: Long = 1_800L
}

/** Physical horizontal edge to which the floating button snaps. */
enum class DeveloperEdge {
    LEFT,
    RIGHT,
}

/** Safe-area insets in pixels (or uniform dp units when used in unit tests). */
@Immutable
data class DeveloperInsets(
    val top: Float = 0f,
    val left: Float = 0f,
    val bottom: Float = 0f,
    val right: Float = 0f,
) {
    companion object {
        val ZERO: DeveloperInsets = DeveloperInsets()
    }
}

/** Pure 2D point used by [DeveloperPlacement] calculations without Android framework dependencies. */
@Immutable
data class DeveloperPoint(
    val x: Float,
    val y: Float,
)

/** Container geometry snapshot in consistent coordinate units (px in Compose, dp in pure tests). */
@Immutable
data class DeveloperLayout(
    val width: Float,
    val height: Float,
    val safeArea: DeveloperInsets = DeveloperInsets.ZERO,
    val keyboardTop: Float? = null,
    val buttonSize: Float = DeveloperMetrics.BUTTON_SIZE_DP,
    val edgeMargin: Float = DeveloperMetrics.EDGE_MARGIN_DP,
    val verticalMargin: Float = DeveloperMetrics.VERTICAL_MARGIN_DP,
) {
    val buttonRadius: Float get() = buttonSize / 2f
}

/**
 * Remembered edge + normalized vertical position (`0.0` top .. `1.0` bottom) of the floating
 * developer button.
 */
@Immutable
data class DeveloperPlacement(
    val edge: DeveloperEdge = DeveloperEdge.RIGHT,
    val yFraction: Float = 0.4f,
) {
    val normalizedY: Float
        get() = if (yFraction.isFinite()) yFraction.coerceIn(0f, 1f) else STANDARD.yFraction

    /** Resting center coordinates ignoring temporary IME displacement. */
    fun restingCenter(layout: DeveloperLayout): DeveloperPoint {
        val (low, high) = verticalRange(layout)
        val y = low + normalizedY * (high - low)
        return DeveloperPoint(x = edgeX(edge, layout), y = y)
    }

    /** Displayed center coordinates riding smoothly above [DeveloperLayout.keyboardTop]. */
    fun displayedCenter(layout: DeveloperLayout): DeveloperPoint {
        val resting = restingCenter(layout)
        val keyboardTop = layout.keyboardTop ?: return resting
        val limit = keyboardTop - layout.verticalMargin - layout.buttonRadius
        if (resting.y <= limit) return resting
        val (low, _) = verticalRange(layout)
        return resting.copy(y = maxOf(low, limit))
    }

    companion object {
        val STANDARD: DeveloperPlacement = DeveloperPlacement(edge = DeveloperEdge.RIGHT, yFraction = 0.4f)

        /** Valid Y range for the button center inside the safe area. */
        fun verticalRange(layout: DeveloperLayout): Pair<Float, Float> {
            val low = layout.safeArea.top + layout.verticalMargin + layout.buttonRadius
            val high = layout.height - layout.safeArea.bottom - layout.verticalMargin - layout.buttonRadius
            return if (low <= high) {
                low to high
            } else {
                val mid = (low + high) / 2f
                mid to mid
            }
        }

        /** Snapped center X coordinate for [edge]. */
        fun edgeX(edge: DeveloperEdge, layout: DeveloperLayout): Float = when (edge) {
            DeveloperEdge.LEFT -> layout.safeArea.left + layout.edgeMargin + layout.buttonRadius
            DeveloperEdge.RIGHT -> layout.width - layout.safeArea.right - layout.edgeMargin - layout.buttonRadius
        }

        /** Clamps an in-flight drag center inside the resting envelope. */
        fun clampedDragCenter(proposed: DeveloperPoint, layout: DeveloperLayout): DeveloperPoint {
            val (low, high) = verticalRange(layout)
            val left = edgeX(DeveloperEdge.LEFT, layout)
            val right = maxOf(left, edgeX(DeveloperEdge.RIGHT, layout))
            return DeveloperPoint(
                x = proposed.x.coerceIn(left, right),
                y = proposed.y.coerceIn(low, high),
            )
        }

        /** Snaps a released drag center to the nearest horizontal edge and normalized Y fraction. */
        fun snapped(from: DeveloperPoint, layout: DeveloperLayout): DeveloperPlacement {
            val (low, high) = verticalRange(layout)
            val span = high - low
            val clampedY = from.y.coerceIn(low, high)
            val fraction = if (span > 0f) (clampedY - low) / span else STANDARD.yFraction
            val edge = if (from.x < layout.width / 2f) DeveloperEdge.LEFT else DeveloperEdge.RIGHT
            return DeveloperPlacement(edge = edge, yFraction = fraction)
        }
    }
}
