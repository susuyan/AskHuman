package com.naituw.humaninloop.feature.request

import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.android.ExternalFileOpener
import com.naituw.humaninloop.android.ImageDownscaler
import com.naituw.humaninloop.android.MediaAttachmentHelper
import com.naituw.humaninloop.android.MediaReadResult
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.design.AHComposerBackdropHost
import com.naituw.humaninloop.design.AHComposerDock
import com.naituw.humaninloop.design.AHComposerScrimOverlay
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FindBar
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.dismissKeyboardOnTapOutside
import com.naituw.humaninloop.design.dismissKeyboardOnUserDrag
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.NoteVisit
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SentReceipt
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.engine.projectRequestPages
import com.naituw.humaninloop.engine.sessionKey
import com.naituw.humaninloop.markdown.FindMatcher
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
import com.naituw.humaninloop.protocol.decodeThumbnailBytes
import com.naituw.humaninloop.protocol.thumbnailBase64
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.webview.GalleryImageItem
import com.naituw.humaninloop.webview.ImageGalleryDialog
import com.naituw.humaninloop.webview.InlineAssetWebEntry
import com.naituw.humaninloop.webview.OriginalDownloadState
import com.naituw.humaninloop.webview.WebInlineFilesConfig
import com.naituw.humaninloop.webview.WebLinkTarget
import com.naituw.humaninloop.webview.WebMarkdownCallbacks
import com.naituw.humaninloop.webview.WebNoteAnchor
import com.naituw.humaninloop.webview.WebNoteSelection
import com.naituw.humaninloop.webview.WideBlockViewerDialog
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-parity Request Detail screen handling:
 * - Single Ask / Confirm / Note requests AND folded `RequestPageRow` (Notes + Away Reports + Question)
 * - Upward pull-to-load `SessionThreadView` (8 exchanges/page with scroll-anchor preservation)
 * - `EndedStateBanner` auto-advance countdown with Stay-on-typing / modal-open pause
 * - `SentReceiptPage` + horizontal slide transition + outbox recovery controls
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
    isExposed: Boolean = true,
    focusMemberId: String? = null,
    focusEpoch: Long = 0L,
    localQuickReplies: List<String> = emptyList(),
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
            isCurrent = activeRowId == rowId,
            isExposed = isExposed && activeRowId == rowId,
            focusMemberId = focusMemberId.takeIf { activeRowId == rowId },
            focusEpoch = focusEpoch,
            localQuickReplies = localQuickReplies,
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

@Composable
private fun RequestDetailPageContent(
    rowId: String,
    isCurrent: Boolean,
    isExposed: Boolean,
    focusMemberId: String?,
    focusEpoch: Long,
    localQuickReplies: List<String>,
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

    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val viewing = isCurrent && isExposed && resumed
    val stillCurrent by rememberUpdatedState(isCurrent)
    fun showError(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    suspend fun reportFailure(action: suspend () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showError(error.localizedMessage ?: context.getString(DesignR.string.failed))
        }
    }

    val submitted = remember(rowId) { mutableStateMapOf<String, SubmissionKey>() }
    var visitIds by rememberSaveable(rowId) { mutableStateOf(listOf<String>()) }
    val requested = snapshot.requestPage(rowId, focusMemberId)
    val admitted = requested?.members?.map { it.id }.orEmpty() + visitIds
    val liveRow = snapshot.unfilteredRows.firstOrNull { page -> page.members.any { it.id in admitted } }
    var lastReadable by remember(rowId) { mutableStateOf<RequestPageRow?>(null) }
    val row = if (liveRow == null) {
        // A retained visit may include notes settled before the final member.
        snapshot.activeRow?.takeIf { page -> page.members.any { it.id in admitted } }?.let { active ->
            lastReadable?.takeIf { last -> active.members.any { it.id == last.displayed.id } } ?: active
        } ?: requested
    } else {
        // Keep the last readable body when only the summary is available during reconnect.
        snapshot.activeRow?.takeIf { page ->
            page.members.map { it.id }.toSet() == liveRow.members.map { it.id }.toSet()
        } ?: liveRow
    }
    if (liveRow != null && row != null) SideEffect { lastReadable = row }
    val primaryItem = row?.displayed
    val memberIds = row?.members.orEmpty().map { it.id }
    var pagePosition by rememberSaveable(rowId) { mutableIntStateOf(0) }
    val position = snapshot.unfilteredRows.indexOfFirst { it.id == liveRow?.id }
    LaunchedEffect(memberIds, position) {
        if (memberIds.isNotEmpty()) visitIds = (visitIds + memberIds).distinct()
        if (position >= 0) pagePosition = position
    }
    val nextPage = snapshot.nextPendingPage(admitted.toSet() + memberIds, pagePosition)
    val latestNextPage by rememberUpdatedState(nextPage)
    val view = primaryItem?.view
    val ask = view?.ask
    val confirm = view?.confirm
    val macState = remember(snapshot.engine.macs, primaryItem?.macId) {
        primaryItem?.let { p -> snapshot.engine.macs.firstOrNull { it.id == p.macId } }
    }
    val isMacOnline = macState?.link == MacLink.ONLINE
    val isMacOffline = !isMacOnline

    val (prevNeighbor, nextNeighbor) = remember(snapshot.orderedRows, rowId) {
        snapshot.neighbors(rowId)
    }
    // The outgoing page remains composed until its slide finishes.
    DisposableEffect(appStore, isCurrent, primaryItem?.id) {
        if (isCurrent && primaryItem != null) {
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
            if (isCurrent) {
                appStore.setViewingRequest(null)
                appStore.setOpenVisit(null)
            }
        }
    }

    LaunchedEffect(isCurrent, row?.members?.map { it.id }) {
        if (!isCurrent) return@LaunchedEffect
        val currentRow = row ?: return@LaunchedEffect
        for (member in currentRow.members) {
            if (member.view == null) {
                reportFailure { backend.prioritizeRequest(member.macId, member.requestId) }
            }
        }
    }

    val questions = ask?.questions.orEmpty()
    val drafts = linkedMapOf<String, RequestDraftSession>()
    val documents = linkedMapOf<String, RequestDocument>()
    for (member in row?.members.orEmpty()) {
        key(member.id) {
            val memberAsk = member.view?.ask
            val count = if (memberAsk?.isNote == true) 1 else memberAsk?.questions?.size ?: 0
            val session = remember(draftStore, member.id, memberAsk != null, count) {
                RequestDraftSession(draftStore.takeIf { memberAsk != null }, member.id, count)
            }
            drafts[member.id] = session
            documents[member.id] = remember { RequestDocument() }
            LaunchedEffect(session) { session.restoreAndObserve() }
            val pendingId = member.state.submissionId
            LaunchedEffect(session, session.ready, pendingId) {
                if (session.ready && pendingId != null) {
                    val key = SubmissionKey(member.macId, member.requestId, pendingId)
                    submitted[member.id] = key
                    session.track(backend.state, key, session.captureRevision())
                }
            }
        }
    }
    val draft = drafts[primaryItem?.id] ?: remember { RequestDraftSession(null, "", 0) }
    var questionItems by draft.items
    var selectedTodoIds by draft.selectedTodoIds
    val annotations by draft.annotations
    val attachmentAnnotations = draft.attachmentAnnotations
    val allReady = drafts.values.all { it.ready } && row?.members?.all { it.view != null } == true
    val attachmentsReady = drafts.values.all { it.items.value.attachmentsReady() }
    var editingNoteId by rememberSaveable(rowId) { mutableStateOf<String?>(null) }

    var confirmSelectedIndex by rememberSaveable(primaryItem?.id, confirm?.defaultIndex) {
        mutableStateOf(confirm?.defaultIndex)
    }
    var confirmInputText by rememberSaveable(primaryItem?.id) { mutableStateOf("") }
    var directive by remember(primaryItem?.id) { mutableStateOf<AnswerDirectiveChoice?>(null) }

    // UI state & modals
    val lazyListState = rememberLazyListState()
    var showFind by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findCaseSensitive by remember { mutableStateOf(false) }
    var overflowOpen by remember { mutableStateOf(false) }
    var showSessionInfo by remember { mutableStateOf(false) }
    var showAnnotationList by remember { mutableStateOf(false) }
    var pendingAnnotationSelection by remember { mutableStateOf<Pair<String, WebNoteSelection>?>(null) }
    var editingMessageAnnotation by remember { mutableStateOf<Pair<String, MessageAnnotationDraft>?>(null) }
    val viewer: RequestViewerModel = viewModel()
    val activity = LocalActivity.current
    val activeWideBlock = viewer.expandedFor(rowId)
    DisposableEffect(activity, viewer, rowId) {
        onDispose {
            if (activity?.isChangingConfigurations != true) viewer.close(rowId)
        }
    }
    var activeGalleryStartAssetId by rememberSaveable(rowId) { mutableStateOf<String?>(null) }
    var gallerySource by rememberSaveable(rowId) { mutableStateOf<String?>(null) }
    var fileSource by rememberSaveable(rowId) { mutableStateOf<String?>(null) }
    var replySource by rememberSaveable(rowId) { mutableStateOf<String?>(null) }
    var galleryImages by remember { mutableStateOf(emptyList<AssetRef>()) }
    fun openImage(source: String, image: AssetRef, images: List<AssetRef> = emptyList()) {
        gallerySource = source
        galleryImages = images
        activeGalleryStartAssetId = image.assetId
    }
    var activeReplyGalleryTarget by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var fileStack by remember(rowId) { mutableStateOf(emptyList<Pair<AssetRef, Int?>>()) }
    var showCancelConfirm by remember { mutableStateOf(false) }
    var showRemoveOfflineConfirm by remember { mutableStateOf(false) }
    var wakeAction by remember { mutableStateOf<Pair<PageAction, Set<String>>?>(null) }
    var showDismiss by remember { mutableStateOf(false) }
    var deleteTodo by remember { mutableStateOf<TodoItem?>(null) }
    var directiveMenuOpen by remember { mutableStateOf(false) }
    var nowMs by remember(confirm?.expiresAt) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(confirm?.expiresAt) {
        val deadline = confirm?.expiresAt ?: return@LaunchedEffect
        while (deadline > nowMs) {
            delay(minOf(1_000L, deadline - nowMs))
            nowMs = System.currentTimeMillis()
        }
    }
    val expired = confirm != null && confirm.expiresAt > 0L && nowMs >= confirm.expiresAt
    var isTyping by remember { mutableStateOf(false) }
    var focusedQuestionIndex by remember(primaryItem?.id) { mutableIntStateOf(0) }
    var reachedLastQuestion by remember(primaryItem?.id) { mutableStateOf(questions.size <= 1) }
    var flashingQuestionIndex by remember { mutableStateOf<Int?>(null) }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var submittingLocal by remember { mutableStateOf(false) }

    val pending = row?.members.orEmpty().mapNotNull { member ->
        val id = member.state.submissionId ?: return@mapNotNull null
        val key = SubmissionKey(member.macId, member.requestId, id)
        key to (snapshot.activeSubmissions[key] ?: backend.submissionVerdict(member.macId, member.requestId, id))
    }
    val retryable = pending.firstOrNull { it.second is SubmissionVerdict.Retryable }
    val isSendingAny = submittingLocal || pending.any { it.second == SubmissionVerdict.Pending } || liveRow?.isSending == true
    val busy = isSendingAny || retryable != null
    val requestActions = RequestActions(
        current = isCurrent,
        resumed = resumed,
        exposed = isExposed,
        ready = allReady && isMacOnline && !busy && liveRow != null && !expired,
    )
    val supportsHistory = view?.agentKey != null && macState?.caps?.sessionHistory == true
    val todoStore = remember(backend) { TodosStore(backend, scope) }

    // Incoming image download caches for ImageGalleryDialog (preview-first + Original)
    val imagePreviewFiles = remember(primaryItem?.id) { mutableStateMapOf<String, File>() }
    val imageOriginalFiles = remember(primaryItem?.id) { mutableStateMapOf<String, File>() }
    val imageDownloadStates = remember(primaryItem?.id) { mutableStateMapOf<String, OriginalDownloadState>() }

    // Inline project todos
    val todoState by todoStore.uiState.collectAsState()
    val todoProjectId = remember(primaryItem?.summary?.project?.key) {
        primaryItem?.summary?.project?.key?.let(RequestComposerLogic::inlineTodoProjectId)
    }
    val projectTodos = if (primaryItem != null && todoProjectId != null) {
        todoState.inlineTodos(primaryItem.macId, todoProjectId)
    } else emptyList()
    LaunchedEffect(
        primaryItem?.id,
        todoProjectId,
        macState?.caps?.todos,
        macState?.caps?.answerTodos,
        ask?.selectOnly,
        ask?.listsTodoQueue,
    ) {
        val item = primaryItem ?: return@LaunchedEffect
        val curAsk = item.view?.ask ?: return@LaunchedEffect
        if (!RequestComposerLogic.shouldLoadInlineTodos(macState?.caps, item.hasProject, curAsk)) return@LaunchedEffect
        if (todoProjectId != null) reportFailure { todoStore.loadList(item.macId, todoProjectId) }
    }

    // Upward Session History state
    var historyState by remember(primaryItem?.id) { mutableStateOf(SessionHistoryUiState()) }
    fun loadMoreSessionHistory() {
        val item = primaryItem ?: return
        val agentKey = item.view?.agentKey ?: return
        if (!supportsHistory || historyState.loading || (!historyState.hasMore && historyState.loadedOnce)) return
        scope.launch {
            val beforeMs = historyState.exchanges.firstOrNull()?.at ?: item.createdAtMs
            val beforeId = historyState.exchanges.firstOrNull()?.id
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
                val anchor = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key != "session-history-pull" }
                val divider = if (historyState.exchanges.isEmpty()) 1 else 0
                historyState = historyState.copy(
                    exchanges = newlyPrepended + historyState.exchanges,
                    loading = false,
                    loadedOnce = true,
                    hasMore = page.more,
                    error = null,
                )
                // Preserve scroll offset so the current request never jumps when older items prepend.
                if (newlyPrepended.isNotEmpty() && anchor != null) {
                    lazyListState.requestScrollToItem(anchor.index + newlyPrepended.size + divider, -anchor.offset)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Exception) {
                historyState = historyState.copy(
                    loading = false,
                    error = t.message ?: context.getString(R.string.req_history_load_failed),
                )
            }
        }
    }

    // Track whether the user has scrolled above the CurrentRequestDivider
    val currentRequestItemIndex = historyState.exchanges.size + (if (supportsHistory) 1 else 0) + (if (historyState.exchanges.isNotEmpty()) 1 else 0)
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
        showDismiss || deleteTodo != null || directiveMenuOpen || overflowOpen || showFind ||
        activeGalleryStartAssetId != null ||
        activeReplyGalleryTarget != null ||
        fileStack.isNotEmpty() ||
        showCancelConfirm ||
        showRemoveOfflineConfirm ||
        wakeAction != null

    val endedBanner = snapshot.endedBanner?.takeIf { b ->
        liveRow == null && InboxItem.key(b.macId, b.requestId) in memberIds
    }

    LaunchedEffect(isTyping, hasAnyModalOpen, endedBanner) {
        if (RequestComposerLogic.shouldPauseEndedCountdown(isTyping, hasAnyModalOpen, false, endedBanner)) {
            appStore.pauseEndedCountdownToStay()
        }
    }

    LaunchedEffect(endedBanner, autoAdvance, viewing, isTyping, hasAnyModalOpen) {
        val banner = endedBanner ?: return@LaunchedEffect
        if (viewing && autoAdvance && !banner.staying && banner.remainingSecs <= 0 && !isTyping && !hasAnyModalOpen) {
            latestNextPage?.let(onSelectNeighbor) ?: onBack()
        }
    }

    val sentReceipt = snapshot.sentReceipt?.takeIf {
        viewing && liveRow == null && endedBanner == null && snapshot.acceptedPageReceipt(memberIds, submitted.values)
    }
    LaunchedEffect(sentReceipt, viewing, autoAdvance) {
        if (sentReceipt == null || !viewing) return@LaunchedEffect
        delay(750L)
        val latest = appStore.snapshot.value
        if (latest.sentReceipt != sentReceipt || !latest.acceptedPageReceipt(memberIds, submitted.values) ||
            latest.unfilteredRows.any { page -> page.members.any { it.id in admitted } }
        ) return@LaunchedEffect
        appStore.clearSentReceipt()
        if (autoAdvance) latestNextPage?.let(onSelectNeighbor) ?: onBack() else onBack()
    }

    // Photo, video, camera & file pickers targeting a specific question index
    var activePickerQuestionIndex by rememberSaveable(rowId) { mutableIntStateOf(0) }
    var pickerMember by rememberSaveable(rowId) { mutableStateOf<String?>(null) }
    var pendingCameraCapture by rememberSaveable(rowId) { mutableStateOf<File?>(null) }

    fun stagePickedUris(uris: List<Uri>, isVisualMedia: Boolean, cameraFile: File? = null) {
        val target = drafts[pickerMember]
        val qIdx = activePickerQuestionIndex
        if (target == null || qIdx !in target.items.value.indices || busy) {
            cameraFile?.delete()
            if (uris.isNotEmpty()) showError(context.getString(R.string.req_changed))
            return
        }
        val slots = target.items.value.remainingAttachmentSlots()
        val accepted = uris.take(slots).map { uri ->
            uri to StagedReplyAttachment(
                Bytes.newId(), uri.lastPathSegment.orEmpty(), "", 0L, false, preparing = true,
            )
        }
        target.changeItem(qIdx) { it.copy(attachments = it.attachments + accepted.map { pair -> pair.second }) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                if (uris.size > slots) {
                    val overflow = withContext(Dispatchers.IO) {
                        uris.drop(slots).joinToString(", ") { MediaAttachmentHelper.resolveDisplayName(context, it) }
                    }
                    showError(context.getString(R.string.req_limit, overflow))
                }
                for ((uri, placeholder) in accepted) {
                    val prepared = try {
                        withContext(Dispatchers.IO) {
                            val name = MediaAttachmentHelper.resolveDisplayName(context, uri)
                            when (val result = MediaAttachmentHelper.prepareReplyAttachment(context, uri, isVisualMedia)) {
                                is MediaReadResult.Success -> result.attachment.let { file ->
                                    StagedReplyAttachment(
                                        placeholder.id, file.name, file.mimeType, file.data.size.toLong(),
                                        file.mimeType.startsWith("image/", true), bytes = file.data,
                                    )
                                }
                                is MediaReadResult.TooLarge -> placeholder.copy(
                                    name = name, preparing = false, error = context.getString(R.string.req_too_large),
                                )
                                is MediaReadResult.Unreadable -> placeholder.copy(name = name, preparing = false, error = result.reason)
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        placeholder.copy(preparing = false, error = error.localizedMessage ?: context.getString(R.string.req_file_failed))
                    }
                    target.changeAttachment(placeholder.id) { prepared }
                }
            } finally {
                cameraFile?.delete()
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
            stagePickedUris(listOf(ExternalFileOpener.contentUriForFile(context, pending)), true, pending)
        } else {
            pending?.delete()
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
        pendingCameraCapture = captureTarget.first
        runCatching {
            cameraLauncher.launch(captureTarget.second)
        }.onFailure {
            pendingCameraCapture = null
            captureTarget.first.delete()
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.req_camera_unavailable))
            }
        }
    }

    fun attachmentActions(member: InboxItem, qIdx: Int): ReplyAttachmentActions {
        val target = drafts.getValue(member.id)
        fun select() {
            pickerMember = member.id
            activePickerQuestionIndex = qIdx
        }
        return ReplyAttachmentActions(
            enabled = !busy && liveRow != null,
            canAdd = target.items.value.remainingAttachmentSlots() > 0 &&
                (member.view?.ask?.isNote != true || member.replyMode != NoteReplyMode.OFF),
            onCamera = { select(); launchCameraForQuestion(qIdx) },
            onPhotos = {
                select()
                photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            },
            onFiles = { select(); filePickerLauncher.launch(arrayOf("*/*")) },
            onOpen = { att ->
                if (att.isImage) {
                    replySource = member.id
                    activeReplyGalleryTarget = qIdx to att.id
                } else {
                    scope.launch {
                        try {
                            val file = withContext(Dispatchers.IO) {
                                ExternalFileOpener.stageForSharing(context, att.name, att.readForSharing())
                            }
                            if (!ExternalFileOpener.openFileWithSystemViewer(context, file, att.mime)) {
                                showError(context.getString(R.string.req_file_failed))
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            showError(error.localizedMessage ?: context.getString(R.string.req_file_failed))
                        }
                    }
                }
            },
            onRemove = { id ->
                val uploaded = target.wasUploaded(id)
                target.changeAttachment(id) { null }
                if (uploaded) {
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            withContext(NonCancellable) { backend.cancelUpload(member.macId, id) }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            showError(error.message ?: context.getString(DesignR.string.failed))
                        }
                    }
                }
            },
        )
    }

    val handleLinkClick: (String, WebLinkTarget) -> Unit = { rawUrl, target ->
        when (target) {
            is WebLinkTarget.Todo -> primaryItem?.let { onOpenTodoRef(it.macId, target.todoId) }
            WebLinkTarget.Ignored -> Unit
            else -> onOpenLink(rawUrl)
        }
    }

    val quickReplies = ask?.availableReplies(questionItems, localQuickReplies).orEmpty()
    val unavailableReply = row?.notes.orEmpty().any { it.replyMode == NoteReplyMode.OFF && drafts.getValue(it.id).hasReply }
    val needsNoteContent = row?.notes.orEmpty().any { drafts.getValue(it.id).hasOnlyAttachmentAnnotations }
    val contentReady = attachmentsReady && !unavailableReply && !needsNoteContent
    val canConfirmSend = requestActions.confirm && contentReady
    val canSend = requestActions.surface && contentReady

    fun submit(action: PageAction = PageAction(), confirmedWakeIds: Set<String> = emptySet()) {
        val page = liveRow ?: return
        if (!requestActions.confirm || submittingLocal || drafts.values.any { !it.items.value.attachmentsReady() }) return
        if (!action.cancel && !canConfirmSend) return
        if (confirm != null && confirm.expiresAt > 0 && System.currentTimeMillis() >= confirm.expiresAt) {
            nowMs = System.currentTimeMillis()
            return
        }
        val notes = page.notes.filter { action.onlyNote == null || it.id == action.onlyNote }
        if (action.onlyNote != null && (notes.size != 1 || drafts.getValue(action.onlyNote).hasReply)) return
        val wakeNotes = notes.filter { !action.cancel && it.replyMode == NoteReplyMode.WAKE && drafts.getValue(it.id).hasReply }
        val wakeIds = wakeNotes.mapTo(mutableSetOf()) { it.id }
        if (!confirmedWakeIds.containsAll(wakeIds)) {
            wakeAction = action to wakeIds
            return
        }
        if (confirm != null && !action.dismiss && !RequestComposerLogic.canSubmitConfirm(
                confirm, confirmSelectedIndex, confirmInputText, isMacOnline, expired,
            )
        ) return
        val reply = action.quickReply
        if (reply != null) {
            if (reply !in ask?.availableReplies(questionItems, localQuickReplies).orEmpty()) return
            questionItems = questionItems.map { if (it.isAnswered) it else it.copy(text = reply) }
        }
        val targets = notes + page.members.filter { action.onlyNote == null && it !in page.notes }
        submittingLocal = true
        scope.launch {
            try {
                for (member in targets) {
                    if (!backend.submitMember(
                            member, drafts.getValue(member.id), action, directive, confirmSelectedIndex, confirmInputText,
                            member.id in wakeIds,
                            canSubmit = {
                                if (!stillCurrent) false else if (member != page.question) true else {
                                    val current = projectRequestPages(backend.state.value.inbox, appStore.snapshot.value.activeVisit)
                                    current.rowByMemberId[member.id]?.notes?.isEmpty() == true
                                }
                            },
                            onSubmitted = { submitted[it.memberId] = it },
                        ) { uploadProgress = it }
                    ) {
                        if (backend.state.value.inbox.any { it.id == member.id && it.rejection == null && it.state == RequestState.Pending }) {
                            showError(context.getString(R.string.req_changed))
                        }
                        break
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showError(error.message ?: context.getString(R.string.req_submit_answer_failed))
            } finally {
                uploadProgress = null
                submittingLocal = false
            }
        }
    }

    fun recover(key: SubmissionKey, retry: Boolean) {
        if (submittingLocal || retry && (!isMacOnline || expired || !attachmentsReady)) return
        submittingLocal = true
        scope.launch {
            try {
                if (backend.submissionVerdict(key.macId, key.requestId, key.clientMsgId) is SubmissionVerdict.Retryable) {
                    if (retry) {
                        if (confirm != null && confirm.expiresAt > 0 && System.currentTimeMillis() >= confirm.expiresAt) {
                            nowMs = System.currentTimeMillis()
                            return@launch
                        }
                        backend.retrySubmission(key.clientMsgId)
                    } else {
                        backend.discardSubmission(key.clientMsgId)
                        submitted.remove(key.memberId)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showError(error.message ?: context.getString(DesignR.string.failed))
            } finally {
                submittingLocal = false
            }
        }
    }

    // Show SentReceiptPage when just submitted
    if (sentReceipt != null) {
        SentReceiptPage(
            receipt = sentReceipt,
            agentKind = primaryItem?.summary?.agent?.kind.orEmpty(),
            projectName = primaryItem?.summary?.project?.name.orEmpty(),
        )
        return
    }

    // Missing / already-removed request fallback
    if (row == null || primaryItem == null) {
        Scaffold(
            containerColor = colors.groupedBackground,
            topBar = {
                AHDetailTopHeader(
                    title = stringResource(DesignR.string.inbox),
                    onBack = if (showBackButton) onBack else null,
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
    val annotationGroups = drafts.mapValues { it.value.annotationGroups() }
    val totalAnnotationCount = drafts.values.sumOf { it.annotations.value.size } +
        annotationGroups.values.flatten().sumOf { it.itemCount }
    val projectKey = primaryItem.summary.project.key
    fun writeTodo(op: TodoOperation, completed: TodoItem? = null, done: (Boolean) -> Unit = {}) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val result = withContext(NonCancellable) { todoStore.writeDetail(primaryItem.macId, op) }
            done(result.accepted)
            if (!result.accepted) {
                showError(result.ack?.reason ?: context.getString(R.string.req_todo_failed))
                return@launch
            }
            op.todoId?.let { selectedTodoIds = selectedTodoIds - it }
            if (completed != null && result.canRestore(completed.id)) {
                val response = snackbarHostState.showSnackbar(
                    context.getString(DesignR.string.completed_arg, completed.text.take(40)),
                    actionLabel = context.getString(DesignR.string.undo),
                    duration = SnackbarDuration.Short,
                )
                if (response == SnackbarResult.ActionPerformed) {
                    writeTodo(op.copy(clientMsgId = Bytes.newMsgId(), op = TodoOperation.OP_RESTORE))
                }
            }
        }
    }

    val isNotesOnlyPage = row.question == null && confirm == null && row.notes.isNotEmpty()
    val isDirectAsk = ask != null && !ask.isNote && ask.questions.size == 1 && ask.message.text.isBlank()
    val messageBodyText = when {
        ask == null -> ""
        isDirectAsk -> ask.questions.first().text
        else -> ask.message.text
    }

    val canRead = viewing &&
        draft.ready && view != null && !hasAnyModalOpen && !overflowOpen
    val latestRow by rememberUpdatedState(row)
    var lastFocusEpoch by rememberSaveable(rowId) { mutableStateOf<Long?>(null) }
    val focusedNoteId = focusMemberId?.takeIf { id -> row.foldedNotes.any { it.id == id } }
    LaunchedEffect(canRead, lazyListState, row.id, focusMemberId, focusEpoch, backend) {
        if (!canRead) return@LaunchedEffect
        if (focusMemberId != null && lastFocusEpoch != focusEpoch) {
            val index = row.focusIndex(focusMemberId, historyState.exchanges.size, supportsHistory)
            if (index != null) lazyListState.scrollToItem(index)
            lastFocusEpoch = focusEpoch
        }
        snapshotFlow {
            val layout = lazyListState.layoutInfo
            val visible = layout.visibleItemsInfo.mapNotNullTo(mutableSetOf()) { item ->
                if (item.offset < layout.viewportEndOffset && item.offset + item.size > layout.viewportStartOffset) {
                    item.key as? String
                } else null
            }
            latestRow.visibleUnreadMembers(visible)
        }.collect { members ->
            for (member in members) {
                reportFailure { backend.markSeen(member.macId, member.requestId) }
            }
        }
    }

    val isHeaderScrolled = rememberIsHeaderScrolled(lazyListState)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequesters = remember(primaryItem.id, questions.size) { List(questions.size) { FocusRequester() } }
    val hasBody = messageBodyText.isNotBlank() || ask?.message?.files?.isNotEmpty() == true
    val bodyIndex = currentRequestItemIndex + 1 + row.foldedNotes.size
    fun jumpToQuestion(index: Int) {
        focusedQuestionIndex = index
        focusManager.clearFocus()
        keyboard?.hide()
        scope.launch {
            lazyListState.animateScrollToItem(bodyIndex + (if (hasBody) 1 else 0) + index)
            if (ask?.selectOnly == false && questions[index].options.isEmpty()) {
                focusRequesters[index].requestFocus()
                keyboard?.show()
            }
            flashingQuestionIndex = index
            delay(700L)
            if (flashingQuestionIndex == index) flashingQuestionIndex = null
        }
    }
    val density = LocalDensity.current.density
    fun revealBody(document: RequestDocument, top: Float, bottom: Float) {
        document.viewport.scrollDelta(top, bottom, density)?.let { delta ->
            scope.launch { lazyListState.animateScrollBy(delta) }
        }
    }

    val counts = linkedMapOf<String, Int>()
    val nativeHits = mutableMapOf<String, List<IntRange>>()
    var selectedMatch by remember(findQuery, findCaseSensitive) { mutableStateOf<RequestMatch?>(null) }
    for (member in row.members) {
        key(member.id) {
            val find = documents.getValue(member.id).controller.findController
            val memberAsk = member.view?.ask
            val plainText = when {
                memberAsk?.isMarkdown == false -> if (member.id == primaryItem.id) messageBodyText else memberAsk.message.text
                else -> null
            }
            if (plainText != null) {
                val hits = remember(plainText, findQuery, findCaseSensitive) {
                    if (findQuery.isEmpty()) emptyList() else FindMatcher.utf16Ranges(findQuery, plainText, findCaseSensitive)
                }
                nativeHits[member.id] = hits
                counts[member.id] = hits.size
            } else {
                val state by find.state.collectAsState()
                LaunchedEffect(find, findQuery, findCaseSensitive) { find.start(findQuery, findCaseSensitive) }
                counts[member.id] = if (state.query == findQuery && state.caseSensitive == findCaseSensitive) state.totalMatches else 0
            }
        }
    }
    val matches = RequestMatches(counts)
    fun documentIndex(id: String): Int {
        val folded = row.foldedNotes.indexOfFirst { it.id == id }
        return if (folded >= 0) currentRequestItemIndex + 1 + folded else bodyIndex
    }
    fun stepFind(direction: Int) {
        val hit = matches.step(selectedMatch, direction) ?: return
        selectedMatch?.takeIf { it.member != hit.member }?.let {
            documents[it.member]?.controller?.findController?.select(null, navigate = false)
        }
        selectedMatch = hit
        scope.launch {
            val index = documentIndex(hit.member)
            if (lazyListState.layoutInfo.visibleItemsInfo.none { it.index == index } || hit.member in nativeHits) {
                lazyListState.scrollToItem(index)
            }
            if (hit.member !in nativeHits) documents.getValue(hit.member).controller.findController.select(hit.index)
        }
    }

    fun openFile(source: String, file: AssetRef, index: Int?) {
        fileSource = source
        fileStack = listOf(file to index)
    }
    fun inlineConfig(member: InboxItem, groups: Map<String, AttachmentAnnotationGroup>): WebInlineFilesConfig {
        val document = documents.getValue(member.id)
        val config = buildRequestInlineFilesConfig(
            inlineAssets = member.view?.inlineAssets.orEmpty(),
            fallbackAssets = member.view?.ask?.message?.files.orEmpty(),
            attachmentAnnotations = groups,
            previewFiles = imagePreviewFiles,
            originalFiles = imageOriginalFiles,
            onOpenImage = { openImage(member.id, it) },
            onOpenFile = { openFile(member.id, it, null) },
            onUpgradeImage = { asset ->
                scope.launch {
                    try {
                        val loaded = backend.downloadForViewing(member.macId, asset)
                        if (loaded.isPreview) imagePreviewFiles[asset.assetId] = loaded.file
                        else imageOriginalFiles[asset.assetId] = loaded.file
                        document.controller.refreshInlineImage(asset.assetId)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        showError(error.message ?: context.getString(R.string.req_download_failed))
                    }
                }
            },
        )
        return config.copy(onImageViewportChanged = document.viewport::update)
    }

    fun canAnnotate(member: InboxItem?): Boolean = member != null && drafts[member.id]?.ready == true &&
        !busy && liveRow != null && member.view?.ask?.canAnnotate(macState?.caps, member.replyMode) == true

    fun canAnnotateFiles(member: InboxItem?): Boolean =
        canAnnotate(member) && macState?.caps?.attachmentAnnotations == true

    fun requestBody(member: InboxItem, origin: BlockOrigin): RequestBody {
        val owner = drafts.getValue(member.id)
        val doc = documents.getValue(member.id)
        val editable = canAnnotate(member)
        val selected = selectedMatch?.takeIf { it.member == member.id }?.index
        val pending = pendingAnnotationSelection?.takeIf { it.first == member.id }?.second
        return RequestBody(
            document = doc,
            annotatable = editable,
            allowsHtml = origin == BlockOrigin.MESSAGE && canAnnotateFiles(member) && macState?.caps?.htmlAnnotations == true,
            annotations = owner.annotations.value,
            remaining = owner.remainingMessages,
            pendingAnchor = pending?.let { WebNoteAnchor(it.start, it.end) },
            inlineFiles = inlineConfig(member, owner.attachmentAnnotations),
            nativeHits = nativeHits[member.id].orEmpty(),
            selectedHit = selected,
            callbacks = WebMarkdownCallbacks(
                onLinkClick = handleLinkClick,
                onOpenWideBlock = { viewer.open(rowId, it, member.id, origin) },
                onSettled = { if (selected != null) doc.controller.findController.select(selected) },
                onAddAnnotation = { selection ->
                    if (editable && owner.remainingMessages > 0) pendingAnnotationSelection = member.id to selection
                },
                onEditAnnotation = { id ->
                    if (editable) editingMessageAnnotation = owner.annotations.value.firstOrNull { it.id == id }
                        ?.let { member.id to it }
                },
                onNotesRelocated = { positions ->
                    doc.pendingReveal?.let { id ->
                        doc.pendingReveal = null
                        scope.launch { doc.controller.revealNote(id) }
                    }
                    if (editable) {
                        val offsets = positions.filter { it.located }.associateBy { it.id }
                        owner.annotations.value = owner.annotations.value.map { note ->
                            offsets[note.id]?.let { note.copy(start = it.start, end = it.end) } ?: note
                        }
                    }
                },
                onRevealRect = { top, bottom -> revealBody(doc, top, bottom) },
            ),
        )
    }

    val isSingleDockedAsk = ask != null && !ask.isNote && !ask.selectOnly && questions.size == 1
    val isSingleDockedNote = isNotesOnlyPage && row.notes.size == 1 && (primaryItem.replyMode != NoteReplyMode.OFF || draft.hasReply)

    AHComposerBackdropHost {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = colors.groupedBackground,
        topBar = {
            AHDetailTopHeader(
                title = primaryItem.displayTitle,
                subtitle = primaryItem.summary.project.name.ifBlank { primaryItem.macName },
                isScrolled = isHeaderScrolled,
                onBack = if (showBackButton) onBack else null,
                onTitleClick = { showSessionInfo = true },
                actions = {
                    if (prevNeighbor != null || nextNeighbor != null) {
                        AHGlassIconButton(
                            icon = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(DesignR.string.previous_request),
                            onClick = { prevNeighbor?.let(onSelectNeighbor) },
                            enabled = prevNeighbor != null,
                            modifier = Modifier.semantics { testTag = "request-prev" },
                        )
                        AHGlassIconButton(
                            icon = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(DesignR.string.next_request),
                            onClick = { nextNeighbor?.let(onSelectNeighbor) },
                            enabled = nextNeighbor != null,
                            modifier = Modifier.semantics { testTag = "request-next" },
                        )
                    }
                    AHGlassIconButton(
                        icon = Icons.Rounded.Search,
                        contentDescription = stringResource(DesignR.string.find),
                        active = showFind,
                        onClick = {
                            showFind = !showFind
                            if (!showFind) {
                                findQuery = ""
                            } else if (hasBody || confirm != null || row.foldedNotes.isNotEmpty()) {
                                val first = currentRequestItemIndex + 1
                                if (lazyListState.layoutInfo.visibleItemsInfo.none { it.index in first..bodyIndex }) {
                                    scope.launch { lazyListState.scrollToItem(first) }
                                }
                            }
                        },
                        modifier = Modifier.semantics { testTag = "request-find-toggle" },
                    )
                    Box {
                        AHGlassIconButton(
                            icon = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(DesignR.string.more),
                            active = overflowOpen,
                            onClick = { overflowOpen = true },
                        )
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
                                    enabled = supportsHistory,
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
                            if (isMacOffline && liveRow != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.remove_for_now)) },
                                    leadingIcon = { Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = null) },
                                    onClick = {
                                        overflowOpen = false
                                        showRemoveOfflineConfirm = true
                                    },
                                )
                            } else if (confirm?.dismissIndex != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(DesignR.string.dismiss)) },
                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = colors.danger) },
                                    enabled = requestActions.confirm,
                                    onClick = {
                                        overflowOpen = false
                                        showDismiss = true
                                    },
                                )
                            } else if (confirm == null && liveRow != null) {
                                DropdownMenuItem(
                                    enabled = requestActions.confirm && attachmentsReady,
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
                view == null || !draft.ready || liveRow == null -> Unit
                retryable != null -> SubmissionRecovery(
                    reason = (retryable.second as SubmissionVerdict.Retryable).reason,
                    canRetry = isMacOnline && !expired && attachmentsReady && !submittingLocal,
                    onRetry = { recover(retryable.first, true) },
                    onStop = { recover(retryable.first, false) },
                )
                confirm != null -> {
                    val canSubmitConfirm = RequestComposerLogic.canSubmitConfirm(
                        confirm = confirm,
                        selectedWireIndex = confirmSelectedIndex,
                        inputText = confirmInputText,
                        macOnline = isMacOnline,
                        isExpired = expired,
                    )
                    val selectedChoiceRole = confirm.choices
                        .firstOrNull { it.wireIndex == confirmSelectedIndex }
                        ?.role
                        ?.lowercase()
                    val confirmTint = when (selectedChoiceRole) {
                        "destructive", "danger" -> colors.danger
                        else -> colors.accent
                    }
                    AHComposerDock {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { submit() },
                                enabled = canSubmitConfirm && canSend,
                                shape = CircleShape,
                                colors = requestPrimaryPillButtonColors(confirmTint, colors),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .height(44.dp)
                                    .shadow(
                                        elevation = if (colors.isDark) 10.dp else 6.dp,
                                        shape = CircleShape,
                                        ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.46f else 0.10f),
                                        spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.14f),
                                    )
                                    .semantics { testTag = "confirm-submit" },
                            ) {
                                if (isSendingAny) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = Color.White,
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                Text(
                                    confirm.submitLabel.ifBlank { stringResource(DesignR.string.submit) },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                isSingleDockedNote -> {
                    val reply = questionItems.singleOrNull() ?: QuestionComposerItem()
                    val actions = attachmentActions(primaryItem, 0)
                    val hasAnyNoteDraft = row.notes.any { drafts.getValue(it.id).hasReply }
                    val willWake = row.notes.any { it.replyMode == NoteReplyMode.WAKE && drafts.getValue(it.id).hasReply }
                    DockedSingleNoteComposer(
                        noteId = primaryItem.id,
                        noteRequestId = primaryItem.requestId,
                        item = reply,
                        actions = actions,
                        onTextChange = { text ->
                            if (text.length <= Wire.MAX_ANSWER_TEXT_CHARS) draft.changeItem(0) { it.copy(text = text) }
                        },
                        onTypingChanged = { isTyping = it },
                        hasReplyOrAnnotations = hasAnyNoteDraft,
                        willWake = willWake,
                        isSending = isSendingAny,
                        isOffline = isMacOffline,
                        isEnded = endedBanner != null,
                        canSend = canSend,
                        annotationCount = totalAnnotationCount,
                        onAnnotations = { showAnnotationList = true },
                        onAction = { submit() },
                    )
                }
                isNotesOnlyPage -> {
                    val hasAnyNoteDraft = row.notes.any { drafts.getValue(it.id).hasReply }
                    val willWake = row.notes.any { it.replyMode == NoteReplyMode.WAKE && drafts.getValue(it.id).hasReply }
                    NoteActionBar(
                        isGroup = row.notes.size > 1,
                        hasReplyOrAnnotations = hasAnyNoteDraft,
                        willWake = willWake,
                        isSending = isSendingAny,
                        isOffline = isMacOffline,
                        isEnded = endedBanner != null,
                        canSend = canSend,
                        annotationCount = totalAnnotationCount,
                        onAnnotations = { showAnnotationList = true },
                        onAction = { submit() },
                    )
                }
                isSingleDockedAsk -> {
                    val canSubmit = RequestComposerLogic.canSubmitAsk(
                        ask = ask,
                        items = questionItems,
                        selectedTodoIds = selectedTodoIds,
                        annotations = annotations,
                        attachmentAnnotations = attachmentAnnotations,
                        macOnline = isMacOnline,
                    )
                    val qItem = questionItems.firstOrNull() ?: QuestionComposerItem()
                    DockedRequestComposer(
                        item = qItem,
                        actions = attachmentActions(primaryItem, 0),
                        onTextChange = { nextText ->
                            focusedQuestionIndex = 0
                            if (nextText.length <= Wire.MAX_ANSWER_TEXT_CHARS) {
                                questionItems = questionItems.toMutableList().also { list ->
                                    if (list.isNotEmpty()) list[0] = list[0].copy(text = nextText)
                                }
                            }
                        },
                        onFocusChange = { focused ->
                            isTyping = focused
                            if (focused) focusedQuestionIndex = 0
                        },
                        focusRequester = focusRequesters.first(),
                        uploadProgress = uploadProgress,
                        annotationCount = totalAnnotationCount,
                        canSubmit = canSubmit && canSend,
                        isSending = isSendingAny,
                        canUseMenu = canConfirmSend && (isExposed || directiveMenuOpen),
                        onMenuChanged = { directiveMenuOpen = it },
                        isOffline = isMacOffline,
                        offlineMacName = primaryItem.macName,
                        isEnded = endedBanner != null,
                        quickReplies = quickReplies,
                        directive = directive,
                        supportsAwayDirective = macState?.caps?.away == true,
                        onSend = { submit() },
                        onQuickReply = { submit(PageAction(quickReply = it)) },
                        onSelectDirective = { if (!busy) directive = it },
                        onOpenAnnotations = { if (!busy) showAnnotationList = true },
                        onRemoveForNow = { showRemoveOfflineConfirm = true },
                        onTypingChanged = { isTyping = it },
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
                        canSubmit = canSubmit && canSend,
                        isSending = isSendingAny,
                        canUseMenu = canConfirmSend && (isExposed || directiveMenuOpen),
                        onMenuChanged = { directiveMenuOpen = it },
                        isOffline = isMacOffline,
                        offlineMacName = primaryItem.macName,
                        isEnded = endedBanner != null,
                        selectOnlyMissingIndex = selectOnlyMissing.takeIf { selectedTodoIds.isEmpty() },
                        quickReplies = quickReplies,
                        directive = directive,
                        supportsAwayDirective = macState?.caps?.away == true,
                        onPrimaryClick = {
                            when (primaryAction) {
                                is SendBarPrimaryAction.NextQuestion -> jumpToQuestion(primaryAction.targetIndex)
                                is SendBarPrimaryAction.Send -> submit()
                            }
                        },
                        onQuickReply = { submit(PageAction(quickReply = it)) },
                        onSelectDirective = { if (!busy) directive = it },
                        onOpenAnnotations = { if (!busy) showAnnotationList = true },
                        onJumpToQuestion = ::jumpToQuestion,
                        onRemoveForNow = { showRemoveOfflineConfirm = true },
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
                        onQueryChange = { findQuery = it },
                        caseSensitive = findCaseSensitive,
                        onCaseSensitiveChange = { findCaseSensitive = it },
                        total = matches.total,
                        position = matches.position(selectedMatch),
                        onPrevious = { stepFind(-1) },
                        onNext = { stepFind(1) },
                        onDismiss = {
                            showFind = false
                            findQuery = ""
                        },
                    )
                }

                if (endedBanner != null) {
                    EndedStateBanner(
                        banner = endedBanner,
                        hasNextRequest = nextPage != null,
                        autoAdvance = autoAdvance,
                        onStay = { appStore.pauseEndedCountdownToStay() },
                        onClose = onBack,
                        onAdvanceOrClose = { nextPage?.let(onSelectNeighbor) ?: onBack() },
                    )
                }

                if (liveRow != null) {
                    val issues = liveRow.members.mapNotNull { it.rejection?.reason } + drafts.values.mapNotNull { it.saveError }
                    for (issue in issues.distinct()) {
                        Text(issue, color = colors.danger, modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin))
                    }
                    if (unavailableReply) Text(stringResource(R.string.req_unavailable), color = colors.danger)
                    else if (needsNoteContent) Text(stringResource(R.string.req_note_content), color = colors.danger)
                    if (liveRow.members.any { it.view?.escalated == true || it.summary.escalated }) {
                        EscalatedAwayStatus(snapshot.engine.awayOverview, macState, agentKey, backend)
                    }
                }
                if (view == null || !draft.ready) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    ReadableWidthContainer(modifier = Modifier.weight(1f)) {
                        SessionThreadView(supportsHistory, historyState, ::loadMoreSessionHistory) {
                            LazyColumn(
                                state = lazyListState,
                                contentPadding = PaddingValues(
                                    horizontal = AskHumanSpacing.pageMargin,
                                    vertical = 12.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (isSingleDockedAsk || isSingleDockedNote) {
                                            Modifier.dismissKeyboardOnTapOutside()
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .dismissKeyboardOnUserDrag()
                                    .alpha(if (endedBanner != null) 0.6f else 1f),
                            ) {
                                // 1. Upward pull-for-history header & earlier exchanges
                                if (supportsHistory) {
                                    item(key = "session-history-pull") {
                                        SessionHistoryPullRow(
                                            state = historyState,
                                            onLoadMore = { loadMoreSessionHistory() },
                                        )
                                    }
                                    items(historyState.exchanges, key = { "hist-${it.id}" }) { exchange ->
                                        SessionExchangeCard(
                                            exchange = exchange,
                                            onOpenPicture = { pic -> openImage("history", pic, exchange.pictures) },
                                            onOpenTodoRef = { tid -> onOpenTodoRef(primaryItem.macId, tid) },
                                            onOpenLink = onOpenLink,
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
                                items(row.foldedNotes, key = { "note-${it.id}" }) { noteItem ->
                                    val session = drafts.getValue(noteItem.id)
                                    val reply = session.items.value.firstOrNull() ?: QuestionComposerItem()
                                    NoteVisitCard(
                                        modifier = if (noteItem.id == focusedNoteId) {
                                            Modifier.border(2.dp, colors.accent, RoundedCornerShape(AskHumanRadii.card))
                                        } else Modifier,
                                        noteItem = noteItem,
                                        isGrouped = row.isGroup,
                                        item = reply,
                                        actions = attachmentActions(noteItem, 0),
                                        canReceive = canSend && !session.hasReply,
                                        attachmentAnnotations = session.attachmentAnnotations,
                                        isEditingReply = editingNoteId == noteItem.id,
                                        onStartEditReply = { editingNoteId = noteItem.id },
                                        onReplyTextChange = { text ->
                                            if (text.length <= Wire.MAX_ANSWER_TEXT_CHARS) session.changeItem(0) { it.copy(text = text) }
                                        },
                                        onClearReply = { session.changeItem(0) { it.copy(text = "") } },
                                        onMarkReceived = { submit(PageAction(onlyNote = noteItem.id)) },
                                        onOpenImageAttachment = { openImage(noteItem.id, it) },
                                        onOpenFileAttachment = { file, idx -> openFile(noteItem.id, file, idx) },
                                        body = requestBody(noteItem, BlockOrigin.FOLDED_NOTE),
                                        onTypingChanged = { isTyping = it },
                                    )
                                }

                                // 4. Main Confirm OR Ask Body & Questions
                                if (confirm != null) {
                                    item(key = "confirm-content") {
                                        ConfirmRequestContent(
                                            confirm = confirm,
                                            nowMs = nowMs,
                                            enabled = requestActions.surface,
                                            files = view.inlineAssets.mapNotNull { it.asset }.distinctBy { it.assetId },
                                            inlineFiles = inlineConfig(primaryItem, emptyMap()),
                                            onOpenImage = { openImage(primaryItem.id, it) },
                                            onOpenFile = { file, idx -> openFile(primaryItem.id, file, idx) },
                                            onRevealRect = { top, bottom -> revealBody(documents.getValue(primaryItem.id), top, bottom) },
                                            selectedWireIndex = confirmSelectedIndex,
                                            inputText = confirmInputText,
                                            webController = documents.getValue(primaryItem.id).controller,
                                            onSelectChoice = { confirmSelectedIndex = it },
                                            onInputChange = { confirmInputText = it },
                                            onTypingChanged = { isTyping = it },
                                            onOpenWideBlock = { viewer.open(rowId, it, primaryItem.id, BlockOrigin.CONFIRM) },
                                            onLinkClick = handleLinkClick,
                                        )
                                    }
                                } else if (ask != null && (!ask.isNote || row.foldedNotes.isEmpty())) {
                                    // Message body card
                                    if (messageBodyText.isNotBlank() || ask.message.files.isNotEmpty()) {
                                        item(key = "message-card") {
                                            RequestMessageCard(
                                                requestView = view,
                                                bodyText = messageBodyText,
                                                isMarkdown = ask.isMarkdown,
                                                isNote = ask.isNote,
                                                isAwayReport = ask.awayReport,
                                                body = requestBody(primaryItem, BlockOrigin.MESSAGE),
                                                attachmentAnnotations = attachmentAnnotations,
                                                onOpenImageAttachment = { openImage(primaryItem.id, it) },
                                                onOpenFileAttachment = { f, idx -> openFile(primaryItem.id, f, idx) },
                                            )
                                        }
                                    }

                                    if (ask.isNote && !isSingleDockedNote && (primaryItem.replyMode != NoteReplyMode.OFF || draft.hasReply)) {
                                        item(key = "note-editor-${primaryItem.id}") {
                                            val reply = questionItems.single()
                                            val actions = attachmentActions(primaryItem, 0)
                                            RequestInlineComposer(
                                                value = reply.text,
                                                onValueChange = { text ->
                                                    if (text.length <= Wire.MAX_ANSWER_TEXT_CHARS) draft.changeItem(0) { it.copy(text = text) }
                                                },
                                                placeholder = stringResource(DesignR.string.reply_to_this_note),
                                                fieldKey = "note-${primaryItem.id}",
                                                item = reply,
                                                actions = actions,
                                                onFocusChanged = { isTyping = it },
                                                modifier = Modifier.semantics { testTag = "note-input-${primaryItem.requestId}" },
                                            )
                                        }
                                    }

                                    // Question cards
                                    if (!ask.isNote) {
                                        items(questions.indices.toList(), key = { "question-$it" }) { qIdx ->
                                            val question = questions[qIdx]
                                            val qItem = questionItems.getOrNull(qIdx) ?: QuestionComposerItem()
                                            val showInline = !isSingleDockedAsk
                                            val showCard = showInline ||
                                                question.options.isNotEmpty() ||
                                                (!isDirectAsk && question.text.isNotBlank())
                                            if (showCard) {
                                                QuestionCard(
                                                    questionIndex = qIdx,
                                                    totalQuestions = questions.size,
                                                    question = question,
                                                    item = qItem,
                                                    singleSelect = ask.single,
                                                    selectOnly = ask.selectOnly,
                                                    isDirectAsk = isDirectAsk,
                                                    flashing = flashingQuestionIndex == qIdx,
                                                    uploadProgress = if (showInline) uploadProgress else null,
                                                    onToggleOption = { optIdx ->
                                                        focusedQuestionIndex = qIdx
                                                        selectedTodoIds = selectedTodoIds.afterOptionSelection(ask.single)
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
                                                    actions = attachmentActions(primaryItem, qIdx),
                                                    focusRequester = focusRequesters[qIdx],
                                                    showInlineComposer = showInline,
                                                )
                                            }
                                        }

                                        // Inline Todos picker card (TodoPickCard / TodoQueueRows)
                                        if (projectTodos.isNotEmpty() || ask.listsTodoQueue) {
                                            item(key = "inline-todos") {
                                                InlineTodoPickCard(
                                                    todos = projectTodos,
                                                    selectedTodoIds = selectedTodoIds,
                                                    inlineExpanded = ask.listsTodoQueue,
                                                    singleSelect = ask.single || (ask.todoQueue && !ask.whatsNext),
                                                    enabled = !busy && liveRow != null,
                                                    onToggleTodo = { tid ->
                                                        val single = ask.single || (ask.todoQueue && !ask.whatsNext)
                                                        selectedTodoIds = when {
                                                            tid in selectedTodoIds -> selectedTodoIds - tid
                                                            single -> setOf(tid)
                                                            else -> selectedTodoIds + tid
                                                        }
                                                        if (tid in selectedTodoIds) questionItems = questionItems.afterTodoSelection(ask.single)
                                                    },
                                                    onCompleteTodo = { todo ->
                                                        writeTodo(RequestComposerLogic.buildInlineTodoCompleteOp(projectKey, todo.id), todo)
                                                    },
                                                    onDeleteTodo = { deleteTodo = it },
                                                    onAddTodo = { text, done ->
                                                        writeTodo(RequestComposerLogic.buildInlineTodoAddOp(projectKey, text), done = done)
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
            AHComposerScrimOverlay()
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

    pendingAnnotationSelection?.let { (id, selection) ->
        val owner = drafts[id] ?: return@let
        val doc = documents.getValue(id)
        fun dismissSelection() {
            doc.controller.clearSelection()
            pendingAnnotationSelection = null
        }
        AnnotationEditorDialog(
            quote = selection.quote,
            initialNote = "",
            isEditing = false,
            onSave = { text ->
                if (owner.remainingMessages > 0 && canAnnotate(row.members.firstOrNull { it.id == id })) {
                    val notes = owner.annotations.value
                    owner.annotations.value = notes + MessageAnnotationDraft(
                        id = (notes.maxOfOrNull { it.id } ?: 0) + 1,
                        start = selection.start, end = selection.end, quote = selection.quote, note = text,
                    )
                } else showError(context.getString(R.string.req_changed))
                dismissSelection()
            },
            onDelete = null,
            onDismiss = ::dismissSelection,
        )
    }

    editingMessageAnnotation?.let { (memberId, editAnn) ->
        val owner = drafts[memberId] ?: return@let
        AnnotationEditorDialog(
            quote = editAnn.quote,
            initialNote = editAnn.note,
            isEditing = true,
            onSave = { updatedNote ->
                owner.annotations.value = owner.annotations.value.map {
                    if (it.id == editAnn.id) it.copy(note = updatedNote) else it
                }
                editingMessageAnnotation = null
            },
            onDelete = {
                owner.annotations.value = owner.annotations.value.filterNot { it.id == editAnn.id }
                editingMessageAnnotation = null
            },
            onDismiss = { editingMessageAnnotation = null },
        )
    }

    if (showAnnotationList) {
        AnnotationListSheet(
            messageAnnotations = drafts.mapValues { it.value.annotations.value },
            groups = annotationGroups,
            onRevealMessageAnnotation = { member, noteId ->
                scope.launch {
                    val doc = documents.getValue(member)
                    lazyListState.scrollToItem(documentIndex(member))
                    if (!doc.controller.revealNote(noteId)) doc.pendingReveal = noteId
                }
            },
            onEditMessageAnnotation = { member, ann ->
                showAnnotationList = false
                editingMessageAnnotation = member to ann
            },
            onDeleteMessageAnnotation = { member, noteId ->
                val owner = drafts.getValue(member)
                owner.annotations.value = owner.annotations.value.filterNot { it.id == noteId }
            },
            onUpdateGroup = { member, group -> drafts.getValue(member).updateGroup(group) },
            onDismiss = { showAnnotationList = false },
        )
    }

    // Wide Block Viewer Dialog (Tables, Code, Mermaid, Inline HTML with annotations!)
    if (activeWideBlock != null) {
        val wb = activeWideBlock.item
        val target = activeWideBlock.target?.takeIf { activeWideBlock.requestId == primaryItem.id }
        val htmlBlockIdx = target?.blockIndex
        val htmlTargetKey = target?.let { "html:${it.stableKey}" }
        val htmlGroup = htmlTargetKey?.let { attachmentAnnotations[it] as? AttachmentAnnotationGroup.Html }
        val webHtmlEntries = remember(htmlGroup) {
            htmlGroup?.entries?.map { it.toWebHtmlEntry(htmlGroup.viewport) }.orEmpty()
        }
        val allowsHtml = target != null && canAnnotateFiles(primaryItem) && macState?.caps?.htmlAnnotations == true
        val canAddHtml = allowsHtml && draft.remainingForTarget(webHtmlEntries.size) > 0
        WideBlockViewerDialog(
            item = wb,
            onDismiss = { viewer.close(rowId) },
            darkTheme = colors.isDark,
            allowsHtmlAnnotations = allowsHtml,
            htmlEntries = webHtmlEntries,
            canAddHtmlAnnotation = canAddHtml,
            onAddHtmlAnnotation = { payload, viewport, note ->
                if (canAddHtml && htmlBlockIdx != null && htmlTargetKey != null) {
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

    var shareFailure by remember(activeGalleryStartAssetId, activeReplyGalleryTarget) {
        mutableStateOf<Pair<String, () -> Unit>?>(null)
    }
    fun shareImage(mime: String, prepare: suspend () -> File) {
        shareFailure = null
        scope.launch {
            try {
                val file = prepare()
                if (!ExternalFileOpener.shareFile(context, file, mime, context.getString(DesignR.string.share))) {
                    shareFailure = context.getString(R.string.req_file_failed) to { shareImage(mime, prepare) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val message = error.localizedMessage ?: context.getString(R.string.req_file_failed)
                shareFailure = message to { shareImage(mime, prepare) }
            }
        }
    }

    // Incoming Image Gallery Dialog (preview-first + Original download + vector Box/Arrow/Pin marks!)
    val galleryStartId = activeGalleryStartAssetId
    if (galleryStartId != null) {
        val source = row.members.firstOrNull { it.id == gallerySource }
        val sourceDraft = drafts[gallerySource]
        val galleryGroups = sourceDraft?.attachmentAnnotations
        val allIncomingImages = if (galleryImages.isNotEmpty()) galleryImages else {
            (source?.view?.ask?.message?.files.orEmpty() + source?.view?.inlineAssets.orEmpty().mapNotNull { it.asset })
                .filter { it.isImage || it.mime.startsWith("image/", true) }.distinctBy { it.assetId }
        }
        if (allIncomingImages.none { it.assetId == galleryStartId }) {
            LaunchedEffect(galleryStartId) { activeGalleryStartAssetId = null }
        }
        LaunchedEffect(galleryStartId, allIncomingImages) {
            for (img in allIncomingImages) {
                if (img.assetId !in imagePreviewFiles && img.assetId !in imageOriginalFiles) {
                    scope.launch {
                        try {
                            val viewable = backend.downloadForViewing(primaryItem.macId, img)
                            if (viewable.isPreview) {
                                imagePreviewFiles[img.assetId] = viewable.file
                                imageDownloadStates[img.assetId] = OriginalDownloadState.Idle
                            } else {
                                imageOriginalFiles[img.assetId] = viewable.file
                                imageDownloadStates[img.assetId] = OriginalDownloadState.NotNeeded
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            imageDownloadStates[img.assetId] = OriginalDownloadState.Failed(
                                error.localizedMessage ?: context.getString(R.string.req_download_failed),
                            )
                        }
                    }
                }
            }
        }
        val galleryItems = allIncomingImages.map { img ->
            val previewModel: Any? = imagePreviewFiles[img.assetId] ?: remember(img.thumb) {
                decodeThumbnailBytes(img.thumb)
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
            val group = galleryGroups?.get("image:att:asset:${img.assetId}") as? AttachmentAnnotationGroup.Image
            img.assetId to group?.marks?.map { it.toWebMark() }.orEmpty()
        }
        fun saveMarks(id: String, marks: List<ProtocolImageMark>) {
            val image = allIncomingImages.first { it.assetId == id }
            sourceDraft?.updateGroup(AttachmentAnnotationGroup.Image(
                AttachmentAnnotationTarget.Attachment(assetId = id, name = image.name), marks,
            ))
        }
        if (galleryItems.any { it.id == galleryStartId }) {
            ImageGalleryDialog(
                images = galleryItems,
                startImageId = galleryStartId,
                onDismiss = { activeGalleryStartAssetId = null },
                annotatable = canAnnotateFiles(source),
                marksByImageId = marksById,
                canAddMarkForImage = { id -> (sourceDraft?.remainingForAsset(id) ?: 0) > 0 },
                canUndoForImage = { id -> (marksById[id]?.size ?: 0) > 0 },
                onAddMark = { id, geometry ->
                    if ((sourceDraft?.remainingForAsset(id) ?: 0) == 0) return@ImageGalleryDialog null
                    val current = marksById[id].orEmpty().map { it.toWireMark() }
                    val number = (current.maxOfOrNull { it.number } ?: 0) + 1
                    saveMarks(id, current + ProtocolImageMark(number, geometry.toProtocolGeometry()))
                    number
                },
                onUpdateMarkNote = { id, number, note ->
                    saveMarks(id, marksById[id].orEmpty().map {
                        if (it.number == number) it.toWireMark().copy(note = note.trim().ifEmpty { null }) else it.toWireMark()
                    })
                },
                onDeleteMark = { id, number ->
                    saveMarks(id, marksById[id].orEmpty().filterNot { it.number == number }
                        .mapIndexed { index, mark -> mark.toWireMark().copy(number = index + 1) })
                },
                onRestoreMarks = { id, marks -> saveMarks(id, marks.map { it.toWireMark() }) },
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
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (t: Exception) {
                            imageDownloadStates[asset.assetId] = OriginalDownloadState.Failed(
                                t.message ?: context.getString(R.string.req_download_failed),
                            )
                        }
                    }
                },
                onClearDownloadError = { gItem -> imageDownloadStates[gItem.id] = OriginalDownloadState.Idle },
                onShare = { gItem ->
                    val asset = allIncomingImages.firstOrNull { it.assetId == gItem.id } ?: return@ImageGalleryDialog
                    shareImage(asset.mime) {
                        imageOriginalFiles[asset.assetId] ?: backend.downloadForExport(primaryItem.macId, asset)
                    }
                },
            )
        }
    }

    // Outgoing Reply Image Annotation Dialog (Box/Arrow/Pin vector overlay!)
    val replyGallery = activeReplyGalleryTarget
    if (replyGallery != null) {
        val (qIdx, startAttId) = replyGallery
        val target = drafts[replySource]
        val replyImages = target?.items?.value?.getOrNull(qIdx)?.attachments.orEmpty().filter { it.isImage && it.error == null }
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
        if (target != null && galleryItems.any { it.id == startAttId }) {
            ImageGalleryDialog(
                images = galleryItems,
                startImageId = startAttId,
                onDismiss = { activeReplyGalleryTarget = null },
                annotatable = canAnnotateFiles(row.members.firstOrNull { it.id == replySource }),
                marksByImageId = marksMap,
                canAddMarkForImage = { id -> target.remainingForTarget(marksMap[id].orEmpty().size) > 0 },
                canUndoForImage = { id -> (marksMap[id]?.size ?: 0) > 0 },
                onAddMark = { id, geometry ->
                    if (target.remainingForTarget(marksMap[id].orEmpty().size) == 0) return@ImageGalleryDialog null
                    val number = (marksMap[id].orEmpty().maxOfOrNull { it.number } ?: 0) + 1
                    target.changeAttachment(id) { it.copy(marks = it.marks + ProtocolImageMark(number, geometry.toProtocolGeometry())) }
                    number
                },
                onUpdateMarkNote = { id, number, note ->
                    target.changeAttachment(id) { file ->
                        file.copy(marks = file.marks.map { if (it.number == number) it.copy(note = note.trim().ifEmpty { null }) else it })
                    }
                },
                onDeleteMark = { id, number ->
                    target.changeAttachment(id) { file ->
                        file.copy(marks = file.marks.filterNot { it.number == number }
                            .mapIndexed { index, mark -> mark.copy(number = index + 1) })
                    }
                },
                onRestoreMarks = { id, marks ->
                    target.changeAttachment(id) { it.copy(marks = marks.map { mark -> mark.toWireMark() }) }
                },
                onShare = { image ->
                    val attachment = replyImages.first { it.id == image.id }
                    shareImage(attachment.mime) {
                        withContext(Dispatchers.IO) {
                            ExternalFileOpener.stageForSharing(context, attachment.name, attachment.readForSharing())
                        }
                    }
                },
            )
        }
    }

    shareFailure?.let { (message, retry) ->
        AlertDialog(
            onDismissRequest = { shareFailure = null },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = retry) { Text(stringResource(DesignR.string.try_again)) }
            },
            dismissButton = {
                TextButton(onClick = { shareFailure = null }) { Text(stringResource(DesignR.string.cancel)) }
            },
        )
    }

    // Incoming Non-Image Attachment Viewer (HTML / Markdown / PDF / Diff / SourceText / External)
    fileStack.lastOrNull()?.let { (asset, assetIndex) ->
        val source = row.members.firstOrNull { it.id == fileSource }
        val session = drafts[fileSource]
        key(fileSource, asset.assetId) {
            AssetViewerDialog(
                macId = primaryItem.macId,
                asset = asset,
                assetIndex = assetIndex,
                backend = backend,
                annotatable = canAnnotateFiles(source),
                allowsHtml = macState?.caps?.htmlAnnotations == true,
                remainingAnnotations = session?.remainingForAsset(asset.assetId) ?: 0,
                groups = session?.attachmentAnnotations.orEmpty(),
                inlineFiles = source?.let { inlineConfig(it, session?.attachmentAnnotations.orEmpty()) } ?: WebInlineFilesConfig(),
                onUpdateAnnotationGroup = { session?.updateGroup(it) },
                onOpenWideBlock = { viewer.open(rowId, it, fileSource.orEmpty(), BlockOrigin.MARKDOWN_ATTACHMENT) },
                onOpenLinkedFile = { linked ->
                    if (linked.isImage || linked.mime.startsWith("image/", ignoreCase = true)) {
                        openImage(fileSource.orEmpty(), linked, listOf(linked))
                    } else {
                        val previous = fileStack.indexOfFirst { it.first.assetId == linked.assetId }
                        fileStack = if (previous >= 0) fileStack.take(previous + 1) else fileStack + (linked to null)
                    }
                },
                onOpenLink = handleLinkClick,
                onDismiss = { fileStack = fileStack.dropLast(1) },
            )
        }
    }

    deleteTodo?.let { todo ->
        DestructiveConfirmDialog(
            visible = true,
            title = stringResource(DesignR.string.delete_this_todo),
            message = todo.text,
            confirmLabel = stringResource(DesignR.string.delete),
            onConfirm = {
                deleteTodo = null
                writeTodo(RequestComposerLogic.buildInlineTodoRemoveOp(projectKey, todo.id))
            },
            onDismiss = { deleteTodo = null },
        )
    }

    if (showDismiss && confirm != null) {
        val outcome = confirm.choices.firstOrNull { it.wireIndex == confirm.dismissIndex }?.label
        AlertDialog(
            onDismissRequest = { showDismiss = false },
            text = { Text(stringResource(R.string.req_dismiss, outcome ?: stringResource(DesignR.string.dismiss))) },
            confirmButton = {
                TextButton(enabled = requestActions.confirm, onClick = {
                    showDismiss = false
                    submit(PageAction(dismiss = true))
                }) { Text(stringResource(DesignR.string.dismiss)) }
            },
            dismissButton = {
                TextButton(onClick = { showDismiss = false }) { Text(stringResource(DesignR.string.cancel)) }
            },
        )
    }

    // Destructive Cancel Request dialog with RequestDiscardCounts summary
    if (showCancelConfirm) {
        val counts = RequestComposerLogic.buildDiscardCounts(
            row = row,
            questionItems = drafts.values.flatMap { it.items.value },
            noteReplies = emptyMap(),
            annotations = annotations,
            attachmentAnnotations = attachmentAnnotations,
            selectedTodoIds = selectedTodoIds,
            directive = directive,
        ).copy(savedAnnotations = totalAnnotationCount)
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
                if (requestActions.confirm && attachmentsReady) submit(PageAction(cancel = true))
                else showError(context.getString(R.string.req_changed))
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
                    reportFailure {
                        for (member in row.members) backend.removeRequestForNow(member.macId, member.requestId)
                        if (nextNeighbor != null) onSelectNeighbor(nextNeighbor) else onBack()
                    }
                }
            },
            onDismiss = { showRemoveOfflineConfirm = false },
        )
    }

    // Wake Agent confirmation dialog when replying to an ended session note
    wakeAction?.let { (action, ids) ->
        AlertDialog(
            onDismissRequest = { wakeAction = null },
            title = { Text(stringResource(DesignR.string.wake_the_agent)) },
            text = { Text(stringResource(DesignR.string.sending_this_reply_would_wake_the_agent)) },
            confirmButton = {
                Button(
                    enabled = canConfirmSend,
                    onClick = {
                        wakeAction = null
                        submit(action, confirmedWakeIds = ids)
                    },
                ) {
                    Text(stringResource(DesignR.string.wake_and_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { wakeAction = null }) {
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
        val annCount = asset?.let { attachmentAnnotations.countForAsset(it.assetId) } ?: 0
        val thumbnail = asset?.thumbnailBase64()
        val webEntry = InlineAssetWebEntry(
            status = statusStr,
            assetId = asset?.assetId,
            thumbnailBase64 = thumbnail,
            hasThumb = thumbnail != null,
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
        loadDocumentThumbnail = { href ->
            val ref = InlineRef.normalize(href)
            val asset = assetByRefKey[ref?.refKey] ?: assetByRefKey[href]
                ?: fallbackAssets.firstOrNull { it.isImage && it.name == ref?.canonical }
            asset?.thumbnailBase64() ?: asset?.assetId?.let { id ->
                val file = originalFiles[id] ?: previewFiles[id]
                file?.let { ImageDownscaler.toThumbnailJpeg(it.readBytes()) }?.let { Bytes.b64Standard(it.data) }
            }
        },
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
                cachedFile != null -> mime to cachedFile.readBytes()
                else -> decodeThumbnailBytes(asset?.thumb)?.let { mime to it }
            }
        },
    )
}

internal class DocumentViewport {
    private var top = 0f
    private var bottom = 0f

    fun update(start: Float, end: Float) {
        top = start
        bottom = end
    }

    fun scrollDelta(startPx: Float, endPx: Float, density: Float): Float? {
        if (bottom <= top || (startPx >= top * density && endPx <= bottom * density)) return null
        return startPx - (top + (bottom - top) / 3f) * density
    }
}
