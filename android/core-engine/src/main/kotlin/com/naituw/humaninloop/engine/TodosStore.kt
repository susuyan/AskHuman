package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjects
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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
    val partialFailure: TodoFailure? = null,
) {
    fun filteredSections(): List<TodoSection> =
        source?.let { TodoRows.sections(listedProjects, it, searchQuery, emptyExpanded) }.orEmpty()
}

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

    // Publish only the newest refresh. A source change also invalidates in-flight list reads and writes.
    private var refreshId = 0L
    private var sourceId = 0L
    private var detailId = 0L
    private var lastICloudMacId: String? = null
    private val projectsByMac = mutableMapOf<String, TodoProjects>()
    private val listVersions = mutableMapOf<String, Long>()
    private val watchLock = Mutex()
    private val readers = mutableMapOf<String, Int>()

    suspend fun withWatch(macId: String, read: suspend () -> Unit) {
        var entered = false
        try {
            watchLock.withLock {
                val count = readers[macId] ?: 0
                readers[macId] = count + 1
                entered = true
                if (count == 0) backend.todoWatch(macId, true)
            }
            read()
        } finally {
            if (entered) {
                withContext(NonCancellable) {
                    watchLock.withLock {
                        val count = (readers[macId] ?: 1) - 1
                        if (count <= 0) {
                            readers.remove(macId)
                            backend.todoWatch(macId, false)
                        } else {
                            readers[macId] = count
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query).withSections()
    }

    @Synchronized
    fun setEmptyExpanded(expanded: Boolean) {
        _uiState.value = _uiState.value.copy(emptyExpanded = expanded).withSections()
    }

    private fun TodosUiState.withSections() = copy(
        sections = filteredSections(),
    )

    private fun switchTo(source: TodoSource?, macs: List<MacState>, modes: Map<String, TodoMode>) {
        sourceId++
        detailId++
        listVersions.clear()
        val cachedId = when (source) {
            is TodoSource.Mac -> source.macId
            TodoSource.ICloud -> lastICloudMacId?.takeIf { modes[it] == TodoMode.ICLOUD }
            null -> null
        }
        val cached = cachedId?.let(projectsByMac::get)
        val rows = if (source != null && cachedId != null && cached != null) {
            TodoRows.listed(cached, source, cachedId, macs, projectsByMac)
        } else emptyList()
        _uiState.value = TodosUiState(
            source = source,
            projects = cached,
            listedProjects = rows,
            loadState = if (source != null) TodoLoadState.Loading else TodoLoadState.Failed(TodoFailure.NoMacs),
            syncLine = cached?.sync?.let(TodoSyncLine::derive),
            modes = modes,
            choices = if (source == null) emptyList() else TodoSources.choices(macs, modes),
        ).withSections()
    }

    suspend fun selectSource(source: TodoSource) = refreshProjects(source)

    suspend fun refresh() = refreshProjects(null)

    private suspend fun refreshProjects(requested: TodoSource?) {
        val macs = backend.state.value.macs
        val source: TodoSource
        val order: List<String>
        val ticket = synchronized(this) {
            refreshId++
            val ids = macs.map { it.id }.toSet()
            projectsByMac.keys.retainAll(ids)
            val modes = _uiState.value.modes.filterKeys { it in ids }
            val chosen = requested ?: TodoSources.initial(_uiState.value.source, macs, modes)
            if (chosen == null || chosen != _uiState.value.source) switchTo(chosen, macs, modes)
            source = chosen ?: return
            val single = (source as? TodoSource.Mac)?.macId
            val candidates = TodoSources.icloudCandidates(macs, modes, lastICloudMacId)
            order = (listOfNotNull(single) + candidates + macs.map { it.id }).distinct()
            _uiState.value = _uiState.value.copy(
                loadState = TodoLoadState.Loading,
                choices = TodoSources.choices(macs, modes),
                modes = modes,
                partialFailure = null,
            )
            refreshId
        }

        var server: String? = null
        var failure: TodoFailure? = null
        for (id in order) {
            val mac = macs.firstOrNull { it.id == id }
            val primary = source == TodoSource.Mac(id)
            if (mac == null || mac.link != MacLink.ONLINE || !mac.caps.todos) {
                if (primary) {
                    failure = if (mac?.link == MacLink.ONLINE) TodoFailure.NeedsUpdate else TodoFailure.Offline
                    break
                }
                continue
            }
            val reply = try {
                backend.todoProjects(id)
            } catch (error: BackendException) {
                if (primary || _uiState.value.modes[id] != TodoMode.LOCAL) failure = TodoFailure.of(error)
                if (primary) break
                continue
            }
            synchronized(this) {
                if (ticket != refreshId) return
                projectsByMac[id] = reply
                val mode = TodoMode.fromWire(reply.mode) ?: TodoMode.LOCAL
                val modes = _uiState.value.modes + (id to mode)
                if (primary && TodoSources.isAbsorbed(id, macs, modes)) {
                    switchTo(TodoSource.ICloud, macs, modes)
                }
                val current = _uiState.value
                val active = current.source ?: return
                if (primary || (server == null && active == TodoSource.ICloud && mode == TodoMode.ICLOUD)) {
                    server = id
                    if (active == TodoSource.ICloud) lastICloudMacId = id
                }
                val servedBy = server
                val state = current.copy(modes = modes, choices = TodoSources.choices(macs, modes))
                _uiState.value = if (servedBy != null) {
                    val projects = projectsByMac.getValue(servedBy)
                    state.copy(
                        servedByMacId = servedBy,
                        projects = projects,
                        syncLine = projects.sync?.let(TodoSyncLine::derive),
                        loadState = TodoLoadState.Loaded,
                        listedProjects = TodoRows.listed(projects, active, servedBy, macs, projectsByMac),
                    ).withSections()
                } else state
            }
        }
        synchronized(this) {
            if (ticket != refreshId) return
            val state = _uiState.value
            _uiState.value = if (server == null) {
                state.copy(
                    servedByMacId = null,
                    loadState = TodoLoadState.Failed(failure ?: TodoFailure.NoSyncMac(macs.any { it.link == MacLink.ONLINE })),
                )
            } else state.copy(partialFailure = failure.takeIf { state.source == TodoSource.ICloud })
        }
    }

    private fun advance(key: String): Long {
        val next = (listVersions[key] ?: 0) + 1
        listVersions[key] = next
        return next
    }

    private fun putList(key: String, list: ProjectTodos) {
        val state = _uiState.value
        _uiState.value = state.copy(listsByKey = state.listsByKey + (key to list))
    }

    suspend fun loadList(macId: String, projectId: String): ProjectTodos {
        val key = key(macId, projectId)
        val (source, version) = synchronized(this) { sourceId to advance(key) }
        val list = backend.todoList(macId, projectId)
        synchronized(this) {
            if (source == sourceId && version == listVersions[key]) putList(key, list)
        }
        return list
    }

    suspend fun loadTodoDetail(macId: String, todoId: String): TodoDetail {
        val ticket = synchronized(this) { ++detailId }
        val detail = backend.todoDetail(macId, todoId)
        synchronized(this) {
            if (ticket == detailId) _uiState.value = _uiState.value.copy(activeDetail = detail)
        }
        return detail
    }

    suspend fun applyMutation(macId: String, projectId: String, mutation: TodoMutation): Boolean =
        mutate(macId, projectId, mutation).accepted

    suspend fun mutate(macId: String, projectId: String, mutation: TodoMutation): TodoWriteResult =
        write(macId, mutation.toOperation(Bytes.newMsgId(), projectId), mutation)

    suspend fun sendCollabOp(
        macId: String,
        projectId: String,
        op: String,
        todoId: String,
        text: String? = null,
        on: Boolean? = null,
    ): Boolean = write(
        macId, TodoOperation(Bytes.newMsgId(), projectId, op, todoId, text, on = on),
    ).accepted

    // A deep link can legitimately target a Mac outside the selected source.
    suspend fun writeDetail(macId: String, operation: TodoOperation): TodoWriteResult =
        write(macId, operation, fromDetail = true)

    private suspend fun write(
        macId: String,
        operation: TodoOperation,
        mutation: TodoMutation? = null,
        fromDetail: Boolean = false,
    ): TodoWriteResult {
        val key = key(macId, operation.id)
        val previous: ProjectTodos?
        val source: Long
        val version = synchronized(this) {
            val state = _uiState.value
            previous = state.listsByKey[key]
            val mac = backend.state.value.macs.firstOrNull { it.id == macId }
            val problem = when {
                mac?.link != MacLink.ONLINE || !mac.caps.todos -> TodoNotice.Offline
                operation.op == "remind" && !mac.caps.messageRefs -> TodoNotice.NotSaved
                previous?.found == false -> TodoNotice.Refused("unknownProject")
                !fromDetail && state.source != null &&
                    (state.servedByMacId == null || state.listedProjects.none { it.key == key }) -> TodoNotice.ChangedElsewhere
                else -> null
            }
            if (problem != null) {
                _uiState.value = state.copy(notice = problem)
                return TodoWriteResult(notice = problem)
            }
            source = sourceId
            if (previous != null && mutation != null) putList(key, mutation.apply(previous, clock.nowMs()))
            advance(key)
        }
        val result = try {
            val ack = backend.todoApply(macId, operation)
            TodoWriteResult(ack, when (ack.status) {
                "ok" -> null
                "notFound" -> TodoNotice.ChangedElsewhere
                "rejected" -> TodoNotice.Refused(ack.reason ?: "rejected")
                else -> TodoNotice.NotSaved
            })
        } catch (error: BackendException) {
            TodoWriteResult(notice = when (error) {
                is BackendException.MacOffline, is BackendException.UnknownMac -> TodoNotice.Offline
                is BackendException.TimedOut -> TodoNotice.Unconfirmed
                else -> TodoNotice.Refused(error.message ?: "failed")
            })
        } catch (cancelled: CancellationException) {
            synchronized(this) {
                if (source == sourceId && version == listVersions[key] && previous != null) putList(key, previous)
            }
            throw cancelled
        }
        synchronized(this) {
            if (source != sourceId) return result
            val authoritative = result.ack?.list
            val newerEdit = version != listVersions[key]
            if (!newerEdit) {
                if (authoritative != null) putList(key, authoritative)
                else if (previous != null) putList(key, previous)
            }
            _uiState.value = _uiState.value.copy(notice = result.notice)
            if (newerEdit || (authoritative == null && (result.accepted || result.notice == TodoNotice.Unconfirmed))) {
                scope.launch {
                    if (synchronized(this@TodosStore) { source != sourceId }) return@launch
                    try {
                        loadList(macId, operation.id)
                    } catch (error: BackendException) {
                        synchronized(this@TodosStore) {
                            if (source == sourceId) _uiState.value = _uiState.value.copy(partialFailure = TodoFailure.of(error))
                        }
                    }
                }
            }
        }
        return result
    }

    companion object {
        fun key(macId: String, projectId: String): String = "$macId|$projectId"
    }
}

data class TodoWriteResult(val ack: TodoAck? = null, val notice: TodoNotice? = null) {
    val accepted: Boolean get() = ack?.status == "ok"
    fun canRestore(todoId: String): Boolean =
        accepted && ack?.list?.let { it.found && it.history.any { item -> item.id == todoId } } == true
}
