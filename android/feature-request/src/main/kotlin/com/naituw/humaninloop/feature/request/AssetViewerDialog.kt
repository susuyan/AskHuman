package com.naituw.humaninloop.feature.request

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.naituw.humaninloop.android.ExternalFileOpener
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.FindBar
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.protocol.HtmlAnnotationEntry as ProtocolHtmlEntry
import com.naituw.humaninloop.protocol.PreviewLimits
import com.naituw.humaninloop.protocol.PreviewText
import com.naituw.humaninloop.protocol.TextAnnotationViewMode
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import com.naituw.humaninloop.webview.HtmlAnnotationEntry as WebHtmlEntry
import com.naituw.humaninloop.webview.HtmlPageLook
import com.naituw.humaninloop.webview.HtmlSandboxViewer
import com.naituw.humaninloop.webview.LineRange
import com.naituw.humaninloop.webview.PdfViewerComposable
import com.naituw.humaninloop.webview.PdfViewerController
import com.naituw.humaninloop.webview.SourceTextKind
import com.naituw.humaninloop.webview.SourceTextViewer
import com.naituw.humaninloop.webview.WebFindController
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WebNoteItem
import com.naituw.humaninloop.webview.WebNoteSelection
import com.naituw.humaninloop.webview.WideBlockItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen incoming non-image attachment viewer routing under `PreviewLimits`:
 * - HTML -> `HtmlSandboxViewer` (Preview/Source toggle + Element/Area/Text annotations)
 * - Markdown -> `WebMarkdownView` (Rendered/Source toggle + text/line annotations)
 * - PDF -> `PdfViewerComposable` (native `PdfRenderer` + Find)
 * - Code / Diff / Plain Text / Degraded large files -> `SourceTextViewer` (line-range annotations + Find)
 * - Too large or binary -> `ExternalFileOpener` (`FileProvider` content URI)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AssetViewerDialog(
    macId: String,
    asset: AssetRef,
    assetIndex: Int,
    backend: RemoteBackend,
    annotatable: Boolean,
    existingGroup: AttachmentAnnotationGroup?,
    onUpdateAnnotationGroup: (AttachmentAnnotationGroup) -> Unit,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onOpenLink: (url: String, target: WebLinkTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val viewerKind = remember(asset) { RequestComposerLogic.classifyAttachment(asset) }
    val target = remember(asset, assetIndex) {
        AttachmentAnnotationTarget.Attachment(
            index = assetIndex,
            assetId = asset.assetId,
            name = asset.name,
        )
    }

    var localFile by remember(asset.assetId) { mutableStateOf<File?>(null) }
    var loadedText by remember(asset.assetId) { mutableStateOf<String?>(null) }
    var previewTier by remember(asset.assetId) { mutableStateOf<PreviewLimits.Tier?>(null) }
    var downloadProgress by remember(asset.assetId) { mutableFloatStateOf(0f) }
    var errorMessage by remember(asset.assetId) { mutableStateOf<String?>(null) }
    var viewSourceMode by remember(asset.assetId) { mutableStateOf(false) }

    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCaseSensitive by remember { mutableStateOf(false) }
    val webFindController = remember { WebFindController() }
    val pdfController = remember { PdfViewerController() }
    val webFindState by webFindController.state.collectAsState()
    val pdfMatches by pdfController.searchMatches.collectAsState()
    val pdfActiveIdx by pdfController.activeMatchIndex.collectAsState()

    var pendingLineNote by remember { mutableStateOf<Pair<LineRange, String>?>(null) }
    var pendingMdNote by remember { mutableStateOf<WebNoteSelection?>(null) }
    var noteDraftText by remember { mutableStateOf("") }

    LaunchedEffect(asset.assetId) {
        errorMessage = null
        downloadProgress = 0f
        try {
            val file = backend.download(macId, asset) { p -> downloadProgress = p.toFloat() }
            localFile = file
            val limitsKind = RequestComposerLogic.previewLimitsKindFor(viewerKind)
            if (limitsKind != null) {
                val outcome = withContext(Dispatchers.IO) { PreviewText.load(file, limitsKind) }
                when (outcome) {
                    is PreviewText.Outcome.Text -> {
                        loadedText = outcome.text
                        previewTier = outcome.tier
                    }
                    PreviewText.Outcome.External -> {
                        previewTier = PreviewLimits.Tier.EXTERNAL
                    }
                }
            }
        } catch (t: Throwable) {
            errorMessage = t.message ?: context.getString(R.string.req_download_failed)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = asset.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.close))
                        }
                    },
                    actions = {
                        if (localFile != null && (loadedText != null || viewerKind == AttachmentViewerKind.PDF)) {
                            IconButton(onClick = { showFind = !showFind }) {
                                Icon(Icons.Rounded.Search, contentDescription = stringResource(DesignR.string.find))
                            }
                        }
                        localFile?.let { file ->
                            IconButton(onClick = { ExternalFileOpener.shareFile(context, file, asset.mime) }) {
                                Icon(Icons.Rounded.Share, contentDescription = stringResource(DesignR.string.share))
                            }
                            IconButton(
                                onClick = {
                                    ExternalFileOpener.openFileWithSystemViewer(context, file, asset.mime)
                                },
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = stringResource(DesignR.string.open))
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showFind) {
                    val isPdf = viewerKind == AttachmentViewerKind.PDF
                    val total = if (isPdf) pdfMatches.size else webFindState.totalMatches
                    val pos = if (isPdf) pdfActiveIdx?.plus(1) else webFindState.currentIndex?.plus(1)
                    FindBar(
                        query = findQuery,
                        onQueryChange = { q ->
                            findQuery = q
                            if (isPdf) {
                                scope.launch { pdfController.search(q, findCaseSensitive) }
                            } else {
                                webFindController.start(q, findCaseSensitive)
                            }
                        },
                        caseSensitive = findCaseSensitive,
                        onCaseSensitiveChange = { cs ->
                            findCaseSensitive = cs
                            if (isPdf) {
                                scope.launch { pdfController.search(findQuery, cs) }
                            } else {
                                webFindController.start(findQuery, cs)
                            }
                        },
                        total = total,
                        position = pos,
                        onPrevious = { if (isPdf) pdfController.previousMatch() else webFindController.previous() },
                        onNext = { if (isPdf) pdfController.nextMatch() else webFindController.next() },
                        onDismiss = {
                            showFind = false
                            findQuery = ""
                            if (isPdf) pdfController.clearSearch() else webFindController.stop()
                        },
                    )
                }

                val supportsModeToggle = (viewerKind == AttachmentViewerKind.HTML || viewerKind == AttachmentViewerKind.MARKDOWN) &&
                    previewTier == PreviewLimits.Tier.RICH
                if (supportsModeToggle) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        SingleChoiceSegmentedButtonRow {
                            val firstLabel = if (viewerKind == AttachmentViewerKind.HTML) {
                                stringResource(DesignR.string.preview)
                            } else {
                                stringResource(DesignR.string.asset_view_rendered)
                            }
                            val secondLabel = if (viewerKind == AttachmentViewerKind.HTML) {
                                stringResource(DesignR.string.source)
                            } else {
                                stringResource(DesignR.string.asset_view_source)
                            }
                            SegmentedButton(
                                selected = !viewSourceMode,
                                onClick = { viewSourceMode = false },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            ) { Text(firstLabel) }
                            SegmentedButton(
                                selected = viewSourceMode,
                                onClick = { viewSourceMode = true },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            ) { Text(secondLabel) }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        errorMessage != null -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(errorMessage!!, color = colors.danger, style = MaterialTheme.typography.bodyMedium)
                                Button(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) }
                            }
                        }
                        localFile == null -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator()
                                if (downloadProgress > 0f) {
                                    Text(
                                        text = "${(downloadProgress * 100).toInt()}%",
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote,
                                    )
                                }
                            }
                        }
                        viewerKind == AttachmentViewerKind.PDF -> {
                            PdfViewerComposable(
                                file = localFile!!,
                                controller = pdfController,
                                onFallbackExternal = { f -> ExternalFileOpener.openFileWithSystemViewer(context, f, asset.mime) },
                            )
                        }
                        viewerKind == AttachmentViewerKind.EXTERNAL || previewTier == PreviewLimits.Tier.EXTERNAL -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "${asset.name} (${formatByteSize(asset.size)})",
                                    color = colors.heading,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Button(
                                    onClick = {
                                        ExternalFileOpener.openFileWithSystemViewer(context, localFile!!, asset.mime)
                                    },
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(stringResource(DesignR.string.open))
                                }
                            }
                        }
                        viewerKind == AttachmentViewerKind.HTML && previewTier == PreviewLimits.Tier.RICH && !viewSourceMode -> {
                            val htmlGroup = existingGroup as? AttachmentAnnotationGroup.Html
                            val webEntries: List<WebHtmlEntry> = remember(htmlGroup) {
                                htmlGroup?.entries?.map { it.toWebHtmlEntry(htmlGroup.viewport) }.orEmpty()
                            }
                            HtmlSandboxViewer(
                                source = loadedText.orEmpty(),
                                look = HtmlPageLook.Paper,
                                darkTheme = colors.isDark,
                                allowsAnnotations = annotatable,
                                entries = webEntries,
                                canAddAnnotation = webEntries.size < MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET,
                                findController = webFindController,
                                onAddAnnotation = { payload, viewport, note ->
                                    val cur = (existingGroup as? AttachmentAnnotationGroup.Html)?.entries.orEmpty()
                                    val nextNum = (cur.maxOfOrNull { it.number } ?: 0) + 1
                                    val entry = ProtocolHtmlEntry(
                                        number = nextNum,
                                        payload = payload.toProtocolHtmlKind(),
                                        note = note?.trim()?.takeIf { it.isNotEmpty() },
                                    )
                                    onUpdateAnnotationGroup(
                                        AttachmentAnnotationGroup.Html(
                                            target = target,
                                            viewport = viewport?.toProtocolViewport() ?: htmlGroup?.viewport,
                                            entries = cur + entry,
                                        ),
                                    )
                                },
                                onUpdateAnnotationNote = { number, note ->
                                    val cur = (existingGroup as? AttachmentAnnotationGroup.Html)?.entries.orEmpty()
                                    val updated = cur.map {
                                        if (it.number == number) it.copy(note = note?.trim()?.takeIf { s -> s.isNotEmpty() }) else it
                                    }
                                    onUpdateAnnotationGroup(
                                        AttachmentAnnotationGroup.Html(
                                            target = target,
                                            viewport = htmlGroup?.viewport,
                                            entries = updated,
                                        ),
                                    )
                                },
                                onDeleteAnnotation = { number ->
                                    val cur = (existingGroup as? AttachmentAnnotationGroup.Html)?.entries.orEmpty()
                                    val updated = cur.filterNot { it.number == number }
                                        .mapIndexed { idx, entry -> entry.copy(number = idx + 1) }
                                    onUpdateAnnotationGroup(
                                        AttachmentAnnotationGroup.Html(
                                            target = target,
                                            viewport = htmlGroup?.viewport,
                                            entries = updated,
                                        ),
                                    )
                                },
                                onLinkClick = onOpenLink,
                            )
                        }
                        viewerKind == AttachmentViewerKind.MARKDOWN && previewTier == PreviewLimits.Tier.RICH && !viewSourceMode -> {
                            val textGroup = existingGroup as? AttachmentAnnotationGroup.Text
                            val mdNotes = remember(textGroup) {
                                textGroup?.entries?.mapIndexedNotNull { idx, e ->
                                    val s = e.start ?: return@mapIndexedNotNull null
                                    val end = e.end ?: return@mapIndexedNotNull null
                                    WebNoteItem(id = idx + 1, start = s, end = end, quote = e.quote)
                                }.orEmpty()
                            }
                            val controller = remember { WebMarkdownController(findController = webFindController) }
                            Box(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                WebMarkdownView(
                                    text = loadedText.orEmpty(),
                                    darkTheme = colors.isDark,
                                    annotatable = annotatable,
                                    maxAnnotations = MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET,
                                    isAttachmentDocument = true,
                                    notes = mdNotes,
                                    controller = controller,
                                    callbacks = WebMarkdownCallbacks(
                                        onLinkClick = onOpenLink,
                                        onOpenWideBlock = onOpenWideBlock,
                                        onAddAnnotation = { sel ->
                                            pendingMdNote = sel
                                            noteDraftText = ""
                                        },
                                    ),
                                )
                            }
                        }
                        else -> {
                            val degraded = (viewerKind == AttachmentViewerKind.MARKDOWN ||
                                viewerKind == AttachmentViewerKind.DIFF ||
                                viewerKind == AttachmentViewerKind.HTML) &&
                                previewTier == PreviewLimits.Tier.SOURCE
                            val textGroup = existingGroup as? AttachmentAnnotationGroup.Text
                            val annotatedRanges = remember(textGroup) {
                                textGroup?.entries?.mapNotNull { entry ->
                                    val start = entry.lineStart ?: return@mapNotNull null
                                    LineRange(start = start, end = (entry.lineEnd ?: start).coerceAtLeast(start))
                                }.orEmpty()
                            }
                            SourceTextViewer(
                                text = loadedText.orEmpty(),
                                kind = when (viewerKind) {
                                    AttachmentViewerKind.DIFF -> SourceTextKind.Diff
                                    AttachmentViewerKind.CODE_OR_TEXT, AttachmentViewerKind.HTML, AttachmentViewerKind.MARKDOWN ->
                                        SourceTextKind.Code
                                    else -> SourceTextKind.Plain
                                },
                                language = asset.name.substringAfterLast('.', "").takeIf { it.isNotBlank() },
                                darkTheme = colors.isDark,
                                annotatedRanges = annotatedRanges,
                                degradationNotice = if (degraded) {
                                    stringResource(DesignR.string.too_large_to_render_the_complete_source_is_shown)
                                } else null,
                                findController = webFindController,
                                onSelectLineRange = if (annotatable) {
                                    { range, snippet ->
                                        pendingLineNote = range to snippet
                                        noteDraftText = ""
                                    }
                                } else null,
                            )
                        }
                    }
                }
            }
        }
    }

    // Inline modal for creating a line-range or Markdown attachment text annotation
    val activeLineNote = pendingLineNote
    val activeMdNote = pendingMdNote
    if (activeLineNote != null || activeMdNote != null) {
        val quote = activeLineNote?.second ?: activeMdNote?.quote.orEmpty()
        val lineRange = activeLineNote?.first
        AlertDialog(
            onDismissRequest = {
                pendingLineNote = null
                pendingMdNote = null
            },
            title = {
                Text(
                    text = if (lineRange != null) {
                        "${stringResource(DesignR.string.add_annotation)} (${lineRange.formatLabel()})"
                    } else {
                        stringResource(DesignR.string.add_annotation)
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = quote.take(280),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    OutlinedTextField(
                        value = noteDraftText,
                        onValueChange = { if (it.length <= MAX_NOTE_CHARS) noteDraftText = it },
                        placeholder = { Text(stringResource(DesignR.string.add_a_note_optional)) },
                        minLines = 2,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = noteDraftText.trim().isNotEmpty(),
                    onClick = {
                        val cur = (existingGroup as? AttachmentAnnotationGroup.Text)?.entries.orEmpty()
                        val entry = if (lineRange != null) {
                            TextAttachmentEntry(
                                quote = quote.take(MAX_NOTE_CHARS),
                                note = noteDraftText.trim(),
                                viewMode = TextAnnotationViewMode.RAW,
                                lineStart = lineRange.start,
                                lineEnd = lineRange.end,
                            )
                        } else {
                            val sel = activeMdNote!!
                            TextAttachmentEntry(
                                quote = sel.quote.take(MAX_NOTE_CHARS),
                                note = noteDraftText.trim(),
                                viewMode = TextAnnotationViewMode.RENDERED,
                                heading = sel.nearestHeading,
                                start = sel.start,
                                end = sel.end,
                            )
                        }
                        onUpdateAnnotationGroup(
                            AttachmentAnnotationGroup.Text(target = target, entries = cur + entry),
                        )
                        pendingLineNote = null
                        pendingMdNote = null
                    },
                ) {
                    Text(stringResource(DesignR.string.save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingLineNote = null
                        pendingMdNote = null
                    },
                ) {
                    Text(stringResource(DesignR.string.cancel))
                }
            },
        )
    }
}
