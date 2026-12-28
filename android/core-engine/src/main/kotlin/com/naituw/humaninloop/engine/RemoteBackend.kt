package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.SessionTitleView
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TaskWorkspaceAddResult
import com.naituw.humaninloop.protocol.TaskWorkspaceBrowseResult
import com.naituw.humaninloop.protocol.TaskWorkspaceEditOp
import com.naituw.humaninloop.protocol.TaskWorkspaceEditResult
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjects
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Primary boundary between Compose UI / Android services and the backing session engine
 * ([PhoneEngine] in production, or an in-memory mock in `:core-mock`).
 * Mirrors `AHCore/Backend.swift` plus Android Foreground Service lifecycle hooks.
 */
interface RemoteBackend {
    /** Latest conflated engine state snapshot. */
    val state: StateFlow<EngineState>

    /** Unbuffered/buffered one-off domain events (arrivals, resolutions, follow alerts, failures). */
    val events: SharedFlow<EngineEvent>

    suspend fun start()

    /**
     * Updates whether the Activity/UI is currently visible.
     * When UI leaves foreground while [setServiceActive] is true, the MQTT link stays alive with
     * `fg = 1` for live notifications, while `watch.open` and `todo.watch` are closed to minimize traffic.
     */
    suspend fun setUiForeground(foreground: Boolean)

    /**
     * Updates whether the Android Foreground Service is actively keeping the MQTT connection alive
     * in background (enabling zero-APNs real-time notifications via `fg = 1`).
     */
    suspend fun setServiceActive(active: Boolean)

    /** Convenience alias matching iOS `setForeground`. */
    suspend fun setForeground(foreground: Boolean) = setUiForeground(foreground)

    /** Starts the inactive grace countdown when the UI pauses without explicit departure. */
    suspend fun setInactive()

    /** Reconnects if down and asks every reachable Mac for a fresh inbox snapshot. */
    suspend fun refresh()

    /** Probes the broker connection (4s self-echo) and mends the session for [macId]. */
    suspend fun checkLink(macId: String)

    /** Wakes backoff or triggers an echo probe when the OS network interface changes. */
    suspend fun handleNetworkPathChanged(satisfied: Boolean, interfaceFingerprint: String)

    /**
     * Driven by Android's wakeful AlarmManager / Doze-exit / screen-on hooks while background
     * keepalive is active: wakes frozen backoff timers and probes live links before LWT expires.
     */
    suspend fun keepaliveTick() = Unit

    suspend fun setDeviceName(name: String)
    suspend fun setDeviceIcon(icon: String?)

    // Pairing & Macs
    suspend fun startPairing(code: String)
    suspend fun cancelPairing()
    suspend fun finishPairing()
    suspend fun unpair(macId: String)
    suspend fun renameMac(macId: String, alias: String?)
    suspend fun setMacIcon(macId: String, icon: String?)
    suspend fun forgetAll()

    // Requests & Answers
    suspend fun requestState(id: String): RequestState?
    suspend fun markSeen(macId: String, requestId: String)
    suspend fun prioritizeRequest(macId: String, requestId: String)
    /** Submit returns a correlation ID. Only a matching application ACK proves acceptance. */
    fun submissionVerdict(macId: String, requestId: String, clientMsgId: String): SubmissionVerdict? =
        state.value.submissions[SubmissionKey(macId, requestId, clientMsgId)]

    suspend fun submitAnswer(
        macId: String,
        requestId: String,
        action: String,
        answers: List<AnswerItem>,
        todoIds: List<String> = emptyList(),
        directive: AnswerDirective? = null,
        annotations: List<AnnotationItem> = emptyList(),
        attachmentAnnotations: List<AttachmentAnnotationGroup> = emptyList(),
        wake: Boolean = false,
    ): String

    suspend fun submitConfirm(
        macId: String,
        requestId: String,
        wireIndex: Int? = null,
        dismiss: Boolean = false,
        input: String? = null,
    ): String

    suspend fun retrySubmission(clientMsgId: String)
    suspend fun discardSubmission(clientMsgId: String)
    suspend fun removeRequestForNow(macId: String, requestId: String)

    // Assets & Uploads
    suspend fun upload(
        macId: String,
        requestId: String,
        source: UploadSource,
        progress: (Double) -> Unit = {},
    ): String

    suspend fun cancelUpload(macId: String, uploadId: String): Unit =
        throw BackendException.Rejected("unsupported")

    suspend fun download(
        macId: String,
        asset: AssetRef,
        progress: (Double) -> Unit = {},
    ): File

    suspend fun downloadForViewing(
        macId: String,
        asset: AssetRef,
        progress: (Double) -> Unit = {},
    ): ViewableAsset = ViewableAsset(file = download(macId, asset, progress), isPreview = false)

    suspend fun downloadForExport(
        macId: String,
        asset: AssetRef,
        progress: (Double) -> Unit = {},
    ): File = download(macId, asset, progress)

    suspend fun attachmentLink(
        macId: String,
        assetId: String,
        refKey: String,
        image: Boolean = false,
    ): AssetRef = throw BackendException.Rejected("unsupported")

    // Agents, Watch, Follow & Interject
    suspend fun setFollow(macId: String, agentKey: String, on: Boolean)
    suspend fun watch(macId: String, agentKey: String, open: Boolean)
    suspend fun sendInterject(
        macId: String,
        agentKey: String,
        text: String,
        files: List<UploadSource> = emptyList(),
        clientMsgId: String? = null,
        progress: (Double) -> Unit = {},
    ): InterjectOutcome

    suspend fun clearInterject(macId: String, agentKey: String): Int
    suspend fun queryInterject(macId: String, agentKey: String): InterjectInfo

    suspend fun recallInterject(macId: String, agentKey: String): InterjectInfo =
        throw BackendException.Rejected("unsupported")

    // Tasks & Slot
    suspend fun loadTaskOptions(macId: String, forceReload: Boolean = false, agentKind: String? = null)
    suspend fun editTaskWorkspace(
        macId: String,
        workspaceId: String,
        op: TaskWorkspaceEditOp,
    ): TaskWorkspaceEditResult = throw BackendException.Rejected("unsupported")
    suspend fun browseTaskWorkspaces(
        macId: String,
        dirToken: String? = null,
        query: String? = null,
    ): TaskWorkspaceBrowseResult = throw BackendException.Rejected("unsupported")
    suspend fun addTaskWorkspace(
        macId: String,
        dirToken: String,
        pin: Boolean = false,
    ): TaskWorkspaceAddResult = throw BackendException.Rejected("unsupported")
    suspend fun loadTaskSkills(macId: String, workspaceId: String, agentKind: String, forceReload: Boolean = false)
    suspend fun loadTaskTodos(macId: String, workspaceId: String)
    suspend fun createTask(
        macId: String,
        draft: TaskDraft,
        progress: (Double) -> Unit = {},
    ): String

    suspend fun retryTask(id: String)
    suspend fun dismissTask(id: String)
    suspend fun takeSlot(macId: String)

    // Away Mode
    suspend fun setAway(macId: String, on: Boolean, note: String? = null)
    suspend fun setHostMute(macId: String, muted: Boolean, allAgents: Boolean = false): AwayMuteResult
    suspend fun setAgentMute(macId: String, agent: String, muted: Boolean): AwayMuteResult
    suspend fun setSessionAway(macId: String, sessionId: String, setting: AwaySessionSetting, note: String? = null)
    suspend fun endAllAway()
    suspend fun endAllAwayResults(): Map<String, EndAwayResult> {
        endAllAway()
        return state.value.endAwayResults
    }

    // Session Marks & Titles
    suspend fun editSessionMark(macId: String, agentKey: String, mark: MarkView?): MarkView? =
        throw BackendException.Rejected("unsupported")

    suspend fun editSessionTitle(macId: String, agentKey: String, title: String): SessionTitleView =
        throw BackendException.Rejected("unsupported")

    // Todos
    suspend fun todoProjects(macId: String): TodoProjects
    suspend fun todoList(macId: String, projectId: String): ProjectTodos
    suspend fun todoApply(macId: String, operation: TodoOperation): TodoAck
    suspend fun todoDetail(macId: String, todoId: String): TodoDetail =
        throw BackendException.Rejected("unsupported")

    suspend fun todoWatch(macId: String, on: Boolean)

    // Session & Global History
    suspend fun sessionHistory(
        macId: String,
        agentKey: String,
        beforeMs: Long,
        beforeId: String? = null,
        limit: Int = 8,
    ): SessionHistory

    suspend fun sessionExchange(macId: String, id: String): SessionExchange?
    suspend fun history(): List<HistoryEntry>
    suspend fun titleTimelines(): Map<String, List<SessionTitleChange>>
    suspend fun deleteHistory(id: String)
    suspend fun clearHistory()

    // Push & Traffic
    suspend fun updatePushToken(token: ByteArray?)
    suspend fun refreshTraffic()

    /** Opens a localhost preview tunnel to [macId]. Direct path is preferred; [broker] uses MQTT. */
    suspend fun openLocalPreview(macId: String, broker: Boolean = false): LocalPreviewChannel {
        throw LocalPreviewException.Unsupported()
    }

    /** Registers an optional UnifiedPush endpoint. MQTT keepalive remains the default delivery path. */
    suspend fun registerUnifiedPush(handle: String, p256dh: String, auth: String) = Unit

    suspend fun unregisterUnifiedPush() = Unit

    suspend fun ackUnifiedPushProbe(macId: String, probeNonce: String) = Unit
}
