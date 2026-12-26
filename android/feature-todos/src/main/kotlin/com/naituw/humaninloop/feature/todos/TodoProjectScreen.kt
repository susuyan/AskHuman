package com.naituw.humaninloop.feature.todos

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DesktopMac
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.feature.todos.R as TodoR
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHFrostedBottomBar
import com.naituw.humaninloop.design.AHGlassActionPill
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.NoticeBanner
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoMutation
import com.naituw.humaninloop.engine.TodoNotice
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.TodoDoneItem
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoProjectRow
import kotlinx.coroutines.launch

/**
 * Todos of a single project (`ios/AskHuman/Views/Todos/TodoProjectScreen.swift`):
 * - Open (`To do`) and collapsible Completed (`History`) sections
 * - Swipe right to complete or restore. Swipe left to reveal Delete.
 * - Reorder mode supporting Move Up/Down buttons and vertical drag-reorder (`TodoMutation.Reorder`)
 * - Quick inline Add bar at the bottom with auto-scroll to the newly added item
 * - Tap-to-open [TodoDetailView] (via [TodoRefPresenterSheet]) and Edit via [TodoEditSheet]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoProjectScreen(
    target: OpenedTodoProject,
    todosStore: TodosStore,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onStartTaskFromTodo: ((macId: String, projectId: String, todoId: String) -> Unit)? = null,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)? = null,
    onOpenLink: ((String) -> Unit)? = null,
    onOpenTodoRef: ((macId: String?, todoId: String) -> Unit)? = null,
    onOpenRequest: ((macId: String, requestId: String) -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val uiState by todosStore.uiState.collectAsState()
    val engineState by backend.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val isScrolled = rememberIsHeaderScrolled(listState)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    val listKey = remember(target.macId, target.id) { TodosStore.key(target.macId, target.id) }
    val projectList = uiState.listsByKey[listKey]
    val partition = remember(projectList) { projectList?.let { partitionProjectTodos(it) } }

    val mac = remember(engineState.macs, target.macId) {
        engineState.macs.firstOrNull { it.id == target.macId }
    }
    val defaultMacName = stringResource(R.string.the_mac)
    val macName = mac?.name ?: target.macName.ifBlank { defaultMacName }
    val online = mac != null && mac.link == MacLink.ONLINE && mac.caps.todos
    val canWrite = online && projectList?.found == true && uiState.servedByMacId != null
    val canOpenDetail = mac != null && mac.caps.todos && mac.caps.messageRefs

    var loading by remember(listKey) { mutableStateOf(projectList == null) }
    var refreshing by remember(listKey) { mutableStateOf(false) }
    var loadFailure by remember(listKey) { mutableStateOf<TodoFailure?>(null) }
    var reorderMode by remember(listKey) { mutableStateOf(false) }
    var historyOpen by remember(listKey) { mutableStateOf(false) }
    var sendingIds by remember(listKey) { mutableStateOf<Set<String>>(emptySet()) }
    var editingItem by remember(listKey) { mutableStateOf<TodoItem?>(null) }
    var showCreateSheet by remember(listKey) { mutableStateOf(false) }
    var detailTarget by remember(listKey) { mutableStateOf<TodoRefTarget?>(null) }
    var revealEnd by remember(listKey) { mutableStateOf(false) }
    var notice by remember { mutableStateOf<TodoNotice?>(null) }
    val reminderError = stringResource(TodoR.string.todo_reminder_failed)

    val undoLabel = stringResource(R.string.undo)
    val restoredLabel = stringResource(R.string.restore)
    val copiedLabel = stringResource(R.string.copied)

    suspend fun loadProject(isPullRefresh: Boolean = false) {
        if (isPullRefresh) refreshing = true else if (projectList == null) loading = true
        try {
            todosStore.loadList(target.macId, target.id)
            loadFailure = null
        } catch (e: BackendException) {
            if (uiState.listsByKey[listKey] == null) {
                loadFailure = TodoFailure.of(e)
            } else {
                notice = TodoNotice.Unconfirmed
            }
        } finally {
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(listKey, online, engineState.uiForeground) {
        if (!online) {
            loading = false
            loadFailure = TodoFailure.Offline
            return@LaunchedEffect
        }
        todosStore.withWatch(target.macId) {
            launch { loadProject() }
            backend.events.collect { event ->
                if (event is EngineEvent.TodoChangedEvent && event.macId == target.macId) loadProject()
            }
        }
    }

    LaunchedEffect(partition?.openItems?.size, revealEnd) {
        val items = partition?.openItems ?: return@LaunchedEffect
        if (revealEnd && items.isNotEmpty()) {
            revealEnd = false
            val targetIdx = (items.size).coerceAtMost((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
            listState.animateScrollToItem(targetIdx)
        }
    }

    if (partition != null && (partition.openItems.size <= 1 || !canWrite) && reorderMode) {
        reorderMode = false
    }

    val message = notice?.let { todoNoticeMessage(it) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
            notice = null
        }
    }

    suspend fun mutate(mutation: TodoMutation) =
        todosStore.mutate(target.macId, target.id, mutation).also { notice = it.notice }

    fun runItemMutation(
        itemId: String,
        mutation: TodoMutation,
        undoBanner: String? = null,
        undoAction: (suspend () -> Unit)? = null,
    ) {
        scope.launch {
            sendingIds = sendingIds + itemId
            val reply = try {
                mutate(mutation)
            } finally {
                sendingIds = sendingIds - itemId
            }
            val canUndo = if (mutation is TodoMutation.Complete) reply.canRestore(itemId) else reply.accepted
            if (canUndo && undoBanner != null && undoAction != null) {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result = snackbarHostState.showSnackbar(
                    message = undoBanner,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    undoAction()
                }
            }
        }
    }

    fun applyReorder(newOrder: List<String>?) {
        if (newOrder == null || !canWrite) return
        scope.launch {
            mutate(TodoMutation.Reorder(newOrder))
        }
    }

    val openItems = partition?.openItems.orEmpty()
    val drag = remember(openItems, reorderMode) { TodoDrag(listState, openItems) }
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    LaunchedEffect(drag, drag.from) {
        if (drag.from == null) return@LaunchedEffect
        var lastTime = withFrameNanos { it }
        while (drag.from != null) {
            val now = withFrameNanos { it }
            val height = listState.layoutInfo.viewportSize.height
            val distance = when {
                drag.y < edge -> drag.y - edge
                drag.y > height - edge -> drag.y - height + edge
                else -> 0f
            }
            if (distance != 0f) {
                val seconds = (now - lastTime) / 1_000_000_000f
                listState.scrollBy(distance.coerceIn(-edge, edge) * 12f * seconds)
            }
            lastTime = now
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .semantics { testTag = "todo-project-screen" },
        containerColor = colors.groupedBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            AHDetailTopHeader(
                title = target.row.name,
                subtitle = if (engineState.macs.size > 1) macName else null,
                isScrolled = isScrolled,
                onBack = onBack,
                backContentDescription = stringResource(R.string.close),
                backButtonTestTag = "todo-project-back",
                actions = {
                    if (partition != null && partition.openItems.size > 1 && canWrite) {
                        AHGlassActionPill(
                            label = stringResource(if (reorderMode) R.string.done else R.string.reorder),
                            icon = if (reorderMode) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                            active = reorderMode,
                            onClick = { reorderMode = !reorderMode },
                            modifier = Modifier.semantics { testTag = "todo-reorder" },
                        )
                    }
                    if (canWrite && !reorderMode) {
                        AHGlassIconButton(
                            icon = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.add_todo),
                            onClick = { showCreateSheet = true },
                            iconTint = colors.accent,
                            modifier = Modifier.semantics { testTag = "todo-project-add" },
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (projectList?.found != false) {
                TodoAddBar(canWrite = canWrite) { text ->
                    todosStore.addTodo(target, text, reminderOnly = false) { revealEnd = true }
                }
            }
        },
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    loadProject(isPullRefresh = true)
                    todosStore.refresh()
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val headerLines = buildProjectHeaderLines(
                row = target.row,
                macName = if (engineState.macs.size > 1) macName else null,
                macIcon = DeviceIconRegistry.iconFor(mac?.effectiveIcon ?: DeviceIcon.IMAC),
            )
            ReadableWidthContainer {
                LazyColumn(
                    state = listState,
                    modifier = if (reorderMode) drag.modifier(colors.accent, ::applyReorder) else Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        horizontal = AskHumanSpacing.pageMargin,
                        vertical = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (!online && projectList != null && projectList.found) {
                        item(key = "todo-offline") {
                            NoticeBanner(
                                id = "todo-offline",
                                text = stringResource(
                                    R.string.arg_is_not_reachable_this_is_the_last_state_it_a6977d,
                                    macName,
                                ),
                                icon = Icons.Rounded.CloudOff,
                                tint = colors.secondaryForeground,
                            )
                        }
                    }

                    if (headerLines.isNotEmpty()) {
                        item(key = "todo-project-header") {
                            TodoProjectHeaderCard(lines = headerLines)
                        }
                    }

                    when {
                        projectList?.found == false -> {
                            item(key = "todo-project-removed") {
                                EmptyStateView(
                                    title = stringResource(R.string.this_project_is_no_longer_there),
                                    icon = Icons.Rounded.CloudOff,
                                    description = null,
                                )
                            }
                        }
                        partition == null && loading -> {
                            item(key = "todo-project-loading") {
                                SkeletonRows(count = 3, showHeader = false)
                            }
                        }
                        partition == null && loadFailure != null -> {
                            item(key = "todo-project-failure") {
                                val display = todoFailureDisplay(loadFailure!!, macName)
                                AHCard {
                                    EmptyStateView(
                                        title = display.title,
                                        description = display.detail,
                                        icon = display.icon,
                                        actions = if (display.canRetry) {
                                            {
                                                OutlinedButton(onClick = { scope.launch { loadProject() } }) {
                                                    Text(text = stringResource(R.string.try_again))
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                        partition != null -> {
                            // Open ("To do") section header
                            item(key = "todo-open-header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.to_do),
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    Text(
                                        text = partition.pendingTotal.toString(),
                                        color = colors.marker,
                                        style = AskHumanTextStyles.footnote,
                                    )
                                }
                            }

                            if (partition.openItems.isEmpty()) {
                                item(key = "todo-queue-empty") {
                                    AHCard {
                                        Text(
                                            text = stringResource(R.string.nothing_to_do_here),
                                            color = colors.secondaryForeground,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.semantics { testTag = "todo-queue-empty" },
                                        )
                                    }
                                }
                            } else {
                                itemsIndexed(
                                    items = partition.openItems,
                                    key = { _, item -> "open-${item.id}" },
                                ) { index, item ->
                                    val isSending = item.id in sendingIds || item.id.startsWith("local-")
                                    val completedMessage = stringResource(
                                        R.string.completed_arg,
                                        item.text.lineSequence().firstOrNull().orEmpty().take(48),
                                    )
                                    TodoOpenItemRowCard(
                                        item = item,
                                        index = index,
                                        totalCount = partition.openItems.size,
                                        sending = isSending,
                                        canWrite = canWrite,
                                        reorderMode = reorderMode,
                                        onTap = {
                                            if (!reorderMode && !isSending) {
                                                if (canOpenDetail) {
                                                    detailTarget = TodoRefTarget(
                                                        todoRef = item.id,
                                                        preferredMacId = target.macId,
                                                    )
                                                } else {
                                                    editingItem = item
                                                }
                                            }
                                        },
                                        onEdit = { if (!isSending) editingItem = item },
                                        onCopy = {
                                            clipboard.setText(AnnotatedString(item.text))
                                            scope.launch { snackbarHostState.showSnackbar(copiedLabel) }
                                        },
                                        onComplete = {
                                            runItemMutation(
                                                itemId = item.id,
                                                mutation = TodoMutation.Complete(item.id),
                                                undoBanner = completedMessage,
                                                undoAction = {
                                                    mutate(TodoMutation.Restore(item.id))
                                                },
                                            )
                                        },
                                        onDelete = { runItemMutation(item.id, TodoMutation.Remove(item.id)) },
                                        onMoveUp = {
                                            applyReorder(TodoReorderCalculator.moveUp(partition.openItems, item.id))
                                        },
                                        onMoveDown = {
                                            applyReorder(TodoReorderCalculator.moveDown(partition.openItems, item.id))
                                        },
                                        drag = drag,
                                    )
                                }

                                if (partition.hasMorePending) {
                                    item(key = "todo-open-truncated") {
                                        Text(
                                            text = stringResource(
                                                R.string.showing_arg_of_arg,
                                                partition.openItems.size,
                                                partition.pendingTotal.toInt(),
                                            ),
                                            color = colors.secondaryForeground,
                                            style = AskHumanTextStyles.footnote,
                                            modifier = Modifier.padding(horizontal = 4.dp),
                                        )
                                    }
                                }
                            }

                            // Completed ("History") collapsible section
                            if (partition.historyTotal > 0L) {
                                item(key = "todo-history-header") {
                                    val chevronRotation by animateFloatAsState(
                                        targetValue = if (historyOpen) 90f else 0f,
                                        label = "history-chevron",
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { historyOpen = !historyOpen }
                                            .padding(horizontal = 4.dp, vertical = 8.dp)
                                            .semantics { testTag = "todo-history-toggle" },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.history),
                                            color = colors.secondaryForeground,
                                            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        Text(
                                            text = partition.historyTotal.toString(),
                                            color = colors.marker,
                                            style = AskHumanTextStyles.footnote,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = colors.secondaryForeground,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .rotate(chevronRotation),
                                        )
                                    }
                                }

                                if (historyOpen) {
                                    itemsIndexed(
                                        items = partition.completedItems,
                                        key = { _, done -> "done-${done.id}" },
                                    ) { _, done ->
                                        TodoDoneItemRowCard(
                                            item = done,
                                            canWrite = canWrite,
                                            onTap = {
                                                if (canOpenDetail) {
                                                    detailTarget = TodoRefTarget(
                                                        todoRef = done.id,
                                                        preferredMacId = target.macId,
                                                    )
                                                }
                                            },
                                            onRestore = {
                                                runItemMutation(
                                                    itemId = done.id,
                                                    mutation = TodoMutation.Restore(done.id),
                                                    undoBanner = restoredLabel,
                                                    undoAction = {
                                                        mutate(TodoMutation.Complete(done.id))
                                                    },
                                                )
                                            },
                                            onCopy = {
                                                clipboard.setText(AnnotatedString(done.text))
                                                scope.launch { snackbarHostState.showSnackbar(copiedLabel) }
                                            },
                                        )
                                    }
                                    if (partition.hasMoreHistory) {
                                        item(key = "todo-history-truncated") {
                                            Text(
                                                text = stringResource(
                                                    R.string.showing_arg_of_arg,
                                                    partition.completedItems.size,
                                                    partition.historyTotal.toInt(),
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
    }

    // Edit sheet for pending todo
    val activeEdit = editingItem
    TodoEditSheet(
        visible = activeEdit != null,
        initialItem = activeEdit,
        initialProject = target,
        canWrite = canWrite,
        canOpenThread = canOpenDetail,
        onDismiss = { editingItem = null },
        supportsReminder = { canOpenDetail },
        onSave = { _, updatedText, updatedReminder ->
            val current = activeEdit ?: return@TodoEditSheet TodoNotice.ChangedElsewhere
            if (updatedText != current.text) {
                val result = todosStore.mutate(target.macId, target.id, TodoMutation.Edit(current.id, updatedText))
                if (!result.accepted) return@TodoEditSheet result.notice ?: TodoNotice.NotSaved
            }
            if (updatedReminder != current.reminderOnly && canOpenDetail &&
                !todosStore.sendCollabOp(target.macId, target.id, "remind", current.id, on = updatedReminder)
            ) {
                todosStore.uiState.value.notice ?: TodoNotice.NotSaved
            } else null
        },
        onDelete = {
            val current = activeEdit ?: return@TodoEditSheet
            editingItem = null
            runItemMutation(
                itemId = current.id,
                mutation = TodoMutation.Remove(current.id),
            )
        },
        onOpenThread = {
            val current = activeEdit ?: return@TodoEditSheet
            detailTarget = TodoRefTarget(todoRef = current.id, preferredMacId = target.macId)
        },
    )

    // Create sheet triggered from the top bar Add button
    TodoEditSheet(
        visible = showCreateSheet,
        initialItem = null,
        initialProject = target,
        canWrite = canWrite,
        canOpenThread = false,
        onDismiss = { showCreateSheet = false },
        supportsReminder = { canOpenDetail },
        onSave = { project, text, reminderOnly ->
            todosStore.addTodo(project, text, reminderOnly) { reminderFailed ->
                revealEnd = true
                if (reminderFailed) scope.launch { snackbarHostState.showSnackbar(reminderError) }
            }
        },
    )

    // Detail modal sheet for tapped open or completed todo
    TodoRefPresenterSheet(
        target = detailTarget,
        backend = backend,
        todosStore = todosStore,
        onDismiss = {
            detailTarget = null
            scope.launch { loadProject() }
        },
        onStartTaskFromTodo = onStartTaskFromTodo,
        onOpenAgent = onOpenAgent,
        onOpenLink = onOpenLink,
        onOpenTodoRef = onOpenTodoRef,
        onOpenRequest = onOpenRequest,
    )
}

private data class ProjectHeaderLine(
    val icon: ImageVector,
    val text: String,
)

@Composable
private fun buildProjectHeaderLines(
    row: TodoProjectRow,
    macName: String?,
    macIcon: ImageVector,
): List<ProjectHeaderLine> {
    val lines = mutableListOf<ProjectHeaderLine>()
    if (!row.hint.isNullOrBlank()) {
        lines.add(ProjectHeaderLine(Icons.Rounded.Folder, row.hint!!))
    }
    if (!row.repo.isNullOrBlank()) {
        lines.add(ProjectHeaderLine(Icons.Rounded.Link, row.repo!!))
    }
    when (row.scope) {
        "cloudOnly" -> lines.add(
            ProjectHeaderLine(
                Icons.Rounded.Cloud,
                stringResource(R.string.only_in_icloud_no_mac_has_a_folder_for_it),
            ),
        )
        "localOnly" -> lines.add(
            ProjectHeaderLine(
                macIcon,
                if (macName != null) {
                    stringResource(R.string.only_on_arg_not_synced, macName)
                } else {
                    stringResource(R.string.only_on_this_mac_not_synced)
                },
            ),
        )
        else -> {
            if (row.macs.isNotEmpty()) {
                lines.add(
                    ProjectHeaderLine(
                        if (row.macs.size == 1) macIcon else Icons.Rounded.DesktopMac,
                        stringResource(R.string.on_arg, row.macs.joinToString(", ")),
                    ),
                )
            }
        }
    }
    return lines
}

@Composable
private fun TodoProjectHeaderCard(lines: List<ProjectHeaderLine>) {
    val colors = AskHumanTheme.colors
    AHCard(padding = 12.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (line in lines) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = line.icon,
                        contentDescription = null,
                        tint = colors.secondaryForeground,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = line.text,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun TodoOpenItemRowCard(
    item: TodoItem,
    index: Int,
    totalCount: Int,
    sending: Boolean,
    canWrite: Boolean,
    reorderMode: Boolean,
    onTap: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    drag: TodoDrag,
) {
    val colors = AskHumanTheme.colors
    var deleteRevealed by remember(item.id, canWrite, reorderMode) { mutableStateOf(false) }
    var menuExpanded by remember(item.id) { mutableStateOf(false) }

    val cardContent: @Composable () -> Unit = {
        AHCard(
            padding = 0.dp,
            modifier = Modifier
                .combinedClickable(
                    enabled = !sending,
                    onClick = onTap,
                    onLongClick = { if (!reorderMode) menuExpanded = true },
                )
                .semantics { testTag = "todo-row-${item.id}" },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.cardPadding, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (reorderMode) {
                    DisposableEffect(drag, item.id) {
                        onDispose { drag.handles.remove(item.id) }
                    }
                    Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = stringResource(R.string.reorder),
                        tint = if (drag.from == index) colors.accent else colors.secondaryForeground,
                        modifier = Modifier.size(48.dp)
                            .onGloballyPositioned { drag.handles[item.id] = it.boundsInRoot() }
                            .padding(12.dp),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.text,
                        color = if (sending) colors.secondaryForeground else colors.foreground,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val hasMeta = item.att > 0L || item.attOn != null || item.by != null ||
                        item.agent != null || item.hasCollaboration
                    if (hasMeta) {
                        FlowChipRow {
                            when (val status = item.rowStatus) {
                                TodoRowStatus.Plain -> Unit
                                TodoRowStatus.Reminder -> AHChip(
                                    text = stringResource(R.string.reminder_only),
                                    icon = Icons.Rounded.Notifications,
                                )
                                is TodoRowStatus.Waiting -> AHChip(
                                    text = stringResource(R.string.waiting_for_your_reply),
                                    icon = Icons.Rounded.Forum,
                                    agentKind = status.by?.let(TodoAgentNames::badgeKind),
                                    tint = colors.attentionOrange,
                                )
                                is TodoRowStatus.Working -> TodoClaimChip(claimedBy = status.by)
                            }
                            if (item.att > 0L) {
                                AHChip(text = item.att.toString(), icon = Icons.Rounded.AttachFile)
                            }
                            item.attOn?.let { hint ->
                                AHChip(text = "${hint.n} · ${hint.dev}", icon = Icons.Rounded.AttachFile)
                            }
                            item.by?.let { by ->
                                AHChip(text = by, icon = Icons.Rounded.DesktopMac)
                            }
                            item.agent?.let { agent ->
                                AHChip(text = stringResource(R.string.created_by_arg, TodoAgentNames.label(agent)))
                            }
                            if (item.thread > 0L) {
                                AHChip(text = item.thread.toString(), icon = Icons.Rounded.Forum)
                            }
                        }
                    }
                }

                when {
                    sending -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = colors.accent,
                        )
                    }
                    reorderMode -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onMoveUp,
                                enabled = TodoReorderCalculator.canMoveUp(index, totalCount),
                                modifier = Modifier
                                    .size(36.dp)
                                    .semantics { testTag = "todo-move-up-${item.id}" },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = stringResource(R.string.reorder),
                                    tint = if (TodoReorderCalculator.canMoveUp(index, totalCount)) {
                                        colors.foreground
                                    } else {
                                        colors.marker
                                    },
                                )
                            }
                            IconButton(
                                onClick = onMoveDown,
                                enabled = TodoReorderCalculator.canMoveDown(index, totalCount),
                                modifier = Modifier
                                    .size(36.dp)
                                    .semantics { testTag = "todo-move-down-${item.id}" },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.reorder),
                                    tint = if (TodoReorderCalculator.canMoveDown(index, totalCount)) {
                                        colors.foreground
                                    } else {
                                        colors.marker
                                    },
                                )
                            }
                        }
                    }
                    else -> {
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = stringResource(R.string.more),
                                    tint = colors.marker,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                if (canWrite) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.done)) },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.CheckCircle, null, tint = colors.success)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            onComplete()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.edit)) },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                        onClick = {
                                            menuExpanded = false
                                            onEdit()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.copy)) },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                    onClick = {
                                        menuExpanded = false
                                        onCopy()
                                    },
                                )
                                if (canWrite) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(R.string.delete), color = colors.danger)
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Delete, null, tint = colors.danger)
                                        },
                                        onClick = {
                                            menuExpanded = false
                                            deleteRevealed = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (deleteRevealed && canWrite && !sending && !reorderMode) {
        AHCard(padding = 12.dp) {
            Text(item.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { deleteRevealed = false }) { Text(stringResource(R.string.cancel)) }
                TextButton(
                    onClick = {
                        deleteRevealed = false
                        onDelete()
                    },
                    modifier = Modifier.semantics { testTag = "todo-confirm-delete-${item.id}" },
                ) {
                    Text(stringResource(R.string.delete), color = colors.danger)
                }
            }
        }
    } else if (reorderMode || sending || !canWrite) {
        cardContent()
    } else {
        val dismissState = rememberSwipeToDismissBoxState()
        LaunchedEffect(dismissState.currentValue) {
            when (dismissState.currentValue) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    onComplete()
                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    dismissState.snapTo(SwipeToDismissBoxValue.Settled)
                    deleteRevealed = true
                }
                SwipeToDismissBoxValue.Settled -> Unit
            }
        }

        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = true,
            enableDismissFromEndToStart = true,
            backgroundContent = {
                val shape = RoundedCornerShape(AskHumanRadii.card)
                val direction = dismissState.dismissDirection
                val (bg, icon, label, align) = when (direction) {
                    SwipeToDismissBoxValue.StartToEnd -> QuadSwipe(
                        colors.success,
                        Icons.Rounded.CheckCircle,
                        stringResource(R.string.done),
                        Alignment.CenterStart,
                    )
                    SwipeToDismissBoxValue.EndToStart -> QuadSwipe(
                        colors.danger,
                        Icons.Rounded.Delete,
                        stringResource(R.string.delete),
                        Alignment.CenterEnd,
                    )
                    SwipeToDismissBoxValue.Settled -> QuadSwipe(
                        Color.Transparent,
                        Icons.Rounded.CheckCircle,
                        "",
                        Alignment.CenterStart,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(bg, shape)
                        .padding(horizontal = 20.dp),
                    contentAlignment = align,
                ) {
                    if (direction != SwipeToDismissBoxValue.Settled) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(icon, contentDescription = null, tint = Color.White)
                            Text(
                                text = label,
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            },
            content = { cardContent() },
        )
    }
}

private data class QuadSwipe(
    val color: Color,
    val icon: ImageVector,
    val label: String,
    val alignment: Alignment,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun TodoDoneItemRowCard(
    item: TodoDoneItem,
    canWrite: Boolean,
    onTap: () -> Unit,
    onRestore: () -> Unit,
    onCopy: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    var menuExpanded by remember(item.id) { mutableStateOf(false) }

    val cardContent: @Composable () -> Unit = {
        AHCard(
            padding = 0.dp,
            modifier = Modifier
                .combinedClickable(
                    onClick = onTap,
                    onLongClick = { menuExpanded = true },
                )
                .semantics { testTag = "todo-done-${item.id}" },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.cardPadding, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.text,
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowChipRow(horizontalSpacing = 6.dp, verticalSpacing = 2.dp) {
                        if (item.doneAtMs > 0L) {
                            RelativeTimeText(
                                epochMillis = item.doneAtMs,
                                color = colors.marker,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                        if (!item.doneBy.isNullOrBlank()) {
                            Text(
                                text = "· ${stringResource(R.string.completed_by_arg, TodoAgentNames.label(item.doneBy!!))}",
                                color = colors.marker,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                        if (!item.doneOn.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.on_arg_bcb597, item.doneOn!!),
                                color = colors.marker,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                        if (item.thread > 0L) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forum,
                                    contentDescription = null,
                                    tint = colors.marker,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = item.thread.toString(),
                                    color = colors.marker,
                                    style = AskHumanTextStyles.caption2,
                                )
                            }
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.more),
                            tint = colors.marker,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (canWrite) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.restore)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Restore, null, tint = colors.accent)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRestore()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.copy)) },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = {
                                menuExpanded = false
                                onCopy()
                            },
                        )
                    }
                }
            }
        }
    }

    if (!canWrite) {
        cardContent()
    } else {
        val dismissState = rememberSwipeToDismissBoxState()
        LaunchedEffect(dismissState.currentValue) {
            if (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd) {
                onRestore()
                dismissState.snapTo(SwipeToDismissBoxValue.Settled)
            }
        }
        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = true,
            enableDismissFromEndToStart = false,
            backgroundContent = {
                val shape = RoundedCornerShape(AskHumanRadii.card)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(
                            if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                                colors.accent
                            } else {
                                Color.Transparent
                            },
                            shape,
                        )
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, tint = Color.White)
                            Text(
                                text = stringResource(R.string.restore),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            },
            content = { cardContent() },
        )
    }
}

@Composable
private fun TodoAddBar(
    canWrite: Boolean,
    onAdd: suspend (String) -> TodoNotice?,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<TodoNotice?>(null) }
    val validation = remember(text) { TodoTextValidation.evaluate(text) }

    val canSend = canWrite && validation.isValid && !sending
    AHFrostedBottomBar {
        if (!canWrite && text.isEmpty() && error == null) {
            Text(
                text = stringResource(R.string.todos_can_be_added_when_the_mac_is_reachable),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp)
                    .semantics { testTag = "todo-add-unavailable" },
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
                    val fieldShape = RoundedCornerShape(14.dp)
                    val fieldFill = if (colors.isDark) colors.secondaryBackground else colors.tertiaryFill
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = AskHumanSpacing.bottomBarHeight)
                            .clip(fieldShape)
                            .background(fieldFill, fieldShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            enabled = !sending,
                            maxLines = 5,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
                            cursorBrush = SolidColor(colors.accent),
                            decorationBox = { inner ->
                                if (text.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.new_todo),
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
                                .semantics { testTag = "todo-add-field" },
                        )
                    }

                    IconButton(
                        onClick = {
                            val trimmed = text.trim()
                            if (canSend) {
                                sending = true
                                error = null
                                scope.launch {
                                    try {
                                        error = onAdd(trimmed)
                                        if (error == null) text = ""
                                    } finally {
                                        sending = false
                                    }
                                }
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier
                            .size(AskHumanSpacing.bottomBarHeight)
                            .clip(CircleShape)
                            .background(
                                if (canSend) colors.accent else colors.tertiaryFill,
                                CircleShape,
                            )
                            .semantics { testTag = "todo-add-send" },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowUpward,
                            contentDescription = stringResource(R.string.add_todo),
                            tint = if (canSend) Color.White else colors.marker,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                error?.let { TodoWriteError(it) }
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

// Keep the gesture on the list so it survives recycling the original row during auto-scroll.
private class TodoDrag(private val list: LazyListState, private val items: List<TodoItem>) {
    val handles = mutableMapOf<String, Rect>()
    var from by mutableStateOf<Int?>(null)
    var y by mutableFloatStateOf(0f)
    private var origin = Offset.Zero
    private val indices = items.mapIndexed { i, item -> "open-${item.id}" to i }.toMap()

    private fun insertion(): Pair<Int, Float>? {
        val layout = list.layoutInfo
        val rows = layout.visibleItemsInfo.filter { it.key in indices }
        val pointer = y - layout.beforeContentPadding
        val next = rows.firstOrNull { pointer < it.offset + it.size / 2f }
        val anchor = next ?: rows.lastOrNull() ?: return null
        val index = indices.getValue(anchor.key as String)
        val top = (layout.beforeContentPadding + anchor.offset).toFloat()
        return if (next != null) index to top else (index + 1) to (top + anchor.size)
    }

    fun modifier(color: Color, onDrop: (List<String>?) -> Unit): Modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawWithContent {
            drawContent()
            if (from != null) insertion()?.let { (_, line) ->
                drawLine(color, Offset(0f, line), Offset(size.width, line), 3.dp.toPx())
            }
        }
        .pointerInput(this) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val id = handles.entries.firstOrNull { it.value.contains(origin + down.position) }?.key
                    ?: return@awaitEachGesture
                val start = indices["open-$id"] ?: return@awaitEachGesture
                down.consume()
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                            ?: break
                        if (change.isConsumed) break
                        change.consume()
                        y = change.position.y
                        if (from == null && kotlin.math.abs(y - down.position.y) > viewConfiguration.touchSlop) {
                            from = start
                        }
                        if (!change.pressed) {
                            if (from == null) break
                            val slot = insertion()?.first ?: break
                            val target = if (slot > start) slot - 1 else slot
                            onDrop(TodoReorderCalculator.moveItem(items, start, target))
                            break
                        }
                    }
                } finally {
                    from = null
                }
            }
        }
}
