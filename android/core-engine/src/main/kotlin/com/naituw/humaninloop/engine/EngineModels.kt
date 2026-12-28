package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.markdown.PreviewLine
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwayGlobal
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.MarkBook
import com.naituw.humaninloop.protocol.NoteReplyMode
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionTitle
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.TodoOption
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.transport.BrokerConfig
import java.io.File

// Core immutable state models published by PhoneEngine to UI and Android service layers.

sealed class ConnectionPhase {
    data object Idle : ConnectionPhase()
    data class Connecting(val via: String) : ConnectionPhase()
    data class Connected(val via: String) : ConnectionPhase()
    data class Backoff(val retryAtMs: Long, val reason: String) : ConnectionPhase()
    data class Refused(val reason: String) : ConnectionPhase()
}

enum class MacLink {
    CONNECTING,
    ONLINE,
    MAC_OFFLINE,
    BROKER_DOWN,
}

enum class SyncStatus {
    UP_TO_DATE,
    UPDATING,
    RECONNECTING,
    REFUSED,
}

enum class ListReadiness {
    READY,
    LOADING,
    UNREACHABLE,
}

internal val AwayState.activeGlobal: AwayGlobal? get() = global?.takeUnless { muteAll == true }

data class MacState(
    val id: String,
    val name: String,
    val macName: String,
    val alias: String? = null,
    val macIcon: String? = null,
    val iconOverride: String? = null,
    val link: MacLink,
    val caps: Caps,
    val slot: SlotInfo? = null,
    val pairedAtMs: Long,
    val lastSeenAtMs: Long? = null,
    val pendingCount: Int = 0,
    val pushStatus: String? = null,
    val away: AwayState? = null,
    val update: String? = null,
    val clockSkew: Boolean = false,
    val isDirect: Boolean = false,
    val directConnected: Boolean = false,
) {
    val isUpdating: Boolean get() = update == "updating" || update == "recovering"
    val effectiveIcon: DeviceIcon get() = DeviceIcon.effective(iconOverride, macIcon, DeviceIcon.IMAC)
    val isGlobalAway: Boolean get() = away?.activeGlobal != null
    val isHostMuted: Boolean get() = away?.muteAll == true
    val mutedAgents: List<String> get() = away?.mutedAgents.orEmpty()
    val configuredAgents: List<String> get() = away?.configuredAgents.orEmpty()
    val hasAnyMute: Boolean get() = isHostMuted || mutedAgents.isNotEmpty()
}

data class SubmissionKey(val macId: String, val requestId: String, val clientMsgId: String) {
    val memberId: String get() = InboxItem.key(macId, requestId)
}

sealed interface SubmissionVerdict {
    data object Pending : SubmissionVerdict
    data class Retryable(val reason: String) : SubmissionVerdict
    data class Rejected(val code: String, val reason: String) : SubmissionVerdict
    data object Accepted : SubmissionVerdict
    data class EndedElsewhere(val outcome: HistoryOutcome, val by: String? = null) : SubmissionVerdict
}

enum class EndAwayResult { PUBLISHED, OFFLINE, UNSUPPORTED, FAILED }

sealed interface AwayMuteResult {
    data object Ok : AwayMuteResult
    data class BlockedByPending(val count: Int?, val agents: List<String>, val firstRequestId: String?) : AwayMuteResult
    data object Restoring : AwayMuteResult
    data object InvalidAgent : AwayMuteResult
}

sealed class RequestState {
    data object Pending : RequestState()
    data class Sending(val clientMsgId: String, val sinceMs: Long) : RequestState()
    data class Failed(val clientMsgId: String, val reason: String) : RequestState()

    val submissionId: String?
        get() = when (this) {
            Pending -> null
            is Sending -> clientMsgId
            is Failed -> clientMsgId
        }
}

enum class NoteReplyRejection(val wireValue: String) {
    NEEDS_WAKE("needsWake"),
    UNAVAILABLE("unavailable");

    val mode: NoteReplyMode
        get() = when (this) {
            NEEDS_WAKE -> NoteReplyMode.WAKE
            UNAVAILABLE -> NoteReplyMode.OFF
        }

    companion object {
        fun fromWire(raw: String): NoteReplyRejection? = entries.firstOrNull { it.wireValue == raw }
    }
}

data class InboxItem(
    val macId: String,
    val macName: String,
    val requestId: String,
    val summary: RequestSummary,
    val view: RequestView?,
    val receivedAtMs: Long,
    val unread: Boolean,
    val state: RequestState,
    val submissionAction: String? = null,
    val rejection: SubmissionVerdict.Rejected? = null,
) {
    val id: String get() = key(macId, requestId)

    val noteReplyRejection: NoteReplyRejection?
        get() {
            if (view?.ask?.isNote != true) return null
            rejection?.let { return NoteReplyRejection.fromWire(it.code) }
            val failed = state as? RequestState.Failed ?: return null
            return NoteReplyRejection.fromWire(failed.reason)
        }

    val createdAtMs: Long get() = summary.createdAt
    val sessionTitle: String? get() = SessionTitle.clean(view?.sessionTitle ?: summary.sessionTitle)
    val displayTitle: String get() = sessionTitle ?: summary.agent.label
    val hasProject: Boolean get() = summary.project.key.trim().isNotEmpty()

    companion object {
        fun key(macId: String, requestId: String): String = "$macId|$requestId"
    }
}

/**
 * Computes the single-line preview of a [RequestView], mirroring Mac `preview_of`.
 */
fun RequestView.previewLine(): String {
    val sources = when {
        ask != null -> listOf(ask!!.message.text) + ask!!.questions.map { it.text }
        confirm != null -> listOf(confirm!!.detail.summary, confirm!!.title)
        else -> emptyList()
    }
    for (source in sources) {
        val line = PreviewLine.make(source)
        if (line.isNotEmpty()) return line
    }
    return ""
}

// MARK: Pairing

sealed class PairingFailure {
    data object InvalidCode : PairingFailure()
    data object Expired : PairingFailure()
    data object DifferentBroker : PairingFailure()
    data class BrokerUnreachable(val reason: String) : PairingFailure()
    data object AuthFailed : PairingFailure()
    data class Rejected(val reason: String) : PairingFailure()
    data object Timeout : PairingFailure()
    data class Failed(val message: String) : PairingFailure()
}

sealed class PairingStage {
    data object Connecting : PairingStage()
    data object WaitingForMac : PairingStage()
    data object MacConfirming : PairingStage()
    data object Finishing : PairingStage()
    data class Done(val macId: String) : PairingStage()
    data class Failed(val failure: PairingFailure) : PairingStage()
}

data class PairingState(
    val stage: PairingStage,
    val macName: String,
    val sas: String?,
    val expiresAtMs: Long,
)

// MARK: Push & History & Traffic

sealed class PushStatus {
    data object NoToken : PushStatus()
    data object NoRelay : PushStatus()
    data object Registering : PushStatus()
    data class Registered(val expiresAtMs: Long) : PushStatus()
    data class Failed(val message: String) : PushStatus()
}

enum class HistoryOutcome(val wireValue: String) {
    ANSWERED("answered"),
    ANSWERED_ELSEWHERE("answeredElsewhere"),
    CANCELLED("cancelled"),
    EXPIRED("expired");

    companion object {
        fun fromWire(raw: String): HistoryOutcome =
            entries.firstOrNull { it.wireValue == raw } ?: ANSWERED
    }
}

data class HistoryEntry(
    val id: String,
    val macId: String,
    val macName: String,
    val request: RequestView,
    val outcome: HistoryOutcome,
    val answeredBy: String? = null,
    val answeredAtMs: Long,
    val answerSummary: String? = null,
    val answers: List<AnswerItem> = emptyList(),
    val annotations: List<AnnotationItem> = emptyList(),
    val attachmentAnnotations: List<AttachmentAnnotationGroup> = emptyList(),
    val confirmChoice: String? = null,
    val confirmWireIndex: Int? = null,
    val confirmInput: String? = null,
) {
    val headline: String
        get() {
            val ask = request.ask ?: return request.confirm?.title ?: ""
            if (!ask.isNote) return request.previewLine()
            val words = PreviewLine.make(ask.message.text)
            return words.ifEmpty { ask.message.files.firstOrNull()?.name ?: request.agent.label }
        }
}

data class TrafficStats(
    val month: String,
    val bytesIn: Long,
    val bytesOut: Long,
    val msgsIn: Long,
    val msgsOut: Long,
) {
    val totalBytes: Long get() = bytesIn + bytesOut
    val totalMsgs: Long get() = msgsIn + msgsOut
}

data class BrokerTraffic(
    val broker: String,
    val month: String,
    val records: List<TrafficRecord>,
    val limitBytes: Long? = null,
    val reminderPercent: Int? = null,
) {
    val totalBytesIn: Long get() = records.sumOf { it.bytesIn }
    val totalBytesOut: Long get() = records.sumOf { it.bytesOut }
    val totalBytes: Long get() = totalBytesIn + totalBytesOut
}

// MARK: Away Mode

enum class AwaySessionMode(val wireValue: String) {
    FOLLOW("follow"),
    AWAY("away"),
    MUTE("mute"),
    NORMAL("normal");

    companion object {
        fun fromWire(raw: String): AwaySessionMode =
            entries.firstOrNull { it.wireValue == raw } ?: FOLLOW
    }
}

object AwayNote {
    const val MAX_CHARS: Int = 500

    fun clean(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        return if (trimmed.length <= MAX_CHARS) trimmed else trimmed.take(MAX_CHARS)
    }
}

data class AnswerDirectiveChoice(
    val kind: Kind,
    val sessionOnly: Boolean = false,
    val note: String = "",
) {
    enum class Kind { AWAY, MUTE }

    val wire: AnswerDirective
        get() = when (kind) {
            Kind.AWAY -> AnswerDirective(
                kind = AnswerDirective.KIND_AWAY,
                scope = if (sessionOnly) AnswerDirective.SCOPE_SESSION else AnswerDirective.SCOPE_GLOBAL,
                note = AwayNote.clean(note),
            )
            Kind.MUTE -> AnswerDirective(
                kind = AnswerDirective.KIND_MUTE,
                scope = AnswerDirective.SCOPE_SESSION,
            )
        }

    companion object {
        val Away = AnswerDirectiveChoice(kind = Kind.AWAY)
        val Mute = AnswerDirectiveChoice(kind = Kind.MUTE, sessionOnly = true)
    }
}

data class AwayOverview(
    val macs: List<Entry>,
) {
    data class Entry(
        val id: String,
        val name: String,
        val online: Boolean,
        val supported: Boolean,
        val global: AwayGlobal?,
        val awaySessions: Int,
        val muteSessions: Int,
        val escalatedWaiting: Int,
        val isHostMuted: Boolean = false,
    )

    val globalMacs: List<Entry> get() = macs.filter { it.global != null }
    val isGlobal: Boolean get() = globalMacs.isNotEmpty()
    val sessionAway: Int get() = macs.sumOf { it.awaySessions }
    val sinceMs: Long? get() = globalMacs.mapNotNull { it.global?.sinceMs }.minOrNull()
    val replies: Int get() = globalMacs.sumOf { it.global?.replies ?: 0 }
    val escalatedWaiting: Int get() = macs.sumOf { it.escalatedWaiting }
    val startable: List<Entry> get() = macs.filter { it.online && it.supported && !it.isHostMuted }
    // Keep the sheet reachable so it can explain why a supported Mac is unavailable.
    val canStart: Boolean get() = macs.any { it.supported }
    val note: String? get() = globalMacs.firstNotNullOfOrNull { it.global?.note }

    companion object {
        fun fromMacs(macs: List<MacState>): AwayOverview = AwayOverview(
            macs = macs.map { mac ->
                val sessions = mac.away?.sessions.orEmpty()
                Entry(
                    id = mac.id,
                    name = mac.name,
                    online = mac.link == MacLink.ONLINE,
                    supported = mac.caps.away,
                    global = mac.away?.activeGlobal,
                    awaySessions = sessions.count { it.mode == "away" },
                    muteSessions = sessions.count { it.mode == "mute" },
                    escalatedWaiting = mac.away?.escalatedWaiting ?: 0,
                    isHostMuted = mac.isHostMuted,
                )
            },
        )

        fun modeOf(sessionId: String, mac: MacState?): AwaySessionMode {
            val found = mac?.away?.sessions?.firstOrNull { it.sessionId == sessionId } ?: return AwaySessionMode.FOLLOW
            return AwaySessionMode.fromWire(found.mode)
        }

        fun isAway(sessionId: String, mac: MacState?, agentKind: String? = null): Boolean {
            if (mac == null || mac.isHostMuted || (agentKind != null && agentKind in mac.mutedAgents)) return false
            return when (modeOf(sessionId, mac)) {
                AwaySessionMode.AWAY -> true
                AwaySessionMode.MUTE, AwaySessionMode.NORMAL -> false
                AwaySessionMode.FOLLOW -> mac.isGlobalAway
            }
        }
    }
}

// MARK: Attachments, Notifications, Config & Snapshots

data class UploadSource(
    val name: String,
    val mime: String,
    val data: ByteArray,
    val isImage: Boolean,
    val draftAttachmentId: String? = null,
) {
    val uploadId: String = draftAttachmentId?.takeIf(Bytes::isValidId) ?: Bytes.newId()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UploadSource) return false
        return name == other.name &&
            mime == other.mime &&
            isImage == other.isImage &&
            draftAttachmentId == other.draftAttachmentId &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + mime.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + isImage.hashCode()
        result = 31 * result + (draftAttachmentId?.hashCode() ?: 0)
        return result
    }
}

data class ViewableAsset(
    val file: File,
    val isPreview: Boolean,
)

/**
 * Static configuration of [PhoneEngine].
 */
data class EngineConfig(
    val deviceName: String,
    val deviceIcon: String? = null,
    val platform: String = "android",
    val appVersion: String,
    val bundleId: String = "com.naituw.humaninloop.android",
    val pushEnv: String = "prod",
    val allowPlainLoopback: Boolean = false,
    val supportsAvifPreview: Boolean = true,
    val keepAliveSecs: Int = BrokerConfig.DEFAULT_KEEP_ALIVE_SECS,
    val trafficIntervalMs: Long = DEFAULT_TRAFFIC_INTERVAL_MS,
    val fastFallbackTimeoutMs: Long = DEFAULT_FAST_FALLBACK_TIMEOUT_MS,
    val inactiveGraceMs: Long = DEFAULT_INACTIVE_GRACE_MS,
    val settleDelayMs: Long = DEFAULT_SETTLE_DELAY_MS,
    val troubleNoticeDelayMs: Long = DEFAULT_TROUBLE_NOTICE_DELAY_MS,
    val helloTimeoutMs: Long = DEFAULT_HELLO_TIMEOUT_MS,
    val helloAttempts: Int = DEFAULT_HELLO_ATTEMPTS,
    val helloRetryDelaysMs: List<Long> = DEFAULT_HELLO_RETRY_DELAYS_MS,
    val replyTimeoutMs: Long = DEFAULT_REPLY_TIMEOUT_MS,
) {
    companion object {
        const val DEFAULT_TRAFFIC_INTERVAL_MS = 30L * 60L * 1_000L
        const val DEFAULT_FAST_FALLBACK_TIMEOUT_MS = 2_000L
        const val DEFAULT_INACTIVE_GRACE_MS = 10_000L
        const val DEFAULT_SETTLE_DELAY_MS = 2_000L
        const val DEFAULT_TROUBLE_NOTICE_DELAY_MS = 10_000L
        const val DEFAULT_HELLO_TIMEOUT_MS = 5_000L
        const val DEFAULT_HELLO_ATTEMPTS = 3
        val DEFAULT_HELLO_RETRY_DELAYS_MS = listOf(30_000L, 60_000L, 120_000L)
        const val DEFAULT_REPLY_TIMEOUT_MS = 15_000L
    }
}

/**
 * Complete immutable UI snapshot emitted by [PhoneEngine].
 */
data class EngineState(
    val pairingsLoaded: Boolean = false,
    val phase: ConnectionPhase = ConnectionPhase.Idle,
    val uiForeground: Boolean = false,
    val serviceActive: Boolean = false,
    val troubleNotice: Boolean = false,
    val macs: List<MacState> = emptyList(),
    val inbox: List<InboxItem> = emptyList(),
    val removedForNowIds: Set<String> = emptySet(),
    val pairing: PairingState? = null,
    val clockSkew: Boolean = false,
    val push: PushStatus = PushStatus.NoToken,
    val historyRevision: Int = 0,
    val traffic: TrafficStats? = null,
    val brokerTraffic: BrokerTraffic? = null,
    val trafficStorageIssue: Boolean = false,
    val brokerHost: String? = null,
    val agents: List<AgentItem> = emptyList(),
    val watches: Map<String, WatchState> = emptyMap(),
    val taskOptions: Map<String, TaskOptionsState> = emptyMap(),
    val refreshingTaskOptions: Set<String> = emptySet(),
    val taskSkills: Map<TaskSkillsKey, TaskSkillsState> = emptyMap(),
    val taskTodos: Map<String, List<TodoOption>> = emptyMap(),
    val tasks: List<TaskProgress> = emptyList(),
    val marks: MarkBook = MarkBook(),
    val submissions: Map<SubmissionKey, SubmissionVerdict> = emptyMap(),
    val endAwayResults: Map<String, EndAwayResult> = emptyMap(),
    val pairingStorageIssue: Boolean = false,
) {
    /** True when either UI is visible or Android Foreground Service is actively maintaining the link. */
    val foreground: Boolean get() = uiForeground || serviceActive

    val syncStatus: SyncStatus
        get() {
            if (macs.isEmpty()) return SyncStatus.UP_TO_DATE
            return when (phase) {
                is ConnectionPhase.Refused -> SyncStatus.REFUSED
                is ConnectionPhase.Backoff -> SyncStatus.RECONNECTING
                ConnectionPhase.Idle, is ConnectionPhase.Connecting -> SyncStatus.UPDATING
                is ConnectionPhase.Connected ->
                    if (macs.any { it.link == MacLink.CONNECTING }) SyncStatus.UPDATING else SyncStatus.UP_TO_DATE
            }
        }

    val listReadiness: ListReadiness
        get() {
            if (macs.isEmpty()) return ListReadiness.READY
            if (macs.any { it.link == MacLink.CONNECTING }) return ListReadiness.LOADING
            if (macs.any { it.link == MacLink.ONLINE }) return ListReadiness.READY
            return ListReadiness.UNREACHABLE
        }

    val awayOverview: AwayOverview get() = AwayOverview.fromMacs(macs)
    val onlineMutedMacs: List<MacState> get() = macs.filter { it.link == MacLink.ONLINE && it.hasAnyMute }

    /** Local hints only. The Mac checks the live request registry when it handles the command. */
    fun muteBlockers(macId: String, agent: String? = null): List<InboxItem> = inbox.filter {
        it.macId == macId && it.view?.ask?.isNote != true && !it.summary.noteAlert &&
            (agent == null || it.summary.agent.kind == agent)
    }

    fun todos(macId: String, workspaceId: String): List<TodoOption>? =
        taskTodos[todosKey(macId, workspaceId)]

    fun agent(macId: String, agentKey: String): AgentItem? =
        agents.firstOrNull { it.macId == macId && it.agentKey == agentKey }

    companion object {
        fun todosKey(macId: String, workspaceId: String): String = "$macId|$workspaceId"
    }
}

/**
 * One-off domain events emitted by [PhoneEngine] for notifications, banners, haptics, and UI reactions.
 */
sealed class EngineEvent {
    data class RequestArrived(
        val macId: String,
        val requestId: String,
        val glowOnly: Boolean = false,
        val observedMonoMs: Long = 0L,
        val inBackgroundService: Boolean = false,
    ) : EngineEvent()

    data class RequestFinished(
        val macId: String,
        val requestId: String,
        val outcome: HistoryOutcome,
        val by: String? = null,
        val acceptedClientMsgId: String? = null,
    ) : EngineEvent()

    data class SubmissionFailed(
        val macId: String,
        val requestId: String,
        val reason: String,
        val code: String? = null,
        val clientMsgId: String? = null,
    ) : EngineEvent()

    data class MacUnpaired(
        val macId: String,
        val macName: String,
        val cleanupFailed: Boolean = false,
    ) : EngineEvent()

    data class PairingFinished(val macId: String) : EngineEvent()

    data class FollowEventReceived(
        val macId: String,
        val event: FollowEvent,
        val inBackgroundService: Boolean = false,
    ) : EngineEvent()

    data class FollowRefused(
        val macId: String,
        val agentKey: String,
    ) : EngineEvent()

    data class InterjectConsumed(
        val macId: String,
        val agentKey: String,
    ) : EngineEvent()

    data class TodoChangedEvent(
        val macId: String,
        val rev: Long,
    ) : EngineEvent()

    data class UnifiedPushEndpointGone(
        val macId: String,
    ) : EngineEvent()
}

/**
 * Typed engine exceptions matching `AHCore/BackendError`.
 */
sealed class BackendException(message: String) : Exception(message) {
    class MacOffline : BackendException("The Mac is offline.")
    class UnknownRequest : BackendException("The request is no longer available.")
    class UnknownMac : BackendException("Unknown Mac.")
    class TooLarge : BackendException("The file is too large.")
    class Invalid(val reason: String) : BackendException(reason)
    class TimedOut : BackendException("Timed out.")
    class Cancelled : BackendException("Cancelled.")
    class Unavailable(val reason: String) : BackendException(reason)
    class Rejected(val reason: String) : BackendException(reason)
}
