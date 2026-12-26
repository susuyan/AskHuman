package com.naituw.humaninloop.feature.request

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.projectRequestPages
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.webview.WideBlockContent
import com.naituw.humaninloop.webview.WideBlockItem

internal data class RequestActions(
    val current: Boolean,
    val resumed: Boolean,
    val exposed: Boolean,
    val ready: Boolean,
) {
    // A dialog or popup owns window focus while the host activity remains resumed.
    val confirm: Boolean get() = current && resumed && ready
    val surface: Boolean get() = confirm && exposed
}

internal fun AppUiSnapshot.requestPage(rowId: String, focusMemberId: String?): RequestPageRow? {
    rowForMember(focusMemberId ?: rowId)?.let { return it }
    if (focusMemberId == null) return null
    // The notification names a member. Its placement anchor and the list filter can both change.
    val visit = activeVisit?.takeIf { focusMemberId in it.admittedIds }
    return projectRequestPages(engine.inbox, openVisit = visit).rowByMemberId[focusMemberId]
}

internal fun AppUiSnapshot.acceptedPageReceipt(
    members: List<String>,
    submitted: Collection<SubmissionKey>,
): Boolean {
    val receipt = sentReceipt ?: return false
    if (InboxItem.key(receipt.macId, receipt.requestId) !in members) return false
    if (submitted.any { engine.submissions[it] != SubmissionVerdict.Accepted }) return false
    return members.all { id ->
        activeSubmissions.any { (key, verdict) -> key.memberId == id && verdict == SubmissionVerdict.Accepted }
    }
}

internal fun AppUiSnapshot.nextPendingPage(current: Set<String>, previousIndex: Int): String? {
    val rows = unfilteredRows
    if (rows.isEmpty()) return null
    val index = rows.indexOfFirst { row -> row.members.any { it.id in current } }
    val start = if (index >= 0) index + 1 else previousIndex.coerceAtLeast(0)
    val busy = engine.submissions.filterValues { it == SubmissionVerdict.Pending || it is SubmissionVerdict.Retryable }
        .keys.mapTo(mutableSetOf()) { it.memberId }
    return rows.indices.asSequence().map { rows[(start + it) % rows.size] }.firstOrNull { row ->
        row.members.none { it.id in current || it.id in busy || it.state != RequestState.Pending }
    }?.id
}

internal val RequestPageRow.foldedNotes: List<InboxItem>
    get() = if (question != null || notes.size > 1) notes else emptyList()

internal fun RequestPageRow.focusIndex(memberId: String, historyCount: Int, hasHistoryHeader: Boolean): Int? {
    if (members.none { it.id == memberId }) return null
    val historyRows = if (hasHistoryHeader) 1 + historyCount + (if (historyCount > 0) 1 else 0) else 0
    if (foldedNotes.isEmpty()) return historyRows
    val noteIndex = foldedNotes.indexOfFirst { it.id == memberId }
    return historyRows + 1 + (if (noteIndex >= 0) noteIndex else foldedNotes.size)
}

internal fun RequestPageRow.visibleUnreadMembers(keys: Set<String>): List<InboxItem> {
    val bodyVisible = keys.any {
        it == "message-card" || it == "confirm-content" || it == "inline-todos" || it.startsWith("question-")
    }
    return members.filter { member ->
        member.unread && member.view != null && (
            "note-${member.id}" in keys ||
                (member.id == displayed.id && (question != null || !isGroup) && bodyVisible)
            )
    }
}

/** Expanded HTML and diagrams can be larger than the saved-state transaction limit. */
internal enum class BlockOrigin { MESSAGE, FOLDED_NOTE, CONFIRM, MARKDOWN_ATTACHMENT }

internal data class ExpandedBlock(val requestId: String, val origin: BlockOrigin, val item: WideBlockItem) {
    val target: AttachmentAnnotationTarget.InlineHtml? =
        (item.content as? WideBlockContent.Html)?.blockIndex?.takeIf { origin == BlockOrigin.MESSAGE }
            ?.let { AttachmentAnnotationTarget.InlineHtml(it, item.title) }
}

internal class RequestViewerModel : ViewModel() {
    private var opened by mutableStateOf<Pair<String, ExpandedBlock>?>(null)

    fun open(rowId: String, block: WideBlockItem, requestId: String = rowId, origin: BlockOrigin = BlockOrigin.MESSAGE) {
        opened = rowId to ExpandedBlock(requestId, origin, block)
    }

    fun expandedFor(rowId: String): ExpandedBlock? = opened?.takeIf { it.first == rowId }?.second
    fun blockFor(rowId: String): WideBlockItem? = expandedFor(rowId)?.item

    fun close(rowId: String) {
        if (opened?.first == rowId) opened = null
    }
}
