package com.naituw.humaninloop.webview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.CropSquare
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naituw.humaninloop.design.R as DesignR
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Computes the exact aspect-fit rectangle of [imageSize] inside [containerBounds], matching iOS
 * `aspectFitRect(imageSize:in:)`.
 */
fun computeAspectFitRect(imageSize: Size, containerBounds: Rect): Rect {
    if (imageSize.width <= 0f || imageSize.height <= 0f ||
        containerBounds.width <= 0f || containerBounds.height <= 0f
    ) {
        return containerBounds
    }
    val scale = min(
        containerBounds.width / imageSize.width,
        containerBounds.height / imageSize.height,
    )
    val w = imageSize.width * scale
    val h = imageSize.height * scale
    return Rect(
        left = containerBounds.left + (containerBounds.width - w) / 2f,
        top = containerBounds.top + (containerBounds.height - h) / 2f,
        right = containerBounds.left + (containerBounds.width + w) / 2f,
        bottom = containerBounds.top + (containerBounds.height + h) / 2f,
    )
}

/**
 * Transforms an unzoomed aspect-fit [baseRect] by a centered zoom [scale] and [panOffset] inside a
 * viewport of [viewportSize] so vector strokes and ①②③ badges stay pixel-aligned at every zoom level.
 */
fun transformDisplayedImageRect(
    baseRect: Rect,
    viewportSize: Size,
    scale: Float,
    panOffset: Offset,
): Rect {
    val cx = viewportSize.width / 2f
    val cy = viewportSize.height / 2f
    fun mapX(x: Float) = cx + (x - cx) * scale + panOffset.x
    fun mapY(y: Float) = cy + (y - cy) * scale + panOffset.y
    return Rect(
        left = mapX(baseRect.left),
        top = mapY(baseRect.top),
        right = mapX(baseRect.right),
        bottom = mapY(baseRect.bottom),
    )
}

/** Converts a viewport point into zoom-invariant `[0..1]` coordinates relative to [imageRect]. */
fun normalizeImagePoint(point: Offset, imageRect: Rect): Pair<Double, Double> {
    val nx = ((point.x - imageRect.left) / maxOf(1f, imageRect.width)).toDouble().coerceIn(0.0, 1.0)
    val ny = ((point.y - imageRect.top) / maxOf(1f, imageRect.height)).toDouble().coerceIn(0.0, 1.0)
    return nx to ny
}

/** Converts normalized `[0..1]` image coordinates into viewport coordinates inside [imageRect]. */
fun denormalizeImagePoint(x: Double, y: Double, imageRect: Rect): Offset =
    Offset(
        x = imageRect.left + (x * imageRect.width).toFloat(),
        y = imageRect.top + (y * imageRect.height).toFloat(),
    )

/**
 * Interactive vector annotation overlay for `Box`, `Arrow`, and `Pin` marks stored in
 * zoom-invariant `[0..1]` aspect-fit image coordinates (mirroring iOS `ImageAnnotationOverlayView`).
 *
 * Works identically for incoming Mac images, user reply images, and read-only History replay.
 */
@Composable
fun ImageAnnotationOverlay(
    imageRect: Rect,
    marks: List<ImageMark>,
    tool: ImageAnnotationTool,
    selectedNumber: Int?,
    onSelectNumber: (Int?) -> Unit,
    readonly: Boolean,
    canAdd: Boolean,
    onAddMark: (ImageMarkGeometry) -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    val density = LocalDensity.current
    val accent = if (darkTheme) AnnotationPurpleDark else AnnotationPurpleLight
    var draftStart by remember(tool) { mutableStateOf<Offset?>(null) }
    var draftCurrent by remember(tool) { mutableStateOf<Offset?>(null) }

    if (imageRect.width <= 1f || imageRect.height <= 1f) return

    val badgeRadiusPx = with(density) { 12.dp.toPx() }
    val pinBadgeOffsetPx = with(density) { 20.dp.toPx() }

    fun badgeCenter(geometry: ImageMarkGeometry): Offset = when (geometry) {
        is ImageMarkGeometry.Box -> {
            val p = denormalizeImagePoint(geometry.x, geometry.y, imageRect)
            val cx = if (p.x < imageRect.left + badgeRadiusPx) {
                minOf(imageRect.right - badgeRadiusPx, p.x + badgeRadiusPx)
            } else {
                p.x
            }
            val cy = if (p.y < imageRect.top + badgeRadiusPx) {
                minOf(imageRect.bottom - badgeRadiusPx, p.y + badgeRadiusPx)
            } else {
                p.y
            }
            Offset(cx, cy)
        }

        is ImageMarkGeometry.Arrow -> denormalizeImagePoint(geometry.x1, geometry.y1, imageRect)
        is ImageMarkGeometry.Pin -> {
            val p = denormalizeImagePoint(geometry.x, geometry.y, imageRect)
            Offset(p.x, maxOf(imageRect.top + badgeRadiusPx, p.y - pinBadgeOffsetPx))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Non-interactive vector Canvas layer.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val haloWidth = 5.5.dp.toPx()
            val strokeWidth = 2.5.dp.toPx()
            val cornerPx = 6.dp.toPx()
            val arrowHeadPx = 14.dp.toPx()
            val pinHalfBasePx = 6.dp.toPx()
            val pinBaseYOffsetPx = 8.dp.toPx()

            for (mark in marks) {
                when (val g = mark.geometry) {
                    is ImageMarkGeometry.Box -> {
                        val tl = denormalizeImagePoint(g.x, g.y, imageRect)
                        val sz = Size(
                            width = (g.w * imageRect.width).toFloat(),
                            height = (g.h * imageRect.height).toFloat(),
                        )
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.92f),
                            topLeft = tl,
                            size = sz,
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = haloWidth),
                        )
                        drawRoundRect(
                            color = accent,
                            topLeft = tl,
                            size = sz,
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = strokeWidth),
                        )
                    }

                    is ImageMarkGeometry.Arrow -> {
                        val p1 = denormalizeImagePoint(g.x1, g.y1, imageRect)
                        val p2 = denormalizeImagePoint(g.x2, g.y2, imageRect)
                        drawArrowVector(p1, p2, accent, haloWidth, strokeWidth, arrowHeadPx)
                    }

                    is ImageMarkGeometry.Pin -> {
                        val tip = denormalizeImagePoint(g.x, g.y, imageRect)
                        val center = badgeCenter(g)
                        val tri = Path().apply {
                            moveTo(tip.x, tip.y)
                            lineTo(center.x - pinHalfBasePx, center.y + pinBaseYOffsetPx)
                            lineTo(center.x + pinHalfBasePx, center.y + pinBaseYOffsetPx)
                            close()
                        }
                        drawPath(
                            path = tri,
                            color = Color.White,
                            style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round),
                        )
                        drawPath(path = tri, color = accent)
                    }
                }
            }

            // Live dashed draft stroke while drawing Box or Arrow.
            val start = draftStart
            val curr = draftCurrent
            if (start != null && curr != null) {
                when (tool) {
                    ImageAnnotationTool.Box -> {
                        val tl = Offset(minOf(start.x, curr.x), minOf(start.y, curr.y))
                        val sz = Size(abs(curr.x - start.x), abs(curr.y - start.y))
                        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.9f),
                            topLeft = tl,
                            size = sz,
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = 5.dp.toPx(), pathEffect = dash),
                        )
                        drawRoundRect(
                            color = accent,
                            topLeft = tl,
                            size = sz,
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = strokeWidth, pathEffect = dash),
                        )
                    }

                    ImageAnnotationTool.Arrow -> {
                        drawArrowVector(start, curr, accent, haloWidth, strokeWidth, arrowHeadPx)
                    }

                    ImageAnnotationTool.Pin, ImageAnnotationTool.Browse -> Unit
                }
            }
        }

        // Drawing surface sits below badges so existing ①②③ badges stay tappable in every mode.
        if (!readonly && tool != ImageAnnotationTool.Browse && canAdd) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(tool, imageRect) {
                        if (tool == ImageAnnotationTool.Pin) {
                            detectTapGestures { pos ->
                                val (nx, ny) = normalizeImagePoint(pos, imageRect)
                                onAddMark(ImageMarkGeometry.Pin(nx, ny))
                            }
                        } else {
                            detectDragGestures(
                                onDragStart = { startOffset ->
                                    draftStart = startOffset
                                    draftCurrent = startOffset
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    draftCurrent = change.position
                                },
                                onDragEnd = {
                                    val start = draftStart
                                    val end = draftCurrent
                                    draftStart = null
                                    draftCurrent = null
                                    if (start != null && end != null) {
                                        val (ax, ay) = normalizeImagePoint(start, imageRect)
                                        val (bx, by) = normalizeImagePoint(end, imageRect)
                                        when (tool) {
                                            ImageAnnotationTool.Box -> {
                                                val w = abs(bx - ax)
                                                val h = abs(by - ay)
                                                if (w > 0.008 && h > 0.008) {
                                                    onAddMark(
                                                        ImageMarkGeometry.Box(
                                                            x = minOf(ax, bx),
                                                            y = minOf(ay, by),
                                                            w = w,
                                                            h = h,
                                                        ),
                                                    )
                                                }
                                            }

                                            ImageAnnotationTool.Arrow -> {
                                                if (hypot(bx - ax, by - ay) > 0.01) {
                                                    onAddMark(
                                                        ImageMarkGeometry.Arrow(
                                                            x1 = ax,
                                                            y1 = ay,
                                                            x2 = bx,
                                                            y2 = by,
                                                        ),
                                                    )
                                                }
                                            }

                                            else -> Unit
                                        }
                                    }
                                },
                                onDragCancel = {
                                    draftStart = null
                                    draftCurrent = null
                                },
                            )
                        }
                    },
            )
        }

        // Interactive numbered ①②③ badges.
        for (mark in marks) {
            val center = badgeCenter(mark.geometry)
            val isSelected = selectedNumber == mark.number
            val sizeDp = if (isSelected) 26.dp else 24.dp
            val halfPx = with(density) { (sizeDp / 2).toPx() }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (center.x - halfPx).roundToInt(),
                            y = (center.y - halfPx).roundToInt(),
                        )
                    }
                    .size(sizeDp)
                    .shadow(3.dp, CircleShape)
                    .clip(CircleShape)
                    .background(accent)
                    .border(if (isSelected) 2.8.dp else 2.dp, Color.White, CircleShape)
                    .clickable {
                        onSelectNumber(if (isSelected) null else mark.number)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mark.number.toString(),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

private fun DrawScope.drawArrowVector(
    p1: Offset,
    p2: Offset,
    accent: Color,
    haloWidth: Float,
    strokeWidth: Float,
    headSize: Float,
) {
    drawLine(
        color = Color.White.copy(alpha = 0.92f),
        start = p1,
        end = p2,
        strokeWidth = haloWidth,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = accent,
        start = p1,
        end = p2,
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
    )
    val dx = p2.x - p1.x
    val dy = p2.y - p1.y
    val len = hypot(dx, dy)
    if (len <= 2f) return
    val ux = dx / len
    val uy = dy / len
    val bx = p2.x - ux * headSize
    val by = p2.y - uy * headSize
    val px = -uy * (headSize * 0.55f)
    val py = ux * (headSize * 0.55f)
    val head = Path().apply {
        moveTo(p2.x, p2.y)
        lineTo(bx + px, by + py)
        lineTo(bx - px, by - py)
        close()
    }
    drawPath(
        path = head,
        color = Color.White,
        style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round),
    )
    drawPath(path = head, color = accent)
}

/**
 * Bottom floating monochrome annotation dock (`Browse`, `Box`, `Arrow`, `Pin`) + circular `Undo`
 * button, plus note card when a badge is selected.
 */
@Composable
fun ImageAnnotationDock(
    selectedTool: ImageAnnotationTool,
    onSelectTool: (ImageAnnotationTool) -> Unit,
    selectedMark: ImageMark?,
    canUndo: Boolean,
    readonly: Boolean,
    onUpdateNote: (number: Int, note: String) -> Unit,
    onDeleteMark: (number: Int) -> Unit,
    onDismissSelection: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    val purple = if (darkTheme) AnnotationPurpleDark else AnnotationPurpleLight

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Selected mark note editor (editable) or read-only banner (history replay).
        AnimatedVisibility(
            visible = selectedMark != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            val mark = selectedMark ?: return@AnimatedVisibility
            if (readonly) {
                Surface(
                    modifier = Modifier.widthIn(max = 420.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                    shadowElevation = 8.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(purple),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mark.number.toString(),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            text = mark.note?.takeIf { it.isNotBlank() }
                                ?: stringResource(DesignR.string.no_note_marked_on_image),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismissSelection, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.close))
                        }
                    }
                }
            } else {
                ImageMarkNoteCard(
                    mark = mark,
                    darkTheme = darkTheme,
                    onSave = { note ->
                        onUpdateNote(mark.number, note)
                        onDismissSelection()
                    },
                    onDelete = {
                        onDeleteMark(mark.number)
                        onDismissSelection()
                    },
                    onCancel = onDismissSelection,
                )
            }
        }

        // Monochrome tool pill + circular Undo button.
        AnimatedVisibility(
            visible = !readonly && selectedMark == null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ImageAnnotationTool.entries.forEach { item ->
                            val selected = item == selectedTool
                            val icon: ImageVector = when (item) {
                                ImageAnnotationTool.Browse -> Icons.Outlined.TouchApp
                                ImageAnnotationTool.Box -> Icons.Outlined.CropSquare
                                ImageAnnotationTool.Arrow -> Icons.Outlined.NorthEast
                                ImageAnnotationTool.Pin -> Icons.Outlined.PushPin
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                                        else Color.Transparent,
                                    )
                                    .clickable {
                                        onSelectTool(item)
                                        if (item != ImageAnnotationTool.Browse) onDismissSelection()
                                    }
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = item.localizedLabel(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                ) {
                    IconButton(
                        onClick = onUndo,
                        enabled = canUndo,
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = stringResource(DesignR.string.image_annotate_undo),
                            tint = if (canUndo) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating card for adding/editing a note on a tapped image mark (Box / Arrow / Pin).
 */
@Composable
fun ImageMarkNoteCard(
    mark: ImageMark,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
) {
    var noteText by remember(mark.number, mark.note) { mutableStateOf(mark.note.orEmpty()) }
    val focusRequester = remember { FocusRequester() }
    val purple = if (darkTheme) AnnotationPurpleDark else AnnotationPurpleLight
    val kindLabel = when (mark.geometry) {
        is ImageMarkGeometry.Box -> ImageAnnotationTool.Box.localizedLabel()
        is ImageMarkGeometry.Arrow -> ImageAnnotationTool.Arrow.localizedLabel()
        is ImageMarkGeometry.Pin -> ImageAnnotationTool.Pin.localizedLabel()
    }

    LaunchedEffect(mark.number) {
        runCatching { focusRequester.requestFocus() }
    }

    Surface(
        modifier = modifier.widthIn(max = 360.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(purple),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mark.number.toString(),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = kindLabel,
                    style = MaterialTheme.typography.titleSmall,
                )
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { updated ->
                    noteText = if (updated.length > WebAnnotationLimits.MAX_NOTE_CHARS) {
                        updated.take(WebAnnotationLimits.MAX_NOTE_CHARS)
                    } else {
                        updated
                    }
                },
                placeholder = { Text(stringResource(DesignR.string.image_annotate_noteplaceholder)) },
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = onDelete) {
                    Text(stringResource(DesignR.string.delete), color = MaterialTheme.colorScheme.error)
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onCancel) {
                    Text(stringResource(DesignR.string.cancel))
                }
                Button(
                    onClick = { onSave(noteText.trim()) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = purple,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(stringResource(DesignR.string.done))
                }
            }
        }
    }
}
