package com.naituw.humaninloop.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Html
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.design.FindBar
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.design.markdown.NativeMarkdownFindState
import com.naituw.humaninloop.design.markdown.NativeMarkdownBlocks
import com.naituw.humaninloop.design.markdown.countNativeMarkdownMatches
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.markdown.MarkdownNotes
import com.naituw.humaninloop.markdown.MarkdownParser
import com.naituw.humaninloop.markdown.NoteAnchor
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.HtmlAnnotationEntry
import com.naituw.humaninloop.protocol.HtmlAnnotationKind
import com.naituw.humaninloop.protocol.InlineAssetRef
import com.naituw.humaninloop.protocol.InlineAssetStatus
import com.naituw.humaninloop.protocol.InlineRef
import com.naituw.humaninloop.protocol.SessionAttachmentAnnotation
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionTitle
import com.naituw.humaninloop.protocol.decodeThumbnailBytes
import com.naituw.humaninloop.protocol.thumbnailBase64
import com.naituw.humaninloop.webview.InlineAssetWebEntry
import com.naituw.humaninloop.webview.tintedCardSurfaceCss
import com.naituw.humaninloop.webview.WebInlineFilesConfig
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WebNoteItem
import com.naituw.humaninloop.webview.WideBlockContent
import com.naituw.humaninloop.webview.WideBlockItem
import com.naituw.humaninloop.webview.WideBlockViewerDialog
import java.io.File
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.feature.history.R as HistoryR
import com.naituw.humaninloop.webview.LineRange as WebLineRange

/**
 * Full read-only replay of a historical [HistoryEntry]:
 * - Header card with session title, mark, origin, model/Max info, outcome summary, timestamps,
 *   and quick access to [HistorySessionInfoSheet] & [SessionHistorySheet].
 * - Prompt rendered via [WebMarkdownView] with unified [FindBar], inline assets, todo refs,
 *   read-only annotation badges, and [WideBlockViewerDialog] expansion.
 * - [HistoryPictures] hydration with iOS-matching `"No longer on the Mac"` placeholders/alerts.
 * - Submitted user answers / chosen options / confirmation choice & input.
 * - Read-only attachment viewers (`ImageGalleryDialog`, `HtmlSandboxViewer`, `PdfViewerComposable`,
 *   `SourceTextViewer`).
 */
@Composable
fun HistoryDetailScreen(
    entry: HistoryEntry,
    store: AppStore,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenAgent: (macId: String, agentKey: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
) {
    val snapshot by store.snapshot.collectAsState()
    HistoryDetailScreen(
        entry = entry,
        snapshot = snapshot,
        backend = store.backend,
        store = store,
        modifier = modifier,
        onBack = onBack,
        onOpenTodoRef = onOpenTodoRef,
        onOpenAgent = onOpenAgent,
        onOpenLink = onOpenLink,
    )
}

/**
 * Overload accepting an immutable [AppUiSnapshot] and [RemoteBackend] directly for decoupled
 * navigation hosts, previews, and tests.
 */
@Composable
fun HistoryDetailScreen(
    entry: HistoryEntry,
    snapshot: AppUiSnapshot,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    store: AppStore? = null,
    onBack: (() -> Unit)? = null,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenAgent: (macId: String, agentKey: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
) {
    val colors = AskHumanTheme.colors
    val scrollState = androidx.compose.runtime.key(entry.id) { rememberScrollState() }
    val isScrolled = rememberIsHeaderScrolled(scrollState)

    // Hydrated Mac-side exchange (pictures, full Q&A selections, attachment annotations, inline assets).
    var exchange by remember(entry.id) { mutableStateOf<SessionExchange?>(null) }
    var hydrationFailed by remember(entry.id) { mutableStateOf(false) }
    val hydratedPictures = remember(entry.id) { mutableStateMapOf<String, File>() }
    val prunedPictureIds = remember(entry.id) { mutableStateMapOf<String, Boolean>() }

    // Viewer & sheet states.
    var tappedPicture by remember(entry.id) { mutableStateOf<AssetRef?>(null) }
    var viewingAttachment by remember(entry.id) { mutableStateOf<Pair<AssetRef, WebLineRange?>?>(null) }
    var wideBlockItem by remember(entry.id) { mutableStateOf<WideBlockItem?>(null) }
    var showSessionInfo by remember(entry.id) { mutableStateOf(false) }
    var showSessionHistory by remember(entry.id) { mutableStateOf(false) }
    var inspectedNotePopup by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Unified Find-in-Page state (WebMarkdownView + native Compose text).
    val markdownController = remember(entry.id) { WebMarkdownController() }
    val webFindState by markdownController.findController.state.collectAsState()
    var findState by remember(entry.id) { mutableStateOf(HistoryFindState()) }
    var findFocusKey by remember(entry.id) { mutableIntStateOf(0) }

    // Hydrate full exchange from the Mac when opening the detail page.
    LaunchedEffect(entry.id) {
        try {
            exchange = backend.sessionExchange(entry.macId, entry.request.id)
        } catch (error: BackendException) {
            hydrationFailed = true
        }
    }

    val rawPictures = remember(exchange, entry.request) {
        HistoryPictures.resolve(exchange, entry.request)
    }
    val pictures = remember(rawPictures, prunedPictureIds.toMap()) {
        if (prunedPictureIds.isEmpty()) {
            rawPictures
        } else {
            HistoryPictures(
                message = rawPictures.message.map { pic ->
                    if (prunedPictureIds[pic.assetId] == true) pic.copy(gone = true) else pic
                },
                replies = rawPictures.replies.map { list ->
                    list.map { pic ->
                        if (prunedPictureIds[pic.assetId] == true) pic.copy(gone = true) else pic
                    }
                },
            )
        }
    }

    // Eagerly hydrate cached or Mac-fetched picture attachments; mark pruned files as gone.
    LaunchedEffect(entry.id, rawPictures) {
        for (pic in rawPictures.viewable) {
            if (hydratedPictures.containsKey(pic.assetId) || prunedPictureIds[pic.assetId] == true) continue
            try {
                val loaded = backend.downloadForViewing(entry.macId, pic)
                hydratedPictures[pic.assetId] = loaded.file
            } catch (err: BackendException) {
                if (isPrunedImageError(err)) prunedPictureIds[pic.assetId] = true else hydrationFailed = true
            }
        }
    }
    val readonlyImageMarks = remember(exchange?.attachmentAnnotations) {
        HistoryListLogic.readonlyWebImageMarksByAssetId(exchange?.attachmentAnnotations.orEmpty())
    }
    val readonlyHtmlByBlock = remember(exchange?.attachmentAnnotations) {
        HistoryListLogic.readonlyWebHtmlEntriesByBlockIndex(exchange?.attachmentAnnotations.orEmpty())
    }
    val htmlAnnotationCounts = remember(readonlyHtmlByBlock) {
        readonlyHtmlByBlock.entries.associate { (idx, list) -> idx.toString() to list.size }
    }

    val effectiveInlineAssets: List<InlineAssetRef> = remember(exchange?.inlineAssets, entry.request.inlineAssets) {
        exchange?.inlineAssets?.takeIf { it.isNotEmpty() } ?: entry.request.inlineAssets
    }
    val effectiveTodoRefs: Map<String, String> = remember(exchange?.refs, entry.request.refs) {
        val refs = exchange?.refs?.takeIf { it.isNotEmpty() } ?: entry.request.refs
        refs.associate { it.id to it.state }
    }

    val readonlyMessageTextNotes = remember(entry) { entry.promptNotes() }
    val webNotes = remember(readonlyMessageTextNotes) { readonlyMessageTextNotes.map { it.first } }

    // Count all native text regions for unified FindBar totals.
    val nativeFindCount = remember(entry, exchange, findState.query, findState.caseSensitive) {
        if (findState.query.isEmpty()) 0
        else countAllDetailNativeMatches(entry, exchange, findState.query, findState.caseSensitive)
    }

    // Keep WebFindController synchronized with FindBar query & active index.
    LaunchedEffect(findState.isOpen, findState.query, findState.caseSensitive) {
        if (!findState.isOpen || findState.query.isEmpty()) {
            markdownController.findController.stop()
        } else {
            markdownController.findController.start(findState.query, findState.caseSensitive)
        }
    }
    LaunchedEffect(webFindState.totalMatches, nativeFindCount) {
        findState = findState.withCounts(
            webCount = webFindState.totalMatches,
            nativeCount = nativeFindCount,
        )
    }
    LaunchedEffect(findState.activeWebIndex, findState.isOpen, webFindState.totalMatches) {
        if (findState.isOpen && findState.query.isNotEmpty() && webFindState.totalMatches > 0) {
            markdownController.findController.select(findState.activeWebIndex, navigate = true)
        }
    }

    val handleLink: (String, WebLinkTarget) -> Unit = remember(entry.macId, onOpenTodoRef, onOpenLink) {
        { url, target ->
            when (target) {
                is WebLinkTarget.Todo -> onOpenTodoRef(entry.macId, target.todoId)
                WebLinkTarget.Ignored -> Unit
                is WebLinkTarget.System,
                is WebLinkTarget.ExternalBrowser,
                is WebLinkTarget.ExternalApp,
                -> onOpenLink(url)
            }
        }
    }

    val inlineFilesConfig = remember(effectiveInlineAssets, entry.id, pictures) {
        historyInlineFiles(effectiveInlineAssets, pictures, hydratedPictures) { asset, lines ->
            if (asset.isImage) tappedPicture = asset else viewingAttachment = asset to lines
        }
    }

    val markDisplay = remember(snapshot.engine.marks, entry.macId, entry.request.agentKey) {
        snapshot.engine.marks.mark(entry.macId, entry.request.agentKey)?.let {
            SessionMarkDisplay(glyph = it.glyph, color = it.color, label = it.label)
        }
    }
    val macDeviceIcon = remember(snapshot.engine.macs, entry.macId) {
        snapshot.engine.macs.firstOrNull { it.id == entry.macId }?.effectiveIcon
    }
    val canBrowseSessionHistory = !entry.request.agentKey.isNullOrBlank()
    val sessionTitle = remember(entry.request.sessionTitle) { SessionTitle.clean(entry.request.sessionTitle) }
    val headerSubtitle = remember(entry, sessionTitle) {
        if (sessionTitle != null) {
            listOf(entry.request.agent.label, entry.request.project.name)
                .filter { it.isNotBlank() }
                .joinToString(" \u00b7 ")
        } else {
            listOf(entry.request.project.name, entry.macName)
                .filter { it.isNotBlank() }
                .joinToString(" \u00b7 ")
        }.takeIf { it.isNotBlank() }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            Column {
                AHDetailTopHeader(
                    title = sessionTitle ?: entry.request.agent.label,
                    subtitle = headerSubtitle,
                    isScrolled = isScrolled,
                    onBack = onBack,
                    backContentDescription = stringResource(HistoryR.string.history_back),
                    onTitleClick = { showSessionInfo = true },
                    actions = {
                        AHGlassIconButton(
                            icon = Icons.Rounded.Search,
                            contentDescription = stringResource(DesignR.string.find),
                            active = findState.isOpen,
                            onClick = {
                                if (findState.isOpen) {
                                    findState = HistoryFindState()
                                    markdownController.findController.stop()
                                } else {
                                    findState = findState.copy(isOpen = true)
                                    findFocusKey += 1
                                }
                            },
                            modifier = Modifier.semantics { testTag = "history-find-button" },
                        )
                        AHGlassIconButton(
                            icon = Icons.Rounded.Info,
                            contentDescription = stringResource(DesignR.string.session_info),
                            active = showSessionInfo,
                            onClick = { showSessionInfo = true },
                            modifier = Modifier.semantics { testTag = "history-session-info-button" },
                        )
                        if (canBrowseSessionHistory) {
                            AHGlassIconButton(
                                icon = Icons.Rounded.History,
                                contentDescription = stringResource(DesignR.string.session_history),
                                active = showSessionHistory,
                                onClick = { showSessionHistory = true },
                                modifier = Modifier.semantics { testTag = "history-session-history-button" },
                            )
                        }
                    },
                )

                if (findState.isOpen) {
                    FindBar(
                        query = findState.query,
                        onQueryChange = { q -> findState = findState.withQuery(q) },
                        caseSensitive = findState.caseSensitive,
                        onCaseSensitiveChange = { cs -> findState = findState.withQuery(findState.query, cs) },
                        total = findState.totalMatches,
                        position = findState.displayPosition,
                        onPrevious = { findState = findState.previous() },
                        onNext = { findState = findState.next() },
                        onDismiss = {
                            findState = HistoryFindState()
                            markdownController.findController.stop()
                        },
                        focusRequestKey = findFocusKey,
                    )
                }
            }
        },
    ) { innerPadding ->
        val nativeCursor = NativeFindOffsetTracker()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = AskHumanSpacing.pageMargin),
        ) {
            ReadableWidthContainer {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // 1. Header card with session metadata, outcome, timestamps, and Session History shortcut.
                    HistoryDetailHeaderCard(
                        entry = entry,
                        mark = markDisplay,
                        macDeviceIcon = macDeviceIcon,
                        onOpenSessionInfo = { showSessionInfo = true },
                        onOpenSessionHistory = if (canBrowseSessionHistory) {
                            { showSessionHistory = true }
                        } else {
                            null
                        },
                    )

                    if (hydrationFailed) {
                        Text(stringResource(HistoryR.string.history_expand_failed), color = colors.secondaryForeground)
                    }

                    // 2. Ask OR Confirm body + submitted answers.
                    val ask = entry.request.ask
                    val confirm = entry.request.confirm
                    if (ask != null) {
                        HistoryAskReplaySection(
                            entry = entry,
                            ask = ask,
                            exchange = exchange,
                            pictures = pictures,
                            hydratedPictures = hydratedPictures,
                            readonlyImageMarks = readonlyImageMarks,
                            webNotes = webNotes,
                            htmlAnnotationCounts = htmlAnnotationCounts,
                            todoRefs = effectiveTodoRefs,
                            inlineFilesConfig = inlineFilesConfig,
                            markdownController = markdownController,
                            findState = findState,
                            nativeCursor = nativeCursor,
                            onPictureClick = { tappedPicture = it },
                            onFileClick = { file ->
                                if (file.isImage) tappedPicture = file else viewingAttachment = file to null
                            },
                            onOpenWideBlock = { wideBlockItem = it },
                            onInspectWebNote = { noteId ->
                                readonlyMessageTextNotes.firstOrNull { it.first.id == noteId }?.let { (item, note) ->
                                    inspectedNotePopup = item.quote to note
                                }
                            },
                            onLinkClick = handleLink,
                            onOpenTodoRef = onOpenTodoRef,
                            onOpenLink = onOpenLink,
                        )
                    } else if (confirm != null) {
                        HistoryConfirmReplaySection(
                            entry = entry,
                            confirm = confirm,
                            todoRefs = effectiveTodoRefs,
                            inlineFilesConfig = inlineFilesConfig,
                            markdownController = markdownController,
                            findState = findState,
                            nativeCursor = nativeCursor,
                            onOpenWideBlock = { wideBlockItem = it },
                            onLinkClick = handleLink,
                        )
                    }

                    // 3. Annotations summary card (when any message or attachment annotations were recorded).
                    val remoteGroups = exchange?.attachmentAnnotations.orEmpty()
                    val messageNoteCount = exchange?.notes?.toInt() ?: entry.annotations.size
                    val totalNotes = if (exchange != null) HistoryListLogic.totalAnnotationCount(exchange) else messageNoteCount
                    if (totalNotes > 0) {
                        HistoryAnnotationsCard(
                            totalCount = totalNotes,
                            messageNoteCount = messageNoteCount,
                            groups = remoteGroups,
                            findState = findState,
                            nativeCursor = nativeCursor,
                            onOpenAnnotatedImage = { pictureId ->
                                val targetPic = pictures.all.firstOrNull { it.assetId == pictureId }
                                    ?: entry.request.ask?.message?.files?.firstOrNull { it.assetId == pictureId }
                                if (targetPic != null) {
                                    tappedPicture = targetPic
                                }
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    // Picture gallery & gone-picture alert host (read-only ImageAnnotationOverlay).
    if (tappedPicture != null) {
        val allGalleryPictures = remember(pictures, tappedPicture) {
            val list = pictures.all.toMutableList()
            val t = tappedPicture
            if (t != null && list.none { it.assetId == t.assetId }) {
                list.add(t)
            }
            list
        }
        HistoryPictureGalleryHost(
            macId = entry.macId,
            pictures = allGalleryPictures,
            tapped = tappedPicture,
            backend = backend,
            readonlyMarksByAssetId = readonlyImageMarks,
            onDismiss = { tappedPicture = null },
            onHydratedFile = { assetId, file -> hydratedPictures[assetId] = file },
        )
    }

    // Non-image read-only attachment viewer dialog (HTML, PDF, Markdown, Diff, Code/Text).
    viewingAttachment?.let { (asset, lineRange) ->
        HistoryAttachmentViewerDialog(
            macId = entry.macId,
            asset = asset,
            backend = backend,
            highlightedLines = lineRange,
            fileNotes = entry.fileNotes(asset.assetId),
            readonlyHtmlEntries = entry.fileHtmlNotes(asset.assetId),
            onDismiss = { viewingAttachment = null },
            onOpenTodoRef = onOpenTodoRef,
            onOpenLink = onOpenLink,
        )
    }

    // Expanded wide block dialog (table, code, Mermaid, or sandboxed HTML with read-only annotations).
    wideBlockItem?.let { item ->
        val htmlEntries = remember(item, readonlyHtmlByBlock) {
            val blockIdx = (item.content as? WideBlockContent.Html)?.blockIndex
            if (blockIdx != null) readonlyHtmlByBlock[blockIdx].orEmpty() else emptyList()
        }
        WideBlockViewerDialog(
            item = item,
            onDismiss = { wideBlockItem = null },
            darkTheme = colors.isDark,
            allowsHtmlAnnotations = false,
            htmlEntries = htmlEntries,
            onLinkClick = handleLink,
        )
    }

    // Session info half-sheet.
    if (showSessionInfo) {
        HistorySessionInfoSheet(
            backend = backend,
            store = store,
            entry = entry,
            snapshot = snapshot,
            onDismiss = { showSessionInfo = false },
            onOpenAgent = onOpenAgent,
            onOpenSessionHistory = if (canBrowseSessionHistory) {
                { showSessionHistory = true }
            } else {
                null
            },
        )
    }

    // Session history modal sheet (8/page pagination).
    if (showSessionHistory && !entry.request.agentKey.isNullOrBlank()) {
        SessionHistorySheet(
            macId = entry.macId,
            agentKey = entry.request.agentKey!!,
            sessionTitle = SessionTitle.clean(entry.request.sessionTitle) ?: entry.request.agent.label,
            backend = backend,
            store = store,
            onDismiss = { showSessionHistory = false },
            onOpenTodoRef = onOpenTodoRef,
            onOpenLink = onOpenLink,
        )
    }

    // Read-only popup when tapping a highlighted annotation badge inside WebMarkdownView.
    inspectedNotePopup?.let { (quote, note) ->
        AlertDialog(
            onDismissRequest = { inspectedNotePopup = null },
            title = {
                Text(
                    text = stringResource(DesignR.string.arg_e2f7f8, quote),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Text(
                    text = note,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = { inspectedNotePopup = null }) {
                    Text(stringResource(DesignR.string.ok), color = colors.accent)
                }
            },
            containerColor = colors.surface,
        )
    }

}

@Composable
private fun HistoryDetailHeaderCard(
    entry: HistoryEntry,
    mark: SessionMarkDisplay?,
    macDeviceIcon: com.naituw.humaninloop.protocol.DeviceIcon?,
    onOpenSessionInfo: () -> Unit,
    onOpenSessionHistory: (() -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val sessionTitle = remember(entry.request.sessionTitle) { SessionTitle.clean(entry.request.sessionTitle) }
    val compactModel = remember(entry.request.sessionInfo) {
        HistoryListLogic.formatCompactModel(
            model = entry.request.sessionInfo?.model,
            reasoning = entry.request.sessionInfo?.reasoning,
        )
    }
    val isMaxMode = entry.request.sessionInfo?.maxMode == true
    val showsModelLine = compactModel != null || isMaxMode
    val outcomeSpec = historyOutcomeVisual(entry)

    AHCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenSessionInfo),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AgentBadge(
                    kind = entry.request.agent.kind,
                    label = entry.request.agent.label,
                    size = 44.dp,
                    mark = mark,
                    cutoutColor = colors.secondaryGroupedBackground,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = sessionTitle ?: entry.request.agent.label,
                            color = colors.heading,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .semantics { testTag = "history-title" },
                        )
                        if (mark != null) {
                            MarkLabelPill(mark = mark)
                        }
                    }

                    if (sessionTitle != null) {
                        val origin = listOf(entry.request.agent.label, entry.request.project.name, entry.macName)
                            .filter { it.isNotBlank() }
                            .joinToString(" \u00b7 ")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = origin,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!showsModelLine) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = stringResource(DesignR.string.session_info),
                                    tint = colors.secondaryForeground,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (entry.request.project.name.isNotBlank()) {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = colors.secondaryForeground,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = entry.request.project.name,
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.footnote,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "\u00b7",
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.footnote,
                                )
                            }
                            Icon(
                                imageVector = DeviceIconRegistry.iconFor(
                                    macDeviceIcon ?: com.naituw.humaninloop.protocol.DeviceIcon.IMAC,
                                ),
                                contentDescription = null,
                                tint = colors.secondaryForeground,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = entry.macName,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!showsModelLine) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = stringResource(DesignR.string.session_info),
                                    tint = colors.secondaryForeground,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }

                    if (showsModelLine) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            if (compactModel != null) {
                                Text(
                                    text = compactModel,
                                    color = colors.marker,
                                    style = AskHumanTextStyles.caption2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.semantics { testTag = "history-model" },
                                )
                            }
                            if (isMaxMode) {
                                MaxModeCapsule()
                            }
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = stringResource(DesignR.string.session_info),
                                tint = colors.secondaryForeground,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            // Outcome status line
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = outcomeSpec.icon,
                    contentDescription = null,
                    tint = outcomeSpec.tint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = outcomeSpec.label,
                    color = outcomeSpec.tint,
                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                )
                Spacer(modifier = Modifier.weight(1f))
                if (onOpenSessionHistory != null) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accent.copy(alpha = 0.12f), CircleShape)
                            .clickable(onClick = onOpenSessionHistory)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(DesignR.string.session_history),
                            color = colors.accent,
                            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
            }

            // Asked & Finished timestamps
            val askedLabel = remember(entry.request.createdAt) {
                HistoryListLogic.formatDetailDateTime(entry.request.createdAt)
            }
            val finishedLabel = remember(entry.answeredAtMs) {
                HistoryListLogic.formatDetailDateTime(entry.answeredAtMs)
            }
            Text(
                text = stringResource(DesignR.string.asked_arg_finished_arg, askedLabel, finishedLabel),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2,
            )
        }
    }
}

@Composable
private fun HistoryAskReplaySection(
    entry: HistoryEntry,
    ask: AskView,
    exchange: SessionExchange?,
    pictures: HistoryPictures,
    hydratedPictures: Map<String, File>,
    readonlyImageMarks: Map<String, List<com.naituw.humaninloop.webview.ImageMark>>,
    webNotes: List<WebNoteItem>,
    htmlAnnotationCounts: Map<String, Int>,
    todoRefs: Map<String, String>,
    inlineFilesConfig: WebInlineFilesConfig,
    markdownController: WebMarkdownController,
    findState: HistoryFindState,
    nativeCursor: NativeFindOffsetTracker,
    onPictureClick: (AssetRef) -> Unit,
    onFileClick: (AssetRef) -> Unit,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onInspectWebNote: (Int) -> Unit,
    onLinkClick: (String, WebLinkTarget) -> Unit,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val webTarget = rememberHistoryWebTarget()
    val trimmedMessage = ask.message.text.trim()
    val remainingFiles = remember(ask.message.files, pictures.message, exchange) {
        HistoryListLogic.namesLeftAfterPictures(ask.message.files, pictures.message, hydrated = exchange != null)
    }
    val markCounts = remember(readonlyImageMarks) {
        readonlyImageMarks.mapValues { (_, list) -> list.size }
    }

    // Message Card
    if (ask.isNote || trimmedMessage.isNotEmpty() || ask.message.files.isNotEmpty() || pictures.message.isNotEmpty()) {
        val tint = when {
            ask.awayReport -> colors.awayReportTint
            ask.isNote -> colors.noteTint
            else -> null
        }
        AHCard(tint = tint) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (ask.isNote) {
                    SessionExchangeNoteChip(isAwayReport = ask.awayReport)
                }

                if (trimmedMessage.isNotEmpty()) {
                    if (ask.isMarkdown) {
                        val tableSurfaceCss = remember(colors.secondaryGroupedBackground, tint) {
                            tintedCardSurfaceCss(colors.secondaryGroupedBackground, tint)
                        }
                        WebMarkdownView(
                            text = trimmedMessage,
                            darkTheme = colors.isDark,
                            tableSurfaceCss = tableSurfaceCss,
                            notes = webNotes,
                            annotatable = false,
                            allowsHtmlAnnotations = false,
                            htmlAnnotationCounts = htmlAnnotationCounts,
                            todoRefs = todoRefs,
                            inlineFiles = inlineFilesConfig,
                            controller = markdownController,
                            callbacks = WebMarkdownCallbacks(
                                onLinkClick = onLinkClick,
                                onOpenWideBlock = onOpenWideBlock,
                                onEditAnnotation = onInspectWebNote,
                                onRevealRect = webTarget.reveal,
                            ),
                            modifier = Modifier.fillMaxWidth().bringIntoViewRequester(webTarget.requester),
                        )
                    } else {
                        val (offset, _) = nativeCursor.allocate(trimmedMessage, findState.query, findState.caseSensitive)
                        FindableText(
                            text = trimmedMessage,
                            findState = findState,
                            matchStartOffset = offset,
                            color = colors.foreground,
                            style = MaterialTheme.typography.bodyLarge,
                            selectable = true,
                        )
                    }
                }

                if (pictures.message.isNotEmpty()) {
                    HistoryPictureGrid(
                        pictures = pictures.message,
                        hydratedFilesByAssetId = hydratedPictures,
                        annotationCountsByAssetId = markCounts,
                        onPictureClick = onPictureClick,
                        idPrefix = "history-picture-m",
                    )
                }

                if (remainingFiles.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        remainingFiles.forEach { file ->
                            HistoryAttachmentFileRow(
                                asset = file,
                                onClick = { onFileClick(file) },
                            )
                        }
                        Text(
                            text = stringResource(DesignR.string.only_the_file_names_are_kept_on_this_device),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2,
                        )
                    }
                }
            }
        }
    }

    // Note response OR Question cards
    if (ask.isNote) {
        val noteReply = exchange?.noteReply
        val replyText = noteReply?.text?.takeIf { it.isNotBlank() } ?: entry.answerSummary?.takeIf { it.isNotBlank() }
        val replyPics = pictures.repliesOf(0)
        if (replyText != null || replyPics.isNotEmpty() || noteReply != null) {
            AHCard {
                val (offset, _) = nativeCursor.allocate(replyText.orEmpty(), findState.query, findState.caseSensitive)
                HistoryNoteReplyBlock(
                    text = replyText.orEmpty(),
                    delivery = noteReply?.delivery,
                    expanded = true,
                    findState = findState,
                    matchStartOffset = offset,
                    details = {
                        if (replyPics.isNotEmpty()) {
                            HistoryPictureGrid(
                                pictures = replyPics,
                                hydratedFilesByAssetId = hydratedPictures,
                                annotationCountsByAssetId = markCounts,
                                onPictureClick = onPictureClick,
                                idPrefix = "history-picture-q0",
                            )
                        }
                        val attCount = noteReply?.attachments?.toInt() ?: 0
                        if (attCount > 0) {
                            Text(
                                text = pluralStringResource(DesignR.plurals.arg_attachments, attCount, attCount),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                            )
                        }
                    },
                )
            }
        } else if (entry.outcome == HistoryOutcome.ANSWERED && entry.answeredBy == null) {
            HistoryNoteReceivedChip()
        }
    } else {
        ask.questions.forEachIndexed { index, question ->
            val reply = entry.replyAt(index, exchange)
            val replyText = reply.input?.takeIf { it.isNotBlank() }
            val replyPics = pictures.repliesOf(index)

            AHCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (ask.questions.size > 1) {
                        Text(
                            text = stringResource(DesignR.string.question_arg, index + 1),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }

                    if (ask.isMarkdown) {
                        val blocks = remember(question.text) { MarkdownParser.parse(question.text) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (block in blocks) {
                                val part = listOf(block)
                                val count = countNativeMarkdownMatches(part, findState.query, findState.caseSensitive)
                                val start = nativeCursor.cursor
                                nativeCursor.cursor += count
                                val localActive = findState.activeNativeIndex?.minus(start)?.takeIf { it in 0 until count }
                                val target = remember { BringIntoViewRequester() }
                                LaunchedEffect(localActive, findState.query) {
                                    if (localActive != null) target.bringIntoView()
                                }
                                NativeMarkdownBlocks(
                                    blocks = part,
                                    baseStyle = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    findState = NativeMarkdownFindState(
                                        query = findState.query,
                                        caseSensitive = findState.caseSensitive,
                                        activeMatchIndex = localActive,
                                    ),
                                    onTodoClick = { todoId -> onOpenTodoRef(entry.macId, todoId) },
                                    onLinkClick = onOpenLink,
                                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(target),
                                )
                            }
                        }
                    } else {
                        val (qOffset, _) = nativeCursor.allocate(question.text, findState.query, findState.caseSensitive)
                        FindableText(
                            text = question.text,
                            findState = findState,
                            matchStartOffset = qOffset,
                            color = colors.heading,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    // Option rows
                    val indices = entry.answers.firstOrNull { it.q == index }?.sel
                    question.options.forEachIndexed { optionIndex, option ->
                        val isChosen = indices?.contains(optionIndex) ?: (option.text in reply.selected)
                        val (optOffset, _) = nativeCursor.allocate(option.text, findState.query, findState.caseSensitive)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (isChosen) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isChosen) colors.accent else colors.marker.copy(alpha = 0.6f),
                                modifier = Modifier.size(18.dp),
                            )
                            FindableText(
                                text = option.text,
                                findState = findState,
                                matchStartOffset = optOffset,
                                color = if (isChosen) colors.heading else colors.secondaryForeground,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f),
                            )
                            if (option.recommended) {
                                AHChip(
                                    text = stringResource(DesignR.string.recommended),
                                    icon = Icons.Rounded.Star,
                                    tint = colors.attentionOrange,
                                )
                            }
                        }
                    }

                    if (!replyText.isNullOrBlank()) {
                        AHInsetDivider(startIndent = 0.dp)
                        val (rOffset, _) = nativeCursor.allocate(replyText, findState.query, findState.caseSensitive)
                        FindableText(
                            text = replyText,
                            findState = findState,
                            matchStartOffset = rOffset,
                            color = colors.foreground,
                            style = MaterialTheme.typography.bodyMedium,
                            selectable = true,
                        )
                    }

                    if (replyPics.isNotEmpty()) {
                        HistoryPictureGrid(
                            pictures = replyPics,
                            hydratedFilesByAssetId = hydratedPictures,
                            annotationCountsByAssetId = markCounts,
                            onPictureClick = onPictureClick,
                            idPrefix = "history-picture-q$index",
                        )
                    }

                    val unshownImages = (reply.images - replyPics.size).coerceAtLeast(0L).toInt()
                    val replyFiles = reply.files.toInt()
                    if (unshownImages > 0 || replyFiles > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AttachFile,
                                contentDescription = null,
                                tint = colors.secondaryForeground,
                                modifier = Modifier.size(15.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (unshownImages > 0) {
                                    Text(
                                        text = pluralStringResource(DesignR.plurals.arg_images_attached, unshownImages, unshownImages),
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote,
                                    )
                                }
                                if (replyFiles > 0) {
                                    Text(
                                        text = pluralStringResource(DesignR.plurals.arg_files_attached, replyFiles, replyFiles),
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote,
                                    )
                                }
                            }
                        }
                    }

                    val hasLegacySummary = exchange == null && entry.answers.isEmpty() && !entry.answerSummary.isNullOrBlank()
                    if (!reply.hasAnswer && !hasLegacySummary && entry.outcome == HistoryOutcome.ANSWERED) {
                        Text(
                            text = stringResource(DesignR.string.not_answered),
                            color = colors.marker,
                            style = AskHumanTextStyles.footnote,
                        )
                    }
                }
            }
        }

        // Multi-question fallback summary when Mac exchange has not been hydrated yet.
        if (exchange == null && entry.answers.isEmpty() && ask.questions.size > 1 && !entry.answerSummary.isNullOrBlank()) {
            AHCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(DesignR.string.your_answer),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                    )
                    val (sOffset, _) = nativeCursor.allocate(entry.answerSummary!!, findState.query, findState.caseSensitive)
                    FindableText(
                        text = entry.answerSummary!!,
                        findState = findState,
                        matchStartOffset = sOffset,
                        color = colors.foreground,
                        style = MaterialTheme.typography.bodyMedium,
                        selectable = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryConfirmReplaySection(
    entry: HistoryEntry,
    confirm: ConfirmView,
    todoRefs: Map<String, String>,
    inlineFilesConfig: WebInlineFilesConfig,
    markdownController: WebMarkdownController,
    findState: HistoryFindState,
    nativeCursor: NativeFindOffsetTracker,
    onOpenWideBlock: (WideBlockItem) -> Unit,
    onLinkClick: (String, WebLinkTarget) -> Unit,
) {
    val colors = AskHumanTheme.colors

    val webTarget = rememberHistoryWebTarget()

    // Confirm details card
    AHCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val (tOffset, _) = nativeCursor.allocate(confirm.title, findState.query, findState.caseSensitive)
            FindableText(
                text = confirm.title,
                findState = findState,
                matchStartOffset = tOffset,
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )

            if (confirm.context.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    confirm.context.forEach { field ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = field.label,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                modifier = Modifier.weight(0.35f),
                            )
                            val displayValue = if (field.kind == "timestamp") {
                                field.value.toLongOrNull()?.let { HistoryListLogic.formatDetailDateTime(it) } ?: field.value
                            } else {
                                field.value
                            }
                            Text(
                                text = displayValue,
                                color = colors.foreground,
                                style = if (field.kind == "path") {
                                    AskHumanTextStyles.footnote.copy(fontFamily = FontFamily.Monospace)
                                } else {
                                    AskHumanTextStyles.footnote
                                },
                                modifier = Modifier.weight(0.65f),
                            )
                        }
                    }
                }
                AHInsetDivider(startIndent = 0.dp)
            }

            val bodyMd = confirm.detail.bodyMd.trim()
            if (bodyMd.isNotEmpty()) {
                WebMarkdownView(
                    text = bodyMd,
                    darkTheme = colors.isDark,
                    annotatable = false,
                    todoRefs = todoRefs,
                    inlineFiles = inlineFilesConfig,
                    controller = markdownController,
                    callbacks = WebMarkdownCallbacks(
                        onLinkClick = onLinkClick,
                        onOpenWideBlock = onOpenWideBlock,
                        onRevealRect = webTarget.reveal,
                    ),
                    modifier = Modifier.fillMaxWidth().bringIntoViewRequester(webTarget.requester),
                )
            } else if (confirm.detail.summary.isNotBlank()) {
                val (sOffset, _) = nativeCursor.allocate(confirm.detail.summary, findState.query, findState.caseSensitive)
                FindableText(
                    text = confirm.detail.summary,
                    findState = findState,
                    matchStartOffset = sOffset,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyLarge,
                    selectable = true,
                )
            }
        }
    }

    // Submitted response / choice card
    val replay = entry.confirmReplay()
    if (replay.label != null || replay.note != null || confirm.choices.isNotEmpty()) {
        AHCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(DesignR.string.your_response),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                )
                for (value in listOfNotNull(replay.label, replay.note)) {
                    val (rOffset, _) = nativeCursor.allocate(value, findState.query, findState.caseSensitive)
                    FindableText(
                        text = value,
                        findState = findState,
                        matchStartOffset = rOffset,
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        selectable = true,
                    )
                }
                if (confirm.choices.isNotEmpty()) {
                    AHInsetDivider(startIndent = 0.dp)
                    confirm.choices.forEach { choice ->
                        val matched = replay.wireIndex == choice.wireIndex
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (matched) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = when {
                                    matched && (choice.role == "destructive" || choice.role == "danger") -> colors.danger
                                    matched -> colors.accent
                                    else -> colors.marker.copy(alpha = 0.55f)
                                },
                                modifier = Modifier.size(17.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = choice.label,
                                    color = if (matched) colors.heading else colors.secondaryForeground,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (matched) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                )
                                if (choice.description.isNotBlank()) {
                                    Text(
                                        text = choice.description,
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.caption2,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryAnnotationsCard(
    totalCount: Int,
    messageNoteCount: Int,
    groups: List<SessionAttachmentAnnotation>,
    findState: HistoryFindState,
    nativeCursor: NativeFindOffsetTracker,
    onOpenAnnotatedImage: (pictureId: String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    AHCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(DesignR.string.annotations_arg, totalCount),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
            )

            if (messageNoteCount > 0) {
                Text(
                    text = pluralStringResource(DesignR.plurals.arg_annotations, messageNoteCount, messageNoteCount),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }

            groups.forEachIndexed { groupIdx, group ->
                if (groupIdx > 0) {
                    AHInsetDivider(startIndent = 0.dp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = group.name,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val pictureId = group.pictureId
                    if (group.kind == "image" && !pictureId.isNullOrBlank()) {
                        TextButton(onClick = { onOpenAnnotatedImage(pictureId) }) {
                            Text(
                                text = stringResource(DesignR.string.open),
                                color = colors.annotationPurple,
                                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }

                when (group.kind) {
                    "text" -> {
                        group.entries.forEachIndexed { idx, item ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                AnnotationBadgeCircle(number = idx + 1)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (!item.location.isNullOrBlank()) {
                                        Text(
                                            text = item.location!!,
                                            color = colors.annotationPurple,
                                            style = AskHumanTextStyles.caption2.copy(fontFamily = FontFamily.Monospace),
                                        )
                                    }
                                    val quoted = "\u201c${item.quote}\u201d"
                                    val (qOffset, _) = nativeCursor.allocate(quoted, findState.query, findState.caseSensitive)
                                    FindableText(
                                        text = quoted,
                                        findState = findState,
                                        matchStartOffset = qOffset,
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote.copy(fontStyle = FontStyle.Italic),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val (nOffset, _) = nativeCursor.allocate(item.note, findState.query, findState.caseSensitive)
                                    FindableText(
                                        text = item.note,
                                        findState = findState,
                                        matchStartOffset = nOffset,
                                        color = colors.foreground,
                                        style = MaterialTheme.typography.bodyMedium,
                                        selectable = true,
                                    )
                                }
                            }
                        }
                    }

                    "html" -> {
                        group.htmlEntries.forEach { item ->
                            HistoryHtmlAnnotationRow(
                                entry = item,
                                findState = findState,
                                nativeCursor = nativeCursor,
                            )
                        }
                    }

                    else -> {
                        group.marks.forEach { mark ->
                            val rowMod = if (!group.pictureId.isNullOrBlank()) {
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenAnnotatedImage(group.pictureId!!) }
                            } else {
                                Modifier.fillMaxWidth()
                            }
                            Row(
                                modifier = rowMod,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                AnnotationBadgeCircle(number = mark.number)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = mark.geometry.kindName.replaceFirstChar { it.uppercase() },
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    val note = mark.note?.takeIf { it.isNotBlank() }
                                    if (note != null) {
                                        val (nOffset, _) = nativeCursor.allocate(note, findState.query, findState.caseSensitive)
                                        FindableText(
                                            text = note,
                                            findState = findState,
                                            matchStartOffset = nOffset,
                                            color = colors.foreground,
                                            style = MaterialTheme.typography.bodyMedium,
                                            selectable = true,
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(DesignR.string.no_note_marked_on_image),
                                            color = colors.marker,
                                            style = AskHumanTextStyles.footnote.copy(fontStyle = FontStyle.Italic),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryHtmlAnnotationRow(
    entry: HtmlAnnotationEntry,
    findState: HistoryFindState,
    nativeCursor: NativeFindOffsetTracker,
) {
    val colors = AskHumanTheme.colors
    val summary = remember(entry) {
        when (val p = entry.payload) {
            is HtmlAnnotationKind.Element -> "${p.label} \u00b7 ${p.selector}"
            is HtmlAnnotationKind.Area -> {
                if (p.elements.isEmpty()) {
                    "Area (${p.bbox.w}\u00d7${p.bbox.h})"
                } else {
                    "Area (${p.totalElements}): ${p.elements.take(2).joinToString(", ") { it.label }}"
                }
            }
            is HtmlAnnotationKind.Text -> "\u201c${p.quote}\u201d \u00b7 ${p.selector}"
        }
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AnnotationBadgeCircle(number = entry.number)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            val (sOffset, _) = nativeCursor.allocate(summary, findState.query, findState.caseSensitive)
            FindableText(
                text = summary,
                findState = findState,
                matchStartOffset = sOffset,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val note = entry.note?.takeIf { it.isNotBlank() }
            if (note != null) {
                val (nOffset, _) = nativeCursor.allocate(note, findState.query, findState.caseSensitive)
                FindableText(
                    text = note,
                    findState = findState,
                    matchStartOffset = nOffset,
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                    selectable = true,
                )
            } else {
                Text(
                    text = stringResource(DesignR.string.html_annotate_nonote),
                    color = colors.marker,
                    style = AskHumanTextStyles.footnote.copy(fontStyle = FontStyle.Italic),
                )
            }
        }
    }
}

@Composable
private fun AnnotationBadgeCircle(number: Int) {
    val colors = AskHumanTheme.colors
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(colors.annotationPurple),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = number.toString(),
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun HistoryAttachmentFileRow(
    asset: AssetRef,
    onClick: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val kind = remember(asset) { HistoryAttachmentKind.detect(asset) }
    val icon = when (kind) {
        HistoryAttachmentKind.IMAGE -> Icons.Rounded.Image
        HistoryAttachmentKind.HTML -> Icons.Rounded.Html
        HistoryAttachmentKind.PDF -> Icons.Rounded.PictureAsPdf
        HistoryAttachmentKind.CODE,
        HistoryAttachmentKind.DIFF,
        -> Icons.Rounded.Code
        else -> Icons.Rounded.Description
    }
    val shape = RoundedCornerShape(10.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.secondaryBackground, shape)
            .border(0.5.dp, colors.hairline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = asset.name,
                color = colors.foreground,
                style = AskHumanTextStyles.subheadline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = buildList {
                if (asset.size > 0L) add(HistoryListLogic.formatByteSize(asset.size))
                if (asset.tooLarge) add(stringResource(DesignR.string.too_large))
                if (asset.gone) add(stringResource(DesignR.string.no_longer_on_the_computer))
            }.joinToString(" \u00b7 ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = if (asset.tooLarge || asset.gone) colors.attentionOrange else colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                    maxLines = 1,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = colors.marker,
            modifier = Modifier.size(18.dp),
        )
    }
}

internal data class OutcomeVisualSpec(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
)

@Composable
internal fun historyOutcomeVisual(entry: HistoryEntry): OutcomeVisualSpec {
    val colors = AskHumanTheme.colors
    return when (entry.outcome) {
        HistoryOutcome.ANSWERED -> {
            val isConfirm = entry.request.confirm != null
            OutcomeVisualSpec(
                label = stringResource(if (isConfirm) HistoryR.string.history_filter_confirmed else DesignR.string.answered),
                icon = Icons.Rounded.CheckCircle,
                tint = colors.successInk,
            )
        }
        HistoryOutcome.ANSWERED_ELSEWHERE -> {
            val label = entry.answeredBy?.takeIf { it.isNotBlank() }?.let { by ->
                stringResource(DesignR.string.answered_on_arg, by)
            } ?: stringResource(DesignR.string.answered_elsewhere)
            OutcomeVisualSpec(
                label = label,
                icon = Icons.AutoMirrored.Rounded.CallSplit,
                tint = colors.accent,
            )
        }
        HistoryOutcome.CANCELLED -> OutcomeVisualSpec(
            label = stringResource(DesignR.string.cancelled),
            icon = Icons.Rounded.Cancel,
            tint = colors.attentionOrange,
        )
        HistoryOutcome.EXPIRED -> OutcomeVisualSpec(
            label = stringResource(DesignR.string.expired),
            icon = Icons.Rounded.Schedule,
            tint = colors.systemGray,
        )
    }
}

private fun countAllDetailNativeMatches(
    entry: HistoryEntry,
    exchange: SessionExchange?,
    query: String,
    caseSensitive: Boolean,
): Int {
    val texts = mutableListOf<String>()
    var markdownMatches = 0
    val ask = entry.request.ask
    val confirm = entry.request.confirm
    if (ask != null) {
        if (!ask.isMarkdown) {
            texts.add(ask.message.text.trim())
        }
        if (ask.isNote) {
            val replyText = exchange?.noteReply?.text?.takeIf { it.isNotBlank() }
                ?: entry.answerSummary?.takeIf { it.isNotBlank() }
            if (replyText != null) texts.add(replyText)
        } else {
            ask.questions.forEachIndexed { index, question ->
                if (ask.isMarkdown) {
                    val blocks = MarkdownParser.parse(question.text)
                    markdownMatches += countNativeMarkdownMatches(blocks, query, caseSensitive)
                } else {
                    texts.add(question.text)
                }
                question.options.forEach { texts.add(it.text) }
                val replyText = entry.replyAt(index, exchange).input
                if (!replyText.isNullOrBlank()) texts.add(replyText)
            }
            if (exchange == null && entry.answers.isEmpty() && ask.questions.size > 1 && !entry.answerSummary.isNullOrBlank()) {
                texts.add(entry.answerSummary!!)
            }
        }
    } else if (confirm != null) {
        texts.add(confirm.title)
        if (confirm.detail.bodyMd.trim().isEmpty() && confirm.detail.summary.isNotBlank()) {
            texts.add(confirm.detail.summary)
        }
        val replay = entry.confirmReplay()
        texts.addAll(listOfNotNull(replay.label, replay.note))
    }

    exchange?.attachmentAnnotations.orEmpty().forEach { group ->
        when (group.kind) {
            "text" -> group.entries.forEach { item ->
                texts.add("\u201c${item.quote}\u201d")
                texts.add(item.note)
            }
            "html" -> group.htmlEntries.forEach { item ->
                val summary = when (val p = item.payload) {
                    is HtmlAnnotationKind.Element -> "${p.label} \u00b7 ${p.selector}"
                    is HtmlAnnotationKind.Area -> {
                        if (p.elements.isEmpty()) "Area (${p.bbox.w}\u00d7${p.bbox.h})"
                        else "Area (${p.totalElements}): ${p.elements.take(2).joinToString(", ") { it.label }}"
                    }
                    is HtmlAnnotationKind.Text -> "\u201c${p.quote}\u201d \u00b7 ${p.selector}"
                }
                texts.add(summary)
                item.note?.takeIf { it.isNotBlank() }?.let { texts.add(it) }
            }
            else -> group.marks.forEach { mark ->
                mark.note?.takeIf { it.isNotBlank() }?.let { texts.add(it) }
            }
        }
    }

    return markdownMatches + countHistoryNativeMatches(texts, query, caseSensitive)
}

// The Scaffold places the scroll viewport below the header and Find bar. Rects are local pixels.
private class HistoryWebTarget(
    val requester: BringIntoViewRequester,
    val reveal: (Float, Float) -> Unit,
)

@Composable
private fun rememberHistoryWebTarget(): HistoryWebTarget {
    val scope = rememberCoroutineScope()
    val margin = with(LocalDensity.current) { 16.dp.toPx() }
    return remember(scope, margin) {
        val requester = BringIntoViewRequester()
        HistoryWebTarget(requester) { top, bottom ->
            scope.launch { requester.bringIntoView(Rect(0f, top - margin, 1f, bottom + margin)) }
        }
    }
}

internal fun historyInlineFiles(
    effectiveInlineAssets: List<InlineAssetRef>,
    pictures: HistoryPictures,
    hydratedPictures: Map<String, File>,
    onOpen: (AssetRef, WebLineRange?) -> Unit,
): WebInlineFilesConfig {
    val inlineMap = LinkedHashMap<String, InlineAssetWebEntry>()
    val assetByRefKey = HashMap<String, AssetRef>()
    for (ref in effectiveInlineAssets) {
        val statusStr = when (ref.status) {
            InlineAssetStatus.FILE -> "file"
            InlineAssetStatus.DIRECTORY -> "directory"
            InlineAssetStatus.MISSING -> "missing"
            InlineAssetStatus.TOO_LARGE -> "too_large"
        }
        val asset = ref.asset
        val thumbnail = asset?.thumbnailBase64()
        val webEntry = InlineAssetWebEntry(
            status = statusStr,
            assetId = asset?.assetId,
            thumbnailBase64 = thumbnail,
            hasThumb = thumbnail != null,
        )
        for (key in ref.refKeys) {
            inlineMap[key] = webEntry
            if (asset != null) assetByRefKey[key] = asset
        }
    }
    return WebInlineFilesConfig(
        inlineMap = inlineMap,
        attachmentLinks = effectiveInlineAssets.isNotEmpty(),
        projectFileLinks = effectiveInlineAssets.any { it.asset?.projectFileLinks == true },
        onOpenInlineAsset = { clickEvent ->
            val normalized = InlineRef.normalize(clickEvent.href)
            val resolvedAsset = assetByRefKey[clickEvent.refKey]
                ?: normalized?.let { assetByRefKey[it.refKey] }
            if (resolvedAsset != null) {
                val range = normalized?.lineRange?.let { WebLineRange(it.start, it.end) }
                onOpen(resolvedAsset, range)
            }
        },
        resolveInlineImageBytes = { assetId ->
            val asset = effectiveInlineAssets.firstNotNullOfOrNull {
                it.asset?.takeIf { a -> a.assetId == assetId }
            } ?: pictures.all.firstOrNull { it.assetId == assetId }
            val cached = hydratedPictures[assetId]?.takeIf { it.isFile }
            when {
                cached != null -> (asset?.mime?.ifBlank { "image/jpeg" } ?: "image/jpeg") to cached.readBytes()
                asset != null -> decodeThumbnailBytes(asset.thumb)?.let { bytes ->
                    (asset.mime.ifBlank { "image/jpeg" }) to bytes
                }
                else -> null
            }
        },
    )
}

internal fun HistoryEntry.promptNotes(): List<Pair<WebNoteItem, String>> {
    // File quotes can also occur in the prompt. Only the message has these coordinates.
    val markdown = request.ask?.takeIf { it.isMarkdown }?.message?.text?.trim() ?: return emptyList()
    if (annotations.isEmpty()) return emptyList()
    val anchors = annotations.mapIndexed { index, note ->
        NoteAnchor(id = index + 1, start = 0, end = 0, quote = note.quote)
    }
    return MarkdownNotes.relocateNotes(MarkdownParser.plainText(markdown), anchors).mapNotNull { match ->
        if (!match.located) return@mapNotNull null
        val annotation = annotations[match.id - 1]
        WebNoteItem(match.id, match.start, match.end, annotation.quote) to annotation.note
    }
}
