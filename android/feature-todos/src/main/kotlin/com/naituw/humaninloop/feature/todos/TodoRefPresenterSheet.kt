package com.naituw.humaninloop.feature.todos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.EngineEvent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodosStore

/**
 * Global modal sheet exported for `:app` to present any `askhuman://todo/<id>` link or chip
 * tapped in Inbox, Request Detail, History, or Agents.
 *
 * Resolves the todo across paired Macs (`backend.todoDetail`), handles loading, not-found, and
 * offline states cleanly, and renders the full [TodoDetailView] inside the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoRefPresenterSheet(
    todoRef: String?,
    backend: RemoteBackend,
    todosStore: TodosStore? = null,
    preferredMacId: String? = null,
    onDismiss: () -> Unit,
    onStartTaskFromTodo: ((macId: String, projectId: String, todoId: String) -> Unit)? = null,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)? = null,
    onOpenLink: ((String) -> Unit)? = null,
    onOpenTodoRef: ((macId: String?, todoId: String) -> Unit)? = null,
    onOpenRequest: ((macId: String, requestId: String) -> Unit)? = null,
) {
    if (todoRef == null) return

    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeRef by remember(todoRef, preferredMacId) {
        mutableStateOf(TodoRefTarget(todoRef = todoRef, preferredMacId = preferredMacId))
    }
    var resolution by remember(activeRef) { mutableStateOf<TodoRefResolution>(TodoRefResolution.Loading) }
    var reloadNonce by remember(activeRef) { mutableIntStateOf(0) }

    val scope = rememberCoroutineScope()
    val store = todosStore ?: remember(backend) { TodosStore(backend, scope) }
    val engine by backend.state.collectAsState()
    val online = engine.macs.filter { it.link == MacLink.ONLINE && it.caps.messageRefs }.map { it.id }
    if (resolution !is TodoRefResolution.Found) {
        for (id in online) {
            LaunchedEffect(store, id) {
                store.withWatch(id) {
                    backend.events.collect { event ->
                        if (event is EngineEvent.TodoChangedEvent && event.macId == id) reloadNonce++
                    }
                }
            }
        }
    }
    LaunchedEffect(activeRef, reloadNonce, online) {
        if (resolution is TodoRefResolution.Found) return@LaunchedEffect
        resolution = TodoRefResolution.Loading
        resolution = TodoRefResolver.resolve(
            backend = backend,
            rawTodoRef = activeRef.todoRef,
            preferredMacId = activeRef.preferredMacId,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .semantics { testTag = "todo-ref-sheet" },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.todo_details),
                    color = colors.heading,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.semantics { testTag = "todo-detail-done" },
                ) {
                    Text(
                        text = stringResource(R.string.done),
                        color = colors.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            AHInsetDivider(startIndent = 0.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when (val state = resolution) {
                    TodoRefResolution.Loading -> {
                        Box(modifier = Modifier.padding(AskHumanSpacing.pageMargin)) {
                            SkeletonRows(count = 3, showHeader = false)
                        }
                    }
                    is TodoRefResolution.Found -> {
                        TodoDetailView(
                            macId = state.macId,
                            todoId = state.detail.todoId,
                            backend = backend,
                            todosStore = store,
                            onOpenRequest = onOpenRequest?.let { open ->
                                { macId, requestId ->
                                    onDismiss()
                                    open(macId, requestId)
                                }
                            },
                            initialDetail = state.detail,
                            onDismiss = onDismiss,
                            onDeleted = onDismiss,
                            onStartTaskFromTodo = onStartTaskFromTodo?.let { callback ->
                                { mId, pId, tId ->
                                    onDismiss()
                                    callback(mId, pId, tId)
                                }
                            },
                            onOpenAgent = onOpenAgent?.let { callback ->
                                { mId, agentKey ->
                                    onDismiss()
                                    callback(mId, agentKey)
                                }
                            },
                            onOpenLink = onOpenLink,
                            onOpenTodoRef = { nextMacId, nextTodoId ->
                                val currentId = TodoRefResolver.normalizeTodoId(activeRef.todoRef)
                                if (nextTodoId != currentId) {
                                    if (onOpenTodoRef != null) {
                                        onOpenTodoRef(nextMacId, nextTodoId)
                                    } else {
                                        activeRef = TodoRefTarget(
                                            todoRef = nextTodoId,
                                            preferredMacId = nextMacId ?: state.macId,
                                        )
                                    }
                                }
                            },
                        )
                    }
                    is TodoRefResolution.NotFound -> {
                        val macLabel = state.macName ?: stringResource(R.string.your_computer)
                        EmptyStateView(
                            title = stringResource(R.string.not_on_this_computer),
                            description = stringResource(
                                R.string.it_was_removed_or_it_has_not_reached_arg_yet,
                                macLabel,
                            ),
                            icon = Icons.AutoMirrored.Rounded.HelpOutline,
                            actions = {
                                OutlinedButton(onClick = { reloadNonce += 1 }) {
                                    Text(text = stringResource(R.string.try_again))
                                }
                            },
                        )
                    }
                    is TodoRefResolution.Offline -> {
                        val macLabel = state.macName ?: stringResource(R.string.your_computer)
                        EmptyStateView(
                            title = stringResource(R.string.computer_not_reachable),
                            description = stringResource(
                                R.string.arg_is_not_reachable_its_todos_show_up_here_when_it_df69de,
                                macLabel,
                            ),
                            icon = Icons.Rounded.CloudOff,
                            actions = {
                                OutlinedButton(onClick = { reloadNonce += 1 }) {
                                    Text(text = stringResource(R.string.try_again))
                                }
                            },
                        )
                    }
                    is TodoRefResolution.Failed -> {
                        val display = todoFailureDisplay(state.failure, state.macName)
                        EmptyStateView(
                            title = display.title,
                            description = display.detail,
                            icon = display.icon,
                            actions = if (display.canRetry) {
                                {
                                    OutlinedButton(onClick = { reloadNonce += 1 }) {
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
        }
    }
}

/** Convenience overload accepting a [TodoRefTarget]. */
@Composable
fun TodoRefPresenterSheet(
    target: TodoRefTarget?,
    backend: RemoteBackend,
    todosStore: TodosStore? = null,
    onDismiss: () -> Unit,
    onStartTaskFromTodo: ((macId: String, projectId: String, todoId: String) -> Unit)? = null,
    onOpenAgent: ((macId: String, agentKey: String) -> Unit)? = null,
    onOpenLink: ((String) -> Unit)? = null,
    onOpenTodoRef: ((macId: String?, todoId: String) -> Unit)? = null,
    onOpenRequest: ((macId: String, requestId: String) -> Unit)? = null,
) {
    TodoRefPresenterSheet(
        todoRef = target?.todoRef,
        backend = backend,
        todosStore = todosStore,
        preferredMacId = target?.preferredMacId,
        onDismiss = onDismiss,
        onStartTaskFromTodo = onStartTaskFromTodo,
        onOpenAgent = onOpenAgent,
        onOpenLink = onOpenLink,
        onOpenTodoRef = onOpenTodoRef,
        onOpenRequest = onOpenRequest,
    )
}
