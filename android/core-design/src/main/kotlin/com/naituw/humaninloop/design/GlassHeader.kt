package com.naituw.humaninloop.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp

/** Layout, motion, and color tokens for the unified iOS 26-inspired top and bottom glass chrome. */
object GlassHeaderDefaults {
    val IconButtonVisualSize: Dp = 36.dp
    val IconButtonTouchTarget: Dp = AskHumanSpacing.minTouchTarget
    val IconSize: Dp = 18.dp
    val ActionPillHeight: Dp = 36.dp
    val ActionPillIconSize: Dp = 16.dp
    val VisualActionSpacing: Dp = 8.dp

    /**
     * Horizontal spacing between adjacent `44.dp` touch boxes so the `36.dp` visual glass pills
     * inside them keep an exact `8.dp` visual gap (`4.dp` touch inset on each side = `8.dp`).
     */
    val ActionSlotSpacing: Dp = (VisualActionSpacing - (IconButtonTouchTarget - IconButtonVisualSize))
        .coerceAtLeast(0.dp)

    /** Outer edge padding aligning a `36.dp` glass pill inside its `44.dp` box to `16.dp`. */
    val GlassEdgePadding: Dp = AskHumanSpacing.pageMargin - (IconButtonTouchTarget - IconButtonVisualSize) / 2

    val BorderWidth: Dp = 0.75.dp
    val HairlineWidth: Dp = 0.5.dp
    val RootHeaderMinHeight: Dp = 56.dp
    val DetailHeaderMinHeight: Dp = 52.dp

    val LargeTitleFontSize = 28.sp
    val LargeTitleLineHeight = 34.sp
    val LargeTitleLetterSpacing = (-0.4).sp
    val InlineTitleFontSize = 18.sp
    val InlineTitleLineHeight = 24.sp

    val LightButtonFill = Color(0xE8FFFFFF)
    val DarkButtonFill = Color(0xD8242428)

    val LightHeaderScrolledFill = Color(0xECF7F7FA)
    val DarkHeaderScrolledFill = Color(0xEB141418)

    val LightBottomBarFill = Color(0xF4FFFFFF)
    val DarkBottomBarFill = Color(0xF016161A)
    val LightBottomBarTopBorder = Color.Black.copy(alpha = 0.08f)
    val DarkBottomBarTopBorder = Color.White.copy(alpha = 0.14f)

    const val PressScale: Float = 0.92f
    const val DisabledContentAlpha: Float = 0.38f
    const val DefaultScrollThresholdPx: Int = 8
}

/** Resolved visual palette for [AHGlassIconButton] and [AHGlassActionPill]. */
@Immutable
data class GlassIconButtonPalette(
    val baseFill: Color,
    val tintOverlay: Color?,
    val sheenTop: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val contentColor: Color,
    val shadowElevationDp: Float,
    val shadowAmbient: Color,
    val shadowSpot: Color,
)

/** Resolved surface colors for [AHRootTopHeader] and [AHDetailTopHeader]. */
@Immutable
data class GlassHeaderSurfacePalette(
    val atTopFill: Color,
    val scrolledFill: Color,
    val scrolledHairline: Color,
)

/** Resolved surface colors for [AHFrostedBottomBar]. */
@Immutable
data class FrostedBottomBarPalette(
    val fill: Color,
    val topBorder: Color,
)

/** Resolves the frosted glass surface, rim, tint, and shadow palette for glass chrome buttons. */
fun resolveGlassIconButtonPalette(
    colors: AskHumanColors,
    active: Boolean,
    enabled: Boolean = true,
    activeTint: Color = colors.accent,
    iconTint: Color? = null,
): GlassIconButtonPalette {
    val baseFill = if (colors.isDark) GlassHeaderDefaults.DarkButtonFill else GlassHeaderDefaults.LightButtonFill
    val tintOverlay = if (active) activeTint.copy(alpha = 0.16f) else null
    val sheenTop = when {
        colors.isDark && active -> activeTint.copy(alpha = 0.08f)
        colors.isDark -> Color.White.copy(alpha = 0.06f)
        active -> Color.White.copy(alpha = 0.24f)
        else -> Color.White.copy(alpha = 0.30f)
    }
    val (borderTop, borderBottom) = when {
        active && colors.isDark -> activeTint.copy(alpha = 0.42f) to activeTint.copy(alpha = 0.18f)
        active -> activeTint.copy(alpha = 0.36f) to activeTint.copy(alpha = 0.18f)
        colors.isDark -> Color.White.copy(alpha = 0.18f) to Color.White.copy(alpha = 0.06f)
        else -> Color.White.copy(alpha = 0.92f) to Color.Black.copy(alpha = 0.09f)
    }
    val rawContentColor = iconTint ?: if (active) activeTint else colors.heading
    val contentColor = if (enabled) {
        rawContentColor
    } else {
        rawContentColor.copy(alpha = rawContentColor.alpha * GlassHeaderDefaults.DisabledContentAlpha)
    }
    val shadowElevationDp = if (enabled) 4f else 0f
    val (shadowAmbient, shadowSpot) = when {
        colors.isDark && active -> activeTint.copy(alpha = 0.18f) to Color.Black.copy(alpha = 0.40f)
        colors.isDark -> Color.Black.copy(alpha = 0.35f) to Color.Black.copy(alpha = 0.45f)
        active -> activeTint.copy(alpha = 0.12f) to Color.Black.copy(alpha = 0.12f)
        else -> Color.Black.copy(alpha = 0.10f) to Color.Black.copy(alpha = 0.14f)
    }
    return GlassIconButtonPalette(
        baseFill = baseFill,
        tintOverlay = tintOverlay,
        sheenTop = sheenTop,
        borderTop = borderTop,
        borderBottom = borderBottom,
        contentColor = contentColor,
        shadowElevationDp = shadowElevationDp,
        shadowAmbient = shadowAmbient,
        shadowSpot = shadowSpot,
    )
}

/** Resolves seamless canvas-to-frosted transition colors for top headers. */
fun resolveHeaderSurfacePalette(colors: AskHumanColors): GlassHeaderSurfacePalette {
    return GlassHeaderSurfacePalette(
        atTopFill = colors.groupedBackground,
        scrolledFill = if (colors.isDark) {
            GlassHeaderDefaults.DarkHeaderScrolledFill
        } else {
            GlassHeaderDefaults.LightHeaderScrolledFill
        },
        scrolledHairline = if (colors.isDark) {
            Color.White.copy(alpha = 0.12f)
        } else {
            Color.Black.copy(alpha = 0.08f)
        },
    )
}

/** Resolves frosted fill and top specular hairline for [AHFrostedBottomBar]. */
fun resolveFrostedBottomBarPalette(colors: AskHumanColors): FrostedBottomBarPalette {
    return if (colors.isDark) {
        FrostedBottomBarPalette(
            fill = GlassHeaderDefaults.DarkBottomBarFill,
            topBorder = GlassHeaderDefaults.DarkBottomBarTopBorder,
        )
    } else {
        FrostedBottomBarPalette(
            fill = GlassHeaderDefaults.LightBottomBarFill,
            topBorder = GlassHeaderDefaults.LightBottomBarTopBorder,
        )
    }
}

/** Interpolates the [AHRootTopHeader] title between Large (`0f`) and Inline (`1f`) typography. */
fun resolveRootHeaderTitleStyle(collapseProgress: Float): TextStyle {
    val t = collapseProgress.coerceIn(0f, 1f)
    return TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = if (t < 0.5f) FontWeight.Bold else FontWeight.SemiBold,
        fontSize = lerp(GlassHeaderDefaults.LargeTitleFontSize, GlassHeaderDefaults.InlineTitleFontSize, t),
        lineHeight = lerp(GlassHeaderDefaults.LargeTitleLineHeight, GlassHeaderDefaults.InlineTitleLineHeight, t),
        letterSpacing = lerp(GlassHeaderDefaults.LargeTitleLetterSpacing, 0.sp, t),
    )
}

/** Formats a numeric glass button badge (`null` for `<= 0`, capped at `"99+"`). */
fun formatGlassBadgeCount(count: Int): String? = formatTabBadgeCount(count)

/** Returns true when a lazy list has scrolled past [thresholdPx] from the top edge. */
fun isHeaderScrolledForOffset(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    thresholdPx: Int = GlassHeaderDefaults.DefaultScrollThresholdPx,
): Boolean {
    val safeThreshold = thresholdPx.coerceAtLeast(0)
    return firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > safeThreshold
}

/**
 * Observes a [LazyListState] through `derivedStateOf` so headers transition smoothly between
 * seamless top canvas and frosted scrolled chrome without recomposing on every scroll pixel.
 */
@Composable
fun rememberIsHeaderScrolled(
    listState: LazyListState,
    thresholdPx: Int = GlassHeaderDefaults.DefaultScrollThresholdPx,
): Boolean {
    val scrolled by remember(listState, thresholdPx) {
        derivedStateOf {
            isHeaderScrolledForOffset(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                thresholdPx = thresholdPx,
            )
        }
    }
    return scrolled
}

/**
 * Observes a [ScrollState] through `derivedStateOf` for vertically scrollable detail pages.
 */
@Composable
fun rememberIsHeaderScrolled(
    scrollState: ScrollState,
    thresholdPx: Int = GlassHeaderDefaults.DefaultScrollThresholdPx,
): Boolean {
    val safeThreshold = thresholdPx.coerceAtLeast(0)
    val scrolled by remember(scrollState, safeThreshold) {
        derivedStateOf { scrollState.value > safeThreshold }
    }
    return scrolled
}

/**
 * Circular `36.dp` iOS 26-inspired frosted glass action button wrapped in a `44.dp` minimum touch
 * hit target with tactile `0.92f` press scaling (respecting [LocalReduceMotion]), subtle haptic
 * feedback, optional active tinting, loading spinner, and count/dot badge overlays.
 */
@Composable
fun AHGlassIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    activeTint: Color = AskHumanTheme.colors.accent,
    iconTint: Color? = null,
    badgeCount: Int = 0,
    badgeDot: Boolean = false,
    loading: Boolean = false,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val palette = remember(colors, active, enabled, activeTint, iconTint) {
        resolveGlassIconButtonPalette(
            colors = colors,
            active = active,
            enabled = enabled,
            activeTint = activeTint,
            iconTint = iconTint,
        )
    }
    val sheenBrush = remember(palette.sheenTop) {
        Brush.verticalGradient(colors = listOf(palette.sheenTop, Color.Transparent))
    }
    val borderBrush = remember(palette.borderTop, palette.borderBottom) {
        Brush.verticalGradient(colors = listOf(palette.borderTop, palette.borderBottom))
    }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !loading && !reduceMotion) {
            GlassHeaderDefaults.PressScale
        } else {
            1f
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "glass-icon-button-scale",
    )
    val badgeText = remember(badgeCount) { formatGlassBadgeCount(badgeCount) }
    val badgeRingColor = if (colors.isDark) GlassHeaderDefaults.DarkHeaderScrolledFill else colors.groupedBackground

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = GlassHeaderDefaults.IconButtonTouchTarget,
                minHeight = GlassHeaderDefaults.IconButtonTouchTarget,
            )
            .clickable(
                enabled = enabled && !loading,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics {
                if (!contentDescription.isNullOrEmpty()) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(GlassHeaderDefaults.IconButtonVisualSize)
                    .then(
                        if (palette.shadowElevationDp > 0f) {
                            Modifier.shadow(
                                elevation = palette.shadowElevationDp.dp,
                                shape = CircleShape,
                                ambientColor = palette.shadowAmbient,
                                spotColor = palette.shadowSpot,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clip(CircleShape)
                    .background(palette.baseFill, CircleShape)
                    .then(
                        if (palette.tintOverlay != null) {
                            Modifier.background(palette.tintOverlay, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .background(sheenBrush, CircleShape)
                    .border(
                        width = GlassHeaderDefaults.BorderWidth,
                        brush = borderBrush,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = palette.contentColor,
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = palette.contentColor,
                        modifier = Modifier.size(GlassHeaderDefaults.IconSize),
                    )
                }
            }

            if (badgeText != null) {
                val isWide = badgeText.length > 1
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = if (isWide) 4.dp else 2.dp, y = (-3).dp)
                        .defaultMinSize(minWidth = 15.dp, minHeight = 15.dp)
                        .background(colors.badgeFill, CircleShape)
                        .border(width = 1.dp, color = badgeRingColor, shape = CircleShape)
                        .padding(horizontal = if (isWide) 4.dp else 0.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        color = colors.badgeInk,
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                    )
                }
            } else if (badgeDot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 1.dp, y = (-1).dp)
                        .background(badgeRingColor, CircleShape)
                        .padding(1.5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(activeTint, CircleShape),
                    )
                }
            }
        }
    }
}

/**
 * Compact circular-ended frosted glass pill button (`36.dp` visual height inside a `44.dp` touch
 * target) for short top-bar or header actions with an optional leading/trailing icon.
 */
@Composable
fun AHGlassActionPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    contentDescription: String? = null,
    enabled: Boolean = true,
    active: Boolean = false,
    activeTint: Color = AskHumanTheme.colors.accent,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val palette = remember(colors, active, enabled, activeTint) {
        resolveGlassIconButtonPalette(
            colors = colors,
            active = active,
            enabled = enabled,
            activeTint = activeTint,
        )
    }
    val sheenBrush = remember(palette.sheenTop) {
        Brush.verticalGradient(colors = listOf(palette.sheenTop, Color.Transparent))
    }
    val borderBrush = remember(palette.borderTop, palette.borderBottom) {
        Brush.verticalGradient(colors = listOf(palette.borderTop, palette.borderBottom))
    }
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reduceMotion) {
            GlassHeaderDefaults.PressScale
        } else {
            1f
        },
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "glass-action-pill-scale",
    )

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = GlassHeaderDefaults.IconButtonTouchTarget,
                minHeight = GlassHeaderDefaults.IconButtonTouchTarget,
            )
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics {
                if (!contentDescription.isNullOrEmpty()) {
                    this.contentDescription = contentDescription
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(GlassHeaderDefaults.ActionPillHeight)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .then(
                    if (palette.shadowElevationDp > 0f) {
                        Modifier.shadow(
                            elevation = palette.shadowElevationDp.dp,
                            shape = CircleShape,
                            ambientColor = palette.shadowAmbient,
                            spotColor = palette.shadowSpot,
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(CircleShape)
                .background(palette.baseFill, CircleShape)
                .then(
                    if (palette.tintOverlay != null) {
                        Modifier.background(palette.tintOverlay, CircleShape)
                    } else {
                        Modifier
                    },
                )
                .background(sheenBrush, CircleShape)
                .border(
                    width = GlassHeaderDefaults.BorderWidth,
                    brush = borderBrush,
                    shape = CircleShape,
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = palette.contentColor,
                    modifier = Modifier.size(GlassHeaderDefaults.ActionPillIconSize),
                )
            }
            Text(
                text = label,
                color = palette.contentColor,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (trailingIcon != null) {
                Icon(
                    imageVector = trailingIcon,
                    contentDescription = null,
                    tint = palette.contentColor,
                    modifier = Modifier.size(GlassHeaderDefaults.ActionPillIconSize),
                )
            }
        }
    }
}

/**
 * Unified scroll-aware top bar for all 5 root tabs (`Inbox`, `Agents`, `Todos`, `History`, `Macs`).
 *
 * Rests seamlessly on `colors.groupedBackground` at the top with a crisp `28.sp` Bold Large Title,
 * and smoothly transitions to a frosted translucent bar + `0.5.dp` bottom hairline + `18.sp`
 * SemiBold Inline Title when [isScrolled] is true. Keeps a stable minimum row height across both
 * states so `Scaffold` content below never jumps or oscillates on short lists.
 */
@Composable
fun AHRootTopHeader(
    title: String,
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    syncState: SyncState? = null,
    subtitle: String? = null,
    titleAccessory: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val surfacePalette = remember(colors) { resolveHeaderSurfacePalette(colors) }

    val collapseProgress by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            tween(durationMillis = 220, easing = FastOutSlowInEasing)
        },
        label = "root-header-collapse",
    )
    val containerColor = lerp(surfacePalette.atTopFill, surfacePalette.scrolledFill, collapseProgress)
    val hairlineColor = surfacePalette.scrolledHairline.copy(
        alpha = surfacePalette.scrolledHairline.alpha * collapseProgress,
    )
    val titleStyle = resolveRootHeaderTitleStyle(collapseProgress)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .defaultMinSize(minHeight = GlassHeaderDefaults.RootHeaderMinHeight)
                .padding(
                    start = AskHumanSpacing.pageMargin,
                    end = GlassHeaderDefaults.GlassEdgePadding,
                    top = 4.dp,
                    bottom = 6.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
                verticalArrangement = Arrangement.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (syncState != null) {
                        SyncTitle(
                            title = title,
                            syncState = syncState,
                            titleStyle = titleStyle,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    } else {
                        Text(
                            text = title,
                            color = colors.heading,
                            style = titleStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (titleAccessory != null) {
                        titleAccessory()
                    }
                }
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassHeaderDefaults.ActionSlotSpacing),
                content = actions,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassHeaderDefaults.HairlineWidth)
                .background(hairlineColor),
        )
    }
}

/**
 * Unified detail-screen top bar (`RequestDetail`, `AgentDetail`, `HistoryDetail`, `TodoProject`,
 * `MacDetail`, `TrafficDetail`) with seamless canvas-to-frosted scroll chrome, circular glass
 * Back button on the left, optional clickable title + subtitle in the center, and circular glass
 * actions on the right.
 */
@Composable
fun AHDetailTopHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isScrolled: Boolean = false,
    onBack: (() -> Unit)? = null,
    backContentDescription: String? = null,
    backButtonTestTag: String? = null,
    onTitleClick: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val surfacePalette = remember(colors) { resolveHeaderSurfacePalette(colors) }

    val scrollProgress by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            tween(durationMillis = 220, easing = FastOutSlowInEasing)
        },
        label = "detail-header-scroll",
    )
    val containerColor = lerp(surfacePalette.atTopFill, surfacePalette.scrolledFill, scrollProgress)
    val hairlineColor = surfacePalette.scrolledHairline.copy(
        alpha = surfacePalette.scrolledHairline.alpha * scrollProgress,
    )
    val startPadding = if (onBack != null) GlassHeaderDefaults.GlassEdgePadding else AskHumanSpacing.pageMargin

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(containerColor),
        ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .defaultMinSize(minHeight = GlassHeaderDefaults.DetailHeaderMinHeight)
                .padding(
                    start = startPadding,
                    end = GlassHeaderDefaults.GlassEdgePadding,
                    top = 4.dp,
                    bottom = 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (onBack != null) {
                val backMod = if (!backButtonTestTag.isNullOrEmpty()) {
                    Modifier.semantics { testTag = backButtonTestTag }
                } else {
                    Modifier
                }
                AHGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = backContentDescription ?: stringResource(R.string.close),
                    onClick = onBack,
                    modifier = backMod,
                )
            }

            val titleClickMod = if (onTitleClick != null) {
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onTitleClick)
                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            } else {
                Modifier.padding(horizontal = 2.dp)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(titleClickMod),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    color = colors.heading,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(GlassHeaderDefaults.ActionSlotSpacing),
                content = actions,
            )
        }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GlassHeaderDefaults.HairlineWidth)
                    .background(hairlineColor),
            )
        }
        AHComposerScrimOverlay(modifier = Modifier.matchParentSize())
    }
}

/**
 * Shared frosted glass bottom chrome container for `SendBar`, `ConfirmBar`, `NoteActionBar`, and
 * `InterjectBar`.
 *
 * Renders a neutral frosted obsidian bar in Dark mode (`0xF016161A` + `0.75.dp` `White 14%` top
 * specular edge) and frosted bright white in Light mode (`0xF4FFFFFF` + `0.75.dp` `Black 8%` top
 * hairline), eliminating Material 3 tonal-elevation color shifts while cleanly handling both IME
 * lift and edge-to-edge navigation bar clearance.
 */
@Composable
fun AHFrostedBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AskHumanTheme.colors
    val palette = remember(colors) { resolveFrostedBottomBarPalette(colors) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .background(palette.fill),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GlassHeaderDefaults.BorderWidth)
                .background(palette.topBorder),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imeAwareNavigationBarsPadding(),
            content = content,
        )
    }
}
