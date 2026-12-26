package com.naituw.humaninloop.feature.todos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoMutation
import com.naituw.humaninloop.engine.TodoNotice
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoThreadEntry
import kotlinx.coroutines.launch

/**
 * Full detail view of a single Todo (`ios/AskHuman/Views/Todos/TodoDetailView.swift`):
 * - Markdown description rendered via [NativeMarkdownView]
 * - Standing status badge (To do / In progress / Waiting for your reply / Done / Not on this Mac)
 * - Status toggle (Complete / Restore), Reminder-only toggle, Claim release & live Agent link
 * - Start Agent Task from Todo CTA ([onStartTaskFromTodo])
 * - Edit & Delete actions
 * - Chronological activity & Q&A thread with bottom reply composer ([TodoNoteBar])
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoDetailView(
    macId: String,
    todoId: String,
    backend: RemoteBackend,
    todosStore: TodosStore? = null,
    modifier: Modifier = Modifier,
    initialDetail: TodoDetail? = null,
    onDismiss: (() -> Unit)? = null,
    onEdit: ((TodoDetail) -> Unit)? = null,
    onDeleted: (() -> Unit)? = null,
    onStartTaskFromTodo: ((macId: String, projectId: String, todoId: String) -> Unit)? = null,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)? = null,
    onOpenLink: ((String) -> Unit)? = null,
    onOpenTodoRef: ((macId: String?, todoId: String) -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val engineState by backend.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val mac = remember(engineState.macs, macId) { engineState.macs.firstOrNull { it.id == macId } }
    val defaultMacName = stringResource(R.string.the_mac)
    val macName = mac?.name ?: defaultMacName
    val canWrite = mac != null && mac.link == MacLink.ONLINE && mac.caps.todos
    val canCollabWrite = canWrite && mac.caps.messageRefs

    var detail by remember(macId, todoId) { mutableStateOf(initialDetail) }
    var loading by remember(macId, todoId) { mutableStateOf(initialDetail == null) }
    var refreshing by remember(macId, todoId) { mutableStateOf(false) }
    var loadFailure by remember(macId, todoId) { mutableStateOf<TodoFailure?>(null) }
    var writing by remember(macId, todoId) { mutableStateOf(false) }
    var pendingNotice by remember(macId, todoId) { mutableStateOf<TodoNotice?>(null) }
    var showEditSheet by remember(macId, todoId) { mutableStateOf(false) }
    var showDeleteConfirm by remember(macId, todoId) { mutableStateOf(false) }
    var lastSentNoteId by remember(macId, todoId) { mutableStateOf<String?>(null) }

    suspend fun reload(isPullRefresh: Boolean = false) {
        if (isPullRefresh) refreshing = true else if (detail == null) loading = true
        try {
            val loaded = if (todosStore != null) {
                todosStore.loadTodoDetail(macId, todoId)
            } else {
                backend.todoDetail(macId, todoId)
            }
            detail = loaded
            loadFailure = null
        } catch (e: Throwable) {
            if (detail == null) {
                loadFailure = TodoFailure.of(e)
            } else {
                pendingNotice = when (e) {
                    is BackendException.MacOffline, is BackendException.UnknownMac -> TodoNotice.Offline
                    else -> TodoNotice.Unconfirmed
                }
            }
        } finally {
            loading = false
            refreshing = false
        }
    }

    suspend fun applyCollabWrite(
        op: String,
        text: String? = null,
        on: Boolean? = null,
    ): Boolean {
        val projectId = detail?.project?.id ?: return false
        if (writing) return false
        writing = true
        var succeeded = false
        try {
            if (todosStore != null) {
                succeeded = when (op) {
                    "complete" -> todosStore.applyMutation(macId, projectId, TodoMutation.Complete(todoId))
                    "restore" -> todosStore.applyMutation(macId, projectId, TodoMutation.Restore(todoId))
                    "remove" -> todosStore.applyMutation(macId, projectId, TodoMutation.Remove(todoId))
                    "edit" -> {
                        val edited = text ?: return false
                        todosStore.applyMutation(macId, projectId, TodoMutation.Edit(todoId, edited))
                    }
                    else -> {
                        val ok = todosStore.sendCollabOp(
                            macId = macId,
                            projectId = projectId,
                            op = op,
                            todoId = todoId,
                            text = text,
                            on = on,
                        )
                        if (!ok) {
                            pendingNotice = TodoNotice.NotSaved
                        }
                        ok
                    }
                }
                if (!succeeded && todosStore.uiState.value.notice != null) {
                    pendingNotice = todosStore.uiState.value.notice
                }
            } else {
                val operation = TodoOperation(
                    clientMsgId = Bytes.newMsgId(),
                    id = projectId,
                    op = op,
                    todoId = todoId,
                    text = text,
                    on = on,
                )
                var ack: TodoAck? = null
                var failure: Throwable? = null
                // Retry once on timeout; clientMsgId makes the replay idempotent on Mac.
                for (attempt in 0 until 2) {
                    try {
                        ack = backend.todoApply(macId, operation)
                        break
                    } catch (e: BackendException.TimedOut) {
                        failure = e
                    } catch (e: Throwable) {
                        failure = e
                        break
                    }
                }
                if (ack != null) {
                    when (ack.status) {
                        "ok" -> succeeded = true
                        "notFound" -> pendingNotice = TodoNotice.ChangedElsewhere
                        "rejected" -> pendingNotice = TodoNotice.Refused(ack.reason.orEmpty())
                        else -> pendingNotice = TodoNotice.NotSaved
                    }
                } else if (failure != null) {
                    pendingNotice = when (failure) {
                        is BackendException.MacOffline, is BackendException.UnknownMac -> TodoNotice.Offline
                        else -> TodoNotice.Unconfirmed
                    }
                }
            }
            if (op != "remove" || !succeeded) {
                reload()
            }
        } finally {
            writing = false
        }
        return succeeded
    }

    LaunchedEffect(macId, todoId) {
        if (initialDetail == null) {
            reload()
        }
    }

    LaunchedEffect(macId, todoId) {
        backend.events.collect { event ->
            if (event is EngineEvent.TodoChangedEvent && event.macId == macId) {
                reload()
            }
        }
    }

    val activeNotice = pendingNotice
    val activeNoticeText = activeNotice?.let { todoNoticeMessage(it) }
    LaunchedEffect(activeNotice, activeNoticeText) {
        if (activeNotice != null && activeNoticeText != null) {
            snackbarHostState.showSnackbar(activeNoticeText)
            pendingNotice = null
        }
    }

    val entries = remember(detail) { detail?.let(TodoThreadFilter::visibleEntries).orEmpty() }
    val leftOut = remember(detail) { detail?.let(TodoThreadFilter::leftOutCount) ?: 0 }
    val acceptsNotes = remember(detail) { TodoThreadFilter.acceptsNotes(detail) }
    val releasableClaim = remember(detail) { TodoThreadFilter.releasableClaim(detail) }

    val matchingAgent: AgentItem? = remember(engineState.agents, macId, detail) {
        val claimed = detail?.claimedBy?.let(TodoAgentNames::badgeKind)
        val projectId = detail?.project?.id
        if (claimed == null) {
            null
        } else {
            engineState.agents.firstOrNull { agent ->
                agent.macId == macId &&
                    !agent.isEnded &&
                    agent.view.kind.equals(claimed, ignoreCase = true) &&
                    (projectId == null || TodoProjectId.of(agent.view.project.key) == projectId)
            } ?: engineState.agents.firstOrNull { agent ->
                agent.macId == macId &&
                    !agent.isEnded &&
                    agent.view.kind.equals(claimed, ignoreCase = true)
            }
        }
    }

    LaunchedEffect(lastSentNoteId, entries.size) {
        val sentId = lastSentNoteId ?: return@LaunchedEffect
        val idx = entries.indexOfFirst { it.id == sentId }
        if (idx >= 0) {
            // Scroll past header cards to the newly posted thread note.
            listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            lastSentNoteId = null
        }
    }

    val nestedTodoClick: ((String) -> Unit)? = if (onOpenTodoRef != null) {
        { refId ->
            if (refId != todoId) {
                onOpenTodoRef(macId, refId)
            }
        }
    } else {
        null
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .semantics { testTag = "todo-detail" },
        containerColor = colors.groupedBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (acceptsNotes) {
                TodoNoteBar(
                    canWrite = canCollabWrite,
                    writing = writing,
                    onSend = { draft ->
                        val previousLastId = entries.lastOrNull()?.id
                        val ok = applyCollabWrite(op = "note", text = draft)
                        if (ok) {
                            val newest = detail?.let(TodoThreadFilter::visibleEntries)?.lastOrNull()
                            if (newest != null && newest.human && newest.id != previousLastId) {
                                lastSentNoteId = newest.id
                            }
                        }
                        ok
                    },
                )
            }
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { reload(isPullRefresh = true) } },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            ReadableWidthContainer {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = AskHumanSpacing.pageMargin,
                        vertical = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val current = detail
                    when {
                        current == null && loading -> {
                            item(key = "detail-loading") {
                                SkeletonRows(count = 3, showHeader = false)
                            }
                        }
                        current == null && loadFailure != null -> {
                            item(key = "detail-failure") {
                                TodoDetailFailureCard(
                                    failure = loadFailure!!,
                                    macName = macName,
                                    onRetry = { scope.launch { reload() } },
                                )
                            }
                        }
                        current != null && !current.found -> {
                            item(key = "detail-gone") {
                                TodoGoneNoticeCard(macName = macName)
                            }
                        }
                        current != null -> {
                            // 1. Standing header card with full Markdown body
                            item(key = "detail-standing") {
                                TodoStandingCard(
                                    detail = current,
                                    mac = mac,
                                    macName = macName,
                                    matchingAgent = matchingAgent,
                                    onOpenAgent = onOpenAgent,
                                    onOpenLink = onOpenLink,
                                    onOpenTodoRef = nestedTodoClick,
                                )
                            }

                            // 2. Primary actions: Complete/Restore, Start Agent Task, Edit & Delete
                            if (current.project != null) {
                                item(key = "detail-primary-actions") {
                                    TodoDetailActionsCard(
                                        detail = current,
                                        mac = mac,
                                        canWrite = canWrite,
                                        writing = writing,
                                        onToggleComplete = {
                                            val op = if (TodoStanding.fromWire(current.state) == TodoStanding.DONE) {
                                                "restore"
                                            } else {
                                                "complete"
                                            }
                                            scope.launch { applyCollabWrite(op = op) }
                                        },
                                        onStartTask = onStartTaskFromTodo?.let { callback ->
                                            { callback(macId, current.project!!.id, current.todoId) }
                                        },
                                        onEdit = {
                                            if (onEdit != null) {
                                                onEdit(current)
                                            } else {
                                                showEditSheet = true
                                            }
                                        },
                                        onDelete = { showDeleteConfirm = true },
                                    )
                                }
                            }

                            // 3. Collaboration actions: Release claim + Reminder only toggle
                            if (releasableClaim != null || acceptsNotes) {
                                item(key = "detail-collab-actions") {
                                    TodoCollaborationCard(
                                        detail = current,
                                        releasableClaim = releasableClaim,
                                        remindable = acceptsNotes,
                                        matchingAgent = matchingAgent,
                                        canWrite = canCollabWrite,
                                        writing = writing,
                                        onReleaseClaim = {
                                            scope.launch { applyCollabWrite(op = "release") }
                                        },
                                        onToggleReminder = { checked ->
                                            scope.launch { applyCollabWrite(op = "remind", on = checked) }
                                        },
                                        onOpenAgent = onOpenAgent,
                                    )
                                }
                            }

                            // 4. Activity / Comment Thread section
                            item(key = "detail-thread-header") {
                                SectionHeader(
                                    title = if (current.threadTotal > 0L) {
                                        "${stringResource(R.string.thread)} · ${current.threadTotal}"
                                    } else {
                                        stringResource(R.string.thread)
                                    },
                                    icon = Icons.Rounded.Forum,
                                    modifier = Modifier.padding(horizontal = 0.dp),
                                )
                            }

                            if (entries.isEmpty()) {
                                item(key = "detail-thread-empty") {
                                    AHCard {
                                        Text(
                                            text = stringResource(
                                                R.string.nothing_here_yet_write_a_note_an_agent_that_works_fd6255,
                                            ),
                                            color = colors.secondaryForeground,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.semantics { testTag = "todo-thread-empty" },
                                        )
                                    }
                                }
                            } else {
                                items(entries, key = { it.id }) { entry ->
                                    TodoThreadEntryCard(
                                        entry = entry,
                                        onOpenLink = onOpenLink,
                                        onOpenTodoRef = nestedTodoClick,
                                    )
                                }
                                if (leftOut > 0) {
                                    item(key = "detail-thread-footer") {
                                        Text(
                                            text = stringResource(
                                                R.string.showing_the_latest_arg_of_arg,
                                                entries.size,
                                                current.threadTotal.toInt(),
                                            ),
                                            color = colors.secondaryForeground,
                                            style = AskHumanTextStyles.footnote,
                                            modifier = Modifier.padding(horizontal = 4.dp),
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

    val currentDetail = detail
    if (showEditSheet && currentDetail != null && currentDetail.project != null) {
        val project = OpenedTodoProject(
            macId = macId,
            macName = macName,
            row = TodoProjectRow(id = currentDetail.project!!.id, name = currentDetail.project!!.name),
        )
        val itemSnapshot = TodoItem(
            id = currentDetail.todoId,
            text = currentDetail.text,
            createdAtMs = currentDetail.createdAtMs,
            agent = currentDetail.agent,
            att = currentDetail.att,
            claimedBy = currentDetail.claimedBy,
            reminderOnly = currentDetail.reminderOnly,
            waiting = TodoStanding.fromWire(currentDetail.state) == TodoStanding.WAITING,
            thread = currentDetail.threadTotal,
        )
        TodoEditSheet(
            visible = true,
            initialItem = itemSnapshot,
            initialProject = project,
            canWrite = canWrite,
            canOpenThread = false,
            onDismiss = { showEditSheet = false },
            onSave = { _, updatedText, updatedReminder ->
                showEditSheet = false
                scope.launch {
                    if (updatedText != currentDetail.text) {
                        applyCollabWrite(op = "edit", text = updatedText)
                    }
                    if (updatedReminder != currentDetail.reminderOnly && canCollabWrite) {
                        applyCollabWrite(op = "remind", on = updatedReminder)
                    }
                }
            },
            onDelete = {
                showEditSheet = false
                scope.launch {
                    val ok = applyCollabWrite(op = "remove")
                    if (ok) {
                        onDeleted?.invoke() ?: onDismiss?.invoke()
                    }
                }
            },
        )
    }

    DestructiveConfirmDialog(
        visible = showDeleteConfirm && currentDetail != null,
        title = stringResource(R.string.delete_this_todo),
        message = currentDetail?.text.orEmpty().take(160),
        confirmLabel = stringResource(R.string.delete),
        onConfirm = {
            showDeleteConfirm = false
            scope.launch {
                val ok = applyCollabWrite(op = "remove")
                if (ok) {
                    onDeleted?.invoke() ?: onDismiss?.invoke()
                }
            }
        },
        onDismiss = { showDeleteConfirm = false },
    )
}

@Composable
private fun TodoStandingCard(
    detail: TodoDetail,
    mac: MacState?,
    macName: String,
    matchingAgent: AgentItem?,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)?,
    onOpenLink: ((String) -> Unit)?,
    onOpenTodoRef: ((String) -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    AHCard {
        TodoStandingBadge(
            detail = detail,
            onClick = if (matchingAgent != null && onOpenAgent != null) {
                { onOpenAgent(matchingAgent.macId, matchingAgent.agentKey) }
            } else {
                null
            },
        )

        Spacer(modifier = Modifier.height(10.dp))

        Box(modifier = Modifier.semantics { testTag = "todo-detail-text" }) {
            NativeMarkdownView(
                markdown = detail.text,
                baseStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                onLinkClick = onOpenLink,
                onTodoClick = onOpenTodoRef,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        FlowChipRow(horizontalSpacing = 12.dp, verticalSpacing = 6.dp) {
            if (detail.project != null) {
                DetailSourceLabel(
                    icon = Icons.Rounded.Folder,
                    text = detail.project!!.name,
                )
            }
            DetailSourceLabel(
                icon = DeviceIconRegistry.iconFor(mac?.effectiveIcon ?: DeviceIcon.IMAC),
                text = macName,
            )
            if (!detail.agent.isNullOrBlank()) {
                DetailSourceLabel(
                    icon = Icons.Rounded.Person,
                    text = stringResource(R.string.created_by_arg, TodoAgentNames.label(detail.agent!!)),
                )
            }
        }

        if (detail.att > 0L || detail.reminderOnly) {
            Spacer(modifier = Modifier.height(8.dp))
            FlowChipRow {
                if (detail.att > 0L) {
                    AHChip(text = detail.att.toString(), icon = Icons.Rounded.AttachFile)
                }
                if (detail.reminderOnly) {
                    AHChip(
                        text = stringResource(R.string.reminder_only),
                        icon = Icons.Rounded.Notifications,
                        tint = colors.accent,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailSourceLabel(
    icon: ImageVector,
    text: String,
) {
    val colors = AskHumanTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TodoStandingBadge(
    detail: TodoDetail,
    onClick: (() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val standing = TodoStanding.fromWire(detail.state)
    val workingLabel = detail.claimedBy?.let {
        stringResource(R.string.in_progress_arg, TodoAgentNames.label(it))
    }
    val (title, subtitle, icon, tint) = when (standing) {
        TodoStanding.WAITING -> Quadruple(
            stringResource(R.string.waiting_for_your_reply),
            workingLabel,
            Icons.Rounded.Forum,
            colors.attentionOrange,
        )
        TodoStanding.CLAIMED -> Quadruple(
            workingLabel ?: stringResource(R.string.in_progress),
            null,
            Icons.Rounded.SmartToy,
            colors.accent,
        )
        TodoStanding.DONE -> Quadruple(
            if (detail.doneBy != null) {
                stringResource(R.string.completed_by_arg, TodoAgentNames.label(detail.doneBy!!))
            } else {
                stringResource(R.string.done)
            },
            null,
            Icons.Rounded.CheckCircle,
            colors.success,
        )
        TodoStanding.GONE -> Quadruple(
            stringResource(R.string.not_on_this_mac),
            null,
            Icons.AutoMirrored.Rounded.HelpOutline,
            colors.secondaryForeground,
        )
        TodoStanding.PENDING, TodoStanding.UNKNOWN -> Quadruple(
            stringResource(R.string.to_do),
            null,
            Icons.Rounded.RadioButtonUnchecked,
            colors.secondaryForeground,
        )
    }

    val badgeKind = detail.claimedBy?.let(TodoAgentNames::badgeKind)
    val shape = RoundedCornerShape(12.dp)
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Row(
        modifier = Modifier
            .clip(shape)
            .background(tint.copy(alpha = 0.12f), shape)
            .then(clickMod)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { testTag = "todo-detail-state-${detail.state}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (badgeKind != null) {
            AgentBadge(kind = badgeKind, size = 20.dp)
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                color = tint,
                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                )
            }
            if (standing == TodoStanding.DONE && detail.doneAtMs > 0L) {
                RelativeTimeText(
                    epochMillis = detail.doneAtMs,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2,
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun TodoDetailActionsCard(
    detail: TodoDetail,
    mac: MacState?,
    canWrite: Boolean,
    writing: Boolean,
    onToggleComplete: () -> Unit,
    onStartTask: (() -> Unit)?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val standing = TodoStanding.fromWire(detail.state)
    val isDone = standing == TodoStanding.DONE
    val isGone = standing == TodoStanding.GONE
    val canStartTask = !isDone && !isGone && onStartTask != null && (mac == null || mac.caps.newTask)

    AHCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isGone) {
                Button(
                    onClick = onToggleComplete,
                    enabled = canWrite && !writing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDone) colors.accent else colors.success,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "todo-detail-toggle-complete" },
                ) {
                    Icon(
                        imageVector = if (isDone) Icons.Rounded.Restore else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (isDone) R.string.restore else R.string.complete),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canStartTask) {
                OutlinedButton(
                    onClick = onStartTask!!,
                    enabled = !writing,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "todo-detail-start-task" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.new_task),
                        color = colors.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!isDone && !isGone) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEdit,
                    enabled = canWrite && !writing,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "todo-detail-edit" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.edit))
                }
                OutlinedButton(
                    onClick = onDelete,
                    enabled = canWrite && !writing,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "todo-detail-delete" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.delete))
                }
            }
        }
    }
}

@Composable
private fun TodoCollaborationCard(
    detail: TodoDetail,
    releasableClaim: String?,
    remindable: Boolean,
    matchingAgent: AgentItem?,
    canWrite: Boolean,
    writing: Boolean,
    onReleaseClaim: () -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    AHCard {
        if (releasableClaim != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = canWrite && !writing, onClick = onReleaseClaim)
                    .padding(vertical = 4.dp)
                    .semantics { testTag = "todo-detail-release" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = null,
                    tint = if (canWrite) colors.accent else colors.marker,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.release_the_claim),
                        color = if (canWrite) colors.accent else colors.marker,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = stringResource(R.string.the_todo_goes_back_to_the_queue_for_any_agent_to_b56830),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }

            if (matchingAgent != null && onOpenAgent != null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = { onOpenAgent(matchingAgent.macId, matchingAgent.agentKey) },
                    modifier = Modifier.semantics { testTag = "todo-detail-open-agent" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SmartToy,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.view_live_agent),
                        color = colors.accent,
                    )
                }
            }

            if (remindable) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 10.dp),
                    color = colors.separator,
                )
            }
        }

        if (remindable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.reminder_only),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                        text = stringResource(R.string.agents_will_not_claim_or_complete_it),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = detail.reminderOnly,
                    onCheckedChange = onToggleReminder,
                    enabled = canWrite && !writing,
                    modifier = Modifier.semantics { testTag = "todo-detail-reminder" },
                )
            }
        }
    }
}

@Composable
private fun TodoThreadEntryCard(
    entry: TodoThreadEntry,
    onOpenLink: ((String) -> Unit)?,
    onOpenTodoRef: ((String) -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val authorText = when {
        entry.human -> stringResource(R.string.you)
        !entry.by.isNullOrBlank() -> TodoAgentNames.label(entry.by!!)
        else -> stringResource(R.string.agent)
    }

    AHCard(
        modifier = Modifier.semantics { testTag = "todo-thread-entry-${entry.id}" },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = authorText,
                color = colors.heading,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.atMs > 0L) {
                RelativeTimeText(
                    epochMillis = entry.atMs,
                    color = colors.marker,
                    style = AskHumanTextStyles.caption2,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (entry.kind == "question") {
                AHChip(
                    text = stringResource(R.string.question),
                    icon = Icons.AutoMirrored.Rounded.HelpOutline,
                    tint = colors.accent,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        NativeMarkdownView(
            markdown = entry.text,
            baseStyle = MaterialTheme.typography.bodyMedium,
            onLinkClick = onOpenLink,
            onTodoClick = onOpenTodoRef,
        )

        if (entry.files.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowChipRow {
                for (file in entry.files) {
                    AHChip(text = file.name, icon = Icons.Rounded.AttachFile)
                }
            }
        }

        if (entry.kind == "question") {
            Spacer(modifier = Modifier.height(8.dp))
            if (entry.options.isNotEmpty()) {
                FlowChipRow {
                    for (option in entry.options) {
                        val picked = entry.answer?.selected?.contains(option.text) == true
                        AHChip(
                            text = option.text,
                            icon = when {
                                picked -> Icons.Rounded.Check
                                option.recommended -> Icons.Rounded.Star
                                else -> null
                            },
                            tint = when {
                                picked -> colors.success
                                option.recommended -> colors.attentionOrange
                                else -> colors.secondaryForeground
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            val answer = entry.answer
            if (answer != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val answeredBy = when {
                        answer.human -> stringResource(R.string.you_answered)
                        !answer.by.isNullOrBlank() -> stringResource(
                            R.string.arg_answered,
                            TodoAgentNames.label(answer.by!!),
                        )
                        else -> stringResource(R.string.answered)
                    }
                    Text(
                        text = answeredBy,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                    )
                    if (!answer.text.isNullOrBlank()) {
                        Text(
                            text = answer.text!!,
                            color = colors.foreground,
                            style = AskHumanTextStyles.footnote,
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HourglassEmpty,
                        contentDescription = null,
                        tint = colors.attentionOrange,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.no_answer),
                        color = colors.attentionOrange,
                        style = AskHumanTextStyles.caption2,
                    )
                }
            }
        }
    }
}

@Composable
private fun TodoGoneNoticeCard(macName: String) {
    AHCard(modifier = Modifier.semantics { testTag = "todo-detail-gone" }) {
        EmptyStateView(
            title = stringResource(R.string.not_on_this_mac),
            description = stringResource(R.string.it_was_removed_or_it_has_not_reached_arg_yet, macName),
            icon = Icons.AutoMirrored.Rounded.HelpOutline,
        )
    }
}

@Composable
private fun TodoDetailFailureCard(
    failure: TodoFailure,
    macName: String,
    onRetry: () -> Unit,
) {
    val display = todoFailureDisplay(failure, macName)
    AHCard(modifier = Modifier.semantics { testTag = "todo-detail-failure" }) {
        EmptyStateView(
            title = display.title,
            description = display.detail,
            icon = display.icon,
            actions = if (display.canRetry) {
                {
                    OutlinedButton(onClick = onRetry) {
                        Text(text = stringResource(R.string.try_again))
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun TodoNoteBar(
    canWrite: Boolean,
    writing: Boolean,
    onSend: suspend (String) -> Boolean,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    val validation = remember(text) { TodoTextValidation.evaluate(text) }

    Surface(
        color = colors.surface,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .border(width = 0.5.dp, color = colors.separator),
    ) {
        if (!canWrite) {
            Text(
                text = stringResource(R.string.notes_can_be_written_when_the_mac_is_reachable),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp)
                    .semantics { testTag = "todo-note-unavailable" },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val fieldShape = RoundedCornerShape(20.dp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AskHumanSpacing.bottomBarHeight)
                            .clip(fieldShape)
                            .background(colors.secondaryBackground, fieldShape)
                            .border(0.5.dp, colors.hairline, fieldShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            maxLines = 5,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
                            cursorBrush = SolidColor(colors.accent),
                            decorationBox = { inner ->
                                if (text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.write_a_note_on_this_todo),
                                        color = colors.secondaryForeground,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { testTag = "todo-note-field" },
                        )
                    }

                    val enabled = validation.isValid && !writing
                    IconButton(
                        onClick = {
                            val draft = text.trim()
                            text = ""
                            scope.launch {
                                val ok = onSend(draft)
                                // Restore unsent text unless the user already started typing again.
                                if (!ok && text.isEmpty()) {
                                    text = draft
                                }
                            }
                        },
                        enabled = enabled,
                        modifier = Modifier
                            .size(AskHumanSpacing.bottomBarHeight)
                            .clip(CircleShape)
                            .background(
                                if (enabled) colors.accent else colors.tertiaryFill,
                                CircleShape,
                            )
                            .semantics { testTag = "todo-note-send" },
                    ) {
                        if (writing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = stringResource(R.string.send),
                                tint = if (enabled) Color.White else colors.marker,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                if (validation.showCounter) {
                    Text(
                        text = stringResource(
                            R.string.arg_arg_536897,
                            validation.trimmedCount,
                            validation.maxChars,
                        ),
                        color = if (validation.isOverLimit) colors.danger else colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            }
        }
    }
}
