package com.naituw.humaninloop.feature.inbox

import com.naituw.humaninloop.design.MarkIconRegistry
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.SyncState
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.AwayNote
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.EndAwayResult
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxFilter
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.InboxTypeFilter
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.PairingFailure
import com.naituw.humaninloop.engine.PairingStage
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SyncStatus
import com.naituw.humaninloop.engine.previewLine
import com.naituw.humaninloop.markdown.PreviewLine
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.SessionMarkRules
import com.naituw.humaninloop.store.ClosedTrafficReminder
import com.naituw.humaninloop.store.TrafficLedger
import com.naituw.humaninloop.store.TrafficReminder
import com.naituw.humaninloop.store.TrafficReminderStep

/** Maximum characters accepted for an away-mode note (`PhoneEngine+Away.swift`). */
const val AWAY_NOTE_MAX_CHARS: Int = AwayNote.MAX_CHARS

internal fun awayNoteLimit(suffix: String?): Int {
    val length = suffix?.trim().orEmpty().length
    return if (length == 0) AWAY_NOTE_MAX_CHARS else (AWAY_NOTE_MAX_CHARS - length - 1).coerceAtLeast(0)
}

internal fun endAwayFailures(away: AwayOverview, results: Map<String, EndAwayResult>): List<Pair<String, EndAwayResult>> =
    results.mapNotNull { (id, result) ->
        if (result == EndAwayResult.PUBLISHED) null
        else (away.macs.firstOrNull { it.id == id }?.name ?: id) to result
    }

/** Delay before showing the calm broker-unreachable notice while reconnecting. */
const val BROKER_TROUBLE_DELAY_MS: Long = 10_000L

/** Delay before replacing skeleton rows with the slow-Mac waiting state. */
const val LOADING_TOO_LONG_DELAY_MS: Long = 15_000L

/** Pairing ticket prefix shared across QR payloads and manual paste codes. */
const val PAIRING_CODE_PREFIX: String = "ahpair1."

/** Maps `:core-engine`'s [SyncStatus] to `:core-design`'s [SyncState] for `SyncTitle`. */
fun mapSyncStatus(status: SyncStatus): SyncState = when (status) {
    SyncStatus.UP_TO_DATE -> SyncState.Idle
    SyncStatus.UPDATING -> SyncState.Updating
    SyncStatus.RECONNECTING -> SyncState.Reconnecting
    SyncStatus.REFUSED -> SyncState.Refused
}

/**
 * Converts a protocol [MarkView] (`i:<name>`) into `:core-design`'s [SessionMarkDisplay],
 * normalizing the icon prefix (`i:` -> `icon:`) expected by [MarkIconRegistry].
 */
fun MarkView.toSessionMarkDisplay(): SessionMarkDisplay {
    val normalizedGlyph = if (SessionMarkRules.isIcon(glyph)) {
        MarkIconRegistry.iconGlyph(SessionMarkRules.iconName(glyph))
    } else {
        glyph
    }
    return SessionMarkDisplay(
        glyph = normalizedGlyph,
        color = color,
        label = label,
    )
}

/** Resolves the session mark attached to [item], if any. */
fun resolveSessionMark(engine: EngineState, item: InboxItem): SessionMarkDisplay? {
    val agentKey = item.view?.agentKey ?: return null
    val mark = engine.marks.mark(item.macId, agentKey) ?: return null
    return mark.toSessionMarkDisplay()
}

/**
 * Produces the flattened, single-line 100-char inbox preview for [item].
 */
fun formatInboxPreview(item: InboxItem): String {
    val fromSummary = PreviewLine.make(item.summary.preview, PreviewLine.MAX_CHARS)
    if (fromSummary.isNotEmpty()) return fromSummary
    val fromView = item.view?.previewLine().orEmpty()
    return PreviewLine.make(fromView, PreviewLine.MAX_CHARS)
}

/** True when any member in [row] arrived as an escalation while Away Mode was on. */
fun isRowEscalated(row: RequestPageRow): Boolean =
    row.members.any { it.view?.escalated == true || it.summary.escalated }

/**
 * True when [row] carries an urgent human-attention cue (escalated while away or an explicit
 * note alert), governing orange attention indicators per UI invariant D13.
 */
fun rowRequiresUrgentAttention(row: RequestPageRow): Boolean =
    isRowEscalated(row) || row.members.any { it.view?.noteAlert == true || it.summary.noteAlert }

/** True when [filter] narrows the inbox away from showing all requests. */
fun InboxFilter.isActive(): Boolean = macId != null || type != InboxTypeFilter.ALL

/**
 * Computes the total number of projected rows across the entire unfiltered inbox (used for empty
 * filter captions).
 */
fun totalUnfilteredRowCount(engine: EngineState, hasDraft: (InboxItem) -> Boolean = { false }): Int {
    if (engine.inbox.isEmpty()) return 0
    val grouped = LinkedHashMap<Pair<String, String>, MutableList<InboxItem>>()
    for (item in engine.inbox) {
        grouped.getOrPut(item.macId to item.summary.project.key) { mutableListOf() }.add(item)
    }
    var count = 0
    for ((_, items) in grouped) {
        count += com.naituw.humaninloop.engine.projectRequestPages(items, hasDraft = hasDraft).rows.size
    }
    return count
}

// MARK: Trailing Swipe Eligibility

enum class InboxSwipeAction {
    NONE,
    REMOVE_FOR_NOW,
    MARK_ALL_RECEIVED,
}

/**
 * Whether `"Remove for now"` is offered for [row]: its Mac is offline and at least one member is
 * still live in the inbox.
 */
fun canRemoveForNow(row: RequestPageRow, engine: EngineState): Boolean {
    val mac = engine.macs.firstOrNull { it.id == row.anchor.macId } ?: return false
    if (mac.link != MacLink.MAC_OFFLINE) return false
    return engine.inbox.any { it.id == row.anchor.id }
}

/**
 * Whether `"All received"` is offered for [row]: the row holds only Notes (no active question),
 * has no draft / in-flight send / failure, and its Mac is currently online.
 */
fun canMarkAllReceived(row: RequestPageRow, engine: EngineState): Boolean {
    if (row.question != null || row.notes.size < 2) return false
    if (row.members.size != row.notes.size) return false
    if (row.hasDraft || row.isSending || row.hasFailure) return false
    val mac = engine.macs.firstOrNull { it.id == row.anchor.macId } ?: return false
    if (mac.link != MacLink.ONLINE) return false
    return row.members.all { item ->
        val live = engine.inbox.firstOrNull { it.id == item.id }
        live?.view?.ask?.isNote == true && live.state == RequestState.Pending && live.rejection == null
    }
}

internal fun AppUiSnapshot.swipeActionFor(row: RequestPageRow): InboxSwipeAction {
    val action = resolveSwipeAction(row, engine)
    if (action != InboxSwipeAction.MARK_ALL_RECEIVED) return action
    val page = rowForMember(row.id) ?: return InboxSwipeAction.NONE
    if (page.members.map { it.id } != row.members.map { it.id } || !canMarkAllReceived(page, engine)) {
        return InboxSwipeAction.NONE
    }
    // A displayed editor can contain unsaved input or an attachment that is still preparing.
    return if (activeRow?.members?.any { it.id == row.id } == true) InboxSwipeAction.NONE else action
}

/** Resolves the single trailing swipe action available for [row], matching iOS precedence. */
fun resolveSwipeAction(row: RequestPageRow, engine: EngineState): InboxSwipeAction = when {
    canRemoveForNow(row, engine) -> InboxSwipeAction.REMOVE_FOR_NOW
    canMarkAllReceived(row, engine) -> InboxSwipeAction.MARK_ALL_RECEIVED
    else -> InboxSwipeAction.NONE
}

// MARK: Stacked Contextual Notices

sealed class InboxNotice {
    abstract val id: String

    data object BrokerRefused : InboxNotice() {
        override val id: String = "refused"
    }

    data object BrokerTrouble : InboxNotice() {
        override val id: String = "broker"
    }

    data class MonthlyTrafficReminder(
        val month: String,
        val reminder: TrafficReminder,
    ) : InboxNotice() {
        override val id: String = "traffic"
    }

    data object ClockSkew : InboxNotice() {
        override val id: String = "clock"
    }

    data class MacOffline(
        val macId: String,
        val macName: String,
    ) : InboxNotice() {
        override val id: String = "offline-$macId"
    }
}

/**
 * Resolves the active monthly traffic reminder for [engine] given the user's [step] and last
 * dismissed [closed] marker.
 */
fun computeActiveTrafficReminder(
    engine: EngineState,
    step: TrafficReminderStep,
    closed: ClosedTrafficReminder?,
    nowMs: Long = System.currentTimeMillis(),
): InboxNotice.MonthlyTrafficReminder? {
    if (step == TrafficReminderStep.OFF) return null
    val bytes = engine.brokerTraffic?.totalBytes ?: engine.traffic?.totalBytes ?: return null
    val month = engine.brokerTraffic?.month
        ?: engine.traffic?.month
        ?: TrafficLedger.utcMonth(nowMs)
    val reminder = TrafficReminder.due(bytes = bytes, step = step) ?: return null
    if (closed != null && closed.hides(reminder, currentMonth = month)) return null
    return InboxNotice.MonthlyTrafficReminder(month = month, reminder = reminder)
}

/**
 * Builds the ordered list of contextual [InboxNotice] banners matching iOS `ConnectionNotices`
 * priority: broker refused / 10s trouble -> monthly traffic reminder -> clock skew -> offline Macs
 * that still have pending Inbox requests.
 */
fun buildInboxNotices(
    engine: EngineState,
    brokerTrouble: Boolean,
    trafficStep: TrafficReminderStep = TrafficReminderStep.STANDARD,
    closedTrafficReminder: ClosedTrafficReminder? = null,
    nowMs: Long = System.currentTimeMillis(),
): List<InboxNotice> {
    if (engine.macs.isEmpty()) return emptyList()
    val notices = mutableListOf<InboxNotice>()

    when (engine.syncStatus) {
        SyncStatus.REFUSED -> notices.add(InboxNotice.BrokerRefused)
        SyncStatus.RECONNECTING -> if (brokerTrouble || engine.troubleNotice) {
            notices.add(InboxNotice.BrokerTrouble)
        }
        SyncStatus.UP_TO_DATE, SyncStatus.UPDATING -> Unit
    }

    computeActiveTrafficReminder(
        engine = engine,
        step = trafficStep,
        closed = closedTrafficReminder,
        nowMs = nowMs,
    )?.let { notices.add(it) }

    if (engine.clockSkew) {
        notices.add(InboxNotice.ClockSkew)
    }

    val pendingMacIds = engine.inbox.mapTo(HashSet()) { it.macId }
    for (mac in engine.macs) {
        if (mac.link == MacLink.MAC_OFFLINE && mac.id in pendingMacIds) {
            notices.add(InboxNotice.MacOffline(macId = mac.id, macName = mac.name))
        }
    }

    return notices
}

// MARK: Pairing Helpers

/**
 * Cleans pasted or scanned pairing text by stripping surrounding whitespace, quotes, and
 * embedded line breaks inside an `ahpair1.` payload.
 */
fun normalizePairingInput(raw: String): String {
    val trimmed = raw.trim().trim('"', '\'', '`')
    if (trimmed.isEmpty()) return ""
    // If the user pasted surrounding prose containing an ahpair1.<payload> token, extract it.
    val prefixIdx = trimmed.indexOf(PAIRING_CODE_PREFIX)
    if (prefixIdx >= 0) {
        val tail = trimmed.substring(prefixIdx)
        val firstToken = tail.lineSequence()
            .map { it.trim() }
            .takeWhile { it.isNotEmpty() && !it.contains(' ') }
            .joinToString("")
        if (firstToken.startsWith(PAIRING_CODE_PREFIX)) {
            return firstToken.trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
        }
        return tail.takeWhile { !it.isWhitespace() }
            .trimEnd('.', ',', ';', ')', ']', '>', '"', '\'')
    }
    return trimmed
}

/** Returns true when normalized [raw] has the `ahpair1.` prefix and a non-empty payload. */
fun isValidPairingCode(raw: String): Boolean {
    val normalized = normalizePairingInput(raw)
    return normalized.startsWith(PAIRING_CODE_PREFIX) && normalized.removePrefix(PAIRING_CODE_PREFIX)
        .matches(Regex("[a-zA-Z0-9_-]+"))
}

internal fun showsPairingSas(stage: PairingStage): Boolean = stage == PairingStage.MacConfirming

/** Formats a 6-digit SAS code with a center space (`"123456"` -> `"123 456"`) for scannability. */
fun formatSasCode(raw: String): String {
    val compact = raw.filter { !it.isWhitespace() }
    if (compact.length == 6) {
        return "${compact.substring(0, 3)} ${compact.substring(3, 6)}"
    }
    return raw.trim()
}

/** Formats remaining milliseconds until ticket expiry (`"4:32"`), or `"0:00"` if elapsed. */
fun formatCountdown(remainingMs: Long): String {
    val totalSec = (remainingMs.coerceAtLeast(0L) / 1000L).toInt()
    val min = totalSec / 60
    val sec = totalSec % 60
    return "$min:${sec.toString().padStart(2, '0')}"
}

/** True while a pairing session is actively in progress and must not be casually dismissed. */
fun isPairingActive(stage: PairingStage?): Boolean = when (stage) {
    null, is PairingStage.Done, is PairingStage.Failed -> false
    PairingStage.Connecting,
    PairingStage.WaitingForMac,
    PairingStage.MacConfirming,
    PairingStage.Finishing,
    -> true
}

/** Exhaustive UI classification of all 8 [PairingFailure] variants. */
enum class PairingFailureKind {
    INVALID_CODE,
    EXPIRED,
    DIFFERENT_BROKER,
    BROKER_UNREACHABLE,
    AUTH_FAILED,
    REJECTED_CANCELLED,
    REJECTED_REFUSED,
    TIMEOUT,
    GENERIC_FAILED,
}

fun classifyPairingFailure(failure: PairingFailure): PairingFailureKind = when (failure) {
    PairingFailure.InvalidCode -> PairingFailureKind.INVALID_CODE
    PairingFailure.Expired -> PairingFailureKind.EXPIRED
    PairingFailure.DifferentBroker -> PairingFailureKind.DIFFERENT_BROKER
    is PairingFailure.BrokerUnreachable -> PairingFailureKind.BROKER_UNREACHABLE
    PairingFailure.AuthFailed -> PairingFailureKind.AUTH_FAILED
    is PairingFailure.Rejected -> if (failure.reason == "cancelled") {
        PairingFailureKind.REJECTED_CANCELLED
    } else {
        PairingFailureKind.REJECTED_REFUSED
    }
    PairingFailure.Timeout -> PairingFailureKind.TIMEOUT
    is PairingFailure.Failed -> PairingFailureKind.GENERIC_FAILED
}

// MARK: Away Sheet State & Formatting

enum class AwayDurationOption {
    UNTIL_ENDED,
    MINUTES_30,
    HOURS_1,
    HOURS_2,
}

enum class AwayPresetKey {
    BEST_JUDGEMENT,
    IN_MEETING,
    STEPPING_OUT,
}

/**
 * Pure state machine backing `AwayStartSheet`: manages multi-Mac target selection, note cap,
 * quick preset selection, and optional duration hint.
 */
data class AwaySheetState(
    val selectedMacIds: Set<String> = emptySet(),
    val seeded: Boolean = false,
    val note: String = "",
    val duration: AwayDurationOption = AwayDurationOption.UNTIL_ENDED,
    val sending: Boolean = false,
    val errorMacIds: List<String> = emptyList(),
    val allFailed: Boolean = false,
) {
    fun seedIfNeeded(away: AwayOverview): AwaySheetState {
        if (away.macs.size == 1 && away.startable.size == 1) {
            return copy(selectedMacIds = setOf(away.macs.single().id), seeded = true)
        }
        if (seeded || away.macs.isEmpty()) return this
        return copy(
            selectedMacIds = away.startable.mapTo(LinkedHashSet()) { it.id },
            seeded = true,
        )
    }

    fun toggleMac(macId: String, away: AwayOverview): AwaySheetState {
        val entry = away.macs.firstOrNull { it.id == macId } ?: return this
        if (awayMacUnavailableReason(entry) != null) return this
        val next = selectedMacIds.toMutableSet()
        if (!next.add(macId)) next.remove(macId)
        return copy(selectedMacIds = next)
    }

    fun selectAllOnline(away: AwayOverview): AwaySheetState {
        val startableIds = away.startable.mapTo(LinkedHashSet()) { it.id }
        val allSelected = startableIds.isNotEmpty() && startableIds.all { it in selectedMacIds }
        return copy(selectedMacIds = if (allSelected) emptySet() else startableIds)
    }

    fun updateNote(raw: String): AwaySheetState =
        copy(note = raw.take(AWAY_NOTE_MAX_CHARS))

    fun applyPreset(presetText: String): AwaySheetState =
        copy(note = presetText.take(AWAY_NOTE_MAX_CHARS))

    fun selectDuration(option: AwayDurationOption): AwaySheetState =
        copy(duration = option)

    fun selectedOrderedIds(away: AwayOverview): List<String> =
        away.startable.map { it.id }.filter { it in selectedMacIds }

    /**
     * Composes the final away note sent over the wire, combining any user-entered note with an
     * optional return-time estimate when a timed [AwayDurationOption] is chosen.
     */
    fun composeWireNote(durationSuffix: String?): String? {
        val base = note.trim().take(awayNoteLimit(durationSuffix)).trimEnd()
        val suffix = durationSuffix?.trim().orEmpty()
        val combined = when {
            base.isEmpty() && suffix.isEmpty() -> ""
            base.isEmpty() -> suffix
            suffix.isEmpty() -> base
            else -> "$base $suffix"
        }
        return combined.take(AWAY_NOTE_MAX_CHARS).ifEmpty { null }
    }

    fun withFailureResult(attemptedIds: List<String>, failedIds: List<String>): AwaySheetState {
        if (failedIds.isEmpty()) {
            return copy(sending = false, errorMacIds = emptyList(), allFailed = false)
        }
        val succeeded = attemptedIds.toSet() - failedIds.toSet()
        return copy(
            sending = false,
            selectedMacIds = selectedMacIds - succeeded,
            errorMacIds = failedIds,
            allFailed = failedIds.size >= attemptedIds.size,
        )
    }
}

/**
 * Formats elapsed away duration down to the minute (`"1h 23m"` or `lessThanMinuteLabel`),
 * matching iOS `AwayTexts.duration(since:now:)`.
 */
fun formatAwayDuration(
    sinceMs: Long,
    nowMs: Long,
    lessThanMinuteLabel: String,
): String {
    val totalSeconds = ((nowMs - sinceMs).coerceAtLeast(0L)) / 1000L
    if (totalSeconds < 60L) return lessThanMinuteLabel
    val days = totalSeconds / 86_400L
    val hours = (totalSeconds % 86_400L) / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val parts = mutableListOf<String>()
    if (days > 0L) parts.add("${days}d")
    if (hours > 0L) parts.add("${hours}h")
    if (minutes > 0L && parts.size < 2) parts.add("${minutes}m")
    return if (parts.isEmpty()) lessThanMinuteLabel else parts.joinToString(" ")
}

/** Returns why a Mac entry cannot be toggled on in `AwayStartSheet`, or `null` if selectable. */
enum class AwayMacUnavailableReason {
    UPDATE_REQUIRED,
    OFFLINE,
    HOST_MUTED,
}

fun awayMacUnavailableReason(entry: AwayOverview.Entry): AwayMacUnavailableReason? = when {
    !entry.supported -> AwayMacUnavailableReason.UPDATE_REQUIRED
    !entry.online -> AwayMacUnavailableReason.OFFLINE
    entry.isHostMuted -> AwayMacUnavailableReason.HOST_MUTED
    else -> null
}

/** True when a Mac in [macs] matches [macId] and can display a localized name. */
fun macNameForId(macs: List<MacState>, macId: String): String =
    macs.firstOrNull { it.id == macId }?.name.orEmpty()
