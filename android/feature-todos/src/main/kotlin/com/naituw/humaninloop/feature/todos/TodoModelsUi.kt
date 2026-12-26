package com.naituw.humaninloop.feature.todos

import com.naituw.humaninloop.design.AgentBrandStyles
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoListedProject
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.TodoMutation
import com.naituw.humaninloop.engine.TodoNotice
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.TodoSourceChoice
import com.naituw.humaninloop.engine.TodoText
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.markdown.TodoRef
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoDoneItem
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoProjectId as ProtocolTodoProjectId
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoThreadEntry
import com.naituw.humaninloop.protocol.Wire

/**
 * Standing of a todo as reported by `TodoDetail.state` and `RefView.state`.
 * Mirrors `AHCore/TodoCollab.swift`.
 */
enum class TodoStanding(val wireValue: String) {
    PENDING("pending"),
    CLAIMED("claimed"),
    WAITING("waiting"),
    DONE("done"),
    GONE("gone"),
    UNKNOWN("unknown");

    companion object {
        fun fromWire(raw: String): TodoStanding =
            entries.firstOrNull { it.wireValue == raw } ?: UNKNOWN
    }
}

/**
 * Single primary collaboration badge displayed on a pending [TodoItem] row.
 * Waiting for a human reply takes precedence over an active Agent claim.
 */
sealed interface TodoRowStatus {
    data object Plain : TodoRowStatus
    data object Reminder : TodoRowStatus
    data class Waiting(val by: String?) : TodoRowStatus
    data class Working(val by: String) : TodoRowStatus
}

val TodoItem.rowStatus: TodoRowStatus
    get() = when {
        waiting -> TodoRowStatus.Waiting(by = claimedBy)
        claimedBy != null -> TodoRowStatus.Working(by = claimedBy!!)
        reminderOnly -> TodoRowStatus.Reminder
        else -> TodoRowStatus.Plain
    }

val TodoItem.hasCollaboration: Boolean
    get() = rowStatus != TodoRowStatus.Plain || thread > 0L

/**
 * Live Agent activity overlaid onto project rows in the Todos tab.
 * Mirrors `AHCore/TodoActivity.swift`: most urgent state wins (`WAITING` > `WORKING` > `IDLE`).
 */
enum class TodoActivity(val priority: Int) {
    IDLE(0),
    WORKING(1),
    WAITING(2);

    companion object {
        fun fromAgentState(state: String): TodoActivity? = when (state) {
            "waiting" -> WAITING
            "working" -> WORKING
            "ended" -> null
            else -> IDLE
        }
    }
}

/**
 * Computes the 16-hex-character SHA-256 prefix used by the Mac gateway (`todos_view::project_id`)
 * to identify projects without a repository URL.
 */
object TodoProjectId {
    fun of(key: String): String = ProtocolTodoProjectId.of(key)
}

/**
 * Indexes live [AgentItem] instances by repository and by `(macId, projectId)` so project rows
 * in the Todos tab can show live status dots.
 */
class TodoActivityIndex private constructor(
    private val byRepo: Map<String, TodoActivity>,
    private val byProject: Map<String, TodoActivity>,
) {
    val isEmpty: Boolean get() = byRepo.isEmpty() && byProject.isEmpty()

    fun activityOf(project: TodoListedProject): TodoActivity? {
        val repoActivity = project.repo?.let { byRepo[it] }
        val dirActivity = byProject[project.key]
        return when {
            repoActivity != null && dirActivity != null ->
                if (repoActivity.priority >= dirActivity.priority) repoActivity else dirActivity
            repoActivity != null -> repoActivity
            else -> dirActivity
        }
    }

    companion object {
        val EMPTY = TodoActivityIndex(emptyMap(), emptyMap())

        fun fromAgents(agents: List<AgentItem>): TodoActivityIndex {
            if (agents.isEmpty()) return EMPTY
            val repoMap = HashMap<String, TodoActivity>()
            val projectMap = HashMap<String, TodoActivity>()
            for (item in agents) {
                val activity = TodoActivity.fromAgentState(item.view.state) ?: continue
                val project = item.view.project
                val repo = project.repo
                if (!repo.isNullOrEmpty()) {
                    raise(repoMap, repo, activity)
                }
                if (project.key.isNotEmpty()) {
                    val projectKey = TodosStore.key(item.macId, TodoProjectId.of(project.key))
                    raise(projectMap, projectKey, activity)
                }
            }
            return TodoActivityIndex(repoMap, projectMap)
        }

        private fun raise(map: MutableMap<String, TodoActivity>, key: String, activity: TodoActivity) {
            val current = map[key]
            if (current == null || activity.priority > current.priority) {
                map[key] = activity
            }
        }
    }
}

/**
 * Maps wire Agent kind identifiers to display names and known [AgentBrandStyles] badge keys.
 */
object TodoAgentNames {
    fun badgeKind(raw: String): String? {
        val normalized = when (raw.trim()) {
            "Claude Code" -> "claude"
            "DeepSeek Harness" -> "dsh"
            else -> raw.trim().lowercase()
        }
        return normalized.takeIf { AgentBrandStyles.isKnownAgent(it) }
    }

    fun label(raw: String): String = when (raw.trim().lowercase()) {
        "claude", "claude code" -> "Claude Code"
        "cursor" -> "Cursor"
        "codex" -> "Codex"
        "dsh", "deepseek harness" -> "DeepSeek Harness"
        "grok" -> "Grok"
        "pi" -> "Pi"
        "antigravity" -> "Antigravity"
        else -> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) "" else trimmed.replaceFirstChar { it.uppercaseChar() }
        }
    }
}

/** Whether choosing a [TodoSourceChoice] can display projects or cached state. */
val TodoSourceChoice.isChoosable: Boolean
    get() = when (availability) {
        TodoSourceChoice.Availability.AVAILABLE,
        TodoSourceChoice.Availability.OFFLINE,
        -> true
        TodoSourceChoice.Availability.NEEDS_UPDATE,
        TodoSourceChoice.Availability.NO_SYNC,
        -> false
    }

/**
 * Selected project target opened from [TodosScreen] into [TodoProjectScreen].
 */
data class OpenedTodoProject(
    val macId: String,
    val macName: String,
    val row: TodoProjectRow,
) {
    val id: String get() = row.id
    val key: String get() = TodosStore.key(macId, row.id)

    companion object {
        fun fromListed(project: TodoListedProject): OpenedTodoProject = OpenedTodoProject(
            macId = project.macId,
            macName = project.macName,
            row = project.row,
        )
    }
}

/**
 * Pure reorder index calculations for pending todo lists, producing the ordered ID list
 * consumed by `TodoMutation.Reorder`.
 */
object TodoReorderCalculator {
    fun canMoveUp(index: Int, size: Int): Boolean = index > 0 && index < size

    fun canMoveDown(index: Int, size: Int): Boolean = index >= 0 && index < size - 1

    /**
     * Moves the item at [fromIndex] to [toIndex] and returns the resulting ordered list of IDs,
     * or `null` if either index is out of range or the move is a no-op.
     */
    fun moveItem(items: List<TodoItem>, fromIndex: Int, toIndex: Int): List<String>? {
        if (items.size < 2) return null
        if (fromIndex !in items.indices || toIndex !in items.indices) return null
        if (fromIndex == toIndex) return null
        val ids = items.mapTo(ArrayList(items.size)) { it.id }
        val moved = ids.removeAt(fromIndex)
        ids.add(toIndex, moved)
        return ids
    }

    /** Moves [todoId] one position earlier in [items], returning the new order or `null`. */
    fun moveUp(items: List<TodoItem>, todoId: String): List<String>? {
        val index = items.indexOfFirst { it.id == todoId }
        if (!canMoveUp(index, items.size)) return null
        return moveItem(items, index, index - 1)
    }

    /** Moves [todoId] one position later in [items], returning the new order or `null`. */
    fun moveDown(items: List<TodoItem>, todoId: String): List<String>? {
        val index = items.indexOfFirst { it.id == todoId }
        if (!canMoveDown(index, items.size)) return null
        return moveItem(items, index, index + 1)
    }
}

/**
 * Partitioned open (pending) and completed (history) views of a single [ProjectTodos] payload.
 */
data class TodoProjectPartition(
    val openItems: List<TodoItem>,
    val completedItems: List<TodoDoneItem>,
    val pendingTotal: Long,
    val historyTotal: Long,
    val waitingCount: Int,
    val inProgressCount: Int,
    val reminderCount: Int,
) {
    val hasMorePending: Boolean get() = pendingTotal > openItems.size.toLong()
    val hasMoreHistory: Boolean get() = historyTotal > completedItems.size.toLong()
    val isCompletelyEmpty: Boolean get() = openItems.isEmpty() && completedItems.isEmpty()
}

/**
 * Partitions a [ProjectTodos] snapshot into open and completed buckets with optional multi-word
 * case-insensitive search filtering across todo text and attribution fields.
 */
fun partitionProjectTodos(
    list: ProjectTodos,
    query: String = "",
): TodoProjectPartition {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val open = if (words.isEmpty()) {
        list.pending
    } else {
        list.pending.filter { item ->
            val haystack = buildString {
                append(item.text)
                if (!item.agent.isNullOrEmpty()) append('\n').append(item.agent).append(' ').append(TodoAgentNames.label(item.agent!!))
                if (!item.claimedBy.isNullOrEmpty()) append('\n').append(item.claimedBy).append(' ').append(TodoAgentNames.label(item.claimedBy!!))
                if (!item.by.isNullOrEmpty()) append('\n').append(item.by)
            }.lowercase()
            words.all { haystack.contains(it) }
        }
    }
    val completed = if (words.isEmpty()) {
        list.history
    } else {
        list.history.filter { done ->
            val haystack = buildString {
                append(done.text)
                if (!done.doneBy.isNullOrEmpty()) append('\n').append(done.doneBy).append(' ').append(TodoAgentNames.label(done.doneBy!!))
                if (!done.doneOn.isNullOrEmpty()) append('\n').append(done.doneOn)
                if (!done.agent.isNullOrEmpty()) append('\n').append(done.agent)
            }.lowercase()
            words.all { haystack.contains(it) }
        }
    }
    return TodoProjectPartition(
        openItems = open,
        completedItems = completed,
        pendingTotal = if (words.isEmpty()) list.pendingTotal else open.size.toLong(),
        historyTotal = if (words.isEmpty()) list.historyTotal else completed.size.toLong(),
        waitingCount = open.count { it.rowStatus is TodoRowStatus.Waiting },
        inProgressCount = open.count { it.rowStatus is TodoRowStatus.Working },
        reminderCount = open.count { it.rowStatus is TodoRowStatus.Reminder },
    )
}

internal fun claimerCandidates(agents: List<AgentItem>, macId: String, detail: TodoDetail?): List<AgentItem> {
    val kind = detail?.claimedBy?.let(TodoAgentNames::badgeKind) ?: return emptyList()
    val projectId = detail.project?.id ?: return emptyList()
    return agents.filter {
        it.macId == macId && !it.isEnded && it.view.kind.equals(kind, ignoreCase = true) &&
            TodoProjectId.of(it.view.project.key) == projectId
    }
}

internal fun pendingQuestion(inbox: List<InboxItem>, macId: String, detail: TodoDetail): InboxItem? {
    if (detail.state != "waiting") return null
    val question = detail.thread.singleOrNull { it.kind == "question" && it.answer == null } ?: return null
    val cardId = "todo-question/${detail.todoId}/${question.id}"
    // The Mac can replace the native card ID with a request ID. Its context uses 300 Unicode scalars.
    val flat = detail.text.trim().replace(Regex("[\\s\\p{Z}]+"), " ")
    val context = if (flat.codePointCount(0, flat.length) > 300) flat.take(flat.offsetByCodePoints(0, 300)) + "…" else flat
    val active = inbox.filter { it.macId == macId && it.state !is RequestState.Sending && it.view?.ask != null }
    val exact = active.filter { it.requestId == cardId || it.view?.id == cardId }
    if (exact.isNotEmpty()) return exact.singleOrNull()
    return active.singleOrNull { item ->
        val view = item.view ?: return@singleOrNull false
        val ask = view.ask ?: return@singleOrNull false
        val prompt = ask.questions.singleOrNull() ?: return@singleOrNull false
        val refersToTodo = view.refs.any { it.kind == "todo" && it.id == detail.todoId && it.state == "waiting" }
        val matchesContext = view.source in setOf("Todo question", "待办提问") &&
            ask.message.text.substringAfter(": ", "") == context
        (refersToTodo || matchesContext) && TodoProjectId.of(view.project.key) == detail.project?.id &&
            prompt.text == question.text && prompt.options.map { it.text } == question.options.map { it.text }
    }
}

internal suspend fun TodosStore.addTodo(
    project: OpenedTodoProject,
    text: String,
    reminderOnly: Boolean,
    onCreated: (reminderFailed: Boolean) -> Unit,
): TodoNotice? {
    val result = mutate(project.macId, project.id, TodoMutation.Add("local-${Bytes.newMsgId()}", text))
    if (!result.accepted) return result.notice ?: TodoNotice.NotSaved
    val id = result.ack?.todoId
    val reminderFailed = reminderOnly && (id.isNullOrBlank() ||
        !sendCollabOp(project.macId, project.id, "remind", id, on = true))
    onCreated(reminderFailed)
    return null
}

/**
 * Pure thread derivation helpers matching `AHCore/TodoCollab.swift`'s `TodoDetailStore`.
 */
object TodoThreadFilter {
    fun visibleEntries(detail: TodoDetail): List<TodoThreadEntry> =
        detail.thread.filter { it.kind == "note" || it.kind == "question" }

    fun leftOutCount(detail: TodoDetail): Int =
        (detail.threadTotal.toInt() - detail.thread.size).coerceAtLeast(0)

    fun acceptsNotes(detail: TodoDetail?): Boolean =
        detail != null && detail.found && detail.state != "done" && detail.state != "gone"

    fun releasableClaim(detail: TodoDetail?): String? =
        if (detail != null && detail.found && detail.state != "done") detail.claimedBy else null
}

/**
 * Global target passed to [TodoRefPresenterSheet] when opening an `askhuman://todo/<id>` link.
 */
data class TodoRefTarget(
    val todoRef: String,
    val preferredMacId: String? = null,
)

/**
 * Result of resolving an `askhuman://todo/<id>` reference across paired Macs.
 */
sealed interface TodoRefResolution {
    data object Loading : TodoRefResolution
    data class Found(val macId: String, val detail: TodoDetail) : TodoRefResolution
    data class NotFound(val macId: String?, val macName: String?) : TodoRefResolution
    data class Offline(val macName: String?) : TodoRefResolution
    data class Failed(val macName: String?, val failure: TodoFailure) : TodoRefResolution
}

/**
 * Resolves a raw `askhuman://todo/<id>` link, Markdown todo reference, or todo ID across paired Macs.
 */
object TodoRefResolver {
    /** Extracts a validated todo ID from a href, Markdown link, or raw todo ID string. */
    fun normalizeTodoId(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        TodoRef.idOfReference(trimmed)?.let { return it }
        return trimmed.takeIf { TodoRef.isValidId(it) }
    }

    /**
     * Orders paired Mac IDs to probe for a todo reference:
     * 1. [preferredMacId] (when paired)
     * 2. Online Macs advertising both `todos` and `messageRefs`
     * 3. Online Macs advertising `todos`
     * 4. Remaining paired Macs (e.g. offline preferred or fallback)
     */
    fun candidateMacIds(macs: List<MacState>, preferredMacId: String?): List<String> {
        if (macs.isEmpty()) return emptyList()
        val ordered = LinkedHashSet<String>()
        if (preferredMacId != null && macs.any { it.id == preferredMacId }) {
            ordered.add(preferredMacId)
        }
        for (mac in macs) {
            if (mac.link == MacLink.ONLINE && mac.caps.todos && mac.caps.messageRefs) {
                ordered.add(mac.id)
            }
        }
        for (mac in macs) {
            if (mac.link == MacLink.ONLINE && mac.caps.todos) {
                ordered.add(mac.id)
            }
        }
        for (mac in macs) {
            if (mac.caps.todos) {
                ordered.add(mac.id)
            }
        }
        return ordered.toList()
    }

    suspend fun resolve(
        backend: RemoteBackend,
        rawTodoRef: String,
        preferredMacId: String? = null,
    ): TodoRefResolution {
        val todoId = normalizeTodoId(rawTodoRef)
            ?: return TodoRefResolution.NotFound(macId = preferredMacId, macName = null)
        val macs = backend.state.value.macs
        if (macs.isEmpty()) {
            return TodoRefResolution.Failed(macName = null, failure = TodoFailure.NoMacs)
        }
        val candidates = candidateMacIds(macs, preferredMacId)
        if (candidates.isEmpty()) {
            val preferredName = preferredMacId?.let { id -> macs.firstOrNull { it.id == id }?.name }
                ?: macs.firstOrNull()?.name
            return TodoRefResolution.Failed(macName = preferredName, failure = TodoFailure.NeedsUpdate)
        }

        var lastNotFoundMacId: String? = null
        var lastNotFoundMacName: String? = null
        var sawOfflineName: String? = null
        var preferredOffline: String? = null
        var lastFailure: Pair<String?, TodoFailure>? = null

        for (macId in candidates) {
            val mac = macs.firstOrNull { it.id == macId }
            if (mac != null && mac.link != MacLink.ONLINE) {
                if (macId == preferredMacId) preferredOffline = mac?.name
                if (sawOfflineName == null) sawOfflineName = mac.name
                continue
            }
            try {
                val detail = backend.todoDetail(macId, todoId)
                if (detail.found) {
                    return TodoRefResolution.Found(macId = macId, detail = detail)
                }
                lastNotFoundMacId = macId
                lastNotFoundMacName = mac?.name
            } catch (e: BackendException.MacOffline) {
                if (macId == preferredMacId) preferredOffline = mac?.name
                if (sawOfflineName == null) sawOfflineName = mac?.name
            } catch (e: BackendException.UnknownMac) {
                if (macId == preferredMacId) preferredOffline = mac?.name
                if (sawOfflineName == null) sawOfflineName = mac?.name
            } catch (e: BackendException) {
                lastFailure = mac?.name to TodoFailure.of(e)
            }
        }

        if (preferredOffline != null) return TodoRefResolution.Offline(preferredOffline)
        if (lastNotFoundMacId != null) {
            return TodoRefResolution.NotFound(macId = lastNotFoundMacId, macName = lastNotFoundMacName)
        }
        if (sawOfflineName != null) {
            return TodoRefResolution.Offline(macName = sawOfflineName)
        }
        val failure = lastFailure
        if (failure != null) {
            return TodoRefResolution.Failed(macName = failure.first, failure = failure.second)
        }
        return TodoRefResolution.NotFound(macId = preferredMacId, macName = null)
    }
}

/**
 * Character-count and validity snapshot for todo text composers ([TodoEditSheet], inline add, note bar).
 */
data class TodoTextValidation(
    val trimmedCount: Int,
    val maxChars: Int = Wire.TODO_TEXT_MAX_CHARS,
    val isValid: Boolean,
    val showCounter: Boolean,
    val isOverLimit: Boolean,
) {
    companion object {
        private const val COUNTER_WARNING_MARGIN = 500

        fun evaluate(raw: String): TodoTextValidation {
            val trimmed = raw.trim()
            val count = trimmed.codePointCount(0, trimmed.length)
            val valid = TodoText.validate(raw).isSuccess
            return TodoTextValidation(
                trimmedCount = count,
                maxChars = Wire.TODO_TEXT_MAX_CHARS,
                isValid = valid,
                showCounter = count > Wire.TODO_TEXT_MAX_CHARS - COUNTER_WARNING_MARGIN,
                isOverLimit = count > Wire.TODO_TEXT_MAX_CHARS,
            )
        }
    }
}
