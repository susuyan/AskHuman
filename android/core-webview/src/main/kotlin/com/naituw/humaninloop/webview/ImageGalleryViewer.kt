package com.naituw.humaninloop.webview

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.SubcomposeAsyncImage
import com.naituw.humaninloop.design.R as DesignR
import java.util.Locale

/**
 * Full-screen dialog wrapper around [ImageGalleryViewer].
 */
@Composable
fun ImageGalleryDialog(
    images: List<GalleryImageItem>,
    startImageId: String,
    onDismiss: () -> Unit,
    annotatable: Boolean = false,
    marksByImageId: Map<String, List<ImageMark>> = emptyMap(),
    canAddMarkForImage: (imageId: String) -> Boolean = { true },
    canUndoForImage: (imageId: String) -> Boolean = { false },
    onAddMark: (imageId: String, geometry: ImageMarkGeometry) -> Int? = { _, _ -> null },
    onUpdateMarkNote: (imageId: String, number: Int, note: String) -> Unit = { _, _, _ -> },
    onDeleteMark: (imageId: String, number: Int) -> Unit = { _, _ -> },
    onUndoMark: (imageId: String) -> Unit = {},
    onDownloadOriginal: (GalleryImageItem) -> Unit = {},
    onClearDownloadError: (GalleryImageItem) -> Unit = {},
    onShare: (GalleryImageItem) -> Unit = {},
    /** Replaces all marks atomically so undo can preserve order and numbers after a delete. */
    onRestoreMarks: ((imageId: String, marks: List<ImageMark>) -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        ImageGalleryViewer(
            images = images,
            startImageId = startImageId,
            onClose = onDismiss,
            annotatable = annotatable,
            marksByImageId = marksByImageId,
            canAddMarkForImage = canAddMarkForImage,
            canUndoForImage = canUndoForImage,
            onAddMark = onAddMark,
            onUpdateMarkNote = onUpdateMarkNote,
            onDeleteMark = onDeleteMark,
            onUndoMark = onUndoMark,
            onDownloadOriginal = onDownloadOriginal,
            onClearDownloadError = onClearDownloadError,
            onShare = onShare,
            onRestoreMarks = onRestoreMarks,
        )
    }
}

/**
 * Pinch-to-zoom/pan multi-image gallery backed by Coil 3 with preview-first loading,
 * `"Original · X MB"` download button + progress ring, Share action, and integrated
 * [ImageAnnotationOverlay] supporting incoming images, user reply images, and read-only History replay.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageGalleryViewer(
    images: List<GalleryImageItem>,
    startImageId: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    annotatable: Boolean = false,
    marksByImageId: Map<String, List<ImageMark>> = emptyMap(),
    canAddMarkForImage: (imageId: String) -> Boolean = { true },
    canUndoForImage: (imageId: String) -> Boolean = { false },
    onAddMark: (imageId: String, geometry: ImageMarkGeometry) -> Int? = { _, _ -> null },
    onUpdateMarkNote: (imageId: String, number: Int, note: String) -> Unit = { _, _, _ -> },
    onDeleteMark: (imageId: String, number: Int) -> Unit = { _, _ -> },
    onUndoMark: (imageId: String) -> Unit = {},
    onDownloadOriginal: (GalleryImageItem) -> Unit = {},
    onClearDownloadError: (GalleryImageItem) -> Unit = {},
    onShare: (GalleryImageItem) -> Unit = {},
    /** Replaces all marks atomically so undo can preserve order and numbers after a delete. */
    onRestoreMarks: ((imageId: String, marks: List<ImageMark>) -> Unit)? = null,
) {
    if (images.isEmpty()) {
        onClose()
        return
    }

    val startIndex = remember(images, startImageId) {
        images.indexOfFirst { it.id == startImageId }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { images.size })
    var tool by remember { mutableStateOf(ImageAnnotationTool.Browse) }
    var selectedMarkNumber by remember { mutableStateOf<Int?>(null) }
    var currentPageZoom by remember { mutableFloatStateOf(1f) }
    val darkTheme = isSystemInDarkTheme()

    val currentItem = images[pagerState.currentPage.coerceIn(0, images.lastIndex)]
    val history = remember { ImageUndoHistory() }
    val currentMarks = marksByImageId[currentItem.id].orEmpty()
    val editing = annotatable && selectedMarkNumber != null
    val selectedMark = selectedMarkNumber?.let { num -> currentMarks.firstOrNull { it.number == num } }

    LaunchedEffect(pagerState.currentPage) {
        tool = ImageAnnotationTool.Browse
        selectedMarkNumber = null
        currentPageZoom = 1f
    }

    val failedDownload = currentItem.downloadState as? OriginalDownloadState.Failed
    if (failedDownload != null) {
        AlertDialog(
            onDismissRequest = { onClearDownloadError(currentItem) },
            title = { Text(stringResource(DesignR.string.could_not_download_the_original)) },
            text = { Text(failedDownload.message) },
            confirmButton = {
                TextButton(onClick = { onDownloadOriginal(currentItem) }) {
                    Text(stringResource(DesignR.string.try_again))
                }
            },
            dismissButton = {
                TextButton(onClick = { onClearDownloadError(currentItem) }) {
                    Text(stringResource(DesignR.string.cancel))
                }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = if (darkTheme) Color.Black else MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                ),
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.close))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = currentItem.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (images.size > 1) {
                            Text(
                                text = "${pagerState.currentPage + 1} / ${images.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    if (currentItem.isPreviewOnly) {
                        when (val dl = currentItem.downloadState) {
                            OriginalDownloadState.Idle, is OriginalDownloadState.Failed -> {
                                val originalLabel = currentItem.originalSizeBytes?.let { bytes ->
                                    stringResource(DesignR.string.original_arg, formatFileSize(bytes))
                                } ?: stringResource(DesignR.string.original)
                                FilledTonalButton(
                                    onClick = { onDownloadOriginal(currentItem) },
                                    modifier = Modifier.padding(end = 4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = originalLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(start = 4.dp),
                                    )
                                }
                            }

                            is OriginalDownloadState.Downloading -> {
                                CircularProgressIndicator(
                                    progress = { dl.progress.coerceIn(0.03f, 1f) },
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp)
                                        .size(22.dp),
                                    strokeWidth = 2.5.dp,
                                )
                            }

                            OriginalDownloadState.NotNeeded -> Unit
                        }
                    }

                    IconButton(
                        onClick = { onShare(currentItem) },
                        enabled = currentItem.activeModel != null &&
                            currentItem.downloadState !is OriginalDownloadState.Downloading,
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(DesignR.string.share))
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            HorizontalPager(
                state = pagerState,
                key = { images[it].id },
                userScrollEnabled = !editing && (!annotatable || tool == ImageAnnotationTool.Browse) &&
                    currentPageZoom <= 1.01f,
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                val item = images[pageIndex]
                val isCurrentPage = pageIndex == pagerState.currentPage
                val itemMarks = marksByImageId[item.id].orEmpty()

                ZoomableAnnotatedImagePage(
                    item = item,
                    marks = itemMarks,
                    tool = if (annotatable && isCurrentPage) tool else ImageAnnotationTool.Browse,
                    selectedNumber = if (isCurrentPage) selectedMarkNumber else null,
                    onSelectNumber = { num -> if (isCurrentPage && !editing) selectedMarkNumber = num },
                    readonly = !annotatable,
                    canAdd = annotatable && !editing && canAddMarkForImage(item.id),
                    onAddMark = { geometry ->
                        val before = itemMarks.toList()
                        val addedNumber = onAddMark(item.id, geometry)
                        if (addedNumber != null) {
                            history.record(item.id, before)
                            selectedMarkNumber = addedNumber
                        }
                    },
                    onZoomChanged = { scale ->
                        if (isCurrentPage) currentPageZoom = scale
                    },
                    darkTheme = darkTheme,
                )
            }

            // Show annotation dock if editable OR if read-only marks exist (History replay).
            if (annotatable || currentMarks.isNotEmpty()) {
                ImageAnnotationDock(
                    selectedTool = tool,
                    onSelectTool = { tool = it },
                    selectedMark = selectedMark,
                    canUndo = annotatable && history.canUndo(currentItem.id),
                    readonly = !annotatable,
                    onUpdateNote = { number, note ->
                        if (selectedMark?.note.orEmpty() != note) {
                            history.record(currentItem.id, currentMarks)
                            onUpdateMarkNote(currentItem.id, number, note)
                        }
                    },
                    onDeleteMark = { number ->
                        history.record(currentItem.id, currentMarks)
                        onDeleteMark(currentItem.id, number)
                    },
                    onDismissSelection = { selectedMarkNumber = null },
                    onUndo = {
                        val id = currentItem.id
                        history.undo(id, currentMarks, onRestoreMarks, onAddMark, onUpdateMarkNote) { number ->
                            if (currentMarks.lastOrNull()?.number == number && canUndoForImage(id)) {
                                onUndoMark(id)
                            } else {
                                onDeleteMark(id, number)
                            }
                        }
                    },
                    darkTheme = darkTheme,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .imePadding(),
                )
            }
        }
    }
}

@Composable
private fun ZoomableAnnotatedImagePage(
    item: GalleryImageItem,
    marks: List<ImageMark>,
    tool: ImageAnnotationTool,
    selectedNumber: Int?,
    onSelectNumber: (Int?) -> Unit,
    readonly: Boolean,
    canAdd: Boolean,
    onAddMark: (ImageMarkGeometry) -> Unit,
    onZoomChanged: (Float) -> Unit,
    darkTheme: Boolean,
) {
    var zoomScale by remember(item.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var intrinsicImageSize by remember(item.id, item.activeModel) { mutableStateOf(Size.Zero) }

    val panAndZoomEnabled = readonly || tool == ImageAnnotationTool.Browse
    var viewport by remember { mutableStateOf(Size.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        val nextScale = (zoomScale * zoom).coerceIn(1f, 6f)
        zoomScale = nextScale
        onZoomChanged(nextScale)
        val maxX = viewport.width * (nextScale - 1f) / 2f
        val maxY = viewport.height * (nextScale - 1f) / 2f
        panOffset = if (nextScale <= 1.01f) Offset.Zero else Offset(
            (panOffset.x + pan.x).coerceIn(-maxX, maxX),
            (panOffset.y + pan.y).coerceIn(-maxY, maxY),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (darkTheme) Color.Black else MaterialTheme.colorScheme.surface)
            .onSizeChanged { viewport = Size(it.width.toFloat(), it.height.toFloat()) }
            .transformable(transform, canPan = { panAndZoomEnabled && zoomScale > 1.01f })
            .pointerInput(item.id, panAndZoomEnabled) {
                if (!panAndZoomEnabled) return@pointerInput
                detectTapGestures(
                    onDoubleTap = { tapPos ->
                        if (zoomScale > 1.05f) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                            onZoomChanged(1f)
                        } else {
                            val targetScale = 2.5f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val maxX = (size.width * (targetScale - 1f)) / 2f
                            val maxY = (size.height * (targetScale - 1f)) / 2f
                            zoomScale = targetScale
                            panOffset = Offset(
                                x = ((cx - tapPos.x) * (targetScale - 1f)).coerceIn(-maxX, maxX),
                                y = ((cy - tapPos.y) * (targetScale - 1f)).coerceIn(-maxY, maxY),
                            )
                            onZoomChanged(targetScale)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val viewportRect = Rect(Offset.Zero, viewport)

        SubcomposeAsyncImage(
            model = item.activeModel,
            contentDescription = item.name,
            contentScale = ContentScale.Fit,
            onSuccess = { state ->
                val sz = state.painter.intrinsicSize
                if (sz.width.isFinite() && sz.height.isFinite() && sz.width > 0f && sz.height > 0f) {
                    intrinsicImageSize = sz
                }
            },
            loading = {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            },
            error = {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(DesignR.string.image_could_not_be_displayed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                    translationX = panOffset.x
                    translationY = panOffset.y
                },
        )

        val baseFitRect = computeAspectFitRect(intrinsicImageSize, viewportRect)
        val displayedImageRect = transformDisplayedImageRect(
            baseRect = baseFitRect,
            viewportSize = viewport,
            scale = zoomScale,
            panOffset = panOffset,
        )

        if (!baseFitRect.isEmpty && (!readonly || marks.isNotEmpty())) {
            ImageAnnotationOverlay(
                imageRect = displayedImageRect,
                marks = marks,
                tool = tool,
                selectedNumber = selectedNumber,
                onSelectNumber = onSelectNumber,
                readonly = readonly,
                canAdd = canAdd,
                onAddMark = onAddMark,
                darkTheme = darkTheme,
            )
        }
    }
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
