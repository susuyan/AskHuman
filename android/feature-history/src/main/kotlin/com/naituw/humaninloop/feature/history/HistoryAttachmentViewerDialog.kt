package com.naituw.humaninloop.feature.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FindBar
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import com.naituw.humaninloop.protocol.PreviewLimits
import com.naituw.humaninloop.protocol.PreviewText
import com.naituw.humaninloop.webview.HtmlPageLook
import com.naituw.humaninloop.webview.HtmlSandboxViewer
import com.naituw.humaninloop.webview.PdfViewerComposable
import com.naituw.humaninloop.webview.PdfViewerController
import com.naituw.humaninloop.webview.SourceNote
import com.naituw.humaninloop.webview.SourceTextKind
import com.naituw.humaninloop.webview.SourceTextViewer
import com.naituw.humaninloop.webview.WebFindController
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebMarkdownView
import com.naituw.humaninloop.webview.WideBlockItem
import com.naituw.humaninloop.webview.WideBlockViewerDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.feature.history.R as HistoryR
import com.naituw.humaninloop.webview.HtmlAnnotationEntry as WebHtmlAnnotationEntry
import com.naituw.humaninloop.webview.LineRange as WebLineRange

private sealed interface AttachmentLoadState {
    data object Loading : AttachmentLoadState
    data class ReadyPdf(val file: File) : AttachmentLoadState
    data class ReadyText(
        val file: File,
        val text: String,
        val kind: HistoryAttachmentKind,
        val tier: PreviewLimits.Tier,
        val language: String?,
    ) : AttachmentLoadState

    data class ExternalOnly(val file: File?, val reason: String) : AttachmentLoadState
    data class Error(val title: String, val message: String) : AttachmentLoadState
}

/**
 * Full-screen read-only attachment viewer used by [HistoryDetailScreen] for non-image attachments:
 * - HTML -> read-only [HtmlSandboxViewer] (with Preview / Source toggle and [PreviewLimits] fallback)
 * - PDF -> [PdfViewerComposable] with integrated [FindBar]
 * - Markdown -> read-only [WebMarkdownView] (with Rendered / Source toggle and [PreviewLimits] fallback)
 * - Diff / Code / Plain text -> [SourceTextViewer] with integrated [FindBar]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryAttachmentViewerDialog(
    macId: String,
    asset: AssetRef,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    highlightedLines: WebLineRange? = null,
    fileNotes: List<TextAttachmentEntry> = emptyList(),
    readonlyHtmlEntries: List<WebHtmlAnnotationEntry> = emptyList(),
    onOpenTodoRef: (macId: String, todoId: String) -> Unit = { _, _ -> },
    onOpenLink: (url: String) -> Unit = { _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = AskHumanTheme.colors

    val kind = remember(asset) { HistoryAttachmentKind.detect(asset) }
    var loadState by remember(macId, asset.assetId) { mutableStateOf<AttachmentLoadState>(AttachmentLoadState.Loading) }
    var showFileNotes by remember(asset.assetId) { mutableStateOf(false) }
    var showSource by remember(asset.assetId, highlightedLines) { mutableStateOf(highlightedLines != null) }
    var wideBlock by remember { mutableStateOf<WideBlockItem?>(null) }

    // Unified Find bar state inside the attachment dialog.
    var findOpen by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCaseSensitive by remember { mutableStateOf(false) }
    var findFocusKey by remember { mutableIntStateOf(0) }

    val webFindController = remember(asset.assetId) { WebFindController() }
    val markdownController = remember(asset.assetId) { WebMarkdownController(findController = webFindController) }
    val pdfController = remember(asset.assetId) { PdfViewerController() }

    val webFindState by webFindController.state.collectAsState()
    val pdfMatches by pdfController.searchMatches.collectAsState()
    val pdfActiveIdx by pdfController.activeMatchIndex.collectAsState()

    val goneTitle = stringResource(DesignR.string.no_longer_on_the_computer)
    val goneMessage = stringResource(DesignR.string.the_file_was_deleted_from_the_computer_often_26e370)
    val tooLargeMessage = stringResource(DesignR.string.that_file_is_too_large_limit_10_mb)
    val macOfflineMsg = stringResource(DesignR.string.the_computer_is_offline_try_again_when_it_is_back)
    val couldNotOpenTitle = stringResource(DesignR.string.could_not_open_the_file)
    val degradedNotice = stringResource(DesignR.string.too_large_to_render_the_complete_source_is_shown)

    val externalFailed = stringResource(HistoryR.string.history_external_failed)
    fun openExternal(file: File, mime: String) {
        scope.launch {
            try {
                exportHistoryFile(context, file, asset.name, mime, share = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                loadState = AttachmentLoadState.Error(couldNotOpenTitle, externalFailed)
            }
        }
    }

    LaunchedEffect(macId, asset.assetId) {
        if (asset.gone) {
            loadState = AttachmentLoadState.Error(goneTitle, goneMessage)
            return@LaunchedEffect
        }
        if (asset.tooLarge || asset.size > PreviewLimits.SOURCE_BYTES) {
            loadState = AttachmentLoadState.ExternalOnly(null, tooLargeMessage)
            return@LaunchedEffect
        }
        loadState = AttachmentLoadState.Loading
        try {
            val file = backend.download(macId, asset)
            loadState = withContext(Dispatchers.IO) {
                when (kind) {
                    HistoryAttachmentKind.PDF -> AttachmentLoadState.ReadyPdf(file)
                    HistoryAttachmentKind.HTML,
                    HistoryAttachmentKind.MARKDOWN,
                    HistoryAttachmentKind.DIFF,
                    HistoryAttachmentKind.CODE,
                    HistoryAttachmentKind.PLAIN_TEXT,
                    -> {
                        val limitKind = kind.previewLimitKindOrNull() ?: PreviewLimits.Kind.TEXT
                        when (val outcome = PreviewText.load(file, limitKind)) {
                            PreviewText.Outcome.External -> AttachmentLoadState.ExternalOnly(
                                file = file,
                                reason = tooLargeMessage,
                            )
                            is PreviewText.Outcome.Text -> AttachmentLoadState.ReadyText(
                                file = file,
                                text = outcome.text,
                                kind = kind,
                                tier = outcome.tier,
                                language = HistoryAttachmentKind.languageHint(asset.name),
                            )
                        }
                    }
                    HistoryAttachmentKind.IMAGE,
                    HistoryAttachmentKind.BINARY,
                    -> AttachmentLoadState.ExternalOnly(file = file, reason = asset.mime)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Exception) {
            loadState = when {
                isPrunedImageError(err) -> AttachmentLoadState.Error(goneTitle, goneMessage)
                err is BackendException.TooLarge -> AttachmentLoadState.ExternalOnly(null, tooLargeMessage)
                err is BackendException.MacOffline -> AttachmentLoadState.Error(couldNotOpenTitle, macOfflineMsg)
                else -> AttachmentLoadState.Error(
                    title = couldNotOpenTitle,
                    message = err.message?.takeIf { it.isNotBlank() } ?: couldNotOpenTitle,
                )
            }
        }
    }

    // Drive Find queries to either PDF or WebView controllers.
    LaunchedEffect(findOpen, findQuery, findCaseSensitive, loadState, showSource) {
        val state = loadState
        if (!findOpen || findQuery.isEmpty()) {
            webFindController.stop()
            pdfController.clearSearch()
            return@LaunchedEffect
        }
        when (state) {
            is AttachmentLoadState.ReadyPdf -> pdfController.search(findQuery, findCaseSensitive)
            is AttachmentLoadState.ReadyText -> webFindController.start(findQuery, findCaseSensitive)
            else -> Unit
        }
    }

    val isPdf = loadState is AttachmentLoadState.ReadyPdf
    val supportsFind = loadState is AttachmentLoadState.ReadyPdf || loadState is AttachmentLoadState.ReadyText
    val canToggleSource = (loadState as? AttachmentLoadState.ReadyText)?.let {
        (it.kind == HistoryAttachmentKind.HTML || it.kind == HistoryAttachmentKind.MARKDOWN) &&
            it.tier == PreviewLimits.Tier.RICH
    } == true

    val totalMatches = if (isPdf) pdfMatches.size else webFindState.totalMatches
    val displayPos = if (isPdf) {
        pdfActiveIdx?.plus(1)
    } else {
        webFindState.currentIndex?.plus(1)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = colors.surface,
            topBar = {
                Column {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(DesignR.string.close),
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = asset.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (asset.size > 0L) {
                                    Text(
                                        text = HistoryListLogic.formatByteSize(asset.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.secondaryForeground,
                                    )
                                }
                            }
                        },
                        actions = {
                            if (fileNotes.isNotEmpty()) {
                                TextButton(onClick = { showFileNotes = true }) {
                                    Text(stringResource(DesignR.string.annotations_arg, fileNotes.size))
                                }
                            }
                            if (supportsFind) {
                                IconButton(
                                    onClick = {
                                        findOpen = !findOpen
                                        if (findOpen) findFocusKey += 1 else findQuery = ""
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Search,
                                        contentDescription = stringResource(DesignR.string.find),
                                    )
                                }
                            }
                        },
                    )

                    if (canToggleSource) {
                        val readyText = loadState as AttachmentLoadState.ReadyText
                        Surface(color = colors.secondaryBackground) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SingleChoiceSegmentedButtonRow {
                                    SegmentedButton(
                                        selected = !showSource,
                                        onClick = { showSource = false },
                                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                    ) {
                                        Text(
                                            text = if (readyText.kind == HistoryAttachmentKind.HTML) {
                                                stringResource(DesignR.string.preview)
                                            } else {
                                                stringResource(DesignR.string.asset_view_rendered)
                                            },
                                        )
                                    }
                                    SegmentedButton(
                                        selected = showSource,
                                        onClick = { showSource = true },
                                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                    ) {
                                        Text(stringResource(DesignR.string.asset_view_source))
                                    }
                                }
                            }
                        }
                    }

                    if (findOpen && supportsFind) {
                        FindBar(
                            query = findQuery,
                            onQueryChange = { findQuery = it },
                            caseSensitive = findCaseSensitive,
                            onCaseSensitiveChange = { findCaseSensitive = it },
                            total = totalMatches,
                            position = displayPos,
                            onPrevious = {
                                if (isPdf) pdfController.previousMatch() else webFindController.previous()
                            },
                            onNext = {
                                if (isPdf) pdfController.nextMatch() else webFindController.next()
                            },
                            onDismiss = {
                                findOpen = false
                                findQuery = ""
                                webFindController.stop()
                                pdfController.clearSearch()
                            },
                            focusRequestKey = findFocusKey,
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (val state = loadState) {
                    AttachmentLoadState.Loading -> {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                            Text(
                                text = stringResource(DesignR.string.downloading_from_your_computer),
                                color = colors.secondaryForeground,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }

                    is AttachmentLoadState.ReadyPdf -> {
                        PdfViewerComposable(
                            file = state.file,
                            controller = pdfController,
                            onFallbackExternal = { f ->
                                openExternal(f, asset.mime.ifBlank { "application/pdf" })
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    is AttachmentLoadState.ReadyText -> {
                        val isDegraded = (state.kind == HistoryAttachmentKind.HTML ||
                            state.kind == HistoryAttachmentKind.MARKDOWN ||
                            state.kind == HistoryAttachmentKind.DIFF) &&
                            state.tier == PreviewLimits.Tier.SOURCE
                        when {
                            state.kind == HistoryAttachmentKind.HTML && !showSource && !isDegraded -> {
                                HtmlSandboxViewer(
                                    source = state.text,
                                    look = HtmlPageLook.Paper,
                                    darkTheme = colors.isDark,
                                    allowsAnnotations = false,
                                    entries = readonlyHtmlEntries,
                                    findController = webFindController,
                                    onLinkClick = { url, target ->
                                        when (target) {
                                            is WebLinkTarget.Todo -> onOpenTodoRef(macId, target.todoId)
                                            WebLinkTarget.Ignored -> Unit
                                            else -> onOpenLink(url)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            state.kind == HistoryAttachmentKind.MARKDOWN && !showSource && !isDegraded -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(16.dp),
                                ) {
                                    WebMarkdownView(
                                        text = state.text,
                                        darkTheme = colors.isDark,
                                        annotatable = false,
                                        isAttachmentDocument = true,
                                        controller = markdownController,
                                        callbacks = WebMarkdownCallbacks(
                                            onLinkClick = { url, target ->
                                                when (target) {
                                                    is WebLinkTarget.Todo -> onOpenTodoRef(macId, target.todoId)
                                                    WebLinkTarget.Ignored -> Unit
                                                    else -> onOpenLink(url)
                                                }
                                            },
                                            onOpenWideBlock = { item -> wideBlock = item },
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            else -> {
                                val sourceKind = when (state.kind) {
                                    HistoryAttachmentKind.DIFF -> SourceTextKind.Diff
                                    HistoryAttachmentKind.CODE,
                                    HistoryAttachmentKind.HTML,
                                    HistoryAttachmentKind.MARKDOWN,
                                    -> SourceTextKind.Code
                                    else -> SourceTextKind.Plain
                                }
                                val sourceNotes = remember(state.text, fileNotes) {
                                    SourceNote.fromEntries(state.text, fileNotes)
                                }
                                SourceTextViewer(
                                    text = state.text,
                                    filename = asset.name,
                                    kind = sourceKind,
                                    language = when (state.kind) {
                                        HistoryAttachmentKind.DIFF -> "diff"
                                        HistoryAttachmentKind.MARKDOWN -> "markdown"
                                        HistoryAttachmentKind.HTML -> "html"
                                        else -> state.language
                                    },
                                    wrap = true,
                                    darkTheme = colors.isDark,
                                    highlightedLines = highlightedLines,
                                    notes = sourceNotes,
                                    degradationNotice = if (isDegraded) degradedNotice else null,
                                    findController = webFindController,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    is AttachmentLoadState.ExternalOnly -> {
                        EmptyStateView(
                            title = asset.name,
                            description = state.reason,
                            icon = Icons.Rounded.Description,
                            modifier = Modifier.align(Alignment.Center),
                            actions = state.file?.let { localFile ->
                                {
                                    Button(
                                        onClick = {
                                            openExternal(localFile, asset.mime)
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .padding(end = 6.dp),
                                        )
                                        Text(stringResource(HistoryR.string.history_open_external))
                                    }
                                }
                            },
                        )
                    }

                    is AttachmentLoadState.Error -> {
                        EmptyStateView(
                            title = state.title,
                            description = state.message,
                            icon = Icons.Rounded.ErrorOutline,
                            iconTint = colors.secondaryForeground,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
            }
        }
    }

    if (showFileNotes) {
        AlertDialog(
            onDismissRequest = { showFileNotes = false },
            title = { Text(asset.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fileNotes.forEach { note ->
                        Text(note.quote, color = colors.secondaryForeground)
                        Text(note.note)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFileNotes = false }) { Text(stringResource(DesignR.string.ok)) }
            },
        )
    }

    wideBlock?.let { item ->
        WideBlockViewerDialog(
            item = item,
            onDismiss = { wideBlock = null },
            darkTheme = colors.isDark,
            allowsHtmlAnnotations = false,
            onLinkClick = { url, target ->
                when (target) {
                    is WebLinkTarget.Todo -> onOpenTodoRef(macId, target.todoId)
                    WebLinkTarget.Ignored -> Unit
                    else -> onOpenLink(url)
                }
            },
        )
    }
}
