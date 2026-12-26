package com.naituw.humaninloop.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Extra bottom clearance occupied by a floating [FloatingPillTabBar] above the system navigation
 * bar (`0.dp` when the docked side rail is active or a compact detail screen hides the bar).
 */
val LocalFloatingTabBarInset = compositionLocalOf { 0.dp }

/** Layout and visual sizing constants for [FloatingPillTabBar]. */
object FloatingPillTabBarDefaults {
    val CapsuleHeight: Dp = 64.dp
    val HorizontalMargin: Dp = 16.dp
    val VerticalPadding: Dp = 8.dp
    val InnerInset: Dp = 4.dp
    val AwayStripGap: Dp = 8.dp
    val AwayStripClearance: Dp = 68.dp
    val MaxCapsuleWidth: Dp = 460.dp
    val ScrimFadeExtension: Dp = 28.dp
    val IconSize: Dp = 22.dp

    /** Vertical space occupied above the navigation bar (capsule + top/bottom float padding). */
    val OverlayClearance: Dp = CapsuleHeight + VerticalPadding * 2

    /** Bottom offset above the navigation bar that places [AwayStrip] 8dp above the capsule. */
    val AwayStripBottomOffset: Dp = VerticalPadding + CapsuleHeight + AwayStripGap
}

/** Single destination item rendered inside [FloatingPillTabBar]. */
@Immutable
data class FloatingPillTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0,
    val testTag: String = "tab-$id",
)

/** Computed horizontal geometry for the sliding active capsule indicator. */
@Immutable
data class TabIndicatorGeometry(
    val slotWidthDp: Float,
    val offsetXDp: Float,
)

/**
 * Computes the slot width and leading X offset (in dp) for the sliding active capsule indicator
 * inside an inner track of width [innerWidthDp].
 */
fun computeTabIndicatorGeometry(
    innerWidthDp: Float,
    tabCount: Int,
    selectedIndex: Int,
): TabIndicatorGeometry {
    if (tabCount <= 0 || innerWidthDp <= 0f) {
        return TabIndicatorGeometry(slotWidthDp = 0f, offsetXDp = 0f)
    }
    val clampedIndex = selectedIndex.coerceIn(0, tabCount - 1)
    val slotWidth = innerWidthDp / tabCount.toFloat()
    return TabIndicatorGeometry(
        slotWidthDp = slotWidth,
        offsetXDp = slotWidth * clampedIndex,
    )
}

/**
 * Formats an unread badge count for a tab icon, returning `null` for non-positive counts and
 * capping counts above 99 at `"99+"`.
 */
fun formatTabBadgeCount(count: Int): String? = when {
    count <= 0 -> null
    count > 99 -> "99+"
    else -> count.toString()
}

/** Resolves the index of [selectedId] within [items], falling back to `0` when absent. */
fun resolveSelectedTabIndex(
    items: List<FloatingPillTabItem>,
    selectedId: String,
): Int {
    if (items.isEmpty()) return 0
    val idx = items.indexOfFirst { it.id == selectedId }
    return if (idx >= 0) idx else 0
}

/**
 * Computes scrollable list bottom content padding (in dp, excluding the system navigation bar)
 * so the final item scrolls cleanly clear above [FloatingPillTabBar] and an optional [AwayStrip].
 */
fun computeContentBottomClearanceDp(
    floatingBarInsetDp: Float,
    awayStripVisible: Boolean,
    extraPaddingDp: Float = 20f,
): Float {
    val barClearance = floatingBarInsetDp.coerceAtLeast(0f)
    val awayClearance = if (awayStripVisible) FloatingPillTabBarDefaults.AwayStripClearance.value else 0f
    return barClearance + awayClearance + extraPaddingDp.coerceAtLeast(0f)
}

/**
 * Apple iOS 26-inspired floating rounded capsule tab bar with a layered frosted Liquid-Glass
 * aesthetic, soft translucent bottom gradient scrim, and spring-animated sliding active pill.
 *
 * Uses pure Compose gradient layers, specular hairline borders, and ambient shadows (no
 * `RenderEffect` blur) for deterministic, artifact-free rendering across API 26-36 in both Light
 * and Dark modes.
 */
@Composable
fun FloatingPillTabBar(
    items: List<FloatingPillTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return

    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val safeSelectedIndex = selectedIndex.coerceIn(0, items.lastIndex)

    val scrimBrush = remember(colors.groupedBackground, colors.isDark) {
        if (colors.isDark) {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.38f to colors.groupedBackground.copy(alpha = 0.72f),
                    0.78f to colors.groupedBackground.copy(alpha = 0.92f),
                    1.0f to colors.groupedBackground.copy(alpha = 0.98f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.38f to colors.groupedBackground.copy(alpha = 0.68f),
                    0.78f to colors.groupedBackground.copy(alpha = 0.90f),
                    1.0f to colors.groupedBackground.copy(alpha = 0.96f),
                ),
            )
        }
    }

    val capsuleFillColor = if (colors.isDark) Color(0xE61C1C20) else Color(0xEBFFFFFF)
    val capsuleSheenBrush = remember(colors.isDark) {
        if (colors.isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.07f),
                    Color.Transparent,
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.38f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.02f),
                ),
            )
        }
    }
    val capsuleBorderBrush = remember(colors.isDark) {
        if (colors.isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.06f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.92f),
                    Color.Black.copy(alpha = 0.09f),
                ),
            )
        }
    }

    val activePillFillColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.13f)
    } else {
        colors.accent.copy(alpha = 0.13f)
    }
    val activePillBorderBrush = remember(colors.isDark, colors.accent) {
        if (colors.isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.16f),
                    Color.White.copy(alpha = 0.07f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    colors.accent.copy(alpha = 0.18f),
                    colors.accent.copy(alpha = 0.14f),
                ),
            )
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        // Subtle bottom gradient scrim so scrolling content fades gracefully behind the capsule.
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(scrimBrush),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = FloatingPillTabBarDefaults.ScrimFadeExtension)
                .navigationBarsPadding()
                .padding(
                    horizontal = FloatingPillTabBarDefaults.HorizontalMargin,
                    vertical = FloatingPillTabBarDefaults.VerticalPadding,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = FloatingPillTabBarDefaults.MaxCapsuleWidth)
                    .fillMaxWidth()
                    .height(FloatingPillTabBarDefaults.CapsuleHeight)
                    .shadow(
                        elevation = if (colors.isDark) 16.dp else 14.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.45f else 0.14f),
                        spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.55f else 0.18f),
                    )
                    .clip(CircleShape)
                    .background(capsuleFillColor, CircleShape)
                    .background(capsuleSheenBrush, CircleShape)
                    .border(
                        width = 0.75.dp,
                        brush = capsuleBorderBrush,
                        shape = CircleShape,
                    )
                    // Prevent stray taps on the 4dp glass rim from leaking to list rows underneath.
                    .pointerInput(Unit) {
                        detectTapGestures {}
                    },
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(FloatingPillTabBarDefaults.InnerInset),
                ) {
                    val geometry = computeTabIndicatorGeometry(
                        innerWidthDp = maxWidth.value,
                        tabCount = items.size,
                        selectedIndex = safeSelectedIndex,
                    )
                    val indicatorOffsetX by animateDpAsState(
                        targetValue = geometry.offsetXDp.dp,
                        animationSpec = if (reduceMotion) {
                            snap()
                        } else {
                            spring(dampingRatio = 0.78f, stiffness = 420f)
                        },
                        label = "floating-pill-indicator-offset",
                    )

                    // Sliding active capsule indicator behind the tab labels and icons.
                    if (geometry.slotWidthDp > 0f) {
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(indicatorOffsetX.roundToPx(), 0) }
                                .width(geometry.slotWidthDp.dp)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(activePillFillColor, CircleShape)
                                .border(
                                    width = 0.5.dp,
                                    brush = activePillBorderBrush,
                                    shape = CircleShape,
                                ),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .selectableGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items.forEachIndexed { index, item ->
                            val selected = index == safeSelectedIndex
                            FloatingPillTabSlot(
                                item = item,
                                selected = selected,
                                reduceMotion = reduceMotion,
                                badgeRingColor = capsuleFillColor,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(index)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingPillTabSlot(
    item: FloatingPillTabItem,
    selected: Boolean,
    reduceMotion: Boolean,
    badgeRingColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) 0.92f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "floating-tab-press-scale",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colors.accent else colors.secondaryForeground,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 160),
        label = "floating-tab-content-color",
    )
    val badgeText = remember(item.badgeCount) { formatTabBadgeCount(item.badgeCount) }

    Box(
        modifier = modifier
            .clip(CircleShape)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
                interactionSource = interactionSource,
                indication = null,
            )
            .semantics { testTag = item.testTag },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(FloatingPillTabBarDefaults.IconSize),
                )
                if (badgeText != null) {
                    val isWide = badgeText.length > 1
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(
                                x = if (isWide) 10.dp else 7.dp,
                                y = (-4).dp,
                            )
                            .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                            .background(colors.danger, CircleShape)
                            .border(width = 1.dp, color = badgeRingColor, shape = CircleShape)
                            .padding(horizontal = if (isWide) 4.dp else 0.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badgeText,
                            color = Color.White,
                            fontSize = 9.5.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.label,
                color = contentColor,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
