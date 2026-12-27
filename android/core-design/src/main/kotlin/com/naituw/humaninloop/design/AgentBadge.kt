package com.naituw.humaninloop.design

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max

/**
 * Presentation style for an Agent badge matching iOS `AgentStyle` in `AgentBadge.swift`.
 * Strictly vector-drawn (zero emojis or dingbats per invariant D13).
 */
@Immutable
data class AgentBadgeStyle(
    @get:DrawableRes val logoRes: Int?,
    val tileBrush: Brush,
    val tintsLogo: Boolean,
    val logoSolidTint: Color?,
    val logoGradientBrush: Brush?,
    val hairline: Color,
    val markScale: Float,
)

object AgentBrandStyles {
    val knownKinds: Set<String> = setOf("claude", "cursor", "codex", "grok", "pi", "antigravity", "dsh")

    fun isKnownAgent(kind: String): Boolean = kind.trim().lowercase() in knownKinds

    fun label(raw: String): String = when (raw.trim().lowercase()) {
        "claude", "claude code" -> "Claude Code"
        "cursor" -> "Cursor"
        "codex" -> "Codex"
        "dsh", "deepseek harness" -> "DeepSeek Harness"
        "grok" -> "Grok"
        "pi" -> "Pi"
        "antigravity" -> "Antigravity"
        else -> raw.trim().replaceFirstChar { it.uppercaseChar() }
    }

    private val claudeTile = Brush.verticalGradient(
        colors = listOf(Color(0xFFDC8465), Color(0xFFD97857)),
    )
    private val nightTile = Brush.verticalGradient(
        colors = listOf(Color(0xFF3B3B40), Color(0xFF17171A)),
    )
    private val grokTile = Brush.verticalGradient(
        colors = listOf(Color(0xFF1C1C1C), Color(0xFF080808)),
    )
    private val deepSeekBlueTile = Brush.verticalGradient(
        colors = listOf(Color(0xFF6F88FF), Color(0xFF4D6BFE)),
    )
    private val whiteTile = Brush.verticalGradient(
        colors = listOf(Color.White, Color.White),
    )
    private val porcelainTile = Brush.linearGradient(
        colorStops = arrayOf(
            0.10f to Color.White,
            0.47f to Color(0xFFF8FBFF),
            1.00f to Color(0xFFEAF1FB),
        ),
    )
    private val codexCloudGradient = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to Color(0xFFB1A7FF),
            0.5f to Color(0xFF7A9DFF),
            1.0f to Color(0xFF3941FF),
        ),
    )
    internal val askHumanBlueGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF4797EB), Color(0xFF2685E8)),
    )
    internal val askHumanHoleTint = Color(0xFFF8FBFF)

    fun styleFor(kind: String): AgentBadgeStyle = when (kind.trim().lowercase()) {
        "claude" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_claude,
            tileBrush = claudeTile,
            tintsLogo = true,
            logoSolidTint = Color.White,
            logoGradientBrush = null,
            hairline = Color.White.copy(alpha = 0.12f),
            markScale = 0.56f,
        )
        "cursor" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_cursor,
            tileBrush = nightTile,
            tintsLogo = true,
            logoSolidTint = Color.White,
            logoGradientBrush = null,
            hairline = Color.White.copy(alpha = 0.12f),
            markScale = 0.52f,
        )
        "codex" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_codex,
            tileBrush = whiteTile,
            tintsLogo = true,
            logoSolidTint = null,
            logoGradientBrush = codexCloudGradient,
            hairline = Color.Black.copy(alpha = 0.10f),
            markScale = 0.68f,
        )
        "grok" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_grok,
            tileBrush = grokTile,
            tintsLogo = true,
            logoSolidTint = Color.White,
            logoGradientBrush = null,
            hairline = Color.White.copy(alpha = 0.12f),
            markScale = 0.52f,
        )
        "pi" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_pi,
            tileBrush = nightTile,
            tintsLogo = false,
            logoSolidTint = null,
            logoGradientBrush = null,
            hairline = Color.White.copy(alpha = 0.12f),
            markScale = 0.48f,
        )
        "dsh" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_dsh,
            tileBrush = deepSeekBlueTile,
            tintsLogo = true,
            logoSolidTint = Color.White,
            logoGradientBrush = null,
            hairline = Color.White.copy(alpha = 0.12f),
            markScale = 0.60f,
        )
        "antigravity" -> AgentBadgeStyle(
            logoRes = R.drawable.ic_agent_antigravity,
            tileBrush = whiteTile,
            tintsLogo = false,
            logoSolidTint = null,
            logoGradientBrush = null,
            hairline = Color.Black.copy(alpha = 0.10f),
            markScale = 0.62f,
        )
        else -> AgentBadgeStyle(
            logoRes = null,
            tileBrush = porcelainTile,
            tintsLogo = false,
            logoSolidTint = null,
            logoGradientBrush = null,
            hairline = Color(0xFF547296).copy(alpha = 0.24f),
            markScale = 0.64f,
        )
    }
}

/**
 * Brand tile badge for an Agent kind with optional [SessionMarkChip] corner overlay.
 *
 * Unknown / non-Agent kinds render AskHuman's porcelain question-bubble emblem (`ic_arrival_body`
 * + `ic_arrival_hole`), keeping static rows consistent with arrival motion across desktop and iOS.
 */
@Composable
fun AgentBadge(
    kind: String,
    label: String = "",
    size: Dp = 36.dp,
    spoken: Boolean = false,
    mark: SessionMarkDisplay? = null,
    cutoutColor: Color = AskHumanTheme.colors.surface,
    modifier: Modifier = Modifier,
) {
    val style = AgentBrandStyles.styleFor(kind)
    val shape = RoundedCornerShape(size * 0.30f)
    val borderWidth = max(0.5.dp, size / 72f)
    val description = listOfNotNull(
        label.takeIf { spoken && it.isNotBlank() },
        mark?.takeIf { it.spokenLabel == null }?.spokenGlyph(),
    ).joinToString(", ")
    val accessibilityModifier = Modifier.clearAndSetSemantics {
        if (description.isNotEmpty()) contentDescription = description
    }

    Box(modifier = modifier.then(accessibilityModifier)) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(style.tileBrush, shape)
                .border(width = borderWidth, color = style.hairline, shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            val logoSize = size * style.markScale
            val logoRes = style.logoRes
            if (logoRes != null) {
                when {
                    style.tintsLogo && style.logoGradientBrush != null -> {
                        GradientTintedVector(
                            resId = logoRes,
                            brush = style.logoGradientBrush,
                            modifier = Modifier.size(logoSize),
                        )
                    }
                    style.tintsLogo -> {
                        Icon(
                            painter = painterResource(logoRes),
                            contentDescription = null,
                            tint = style.logoSolidTint ?: Color.White,
                            modifier = Modifier.size(logoSize),
                        )
                    }
                    else -> {
                        Image(
                            painter = painterResource(logoRes),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(logoSize),
                        )
                    }
                }
            } else {
                // AskHuman signature blue question-mark bubble on porcelain tile.
                Box(
                    modifier = Modifier.size(logoSize),
                    contentAlignment = Alignment.Center,
                ) {
                    GradientTintedVector(
                        resId = R.drawable.ic_arrival_body,
                        brush = AgentBrandStyles.askHumanBlueGradient,
                        modifier = Modifier.size(logoSize),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_arrival_hole),
                        contentDescription = null,
                        tint = AgentBrandStyles.askHumanHoleTint,
                        modifier = Modifier.size(logoSize),
                    )
                }
            }
        }

        if (mark != null) {
            SessionMarkChip(
                mark = mark,
                avatarSize = size,
                cutoutColor = cutoutColor,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
private fun GradientTintedVector(
    @DrawableRes resId: Int,
    brush: Brush,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(resId),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithCache {
                onDrawWithContent {
                    drawContent()
                    drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                }
            },
    )
}
