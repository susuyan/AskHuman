package com.naituw.humaninloop.feature.history

import android.content.Context
import android.content.Intent
import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil3.compose.SubcomposeAsyncImage
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.webview.GalleryImageItem
import com.naituw.humaninloop.webview.ImageGalleryDialog
import com.naituw.humaninloop.webview.OriginalDownloadState
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.feature.history.R as HistoryR
import com.naituw.humaninloop.webview.ImageMark as WebImageMark

/**
 * Decodes an [AssetRef.thumb] base64 payload (optionally carrying a `data:image/...;base64,`
 * prefix) into raw image bytes suitable for Coil, returning `null` if absent or malformed.
 */
internal fun decodeThumbnailBytes(rawThumb: String?): ByteArray? {
    val trimmed = rawThumb?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val dataUrl = trimmed.startsWith("data:", ignoreCase = true)
    val payload = if (dataUrl) trimmed.substringAfter("base64,", "") else trimmed
    val decoder = if (dataUrl) Base64.getDecoder() else Base64.getUrlDecoder()
    return try {
        decoder.decode(payload).takeIf { it.isNotEmpty() }
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * Compact 4-cell picture strip used on collapsed [SessionExchangeCard]s (mirroring iOS
 * `HistoryPictureStrip`), overlaying `+N` on the 4th cell when additional pictures exist.
 */
@Composable
fun HistoryPictureStrip(
    pictures: List<AssetRef>,
    onPictureClick: (AssetRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (pictures.isEmpty()) return
    val maxCells = 4
    val shown = remember(pictures) { pictures.take(maxCells) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.forEachIndexed { index, picture ->
            val overflow = if (pictures.size > maxCells && index == maxCells - 1) {
                pictures.size - (maxCells - 1)
            } else {
                0
            }
            val accessibilityLabel = when {
                picture.gone -> stringResource(DesignR.string.arg_no_longer_on_the_mac, picture.name)
                overflow > 1 -> stringResource(DesignR.string.arg_and_arg_more, picture.name, overflow - 1)
                else -> picture.name
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { onPictureClick(picture) }
                    .semantics {
                        contentDescription = accessibilityLabel
                        testTag = if (picture.gone) "session-picture-gone-$index" else "session-picture-$index"
                    },
            ) {
                HistoryPictureCell(
                    picture = picture,
                    moreCount = overflow,
                    cornerRadius = 8.dp,
                    compact = true,
                )
            }
        }
    }
}

/**
 * Adaptive square thumbnail grid (`96.dp..140.dp` cells) matching iOS `HistoryPictureGrid`,
 * supporting hydrated local preview/original files, annotation count badges, and dashed
 * `"No longer on the Mac"` placeholders for pruned pictures.
 */
@Composable
fun HistoryPictureGrid(
    pictures: List<AssetRef>,
    onPictureClick: (AssetRef) -> Unit,
    modifier: Modifier = Modifier,
    hydratedFilesByAssetId: Map<String, File> = emptyMap(),
    annotationCountsByAssetId: Map<String, Int> = emptyMap(),
    idPrefix: String = "history-picture",
) {
    if (pictures.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val spacing = 8.dp
        val columns = ((maxWidth.value + spacing.value) / (104f + spacing.value))
            .toInt()
            .coerceIn(2, 5)
        val cellWidth = ((maxWidth - spacing * (columns - 1)) / columns).coerceIn(88.dp, 140.dp)
        val rows = remember(pictures, columns) { pictures.chunked(columns) }

        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            rows.forEachIndexed { rowIndex, rowItems ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalAlignment = Alignment.Top,
                ) {
                    rowItems.forEachIndexed { colIndex, picture ->
                        val flatIndex = rowIndex * columns + colIndex
                        val label = if (picture.gone) {
                            stringResource(DesignR.string.arg_no_longer_on_the_mac, picture.name)
                        } else {
                            picture.name
                        }
                        val noteCount = annotationCountsByAssetId[picture.assetId] ?: 0
                        Box(
                            modifier = Modifier
                                .width(cellWidth)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { onPictureClick(picture) }
                                .semantics {
                                    contentDescription = label
                                    testTag = if (picture.gone) {
                                        "$idPrefix-grid-gone-$flatIndex"
                                    } else {
                                        "$idPrefix-grid-$flatIndex"
                                    }
                                },
                        ) {
                            HistoryPictureCell(
                                picture = picture,
                                hydratedFile = hydratedFilesByAssetId[picture.assetId],
                                annotationCount = noteCount,
                                cornerRadius = 10.dp,
                                compact = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Single square picture cell: renders hydrated image or embedded thumbnail, or [GonePictureCell]
 * when `picture.gone == true`, with optional `+N` overflow scrim and purple annotation count badge.
 */
@Composable
fun HistoryPictureCell(
    picture: AssetRef,
    modifier: Modifier = Modifier,
    hydratedFile: File? = null,
    moreCount: Int = 0,
    annotationCount: Int = 0,
    cornerRadius: Dp = 10.dp,
    compact: Boolean = false,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val thumbBytes = remember(picture.assetId, picture.thumb) { decodeThumbnailBytes(picture.thumb) }
    val model: Any? = hydratedFile?.takeIf { it.isFile } ?: thumbBytes

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape),
    ) {
        if (picture.gone) {
            GonePictureCell(
                cornerRadius = cornerRadius,
                compact = compact,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (model != null) {
            SubcomposeAsyncImage(
                model = model,
                contentDescription = picture.name,
                contentScale = ContentScale.Crop,
                loading = {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.secondaryBackground),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.secondaryForeground,
                        )
                    }
                },
                error = {
                    ImagePlaceholderTile(
                        isError = true,
                        compact = compact,
                        modifier = Modifier.fillMaxSize(),
                    )
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            ImagePlaceholderTile(
                isError = false,
                compact = compact,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (annotationCount > 0 && moreCount <= 0 && !picture.gone) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.annotationPurple),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = annotationCount.toString(),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }

        if (moreCount > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f), shape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$moreCount",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/**
 * Dashed placeholder cell for a historical picture whose source file was pruned on the Mac
 * (matching iOS `GonePictureCell`).
 */
@Composable
fun GonePictureCell(
    cornerRadius: Dp = 10.dp,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val dashColor = colors.secondaryForeground.copy(alpha = 0.5f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(shape)
            .background(colors.tertiaryFill.copy(alpha = 0.45f), shape)
            .drawBehind {
                val strokePx = 1.dp.toPx()
                val radiusPx = cornerRadius.toPx()
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(
                        width = strokePx,
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 3.dp.toPx()),
                            0f,
                        ),
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.HideImage,
                contentDescription = null,
                tint = colors.secondaryForeground,
                modifier = Modifier.size(if (compact) 20.dp else 22.dp),
            )
            if (!compact) {
                Text(
                    text = stringResource(DesignR.string.no_longer_on_the_mac),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ImagePlaceholderTile(
    isError: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Box(
        modifier = modifier.background(colors.secondaryBackground),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (isError) Icons.Rounded.BrokenImage else Icons.Rounded.Image,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(if (compact) 20.dp else 26.dp),
        )
    }
}

/**
 * Coordinates tapping any picture in [HistoryDetailScreen] or [SessionHistoryView]:
 * - If `tapped.gone` is true (or hydration discovers the Mac pruned the file), displays the
 *   iOS-matching `"No longer on the Mac"` / `"Image no longer available"` alert.
 * - Otherwise opens [ImageGalleryDialog] in **read-only mode** with read-only
 *   `ImageAnnotationOverlay` replay, hydrating cached/Mac-fetched preview & original files on demand.
 */
@Composable
fun HistoryPictureGalleryHost(
    macId: String,
    pictures: List<AssetRef>,
    tapped: AssetRef?,
    backend: RemoteBackend,
    readonlyMarksByAssetId: Map<String, List<WebImageMark>>,
    onDismiss: () -> Unit,
    onHydratedFile: (assetId: String, file: File) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val viewableFiles = remember(macId) { mutableStateMapOf<String, File>() }
    val previewFlags = remember(macId) { mutableStateMapOf<String, Boolean>() }
    val downloadStates = remember(macId) { mutableStateMapOf<String, OriginalDownloadState>() }
    val unavailableAssetIds = remember(macId) { mutableStateMapOf<String, Boolean>() }

    var unavailableAlertMessage by remember { mutableStateOf<String?>(null) }
    var unavailableAlertTitle by remember { mutableStateOf<String?>(null) }

    val shareFailed = stringResource(HistoryR.string.history_share_failed)
    val goneTitle = stringResource(DesignR.string.no_longer_on_the_mac)
    val goneMessage = stringResource(DesignR.string.the_file_was_deleted_from_the_mac_often_because_the_03a8e4)
    val unavailableTitle = stringResource(HistoryR.string.history_image_unavailable_title)
    val unavailableFallback = stringResource(HistoryR.string.history_image_unavailable_fallback)
    val macOfflineMsg = stringResource(DesignR.string.the_mac_is_offline_try_again_when_it_is_back)

    val viewablePictures = remember(pictures) { pictures.filter { !it.gone } }

    // Hydrate every viewable picture when the gallery opens (prefers local cache, fetches from Mac if needed).
    LaunchedEffect(tapped?.assetId, macId) {
        val current = tapped ?: return@LaunchedEffect
        if (current.gone) return@LaunchedEffect
        if (unavailableAssetIds[current.assetId] == true) {
            unavailableAlertTitle = unavailableTitle
            unavailableAlertMessage = goneMessage
            return@LaunchedEffect
        }

        // Hydrate the tapped image first, then neighbors lazily.
        val ordered = buildList {
            add(current)
            for (pic in viewablePictures) {
                if (pic.assetId != current.assetId) add(pic)
            }
        }
        for (asset in ordered) {
            if (viewableFiles.containsKey(asset.assetId) || unavailableAssetIds[asset.assetId] == true) continue
            try {
                val loaded = backend.downloadForViewing(macId, asset)
                viewableFiles[asset.assetId] = loaded.file
                previewFlags[asset.assetId] = loaded.isPreview
                downloadStates[asset.assetId] = if (loaded.isPreview) {
                    OriginalDownloadState.Idle
                } else {
                    OriginalDownloadState.NotNeeded
                }
                onHydratedFile(asset.assetId, loaded.file)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Exception) {
                val isPruned = isPrunedImageError(err)
                if (isPruned) {
                    unavailableAssetIds[asset.assetId] = true
                }
                val message = when {
                    isPruned -> goneMessage
                    err is BackendException.MacOffline -> macOfflineMsg
                    else -> err.message?.takeIf { it.isNotBlank() } ?: unavailableFallback
                }
                if (asset.assetId == current.assetId && decodeThumbnailBytes(asset.thumb) == null) {
                    unavailableAlertTitle = if (isPruned) goneTitle else unavailableTitle
                    unavailableAlertMessage = message
                    return@LaunchedEffect
                }
                downloadStates[asset.assetId] = OriginalDownloadState.Failed(message)
            }
        }
    }

    // Pruned picture alert (either `asset.gone == true` or Mac reported the file missing on hydration).
    val showingGone = tapped?.gone == true
    if (showingGone || unavailableAlertMessage != null) {
        AlertDialog(
            onDismissRequest = {
                unavailableAlertMessage = null
                unavailableAlertTitle = null
                onDismiss()
            },
            title = {
                Text(
                    text = if (showingGone) goneTitle else (unavailableAlertTitle ?: unavailableTitle),
                    color = AskHumanTheme.colors.heading,
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Text(
                    text = if (showingGone) goneMessage else (unavailableAlertMessage ?: goneMessage),
                    color = AskHumanTheme.colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        unavailableAlertMessage = null
                        unavailableAlertTitle = null
                        onDismiss()
                    },
                ) {
                    Text(
                        text = stringResource(DesignR.string.ok),
                        color = AskHumanTheme.colors.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            containerColor = AskHumanTheme.colors.surface,
        )
        return
    }

    if (tapped == null || viewablePictures.isEmpty()) return

    val galleryItems = viewablePictures.map { asset ->
        val file = viewableFiles[asset.assetId]
        val isPreview = previewFlags[asset.assetId] ?: false
        val thumbBytes = decodeThumbnailBytes(asset.thumb)
        val state = downloadStates[asset.assetId] ?: when {
            file != null && !isPreview -> OriginalDownloadState.NotNeeded
            file != null && isPreview -> OriginalDownloadState.Idle
            asset.preview -> OriginalDownloadState.Idle
            else -> OriginalDownloadState.NotNeeded
        }
        GalleryImageItem(
            id = asset.assetId,
            name = asset.name,
            previewModel = if (isPreview) file ?: thumbBytes else thumbBytes,
            originalModel = if (!isPreview) file else null,
            originalSizeBytes = asset.size.takeIf { it > 0L },
            downloadState = state,
        )
    }

    ImageGalleryDialog(
        images = galleryItems,
        startImageId = tapped.assetId,
        onDismiss = onDismiss,
        annotatable = false,
        marksByImageId = readonlyMarksByAssetId,
        onDownloadOriginal = { item ->
            val asset = viewablePictures.firstOrNull { it.assetId == item.id } ?: return@ImageGalleryDialog
            scope.launch {
                downloadStates[asset.assetId] = OriginalDownloadState.Downloading(0.05f)
                try {
                    val fullFile = backend.downloadForExport(macId, asset) { progress ->
                        downloadStates[asset.assetId] = OriginalDownloadState.Downloading(progress.toFloat())
                    }
                    viewableFiles[asset.assetId] = fullFile
                    previewFlags[asset.assetId] = false
                    downloadStates[asset.assetId] = OriginalDownloadState.NotNeeded
                    onHydratedFile(asset.assetId, fullFile)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (err: Exception) {
                    val msg = if (isPrunedImageError(err)) {
                        goneMessage
                    } else if (err is BackendException.MacOffline) {
                        macOfflineMsg
                    } else {
                        err.message?.takeIf { it.isNotBlank() } ?: unavailableFallback
                    }
                    downloadStates[asset.assetId] = OriginalDownloadState.Failed(msg)
                }
            }
        },
        onClearDownloadError = { item ->
            downloadStates[item.id] = OriginalDownloadState.Idle
        },
        onShare = { item ->
            val asset = viewablePictures.firstOrNull { it.assetId == item.id } ?: return@ImageGalleryDialog
            scope.launch {
                try {
                    val full = viewableFiles[asset.assetId]?.takeIf { previewFlags[asset.assetId] != true }
                        ?: backend.downloadForExport(macId, asset) { progress ->
                            downloadStates[asset.assetId] = OriginalDownloadState.Downloading(progress.toFloat())
                        }
                    viewableFiles[asset.assetId] = full
                    previewFlags[asset.assetId] = false
                    downloadStates[asset.assetId] = OriginalDownloadState.NotNeeded
                    exportHistoryFile(context, full, asset.name, asset.mime.ifBlank { "image/*" }, share = true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    downloadStates[asset.assetId] = OriginalDownloadState.Failed(shareFailed)
                    unavailableAlertTitle = asset.name
                    unavailableAlertMessage = if (isPrunedImageError(error)) goneMessage else shareFailed
                }
            }
        },
    )
}

internal fun isPrunedImageError(err: Throwable): Boolean {
    return when (err) {
        is BackendException.UnknownRequest -> true
        is BackendException.Unavailable -> {
            val r = err.reason.lowercase()
            r.contains("not_found") || r.contains("notfound") || r.contains("gone") ||
                r.contains("deleted") || r.contains("missing") || r.contains("unavailable")
        }
        is BackendException.Rejected -> {
            val r = err.reason.lowercase()
            r.contains("not_found") || r.contains("notfound") || r.contains("gone") || r.contains("missing")
        }
        else -> false
    }
}

internal fun historyExportName(name: String): String =
    name.substringAfterLast('/').substringAfterLast('\\')
        .replace(Regex("""[^\p{L}\p{N}._ -]"""), "_")
        .takeLast(60).trim('.', ' ').ifBlank { "attachment" }

internal suspend fun exportHistoryFile(context: Context, file: File, name: String, mimeType: String, share: Boolean) {
    val uri = withContext(Dispatchers.IO) {
        // A unique directory keeps an earlier read grant from exposing a later export of the same name.
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "history-").toFile()
        val copy = file.copyTo(File(directory, historyExportName(name)))
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
    }
    val intent = if (share) {
        Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(name, uri)
        }
    } else {
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType.ifBlank { "*/*" })
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val launch = if (share) Intent.createChooser(intent, name) else intent
    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
