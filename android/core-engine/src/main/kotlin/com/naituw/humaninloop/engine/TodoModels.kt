package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.TodoDoneItem
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoSyncInfo
import com.naituw.humaninloop.protocol.Wire

// Pure todo source projection, search, sync status, and optimistic mutations.
// Mirrors `AHCore/TodoModels.swift`.

sealed class TodoSource {
    data object ICloud : TodoSource()
    data class Mac(val macId: String) : TodoSource()

    val stored: String
        get() = when (this) {
            ICloud -> "icloud"
            is Mac -> "mac:$macId"
        }

    companion object {
        fun fromStored(stored: String?): TodoSource? {
            if (stored == null) return null
            return when {
                stored == "icloud" -> ICloud
                stored.startsWith("mac:") && stored.length > 4 -> Mac(stored.substring(4))
                else -> null
            }
        }
    }
}

enum class TodoMode(val wireValue: String) {
    LOCAL("local"),
    ICLOUD("icloud");

    companion object {
        fun fromWire(raw: String): TodoMode? = entries.firstOrNull { it.wireValue == raw }
    }
}

sealed class TodoFailure {
    data object NoMacs : TodoFailure()
    data object Offline : TodoFailure()
    data object TimedOut : TodoFailure()
    data object NeedsUpdate : TodoFailure()
    data class NoSyncMac(val anyOnline: Boolean) : TodoFailure()
    data class Other(val message: String) : TodoFailure()

    companion object {
        fun of(error: Throwable): TodoFailure = when (error) {
            is BackendException.MacOffline, is BackendException.UnknownMac -> Offline
            is BackendException.TimedOut -> TimedOut
            is BackendException.Rejected -> if (error.reason == "unsupported") NeedsUpdate else Other(error.reason)
            is BackendException.Unavailable -> Other(error.reason)
            is BackendException.Invalid -> Other(error.reason)
            else -> Other(error.message ?: "Unknown error")
        }
    }
}

sealed class TodoLoadState {
    data object Idle : TodoLoadState()
    data object Loading : TodoLoadState()
    data object Loaded : TodoLoadState()
    data class Failed(val failure: TodoFailure) : TodoLoadState()

    val isFailed: Boolean get() = this is Failed
}

data class TodoSourceChoice(
    val source: TodoSource,
    val title: String?,
    val availability: Availability,
    val syncs: Boolean,
    val members: List<Member> = emptyList(),
) {
    enum class Availability { AVAILABLE, OFFLINE, NEEDS_UPDATE, NO_SYNC }
    data class Member(val name: String, val online: Boolean)

    val id: String get() = source.stored
}

object TodoSources {
    fun isAbsorbed(macId: String, macs: List<MacState>, modes: Map<String, TodoMode>): Boolean =
        macs.size > 1 && modes[macId] == TodoMode.ICLOUD && macs.any { it.id == macId }

    fun choices(macs: List<MacState>, modes: Map<String, TodoMode>): List<TodoSourceChoice> {
        val behind = macs.filter { modes[it.id] == TodoMode.ICLOUD }
        val icloud = TodoSourceChoice(
            source = TodoSource.ICloud,
            title = null,
            availability = if (behind.isEmpty()) TodoSourceChoice.Availability.NO_SYNC else TodoSourceChoice.Availability.AVAILABLE,
            syncs = true,
            members = if (macs.size > 1) {
                behind.map { TodoSourceChoice.Member(it.name, it.link == MacLink.ONLINE) }
            } else {
                emptyList()
            },
        )
        val out = mutableListOf(icloud)
        for (mac in macs) {
            if (isAbsorbed(mac.id, macs, modes)) continue
            val availability = when {
                mac.link != MacLink.ONLINE -> TodoSourceChoice.Availability.OFFLINE
                !mac.caps.todos -> TodoSourceChoice.Availability.NEEDS_UPDATE
                else -> TodoSourceChoice.Availability.AVAILABLE
            }
            out.add(
                TodoSourceChoice(
                    source = TodoSource.Mac(mac.id),
                    title = mac.name,
                    availability = availability,
                    syncs = modes[mac.id] == TodoMode.ICLOUD,
                ),
            )
        }
        return out
    }

    fun initial(stored: TodoSource?, macs: List<MacState>, modes: Map<String, TodoMode>): TodoSource? {
        if (macs.isEmpty()) return null
        when (stored) {
            TodoSource.ICloud -> {
                if (macs.any { it.caps.todos && modes[it.id] != TodoMode.LOCAL }) return TodoSource.ICloud
            }
            is TodoSource.Mac -> {
                if (macs.any { it.id == stored.macId }) {
                    return if (isAbsorbed(stored.macId, macs, modes)) TodoSource.ICloud else stored
                }
            }
            null -> Unit
        }
        if (macs.size == 1) return TodoSource.Mac(macs[0].id)
        if (macs.any { it.caps.todos && modes[it.id] == TodoMode.ICLOUD }) return TodoSource.ICloud
        val online = macs.firstOrNull { it.link == MacLink.ONLINE && it.caps.todos }
        return TodoSource.Mac((online ?: macs[0]).id)
    }

    fun icloudCandidates(
        macs: List<MacState>,
        modes: Map<String, TodoMode>,
        lastUsed: String?,
        failed: Set<String> = emptySet(),
    ): List<String> {
        val usable = macs.filter {
            it.link == MacLink.ONLINE && it.caps.todos && modes[it.id] != TodoMode.LOCAL && it.id !in failed
        }
        fun rank(mac: MacState): Int = when {
            mac.id == lastUsed && modes[mac.id] == TodoMode.ICLOUD -> 0
            modes[mac.id] == TodoMode.ICLOUD -> 1
            mac.id == lastUsed -> 2
            else -> 3
        }
        return usable.withIndex()
            .sortedWith(compareBy<IndexedValue<MacState>> { rank(it.value) }.thenBy { it.index })
            .map { it.value.id }
    }
}

data class TodoListedProject(
    val macId: String,
    val macName: String = "",
    val row: TodoProjectRow,
) {
    val id: String get() = row.id
    val key: String get() = "$macId|${row.id}"
    val name: String get() = row.name
    val hint: String? get() = row.hint
    val repo: String? get() = row.repo
    val pending: Long get() = row.pending
    val scope: String get() = row.scope
    val isOnlyOnItsMac: Boolean get() = row.scope == "localOnly" || row.scope == "local"
}

data class TodoSection(
    val kind: Kind,
    val macId: String? = null,
    val rows: List<TodoListedProject>,
    val total: Int,
    val collapsed: Boolean,
) {
    enum class Kind(val wireValue: String) {
        WITH_TODOS("withTodos"),
        SYNCED("synced"),
        RECENT("recent"),
        EMPTY("empty"),
        LOCAL_ONLY("localOnly"),
    }

    val id: String get() = if (macId != null) "${kind.wireValue}|$macId" else kind.wireValue
}

object TodoRows {
    fun matches(row: TodoProjectRow, query: String): Boolean =
        matches(TodoListedProject(macId = "", row = row), query)

    fun matches(project: TodoListedProject, query: String): Boolean {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val row = project.row
        val parts = mutableListOf(row.name, row.hint.orEmpty(), row.repo.orEmpty())
        parts.addAll(row.macs)
        if (project.isOnlyOnItsMac) parts.add(project.macName)
        val haystack = parts.joinToString("\n").lowercase()
        return words.all { haystack.contains(it) }
    }

    @JvmName("sectionsFromRows")
    fun sections(
        rows: List<TodoProjectRow>,
        source: TodoSource,
        query: String,
        emptyExpanded: Boolean,
    ): List<TodoSection> = sections(
        listed = rows.map { TodoListedProject(macId = "", row = it) },
        source = source,
        query = query,
        emptyExpanded = emptyExpanded,
    )

    fun sections(
        listed: List<TodoListedProject>,
        source: TodoSource,
        query: String,
        emptyExpanded: Boolean,
    ): List<TodoSection> {
        val visible = listed.filter { item ->
            !(source is TodoSource.Mac && item.row.scope == "cloudOnly")
        }
        val searching = query.trim().isNotEmpty()
        val out = mutableListOf<TodoSection>()
        fun add(kind: TodoSection.Kind, macId: String? = null, inKind: List<TodoListedProject>) {
            val matched = if (searching) inKind.filter { matches(it, query) } else inKind
            if (matched.isEmpty()) return
            val collapsed = kind == TodoSection.Kind.EMPTY && !emptyExpanded && !searching
            out.add(
                TodoSection(
                    kind = kind,
                    macId = macId,
                    rows = if (collapsed) emptyList() else matched,
                    total = inKind.size,
                    collapsed = collapsed,
                ),
            )
        }
        for (kind in listOf(
            TodoSection.Kind.WITH_TODOS,
            TodoSection.Kind.SYNCED,
            TodoSection.Kind.RECENT,
            TodoSection.Kind.EMPTY,
        )) {
            add(kind, inKind = visible.filter { it.row.section == kind.wireValue })
        }
        val local = visible.filter { it.row.section == TodoSection.Kind.LOCAL_ONLY.wireValue }
        val macIds = LinkedHashSet<String>()
        for (item in local) macIds.add(item.macId)
        for (macId in macIds) {
            add(TodoSection.Kind.LOCAL_ONLY, macId = macId, inKind = local.filter { it.macId == macId })
        }
        return out
    }

    fun listed(
        projects: TodoProjects,
        source: TodoSource,
        servedBy: String,
        macs: List<MacState>,
        others: Map<String, TodoProjects>,
    ): List<TodoListedProject> {
        fun macName(id: String): String = macs.firstOrNull { it.id == id }?.name.orEmpty()
        if (source != TodoSource.ICloud) {
            return projects.projects.filterNot { it.scope == "cloudOnly" }.map {
                TodoListedProject(servedBy, macName(servedBy), it)
            }
        }
        val out = mutableListOf<TodoListedProject>()
        for (mac in macs) {
            val reply = if (mac.id == servedBy) projects else others[mac.id] ?: continue
            if (reply.mode != TodoMode.ICLOUD.wireValue) continue
            for (row in reply.projects) {
                val local = row.scope == "localOnly" || row.scope == "local"
                if (!local && mac.id != servedBy) continue
                val section = when {
                    !local -> row.section
                    row.pending > 0 || row.history > 0 -> TodoSection.Kind.LOCAL_ONLY.wireValue
                    else -> TodoSection.Kind.EMPTY.wireValue
                }
                out.add(TodoListedProject(mac.id, mac.name, row.copy(section = section)))
            }
        }
        return out
    }
}

sealed class TodoSyncLine {
    data object NotYet : TodoSyncLine()
    data class Synced(val atMs: Long) : TodoSyncLine()
    data object Syncing : TodoSyncLine()
    data class Waiting(val unsynced: Int) : TodoSyncLine()
    data object NotSignedIn : TodoSyncLine()
    data object AccountChanged : TodoSyncLine()
    data object ZoneMissing : TodoSyncLine()
    data object Quota : TodoSyncLine()
    data object HelperNotRunning : TodoSyncLine()
    data object HelperIncompatible : TodoSyncLine()
    data object HelperUnsupported : TodoSyncLine()

    val isProblem: Boolean
        get() = when (this) {
            NotYet, is Synced, Syncing, is Waiting -> false
            else -> true
        }

    companion object {
        fun derive(info: TodoSyncInfo): TodoSyncLine {
            when (info.helper) {
                "unsupported" -> return HelperUnsupported
                "incompatible" -> return HelperIncompatible
                "notRunning" -> return HelperNotRunning
            }
            when (info.paused) {
                "notSignedIn" -> return NotSignedIn
                "accountChanged" -> return AccountChanged
                "zoneMissing" -> return ZoneMissing
                "quota" -> return Quota
            }
            if (info.syncing) return Syncing
            if (info.unsynced > 0L) return Waiting(info.unsynced.toInt())
            val last = maxOf(info.lastPullMs, info.lastPushMs)
            return if (last == 0L) NotYet else Synced(last)
        }
    }
}

enum class TodoTextError { EMPTY, TOO_LONG }

object TodoText {
    fun validate(raw: String): Result<String> {
        val text = raw.trim()
        if (text.isEmpty()) return Result.failure(IllegalArgumentException(TodoTextError.EMPTY.name))
        if (text.codePointCount(0, text.length) > Wire.TODO_TEXT_MAX_CHARS) {
            return Result.failure(IllegalArgumentException(TodoTextError.TOO_LONG.name))
        }
        return Result.success(text)
    }
}

sealed class TodoMutation {
    data class Add(val localId: String, val text: String) : TodoMutation()
    data class Edit(val id: String, val text: String) : TodoMutation()
    data class Complete(val id: String) : TodoMutation()
    data class Restore(val id: String) : TodoMutation()
    data class Remove(val id: String) : TodoMutation()
    data class Reorder(val ids: List<String>) : TodoMutation()

    val localIdOrNull: String? get() = (this as? Add)?.localId

    fun toOperation(clientMsgId: String, projectId: String): TodoOperation = when (this) {
        is Add -> TodoOperation(clientMsgId = clientMsgId, id = projectId, op = "add", text = text)
        is Edit -> TodoOperation(clientMsgId = clientMsgId, id = projectId, op = "edit", todoId = id, text = text)
        is Complete -> TodoOperation(clientMsgId = clientMsgId, id = projectId, op = "complete", todoId = id)
        is Restore -> TodoOperation(clientMsgId = clientMsgId, id = projectId, op = "restore", todoId = id)
        is Remove -> TodoOperation(clientMsgId = clientMsgId, id = projectId, op = "remove", todoId = id)
        is Reorder -> TodoOperation(clientMsgId = clientMsgId, id = projectId, op = "reorder", order = ids)
    }

    fun apply(list: ProjectTodos, nowMs: Long): ProjectTodos {
        val pending = list.pending.toMutableList()
        val history = list.history.toMutableList()
        var pendingTotal = list.pendingTotal
        var historyTotal = list.historyTotal
        when (this) {
            is Add -> {
                pending.add(TodoItem(id = localId, text = text, createdAtMs = nowMs))
                pendingTotal += 1L
            }
            is Edit -> {
                val idx = pending.indexOfFirst { it.id == id }
                if (idx >= 0) pending[idx] = pending[idx].copy(text = text)
            }
            is Complete -> {
                val idx = pending.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    val item = pending.removeAt(idx)
                    pendingTotal = (pendingTotal - 1L).coerceAtLeast(0L)
                    history.add(
                        0,
                        TodoDoneItem(
                            id = item.id,
                            text = item.text,
                            createdAtMs = item.createdAtMs,
                            doneAtMs = nowMs,
                            agent = item.agent,
                            att = item.att,
                        ),
                    )
                    if (history.size > Wire.TODO_MAX_HISTORY) {
                        history.subList(Wire.TODO_MAX_HISTORY, history.size).clear()
                    }
                    historyTotal += 1L
                }
            }
            is Restore -> {
                val idx = history.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    val done = history.removeAt(idx)
                    historyTotal = (historyTotal - 1L).coerceAtLeast(0L)
                    pending.add(
                        TodoItem(
                            id = done.id,
                            text = done.text,
                            createdAtMs = done.createdAtMs,
                            agent = done.agent,
                            att = done.att,
                        ),
                    )
                    pendingTotal += 1L
                }
            }
            is Remove -> {
                val idx = pending.indexOfFirst { it.id == id }
                if (idx >= 0) {
                    pending.removeAt(idx)
                    pendingTotal = (pendingTotal - 1L).coerceAtLeast(0L)
                }
            }
            is Reorder -> {
                val rest = pending.toMutableList()
                val ordered = ArrayList<TodoItem>(pending.size)
                for (targetId in ids) {
                    val idx = rest.indexOfFirst { it.id == targetId }
                    if (idx >= 0) ordered.add(rest.removeAt(idx))
                }
                ordered.addAll(rest)
                pending.clear()
                pending.addAll(ordered)
            }
        }
        return list.copy(
            pending = pending,
            pendingTotal = pendingTotal,
            history = history,
            historyTotal = historyTotal,
        )
    }
}

sealed class TodoNotice {
    data object ChangedElsewhere : TodoNotice()
    data class Refused(val reason: String) : TodoNotice()
    data object NotSaved : TodoNotice()
    data object Offline : TodoNotice()
    data object Unconfirmed : TodoNotice()
}
