package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.SessionTitleChange

// Session Page Folding (multiple Notes / Away Reports + active Question in one inbox row & page)
// and SessionTitleTimeline. Mirrors `RequestPageProjection.swift` and `SessionTitleTimeline.swift`.

enum class RequestPageRole {
    NOTE,
    QUESTION,
}

val InboxItem.pageRole: RequestPageRole?
    get() {
        val ask = view?.ask ?: return null
        if (ask.todoQueue) return null
        return if (ask.isNote) RequestPageRole.NOTE else RequestPageRole.QUESTION
    }

data class RequestSessionKey(
    val macId: String,
    val projectKey: String,
    val agentKind: String,
    val sessionId: String,
) {
    companion object {
        fun of(item: InboxItem): RequestSessionKey? {
            if (item.pageRole == null || !item.hasProject) return null
            val agentKey = item.view?.agentKey ?: return null
            val colon = agentKey.indexOf(':')
            if (colon < 0) return null
            val kind = agentKey.substring(0, colon)
            val session = agentKey.substring(colon + 1)
            if (kind.trim().isEmpty() || session.trim().isEmpty()) return null
            return RequestSessionKey(
                macId = item.macId,
                projectKey = item.summary.project.key,
                agentKind = kind,
                sessionId = session,
            )
        }
    }
}

val InboxItem.sessionKey: RequestSessionKey?
    get() = RequestSessionKey.of(this)

/**
 * Tracks a currently open mixed page visit so resolving a question or note does not silently pull
 * unrelated competing questions into the active page.
 */
data class NoteVisit(
    val key: RequestSessionKey,
    val admittedIds: Set<String> = emptySet(),
    val terminalIds: Set<String> = emptySet(),
    val reservedQuestion: InboxItem? = null,
) {
    val isEmpty: Boolean get() = admittedIds.isEmpty() && reservedQuestion == null
}

/**
 * One projected inbox row: either a standalone request or a folded session page (notes + optional question).
 */
data class RequestPageRow(
    val members: List<InboxItem>,
    val notes: List<InboxItem>,
    val question: InboxItem?,
    val placementAnchor: InboxItem,
    val newest: InboxItem,
    val reportCount: Int,
    val unread: Boolean,
    val hasDraft: Boolean,
    val isSending: Boolean,
    val hasFailure: Boolean,
) {
    val anchor: InboxItem get() = placementAnchor
    val displayed: InboxItem get() = question ?: newest
    val representative: InboxItem get() = question ?: anchor
    val id: String get() = anchor.id
    val count: Int get() = members.size
    val isGroup: Boolean get() = count > 1

    sealed class FoldedTag {
        data object Report : FoldedTag()
        data class Reports(val count: Int) : FoldedTag()
        data class AddedReports(val count: Int) : FoldedTag()
        data object Note : FoldedTag()
        data class Notes(val count: Int) : FoldedTag()
        data class AddedNotes(val count: Int) : FoldedTag()
    }

    data class ReportTags(val report: FoldedTag, val notes: FoldedTag?)

    val reportTags: ReportTags?
        get() {
            if (reportCount <= 0) return null
            val ordinary = notes.size - reportCount
            if (question != null) {
                return ReportTags(
                    report = FoldedTag.AddedReports(reportCount),
                    notes = if (ordinary > 0) FoldedTag.AddedNotes(ordinary) else null,
                )
            }
            val reportTag = if (reportCount == 1) FoldedTag.Report else FoldedTag.Reports(reportCount)
            return when (ordinary) {
                0 -> ReportTags(reportTag, null)
                1 -> ReportTags(reportTag, FoldedTag.Note)
                else -> ReportTags(reportTag, FoldedTag.Notes(ordinary))
            }
        }

    companion object {
        internal fun build(ordered: List<InboxItem>, hasDraft: (InboxItem) -> Boolean): RequestPageRow {
            val question = ordered.firstOrNull { it.pageRole == RequestPageRole.QUESTION }
            val notes = ordered.filter { it.pageRole == RequestPageRole.NOTE }
            val reportCount = notes.count { it.view?.ask?.awayReport == true }
            var sending = false
            var failed = false
            for (member in ordered) {
                val effectiveState = if (member.noteReplyRejection == null) member.state else RequestState.Pending
                when (effectiveState) {
                    is RequestState.Sending -> sending = true
                    is RequestState.Failed -> failed = true
                    RequestState.Pending -> Unit
                }
            }
            return RequestPageRow(
                members = ordered,
                notes = notes,
                question = question,
                placementAnchor = ordered.first(),
                newest = ordered.last(),
                reportCount = reportCount,
                unread = ordered.any { it.unread },
                hasDraft = ordered.any(hasDraft),
                isSending = sending,
                hasFailure = failed,
            )
        }
    }
}

data class RequestPageProjection(
    val rows: List<RequestPageRow>,
    val rowByMemberId: Map<String, RequestPageRow>,
)

/**
 * Projects inbox items into folded session pages at their placement anchors.
 * Matches `projectRequestPages` in `AHCore/RequestPageProjection.swift` and is pinned by
 * `ios/Fixtures/wire-v1/messages.json` (`pageOrder.sequence` and `pageOrder.legacy`).
 */
fun projectRequestPages(
    items: List<InboxItem>,
    openVisit: NoteVisit? = null,
    hasDraft: (InboxItem) -> Boolean = { false },
): RequestPageProjection {
    val finished = openVisit?.terminalIds.orEmpty()
    val eligible = items.filter { it.id !in finished }
    val groups = LinkedHashMap<RequestSessionKey?, MutableList<InboxItem>>()
    for (item in eligible) {
        groups.getOrPut(item.sessionKey) { mutableListOf() }.add(item)
    }

    val rowByMemberId = LinkedHashMap<String, RequestPageRow>()
    fun record(members: List<InboxItem>) {
        if (members.isEmpty()) return
        val row = RequestPageRow.build(members, hasDraft)
        for (m in members) rowByMemberId[m.id] = row
    }

    for ((key, members) in groups) {
        if (key == null) {
            for (item in members) record(listOf(item))
            continue
        }
        val questions = members.filter { it.pageRole == RequestPageRole.QUESTION }
        val question: InboxItem?
        val boundary: InboxItem?
        val held: Set<String>?
        if (openVisit != null && openVisit.key == key && !openVisit.isEmpty && openVisit.reservedQuestion != null) {
            val reserved = openVisit.reservedQuestion
            question = questions.firstOrNull { it.id == reserved.id }
            boundary = question ?: reserved
            held = if (questions.size == 1 && question != null) null else openVisit.admittedIds
        } else {
            question = if (questions.size == 1) questions[0] else null
            boundary = question
            held = null
        }

        // One missing sequence falls back to legacy createdAt ordering for the whole session.
        val bySequence = members.all { it.view?.sequence != null } &&
            (boundary == null || boundary.view?.sequence != null)

        val comparator = Comparator<InboxItem> { a, b ->
            if (bySequence) {
                val lhs = a.view!!.sequence!!
                val rhs = b.view!!.sequence!!
                if (lhs != rhs) return@Comparator lhs.compareTo(rhs)
            } else if (a.summary.createdAt != b.summary.createdAt) {
                return@Comparator a.summary.createdAt.compareTo(b.summary.createdAt)
            }
            compareUtf8Bytes(a.requestId, b.requestId)
        }

        fun precedes(a: InboxItem, b: InboxItem): Boolean = comparator.compare(a, b) < 0

        val notes = members.filter { it.pageRole == RequestPageRole.NOTE }.sortedWith(comparator)
        if (boundary != null) {
            val prefix = mutableListOf<InboxItem>()
            val separate = mutableListOf<InboxItem>()
            for (note in notes) {
                if (precedes(note, boundary) && (held == null || note.id in held)) {
                    prefix.add(note)
                } else {
                    separate.add(note)
                }
            }
            if (question != null) prefix.add(question)
            record(prefix)

            if (question == null && questions.size == 1) {
                val next = questions[0]
                val split = separate.indexOfFirst { !precedes(it, next) }.let { if (it < 0) separate.size else it }
                record(separate.subList(0, split) + next)
                record(separate.subList(split, separate.size))
                continue
            }
            record(separate)
        } else {
            record(notes)
        }
        for (other in questions) {
            if (other.id != question?.id) record(listOf(other))
        }
    }

    val rows = eligible.mapNotNull { member ->
        val row = rowByMemberId[member.id] ?: return@mapNotNull null
        if (row.id == member.id) row else null
    }
    return RequestPageProjection(rows = rows, rowByMemberId = rowByMemberId)
}

private fun compareUtf8Bytes(a: String, b: String): Int {
    val ab = a.toByteArray(Charsets.UTF_8)
    val bb = b.toByteArray(Charsets.UTF_8)
    val len = minOf(ab.size, bb.size)
    for (i in 0 until len) {
        val diff = (ab[i].toInt() and 0xFF) - (bb[i].toInt() and 0xFF)
        if (diff != 0) return diff
    }
    return ab.size - bb.size
}

/**
 * Cleaned title timeline for one Agent session (`docs/specs/session-title-sync.md` §7.5).
 * Mirrors `AHCore/SessionTitleTimeline.swift`.
 */
data class SessionTitleTimeline(
    val changes: List<SessionTitleChange>,
) {
    enum class Source { AGENT, MANUAL, AUTO }

    data class Row(
        val title: String,
        val startedMs: Long,
        val source: Source?,
        val isCurrent: Boolean,
    )

    val hasHistory: Boolean get() = changes.size >= 2
    val current: String? get() = changes.lastOrNull()?.title

    fun titleAt(ms: Long): String? = changes.lastOrNull { it.t <= ms }?.title

    val formerTitles: List<String>
        get() {
            val cur = current ?: return emptyList()
            val curFlat = flat(cur)
            val seen = HashSet<String>()
            val found = mutableListOf<String>()
            for (change in changes.dropLast(1).asReversed()) {
                val key = flat(change.title)
                if (key == curFlat || !seen.add(key)) continue
                found.add(change.title)
            }
            return found
        }

    val rows: List<Row>
        get() = changes.withIndex().reversed().map { (idx, change) ->
            Row(
                title = change.title,
                startedMs = change.t,
                source = parseSource(change.src),
                isCurrent = idx == changes.lastIndex,
            )
        }

    /**
     * Returns the historical title active at [ms] when it matches [query] and differs from [snapshot].
     */
    fun formerTitle(atMs: Long, snapshot: String?, matchingQuery: String): String? {
        val title = titleAt(atMs) ?: return null
        if (!title.contains(matchingQuery, ignoreCase = true)) return null
        if (snapshot != null && flat(snapshot) == flat(title)) return null
        return title
    }

    companion object {
        fun cleaned(raw: List<SessionTitleChange>): SessionTitleTimeline =
            SessionTitleTimeline(SessionTitleChange.clean(raw))

        fun flat(title: String): String =
            title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ").lowercase()

        private fun parseSource(raw: String): Source? = when (raw) {
            "agent" -> Source.AGENT
            "manual" -> Source.MANUAL
            "auto" -> Source.AUTO
            else -> null
        }
    }
}
