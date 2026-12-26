package com.naituw.humaninloop.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Hierarchy connector style per Architecture Invariant D13:
 * - [Solid]: birth-lineage child (`silent && parentSessionId` or spawned child nested under parent)
 * - [Dashed]: dynamically adopted session nested under its Supervisor
 */
enum class CollaborationRailKind {
    Solid,
    Dashed,
}

/**
 * Monochrome Compose Canvas hierarchy rail placed at the leading edge of nested Agent rows.
 * Strictly avoids emojis and dingbats per Architecture Invariant D13.
 */
@Composable
fun CollaborationRail(
    kind: CollaborationRailKind,
    modifier: Modifier = Modifier,
    depth: Int = 1,
    hasMoreSiblings: Boolean = false,
    railColor: Color = AskHumanTheme.colors.marker.copy(alpha = 0.55f),
    indentStep: Dp = 18.dp,
    connectorYFraction: Float = 0.42f,
    ancestorRails: List<CollaborationRailKind?> = emptyList(),
    content: @Composable () -> Unit,
) {
    val clampedDepth = depth.coerceIn(1, 4)
    val railWidth = indentStep * clampedDepth

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
    ) {
        Canvas(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight(),
        ) {
            val strokePx = 1.5.dp.toPx()
            fun effect(style: CollaborationRailKind) = if (style == CollaborationRailKind.Dashed) {
                PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f)
            } else {
                null
            }
            val pathEffect = effect(kind)
            val stroke = Stroke(
                width = strokePx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = pathEffect,
            )

            val stepPx = indentStep.toPx()
            // Draw outer ancestor continuation spines when depth > 1.
            for (level in 0 until clampedDepth - 1) {
                val ancestor = ancestorRails.getOrNull(depth - clampedDepth + level) ?: continue
                val ancestorX = level * stepPx + stepPx * 0.45f
                drawLine(
                    color = railColor.copy(alpha = railColor.alpha * 0.55f),
                    start = Offset(ancestorX, 0f),
                    end = Offset(ancestorX, size.height),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = effect(ancestor),
                )
            }

            // Draw the active level spine + curved elbow branch into the row content.
            val spineX = (clampedDepth - 1) * stepPx + stepPx * 0.45f
            val elbowY = (size.height * connectorYFraction).coerceIn(10.dp.toPx(), size.height - 6.dp.toPx())
            val endX = size.width - 3.dp.toPx()
            val cornerRadius = minOf(6.dp.toPx(), (endX - spineX).coerceAtLeast(0f) * 0.5f)

            val branchPath = Path().apply {
                moveTo(spineX, 0f)
                lineTo(spineX, (elbowY - cornerRadius).coerceAtLeast(0f))
                quadraticTo(spineX, elbowY, spineX + cornerRadius, elbowY)
                lineTo(endX, elbowY)
            }
            drawPath(path = branchPath, color = railColor, style = stroke)

            if (hasMoreSiblings) {
                drawLine(
                    color = railColor,
                    start = Offset(spineX, elbowY),
                    end = Offset(spineX, size.height),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = pathEffect,
                )
            }
        }
        content()
    }
}

/** Semantic collaboration badge variants per Architecture Invariant D13 (zero emojis/dingbats). */
sealed interface CollaborationBadgeKind {
    /** Standalone or child silent session (`ASKHUMAN_SILENT`). */
    data object Silent : CollaborationBadgeKind

    /** Supervised/adopted child session. */
    data object Supervised : CollaborationBadgeKind

    /** Child waiting on its parent/supervisor inbox rather than human attention. */
    data object WaitingForParent : CollaborationBadgeKind

    /** Detached child promoted to top level carrying its birth-lineage provenance badge. */
    data class DetachedProvenance(val label: String? = null) : CollaborationBadgeKind

    /** Spawned child / sub-agent carrying an optional custom `spawnLabel`. */
    data class SubAgent(val label: String? = null) : CollaborationBadgeKind
}

/**
 * Monochrome icon + text chip for Agent collaboration hierarchy and supervision states.
 * Never uses orange attention ink (reserved strictly for human attention per D13).
 */
@Composable
fun CollaborationChip(
    kind: CollaborationBadgeKind,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    when (kind) {
        CollaborationBadgeKind.Silent -> AHChip(
            text = stringResource(R.string.collab_silent),
            icon = Icons.Rounded.NotificationsOff,
            tint = colors.secondaryForeground,
            modifier = modifier,
        )
        CollaborationBadgeKind.Supervised -> AHChip(
            text = stringResource(R.string.collab_supervised),
            icon = Icons.Rounded.Link,
            tint = colors.supervisorIndigo,
            modifier = modifier,
        )
        CollaborationBadgeKind.WaitingForParent -> AHChip(
            text = stringResource(R.string.collab_waiting_for_parent),
            icon = Icons.Rounded.ChatBubbleOutline,
            tint = colors.supervisorIndigo,
            modifier = modifier,
        )
        is CollaborationBadgeKind.DetachedProvenance -> AHChip(
            text = kind.label?.takeIf { it.isNotBlank() } ?: stringResource(R.string.collab_from_parent),
            icon = Icons.AutoMirrored.Rounded.CallSplit,
            tint = colors.secondaryForeground,
            modifier = modifier,
        )
        is CollaborationBadgeKind.SubAgent -> AHChip(
            text = kind.label?.takeIf { it.isNotBlank() } ?: stringResource(R.string.collab_sub_agent),
            icon = Icons.Rounded.SubdirectoryArrowRight,
            tint = colors.secondaryForeground,
            modifier = modifier,
        )
    }
}
