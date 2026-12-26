package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.SessionTitleChange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// High-level Compose-friendly state facade wrapping RemoteBackend:
// - Inbox grouping by (project, mac) + Session Page Folding (projectRequestPages)
// - Type & Mac filters, Prev/Next navigation, EndedState countdown, SentReceipt tracking
// - Global history list + former-session-title search

enum class InboxTypeFilter {
    ALL,
    QUESTIONS,
    CONFIRMATIONS,
    NOTES,
}

data class InboxFilter(
    val macId: String? = null,
    val type: InboxTypeFilter = InboxTypeFilter.ALL,
)

data class InboxGroup(
    val projectKey: String,
    val projectName: String,
    val macId: String,
    val macName: String,
    val rows: List<RequestPageRow>,
) {
    val id: String get() = "$macId|$projectKey"
}

/**
 * Tracks a request that resolved while the user was viewing it (drives the pinned countdown banner).
 */
data class EndedRequestBanner(
    val macId: String,
    val requestId: String,
    val outcome: HistoryOutcome,
    val answeredBy: String?,
    val remainingSecs: Int,
    val staying: Boolean = false,
)

/**
 * Tracks a just-sent answer receipt shown before advancing to the next request.
 */
data class SentReceipt(
    val macId: String,
    val requestId: String,
    val displayTitle: String,
    val sentAtMs: Long,
)

data class HistoryMatch(
    val entry: HistoryEntry,
    /** Non-null when the entry matched via a former session title rather than its current snapshot title. */
    val matchedFormerTitle: String? = null,
)

data class AppUiSnapshot(
    val engine: EngineState = EngineState(),
    val filter: InboxFilter = InboxFilter(),
    val groups: List<InboxGroup> = emptyList(),
    val orderedRows: List<RequestPageRow> = emptyList(),
    val unreadCount: Int = 0,
    val activeVisit: NoteVisit? = null,
    val endedBanner: EndedRequestBanner? = null,
    val sentReceipt: SentReceipt? = null,
    val history: List<HistoryEntry> = emptyList(),
    val titleTimelines: Map<String, SessionTitleTimeline> = emptyMap(),
) {
    /**
     * Returns the previous and next [RequestPageRow] IDs around [currentRowId] for Prev/Next arrows.
     */
    fun neighbors(currentRowId: String): Pair<String?, String?> {
        val idx = orderedRows.indexOfFirst { it.id == currentRowId || it.members.any { m -> m.id == currentRowId } }
        if (idx < 0) return null to null
        val prev = orderedRows.getOrNull(idx - 1)?.id
        val next = orderedRows.getOrNull(idx + 1)?.id
        return prev to next
    }

    /**
     * Searches global history across current message/title/project/agent AND former session titles.
     */
    fun searchHistory(query: String): List<HistoryMatch> {
        val q = query.trim()
        if (q.isEmpty()) return history.map { HistoryMatch(it) }
        val out = mutableListOf<HistoryMatch>()
        for (entry in history) {
            val directHit = entry.headline.contains(q, ignoreCase = true) ||
                entry.request.project.name.contains(q, ignoreCase = true) ||
                entry.request.agent.label.contains(q, ignoreCase = true) ||
                (entry.request.sessionTitle?.contains(q, ignoreCase = true) == true) ||
                entry.macName.contains(q, ignoreCase = true) ||
                (entry.answerSummary?.contains(q, ignoreCase = true) == true)
            if (directHit) {
                out.add(HistoryMatch(entry, matchedFormerTitle = null))
                continue
            }
            val agentKey = entry.request.agentKey
            if (agentKey != null) {
                val timeline = titleTimelines["${entry.macId}|$agentKey"]
                val former = timeline?.formerTitle(entry.request.createdAt, entry.request.sessionTitle, q)
                if (former != null) {
                    out.add(HistoryMatch(entry, matchedFormerTitle = former))
                }
            }
        }
        return out
    }
}

/**
 * High-level reactive store wrapping [RemoteBackend] for Compose feature screens.
 * Mirrors `AHCore/AppStore.swift`.
 */
class AppStore(
    val backend: RemoteBackend,
    private val scope: CoroutineScope,
    private val clock: EngineClock = SystemEngineClock,
    private val hasDraft: (InboxItem) -> Boolean = { false },
) {
    private val _snapshot = MutableStateFlow(AppUiSnapshot(engine = backend.state.value))
    val snapshot: StateFlow<AppUiSnapshot> = _snapshot.asStateFlow()

    private var viewingRequestId: String? = null
    private var endedCountdownJob: Job? = null
    private var lastHistoryRevision = -1

    init {
        scope.launch {
            backend.state.collect { engineState ->
                rebuildSnapshot(engineState)
                if (engineState.historyRevision != lastHistoryRevision) {
                    lastHistoryRevision = engineState.historyRevision
                    reloadHistoryAndTimelines()
                }
            }
        }
        scope.launch {
            backend.events.collect { event ->
                handleEvent(event)
            }
        }
    }

    fun setFilter(filter: InboxFilter) {
        val cur = _snapshot.value
        _snapshot.value = buildSnapshot(cur.engine, filter, cur.activeVisit, cur.endedBanner, cur.sentReceipt, cur.history, cur.titleTimelines)
    }

    fun setOpenVisit(visit: NoteVisit?) {
        val cur = _snapshot.value
        _snapshot.value = buildSnapshot(cur.engine, cur.filter, visit, cur.endedBanner, cur.sentReceipt, cur.history, cur.titleTimelines)
    }

    fun setViewingRequest(compositeId: String?) {
        viewingRequestId = compositeId
        if (compositeId == null) {
            endedCountdownJob?.cancel()
            endedCountdownJob = null
            _snapshot.value = _snapshot.value.copy(endedBanner = null)
        }
    }

    fun pauseEndedCountdownToStay() {
        endedCountdownJob?.cancel()
        endedCountdownJob = null
        val banner = _snapshot.value.endedBanner ?: return
        _snapshot.value = _snapshot.value.copy(endedBanner = banner.copy(staying = true))
    }

    fun recordSentReceipt(macId: String, requestId: String, displayTitle: String) {
        _snapshot.value = _snapshot.value.copy(
            sentReceipt = SentReceipt(macId, requestId, displayTitle, clock.nowMs()),
        )
    }

    fun clearSentReceipt() {
        _snapshot.value = _snapshot.value.copy(sentReceipt = null)
    }

    suspend fun reloadHistoryAndTimelines() {
        val history = backend.history()
        val timelines = backend.titleTimelines().mapValues { (_, list) -> SessionTitleTimeline.cleaned(list) }
        val cur = _snapshot.value
        _snapshot.value = cur.copy(history = history, titleTimelines = timelines)
    }

    private fun rebuildSnapshot(engineState: EngineState) {
        val cur = _snapshot.value
        _snapshot.value = buildSnapshot(
            engineState,
            cur.filter,
            cur.activeVisit,
            cur.endedBanner,
            cur.sentReceipt,
            cur.history,
            cur.titleTimelines,
        )
    }

    private fun buildSnapshot(
        engine: EngineState,
        filter: InboxFilter,
        visit: NoteVisit?,
        endedBanner: EndedRequestBanner?,
        sentReceipt: SentReceipt?,
        history: List<HistoryEntry>,
        timelines: Map<String, SessionTitleTimeline>,
    ): AppUiSnapshot {
        val filtered = engine.inbox.filter { item ->
            if (filter.macId != null && item.macId != filter.macId) return@filter false
            when (filter.type) {
                InboxTypeFilter.ALL -> true
                InboxTypeFilter.QUESTIONS -> item.summary.kind == "ask" && item.view?.ask?.isNote != true
                InboxTypeFilter.CONFIRMATIONS -> item.summary.kind == "confirm"
                InboxTypeFilter.NOTES -> item.view?.ask?.isNote == true
            }
        }

        // Group by (macId, projectKey) preserving newest-first group order.
        val groupedItems = LinkedHashMap<Pair<String, String>, MutableList<InboxItem>>()
        for (item in filtered) {
            groupedItems.getOrPut(item.macId to item.summary.project.key) { mutableListOf() }.add(item)
        }

        val groups = ArrayList<InboxGroup>(groupedItems.size)
        val orderedRows = ArrayList<RequestPageRow>()
        for ((key, items) in groupedItems) {
            val projected = projectRequestPages(items, openVisit = visit, hasDraft = hasDraft)
            if (projected.rows.isEmpty()) continue
            val first = items.first()
            groups.add(
                InboxGroup(
                    projectKey = key.second,
                    projectName = first.summary.project.name,
                    macId = key.first,
                    macName = first.macName,
                    rows = projected.rows,
                ),
            )
            orderedRows.addAll(projected.rows)
        }

        val unreadCount = engine.inbox.count { it.unread }
        return AppUiSnapshot(
            engine = engine,
            filter = filter,
            groups = groups,
            orderedRows = orderedRows,
            unreadCount = unreadCount,
            activeVisit = visit,
            endedBanner = endedBanner,
            sentReceipt = sentReceipt,
            history = history,
            titleTimelines = timelines,
        )
    }

    private fun handleEvent(event: EngineEvent) {
        if (event is EngineEvent.RequestFinished) {
            val compositeId = InboxItem.key(event.macId, event.requestId)
            if (viewingRequestId == compositeId) {
                startEndedCountdown(event)
            }
        }
    }

    private fun startEndedCountdown(event: EngineEvent.RequestFinished) {
        endedCountdownJob?.cancel()
        val initial = EndedRequestBanner(
            macId = event.macId,
            requestId = event.requestId,
            outcome = event.outcome,
            answeredBy = event.by,
            remainingSecs = 3,
            staying = false,
        )
        _snapshot.value = _snapshot.value.copy(endedBanner = initial)
        endedCountdownJob = scope.launch {
            for (sec in 2 downTo 0) {
                delay(1_000L)
                val cur = _snapshot.value.endedBanner ?: return@launch
                if (cur.staying) return@launch
                _snapshot.value = _snapshot.value.copy(endedBanner = cur.copy(remainingSecs = sec))
            }
        }
    }
}
