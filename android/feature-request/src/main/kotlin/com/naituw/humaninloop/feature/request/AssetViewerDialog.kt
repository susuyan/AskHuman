package com.naituw.humaninloop.feature.request

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.naituw.humaninloop.protocol.InlineRef
import com.naituw.humaninloop.protocol.PreviewLimits
import com.naituw.humaninloop.protocol.PreviewText
import com.naituw.humaninloop.protocol.TextAnnotationViewMode
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import com.naituw.humaninloop.protocol.thumbnailBase64
import com.naituw.humaninloop.webview.HtmlAnnotationEntry as WebHtmlEntry
import com.naituw.humaninloop.webview.HtmlPageLook
import com.naituw.humaninloop.webview.HtmlSandboxViewer
import com.naituw.humaninloop.webview.LineRange
import com.naituw.humaninloop.webview.PdfViewerComposable
import com.naituw.humaninloop.webview.PdfViewerController
import com.naituw.humaninloop.webview.SourceNote
import com.naituw.humaninloop.webview.SourceSelection
import com.naituw.humaninloop.webview.SourceTextKind
import com.naituw.humaninloop.webview.SourceTextViewer
import com.naituw.humaninloop.webview.WebFindController
import com.naituw.humaninloop.webview.WebInlineFilesConfig
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WebNoteItem
import com.naituw.humaninloop.webview.WebNoteSelection
import com.naituw.humaninloop.webview.WideBlockItem
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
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
    assetIndex: Int?,
    backend: RemoteBackend,
    annotatable: Boolean,
    allowsHtml: Boolean,
    remainingAnnotations: Int,
    onOpenLinkedFile: (AssetRef) -> Unit,
    groups: Map<String, AttachmentAnnotationGroup>,
    inlineFiles: WebInlineFilesConfig,
    onUpdateAnnotationGroup: (AttachmentAnnotationGroup) -> Unit,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onOpenLink: (url: String, target: WebLinkTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = AskHumanTheme.colors
    val viewerKind = remember(asset) { RequestComposerLogic.classifyAttachment(asset) }
    val target = remember(asset, assetIndex) {
        AttachmentAnnotationTarget.Attachment(
            index = assetIndex,
            assetId = asset.assetId,
            name = asset.name,
        )
    }

    val canAdd = annotatable && remainingAnnotations > 0
    val htmlGroup = groups["html:${target.stableKey}"] as? AttachmentAnnotationGroup.Html
    val textGroup = groups["text:${target.stableKey}"] as? AttachmentAnnotationGroup.Text
    var editIndex by remember(asset.assetId) { mutableStateOf<Int?>(null) }
    var attempt by remember(asset.assetId) { mutableStateOf(0) }
    var retryShare by remember(asset.assetId) { mutableStateOf<Boolean?>(null) }

    fun launchFile(file: File, share: Boolean) {
        val launched = if (share) ExternalFileOpener.shareFile(context, file, asset.mime, context.getString(DesignR.string.share))
        else ExternalFileOpener.openFileWithSystemViewer(context, file, asset.mime)
        retryShare = if (launched) null else share
    }

    var localFile by remember(asset.assetId) { mutableStateOf<File?>(null) }
    var loadedText by remember(asset.assetId) { mutableStateOf<String?>(null) }
    var previewTier by remember(asset.assetId) { mutableStateOf<PreviewLimits.Tier?>(null) }
    var downloadProgress by remember(asset.assetId) { mutableFloatStateOf(0f) }
    var errorMessage by remember(asset.assetId) { mutableStateOf<String?>(null) }
    var viewSourceMode by remember(asset.assetId) { mutableStateOf(false) }
    var wrapSource by remember(asset.assetId) { mutableStateOf(true) }

    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCaseSensitive by remember { mutableStateOf(false) }
    val webFindController = remember { WebFindController() }
    val pdfController = remember { PdfViewerController() }
    val webFindState by webFindController.state.collectAsState()
    val pdfMatches by pdfController.searchMatches.collectAsState()
    val pdfActiveIdx by pdfController.activeMatchIndex.collectAsState()
    val isPdf = viewerKind == AttachmentViewerKind.PDF

    fun closeFind() {
        showFind = false
        findQuery = ""
        if (isPdf) pdfController.clearSearch() else webFindController.stop()
    }

    val linkScope = rememberCoroutineScope()
    var openingLink by remember { mutableStateOf(false) }
    var linkFailure by remember { mutableStateOf<Pair<String, String>?>(null) }
    fun openDocumentLink(refKey: String) {
        if (openingLink) return
        linkFailure = null
        openingLink = true
        linkScope.launch {
            try {
                val linked = backend.attachmentLink(macId, asset.assetId, refKey, image = false)
                onOpenLinkedFile(linked)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                linkFailure = refKey to (error.localizedMessage ?: context.getString(R.string.req_file_failed))
            } finally {
                openingLink = false
            }
        }
    }

    var pendingLineNote by remember { mutableStateOf<Pair<LineRange, String>?>(null) }
    var pendingSourceNote by remember { mutableStateOf<SourceSelection?>(null) }
    var pendingMdNote by remember { mutableStateOf<WebNoteSelection?>(null) }
    var noteDraftText by remember { mutableStateOf("") }

    LaunchedEffect(asset.assetId, attempt) {
        localFile = null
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Exception) {
            errorMessage = t.message ?: context.getString(R.string.req_download_failed)
        }
    }

    Dialog(
        onDismissRequest = { if (showFind) closeFind() else onDismiss() },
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
                        if (openingLink) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        if (localFile != null && (loadedText != null || isPdf && pdfController.supportsPdfSearch)) {
                            IconButton(onClick = { if (showFind) closeFind() else showFind = true }) {
                                Icon(Icons.Rounded.Search, contentDescription = stringResource(DesignR.string.find))
                            }
                        }
                        localFile?.let { file ->
                            IconButton(onClick = { launchFile(file, true) }) {
                                Icon(Icons.Rounded.Share, contentDescription = stringResource(DesignR.string.share))
                            }
                            IconButton(
                                onClick = {
                                    launchFile(file, false)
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
                    LaunchedEffect(findQuery, findCaseSensitive) {
                        if (isPdf) pdfController.search(findQuery, findCaseSensitive)
                        else webFindController.start(findQuery, findCaseSensitive)
                    }
                    val total = if (isPdf) pdfMatches.size else webFindState.totalMatches
                    val pos = if (isPdf) pdfActiveIdx?.plus(1) else webFindState.currentIndex?.plus(1)
                    FindBar(
                        query = findQuery,
                        onQueryChange = { findQuery = it },
                        caseSensitive = findCaseSensitive,
                        onCaseSensitiveChange = { findCaseSensitive = it },
                        total = total,
                        position = pos,
                        onPrevious = { if (isPdf) pdfController.previousMatch() else webFindController.previous() },
                        onNext = { if (isPdf) pdfController.nextMatch() else webFindController.next() },
                        onDismiss = ::closeFind,
                    )
                }

                val supportsModeToggle = (viewerKind == AttachmentViewerKind.HTML || viewerKind == AttachmentViewerKind.MARKDOWN) &&
                    previewTier == PreviewLimits.Tier.RICH
                val showingRawSource = localFile != null && loadedText != null && !isPdf &&
                    (!supportsModeToggle || viewSourceMode)
                if (supportsModeToggle || showingRawSource) {
                    androidx.compose.foundation.layout.Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (supportsModeToggle) {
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
                        if (showingRawSource) {
                            FilterChip(
                                selected = wrapSource,
                                onClick = { wrapSource = !wrapSource },
                                label = { Text(stringResource(DesignR.string.wrap)) },
                            )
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
                                Button(onClick = { attempt++ }) { Text(stringResource(DesignR.string.try_again)) }
                                TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.close)) }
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
                                onFallbackExternal = { f -> launchFile(f, false) },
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
                                        launchFile(localFile!!, false)
                                    },
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text(stringResource(DesignR.string.open))
                                }
                            }
                        }
                        viewerKind == AttachmentViewerKind.HTML && previewTier == PreviewLimits.Tier.RICH && !viewSourceMode -> {
                            val webEntries: List<WebHtmlEntry> = remember(htmlGroup) {
                                htmlGroup?.entries?.map { it.toWebHtmlEntry(htmlGroup.viewport) }.orEmpty()
                            }
                            HtmlSandboxViewer(
                                source = loadedText.orEmpty(),
                                look = HtmlPageLook.Paper,
                                darkTheme = colors.isDark,
                                allowsAnnotations = annotatable && allowsHtml,
                                entries = webEntries,
                                canAddAnnotation = canAdd && allowsHtml,
                                findController = webFindController,
                                onAddAnnotation = { payload, viewport, note ->
                                    if (!canAdd || !allowsHtml) return@HtmlSandboxViewer
                                    val cur = htmlGroup?.entries.orEmpty()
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
                                    val cur = htmlGroup?.entries.orEmpty()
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
                                    val cur = htmlGroup?.entries.orEmpty()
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
                            val mdNotes = remember(textGroup) {
                                textGroup?.entries?.mapIndexedNotNull { idx, e ->
                                    val s = e.start ?: return@mapIndexedNotNull null
                                    val end = e.end ?: return@mapIndexedNotNull null
                                    WebNoteItem(id = idx + 1, start = s, end = end, quote = e.quote)
                                }.orEmpty()
                            }
                            val controller = remember { WebMarkdownController(findController = webFindController) }
                            val scroll = rememberScrollState()
                            val viewport = remember { DocumentViewport() }
                            val density = LocalDensity.current.density
                            val scope = rememberCoroutineScope()
                            val resolvedImages = remember(asset.assetId) { ConcurrentHashMap<String, AssetRef>() }
                            val links = inlineFiles.copy(
                                attachmentLinks = true,
                                projectFileLinks = asset.projectFileLinks,
                                onOpenInlineAsset = { click ->
                                    // Document links have no refKey in render.js. Resolve them relative to this asset.
                                    val refKey = documentLinkKey(click.href, asset.projectFileLinks)
                                    if (refKey != null) openDocumentLink(refKey)
                                    else inlineFiles.onOpenInlineAsset?.invoke(click)
                                },
                                onImageViewportChanged = viewport::update,
                                loadDocumentThumbnail = { href ->
                                    val resolved = inlineFiles.loadDocumentThumbnail?.invoke(href)
                                    val ref = InlineRef.normalize(href)
                                    val supportsImages = backend.state.value.macs.any { it.id == macId && it.caps.attachmentImages }
                                    if (resolved != null || !asset.projectFileLinks || !supportsImages || ref == null) {
                                        resolved
                                    } else {
                                        val image = resolvedImages[ref.refKey] ?: backend.attachmentLink(
                                            macId, asset.assetId, ref.refKey, image = true,
                                        ).also { resolvedImages[ref.refKey] = it }
                                        image.thumbnailBase64()
                                    }
                                },
                            )
                            Box(modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                WebMarkdownView(
                                    text = loadedText.orEmpty(),
                                    darkTheme = colors.isDark,
                                    annotatable = annotatable,
                                    maxAnnotations = mdNotes.size + remainingAnnotations,
                                    isAttachmentDocument = true,
                                    inlineFiles = links,
                                    notes = mdNotes,
                                    controller = controller,
                                    callbacks = WebMarkdownCallbacks(
                                        onLinkClick = onOpenLink,
                                        onOpenWideBlock = onOpenWideBlock,
                                        onRevealRect = { top, bottom ->
                                            viewport.scrollDelta(top, bottom, density)?.let { delta ->
                                                scope.launch { scroll.animateScrollBy(delta) }
                                            }
                                        },
                                        onEditAnnotation = { id -> editIndex = id - 1 },
                                        onNotesRelocated = { positions ->
                                            if (annotatable && textGroup != null) {
                                                val offsets = positions.filter { it.located }.associateBy { it.id }
                                                val updated = textGroup.entries.mapIndexed { index, entry ->
                                                    offsets[index + 1]?.let { entry.copy(start = it.start, end = it.end) } ?: entry
                                                }
                                                if (textGroup.entries != updated) onUpdateAnnotationGroup(textGroup.copy(entries = updated))
                                            }
                                        },
                                        onAddAnnotation = { sel ->
                                            if (canAdd) {
                                                pendingMdNote = sel
                                                noteDraftText = ""
                                            }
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
                            val rawText = loadedText.orEmpty()
                            val sourceNotes = remember(rawText, textGroup) {
                                SourceNote.fromEntries(rawText, textGroup?.entries.orEmpty())
                            }
                            SourceTextViewer(
                                text = rawText,
                                filename = asset.name,
                                kind = when (viewerKind) {
                                    AttachmentViewerKind.DIFF -> SourceTextKind.Diff
                                    AttachmentViewerKind.CODE_OR_TEXT, AttachmentViewerKind.HTML, AttachmentViewerKind.MARKDOWN ->
                                        SourceTextKind.Code
                                    else -> SourceTextKind.Plain
                                },
                                language = when (viewerKind) {
                                    AttachmentViewerKind.DIFF -> "diff"
                                    AttachmentViewerKind.MARKDOWN -> "markdown"
                                    AttachmentViewerKind.HTML -> "html"
                                    else -> null
                                },
                                wrap = wrapSource,
                                darkTheme = colors.isDark,
                                notes = sourceNotes,
                                pendingSelection = pendingSourceNote,
                                annotationCount = (20 - remainingAnnotations).coerceAtLeast(0),
                                degradationNotice = if (degraded) {
                                    stringResource(DesignR.string.too_large_to_render_the_complete_source_is_shown)
                                } else null,
                                findController = webFindController,
                                onSelectSource = if (annotatable) {
                                    { sel ->
                                        if (canAdd) {
                                            pendingSourceNote = sel
                                            noteDraftText = ""
                                        }
                                    }
                                } else null,
                                onTapNote = { id -> editIndex = id - 1 },
                            )
                        }
                    }
                }
            }
        }
    }

    linkFailure?.let { (refKey, message) ->
        AlertDialog(
            onDismissRequest = { linkFailure = null },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { openDocumentLink(refKey) }) { Text(stringResource(DesignR.string.try_again)) }
            },
            dismissButton = {
                TextButton(onClick = { linkFailure = null }) { Text(stringResource(DesignR.string.close)) }
            },
        )
    }
    retryShare?.let { share ->
        AlertDialog(
            onDismissRequest = { retryShare = null },
            text = { Text(stringResource(R.string.req_file_failed)) },
            confirmButton = {
                TextButton(onClick = { localFile?.let { launchFile(it, share) } }) {
                    Text(stringResource(DesignR.string.try_again))
                }
            },
            dismissButton = {
                TextButton(onClick = { retryShare = null }) { Text(stringResource(DesignR.string.close)) }
            },
        )
    }

    editIndex?.let { index ->
        val entry = textGroup?.entries?.getOrNull(index)
        if (entry != null) {
            AnnotationEditorDialog(
                quote = entry.quote,
                initialNote = entry.note,
                isEditing = true,
                onSave = {
                    onUpdateAnnotationGroup(textGroup.withNote(index, it))
                    editIndex = null
                },
                onDelete = {
                    onUpdateAnnotationGroup(textGroup.withNote(index, null))
                    editIndex = null
                },
                onDismiss = { editIndex = null },
            )
        }
    }

    // Inline modal for creating a source, line-range, or Markdown attachment text annotation
    val activeSourceNote = pendingSourceNote
    val activeLineNote = pendingLineNote
    val activeMdNote = pendingMdNote
    if (activeSourceNote != null || activeLineNote != null || activeMdNote != null) {
        val quote = activeSourceNote?.quote ?: activeLineNote?.second ?: activeMdNote?.quote.orEmpty()
        val lineRange = activeSourceNote?.let { LineRange(it.lineStart, it.lineEnd) } ?: activeLineNote?.first
        AlertDialog(
            onDismissRequest = {
                pendingSourceNote = null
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
                    enabled = canAdd && noteDraftText.isNotBlank(),
                    onClick = {
                        if (!canAdd) return@TextButton
                        val cur = textGroup?.entries.orEmpty()
                        val entry = when {
                            activeSourceNote != null -> TextAttachmentEntry(
                                quote = activeSourceNote.quote.take(MAX_NOTE_CHARS),
                                note = noteDraftText.trim(),
                                viewMode = TextAnnotationViewMode.RAW,
                                lineStart = activeSourceNote.lineStart,
                                lineEnd = activeSourceNote.lineEnd,
                                start = activeSourceNote.start,
                                end = activeSourceNote.end,
                            )
                            lineRange != null -> TextAttachmentEntry(
                                quote = quote.take(MAX_NOTE_CHARS),
                                note = noteDraftText.trim(),
                                viewMode = TextAnnotationViewMode.RAW,
                                lineStart = lineRange.start,
                                lineEnd = lineRange.end,
                            )
                            else -> {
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
                        }
                        onUpdateAnnotationGroup(
                            AttachmentAnnotationGroup.Text(target = target, entries = cur + entry),
                        )
                        pendingSourceNote = null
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
                        pendingSourceNote = null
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
