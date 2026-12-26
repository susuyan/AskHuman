package com.naituw.humaninloop.design

import android.text.format.DateUtils
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

/**
 * Resolves the optional hairline border color for [AHCard]: tinted cards keep a 24% tint outline,
 * untinted Dark-mode cards get a crisp `White 8%` hairline against the OLED black canvas, and
 * untinted Light-mode cards render flat `#FFFFFF` on `#F2F2F7` with no border or drop shadow.
 */
fun resolveCardBorderColor(colors: AskHumanColors, tint: Color?): Color? = when {
    tint != null -> tint.copy(alpha = 0.24f)
    colors.isDark -> Color.White.copy(alpha = 0.08f)
    else -> null
}

/**
 * Rounded grouped-surface card matching iOS `View.card(padding:tint:)`:
 * `18.dp` corner radius, `14.dp` default padding, optional 9% tint fill + 24% tint border, crisp
 * `0.5.dp` `White 8%` hairline in Dark mode, and clean flat `#FFFFFF` on `#F2F2F7` in Light mode.
 */
@Composable
fun AHCard(
    modifier: Modifier = Modifier,
    padding: Dp = AskHumanSpacing.cardPadding,
    tint: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(AskHumanRadii.card)
    val borderColor = resolveCardBorderColor(colors = colors, tint = tint)
    val borderMod = when {
        tint != null -> Modifier
            .background(tint.copy(alpha = 0.09f), shape)
            .border(width = 1.dp, color = borderColor ?: tint.copy(alpha = 0.24f), shape = shape)
        borderColor != null -> Modifier
            .border(width = 0.5.dp, color = borderColor, shape = shape)
        else -> Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.secondaryGroupedBackground, shape)
            .then(borderMod)
            .padding(padding),
        content = content,
    )
}

/**
 * Crisp `0.5.dp` inset hairline divider using `colors.separator`, matching iOS grouped list row
 * separation rhythm.
 */
@Composable
fun AHInsetDivider(
    startIndent: Dp = 16.dp,
    modifier: Modifier = Modifier,
    endIndent: Dp = 0.dp,
    color: Color = AskHumanTheme.colors.separator,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = endIndent)
            .height(0.5.dp)
            .background(color),
    )
}

/** Keep status hues in the fill and use readable ink for small text and glyphs. */
internal fun AskHumanColors.chipInk(tint: Color): Color = when (tint) {
    awayTint -> awayInk
    success -> successInk
    accent -> link
    warning -> warningInk
    danger -> dangerInk
    else -> tint
}

internal fun chipFill(tint: Color): Color = tint.copy(alpha = 0.12f)

/**
 * Compact capsule metadata/status chip matching iOS `Chip` (`6.dp` horizontal, `2.5.dp` vertical,
 * 12% tinted background, single-line ellipsized).
 */
@Composable
fun AHChip(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    agentKind: String? = null,
    tint: Color = AskHumanTheme.colors.secondaryForeground,
    fill: Color? = null,
    minHeight: Dp = Dp.Unspecified,
) {
    val ink = AskHumanTheme.colors.chipInk(tint)
    val heightMod = if (minHeight != Dp.Unspecified) Modifier.defaultMinSize(minHeight = minHeight) else Modifier
    Row(
        modifier = modifier
            .background(chipFill(fill ?: tint), CircleShape)
            .then(heightMod)
            .padding(horizontal = 6.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (agentKind != null) {
            AgentBadge(kind = agentKind, size = 16.dp)
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text,
            color = ink,
            style = AskHumanTextStyles.caption2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Filled status indicator dot (`8.dp` default). */
@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(color, CircleShape)
            .clearAndSetSemantics {},
    )
}

/** Grouped list section header with optional leading icon and trailing action slot. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tint: Color = AskHumanTheme.colors.secondaryForeground,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 6.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = title,
            color = tint,
            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            trailing()
        }
    }
}

/** Wrapping chip layout matching iOS `FlowLayout(spacing: 6, lineSpacing: 4)`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlowChipRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 6.dp,
    verticalSpacing: Dp = 4.dp,
    content: @Composable FlowRowScope.() -> Unit,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

/** Centered empty/placeholder state matching iOS `ContentUnavailableView`. */
@Composable
fun EmptyStateView(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = AskHumanTheme.colors.secondaryForeground,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AskHumanSpacing.xl, vertical = AskHumanSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
        Text(
            text = title,
            color = colors.heading,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                color = colors.secondaryForeground,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
        }
        if (actions != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = actions,
            )
        }
    }
}

/**
 * Breathing placeholder row matching iOS `SkeletonRow` (`1.0f <-> 0.45f` over `900ms`,
 * static under Reduce Motion).
 */
@Composable
fun SkeletonRow(
    seed: Int = 0,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val alpha = rememberBreathingAlpha()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(alpha)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(colors.tertiaryFill, RoundedCornerShape(11.dp)),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            SkeletonBar(width = (90 + (seed % 2) * 30).dp, height = 12.dp)
            SkeletonBar(width = null, height = 10.dp)
            SkeletonBar(width = (150 + (seed % 3) * 20).dp, height = 10.dp)
        }
    }
}

/** Group of breathing placeholder rows with an optional section header bar. */
@Composable
fun SkeletonRows(
    count: Int = 3,
    showHeader: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val loadingText = stringResource(R.string.loading)
    val alpha = rememberBreathingAlpha()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = loadingText },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showHeader) {
            SkeletonBar(
                width = 120.dp,
                height = 11.dp,
                modifier = Modifier
                    .alpha(alpha)
                    .padding(vertical = 2.dp),
            )
        }
        AHCard {
            repeat(count) { index ->
                SkeletonRow(seed = index)
            }
        }
    }
}

@Composable
private fun SkeletonBar(
    width: Dp?,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(height / 2.5f)
    val sizeMod = if (width != null) Modifier.width(width).height(height) else Modifier.fillMaxWidth().height(height)
    Box(
        modifier = modifier
            .then(sizeMod)
            .background(AskHumanTheme.colors.tertiaryFill, shape),
    )
}

@Composable
private fun rememberBreathingAlpha(): Float {
    if (LocalReduceMotion.current) return 1f
    val transition = rememberInfiniteTransition(label = "skeleton-breathing")
    val alpha by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = EaseInOut),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathing-alpha",
    )
    return alpha
}

/**
 * Quiet loading label with a soft primary-color shimmer band sweeping left-to-right over `1.5s`,
 * matching iOS `ShimmerText`. Stands still under Reduce Motion.
 */
@Composable
fun ShimmerText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    if (reduceMotion) {
        Text(text = text, color = colors.secondaryForeground, style = style, modifier = modifier)
        return
    }

    val transition = rememberInfiniteTransition(label = "shimmer-text")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer-phase",
    )

    Box(modifier = modifier) {
        Text(text = text, color = colors.secondaryForeground, style = style)
        Text(
            text = text,
            color = colors.foreground,
            style = style,
            modifier = Modifier
                .clearAndSetSemantics {}
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    val band = size.width * 0.5f
                    val startX = -band + (size.width + band) * phase
                    val maskBrush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color.Black, Color.Transparent),
                        start = Offset(startX, 0f),
                        end = Offset(startX + band, 0f),
                    )
                    drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
                },
        )
    }
}

/**
 * Formats [epochMillis] as `"now"` when within 45 seconds or an abbreviated localized relative
 * timestamp thereafter, refreshing every 30 seconds while composed.
 */
@Composable
fun RelativeTimeText(
    epochMillis: Long,
    modifier: Modifier = Modifier,
    color: Color = AskHumanTheme.colors.secondaryForeground,
    style: TextStyle = AskHumanTextStyles.footnote,
) {
    val nowLabel = stringResource(R.string.now)
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(epochMillis) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    val formatted = remember(epochMillis, nowMillis, nowLabel) {
        formatRelativeTime(epochMillis = epochMillis, nowMillis = nowMillis, nowLabel = nowLabel)
    }
    Text(
        text = formatted,
        color = color,
        style = style,
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}

internal fun formatRelativeTime(epochMillis: Long, nowMillis: Long, nowLabel: String): String {
    val deltaMs = nowMillis - epochMillis
    if (deltaMs in -44_999L..44_999L) return nowLabel
    return DateUtils.getRelativeTimeSpanString(
        epochMillis,
        nowMillis,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

/**
 * Applies the `-2.5.dp` sinusoidal waiting bounce used on `AgentRow` badges while an Agent is
 * waiting for the human, respecting Reduce Motion.
 */
@Composable
fun BouncingAttentionContainer(
    active: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduceMotion = LocalReduceMotion.current
    val bounceDp = if (active && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "waiting-bounce")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "bounce-phase",
        )
        (-2.5f * (sin(phase.toDouble()).toFloat() * 0.5f + 0.5f)).dp
    } else {
        0.dp
    }

    Box(modifier = modifier.offset(y = bounceDp)) {
        content()
    }
}

/**
 * Cutout attention/status dot anchored at the top-end of an avatar (`9.dp` dot + `1.5.dp` cutout
 * ring, offset `(+3.dp, -3.dp)`), optionally pulsing softly when [bouncing] is true.
 */
@Composable
fun BouncingAttentionDot(
    color: Color,
    cutoutColor: Color,
    modifier: Modifier = Modifier,
    bouncing: Boolean = false,
    dotSize: Dp = 9.dp,
) {
    val reduceMotion = LocalReduceMotion.current
    val scale = if (bouncing && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "attention-dot-pulse")
        val value by transition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 650, easing = EaseInOut),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "attention-dot-scale",
        )
        value
    } else {
        1f
    }

    Box(
        modifier = modifier
            .offset(x = 3.dp, y = (-3).dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .background(cutoutColor, CircleShape)
            .padding(1.5.dp)
            .clearAndSetSemantics {},
    ) {
        Box(
            modifier = Modifier
                .size(dotSize)
                .background(color, CircleShape),
        )
    }
}

/**
 * Monochrome stroke/vector attention bell indicator.
 *
 * Per architecture invariant D13, orange (`attentionOrange`) is reserved strictly for human
 * attention (`requiresHumanAttention = true`); passive followed-session bells render in neutral
 * secondary ink.
 */
@Composable
fun AttentionBell(
    requiresHumanAttention: Boolean,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = 15.dp,
) {
    val colors = AskHumanTheme.colors
    val tint = if (requiresHumanAttention) colors.attentionOrange else colors.secondaryForeground
    Icon(
        imageVector = Icons.Rounded.Notifications,
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}
