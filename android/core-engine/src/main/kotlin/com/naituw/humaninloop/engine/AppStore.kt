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
    val unfilteredRows: List<RequestPageRow> = orderedRows,
    val activeRow: RequestPageRow? = null,
    val activeSubmissions: Map<SubmissionKey, SubmissionVerdict> = emptyMap(),
) {
    val totalPendingPageCount: Int get() = unfilteredRows.size

    fun rowForMember(memberId: String): RequestPageRow? =
        activeRow?.takeIf { row -> row.members.any { it.id == memberId } }
            ?: unfilteredRows.firstOrNull { row -> row.members.any { it.id == memberId } }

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
    private var lastReadableRow: RequestPageRow? = null
    private var requestedReceipt: SentReceipt? = null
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

    @Synchronized
    fun setFilter(filter: InboxFilter) {
        val cur = _snapshot.value
        _snapshot.value = buildSnapshot(cur.engine, filter, cur.activeVisit, cur.endedBanner, cur.sentReceipt, cur.history, cur.titleTimelines)
    }

    @Synchronized
    fun setOpenVisit(visit: NoteVisit?) {
        val cur = _snapshot.value
        _snapshot.value = buildSnapshot(cur.engine, cur.filter, visit, cur.endedBanner, cur.sentReceipt, cur.history, cur.titleTimelines)
    }

    @Synchronized
    fun setViewingRequest(compositeId: String?) {
        if (viewingRequestId == compositeId) return
        viewingRequestId = compositeId
        lastReadableRow = null
        requestedReceipt = null
        endedCountdownJob?.cancel()
        endedCountdownJob = null
        val cur = _snapshot.value
        _snapshot.value = buildSnapshot(cur.engine, cur.filter, cur.activeVisit, null, cur.sentReceipt, cur.history, cur.titleTimelines)
    }

    @Synchronized
    fun pauseEndedCountdownToStay() {
        endedCountdownJob?.cancel()
        endedCountdownJob = null
        val banner = _snapshot.value.endedBanner ?: return
        _snapshot.value = _snapshot.value.copy(endedBanner = banner.copy(staying = true))
    }

    /** A submit callback records intent only. Settle after all submitted members have receipts. */
    @Synchronized
    fun recordSentReceipt(macId: String, requestId: String, displayTitle: String) {
        if (viewingRequestId != InboxItem.key(macId, requestId)) return
        requestedReceipt = SentReceipt(macId, requestId, displayTitle, clock.nowMs())
        rebuildSnapshot(backend.state.value)
    }

    @Synchronized
    fun clearSentReceipt() {
        requestedReceipt = null
        _snapshot.value = _snapshot.value.copy(sentReceipt = null)
    }

    suspend fun reloadHistoryAndTimelines() {
        val history = backend.history()
        val timelines = backend.titleTimelines().mapValues { (_, list) -> SessionTitleTimeline.cleaned(list) }
        synchronized(this) {
            val cur = _snapshot.value
            _snapshot.value = cur.copy(history = history, titleTimelines = timelines)
        }
    }

    @Synchronized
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

        fun groupsFor(items: List<InboxItem>): List<InboxGroup> =
            items.groupBy { it.macId to it.summary.project.key }.mapNotNull { (key, group) ->
                val rows = projectRequestPages(group, openVisit = visit, hasDraft = hasDraft).rows
                if (rows.isEmpty()) return@mapNotNull null
                InboxGroup(key.second, group.first().summary.project.name, key.first, group.first().macName, rows)
            }

        val groups = groupsFor(filtered)
        val orderedRows = groups.flatMap { it.rows }
        val allRows = if (filtered.size == engine.inbox.size) orderedRows else groupsFor(engine.inbox).flatMap { it.rows }
        val live = allRows.firstOrNull { row -> row.members.any { it.id == viewingRequestId } }
        if (live != null) {
            val previous = lastReadableRow?.members.orEmpty().associateBy { it.id }
            val readable = live.members.map { item ->
                if (item.view != null) item else previous[item.id] ?: item
            }
            val ended = previous.values.filter { member -> engine.inbox.none { it.id == member.id } }
            lastReadableRow = RequestPageRow.build(readable + ended, hasDraft)
        }
        val active = lastReadableRow?.takeIf { row -> engine.macs.any { it.id == row.anchor.macId } }
        if (active == null) lastReadableRow = null
        val ids = active?.members.orEmpty().mapTo(mutableSetOf()) { it.id }
        if (active != null) ids.addAll(visit?.admittedIds.orEmpty())
        val submissions = engine.submissions.filterKeys { it.memberId in ids }
        val latest = submissions.entries.associateBy { it.key.memberId }.toMutableMap()
        for (entry in submissions.entries) {
            if (entry.value == SubmissionVerdict.Accepted) latest[entry.key.memberId] = entry
        }
        val receipt = requestedReceipt?.takeIf {
            viewingRequestId in latest && latest.values.all { entry -> entry.value == SubmissionVerdict.Accepted }
        }
        if (receipt != null) requestedReceipt = null
        val unreadCount = engine.inbox.count { it.unread }
        return AppUiSnapshot(
            engine = engine,
            filter = filter,
            groups = groups,
            orderedRows = orderedRows,
            unreadCount = unreadCount,
            activeVisit = visit,
            endedBanner = endedBanner,
            sentReceipt = receipt ?: sentReceipt,
            activeRow = active,
            activeSubmissions = submissions,
            unfilteredRows = allRows,
            history = history,
            titleTimelines = timelines,
        )
    }

    @Synchronized
    private fun handleEvent(event: EngineEvent) {
        if (event is EngineEvent.MacUnpaired) {
            if (_snapshot.value.activeVisit?.key?.macId == event.macId) setOpenVisit(null)
            if (viewingRequestId?.startsWith("${event.macId}|") == true) setViewingRequest(null)
            if (_snapshot.value.sentReceipt?.macId == event.macId) clearSentReceipt()
            return
        }
        if (event !is EngineEvent.RequestFinished) return
        val id = InboxItem.key(event.macId, event.requestId)
        if (viewingRequestId != id && lastReadableRow?.members?.none { it.id == id } != false) return
        if (event.acceptedClientMsgId != null) {
            val key = SubmissionKey(event.macId, event.requestId, event.acceptedClientMsgId)
            if (backend.state.value.submissions[key] != SubmissionVerdict.Accepted) return
            val shown = _snapshot.value.sentReceipt
            if (viewingRequestId == id && (shown?.macId != event.macId || shown.requestId != event.requestId)) {
                val title = lastReadableRow?.members?.firstOrNull { it.id == id }?.displayTitle ?: return
                recordSentReceipt(event.macId, event.requestId, title)
            }
        } else {
            requestedReceipt = null
            startEndedCountdown(event)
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
                synchronized(this@AppStore) {
                    val cur = _snapshot.value.endedBanner ?: return@launch
                    if (cur.staying || cur.requestId != event.requestId || cur.macId != event.macId) return@launch
                    _snapshot.value = _snapshot.value.copy(endedBanner = cur.copy(remainingSecs = sec))
                }
            }
        }
    }
}
