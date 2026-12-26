package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjects
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI-ready snapshot for the Todos tab (`TodosStore`).
 */
data class TodosUiState(
    val source: TodoSource? = null,
    val servedByMacId: String? = null,
    val loadState: TodoLoadState = TodoLoadState.Idle,
    val projects: TodoProjects? = null,
    val listedProjects: List<TodoListedProject> = emptyList(),
    val sections: List<TodoSection> = emptyList(),
    val searchQuery: String = "",
    val emptyExpanded: Boolean = false,
    val modes: Map<String, TodoMode> = emptyMap(),
    val choices: List<TodoSourceChoice> = emptyList(),
    val syncLine: TodoSyncLine? = null,
    val listsByKey: Map<String, ProjectTodos> = emptyMap(),
    val activeDetail: TodoDetail? = null,
    val notice: TodoNotice? = null,
)

/**
 * Multi-Mac / iCloud todo projection controller driving [RemoteBackend] todo endpoints.
 * Mirrors `AHCore/TodosStore.swift` & `TodoDetailStore.swift`.
 */
class TodosStore(
    private val backend: RemoteBackend,
    private val scope: CoroutineScope,
    private val clock: EngineClock = SystemEngineClock,
) {
    private val _uiState = MutableStateFlow(TodosUiState())
    val uiState: StateFlow<TodosUiState> = _uiState.asStateFlow()

    private val otherMacProjects = HashMap<String, TodoProjects>()
    private var lastICloudMacId: String? = null
    private var watchingMacId: String? = null

    init {
        scope.launch {
            backend.events.collect { event ->
                if (event is EngineEvent.TodoChangedEvent) {
                    val current = _uiState.value
                    if (event.macId == current.servedByMacId || current.source == TodoSource.ICloud) {
                        refresh()
                    }
                }
            }
        }
    }

    suspend fun selectSource(source: TodoSource) {
        updateWatch(null)
        _uiState.value = _uiState.value.copy(source = source, notice = null)
        refresh()
    }

    fun setSearchQuery(query: String) {
        val s = _uiState.value
        val src = s.source ?: return
        _uiState.value = s.copy(
            searchQuery = query,
            sections = TodoRows.sections(s.listedProjects, src, query, s.emptyExpanded),
        )
    }

    fun setEmptyExpanded(expanded: Boolean) {
        val s = _uiState.value
        val src = s.source ?: return
        _uiState.value = s.copy(
            emptyExpanded = expanded,
            sections = TodoRows.sections(s.listedProjects, src, s.searchQuery, expanded),
        )
    }

    suspend fun refresh() {
        val macs = backend.state.value.macs
        if (macs.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                source = null,
                loadState = TodoLoadState.Failed(TodoFailure.NoMacs),
                choices = emptyList(),
                listedProjects = emptyList(),
                sections = emptyList(),
            )
            return
        }
        val modes = _uiState.value.modes.toMutableMap()
        val chosen = _uiState.value.source ?: TodoSources.initial(null, macs, modes) ?: return
        _uiState.value = _uiState.value.copy(
            source = chosen,
            loadState = TodoLoadState.Loading,
            choices = TodoSources.choices(macs, modes),
        )

        when (chosen) {
            is TodoSource.Mac -> loadFromSingleMac(chosen.macId, macs, modes)
            TodoSource.ICloud -> loadFromICloud(macs, modes)
        }
    }

    suspend fun loadList(macId: String, projectId: String): ProjectTodos {
        val list = backend.todoList(macId, projectId)
        val key = key(macId, projectId)
        val next = _uiState.value.listsByKey.toMutableMap()
        next[key] = list
        _uiState.value = _uiState.value.copy(listsByKey = next)
        return list
    }

    suspend fun applyMutation(macId: String, projectId: String, mutation: TodoMutation): Boolean {
        val listKey = key(macId, projectId)
        val previous = _uiState.value.listsByKey[listKey]
        if (previous != null) {
            val optimistic = mutation.apply(previous, clock.nowMs())
            val next = _uiState.value.listsByKey.toMutableMap()
            next[listKey] = optimistic
            _uiState.value = _uiState.value.copy(listsByKey = next, notice = null)
        }

        val op = mutation.toOperation(clientMsgId = Bytes.newMsgId(), projectId = projectId)
        return try {
            val ack = backend.todoApply(macId, op)
            val nextMap = _uiState.value.listsByKey.toMutableMap()
            if (ack.list != null) {
                nextMap[listKey] = ack.list!!
            }
            val notice = when (ack.status) {
                "ok" -> null
                "notFound" -> TodoNotice.ChangedElsewhere
                "rejected" -> TodoNotice.Refused(ack.reason ?: "rejected")
                else -> TodoNotice.NotSaved
            }
            _uiState.value = _uiState.value.copy(listsByKey = nextMap, notice = notice)
            ack.status == "ok"
        } catch (e: BackendException) {
            val nextMap = _uiState.value.listsByKey.toMutableMap()
            if (previous != null) nextMap[listKey] = previous
            val notice = when (e) {
                is BackendException.MacOffline, is BackendException.UnknownMac -> TodoNotice.Offline
                is BackendException.TimedOut -> TodoNotice.Unconfirmed
                else -> TodoNotice.Refused(e.message ?: "failed")
            }
            _uiState.value = _uiState.value.copy(listsByKey = nextMap, notice = notice)
            false
        }
    }

    suspend fun loadTodoDetail(macId: String, todoId: String): TodoDetail {
        val detail = backend.todoDetail(macId, todoId)
        _uiState.value = _uiState.value.copy(activeDetail = detail)
        return detail
    }

    suspend fun sendCollabOp(macId: String, projectId: String, op: String, todoId: String, text: String? = null, on: Boolean? = null): Boolean {
        val wireOp = TodoOperation(
            clientMsgId = Bytes.newMsgId(),
            id = projectId,
            op = op,
            todoId = todoId,
            text = text,
            on = on,
        )
        return try {
            val ack = backend.todoApply(macId, wireOp)
            if (ack.list != null) {
                val nextMap = _uiState.value.listsByKey.toMutableMap()
                nextMap[key(macId, projectId)] = ack.list!!
                _uiState.value = _uiState.value.copy(listsByKey = nextMap)
            }
            ack.status == "ok"
        } catch (_: Exception) {
            false
        }
    }

    suspend fun stopWatching() {
        updateWatch(null)
    }

    private suspend fun loadFromSingleMac(macId: String, macs: List<MacState>, modes: MutableMap<String, TodoMode>) {
        val mac = macs.firstOrNull { it.id == macId }
        if (mac == null || !mac.caps.todos) {
            _uiState.value = _uiState.value.copy(
                loadState = TodoLoadState.Failed(if (mac == null) TodoFailure.Offline else TodoFailure.NeedsUpdate),
            )
            return
        }
        try {
            val reply = backend.todoProjects(macId)
            TodoMode.fromWire(reply.mode)?.let { modes[macId] = it }
            updateWatch(macId)
            val source = TodoSource.Mac(macId)
            val listed = TodoRows.listed(reply, source, macId, macs, emptyMap())
            val s = _uiState.value
            _uiState.value = s.copy(
                servedByMacId = macId,
                loadState = TodoLoadState.Loaded,
                projects = reply,
                listedProjects = listed,
                sections = TodoRows.sections(listed, source, s.searchQuery, s.emptyExpanded),
                modes = modes.toMap(),
                choices = TodoSources.choices(macs, modes),
                syncLine = reply.sync?.let(TodoSyncLine::derive),
            )
        } catch (e: Throwable) {
            _uiState.value = _uiState.value.copy(
                loadState = TodoLoadState.Failed(TodoFailure.of(e)),
                modes = modes.toMap(),
                choices = TodoSources.choices(macs, modes),
            )
        }
    }

    private suspend fun loadFromICloud(macs: List<MacState>, modes: MutableMap<String, TodoMode>) {
        val candidates = TodoSources.icloudCandidates(macs, modes, lastICloudMacId)
        if (candidates.isEmpty()) {
            val anyOnline = macs.any { it.link == MacLink.ONLINE }
            _uiState.value = _uiState.value.copy(
                loadState = TodoLoadState.Failed(TodoFailure.NoSyncMac(anyOnline)),
                choices = TodoSources.choices(macs, modes),
            )
            return
        }
        var servedBy: String? = null
        var reply: TodoProjects? = null
        for (macId in candidates) {
            try {
                val res = backend.todoProjects(macId)
                TodoMode.fromWire(res.mode)?.let { modes[macId] = it }
                if (res.mode == "icloud") {
                    servedBy = macId
                    reply = res
                    lastICloudMacId = macId
                    break
                } else {
                    otherMacProjects[macId] = res
                }
            } catch (_: Throwable) {
                // Try next candidate.
            }
        }
        if (servedBy == null || reply == null) {
            val anyOnline = macs.any { it.link == MacLink.ONLINE }
            _uiState.value = _uiState.value.copy(
                loadState = TodoLoadState.Failed(TodoFailure.NoSyncMac(anyOnline)),
                modes = modes.toMap(),
                choices = TodoSources.choices(macs, modes),
            )
            return
        }
        updateWatch(servedBy)
        val listed = TodoRows.listed(reply, TodoSource.ICloud, servedBy, macs, otherMacProjects)
        val s = _uiState.value
        _uiState.value = s.copy(
            servedByMacId = servedBy,
            loadState = TodoLoadState.Loaded,
            projects = reply,
            listedProjects = listed,
            sections = TodoRows.sections(listed, TodoSource.ICloud, s.searchQuery, s.emptyExpanded),
            modes = modes.toMap(),
            choices = TodoSources.choices(macs, modes),
            syncLine = reply.sync?.let(TodoSyncLine::derive),
        )
    }

    private suspend fun updateWatch(macId: String?) {
        val prev = watchingMacId
        if (prev == macId) return
        if (prev != null) backend.todoWatch(prev, false)
        watchingMacId = macId
        if (macId != null) backend.todoWatch(macId, true)
    }

    companion object {
        fun key(macId: String, projectId: String): String = "$macId|$projectId"
    }
}
