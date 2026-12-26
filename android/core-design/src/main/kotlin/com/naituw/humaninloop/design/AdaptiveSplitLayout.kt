package com.naituw.humaninloop.design

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Adaptive layout mode mirroring iOS `ColumnsOrStack` and `ListDetailColumns` (`ListDetail.swift`):
 * - [Stack]: compact single-pane stack (`width < 600.dp` OR `fontScale >= 1.5f`)
 * - [NarrowOverlay]: foldable/split width (`600.dp..699.dp`) where list overlays detail
 * - [Tiled]: wide tablet/landscape (`>= 700.dp`) with persistent `280–380.dp` sidebar beside detail
 */
enum class AdaptiveLayoutMode {
    Stack,
    NarrowOverlay,
    Tiled,
}

/** Commit only the action whose layer received the gesture. Cancellation keeps that layer open. */
@Composable
fun backPreview(enabled: Boolean, onBack: () -> Unit): Modifier {
    var progress by remember { mutableFloatStateOf(0f) }
    val reduceMotion = LocalReduceMotion.current
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event ->
                if (!reduceMotion) progress = event.progress
            }
            onBack()
        } finally {
            progress = 0f
        }
    }
    return if (!enabled) Modifier else Modifier.graphicsLayer {
        scaleX = 1f - progress * 0.05f
        scaleY = scaleX
    }
}

/** True when an enclosing [AdaptiveSplitLayout] overlays the sidebar list over the detail pane. */
val LocalIsSidebarOverlay = compositionLocalOf { false }

/** Pure decision rule for [AdaptiveSplitLayout], unit-tested directly without Android UI inflation. */
fun computeAdaptiveLayoutMode(
    widthDp: Float,
    fontScale: Float,
): AdaptiveLayoutMode {
    if (fontScale >= AskHumanColumns.accessibilityFontScaleThreshold) {
        return AdaptiveLayoutMode.Stack
    }
    return when {
        widthDp >= AskHumanColumns.tiledWidth.value -> AdaptiveLayoutMode.Tiled
        widthDp >= AskHumanColumns.narrowWideThreshold.value -> AdaptiveLayoutMode.NarrowOverlay
        else -> AdaptiveLayoutMode.Stack
    }
}

/**
 * Computes the sidebar width inside `[280.dp, 380.dp]` targeting `320.dp` (about 36% of container).
 */
fun computeSidebarWidthDp(containerWidthDp: Float): Float {
    val proportional = containerWidthDp * 0.36f
    return proportional.coerceIn(
        AskHumanColumns.sidebarMin.value,
        AskHumanColumns.sidebarMax.value,
    )
}

/**
 * Adaptive list/detail container matching iOS `ColumnsOrStack` + `ListDetailColumns`:
 * - Falls back to [compactStack] on phones and whenever accessibility font scaling (`>= 1.5x`) is active.
 * - Tiles [listPane] (`280–380.dp`) beside [detailPane] at `>= 700.dp`.
 * - Overlays [listPane] over [detailPane] on medium widths (`600–699.dp`) when no item is selected
 *   or when [showOverlayList] is requested.
 */
@Composable
fun AdaptiveSplitLayout(
    hasList: Boolean,
    hasSelection: Boolean,
    showOverlayList: Boolean,
    onDismissOverlayList: () -> Unit,
    modifier: Modifier = Modifier,
    listPane: @Composable () -> Unit,
    detailPane: @Composable () -> Unit,
    compactStack: @Composable () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val colors = AskHumanTheme.colors

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val mode = computeAdaptiveLayoutMode(
            widthDp = maxWidth.value,
            fontScale = fontScale,
        )
        when (mode) {
            AdaptiveLayoutMode.Stack -> {
                CompositionLocalProvider(LocalIsSidebarOverlay provides false) {
                    compactStack()
                }
            }
            AdaptiveLayoutMode.Tiled -> {
                CompositionLocalProvider(LocalIsSidebarOverlay provides false) {
                    if (!hasList) {
                        Box(modifier = Modifier.fillMaxSize()) { detailPane() }
                    } else {
                        val sidebarWidth = computeSidebarWidthDp(maxWidth.value).dp
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .width(sidebarWidth)
                                    .fillMaxHeight()
                                    .background(colors.groupedBackground),
                            ) {
                                listPane()
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .fillMaxHeight()
                                    .background(colors.separator),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                detailPane()
                            }
                        }
                    }
                }
            }
            AdaptiveLayoutMode.NarrowOverlay -> {
                CompositionLocalProvider(LocalIsSidebarOverlay provides true) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        detailPane()
                        val overlayVisible = hasList && (!hasSelection || showOverlayList)
                        val overlayPreview = backPreview(overlayVisible && hasSelection, onDismissOverlayList)
                        if (overlayVisible) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.28f))
                                    .clickable(onClick = onDismissOverlayList),
                            )
                            Surface(
                                color = colors.groupedBackground,
                                shadowElevation = 12.dp,
                                modifier = Modifier
                                    .then(overlayPreview)
                                    .width(AskHumanColumns.sidebarIdeal)
                                    .fillMaxHeight()
                                    .align(Alignment.CenterStart),
                            ) {
                                listPane()
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Caps content width at `720.dp` and centers it horizontally (matching iOS `readableWidth()`). */
@Composable
fun ReadableWidthContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = AskHumanColumns.readableWidth,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(modifier = Modifier.widthIn(max = maxWidth).fillMaxWidth()) {
            content()
        }
    }
}

/** Caps single-focus pages like Onboarding at `560.dp` centered horizontally. */
@Composable
fun FocusedWidthContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ReadableWidthContainer(
        modifier = modifier,
        maxWidth = AskHumanColumns.focusedWidth,
        content = content,
    )
}

/**
 * Sidebar row surface with `16.dp` continuous selection pill (`10.dp` horizontal inset, `24.dp`
 * content padding, `13.dp/15.dp` vertical rhythm) and aligned separator between unselected rows.
 */
@Composable
fun SidebarRowSurface(
    selected: Boolean,
    showsSeparator: Boolean,
    separatorLeadingOffset: Dp = 0.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val pillShape = RoundedCornerShape(AskHumanRadii.sidebarPill)
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp)
                .clip(pillShape)
                .background(if (selected) colors.accent.copy(alpha = 0.22f) else Color.Transparent, pillShape)
                .clickable(onClick = onClick)
                .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 13.dp),
        ) {
            content()
        }
        if (showsSeparator && !selected) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp + separatorLeadingOffset, end = 24.dp)
                    .height(0.5.dp)
                    .background(colors.separator),
            )
        }
    }
}
