package com.naituw.humaninloop.feature.request

import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.android.ExternalFileOpener
import com.naituw.humaninloop.android.MediaAttachmentHelper
import com.naituw.humaninloop.android.MediaReadResult
import com.naituw.humaninloop.android.VideoPreparationResult
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FindBar
import com.naituw.humaninloop.design.LinkPromptDialog
import com.naituw.humaninloop.design.LinkPromptTarget
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.linkPromptTargetFor
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.NoteVisit
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SentReceipt
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.engine.sessionKey
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.protocol.HtmlAnnotationEntry as ProtocolHtmlEntry
import com.naituw.humaninloop.protocol.ImageMark as ProtocolImageMark
import com.naituw.humaninloop.protocol.InlineAssetRef
import com.naituw.humaninloop.protocol.InlineAssetStatus
import com.naituw.humaninloop.protocol.InlineRef
import com.naituw.humaninloop.protocol.NoteReplyMode
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.webview.GalleryImageItem
import com.naituw.humaninloop.webview.ImageGalleryDialog
import com.naituw.humaninloop.webview.InlineAssetWebEntry
import com.naituw.humaninloop.webview.OriginalDownloadState
import com.naituw.humaninloop.webview.WebInlineFilesConfig
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownController
import com.naituw.humaninloop.webview.WebNoteAnchor
import com.naituw.humaninloop.webview.WebNoteSelection
import com.naituw.humaninloop.webview.WideBlockContent
import com.naituw.humaninloop.webview.WideBlockItem
import com.naituw.humaninloop.webview.WideBlockViewerDialog
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-parity Request Detail screen handling:
 * - Single Ask / Confirm / Note requests AND folded `RequestPageRow` (Notes + Away Reports + Question)
 * - Upward pull-to-load `SessionThreadView` (8 exchanges/page with scroll-anchor preservation)
 * - `EndedStateBanner` auto-advance countdown with Stay-on-typing / modal-open pause
 * - `SentReceiptPage` + horizontal slide transition + outbox Retry/Discard controls
 * - `SessionInfoSheet`, `FindBar`, `WebMarkdownView` (5s fallback to `NativeMarkdownView`),
 *   4-surface annotations, incoming attachment viewers (`PreviewLimits`), reply attachments
 *   (EXIF/2048px JPEG downscaler + vector annotation), `SmartSendBar` (`Next ↓` -> `Send`),
 *   `DirectiveMenu` (Quick Replies / Away / Mute), and inline Todos with 4s Undo.
 */
@Composable
fun RequestDetailScreen(
    rowId: String,
    appStore: AppStore,
    onBack: () -> Unit,
    onSelectNeighbor: (String) -> Unit,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit,
    onOpenAgent: (macId: String, agentKey: String) -> Unit,
    onOpenSessionMarkEditor: (macId: String, agentKey: String) -> Unit,
    onOpenLink: (String) -> Unit = {},
    draftStore: DraftStore? = null,
    showBackButton: Boolean = true,
    autoAdvance: Boolean = true,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = rowId,
        transitionSpec = {
            slideInHorizontally { it / 3 } togetherWith slideOutHorizontally { -it / 3 }
        },
        modifier = modifier.fillMaxSize(),
        label = "request-page-transition",
    ) { activeRowId ->
        RequestDetailPageContent(
            rowId = activeRowId,
            appStore = appStore,
            draftStore = draftStore,
            showBackButton = showBackButton,
            autoAdvance = autoAdvance,
            onBack = onBack,
            onSelectNeighbor = onSelectNeighbor,
            onOpenTodoRef = onOpenTodoRef,
            onOpenAgent = onOpenAgent,
            onOpenSessionMarkEditor = onOpenSessionMarkEditor,
            onOpenLink = onOpenLink,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RequestDetailPageContent(
    rowId: String,
    appStore: AppStore,
    draftStore: DraftStore?,
    showBackButton: Boolean,
    autoAdvance: Boolean,
    onBack: () -> Unit,
    onSelectNeighbor: (String) -> Unit,
    onOpenTodoRef: (macId: String, todoId: String) -> Unit,
    onOpenAgent: (macId: String, agentKey: String) -> Unit,
    onOpenSessionMarkEditor: (macId: String, agentKey: String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val context = LocalContext.current
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val snapshot by appStore.snapshot.collectAsState()
    val backend = appStore.backend
    val snackbarHostState = remember { SnackbarHostState() }

    val row: RequestPageRow? = remember(snapshot.orderedRows, rowId) {
        snapshot.orderedRows.firstOrNull { r -> r.id == rowId || r.members.any { it.id == rowId } }
    }
    val primaryItem: InboxItem? = row?.displayed
    var lastPrimaryItem by remember(rowId) { mutableStateOf<InboxItem?>(null) }
    if (primaryItem != null && lastPrimaryItem != primaryItem) {
        lastPrimaryItem = primaryItem
    }
    val effectivePrimaryItem = primaryItem ?: lastPrimaryItem
    val view = primaryItem?.view
    val ask = view?.ask
    val confirm = view?.confirm
    val macState = remember(snapshot.engine.macs, primaryItem?.macId) {
        primaryItem?.let { p -> snapshot.engine.macs.firstOrNull { it.id == p.macId } }
    }
    val isMacOffline = macState?.link == MacLink.MAC_OFFLINE || macState?.link == MacLink.BROKER_DOWN
    val isMacOnline = !isMacOffline

    val (prevNeighbor, nextNeighbor) = remember(snapshot.orderedRows, rowId) {
        snapshot.neighbors(rowId)
    }
    var lastNextNeighbor by remember(rowId) { mutableStateOf<String?>(null) }
    if (row != null) {
        lastNextNeighbor = nextNeighbor
    }

    // Track active request viewing & mark seen / prioritized
    DisposableEffect(primaryItem?.id, row?.id) {
        if (primaryItem != null) {
            appStore.setViewingRequest(primaryItem.id)
            row?.anchor?.sessionKey?.let { sKey ->
                appStore.setOpenVisit(
                    NoteVisit(
                        key = sKey,
                        admittedIds = row.members.map { it.id }.toSet(),
                        reservedQuestion = row.question,
                    ),
                )
            }
        }
        onDispose {
            appStore.setViewingRequest(null)
            appStore.setOpenVisit(null)
        }
    }

    LaunchedEffect(row?.members?.map { it.id }) {
        val currentRow = row ?: return@LaunchedEffect
        for (member in currentRow.members) {
            if (member.unread) {
                runCatching { backend.markSeen(member.macId, member.requestId) }
            }
            if (member.view == null) {
                runCatching { backend.prioritizeRequest(member.macId, member.requestId) }
            }
        }
    }

    // Composer state (restored from DraftStore when present)
    val questions = ask?.questions.orEmpty()
    var questionItems by remember(primaryItem?.id, questions.size) {
        mutableStateOf(List(questions.size) { QuestionComposerItem() })
    }
    var selectedTodoIds by remember(primaryItem?.id) { mutableStateOf(emptySet<String>()) }
    var annotations by remember(primaryItem?.id) { mutableStateOf(emptyList<MessageAnnotationDraft>()) }
    val attachmentAnnotations = remember(primaryItem?.id) {
        mutableStateMapOf<String, AttachmentAnnotationGroup>()
    }
    val noteReplies = remember(row?.id) { mutableStateMapOf<String, String>() }
    var editingNoteId by remember(row?.id) { mutableStateOf<String?>(null) }

    var confirmSelectedIndex by remember(primaryItem?.id, confirm?.defaultIndex) {
        mutableStateOf(confirm?.defaultIndex)
    }
    var confirmInputText by remember(primaryItem?.id) { mutableStateOf("") }
    var directive by remember(primaryItem?.id) { mutableStateOf<AnswerDirectiveChoice?>(null) }

    // DraftStore restore once on request open
    LaunchedEffect(primaryItem?.id, questions.size) {
        val item = primaryItem ?: return@LaunchedEffect
        if (draftStore == null || ask == null) return@LaunchedEffect
        val restored = withContext(Dispatchers.IO) {
            RequestComposerLogic.restoreDraftFromStore(draftStore, item.id, questions.size)
        } ?: return@LaunchedEffect
        questionItems = restored.items.take(questions.size).let { list ->
            if (list.size < questions.size) list + List(questions.size - list.size) { QuestionComposerItem() }
            else list
        }
        selectedTodoIds = restored.selectedTodoIds
        annotations = restored.annotations
        attachmentAnnotations.clear()
        attachmentAnnotations.putAll(restored.attachmentAnnotations)
    }

    // DraftStore auto-save when composer state mutates
    LaunchedEffect(primaryItem?.id, questionItems, selectedTodoIds, annotations, attachmentAnnotations.toMap()) {
        val item = primaryItem ?: return@LaunchedEffect
        if (draftStore == null || ask == null || ask.isNote) return@LaunchedEffect
        RequestComposerLogic.saveDraftToStore(
            draftStore = draftStore,
            requestKey = item.id,
            items = questionItems,
            selectedTodoIds = selectedTodoIds,
            annotations = annotations,
            attachmentAnnotations = attachmentAnnotations.toMap(),
        )
    }

    // UI state & modals
    val lazyListState = rememberLazyListState()
    val webController = remember(primaryItem?.id) { WebMarkdownController() }
    val webFindState by webController.findController.state.collectAsState()
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCaseSensitive by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var showSessionInfo by remember { mutableStateOf(false) }
    var showAnnotationList by remember { mutableStateOf(false) }
    var pendingAnnotationSelection by remember { mutableStateOf<WebNoteSelection?>(null) }
    var editingMessageAnnotation by remember { mutableStateOf<MessageAnnotationDraft?>(null) }
    var activeWideBlock by remember { mutableStateOf<WideBlockItem?>(null) }
    var activeLinkPrompt by remember { mutableStateOf<LinkPromptTarget?>(null) }
    var activeGalleryStartAssetId by remember { mutableStateOf<String?>(null) }
    var activeReplyGalleryTarget by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var activeFileViewer by remember { mutableStateOf<Pair<AssetRef, Int>?>(null) }
    var showCancelConfirm by remember { mutableStateOf(false) }
    var showRemoveOfflineConfirm by remember { mutableStateOf(false) }
    var showWakeConfirmForNoteId by remember { mutableStateOf<String?>(null) }
    var isTyping by remember { mutableStateOf(false) }
    var focusedQuestionIndex by remember(primaryItem?.id) { mutableIntStateOf(0) }
    var reachedLastQuestion by remember(primaryItem?.id) { mutableStateOf(questions.size <= 1) }
    var flashingQuestionIndex by remember { mutableStateOf<Int?>(null) }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var submittingLocal by remember { mutableStateOf(false) }

    // Incoming image download caches for ImageGalleryDialog (preview-first + Original)
    val imagePreviewFiles = remember(primaryItem?.id) { mutableStateMapOf<String, File>() }
    val imageOriginalFiles = remember(primaryItem?.id) { mutableStateMapOf<String, File>() }
    val imageDownloadStates = remember(primaryItem?.id) { mutableStateMapOf<String, OriginalDownloadState>() }

    // Inline project todos
    var projectTodos by remember(primaryItem?.id) { mutableStateOf<List<TodoItem>>(emptyList()) }
    LaunchedEffect(primaryItem?.id, macState?.caps?.todos, ask?.selectOnly, ask?.listsTodoQueue) {
        val item = primaryItem ?: return@LaunchedEffect
        val curAsk = item.view?.ask ?: return@LaunchedEffect
        if (macState?.caps?.todos != true || !item.hasProject) return@LaunchedEffect
        if (curAsk.isNote || (curAsk.selectOnly && !curAsk.listsTodoQueue)) return@LaunchedEffect
        runCatching {
            val loaded = backend.todoList(item.macId, item.summary.project.key)
            if (loaded.found) projectTodos = loaded.pending
        }
    }

    // Upward Session History state
    var historyState by remember(primaryItem?.id) { mutableStateOf(SessionHistoryUiState()) }
    fun loadMoreSessionHistory() {
        val item = primaryItem ?: return
        val agentKey = item.view?.agentKey ?: return
        if (historyState.loading || (!historyState.hasMore && historyState.loadedOnce)) return
        scope.launch {
            val beforeMs = historyState.exchanges.firstOrNull()?.at ?: item.createdAtMs
            val beforeId = historyState.exchanges.firstOrNull()?.id
            val prevFirstIndex = lazyListState.firstVisibleItemIndex
            val prevFirstOffset = lazyListState.firstVisibleItemScrollOffset
            historyState = historyState.copy(loading = true, error = null)
            try {
                val page = backend.sessionHistory(
                    macId = item.macId,
                    agentKey = agentKey,
                    beforeMs = beforeMs,
                    beforeId = beforeId,
                    limit = Wire.SESSION_HISTORY_PAGE,
                )
                val existingIds = historyState.exchanges.map { it.id }.toSet()
                val newlyPrepended = page.items.filterNot { it.id in existingIds }.sortedBy { it.at }
                historyState = historyState.copy(
                    exchanges = newlyPrepended + historyState.exchanges,
                    loading = false,
                    loadedOnce = true,
                    hasMore = page.more,
                    error = null,
                )
                // Preserve scroll offset so the current request never jumps when older items prepend.
                if (newlyPrepended.isNotEmpty() && prevFirstIndex > 0) {
                    lazyListState.scrollToItem(prevFirstIndex + newlyPrepended.size, prevFirstOffset)
                }
            } catch (t: Throwable) {
                historyState = historyState.copy(
                    loading = false,
                    error = t.message ?: context.getString(R.string.req_history_load_failed),
                )
            }
        }
    }

    // Track whether the user has scrolled above the CurrentRequestDivider
    val currentRequestItemIndex = historyState.exchanges.size + (if (view?.agentKey != null) 1 else 0)
    val showReturnCapsule by remember(currentRequestItemIndex, historyState.exchanges.size) {
        derivedStateOf {
            historyState.exchanges.isNotEmpty() &&
                lazyListState.firstVisibleItemIndex < (currentRequestItemIndex - 1).coerceAtLeast(0)
        }
    }

    // Track whether the last question has been scrolled into view
    LaunchedEffect(lazyListState.layoutInfo.visibleItemsInfo, questions.size) {
        if (questions.size <= 1) {
            reachedLastQuestion = true
        } else {
            val lastKey = "question-${questions.lastIndex}"
            if (lazyListState.layoutInfo.visibleItemsInfo.any { it.key == lastKey }) {
                reachedLastQuestion = true
            }
        }
    }

    // Pause EndedStateBanner countdown when user is typing or any modal/annotator is open
    val hasAnyModalOpen = showSessionInfo ||
        showAnnotationList ||
        pendingAnnotationSelection != null ||
        editingMessageAnnotation != null ||
        activeWideBlock != null ||
        activeLinkPrompt != null ||
        activeGalleryStartAssetId != null ||
        activeReplyGalleryTarget != null ||
        activeFileViewer != null ||
        showCancelConfirm ||
        showRemoveOfflineConfirm ||
        showWakeConfirmForNoteId != null

    val endedBanner = snapshot.endedBanner?.takeIf { b ->
        row?.members?.any { it.macId == b.macId && it.requestId == b.requestId } == true
    }

    LaunchedEffect(isTyping, hasAnyModalOpen, endedBanner) {
        if (RequestComposerLogic.shouldPauseEndedCountdown(isTyping, hasAnyModalOpen, false, endedBanner)) {
            appStore.pauseEndedCountdownToStay()
        }
    }

    // Auto-advance when EndedStateBanner countdown hits 0
    LaunchedEffect(endedBanner?.remainingSecs, endedBanner?.staying, autoAdvance) {
        val b = endedBanner ?: return@LaunchedEffect
        if (autoAdvance && !b.staying && b.remainingSecs <= 0) {
            if (nextNeighbor != null) onSelectNeighbor(nextNeighbor) else onBack()
        }
    }

    // SentReceipt overlay & automatic advance after brief confirmation.
    // Matches via rowId or remembered lastPrimaryItem because submitting removes the item from inbox
    // before SentReceiptPage renders.
    val sentReceipt = snapshot.sentReceipt?.takeIf { r ->
        matchesSentReceiptForRow(rowId = rowId, primaryItem = effectivePrimaryItem, receipt = r)
    }
    LaunchedEffect(sentReceipt) {
        if (sentReceipt != null) {
            delay(750L)
            appStore.clearSentReceipt()
            val advanceTarget = nextNeighbor
                ?: lastNextNeighbor?.takeIf { id -> snapshot.orderedRows.any { it.id == id } }
            if (autoAdvance && advanceTarget != null) {
                onSelectNeighbor(advanceTarget)
            } else {
                onBack()
            }
        }
    }

    // Photo, video, camera & file pickers targeting a specific question index
    var activePickerQuestionIndex by remember { mutableIntStateOf(0) }
    var pendingCameraCapture by remember { mutableStateOf<Pair<File, Uri>?>(null) }

    fun stagePickedUris(uris: List<Uri>, isVisualMedia: Boolean) {
        if (uris.isEmpty()) return
        val qIdx = activePickerQuestionIndex.coerceIn(0, (questions.size - 1).coerceAtLeast(0))
        scope.launch {
            val currentList = questionItems.getOrNull(qIdx)?.attachments.orEmpty().toMutableList()
            for (uri in uris) {
                if (currentList.size >= MAX_REPLY_ATTACHMENTS) break
                val resolvedName = withContext(Dispatchers.IO) {
                    MediaAttachmentHelper.resolveDisplayName(context, uri)
                }
                val resolvedMime = withContext(Dispatchers.IO) {
                    MediaAttachmentHelper.resolveMimeType(context, uri, resolvedName)
                }
                val isVideo = resolvedMime.startsWith("video/", ignoreCase = true)
                val isImage = !isVideo && (isVisualMedia || resolvedMime.startsWith("image/", ignoreCase = true))

                if (isVideo) {
                    when (val res = withContext(Dispatchers.IO) { MediaAttachmentHelper.prepareVideoAttachment(context, uri) }) {
                        is VideoPreparationResult.Ready -> {
                            val prep = res.attachment
                            currentList.add(
                                StagedReplyAttachment(
                                    id = UUID.randomUUID().toString(),
                                    name = prep.name,
                                    mime = prep.mimeType,
                                    size = prep.data.size.toLong(),
                                    isImage = false,
                                    bytes = prep.data,
                                ),
                            )
                        }
                        is VideoPreparationResult.ExceedsBudget -> {
                            snackbarHostState.showSnackbar(
                                context.getString(DesignR.string.this_video_may_exceed_10_mb_after_compression_trim_a60c78),
                            )
                        }
                        is VideoPreparationResult.Unreadable -> {
                            snackbarHostState.showSnackbar(
                                context.getString(DesignR.string.this_video_could_not_be_read_or_prepared_choose_a9cf81),
                            )
                        }
                    }
                } else {
                    val res = withContext(Dispatchers.IO) {
                        if (isImage) MediaAttachmentHelper.prepareImageAttachment(context, uri)
                        else MediaAttachmentHelper.readBoundedFile(context, uri)
                    }
                    when (res) {
                        is MediaReadResult.Success -> {
                            val prep = res.attachment
                            currentList.add(
                                StagedReplyAttachment(
                                    id = UUID.randomUUID().toString(),
                                    name = prep.name,
                                    mime = prep.mimeType,
                                    size = prep.data.size.toLong(),
                                    isImage = isImage || prep.mimeType.startsWith("image/", ignoreCase = true),
                                    bytes = prep.data,
                                ),
                            )
                        }
                        is MediaReadResult.TooLarge -> {
                            snackbarHostState.showSnackbar(
                                context.getString(DesignR.string.that_file_is_too_large_limit_10_mb),
                            )
                        }
                        is MediaReadResult.Unreadable -> {
                            snackbarHostState.showSnackbar(res.reason)
                        }
                    }
                }
            }
            if (qIdx in questionItems.indices) {
                questionItems = questionItems.toMutableList().also { list ->
                    list[qIdx] = list[qIdx].copy(attachments = currentList)
                }
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(MAX_REPLY_ATTACHMENTS),
    ) { uris -> stagePickedUris(uris, isVisualMedia = true) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { captured ->
        val pending = pendingCameraCapture
        pendingCameraCapture = null
        if (captured && pending != null) {
            val (file, uri) = pending
            stagePickedUris(listOf(uri), isVisualMedia = true)
            scope.launch(Dispatchers.IO) {
                // Allow staging to read the captured image before cleaning up temp storage.
                delay(2_000L)
                runCatching { file.delete() }
            }
        } else {
            pending?.first?.let { runCatching { it.delete() } }
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> stagePickedUris(uris, isVisualMedia = false) }

    fun launchCameraForQuestion(qIdx: Int) {
        activePickerQuestionIndex = qIdx
        val captureTarget = runCatching {
            val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
            val file = File(dir, "photo_${UUID.randomUUID()}.jpg")
            val uri = ExternalFileOpener.contentUriForFile(context, file)
            file to uri
        }.getOrNull()
        if (captureTarget == null) {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.req_camera_unavailable))
            }
            return
        }
        pendingCameraCapture = captureTarget
        runCatching {
            cameraLauncher.launch(captureTarget.second)
        }.onFailure {
            pendingCameraCapture = null
            runCatching { captureTarget.first.delete() }
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.req_camera_unavailable))
            }
        }
    }

    // Unified link handler (WebView & Native)
    val handleLinkClick: (String, WebLinkTarget) -> Unit = { rawUrl, target ->
        when (target) {
            is WebLinkTarget.Todo -> primaryItem?.let { onOpenTodoRef(it.macId, target.todoId) }
            WebLinkTarget.Ignored -> Unit
            is WebLinkTarget.System -> {
                ExternalFileOpener.openExternalUrl(context, rawUrl)
            }
            is WebLinkTarget.ExternalBrowser, is WebLinkTarget.ExternalApp -> {
                activeLinkPrompt = linkPromptTargetFor(rawUrl)
            }
        }
    }

    // Submit answer / quick-reply / confirm / note
    fun submitAsk(overrideQuickReply: String? = null) {
        val item = primaryItem ?: return
        val curAsk = item.view?.ask ?: return
        if (submittingLocal) return
        scope.launch {
            submittingLocal = true
            try {
                val effectiveItems = if (overrideQuickReply != null) {
                    questions.indices.map { idx ->
                        val cur = questionItems.getOrNull(idx) ?: QuestionComposerItem()
                        if (RequestComposerLogic.isQuestionAnswered(questions[idx], cur)) cur
                        else cur.copy(text = overrideQuickReply)
                    }
                } else {
                    questionItems
                }

                // Upload all staged attachments sequentially with progress reporting
                val allAttachments = effectiveItems.flatMap { it.attachments }
                val uploadedMap = LinkedHashMap<String, Pair<String, Boolean>>()
                if (allAttachments.isNotEmpty()) {
                    allAttachments.forEachIndexed { idx, att ->
                        val bytes = att.bytes ?: att.localFile?.readBytes() ?: return@forEachIndexed
                        val uploadId = backend.upload(
                            macId = item.macId,
                            requestId = item.requestId,
                            source = UploadSource(
                                name = att.name,
                                mime = att.mime,
                                data = bytes,
                                isImage = att.isImage,
                                draftAttachmentId = att.id,
                            ),
                        ) { p ->
                            uploadProgress = ((idx + p) / allAttachments.size).toFloat()
                        }
                        uploadedMap[att.id] = uploadId to att.isImage
                    }
                    uploadProgress = null
                }

                val wireAnswers = RequestComposerLogic.buildAnswerItems(questions, effectiveItems, uploadedMap)
                val wireAnnotations = annotations.map { it.toWireItem() }
                val wireAttAnnotations = RequestComposerLogic.buildAttachmentAnnotationGroups(
                    incomingGroups = attachmentAnnotations,
                    questionItems = effectiveItems,
                    uploadedIdsByAttachmentId = uploadedMap,
                )

                // Also acknowledge any folded notes on the same session page
                if (row.notes.isNotEmpty() && row.question != null) {
                    for (note in row.notes) {
                        val replyText = noteReplies[note.id]?.trim().orEmpty()
                        runCatching {
                            backend.submitAnswer(
                                macId = note.macId,
                                requestId = note.requestId,
                                action = "submit",
                                answers = if (replyText.isNotEmpty()) {
                                    listOf(com.naituw.humaninloop.protocol.AnswerItem(q = 0, text = replyText))
                                } else emptyList(),
                            )
                        }
                    }
                }

                backend.submitAnswer(
                    macId = item.macId,
                    requestId = item.requestId,
                    action = "submit",
                    answers = wireAnswers,
                    todoIds = selectedTodoIds.toList(),
                    directive = directive?.wire,
                    annotations = wireAnnotations,
                    attachmentAnnotations = wireAttAnnotations,
                )
                draftStore?.removeDraftInBackground(item.id)
                appStore.recordSentReceipt(item.macId, item.requestId, item.displayTitle)
            } catch (t: Throwable) {
                snackbarHostState.showSnackbar(t.message ?: context.getString(R.string.req_submit_answer_failed))
            } finally {
                uploadProgress = null
                submittingLocal = false
            }
        }
    }

    fun submitNotesOnly(wakeConfirmed: Boolean = false) {
        val currentRow = row ?: return
        val primary = primaryItem ?: return
        val needsWake = currentRow.notes.any { n ->
            val hasText = !noteReplies[n.id].isNullOrBlank() || (n.id == primary.id && annotations.isNotEmpty())
            hasText && n.view?.ask?.noteReplyMode == NoteReplyMode.WAKE
        }
        if (needsWake && !wakeConfirmed) {
            showWakeConfirmForNoteId = primary.id
            return
        }
        scope.launch {
            submittingLocal = true
            try {
                for (note in currentRow.notes) {
                    val replyText = noteReplies[note.id]?.trim().orEmpty()
                    val noteAnns = if (note.id == primary.id) annotations.map { it.toWireItem() } else emptyList()
                    backend.submitAnswer(
                        macId = note.macId,
                        requestId = note.requestId,
                        action = "submit",
                        answers = if (replyText.isNotEmpty()) {
                            listOf(com.naituw.humaninloop.protocol.AnswerItem(q = 0, text = replyText))
                        } else emptyList(),
                        annotations = noteAnns,
                        wake = wakeConfirmed,
                    )
                }
                appStore.recordSentReceipt(primary.macId, primary.requestId, primary.displayTitle)
            } catch (t: Throwable) {
                snackbarHostState.showSnackbar(t.message ?: context.getString(R.string.req_ack_note_failed))
            } finally {
                submittingLocal = false
            }
        }
    }

    fun submitConfirm() {
        val item = primaryItem ?: return
        val curConfirm = confirm ?: return
        val choiceIdx = confirmSelectedIndex ?: return
        scope.launch {
            submittingLocal = true
            try {
                val inputPayload = if (RequestComposerLogic.isConfirmInputVisible(curConfirm, choiceIdx)) {
                    confirmInputText.trim().takeIf { it.isNotEmpty() }
                } else null
                backend.submitConfirm(
                    macId = item.macId,
                    requestId = item.requestId,
                    wireIndex = choiceIdx,
                    dismiss = false,
                    input = inputPayload,
                )
                appStore.recordSentReceipt(item.macId, item.requestId, item.displayTitle)
            } catch (t: Throwable) {
                snackbarHostState.showSnackbar(t.message ?: context.getString(R.string.req_submit_confirm_failed))
            } finally {
                submittingLocal = false
            }
        }
    }

    // Show SentReceiptPage when just submitted
    if (sentReceipt != null) {
        SentReceiptPage(
            receipt = sentReceipt,
            agentKind = effectivePrimaryItem?.summary?.agent?.kind.orEmpty(),
            projectName = effectivePrimaryItem?.summary?.project?.name.orEmpty(),
        )
        return
    }

    // Missing / already-removed request fallback
    if (row == null || primaryItem == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(DesignR.string.inbox)) },
                    navigationIcon = {
                        if (showBackButton) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                            }
                        }
                    },
                )
            },
        ) { pad ->
            Box(modifier = Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = stringResource(DesignR.string.this_request_has_ended),
                )
            }
        }
        return
    }

    val agentKey = view?.agentKey
    val sessionMark: SessionMarkDisplay? = remember(snapshot.engine.marks, primaryItem.macId, agentKey) {
        if (agentKey == null) null
        else snapshot.engine.marks.mark(primaryItem.macId, agentKey)?.let { m ->
            SessionMarkDisplay(glyph = m.glyph, color = m.color, label = m.label)
        }
    }
    val sessionTimeline = remember(snapshot.titleTimelines, primaryItem.macId, agentKey) {
        agentKey?.let { snapshot.titleTimelines["${primaryItem.macId}|$it"] }
    }
    val canEditMark = agentKey != null && macState?.caps?.sessionMarks == true && isMacOnline
    val totalAnnotationCount = RequestComposerLogic.totalAnnotationCount(
        messageAnnotations = annotations,
        attachmentAnnotations = attachmentAnnotations,
        stagedReplyAttachments = questionItems.flatMap { it.attachments },
    )

    val failedState = row.members.firstNotNullOfOrNull { it.state as? RequestState.Failed }
    val isSendingAny = submittingLocal || row.isSending
    val isNotesOnlyPage = row.question == null && confirm == null && row.notes.isNotEmpty()
    val isDirectAsk = ask != null && !ask.isNote && ask.questions.size == 1 && ask.message.text.isBlank()
    val messageBodyText = when {
        ask == null -> ""
        isDirectAsk -> ask.questions.first().text
        else -> ask.message.text
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                        }
                    }
                },
                title = {
                    Column(
                        modifier = Modifier.clickable { showSessionInfo = true },
                    ) {
                        Text(
                            text = primaryItem.displayTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = primaryItem.summary.project.name.ifBlank { primaryItem.macName },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.secondaryForeground,
                        )
                    }
                },
                actions = {
                    if (prevNeighbor != null || nextNeighbor != null) {
                        IconButton(
                            onClick = { prevNeighbor?.let(onSelectNeighbor) },
                            enabled = prevNeighbor != null,
                            modifier = Modifier.semantics { testTag = "request-prev" },
                        ) {
                            Icon(
                                Icons.Rounded.ChevronLeft,
                                contentDescription = stringResource(DesignR.string.previous_request),
                            )
                        }
                        IconButton(
                            onClick = { nextNeighbor?.let(onSelectNeighbor) },
                            enabled = nextNeighbor != null,
                            modifier = Modifier.semantics { testTag = "request-next" },
                        ) {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = stringResource(DesignR.string.next_request),
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            showFind = !showFind
                            if (!showFind) {
                                findQuery = ""
                                webController.findController.stop()
                            }
                        },
                        modifier = Modifier.semantics { testTag = "request-find-toggle" },
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = stringResource(DesignR.string.find))
                    }
                    Box {
                        IconButton(onClick = { overflowOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(DesignR.string.more))
                        }
                        DropdownMenu(
                            expanded = overflowOpen,
                            onDismissRequest = { overflowOpen = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(DesignR.string.session_info)) },
                                leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                                onClick = {
                                    overflowOpen = false
                                    showSessionInfo = true
                                },
                            )
                            if (agentKey != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.session_history)) },
                                    leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        loadMoreSessionHistory()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.edit_mark_and_title_2e3fe7)) },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    enabled = canEditMark,
                                    onClick = {
                                        overflowOpen = false
                                        onOpenSessionMarkEditor(primaryItem.macId, agentKey)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.view_live_agent)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        onOpenAgent(primaryItem.macId, agentKey)
                                    },
                                )
                                val sid = agentKey.substringAfter(':', "")
                                if (sid.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("${stringResource(DesignR.string.copy)} ${stringResource(DesignR.string.session_id)}") },
                                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                        onClick = {
                                            overflowOpen = false
                                            ClipboardHelper.copyText(context, sid, "Session ID")
                                            scope.launch {
                                                snackbarHostState.showSnackbar(context.getString(R.string.req_copied_session_id))
                                            }
                                        },
                                    )
                                }
                            }
                            HorizontalDivider()
                            if (isMacOffline) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.remove_for_now)) },
                                    leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        showRemoveOfflineConfirm = true
                                    },
                                )
                            } else if (confirm != null && confirm.dismissIndex != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.dismiss)) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = colors.danger) },
                                    onClick = {
                                        overflowOpen = false
                                        scope.launch {
                                            backend.submitConfirm(
                                                macId = primaryItem.macId,
                                                requestId = primaryItem.requestId,
                                                dismiss = true,
                                            )
                                            appStore.recordSentReceipt(primaryItem.macId, primaryItem.requestId, primaryItem.displayTitle)
                                        }
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.cancel_request), color = colors.danger) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = colors.danger) },
                                    onClick = {
                                        overflowOpen = false
                                        showCancelConfirm = true
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            when {
                view == null -> Unit
                confirm != null -> {
                    val isExpired = confirm.expiresAt > 0L && System.currentTimeMillis() >= confirm.expiresAt
                    val canSubmitConfirm = RequestComposerLogic.canSubmitConfirm(
                        confirm = confirm,
                        selectedWireIndex = confirmSelectedIndex,
                        inputText = confirmInputText,
                        macOnline = isMacOnline,
                        isExpired = isExpired,
                    )
                    Surface(
                        color = colors.surface,
                        tonalElevation = 3.dp,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = { submitConfirm() },
                                enabled = canSubmitConfirm && !isSendingAny && endedBanner == null,
                                modifier = Modifier.semantics { testTag = "confirm-submit" },
                            ) {
                                Text(confirm.submitLabel.ifBlank { stringResource(DesignR.string.submit) })
                            }
                        }
                    }
                }
                isNotesOnlyPage -> {
                    val hasAnyNoteDraft = row.notes.any { !noteReplies[it.id].isNullOrBlank() } || totalAnnotationCount > 0
                    val willWake = row.notes.any { it.view?.ask?.noteReplyMode == NoteReplyMode.WAKE }
                    NoteActionBar(
                        isGroup = row.notes.size > 1,
                        hasReplyOrAnnotations = hasAnyNoteDraft,
                        willWake = willWake,
                        isSending = isSendingAny,
                        isOffline = isMacOffline,
                        isEnded = endedBanner != null,
                        onAction = { submitNotesOnly(wakeConfirmed = false) },
                    )
                }
                ask != null -> {
                    val primaryAction = RequestComposerLogic.resolveSendBarAction(
                        questions = questions,
                        items = questionItems,
                        currentQuestionIndex = focusedQuestionIndex,
                        reachedLastQuestion = reachedLastQuestion,
                        directive = directive,
                    )
                    val answeredCount = RequestComposerLogic.answeredCount(questions, questionItems)
                    val selectOnlyMissing = RequestComposerLogic.firstUnansweredSelectOnly(ask, questionItems)
                    val canSubmit = RequestComposerLogic.canSubmitAsk(
                        ask = ask,
                        items = questionItems,
                        selectedTodoIds = selectedTodoIds,
                        annotations = annotations,
                        attachmentAnnotations = attachmentAnnotations,
                        macOnline = isMacOnline,
                    )
                    SmartSendBar(
                        primaryAction = primaryAction,
                        answeredCount = answeredCount,
                        totalQuestions = questions.size,
                        annotationCount = totalAnnotationCount,
                        canSubmit = canSubmit,
                        isSending = isSendingAny,
                        failedReason = failedState?.reason,
                        failedSubmissionId = failedState?.clientMsgId,
                        isOffline = isMacOffline,
                        offlineMacName = primaryItem.macName,
                        isEnded = endedBanner != null,
                        selectOnlyMissingIndex = selectOnlyMissing,
                        quickReplies = ask.quickReplies,
                        directive = directive,
                        supportsAwayDirective = macState?.caps?.away == true,
                        onPrimaryClick = {
                            when (primaryAction) {
                                is SendBarPrimaryAction.NextQuestion -> {
                                    val targetIdx = primaryAction.targetIndex
                                    focusedQuestionIndex = targetIdx
                                    if (targetIdx == questions.lastIndex) reachedLastQuestion = true
                                    scope.launch {
                                        val listIdx = lazyListState.layoutInfo.totalItemsCount - 1
                                        // Scroll to the target question key and trigger brief LandingFlash
                                        val targetItemOffset = (currentRequestItemIndex + 2 + row.notes.size + targetIdx)
                                            .coerceAtMost(listIdx.coerceAtLeast(0))
                                        lazyListState.animateScrollToItem(targetItemOffset)
                                        flashingQuestionIndex = targetIdx
                                        delay(700L)
                                        if (flashingQuestionIndex == targetIdx) flashingQuestionIndex = null
                                    }
                                }
                                is SendBarPrimaryAction.Send -> submitAsk()
                            }
                        },
                        onQuickReply = { replyText -> submitAsk(overrideQuickReply = replyText) },
                        onSelectDirective = { directive = it },
                        onOpenAnnotations = { showAnnotationList = true },
                        onJumpToQuestion = { targetIdx ->
                            focusedQuestionIndex = targetIdx
                            scope.launch {
                                val targetItemOffset = (currentRequestItemIndex + 2 + row.notes.size + targetIdx)
                                    .coerceAtMost((lazyListState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                                lazyListState.animateScrollToItem(targetItemOffset)
                                flashingQuestionIndex = targetIdx
                                delay(700L)
                                if (flashingQuestionIndex == targetIdx) flashingQuestionIndex = null
                            }
                        },
                        onRemoveForNow = { showRemoveOfflineConfirm = true },
                        onRetrySubmission = { id -> scope.launch { runCatching { backend.retrySubmission(id) } } },
                        onDiscardSubmission = { id -> scope.launch { runCatching { backend.discardSubmission(id) } } },
                        onTypingChanged = { isTyping = it },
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
            Column(modifier = Modifier.fillMaxSize()) {
                if (showFind) {
                    FindBar(
                        query = findQuery,
                        onQueryChange = { q ->
                            findQuery = q
                            webController.findController.start(q, findCaseSensitive)
                        },
                        caseSensitive = findCaseSensitive,
                        onCaseSensitiveChange = { cs ->
                            findCaseSensitive = cs
                            webController.findController.start(findQuery, cs)
                        },
                        total = webFindState.totalMatches,
                        position = webFindState.currentIndex?.plus(1),
                        onPrevious = { webController.findController.previous() },
                        onNext = { webController.findController.next() },
                        onDismiss = {
                            showFind = false
                            findQuery = ""
                            webController.findController.stop()
                        },
                    )
                }

                if (endedBanner != null) {
                    EndedStateBanner(
                        banner = endedBanner,
                        hasNextRequest = nextNeighbor != null,
                        autoAdvance = autoAdvance,
                        onStay = { appStore.pauseEndedCountdownToStay() },
                        onAdvanceOrClose = {
                            if (nextNeighbor != null) onSelectNeighbor(nextNeighbor) else onBack()
                        },
                    )
                }

                if (view == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    ReadableWidthContainer(modifier = Modifier.weight(1f)) {
                        LazyColumn(
                            state = lazyListState,
                            contentPadding = PaddingValues(
                                horizontal = AskHumanSpacing.pageMargin,
                                vertical = 12.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(if (endedBanner != null) 0.6f else 1f),
                        ) {
                            // 1. Upward pull-for-history header & earlier exchanges
                            if (agentKey != null) {
                                item(key = "session-history-pull") {
                                    SessionHistoryPullRow(
                                        state = historyState,
                                        onLoadMore = { loadMoreSessionHistory() },
                                    )
                                }
                                items(historyState.exchanges, key = { "hist-${it.id}" }) { exchange ->
                                    SessionExchangeCard(
                                        exchange = exchange,
                                        onOpenPicture = { pic -> activeGalleryStartAssetId = pic.assetId },
                                        onOpenTodoRef = { tid -> onOpenTodoRef(primaryItem.macId, tid) },
                                        onOpenLink = { url -> activeLinkPrompt = linkPromptTargetFor(url) },
                                    )
                                }
                                if (historyState.exchanges.isNotEmpty()) {
                                    item(key = "current-request-divider") {
                                        CurrentRequestDivider()
                                    }
                                }
                            }

                            // 2. Request Header Card
                            item(key = "request-header") {
                                RequestHeaderCard(
                                    item = primaryItem,
                                    mark = sessionMark,
                                    onOpenSessionInfo = { showSessionInfo = true },
                                )
                            }

                            // 3. Folded Notes / Away Reports (when folded with a Question or multiple Notes)
                            val foldedNotes = if (row.question != null || row.notes.size > 1) row.notes else emptyList()
                            items(foldedNotes, key = { "note-${it.id}" }) { noteItem ->
                                val noteInlineConfig = remember(
                                    noteItem.view?.inlineAssets,
                                    imagePreviewFiles.size,
                                    imageOriginalFiles.size,
                                ) {
                                    buildRequestInlineFilesConfig(
                                        inlineAssets = noteItem.view?.inlineAssets.orEmpty(),
                                        fallbackAssets = noteItem.view?.ask?.message?.files.orEmpty(),
                                        attachmentAnnotations = emptyMap(),
                                        previewFiles = imagePreviewFiles,
                                        originalFiles = imageOriginalFiles,
                                        onOpenImage = { img -> activeGalleryStartAssetId = img.assetId },
                                        onOpenFile = { asset -> activeFileViewer = asset to 0 },
                                        onUpgradeImage = { asset ->
                                            scope.launch {
                                                runCatching {
                                                    val viewable = backend.downloadForViewing(noteItem.macId, asset)
                                                    if (viewable.isPreview) {
                                                        imagePreviewFiles[asset.assetId] = viewable.file
                                                        imageDownloadStates.putIfAbsent(asset.assetId, OriginalDownloadState.Idle)
                                                    } else {
                                                        imageOriginalFiles[asset.assetId] = viewable.file
                                                        imageDownloadStates[asset.assetId] = OriginalDownloadState.NotNeeded
                                                    }
                                                }
                                            }
                                        },
                                    )
                                }
                                NoteVisitCard(
                                    noteItem = noteItem,
                                    isGrouped = row.isGroup,
                                    replyText = noteReplies[noteItem.id].orEmpty(),
                                    isEditingReply = editingNoteId == noteItem.id,
                                    onStartEditReply = { editingNoteId = noteItem.id },
                                    onReplyTextChange = { noteReplies[noteItem.id] = it },
                                    onClearReply = { noteReplies.remove(noteItem.id) },
                                    onMarkReceived = {
                                        scope.launch {
                                            runCatching {
                                                backend.submitAnswer(
                                                    macId = noteItem.macId,
                                                    requestId = noteItem.requestId,
                                                    action = "submit",
                                                    answers = emptyList(),
                                                )
                                            }
                                        }
                                    },
                                    onOpenImageAttachment = { img -> activeGalleryStartAssetId = img.assetId },
                                    onOpenFileAttachment = { f, idx -> activeFileViewer = f to idx },
                                    onOpenWideBlock = { wb -> activeWideBlock = wb },
                                    onLinkClick = handleLinkClick,
                                    onTypingChanged = { isTyping = it },
                                    inlineFilesConfig = noteInlineConfig,
                                )
                            }

                            // 4. Main Confirm OR Ask Body & Questions
                            if (confirm != null) {
                                item(key = "confirm-content") {
                                    ConfirmRequestContent(
                                        confirm = confirm,
                                        selectedWireIndex = confirmSelectedIndex,
                                        inputText = confirmInputText,
                                        webController = webController,
                                        onSelectChoice = { confirmSelectedIndex = it },
                                        onInputChange = { confirmInputText = it },
                                        onTypingChanged = { isTyping = it },
                                        onOpenWideBlock = { activeWideBlock = it },
                                        onLinkClick = handleLinkClick,
                                    )
                                }
                            } else if (ask != null && (!ask.isNote || foldedNotes.isEmpty())) {
                                // Message body card
                                if (messageBodyText.isNotBlank() || ask.message.files.isNotEmpty()) {
                                    item(key = "message-card") {
                                        val pendingAnchor = pendingAnnotationSelection?.let {
                                            WebNoteAnchor(it.start, it.end)
                                        }
                                        val messageInlineFilesConfig = remember(
                                            view.inlineAssets,
                                            ask.message.files,
                                            attachmentAnnotations.toMap(),
                                            imagePreviewFiles.size,
                                            imageOriginalFiles.size,
                                        ) {
                                            buildRequestInlineFilesConfig(
                                                inlineAssets = view.inlineAssets,
                                                fallbackAssets = ask.message.files,
                                                attachmentAnnotations = attachmentAnnotations,
                                                previewFiles = imagePreviewFiles,
                                                originalFiles = imageOriginalFiles,
                                                onOpenImage = { img -> activeGalleryStartAssetId = img.assetId },
                                                onOpenFile = { asset -> activeFileViewer = asset to 0 },
                                                onUpgradeImage = { asset ->
                                                    scope.launch {
                                                        runCatching {
                                                            val viewable = backend.downloadForViewing(primaryItem.macId, asset)
                                                            if (viewable.isPreview) {
                                                                imagePreviewFiles[asset.assetId] = viewable.file
                                                                imageDownloadStates.putIfAbsent(asset.assetId, OriginalDownloadState.Idle)
                                                            } else {
                                                                imageOriginalFiles[asset.assetId] = viewable.file
                                                                imageDownloadStates[asset.assetId] = OriginalDownloadState.NotNeeded
                                                            }
                                                            webController.refreshInlineImage(asset.assetId)
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                        RequestMessageCard(
                                            requestView = view,
                                            bodyText = messageBodyText,
                                            isMarkdown = ask.isMarkdown,
                                            isNote = ask.isNote,
                                            isAwayReport = ask.awayReport,
                                            annotatable = ask.annotatable && endedBanner == null,
                                            annotations = annotations,
                                            pendingAnchor = pendingAnchor,
                                            attachmentAnnotations = attachmentAnnotations,
                                            inlineFilesConfig = messageInlineFilesConfig,
                                            webController = webController,
                                            onAddAnnotation = { sel ->
                                                if (annotations.size < MAX_MESSAGE_ANNOTATIONS) {
                                                    pendingAnnotationSelection = sel
                                                }
                                            },
                                            onEditAnnotation = { noteId ->
                                                editingMessageAnnotation = annotations.firstOrNull { it.id == noteId }
                                            },
                                            onOpenWideBlock = { activeWideBlock = it },
                                            onLinkClick = handleLinkClick,
                                            onOpenImageAttachment = { img -> activeGalleryStartAssetId = img.assetId },
                                            onOpenFileAttachment = { f, idx -> activeFileViewer = f to idx },
                                        )
                                    }
                                }

                                // Question cards
                                if (!ask.isNote) {
                                    items(questions.indices.toList(), key = { "question-$it" }) { qIdx ->
                                        val question = questions[qIdx]
                                        val qItem = questionItems.getOrNull(qIdx) ?: QuestionComposerItem()
                                        QuestionCard(
                                            questionIndex = qIdx,
                                            totalQuestions = questions.size,
                                            question = question,
                                            item = qItem,
                                            singleSelect = ask.single,
                                            selectOnly = ask.selectOnly,
                                            isDirectAsk = isDirectAsk,
                                            flashing = flashingQuestionIndex == qIdx,
                                            uploadProgress = uploadProgress,
                                            onToggleOption = { optIdx ->
                                                focusedQuestionIndex = qIdx
                                                questionItems = questionItems.toMutableList().also { list ->
                                                    val cur = list[qIdx]
                                                    list[qIdx] = cur.copy(
                                                        selected = RequestComposerLogic.toggleOptionSelection(
                                                            current = cur.selected,
                                                            optionIndex = optIdx,
                                                            singleSelect = ask.single,
                                                        ),
                                                    )
                                                }
                                            },
                                            onTextChange = { nextText ->
                                                focusedQuestionIndex = qIdx
                                                if (nextText.length <= Wire.MAX_ANSWER_TEXT_CHARS) {
                                                    questionItems = questionItems.toMutableList().also { list ->
                                                        list[qIdx] = list[qIdx].copy(text = nextText)
                                                    }
                                                }
                                            },
                                            onFocusChange = { focused ->
                                                isTyping = focused
                                                if (focused) focusedQuestionIndex = qIdx
                                            },
                                            onTakePhoto = {
                                                launchCameraForQuestion(qIdx)
                                            },
                                            onPickPhotos = {
                                                activePickerQuestionIndex = qIdx
                                                photoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                                )
                                            },
                                            onPickFiles = {
                                                activePickerQuestionIndex = qIdx
                                                filePickerLauncher.launch(arrayOf("*/*"))
                                            },
                                            onAnnotateReplyImage = { att ->
                                                activeReplyGalleryTarget = qIdx to att.id
                                            },
                                            onRemoveAttachment = { attId ->
                                                questionItems = questionItems.toMutableList().also { list ->
                                                    list[qIdx] = list[qIdx].copy(
                                                        attachments = list[qIdx].attachments.filterNot { it.id == attId },
                                                    )
                                                }
                                            },
                                        )
                                    }

                                    // Inline Todos picker card (TodoPickCard / TodoQueueRows)
                                    if (projectTodos.isNotEmpty() || ask.listsTodoQueue) {
                                        item(key = "inline-todos") {
                                            InlineTodoPickCard(
                                                todos = projectTodos,
                                                selectedTodoIds = selectedTodoIds,
                                                inlineExpanded = ask.listsTodoQueue,
                                                singleSelect = ask.todoQueue && !ask.whatsNext,
                                                onToggleTodo = { tid ->
                                                    selectedTodoIds = if (ask.todoQueue && !ask.whatsNext) {
                                                        if (tid in selectedTodoIds) emptySet() else setOf(tid)
                                                    } else {
                                                        if (tid in selectedTodoIds) selectedTodoIds - tid else selectedTodoIds + tid
                                                    }
                                                },
                                                onCompleteTodo = { todo ->
                                                    val previous = projectTodos
                                                    projectTodos = projectTodos.filterNot { it.id == todo.id }
                                                    selectedTodoIds = selectedTodoIds - todo.id
                                                    scope.launch {
                                                        val res = snackbarHostState.showSnackbar(
                                                            message = context.getString(
                                                                DesignR.string.completed_arg,
                                                                todo.text.take(40),
                                                            ),
                                                            actionLabel = context.getString(DesignR.string.undo),
                                                            duration = SnackbarDuration.Short,
                                                        )
                                                        if (res == SnackbarResult.ActionPerformed) {
                                                            projectTodos = previous
                                                        } else {
                                                            runCatching {
                                                                backend.todoApply(
                                                                    primaryItem.macId,
                                                                    TodoOperation(
                                                                        clientMsgId = UUID.randomUUID().toString(),
                                                                        id = primaryItem.summary.project.key,
                                                                        op = "done",
                                                                        todoId = todo.id,
                                                                    ),
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                                onDeleteTodo = { todo ->
                                                    projectTodos = projectTodos.filterNot { it.id == todo.id }
                                                    selectedTodoIds = selectedTodoIds - todo.id
                                                    scope.launch {
                                                        runCatching {
                                                            backend.todoApply(
                                                                primaryItem.macId,
                                                                TodoOperation(
                                                                    clientMsgId = UUID.randomUUID().toString(),
                                                                    id = primaryItem.summary.project.key,
                                                                    op = "remove",
                                                                    todoId = todo.id,
                                                                ),
                                                            )
                                                        }
                                                    }
                                                },
                                                onAddTodo = { text ->
                                                    scope.launch {
                                                        runCatching {
                                                            val ack = backend.todoApply(
                                                                primaryItem.macId,
                                                                TodoOperation(
                                                                    clientMsgId = UUID.randomUUID().toString(),
                                                                    id = primaryItem.summary.project.key,
                                                                    op = "add",
                                                                    text = text,
                                                                ),
                                                            )
                                                            ack.list?.pending?.let { projectTodos = it }
                                                        }
                                                    }
                                                },
                                                onTypingChanged = { isTyping = it },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating "Back to current request" pill when scrolled up into session history
            if (showReturnCapsule) {
                SessionReturnCapsule(
                    onClick = {
                        scope.launch { lazyListState.animateScrollToItem(currentRequestItemIndex) }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp),
                )
            }
        }
    }

    // ---- Modals, Sheets & Full-Screen Viewers ----

    if (showSessionInfo) {
        SessionInfoSheet(
            item = primaryItem,
            mark = sessionMark,
            timeline = sessionTimeline,
            canEditMark = canEditMark,
            onDismiss = { showSessionInfo = false },
            onOpenLiveAgent = onOpenAgent,
            onEditMarkAndTitle = onOpenSessionMarkEditor,
        )
    }

    val addSel = pendingAnnotationSelection
    if (addSel != null) {
        AnnotationEditorDialog(
            quote = addSel.quote,
            initialNote = "",
            isEditing = false,
            onSave = { noteText ->
                val nextId = (annotations.maxOfOrNull { it.id } ?: 0) + 1
                annotations = annotations + MessageAnnotationDraft(
                    id = nextId,
                    start = addSel.start,
                    end = addSel.end,
                    quote = addSel.quote,
                    note = noteText,
                )
                webController.clearSelection()
                pendingAnnotationSelection = null
            },
            onDelete = null,
            onDismiss = {
                webController.clearSelection()
                pendingAnnotationSelection = null
            },
        )
    }

    val editAnn = editingMessageAnnotation
    if (editAnn != null) {
        AnnotationEditorDialog(
            quote = editAnn.quote,
            initialNote = editAnn.note,
            isEditing = true,
            onSave = { updatedNote ->
                annotations = annotations.map { if (it.id == editAnn.id) it.copy(note = updatedNote) else it }
                editingMessageAnnotation = null
            },
            onDelete = {
                annotations = annotations.filterNot { it.id == editAnn.id }
                editingMessageAnnotation = null
            },
            onDismiss = { editingMessageAnnotation = null },
        )
    }

    if (showAnnotationList) {
        AnnotationListSheet(
            messageAnnotations = annotations,
            attachmentAnnotations = attachmentAnnotations,
            onRevealMessageAnnotation = { noteId ->
                scope.launch { webController.revealNote(noteId) }
            },
            onEditMessageAnnotation = { ann ->
                showAnnotationList = false
                editingMessageAnnotation = ann
            },
            onDeleteMessageAnnotation = { noteId ->
                annotations = annotations.filterNot { it.id == noteId }
            },
            onDeleteAttachmentGroup = { key ->
                attachmentAnnotations.remove(key)
            },
            onDismiss = { showAnnotationList = false },
        )
    }

    // Wide Block Viewer Dialog (Tables, Code, Mermaid, Inline HTML with annotations!)
    val wb = activeWideBlock
    if (wb != null) {
        val htmlContent = wb.content as? WideBlockContent.Html
        val htmlBlockIdx = htmlContent?.blockIndex
        val htmlTargetKey = htmlBlockIdx?.let { "inline-html:$it" }
        val htmlGroup = htmlTargetKey?.let { attachmentAnnotations[it] as? AttachmentAnnotationGroup.Html }
        val webHtmlEntries = remember(htmlGroup) {
            htmlGroup?.entries?.map { it.toWebHtmlEntry(htmlGroup.viewport) }.orEmpty()
        }
        WideBlockViewerDialog(
            item = wb,
            onDismiss = { activeWideBlock = null },
            darkTheme = colors.isDark,
            allowsHtmlAnnotations = ask?.annotatable == true && htmlBlockIdx != null && endedBanner == null,
            htmlEntries = webHtmlEntries,
            canAddHtmlAnnotation = webHtmlEntries.size < MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET,
            onAddHtmlAnnotation = { payload, viewport, note ->
                if (htmlBlockIdx != null && htmlTargetKey != null) {
                    val cur = htmlGroup?.entries.orEmpty()
                    val nextNum = (cur.maxOfOrNull { it.number } ?: 0) + 1
                    val entry = ProtocolHtmlEntry(
                        number = nextNum,
                        payload = payload.toProtocolHtmlKind(),
                        note = note?.trim()?.takeIf { it.isNotEmpty() },
                    )
                    attachmentAnnotations[htmlTargetKey] = AttachmentAnnotationGroup.Html(
                        target = AttachmentAnnotationTarget.InlineHtml(blockIndex = htmlBlockIdx, label = wb.title),
                        viewport = viewport?.toProtocolViewport() ?: htmlGroup?.viewport,
                        entries = cur + entry,
                    )
                }
            },
            onUpdateHtmlAnnotationNote = { number, note ->
                if (htmlBlockIdx != null && htmlTargetKey != null && htmlGroup != null) {
                    attachmentAnnotations[htmlTargetKey] = htmlGroup.copy(
                        entries = htmlGroup.entries.map {
                            if (it.number == number) it.copy(note = note?.trim()?.takeIf { s -> s.isNotEmpty() }) else it
                        },
                    )
                }
            },
            onDeleteHtmlAnnotation = { number ->
                if (htmlBlockIdx != null && htmlTargetKey != null && htmlGroup != null) {
                    val remaining = htmlGroup.entries.filterNot { it.number == number }
                        .mapIndexed { idx, e -> e.copy(number = idx + 1) }
                    if (remaining.isEmpty()) attachmentAnnotations.remove(htmlTargetKey)
                    else attachmentAnnotations[htmlTargetKey] = htmlGroup.copy(entries = remaining)
                }
            },
            onLinkClick = handleLinkClick,
        )
    }

    // Incoming Image Gallery Dialog (preview-first + Original download + vector Box/Arrow/Pin marks!)
    val galleryStartId = activeGalleryStartAssetId
    if (galleryStartId != null) {
        val allIncomingImages = remember(view, historyState.exchanges) {
            val fromAsk = view?.ask?.message?.files.orEmpty().filter { it.isImage || it.mime.startsWith("image/") }
            val fromInline = view?.inlineAssets.orEmpty().mapNotNull { it.asset }.filter { it.isImage }
            val fromHistory = historyState.exchanges.flatMap { it.pictures }
            (fromAsk + fromInline + fromHistory).distinctBy { it.assetId }
        }
        LaunchedEffect(galleryStartId, allIncomingImages) {
            for (img in allIncomingImages) {
                if (img.assetId !in imagePreviewFiles && img.assetId !in imageOriginalFiles) {
                    scope.launch {
                        runCatching {
                            val viewable = backend.downloadForViewing(primaryItem.macId, img)
                            if (viewable.isPreview) {
                                imagePreviewFiles[img.assetId] = viewable.file
                                imageDownloadStates[img.assetId] = OriginalDownloadState.Idle
                            } else {
                                imageOriginalFiles[img.assetId] = viewable.file
                                imageDownloadStates[img.assetId] = OriginalDownloadState.NotNeeded
                            }
                        }
                    }
                }
            }
        }
        val galleryItems = allIncomingImages.map { img ->
            val previewModel: Any? = imagePreviewFiles[img.assetId] ?: img.thumb?.let { b64 ->
                runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
            }
            GalleryImageItem(
                id = img.assetId,
                name = img.name,
                previewModel = previewModel,
                originalModel = imageOriginalFiles[img.assetId],
                originalSizeBytes = img.size,
                downloadState = imageDownloadStates[img.assetId] ?: OriginalDownloadState.Idle,
            )
        }
        val marksById = allIncomingImages.associate { img ->
            val group = attachmentAnnotations["att:asset:${img.assetId}"] as? AttachmentAnnotationGroup.Image
            img.assetId to group?.marks?.map { it.toWebMark() }.orEmpty()
        }
        if (galleryItems.isNotEmpty()) {
            ImageGalleryDialog(
                images = galleryItems,
                startImageId = galleryStartId,
                onDismiss = { activeGalleryStartAssetId = null },
                annotatable = ask?.annotatable == true && endedBanner == null,
                marksByImageId = marksById,
                canAddMarkForImage = { id -> (marksById[id]?.size ?: 0) < MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET },
                canUndoForImage = { id -> (marksById[id]?.size ?: 0) > 0 },
                onAddMark = { imageId, geometry ->
                    val key = "att:asset:$imageId"
                    val img = allIncomingImages.firstOrNull { it.assetId == imageId }
                    val cur = (attachmentAnnotations[key] as? AttachmentAnnotationGroup.Image)?.marks.orEmpty()
                    val num = (cur.maxOfOrNull { it.number } ?: 0) + 1
                    val updated = cur + ProtocolImageMark(number = num, geometry = geometry.toProtocolGeometry())
                    attachmentAnnotations[key] = AttachmentAnnotationGroup.Image(
                        target = AttachmentAnnotationTarget.Attachment(assetId = imageId, name = img?.name),
                        marks = updated,
                    )
                    num
                },
                onUpdateMarkNote = { imageId, number, note ->
                    val key = "att:asset:$imageId"
                    val cur = attachmentAnnotations[key] as? AttachmentAnnotationGroup.Image ?: return@ImageGalleryDialog
                    attachmentAnnotations[key] = cur.copy(
                        marks = cur.marks.map {
                            if (it.number == number) it.copy(note = note.trim().takeIf { s -> s.isNotEmpty() }) else it
                        },
                    )
                },
                onDeleteMark = { imageId, number ->
                    val key = "att:asset:$imageId"
                    val cur = attachmentAnnotations[key] as? AttachmentAnnotationGroup.Image ?: return@ImageGalleryDialog
                    val remaining = cur.marks.filterNot { it.number == number }
                        .mapIndexed { idx, m -> m.copy(number = idx + 1) }
                    if (remaining.isEmpty()) attachmentAnnotations.remove(key)
                    else attachmentAnnotations[key] = cur.copy(marks = remaining)
                },
                onUndoMark = { imageId ->
                    val key = "att:asset:$imageId"
                    val cur = attachmentAnnotations[key] as? AttachmentAnnotationGroup.Image ?: return@ImageGalleryDialog
                    val remaining = cur.marks.dropLast(1)
                    if (remaining.isEmpty()) attachmentAnnotations.remove(key)
                    else attachmentAnnotations[key] = cur.copy(marks = remaining)
                },
                onDownloadOriginal = { gItem ->
                    val asset = allIncomingImages.firstOrNull { it.assetId == gItem.id } ?: return@ImageGalleryDialog
                    scope.launch {
                        imageDownloadStates[asset.assetId] = OriginalDownloadState.Downloading(0f)
                        try {
                            val file = backend.download(primaryItem.macId, asset) { p ->
                                imageDownloadStates[asset.assetId] = OriginalDownloadState.Downloading(p.toFloat())
                            }
                            imageOriginalFiles[asset.assetId] = file
                            imageDownloadStates[asset.assetId] = OriginalDownloadState.NotNeeded
                        } catch (t: Throwable) {
                            imageDownloadStates[asset.assetId] = OriginalDownloadState.Failed(
                                t.message ?: context.getString(R.string.req_download_failed),
                            )
                        }
                    }
                },
                onClearDownloadError = { gItem -> imageDownloadStates[gItem.id] = OriginalDownloadState.Idle },
                onShare = { gItem ->
                    val asset = allIncomingImages.firstOrNull { it.assetId == gItem.id } ?: return@ImageGalleryDialog
                    scope.launch {
                        runCatching {
                            val file = imageOriginalFiles[asset.assetId] ?: backend.downloadForExport(primaryItem.macId, asset)
                            ExternalFileOpener.shareFile(context, file, asset.mime)
                        }
                    }
                },
            )
        }
    }

    // Outgoing Reply Image Annotation Dialog (Box/Arrow/Pin vector overlay!)
    val replyGallery = activeReplyGalleryTarget
    if (replyGallery != null) {
        val (qIdx, startAttId) = replyGallery
        val replyImages = questionItems.getOrNull(qIdx)?.attachments.orEmpty().filter { it.isImage }
        val galleryItems = replyImages.map { att ->
            GalleryImageItem(
                id = att.id,
                name = att.name,
                previewModel = att.localFile ?: att.bytes,
                originalModel = att.localFile ?: att.bytes,
                originalSizeBytes = att.size,
                downloadState = OriginalDownloadState.NotNeeded,
            )
        }
        val marksMap = replyImages.associate { att -> att.id to att.marks.map { it.toWebMark() } }
        if (galleryItems.isNotEmpty()) {
            ImageGalleryDialog(
                images = galleryItems,
                startImageId = startAttId,
                onDismiss = { activeReplyGalleryTarget = null },
                annotatable = true,
                marksByImageId = marksMap,
                canAddMarkForImage = { id -> (marksMap[id]?.size ?: 0) < MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET },
                canUndoForImage = { id -> (marksMap[id]?.size ?: 0) > 0 },
                onAddMark = { imageId, geometry ->
                    var assignedNumber: Int? = null
                    questionItems = questionItems.toMutableList().also { list ->
                        val q = list[qIdx]
                        list[qIdx] = q.copy(
                            attachments = q.attachments.map { att ->
                                if (att.id != imageId) att
                                else {
                                    val num = (att.marks.maxOfOrNull { it.number } ?: 0) + 1
                                    assignedNumber = num
                                    att.copy(marks = att.marks + ProtocolImageMark(num, geometry.toProtocolGeometry()))
                                }
                            },
                        )
                    }
                    assignedNumber
                },
                onUpdateMarkNote = { imageId, number, note ->
                    questionItems = questionItems.toMutableList().also { list ->
                        val q = list[qIdx]
                        list[qIdx] = q.copy(
                            attachments = q.attachments.map { att ->
                                if (att.id != imageId) att
                                else att.copy(
                                    marks = att.marks.map {
                                        if (it.number == number) it.copy(note = note.trim().takeIf { s -> s.isNotEmpty() }) else it
                                    },
                                )
                            },
                        )
                    }
                },
                onDeleteMark = { imageId, number ->
                    questionItems = questionItems.toMutableList().also { list ->
                        val q = list[qIdx]
                        list[qIdx] = q.copy(
                            attachments = q.attachments.map { att ->
                                if (att.id != imageId) att
                                else att.copy(
                                    marks = att.marks.filterNot { it.number == number }
                                        .mapIndexed { idx, m -> m.copy(number = idx + 1) },
                                )
                            },
                        )
                    }
                },
                onUndoMark = { imageId ->
                    questionItems = questionItems.toMutableList().also { list ->
                        val q = list[qIdx]
                        list[qIdx] = q.copy(
                            attachments = q.attachments.map { att ->
                                if (att.id != imageId) att else att.copy(marks = att.marks.dropLast(1))
                            },
                        )
                    }
                },
            )
        }
    }

    // Incoming Non-Image Attachment Viewer (HTML / Markdown / PDF / Diff / SourceText / External)
    val fileViewer = activeFileViewer
    if (fileViewer != null) {
        val (asset, assetIndex) = fileViewer
        val key = "att:asset:${asset.assetId}"
        AssetViewerDialog(
            macId = primaryItem.macId,
            asset = asset,
            assetIndex = assetIndex,
            backend = backend,
            annotatable = ask?.annotatable == true && endedBanner == null,
            existingGroup = attachmentAnnotations[key],
            onUpdateAnnotationGroup = { updated ->
                if (updated.itemCount == 0) attachmentAnnotations.remove(key)
                else attachmentAnnotations[key] = updated
            },
            onOpenWideBlock = { wbItem -> activeWideBlock = wbItem },
            onOpenLink = handleLinkClick,
            onDismiss = { activeFileViewer = null },
        )
    }

    // Link confirmation prompt
    LinkPromptDialog(
        target = activeLinkPrompt,
        onConfirm = { target ->
            activeLinkPrompt = null
            onOpenLink(target.url)
            ExternalFileOpener.openExternalUrl(context, target.url)
        },
        onDismiss = { activeLinkPrompt = null },
    )

    // Destructive Cancel Request dialog with RequestDiscardCounts summary
    if (showCancelConfirm) {
        val counts = RequestComposerLogic.buildDiscardCounts(
            row = row,
            questionItems = questionItems,
            noteReplies = noteReplies,
            annotations = annotations,
            attachmentAnnotations = attachmentAnnotations,
            selectedTodoIds = selectedTodoIds,
            directive = directive,
        )
        val detailLines = buildList {
            if (counts.questionCount > 0) {
                add(pluralStringResource(DesignR.plurals.arg_questions_will_be_cancelled, counts.questionCount, counts.questionCount))
            }
            if (counts.noteCount > 0) {
                add(pluralStringResource(DesignR.plurals.arg_notes_will_be_marked_as_received, counts.noteCount, counts.noteCount))
            }
            if (counts.textAnswers > 0) {
                add(pluralStringResource(DesignR.plurals.arg_text_answers, counts.textAnswers, counts.textAnswers))
            }
            if (counts.selectedOptions > 0) {
                add(pluralStringResource(DesignR.plurals.arg_selected_options, counts.selectedOptions, counts.selectedOptions))
            }
            if (counts.savedAnnotations > 0) {
                add(pluralStringResource(DesignR.plurals.arg_saved_annotations, counts.savedAnnotations, counts.savedAnnotations))
            }
            if (counts.selectedTodos > 0) {
                add(pluralStringResource(DesignR.plurals.arg_selected_todos, counts.selectedTodos, counts.selectedTodos))
            }
            if (counts.stagedFiles > 0) {
                add(pluralStringResource(DesignR.plurals.arg_discarded_files, counts.stagedFiles, counts.stagedFiles))
            }
            if (counts.armedDirectives > 0) {
                add(pluralStringResource(DesignR.plurals.arg_armed_instructions, counts.armedDirectives, counts.armedDirectives))
            }
        }
        DestructiveConfirmDialog(
            visible = true,
            title = stringResource(DesignR.string.cancel_this_request),
            message = stringResource(DesignR.string.the_agent_is_told_that_you_cancelled),
            confirmLabel = stringResource(DesignR.string.cancel_request),
            details = detailLines,
            onConfirm = {
                showCancelConfirm = false
                scope.launch {
                    for (member in row.members) {
                        val action = if (member.view?.ask?.isNote == true) "submit" else "cancel"
                        runCatching {
                            backend.submitAnswer(
                                macId = member.macId,
                                requestId = member.requestId,
                                action = action,
                                answers = emptyList(),
                            )
                        }
                        draftStore?.removeDraftInBackground(member.id)
                    }
                    appStore.recordSentReceipt(primaryItem.macId, primaryItem.requestId, primaryItem.displayTitle)
                }
            },
            onDismiss = { showCancelConfirm = false },
        )
    }

    // Offline Remove for now confirmation dialog
    if (showRemoveOfflineConfirm) {
        DestructiveConfirmDialog(
            visible = true,
            title = stringResource(DesignR.string.remove_for_now),
            message = stringResource(
                DesignR.string.arg_is_offline_its_requests_cannot_be_answered_c32637,
                primaryItem.macName,
            ),
            confirmLabel = stringResource(DesignR.string.remove_for_now),
            onConfirm = {
                showRemoveOfflineConfirm = false
                scope.launch {
                    for (member in row.members) {
                        runCatching { backend.removeRequestForNow(member.macId, member.requestId) }
                    }
                    if (nextNeighbor != null) onSelectNeighbor(nextNeighbor) else onBack()
                }
            },
            onDismiss = { showRemoveOfflineConfirm = false },
        )
    }

    // Wake Agent confirmation dialog when replying to an ended session note
    if (showWakeConfirmForNoteId != null) {
        AlertDialog(
            onDismissRequest = { showWakeConfirmForNoteId = null },
            title = { Text(stringResource(DesignR.string.wake_the_agent)) },
            text = { Text(stringResource(DesignR.string.sending_this_reply_would_wake_the_agent)) },
            confirmButton = {
                Button(
                    onClick = {
                        showWakeConfirmForNoteId = null
                        submitNotesOnly(wakeConfirmed = true)
                    },
                ) {
                    Text(stringResource(DesignR.string.wake_and_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { showWakeConfirmForNoteId = null }) {
                    Text(stringResource(DesignR.string.cancel))
                }
            },
        )
    }
}

internal fun matchesSentReceiptForRow(
    rowId: String,
    primaryItem: InboxItem?,
    receipt: SentReceipt?,
): Boolean {
    if (receipt == null) return false
    val receiptKey = InboxItem.key(receipt.macId, receipt.requestId)
    if (receiptKey == rowId) return true
    return primaryItem != null &&
        receipt.macId == primaryItem.macId &&
        receipt.requestId == primaryItem.requestId
}

internal fun buildRequestInlineFilesConfig(
    inlineAssets: List<InlineAssetRef>,
    fallbackAssets: List<AssetRef>,
    attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    previewFiles: Map<String, File>,
    originalFiles: Map<String, File>,
    onOpenImage: (AssetRef) -> Unit,
    onOpenFile: (AssetRef) -> Unit,
    onUpgradeImage: (AssetRef) -> Unit,
): WebInlineFilesConfig {
    val inlineMap = LinkedHashMap<String, InlineAssetWebEntry>()
    val annotationCounts = LinkedHashMap<String, Int>()
    val assetByRefKey = HashMap<String, AssetRef>()
    val assetById = HashMap<String, AssetRef>()

    for (asset in fallbackAssets) {
        assetById[asset.assetId] = asset
    }

    for (ref in inlineAssets) {
        val statusStr = when (ref.status) {
            InlineAssetStatus.FILE -> "file"
            InlineAssetStatus.DIRECTORY -> "directory"
            InlineAssetStatus.MISSING -> "missing"
            InlineAssetStatus.TOO_LARGE -> "too_large"
        }
        val asset = ref.asset
        val annCount = asset?.let { attachmentAnnotations["att:asset:${it.assetId}"]?.itemCount ?: 0 } ?: 0
        val webEntry = InlineAssetWebEntry(
            status = statusStr,
            assetId = asset?.assetId,
            thumbnailBase64 = asset?.thumb,
            hasThumb = !asset?.thumb.isNullOrBlank(),
            annotationCount = annCount,
        )
        for (key in ref.refKeys) {
            inlineMap[key] = webEntry
            if (asset != null) {
                assetByRefKey[key] = asset
                assetById[asset.assetId] = asset
                if (annCount > 0) annotationCounts[key] = annCount
            }
        }
    }

    return WebInlineFilesConfig(
        inlineMap = inlineMap,
        annotationCounts = annotationCounts,
        attachmentLinks = inlineAssets.isNotEmpty(),
        projectFileLinks = inlineAssets.any { it.asset?.projectFileLinks == true },
        inlineAutoUpgrade = inlineAssets.any { it.asset?.isImage == true },
        onOpenInlineAsset = { click ->
            val normalized = InlineRef.normalize(click.href)
            val resolvedAsset = assetByRefKey[click.refKey]
                ?: normalized?.let { assetByRefKey[it.refKey] }
            if (resolvedAsset != null) {
                if (resolvedAsset.isImage || resolvedAsset.mime.startsWith("image/", ignoreCase = true)) {
                    onOpenImage(resolvedAsset)
                } else {
                    onOpenFile(resolvedAsset)
                }
            }
        },
        onRequestInlineImageUpgrade = { assetId ->
            val asset = assetById[assetId]
            if (asset != null && assetId !in originalFiles && assetId !in previewFiles) {
                onUpgradeImage(asset)
            }
        },
        resolveInlineImageBytes = { assetId ->
            val asset = assetById[assetId]
            val mime = asset?.mime?.ifBlank { "image/jpeg" } ?: "image/jpeg"
            val cachedFile = originalFiles[assetId]?.takeIf { it.isFile }
                ?: previewFiles[assetId]?.takeIf { it.isFile }
            when {
                cachedFile != null -> runCatching { mime to cachedFile.readBytes() }.getOrNull()
                !asset?.thumb.isNullOrBlank() -> runCatching {
                    val bytes = java.util.Base64.getMimeDecoder().decode(asset!!.thumb)
                    if (bytes.isNotEmpty()) mime to bytes else null
                }.getOrNull()
                else -> null
            }
        },
    )
}
