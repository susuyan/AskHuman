package com.naituw.humaninloop.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Presentation model for a session mark rendered by `:core-design` components, decoupled from
 * wire DTOs so design previews and UI tests stay self-contained.
 */
@Immutable
data class SessionMarkDisplay(
    val glyph: String,
    val color: String,
    val label: String = "",
) {
    val tint: Color get() = MarkIconRegistry.colorOf(color)
    val spokenLabel: String? get() = label.takeIf { it.isNotEmpty() }
}

/**
 * Renders either a built-in monochrome vector icon (`0.66 * side`) or a single bold text glyph
 * forced into text presentation with U+FE0E (`0.68 * side`).
 */
@Composable
fun MarkGlyphView(
    glyph: String,
    side: Dp,
    tint: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(side),
        contentAlignment = Alignment.Center,
    ) {
        if (MarkIconRegistry.isIconGlyph(glyph)) {
            val iconRes = MarkIconRegistry.drawableForIcon(MarkIconRegistry.iconNameOf(glyph))
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(side * 0.66f),
            )
        } else {
            val fontSizeSp = with(LocalDensity.current) { (side * 0.68f).toSp() }
            Text(
                text = glyph + "\uFE0E",
                color = tint,
                fontSize = fontSizeSp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * Rounded square mark tile with top-to-bottom subtle white lift gradient and white 24% hairline,
 * shared by [SessionMarkChip] and mark editor previews.
 */
@Composable
fun MarkTile(
    mark: SessionMarkDisplay,
    side: Dp,
    modifier: Modifier = Modifier,
) {
    val cornerRadius = side * 0.30f
    val shape = RoundedCornerShape(cornerRadius)
    val tint = mark.tint
    val fillBrush = Brush.verticalGradient(
        colors = listOf(tint.mixedWith(Color.White, 0.14f), tint),
    )

    Box(
        modifier = modifier
            .size(side)
            .clip(shape)
            .background(fillBrush, shape)
            .border(width = 0.5.dp, color = Color.White.copy(alpha = 0.24f), shape = shape),
        contentAlignment = Alignment.Center,
    ) {
        MarkGlyphView(glyph = mark.glyph, side = side, tint = Color.White)
    }
}

/**
 * Corner mark badge anchored at the bottom-end of an [AgentBadge].
 *
 * Geometry mirrors desktop and iOS (`docs/specs/session-marks.md`):
 * - `side = avatarSize * 0.56f`
 * - cutout ring of `1.5.dp` in [cutoutColor]
 * - overhang offset `(+side * 0.26f, +side * 0.26f)`
 */
@Composable
fun SessionMarkChip(
    mark: SessionMarkDisplay,
    avatarSize: Dp,
    cutoutColor: Color,
    modifier: Modifier = Modifier,
) {
    val side = avatarSize * 0.56f
    val cutoutPadding = 1.5.dp
    val cutoutShape = RoundedCornerShape(side * 0.30f + cutoutPadding)

    Box(
        modifier = modifier
            .offset(x = side * 0.26f, y = side * 0.26f)
            .background(cutoutColor, cutoutShape)
            .padding(cutoutPadding)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        MarkTile(mark = mark, side = side)
    }
}

/**
 * Compact mark label pill placed beside a session title (max 8 chars, no emoji).
 */
@Composable
fun MarkLabelPill(
    mark: SessionMarkDisplay,
    modifier: Modifier = Modifier,
) {
    val label = mark.spokenLabel ?: return
    val isDark = AskHumanTheme.colors.isDark
    val tint = mark.tint
    val ink = if (isDark) tint.mixedWith(Color.White, 0.48f) else tint.mixedWith(Color.Black, 0.24f)
    val bgAlpha = if (isDark) 0.22f else 0.13f
    val shape = RoundedCornerShape(AskHumanRadii.markPill)

    Text(
        text = label,
        color = ink,
        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(tint.copy(alpha = bgAlpha), shape)
            .border(width = 0.5.dp, color = tint.copy(alpha = 0.28f), shape = shape)
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
    )
}
