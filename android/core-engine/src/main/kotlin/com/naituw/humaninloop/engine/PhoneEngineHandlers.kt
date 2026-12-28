package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AgentsDelta
import com.naituw.humaninloop.protocol.AgentsSnapshot
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerAck
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.AssetChunk
import com.naituw.humaninloop.protocol.AssetError
import com.naituw.humaninloop.protocol.AssetGet
import com.naituw.humaninloop.protocol.AssetLink
import com.naituw.humaninloop.protocol.AssetLinkGet
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwayMuteAck
import com.naituw.humaninloop.protocol.AwaySessionSet
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.AwaySet
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.ConfirmAck
import com.naituw.humaninloop.protocol.ConfirmDecide
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.DirectOffer
import com.naituw.humaninloop.protocol.EnvelopeException
import com.naituw.humaninloop.protocol.ErrorBody
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.FollowSet
import com.naituw.humaninloop.protocol.FollowState
import com.naituw.humaninloop.protocol.HelloAck
import com.naituw.humaninloop.protocol.HistoryExchange
import com.naituw.humaninloop.protocol.HistoryExchangeGet
import com.naituw.humaninloop.protocol.HtmlChunk
import com.naituw.humaninloop.protocol.InboxSnapshot
import com.naituw.humaninloop.protocol.InterjectAck
import com.naituw.humaninloop.protocol.InterjectClear
import com.naituw.humaninloop.protocol.InterjectConsumed
import com.naituw.humaninloop.protocol.InterjectQuery
import com.naituw.humaninloop.protocol.InterjectSend
import com.naituw.humaninloop.protocol.InterjectState
import com.naituw.humaninloop.protocol.MacInfo
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.MarksState
import com.naituw.humaninloop.protocol.Ping
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Pong
import com.naituw.humaninloop.protocol.PreviewData
import com.naituw.humaninloop.protocol.PreviewEnd
import com.naituw.humaninloop.protocol.PreviewReady
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.PushState
import com.naituw.humaninloop.protocol.RequestAck
import com.naituw.humaninloop.protocol.RequestFull
import com.naituw.humaninloop.protocol.RequestGet
import com.naituw.humaninloop.protocol.RequestNew
import com.naituw.humaninloop.protocol.RequestResolved
import com.naituw.humaninloop.protocol.RequestSeen
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.Resync
import com.naituw.humaninloop.protocol.SessionEdit
import com.naituw.humaninloop.protocol.SessionEditOp
import com.naituw.humaninloop.protocol.SessionEditResult
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.SessionHistoryGet
import com.naituw.humaninloop.protocol.SessionTitleView
import com.naituw.humaninloop.protocol.SlotState
import com.naituw.humaninloop.protocol.SlotTake
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TaskOptions
import com.naituw.humaninloop.protocol.TaskOptionsGet
import com.naituw.humaninloop.protocol.TaskSkills
import com.naituw.humaninloop.protocol.TaskSkillsGet
import com.naituw.humaninloop.protocol.TaskStatus
import com.naituw.humaninloop.protocol.TaskTodos
import com.naituw.humaninloop.protocol.TaskTodosGet
import com.naituw.humaninloop.protocol.TaskWorkspaceAdd
import com.naituw.humaninloop.protocol.TaskWorkspaceAddResult
import com.naituw.humaninloop.protocol.TaskWorkspaceBrowse
import com.naituw.humaninloop.protocol.TaskWorkspaceBrowseResult
import com.naituw.humaninloop.protocol.TaskWorkspaceEdit
import com.naituw.humaninloop.protocol.TaskWorkspaceEditOp
import com.naituw.humaninloop.protocol.TaskWorkspaceEditResult
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoChanged
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoGet
import com.naituw.humaninloop.protocol.TodoListGet
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoProjectsGet
import com.naituw.humaninloop.protocol.TodoWatch
import com.naituw.humaninloop.protocol.TrafficSync
import com.naituw.humaninloop.protocol.Unpaired
import com.naituw.humaninloop.protocol.UploadAck
import com.naituw.humaninloop.protocol.UploadBegin
import com.naituw.humaninloop.protocol.UploadCancel
import com.naituw.humaninloop.protocol.UploadScope
import com.naituw.humaninloop.protocol.WatchClose
import com.naituw.humaninloop.protocol.WatchClosed
import com.naituw.humaninloop.protocol.WatchFrame
import com.naituw.humaninloop.protocol.WatchOpen
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

// Inbound wire message dispatch and outbound domain operations for PhoneEngine.

internal suspend fun PhoneEngine.dispatchMacMessage(
    macId: String,
    plain: Plain,
    blobBytes: ByteArray?,
    fromDirect: Boolean = false,
) {
    try {
        when (plain.t) {
            HelloAck.TYPE -> onHelloAck(macId, plain.body(HelloAck.serializer(), HelloAck.TYPE))
            ErrorBody.TYPE -> onError(macId, plain.body(ErrorBody.serializer(), ErrorBody.TYPE))
            Ping.TYPE -> {
                val ping = plain.body(Ping.serializer(), Ping.TYPE)
                scope.launch { sendTyped(Pong.serializer(), Pong(ping.t), macId) }
            }
            Pong.TYPE -> Unit
            MacInfo.TYPE -> onMacInfo(macId, plain.body(MacInfo.serializer(), MacInfo.TYPE))
            Unpaired.TYPE -> removeMacLocally(macId, remote = true)
            DirectOffer.TYPE -> handleDirectOffer(macId, plain.body(DirectOffer.serializer(), DirectOffer.TYPE))
            PushState.TYPE -> {
                val ps = plain.body(PushState.serializer(), PushState.TYPE)
                mutex.withLock {
                    macs[macId]?.pushStatus = ps.status
                    ps.regGeneration?.let { macs[macId]?.pushGeneration = it }
                    publishLocked()
                }
            }

            InboxSnapshot.TYPE -> onInboxSnapshot(macId, plain.body(InboxSnapshot.serializer(), InboxSnapshot.TYPE))
            RequestNew.TYPE -> onRequestNew(macId, plain.body(RequestNew.serializer(), RequestNew.TYPE))
            RequestFull.TYPE -> onRequestFull(macId, plain.body(RequestFull.serializer(), RequestFull.TYPE))
            RequestResolved.TYPE -> onRequestResolved(macId, plain.body(RequestResolved.serializer(), RequestResolved.TYPE))
            AnswerAck.TYPE -> onAnswerAck(macId, plain.body(AnswerAck.serializer(), AnswerAck.TYPE))
            ConfirmAck.TYPE -> onConfirmAck(macId, plain.body(ConfirmAck.serializer(), ConfirmAck.TYPE))

            AgentsSnapshot.TYPE -> onAgentsSnapshot(macId, plain.body(AgentsSnapshot.serializer(), AgentsSnapshot.TYPE))
            AgentsDelta.TYPE -> onAgentsDelta(macId, plain.body(AgentsDelta.serializer(), AgentsDelta.TYPE))
            FollowState.TYPE -> onFollowState(macId, plain.body(FollowState.serializer(), FollowState.TYPE))
            FollowEvent.TYPE -> onFollowEvent(macId, plain.body(FollowEvent.serializer(), FollowEvent.TYPE))
            WatchFrame.TYPE -> onWatchFrame(macId, plain.body(WatchFrame.serializer(), WatchFrame.TYPE))
            WatchClosed.TYPE -> onWatchClosed(macId, plain.body(WatchClosed.serializer(), WatchClosed.TYPE))
            InterjectAck.TYPE -> onInterjectAck(macId, plain.body(InterjectAck.serializer(), InterjectAck.TYPE))
            InterjectState.TYPE -> onInterjectState(macId, plain.body(InterjectState.serializer(), InterjectState.TYPE))
            InterjectConsumed.TYPE -> {
                val msg = plain.body(InterjectConsumed.serializer(), InterjectConsumed.TYPE)
                emitEvent(EngineEvent.InterjectConsumed(macId, msg.agentKey))
            }

            TaskOptions.TYPE -> onTaskOptions(macId, plain.body(TaskOptions.serializer(), TaskOptions.TYPE))
            TaskWorkspaceEditResult.TYPE -> onTaskWorkspaceEditResult(
                macId,
                plain.body(TaskWorkspaceEditResult.serializer(), TaskWorkspaceEditResult.TYPE),
            )
            TaskWorkspaceBrowseResult.TYPE -> onTaskWorkspaceBrowseResult(
                macId,
                plain.body(TaskWorkspaceBrowseResult.serializer(), TaskWorkspaceBrowseResult.TYPE),
            )
            TaskWorkspaceAddResult.TYPE -> onTaskWorkspaceAddResult(
                macId,
                plain.body(TaskWorkspaceAddResult.serializer(), TaskWorkspaceAddResult.TYPE),
            )
            TaskSkills.TYPE -> onTaskSkills(macId, plain.body(TaskSkills.serializer(), TaskSkills.TYPE))
            TaskTodos.TYPE -> onTaskTodos(macId, plain.body(TaskTodos.serializer(), TaskTodos.TYPE))
            TaskStatus.TYPE -> onTaskStatus(macId, plain.body(TaskStatus.serializer(), TaskStatus.TYPE))
            SlotState.TYPE -> onSlotState(macId, plain.body(SlotState.serializer(), SlotState.TYPE))

            AwayState.TYPE -> onAwayState(macId, plain.body(AwayState.serializer(), AwayState.TYPE))
            AwayMuteAck.TYPE -> {
                val ack = plain.body(AwayMuteAck.serializer(), AwayMuteAck.TYPE)
                mutex.withLock { muteBoxes.remove("$macId|${ack.clientMsgId}")?.complete(ack) }
            }
            MarksState.TYPE -> onMarksState(macId, plain.body(MarksState.serializer(), MarksState.TYPE))
            SessionEditResult.TYPE -> onSessionEditResult(macId, plain.body(SessionEditResult.serializer(), SessionEditResult.TYPE))

            TodoProjects.TYPE -> onTodoProjects(macId, plain.body(TodoProjects.serializer(), TodoProjects.TYPE))
            ProjectTodos.TYPE -> onProjectTodos(macId, plain.body(ProjectTodos.serializer(), ProjectTodos.TYPE))
            TodoAck.TYPE -> onTodoAck(plain.body(TodoAck.serializer(), TodoAck.TYPE))
            TodoDetail.TYPE -> onTodoDetail(macId, plain.body(TodoDetail.serializer(), TodoDetail.TYPE))
            TodoChanged.TYPE -> {
                val msg = plain.body(TodoChanged.serializer(), TodoChanged.TYPE)
                emitEvent(EngineEvent.TodoChangedEvent(macId, msg.rev))
            }

            SessionHistory.TYPE -> onSessionHistory(macId, plain.body(SessionHistory.serializer(), SessionHistory.TYPE))
            HistoryExchange.TYPE -> onHistoryExchange(macId, plain.body(HistoryExchange.serializer(), HistoryExchange.TYPE))

            PreviewReady.TYPE -> readyPage(macId, plain.body(PreviewReady.serializer(), PreviewReady.TYPE).id)
            PreviewData.TYPE -> receivePage(
                macId,
                plain.body(PreviewData.serializer(), PreviewData.TYPE),
                blobBytes,
                fromBroker = !fromDirect,
                wireBytes = blobBytes?.size ?: 0,
            )
            PreviewEnd.TYPE -> finishPage(macId, plain.body(PreviewEnd.serializer(), PreviewEnd.TYPE).id)
            AssetLink.TYPE -> onAssetLink(plain.body(AssetLink.serializer(), AssetLink.TYPE))
            AssetChunk.TYPE -> onAssetChunk(macId, plain.body(AssetChunk.serializer(), AssetChunk.TYPE), blobBytes)
            HtmlChunk.TYPE -> onHtmlChunk(macId, plain.body(HtmlChunk.serializer(), HtmlChunk.TYPE), blobBytes)
            AssetError.TYPE -> onAssetError(macId, plain.body(AssetError.serializer(), AssetError.TYPE))
            UploadAck.TYPE -> onUploadAck(macId, plain.body(UploadAck.serializer(), UploadAck.TYPE))

            TrafficSync.TYPE -> onTrafficSync(macId, plain.body(TrafficSync.serializer(), TrafficSync.TYPE))
        }
    } catch (_: EnvelopeException) {
        // Ignore malformed bodies from peer without tearing down the session.
    }
}

// MARK: Handshake & Lifecycle Inbound

private suspend fun PhoneEngine.onHelloAck(macId: String, ack: HelloAck) {
    val postHelloActions: Pair<String, Boolean>? = mutex.withLock {
        val rt = handshakeMac(macId) ?: return
        if (!rt.awaitsHelloAck(ack.nonce) || ack.epoch.isEmpty()) return
        cancelTimerLocked("hello.$macId")
        cancelTimerLocked("hello.retry.$macId")
        rt.helloNonces.clear()
        rt.helloRounds = 0
        rt.currentHelloNonce = null
        rt.sync = PhoneEngine.SyncPhase.ACKED
        rt.clockSkew = false
        rt.epoch = ack.epoch
        rt.caps = ack.caps
        rt.slot = ack.slot
        rt.inboxRev = null
        rt.agentsRev = null
        rt.followRev = null
        rt.slotRev = null
        rt.away = null
        rt.awayRev = null
        rt.marksRev = null
        rt.fetching.clear()
        rt.seenSent.clear()
        rt.ackSent.clear()
        rt.agents.clear()

        var droppedMarks = false
        if (!ack.caps.sessionMarks && rt.marks.isNotEmpty()) {
            rt.marks.clear()
            droppedMarks = true
        }
        val prevRecord = rt.record
        val nextName = if (ack.macName.isNotEmpty()) ack.macName else prevRecord.macName
        val nextIcon = DeviceIcon.fromWireValue(ack.macIcon)?.wireValue ?: prevRecord.macIcon
        rt.record = prevRecord.copy(macName = nextName, macIcon = nextIcon, caps = ack.caps)
        rememberDirectEndpointLocked(macId, ack)
        if (!rt.record.isDirect) {
            dropDirectAccelLocked(macId)
            directAccelUnreachable.remove(macId)
        }
        val activating = rt === candidateRuntime
        if (activating) {
            if (!activateCandidateLocked(rt)) return
        } else if (rt.record != prevRecord) {
            storage.savePairing(rt.record)
        }
        awaitSnapshotLocked(macId, rt, resync = true)
        rt.lastSeenAtMs = clock.nowMs()
        val meta = storage.loadMacMeta(macId)
        storage.saveMacMeta(
            macId,
            meta.copy(
                lastEpoch = ack.epoch,
                lastSeenAtMs = rt.lastSeenAtMs,
                marks = if (droppedMarks) emptyList() else meta.marks,
            ),
        )
        publishLocked()
        if (activating) emitEvent(EngineEvent.PairingFinished(macId))
        ack.epoch to ack.caps.trafficUsage
    }
    if (postHelloActions != null) {
        val (epoch, supportsTraffic) = postHelloActions
        // Off-loop post-hello tasks so inbound inbox.snapshot is never head-of-line blocked.
        scope.launch {
            val stillSameEpoch = mutex.withLock { macs[macId]?.epoch == epoch }
            if (!stillSameEpoch) return@launch
            if (mutex.withLock { uiForeground }) {
                reopenWatchesForMac(macId)
                if (mutex.withLock { macId in wantedTodoWatches }) {
                    sendTyped(TodoWatch.serializer(), TodoWatch(on = true), macId)
                }
            }
            if (supportsTraffic) {
                flushTrafficIfDue(macId, want = false)
            }
            mutex.withLock { maybeStartDirectAccelLocked(macId) }
            sendUnifiedPushRegister(macId)
        }
    }
}

private fun PhoneEngine.awaitSnapshotLocked(macId: String, rt: PhoneEngine.MacRuntime, resync: Boolean) {
    scheduleTimerLocked("snapshot.$macId", config.replyTimeoutMs) {
        mutex.withLock {
            if (macs[macId] !== rt || rt.sync != PhoneEngine.SyncPhase.ACKED) return@scheduleTimerLocked
            if (resync) awaitSnapshotLocked(macId, rt, resync = false)
        }
        if (resync) sendTyped(Resync.serializer(), Resync("inbox"), macId)
        else sendHello(macId, attempt = 1)
    }
}

private suspend fun PhoneEngine.onError(macId: String, err: ErrorBody) {
    val resync = mutex.withLock {
        val rt = handshakeMac(macId) ?: return
        if (err.code == "clock_skew" && rt.sync == PhoneEngine.SyncPhase.HELLO_SENT && rt.currentHelloNonce == err.ref) {
            rt.clockSkew = true
            publishLocked()
        }
        val id = rt.fetching.entries.firstOrNull { it.key == err.ref || it.value == err.ref }?.key ?: return
        rt.fetching.remove(id)
        cancelTimerLocked("fetch.$id.$macId")
        err.code == "not_found"
    }
    if (resync) scope.launch { sendTyped(Resync.serializer(), Resync("inbox"), macId) }
}

internal suspend fun PhoneEngine.fetchRequest(macId: String, id: String) {
    val ref = Bytes.newMsgId()
    val timer = "fetch.$id.$macId"
    val rt = mutex.withLock {
        val rt = macs[macId] ?: return
        val request = requests[InboxItem.key(macId, id)] ?: return
        if (!rt.isHandshaken || request.view != null || id in rt.fetching) return
        rt.fetching[id] = ref
        scheduleTimerLocked(timer, config.replyTimeoutMs) {
            mutex.withLock { rt.fetching.remove(id, ref) }
        }
        rt
    }
    if (!sendTyped(RequestGet.serializer(), RequestGet(id), macId, msgId = ref)) {
        mutex.withLock { if (rt.fetching.remove(id, ref)) cancelTimerLocked(timer) }
    }
}

private suspend fun PhoneEngine.onMacInfo(macId: String, info: MacInfo) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        val nextName = if (info.macName.isNotEmpty()) info.macName else rt.record.macName
        val nextIcon = DeviceIcon.fromWireValue(info.macIcon)?.wireValue ?: rt.record.macIcon
        rt.record = rt.record.copy(macName = nextName, macIcon = nextIcon)
        storage.savePairing(rt.record)
        publishLocked()
    }
}

// MARK: Inbox & Requests

// A summary alone does not say whether an ask is a silent note. Wait for its view.
private fun PhoneEngine.takeArrival(
    request: PhoneEngine.RequestRuntime,
    view: RequestView? = request.view,
): EngineEvent.RequestArrived? {
    if (!request.arrivalPending || view == null) return null
    request.arrivalPending = false
    if (!request.unread || request.state != RequestState.Pending) return null
    return EngineEvent.RequestArrived(
        macId = request.macId,
        requestId = request.requestId,
        glowOnly = view.isQuietNote,
        observedMonoMs = clock.monoMs(),
        inBackgroundService = !uiForeground && serviceActive,
    )
}

private suspend fun PhoneEngine.onInboxSnapshot(macId: String, snap: InboxSnapshot) {
    val fetchIds = mutableListOf<String>()
    val replayOutbox = mutableListOf<StoredOutboxItem>()
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (!rt.isHandshaken || rt.epoch != snap.epoch) return
        if (snap.rev < (rt.inboxRev ?: 0L)) return
        cancelTimerLocked("snapshot.$macId")
        val firstSnapshot = rt.sync == PhoneEngine.SyncPhase.ACKED
        rt.inboxRev = snap.rev
        rt.sync = PhoneEngine.SyncPhase.SYNCED
        rt.lastSeenAtMs = clock.nowMs()
        removedForNowIds.removeAll { it.startsWith("$macId|") }

        val inlineById = snap.inlineViews.associateBy { it.id }
        val presentIds = LinkedHashSet<String>(snap.items.size)

        for (summary in snap.items) {
            val key = InboxItem.key(macId, summary.id)
            presentIds.add(key)
            val inlineView = inlineById[summary.id]?.takeIf {
                it.kind == summary.kind && it.contentHash == summary.contentHash
            }
            val existing = requests[key]
            if (existing != null) {
                val hashChanged = existing.summary.contentHash != summary.contentHash
                existing.summary = summary
                if (inlineView != null) {
                    existing.view = inlineView
                } else if (hashChanged) {
                    existing.view = null
                }
                if (existing.view == null && summary.id !in rt.fetching) {
                    fetchIds.add(summary.id)
                }
                storage.saveCachedRequest(
                    StoredCachedRequest(macId, summary.id, summary, existing.view, existing.receivedAtMs, existing.unread),
                )
            } else {
                val runtime = PhoneEngine.RequestRuntime(
                    macId = macId,
                    requestId = summary.id,
                    summary = summary,
                    view = inlineView,
                    receivedAtMs = clock.nowMs(),
                    unread = true,
                    arrivalPending = true,
                )
                requests[key] = runtime
                if (inlineView == null && summary.id !in rt.fetching) {
                    fetchIds.add(summary.id)
                }
                storage.saveCachedRequest(
                    StoredCachedRequest(macId, summary.id, summary, inlineView, runtime.receivedAtMs, true),
                )
            }
        }

        // An omitted request can still have an ACK in the Mac journal.
        val toRemove = requests.keys.filter { it.startsWith("$macId|") && it !in presentIds }
        for (k in toRemove) {
            val missing = requests[k] ?: continue
            if (outbox.values.any { it.key.memberId == k }) continue
            requests.remove(k)
            storage.deleteCachedRequest(macId, missing.requestId)
            emitEvent(EngineEvent.RequestFinished(macId, missing.requestId, HistoryOutcome.ANSWERED_ELSEWHERE))
        }

        if (firstSnapshot) {
            for (entry in outbox.entries) {
                if (entry.value.macId != macId || "ack.${entry.key}" in timers) continue
                // A late publish result from the previous session must not settle this attempt.
                val item = entry.value.copy()
                entry.setValue(item)
                requests[item.key.memberId]?.let {
                    it.state = RequestState.Sending(item.clientMsgId, clock.nowMs())
                    it.submissionAction = item.action
                }
                submissions[item.key] = SubmissionVerdict.Pending
                replayOutbox.add(item)
            }
        }

        // Prioritize requested item if any.
        val prio = priorityRequestKey
        if (prio != null && prio.startsWith("$macId|")) {
            val prioReqId = prio.substringAfter('|')
            if (fetchIds.remove(prioReqId)) fetchIds.add(0, prioReqId)
        }
        publishLocked()
        for (key in presentIds) {
            val request = requests[key] ?: continue
            takeArrival(request)?.let { emitEvent(it) }
        }
    }

    scope.launch { ensureForegroundPresence() }
    scope.launch { for (reqId in fetchIds) fetchRequest(macId, reqId) }
    scope.launch { for (item in replayOutbox) transmitOutboxItem(item) }
}

private suspend fun PhoneEngine.onRequestNew(macId: String, msg: RequestNew) {
    var needResync = false
    var needAck = false
    var needFull = false
    mutex.withLock {
        val rt = macs[macId] ?: return
        val curRev = rt.inboxRev ?: return
        if (msg.rev <= curRev) return
        if (msg.rev > curRev + 1L) {
            needResync = true
            return@withLock
        }
        rt.inboxRev = msg.rev
        val view = msg.request
        val summary = RequestSummary(
            id = view.id,
            kind = view.kind,
            project = view.project,
            agent = view.agent,
            sessionTitle = view.sessionTitle,
            createdAt = view.createdAt,
            preview = view.previewLine(),
            contentHash = view.contentHash,
            size = 0L,
            escalated = view.escalated,
            noteAlert = view.noteAlert,
        )
        val key = InboxItem.key(macId, view.id)
        removedForNowIds.remove(key)
        val existing = requests[key]
        val fullView = if (msg.full) view else existing?.view
        val runtime = if (existing != null) {
            existing.summary = summary
            existing.view = fullView
            existing
        } else {
            PhoneEngine.RequestRuntime(
                macId = macId,
                requestId = view.id,
                summary = summary,
                view = fullView,
                receivedAtMs = clock.nowMs(),
                unread = true,
                arrivalPending = true,
            ).also { requests[key] = it }
        }
        storage.saveCachedRequest(
            StoredCachedRequest(macId, view.id, summary, runtime.view, runtime.receivedAtMs, runtime.unread),
        )
        if (rt.ackSent.add(view.id)) needAck = true
        if (!msg.full && runtime.view == null && view.id !in rt.fetching) needFull = true
        publishLocked()
        takeArrival(runtime, view)?.let { emitEvent(it) }
    }
    if (needResync) {
        scope.launch { sendTyped(Resync.serializer(), Resync("inbox"), macId) }
        return
    }
    if (needAck) scope.launch {
        if (!sendTyped(RequestAck.serializer(), RequestAck(msg.request.id), macId)) {
            mutex.withLock { macs[macId]?.ackSent?.remove(msg.request.id) }
        }
    }
    if (needFull) scope.launch { fetchRequest(macId, msg.request.id) }
}

private suspend fun PhoneEngine.onRequestFull(macId: String, msg: RequestFull) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        rt.fetching.remove(msg.request.id)
        cancelTimerLocked("fetch.${msg.request.id}.$macId")
        val key = InboxItem.key(macId, msg.request.id)
        val existing = requests[key] ?: return
        existing.view = msg.request
        storage.saveCachedRequest(
            StoredCachedRequest(macId, existing.requestId, existing.summary, msg.request, existing.receivedAtMs, existing.unread),
        )
        publishLocked()
        takeArrival(existing)?.let { emitEvent(it) }
    }
}

private suspend fun PhoneEngine.onRequestResolved(macId: String, msg: RequestResolved) {
    var needResync = false
    var event: EngineEvent.RequestFinished? = null
    mutex.withLock {
        val rt = macs[macId] ?: return
        val curRev = rt.inboxRev ?: return
        if (msg.rev <= curRev) return
        if (msg.rev > curRev + 1L) {
            needResync = true
            return@withLock
        }
        rt.inboxRev = msg.rev
        val outcome = HistoryOutcome.fromWire(msg.how)
        // An unattributed resolution may precede our ACK. Only the ACK identifies the winner.
        if (msg.by == null && msg.how in setOf("answered", "cancelled") &&
            outbox.values.any { it.macId == macId && it.subject == msg.requestId }
        ) return
        event = finishRequestLocked(macId, msg.requestId, outcome, msg.by)
        publishLocked()
    }
    if (needResync) {
        scope.launch { sendTyped(Resync.serializer(), Resync("inbox"), macId) }
        return
    }
    event?.let { emitEvent(it) }
}

internal suspend fun PhoneEngine.markSeenImpl(macId: String, requestId: String) {
    var shouldSendSeen = false
    var shouldRefreshNote = false
    mutex.withLock {
        val rt = macs[macId] ?: return
        val req = requests[InboxItem.key(macId, requestId)] ?: return
        if (req.unread) {
            req.unread = false
            storage.saveCachedRequest(
                StoredCachedRequest(macId, requestId, req.summary, req.view, req.receivedAtMs, false),
            )
            publishLocked()
        }
        if (rt.sync == PhoneEngine.SyncPhase.SYNCED && rt.seenSent.add(requestId)) {
            shouldSendSeen = true
        }
        if (rt.sync == PhoneEngine.SyncPhase.SYNCED && req.view?.ask?.isNote == true) {
            shouldRefreshNote = true
        }
    }
    if (shouldSendSeen) sendTyped(RequestSeen.serializer(), RequestSeen(requestId), macId)
    if (shouldRefreshNote) sendTyped(RequestGet.serializer(), RequestGet(requestId), macId)
}

internal suspend fun PhoneEngine.submitAnswerImpl(
    macId: String,
    requestId: String,
    action: String,
    answers: List<AnswerItem>,
    todoIds: List<String>,
    directive: AnswerDirective?,
    annotations: List<AnnotationItem>,
    attachmentAnnotations: List<AttachmentAnnotationGroup>,
    wake: Boolean,
): String {
    if (action !in AnswerSubmit.VALID_ACTIONS) {
        throw BackendException.Invalid("unknown action")
    }
    if (directive != null) {
        if (directive.kind !in AnswerDirective.VALID_KINDS) {
            throw BackendException.Invalid("unknown directive")
        }
        if (directive.scope !in AnswerDirective.VALID_SCOPES) {
            throw BackendException.Invalid("unknown directive scope")
        }
    }
    val item = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        val key = InboxItem.key(macId, requestId)
        val req = requests[key] ?: throw BackendException.UnknownRequest()
        if (req.state != RequestState.Pending) throw BackendException.Invalid("Submission already pending")
        val clientMsgId = Bytes.newMsgId()
        val body = AnswerSubmit(
            clientMsgId = clientMsgId,
            requestId = requestId,
            action = action,
            answers = answers,
            todoIds = todoIds,
            directive = directive,
            annotations = annotations,
            attachmentAnnotations = attachmentAnnotations,
            wake = wake,
        )
        val payloadJson = AhJson.encodeToString(AnswerSubmit.serializer(), body)
        val nowMs = clock.nowMs()
        val summaryText = answers.mapNotNull { it.text?.trim()?.takeIf(String::isNotEmpty) }.joinToString(" · ").ifEmpty { null }
        val outItem = StoredOutboxItem(
            clientMsgId = clientMsgId,
            macId = macId,
            subject = requestId,
            kind = StoredOutboxItem.Kind.ANSWER,
            payloadJson = payloadJson,
            action = action,
            createdAtMs = nowMs,
            answerSummary = summaryText,
        )
        storage.saveOutboxItem(outItem)
        outbox[clientMsgId] = outItem
        submissions[outItem.key] = SubmissionVerdict.Pending
        req.rejection = null
        req.state = RequestState.Sending(clientMsgId, nowMs)
        req.submissionAction = action
        req.unread = false
        publishLocked()
        outItem
    }
    if (!transmitOutboxItem(item)) throw BackendException.MacOffline()
    return item.clientMsgId
}

internal suspend fun PhoneEngine.submitConfirmImpl(
    macId: String,
    requestId: String,
    wireIndex: Int?,
    dismiss: Boolean,
    input: String?,
): String {
    val item = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        val key = InboxItem.key(macId, requestId)
        val req = requests[key] ?: throw BackendException.UnknownRequest()
        if (req.state != RequestState.Pending) throw BackendException.Invalid("Submission already pending")
        val clientMsgId = Bytes.newMsgId()
        val body = ConfirmDecide(
            clientMsgId = clientMsgId,
            requestId = requestId,
            wireIndex = wireIndex,
            dismiss = dismiss,
            input = input,
        )
        val payloadJson = AhJson.encodeToString(ConfirmDecide.serializer(), body)
        val nowMs = clock.nowMs()
        val outItem = StoredOutboxItem(
            clientMsgId = clientMsgId,
            macId = macId,
            subject = requestId,
            kind = StoredOutboxItem.Kind.CONFIRM,
            payloadJson = payloadJson,
            createdAtMs = nowMs,
            answerSummary = input,
        )
        storage.saveOutboxItem(outItem)
        outbox[clientMsgId] = outItem
        submissions[outItem.key] = SubmissionVerdict.Pending
        req.rejection = null
        req.state = RequestState.Sending(clientMsgId, nowMs)
        req.submissionAction = null
        req.unread = false
        publishLocked()
        outItem
    }
    if (!transmitOutboxItem(item)) throw BackendException.MacOffline()
    return item.clientMsgId
}

internal suspend fun PhoneEngine.transmitOutboxItem(item: StoredOutboxItem): Boolean {
    val timer = "ack.${item.clientMsgId}"
    mutex.withLock {
        if (outbox[item.clientMsgId] !== item || submissions[item.key] != SubmissionVerdict.Pending || timer in timers) return false
        scheduleTimerLocked(timer, config.replyTimeoutMs) {
            mutex.withLock { failSubmissionLocked(item, "timeout") }
        }
    }
    val sent = when (item.kind) {
        StoredOutboxItem.Kind.ANSWER -> {
            val body = AhJson.decodeFromString(AnswerSubmit.serializer(), item.payloadJson)
            sendTyped(AnswerSubmit.serializer(), body, item.macId, submission = item)
        }
        StoredOutboxItem.Kind.CONFIRM -> {
            val body = AhJson.decodeFromString(ConfirmDecide.serializer(), item.payloadJson)
            sendTyped(ConfirmDecide.serializer(), body, item.macId, submission = item)
        }
    }
    if (sent) return true
    return mutex.withLock {
        failSubmissionLocked(item, "connection")
        submissions[item.key] == SubmissionVerdict.Accepted
    }
}

internal fun PhoneEngine.failSubmissionLocked(item: StoredOutboxItem, reason: String) {
    if (outbox[item.clientMsgId] !== item || submissions[item.key] != SubmissionVerdict.Pending) return
    cancelTimerLocked("ack.${item.clientMsgId}")
    submissions[item.key] = SubmissionVerdict.Retryable(reason)
    requests[item.key.memberId]?.takeIf { it.state.submissionId == item.clientMsgId }?.state =
        RequestState.Failed(item.clientMsgId, reason)
    publishLocked()
    emitEvent(EngineEvent.SubmissionFailed(item.macId, item.subject, reason, clientMsgId = item.clientMsgId))
}

internal suspend fun PhoneEngine.retrySubmissionImpl(clientMsgId: String) {
    val item = mutex.withLock {
        val existing = outbox[clientMsgId] ?: throw BackendException.UnknownRequest()
        val rt = macs[existing.macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (submissions[existing.key] !is SubmissionVerdict.Retryable) return
        val attempt = existing.copy()
        outbox[clientMsgId] = attempt
        submissions[existing.key] = SubmissionVerdict.Pending
        requests[existing.key.memberId]?.state = RequestState.Sending(clientMsgId, clock.nowMs())
        publishLocked()
        attempt
    }
    if (!transmitOutboxItem(item)) throw BackendException.MacOffline()
}

internal suspend fun PhoneEngine.discardSubmissionImpl(clientMsgId: String) {
    mutex.withLock {
        val item = outbox[clientMsgId] ?: return
        storage.deleteOutboxItem(clientMsgId)
        cancelTimerLocked("ack.$clientMsgId")
        outbox.remove(clientMsgId)
        submissions.remove(item.key)
        val req = requests[item.key.memberId]
        if (!restoreRemainingSubmissionLocked(item) && req != null && req.state.submissionId == clientMsgId) {
            req.state = RequestState.Pending
            req.submissionAction = null
        }
        publishLocked()
    }
}

internal suspend fun PhoneEngine.removeRequestForNowImpl(macId: String, requestId: String) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (rt.sync == PhoneEngine.SyncPhase.SYNCED) return
        val key = InboxItem.key(macId, requestId)
        if (key in requests) {
            removedForNowIds.add(key)
            publishLocked()
        }
    }
}

private suspend fun PhoneEngine.onAnswerAck(macId: String, ack: AnswerAck) {
    handleSubmissionAck(SubmissionKey(macId, ack.requestId, ack.clientMsgId), StoredOutboxItem.Kind.ANSWER, ack.status, ack.reason)
}

private suspend fun PhoneEngine.onConfirmAck(macId: String, ack: ConfirmAck) {
    handleSubmissionAck(SubmissionKey(macId, ack.requestId, ack.clientMsgId), StoredOutboxItem.Kind.CONFIRM, ack.status, ack.reason)
}

private fun PhoneEngine.settleLocked(item: StoredOutboxItem, verdict: SubmissionVerdict) {
    storage.deleteOutboxItem(item.clientMsgId)
    cancelTimerLocked("ack.${item.clientMsgId}")
    outbox.remove(item.clientMsgId)
    submissions[item.key] = verdict
    // Retain recent terminal receipts across StateFlow conflation. Never evict live submissions.
    if (submissions.size > outbox.size + 128) {
        submissions.keys.firstOrNull { it.clientMsgId !in outbox }?.let(submissions::remove)
    }
}

// Older outboxes can hold more than one attempt for a single request.
private fun PhoneEngine.restoreRemainingSubmissionLocked(settled: StoredOutboxItem): Boolean {
    val key = settled.key.memberId
    val remaining = outbox.values.filter { it.key.memberId == key }.maxByOrNull { it.createdAtMs } ?: return false
    val request = requests[key] ?: return true
    if (request.state.submissionId == settled.clientMsgId) {
        request.submissionAction = remaining.action
        request.state = when (val verdict = submissions[remaining.key]) {
            is SubmissionVerdict.Retryable -> RequestState.Failed(remaining.clientMsgId, verdict.reason)
            else -> RequestState.Sending(remaining.clientMsgId, remaining.createdAtMs)
        }
    }
    return true
}

private suspend fun PhoneEngine.handleSubmissionAck(
    key: SubmissionKey,
    kind: StoredOutboxItem.Kind,
    status: String,
    reason: String?,
) {
    mutex.withLock {
        val item = outbox[key.clientMsgId] ?: return
        if (item.key != key || item.kind != kind) return
        val event = when (status) {
            "accepted" -> finishRequestLocked(key.macId, key.requestId, HistoryOutcome.ANSWERED, accepted = item)
            "lost", "expired" -> {
                val outcome = if (status == "lost") HistoryOutcome.ANSWERED_ELSEWHERE else HistoryOutcome.EXPIRED
                settleLocked(item, SubmissionVerdict.EndedElsewhere(outcome))
                if (restoreRemainingSubmissionLocked(item)) {
                    publishLocked()
                    return
                }
                finishRequestLocked(key.macId, key.requestId, outcome)
            }
            else -> {
                val code = reason?.takeIf { NoteReplyRejection.fromWire(it) != null } ?: status
                val rejection = SubmissionVerdict.Rejected(code, reason ?: status)
                settleLocked(item, rejection)
                restoreRemainingSubmissionLocked(item)
                requests[key.memberId]?.takeIf { it.state.submissionId == key.clientMsgId }?.let {
                    it.state = RequestState.Pending
                    it.submissionAction = null
                    it.rejection = rejection
                }
                EngineEvent.SubmissionFailed(key.macId, key.requestId, rejection.reason, code, key.clientMsgId)
            }
        }
        publishLocked()
        event?.let(::emitEvent)
    }
}

private fun PhoneEngine.finishRequestLocked(
    macId: String,
    requestId: String,
    outcome: HistoryOutcome,
    by: String? = null,
    accepted: StoredOutboxItem? = null,
): EngineEvent.RequestFinished? {
    val key = InboxItem.key(macId, requestId)
    val request = requests.remove(key)
    if (request == null && accepted == null && outbox.values.none { it.key.memberId == key }) return null
    val answer = accepted?.takeIf { it.kind == StoredOutboxItem.Kind.ANSWER }
        ?.let { AhJson.decodeFromString(AnswerSubmit.serializer(), it.payloadJson) }
    val decision = accepted?.takeIf { it.kind == StoredOutboxItem.Kind.CONFIRM }
        ?.let { AhJson.decodeFromString(ConfirmDecide.serializer(), it.payloadJson) }
    val finalOutcome = if (answer?.action == "cancel" || decision?.dismiss == true) HistoryOutcome.CANCELLED else outcome
    request?.view?.let { view ->
        val choice = view.confirm?.choices?.firstOrNull { it.wireIndex == decision?.wireIndex }?.label
        val summary = (listOfNotNull(choice, decision?.input) + answer?.answers.orEmpty().mapNotNull { it.text })
            .joinToString(" · ").ifEmpty { null }
        storage.appendHistory(
            HistoryEntry(
                id = key, macId = macId, macName = macs[macId]?.record?.displayName ?: macId,
                request = view, outcome = finalOutcome, answeredBy = by, answeredAtMs = clock.nowMs(),
                answerSummary = summary, answers = answer?.answers.orEmpty(), annotations = answer?.annotations.orEmpty(),
                attachmentAnnotations = answer?.attachmentAnnotations.orEmpty(),
                confirmChoice = choice, confirmWireIndex = decision?.wireIndex, confirmInput = decision?.input,
            ),
        )
        historyRevision += 1
    }
    for (item in outbox.values.filter { it.key.memberId == key }) {
        settleLocked(item, if (item == accepted) SubmissionVerdict.Accepted else SubmissionVerdict.EndedElsewhere(finalOutcome, by))
    }
    removedForNowIds.remove(key)
    storage.deleteCachedRequest(macId, requestId)
    return EngineEvent.RequestFinished(macId, requestId, finalOutcome, by, accepted?.clientMsgId)
}

// MARK: Agents, Follow, Watch & Interject

private suspend fun PhoneEngine.onAgentsSnapshot(macId: String, snap: AgentsSnapshot) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (rt.epoch != snap.epoch) return
        rt.agentsRev = snap.rev
        rt.agents.clear()
        for (agent in snap.agents) rt.agents[agent.key] = agent
        publishLocked()
    }
}

private suspend fun PhoneEngine.onAgentsDelta(macId: String, delta: AgentsDelta) {
    var needResync = false
    mutex.withLock {
        val rt = macs[macId] ?: return
        val curRev = rt.agentsRev ?: return
        if (delta.rev <= curRev) return
        if (delta.rev > curRev + 1L) {
            needResync = true
            return@withLock
        }
        rt.agentsRev = delta.rev
        for (a in delta.upsert) rt.agents[a.key] = a
        for (k in delta.remove) rt.agents.remove(k)
        publishLocked()
    }
    if (needResync) scope.launch { sendTyped(Resync.serializer(), Resync("agents"), macId) }
}

internal suspend fun PhoneEngine.setFollowImpl(macId: String, agentKey: String, on: Boolean) {
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        followRequests[macId] = agentKey
    }
    val ok = sendTyped(FollowSet.serializer(), FollowSet(Bytes.newMsgId(), agentKey, on), macId)
    if (!ok) throw BackendException.MacOffline()
}

private suspend fun PhoneEngine.onFollowState(macId: String, state: FollowState) {
    var refusedAgent: String? = null
    mutex.withLock {
        val rt = macs[macId] ?: return
        val prev = rt.followRev
        if (prev != null && state.rev < prev) return
        rt.followRev = state.rev
        val followedSet = state.keys.toSet()
        for ((k, v) in rt.agents) {
            rt.agents[k] = v.copy(followed = k in followedSet)
        }
        if (state.error == "limit") {
            refusedAgent = followRequests[macId]
        }
        publishLocked()
    }
    refusedAgent?.let { emitEvent(EngineEvent.FollowRefused(macId, it)) }
}

private suspend fun PhoneEngine.onFollowEvent(macId: String, event: FollowEvent) {
    val bg = mutex.withLock { !uiForeground && serviceActive }
    emitEvent(EngineEvent.FollowEventReceived(macId, event, inBackgroundService = bg))
}

internal suspend fun PhoneEngine.watchImpl(macId: String, agentKey: String, open: Boolean) {
    val id = AgentItem.key(macId, agentKey)
    val shouldSend = mutex.withLock {
        if (open) {
            wantedWatches.add(id)
            watches[id] = WatchState(macId = macId, agentKey = agentKey, receivedAtMs = clock.nowMs())
        } else {
            wantedWatches.remove(id)
            watches.remove(id)
        }
        publishLocked()
        macs[macId]?.sync == PhoneEngine.SyncPhase.SYNCED && uiForeground
    }
    if (shouldSend) {
        if (open) {
            sendTyped(WatchOpen.serializer(), WatchOpen(agentKey), macId)
        } else {
            sendTyped(WatchClose.serializer(), WatchClose(agentKey), macId)
        }
    }
}

internal suspend fun PhoneEngine.reopenWatchesForMac(macId: String) {
    val keys = mutex.withLock {
        if (!uiForeground || macs[macId]?.isHandshaken != true) return
        val keys = wantedWatches.mapNotNull { id ->
            val (m, k) = AgentItem.split(id) ?: return@mapNotNull null
            if (m == macId) k else null
        }.take(Wire.MAX_LIVE_WATCH_PER_PHONE)
        for (key in keys) watches[AgentItem.key(macId, key)] = WatchState(macId, key, receivedAtMs = clock.nowMs())
        publishLocked()
        keys
    }
    for (agentKey in keys) {
        sendTyped(WatchOpen.serializer(), WatchOpen(agentKey), macId)
    }
}

private suspend fun PhoneEngine.onWatchFrame(macId: String, msg: WatchFrame) {
    val id = AgentItem.key(macId, msg.agentKey)
    val shouldClose = mutex.withLock { !uiForeground || id !in wantedWatches }
    if (shouldClose) {
        scope.launch { sendTyped(WatchClose.serializer(), WatchClose(msg.agentKey), macId) }
        return
    }
    val parsed = WatchFrameData.fromJson(msg.frame) ?: return
    mutex.withLock {
        if (!uiForeground || id !in wantedWatches) return
        val current = watches[id] ?: return
        watches[id] = current.mergingFrame(msg.seq, parsed, clock.nowMs())
        publishLocked()
    }
}

private suspend fun PhoneEngine.onWatchClosed(macId: String, msg: WatchClosed) {
    val id = AgentItem.key(macId, msg.agentKey)
    mutex.withLock {
        val current = watches[id] ?: return
        watches[id] = current.resetStream(msg.reason)
        wantedWatches.remove(id)
        publishLocked()
    }
}

internal suspend fun PhoneEngine.sendInterjectImpl(
    macId: String,
    agentKey: String,
    text: String,
    files: List<UploadSource>,
    clientMsgId: String?,
    progress: (Double) -> Unit,
): InterjectOutcome {
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
    }
    val uploadedIds = mutableListOf<String>()
    for ((idx, file) in files.withIndex()) {
        val id = uploadImpl(macId, UploadScope(agentKey = agentKey), file) { p ->
            progress((idx + p) / files.size.coerceAtLeast(1))
        }
        uploadedIds.add(id)
    }
    val msgId = clientMsgId ?: Bytes.newMsgId()
    val deferred = CompletableDeferred<InterjectAck>()
    val previousRecall = mutex.withLock {
        interjectBoxes[msgId] = deferred
        macs[macId]?.recallIds?.get(agentKey)
    }
    try {
        val ok = sendTyped(
            InterjectSend.serializer(),
            InterjectSend(msgId, agentKey, text, uploadedIds),
            macId,
        )
        if (!ok) throw BackendException.MacOffline()
        if (previousRecall != null) mutex.withLock { macs[macId]?.recallIds?.remove(agentKey, previousRecall) }
        val ack = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        if (ack.status == "rejected") throw BackendException.Rejected(ack.reason ?: "rejected")
        return InterjectOutcome(ack.status, ack.pending.toInt(), ack.notificationRegistered)
    } finally {
        mutex.withLock { interjectBoxes.remove(msgId) }
    }
}

private suspend fun PhoneEngine.onInterjectAck(macId: String, ack: InterjectAck) {
    mutex.withLock {
        macs[macId]?.agents?.get(ack.agentKey)?.let { agent ->
            macs[macId]!!.agents[ack.agentKey] = agent.copy(pendingInterject = ack.pending)
        }
        interjectBoxes.remove(ack.clientMsgId)?.complete(ack)
        publishLocked()
    }
}

internal suspend fun PhoneEngine.clearInterjectImpl(macId: String, agentKey: String): Int =
    queryInterjectImpl(macId, agentKey, clear = true).pending

internal suspend fun PhoneEngine.queryInterjectImpl(
    macId: String,
    agentKey: String,
    take: Boolean = false,
    clear: Boolean = false,
): InterjectInfo {
    val deferred = CompletableDeferred<InterjectState>()
    val key = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        val msgId = when {
            // The Mac journals the text taken by this ID. A timeout must preserve it for replay.
            take -> rt.recallIds.getOrPut(agentKey) { Bytes.newMsgId() }
            clear -> {
                rt.recallIds.remove(agentKey)
                Bytes.newMsgId()
            }
            else -> null
        }
        val key = PhoneEngine.QueryKey(macId, agentKey, msgId)
        if (key in interjectStateBoxes) throw BackendException.Unavailable("Query already pending")
        interjectStateBoxes[key] = deferred
        key
    }
    val msgId = key.clientMsgId
    try {
        val sent = if (clear) {
            sendTyped(InterjectClear.serializer(), InterjectClear(checkNotNull(msgId), agentKey), macId)
        } else {
            sendTyped(InterjectQuery.serializer(), InterjectQuery(agentKey, msgId, editable = take, take = take), macId)
        }
        if (!sent) throw BackendException.MacOffline()
        val state = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() } ?: throw BackendException.TimedOut()
        if (take) {
            mutex.withLock { macs[macId]?.recallIds?.remove(agentKey, checkNotNull(msgId)) }
            if (state.recalled == null) throw BackendException.Rejected("Recall unavailable")
        }
        return InterjectInfo(state.pending.toInt(), state.text, state.editable, state.revision, state.recalled)
    } finally {
        withContext(NonCancellable) { mutex.withLock { interjectStateBoxes.remove(key, deferred) } }
    }
}

private suspend fun PhoneEngine.onInterjectState(macId: String, state: InterjectState) {
    val key = PhoneEngine.QueryKey(macId, state.agentKey, state.clientMsgId)
    mutex.withLock {
        val deferred = interjectStateBoxes[key]
        if (state.clientMsgId != null && deferred == null) return
        macs[macId]?.agents?.let { agents ->
            agents[state.agentKey]?.let { agents[state.agentKey] = it.copy(pendingInterject = state.pending) }
        }
        deferred?.complete(state)
        publishLocked()
    }
}

// MARK: Tasks & Slot

internal suspend fun PhoneEngine.loadTaskOptionsImpl(macId: String, forceReload: Boolean, agentKind: String?) {
    val reqId = Bytes.newMsgId()
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) {
            refreshingTaskOptions.remove(macId)
            taskOptions[macId] = TaskOptionsState.Failed("Mac is offline")
            publishLocked()
            return
        }
        if (forceReload) refreshingTaskOptions.add(macId) else refreshingTaskOptions.remove(macId)
        if (taskOptions[macId] !is TaskOptionsState.Ready) taskOptions[macId] = TaskOptionsState.Loading
        taskOptionsRequests[macId] = reqId
        scheduleTimerLocked("options.$macId", config.replyTimeoutMs) {
            mutex.withLock { failOptionsLocked(macId, reqId, "timeout") }
        }
        publishLocked()
    }
    val query = TaskOptionsGet(reqId = reqId, forceReload = true.takeIf { forceReload }, agentKind = agentKind)
    if (!sendTyped(TaskOptionsGet.serializer(), query, macId)) mutex.withLock {
        failOptionsLocked(macId, reqId, "connection")
    }
}

private fun PhoneEngine.failOptionsLocked(macId: String, reqId: String, reason: String) {
    if (!taskOptionsRequests.remove(macId, reqId)) return
    cancelTimerLocked("options.$macId")
    refreshingTaskOptions.remove(macId)
    taskOptions[macId] = TaskOptionsState.Failed(reason)
    publishLocked()
}

private suspend fun PhoneEngine.onTaskOptions(macId: String, options: TaskOptions) {
    mutex.withLock {
        if (options.reqId != null && taskOptionsRequests[macId] != options.reqId) return
        if (macs[macId]?.isHandshaken != true) return
        taskOptionsRequests.remove(macId)
        cancelTimerLocked("options.$macId")
        refreshingTaskOptions.remove(macId)
        taskOptions[macId] = TaskOptionsState.Ready(options)
        publishLocked()
    }
}

internal suspend fun PhoneEngine.editTaskWorkspaceImpl(
    macId: String,
    workspaceId: String,
    op: TaskWorkspaceEditOp,
): TaskWorkspaceEditResult {
    val edit = TaskWorkspaceEdit(Bytes.newMsgId(), workspaceId, op)
    val deferred = CompletableDeferred<TaskWorkspaceEditResult>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.taskWorkspacesManage) throw BackendException.Rejected("unsupported")
        workspaceEditBoxes["$macId|${edit.clientMsgId}"] = deferred
    }
    var reloadOptions = false
    val res = try {
        if (!sendTyped(TaskWorkspaceEdit.serializer(), edit, macId)) {
            throw BackendException.MacOffline()
        }
        val reply = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        if (!reply.ok) throw BackendException.Rejected(reply.error ?: "rejected")
        mutex.withLock {
            val current = (taskOptions[macId] as? TaskOptionsState.Ready)?.options
            if (current != null && reply.workspaces != null) {
                val updatedWorkspaces = reply.workspaces!!
                val updatedHidden = reply.hiddenWorkspaces?.takeIf { it.isNotEmpty() }
                if (!current.enabled && current.blocked == "noWorkspace" && updatedWorkspaces.isNotEmpty()) {
                    reloadOptions = true
                }
                val nowBlocked = if (current.enabled && updatedWorkspaces.isEmpty()) "noWorkspace" else current.blocked
                val nowEnabled = current.enabled && updatedWorkspaces.isNotEmpty()
                taskOptions[macId] = TaskOptionsState.Ready(
                    current.copy(
                        enabled = nowEnabled,
                        blocked = nowBlocked,
                        workspaces = updatedWorkspaces,
                        hiddenWorkspaces = updatedHidden,
                    ),
                )
                publishLocked()
            }
        }
        reply
    } finally {
        mutex.withLock { workspaceEditBoxes.remove("$macId|${edit.clientMsgId}") }
    }
    if (reloadOptions) {
        loadTaskOptionsImpl(macId, forceReload = false, agentKind = null)
    }
    return res
}

private suspend fun PhoneEngine.onTaskWorkspaceEditResult(macId: String, res: TaskWorkspaceEditResult) {
    mutex.withLock {
        workspaceEditBoxes.remove("$macId|${res.clientMsgId}")?.complete(res)
    }
}

internal suspend fun PhoneEngine.browseTaskWorkspacesImpl(
    macId: String,
    dirToken: String?,
    query: String?,
): TaskWorkspaceBrowseResult {
    val req = TaskWorkspaceBrowse(
        reqId = Bytes.newMsgId(),
        dirToken = dirToken,
        query = query?.trim()?.takeIf { it.isNotEmpty() },
    )
    val deferred = CompletableDeferred<TaskWorkspaceBrowseResult>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.taskWorkspaceBrowse) throw BackendException.Rejected("unsupported")
        workspaceBrowseBoxes["$macId|${req.reqId}"] = deferred
    }
    return try {
        if (!sendTyped(TaskWorkspaceBrowse.serializer(), req, macId)) {
            throw BackendException.MacOffline()
        }
        val reply = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        if (reply.status != "ok") throw BackendException.Rejected(reply.status)
        reply
    } finally {
        mutex.withLock { workspaceBrowseBoxes.remove("$macId|${req.reqId}") }
    }
}

private suspend fun PhoneEngine.onTaskWorkspaceBrowseResult(macId: String, res: TaskWorkspaceBrowseResult) {
    mutex.withLock {
        workspaceBrowseBoxes.remove("$macId|${res.reqId}")?.complete(res)
    }
}

internal suspend fun PhoneEngine.addTaskWorkspaceImpl(
    macId: String,
    dirToken: String,
    pin: Boolean,
): TaskWorkspaceAddResult {
    val add = TaskWorkspaceAdd(Bytes.newMsgId(), dirToken, pin = true.takeIf { pin })
    val deferred = CompletableDeferred<TaskWorkspaceAddResult>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.taskWorkspaceBrowse) throw BackendException.Rejected("unsupported")
        workspaceAddBoxes["$macId|${add.clientMsgId}"] = deferred
    }
    var reloadOptions = false
    val res = try {
        if (!sendTyped(TaskWorkspaceAdd.serializer(), add, macId)) {
            throw BackendException.MacOffline()
        }
        val reply = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        if (!reply.ok) throw BackendException.Rejected(reply.error ?: "rejected")
        mutex.withLock {
            val current = (taskOptions[macId] as? TaskOptionsState.Ready)?.options
            if (current != null && reply.workspaces != null) {
                val updatedWorkspaces = reply.workspaces!!
                val updatedHidden = reply.hiddenWorkspaces?.takeIf { it.isNotEmpty() }
                if (!current.enabled && current.blocked == "noWorkspace" && updatedWorkspaces.isNotEmpty()) {
                    reloadOptions = true
                }
                taskOptions[macId] = TaskOptionsState.Ready(
                    current.copy(
                        workspaces = updatedWorkspaces,
                        hiddenWorkspaces = updatedHidden,
                    ),
                )
                publishLocked()
            }
        }
        reply
    } finally {
        mutex.withLock { workspaceAddBoxes.remove("$macId|${add.clientMsgId}") }
    }
    if (reloadOptions) {
        loadTaskOptionsImpl(macId, forceReload = false, agentKind = null)
    }
    return res
}

private suspend fun PhoneEngine.onTaskWorkspaceAddResult(macId: String, res: TaskWorkspaceAddResult) {
    mutex.withLock {
        workspaceAddBoxes.remove("$macId|${res.clientMsgId}")?.complete(res)
    }
}

internal suspend fun PhoneEngine.loadTaskSkillsImpl(macId: String, workspaceId: String, agentKind: String, forceReload: Boolean) {
    val key = TaskSkillsKey(macId, workspaceId, agentKind)
    val reqId = Bytes.newMsgId()
    mutex.withLock {
        val rt = macs[macId]
        taskSkillsRequests.put(key, reqId)?.let { cancelTimerLocked("skills.$it") }
        if (rt?.sync != PhoneEngine.SyncPhase.SYNCED || !rt.caps.taskSkills) {
            failSkillsLocked(key, reqId, if (rt?.sync == PhoneEngine.SyncPhase.SYNCED) "unsupported" else "offline")
            return
        }
        taskSkills[key] = TaskSkillsState.Loading
        scheduleTimerLocked("skills.$reqId", config.replyTimeoutMs) {
            mutex.withLock { failSkillsLocked(key, reqId, "timeout") }
        }
        publishLocked()
    }
    val query = TaskSkillsGet(reqId, workspaceId, agentKind, forceReload = true.takeIf { forceReload })
    if (!sendTyped(TaskSkillsGet.serializer(), query, macId)) mutex.withLock {
        failSkillsLocked(key, reqId, "connection")
    }
}

private fun PhoneEngine.failSkillsLocked(key: TaskSkillsKey, reqId: String, reason: String) {
    if (!taskSkillsRequests.remove(key, reqId)) return
    cancelTimerLocked("skills.$reqId")
    taskSkills[key] = TaskSkillsState.Failed(reason)
    publishLocked()
}

private suspend fun PhoneEngine.onTaskSkills(macId: String, skills: TaskSkills) {
    val key = TaskSkillsKey(macId, skills.workspaceId, skills.agentKind)
    mutex.withLock {
        if (!taskSkillsRequests.remove(key, skills.reqId)) return
        cancelTimerLocked("skills.${skills.reqId}")
        taskSkills[key] = if (skills.status == "ok") {
            TaskSkillsState.Ready(skills)
        } else {
            TaskSkillsState.Failed(skills.status)
        }
        publishLocked()
    }
}

internal suspend fun PhoneEngine.loadTaskTodosImpl(macId: String, workspaceId: String) {
    if (mutex.withLock { macs[macId]?.sync != PhoneEngine.SyncPhase.SYNCED }) return
    sendTyped(TaskTodosGet.serializer(), TaskTodosGet(workspaceId), macId)
}

private suspend fun PhoneEngine.onTaskTodos(macId: String, msg: TaskTodos) {
    mutex.withLock {
        taskTodos[EngineState.todosKey(macId, msg.workspaceId)] = msg.todos
        publishLocked()
    }
}

internal suspend fun PhoneEngine.createTaskImpl(macId: String, draft: TaskDraft, progress: (Double) -> Unit): String {
    if (draft.permission !in TaskCreate.VALID_PERMISSIONS ||
        (draft.speed != null && draft.agentKind != "codex") ||
        (draft.allowMax && draft.agentKind != "cursor")
    ) {
        throw BackendException.Invalid("invalid")
    }
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
    }
    val clientMsgId = Bytes.newMsgId()
    val uploadedIds = mutableListOf<String>()
    for ((idx, file) in draft.files.withIndex()) {
        val id = uploadImpl(macId, UploadScope(taskId = clientMsgId), file) { p ->
            progress((idx + p) / draft.files.size.coerceAtLeast(1))
        }
        uploadedIds.add(id)
    }
    val body = TaskCreate(
        clientMsgId = clientMsgId,
        workspaceId = draft.workspaceId,
        agentKind = draft.agentKind,
        permission = draft.permission,
        todoId = draft.todoId,
        text = draft.text,
        model = draft.model,
        effort = draft.effort,
        speed = draft.speed,
        allowMax = if (draft.allowMax) true else null,
        files = uploadedIds.ifEmpty { null },
        mark = draft.mark,
        skills = draft.skills,
    )
    mutex.withLock {
        taskBodies[clientMsgId] = body
        tasks.add(
            0,
            TaskProgress(
                id = clientMsgId,
                macId = macId,
                workspace = draft.workspaceName,
                agentLabel = draft.agentLabel,
                text = draft.text,
                stage = "sending",
                createdAtMs = clock.nowMs(),
                modelLabel = draft.modelLabel,
                effort = draft.effort,
                speed = draft.speed,
                attachmentNames = draft.files.map { it.name },
                skills = draft.skills,
            ),
        )
        publishLocked()
    }
    transmitTask(macId, body)
    return clientMsgId
}

internal suspend fun PhoneEngine.retryTaskImpl(id: String) {
    val (macId, body) = mutex.withLock {
        val idx = tasks.indexOfFirst { it.id == id }
        if (idx < 0) throw BackendException.UnknownRequest()
        val task = tasks[idx]
        if (!task.canRetry) return
        val savedBody = taskBodies[id] ?: throw BackendException.UnknownRequest()
        if (macs[task.macId]?.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        tasks[idx] = task.copy(stage = "sending", reason = null)
        publishLocked()
        task.macId to savedBody
    }
    transmitTask(macId, body)
}

private suspend fun PhoneEngine.transmitTask(macId: String, body: TaskCreate) {
    val task = mutex.withLock {
        tasks.firstOrNull { it.id == body.clientMsgId && it.stage == "sending" }?.also { awaitTaskLocked(it) } ?: return
    }
    if (!sendTyped(TaskCreate.serializer(), body, macId)) {
        mutex.withLock {
            failTaskLocked(task)
            publishLocked()
        }
    }
}

// The Mac can spend 60 seconds matching a launched session before reporting unmatched.
private const val TASK_MATCH_TIMEOUT_MS = 65_000L

private fun PhoneEngine.awaitTaskLocked(task: TaskProgress) {
    val timeout = if (task.stage == "sending") config.replyTimeoutMs else TASK_MATCH_TIMEOUT_MS
    scheduleTimerLocked("task.${task.id}", timeout) {
        mutex.withLock {
            failTaskLocked(task)
            publishLocked()
        }
    }
}

private fun PhoneEngine.failTaskLocked(task: TaskProgress) {
    val i = tasks.indexOfFirst { it === task }
    if (i < 0 || !task.isActive) return
    cancelTimerLocked("task.${task.id}")
    tasks[i] = when (task.stage) {
        "sending" -> task.copy(stage = "failed", reason = "connection")
        else -> task.copy(stage = "lost", reason = "connection")
    }
}

private fun taskStageRank(stage: String): Int = when (stage) {
    "sending", "lost" -> 0
    "accepted" -> 1
    "launching" -> 2
    "launched" -> 3
    else -> 4
}

private suspend fun PhoneEngine.onTaskStatus(macId: String, status: TaskStatus) {
    mutex.withLock {
        val idx = tasks.indexOfFirst { it.id == status.clientMsgId && it.macId == macId }
        if (idx < 0) return
        val current = tasks[idx]
        if (!current.canRetry && (current.isFinal || taskStageRank(status.stage) < taskStageRank(current.stage))) return
        cancelTimerLocked("task.${status.clientMsgId}")
        val agentKind = taskBodies[status.clientMsgId]?.agentKind.orEmpty()
        val loc = status.launchTarget?.let { TaskLaunchLocation.from(it, agentKind) } ?: current.launchLocation
        tasks[idx] = current.copy(
            stage = status.stage,
            reason = status.reason,
            agentKey = status.agentKey ?: current.agentKey,
            launchLocation = loc,
        )
        if (tasks[idx].isActive) awaitTaskLocked(tasks[idx])
        publishLocked()
    }
}

internal suspend fun PhoneEngine.takeSlotImpl(macId: String) {
    val deferred = CompletableDeferred<Unit>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (rt.slot?.active == true) return
        if (macId in slotBoxes) throw BackendException.Unavailable("Takeover already pending")
        slotBoxes[macId] = deferred
    }
    try {
        if (!sendTyped(SlotTake.serializer(), SlotTake(Bytes.newMsgId()), macId) && !deferred.isCompleted) {
            throw BackendException.MacOffline()
        }
        withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() } ?: throw BackendException.TimedOut()
    } finally {
        mutex.withLock { slotBoxes.remove(macId, deferred) }
    }
}

internal fun PhoneEngine.cancelPendingForMacLocked(macId: String) {
    cancelTimerLocked("snapshot.$macId")
    macs[macId]?.fetching?.clear()
    watches.keys.removeAll { it.startsWith("$macId|") }
    taskOptionsRequests[macId]?.let { failOptionsLocked(macId, it, "offline") }
    taskSkillsRequests.filterKeys { it.macId == macId }.forEach { (key, id) -> failSkillsLocked(key, id, "offline") }
    tasks.filter { it.macId == macId }.forEach { failTaskLocked(it) }
    outbox.values.filter { it.macId == macId }.forEach { failSubmissionLocked(it, "connection") }
    val error = BackendException.MacOffline()
    slotBoxes.remove(macId)?.completeExceptionally(error)
    for (key in todoListBoxes.keys.filter { it.startsWith("$macId|") }) {
        todoListBoxes.remove(key)?.forEach { it.completeExceptionally(error) }
    }
    for (key in uploadChannels.keys.filter { it.startsWith("$macId|") }) uploadChannels.remove(key)?.close(error)
    for (key in downloads.keys.filter { it.macId == macId }) downloads.remove(key)?.deferred?.completeExceptionally(error)
    val mailboxes = listOf(
        muteBoxes, sessionEditBoxes, workspaceEditBoxes, workspaceBrowseBoxes, workspaceAddBoxes,
        historySessionBoxes, historyExchangeBoxes,
    )
    for (boxes in mailboxes) {
        for (key in boxes.keys.filter { it.startsWith("$macId|") }) boxes.remove(key)?.completeExceptionally(error)
    }
    for (key in interjectStateBoxes.keys.filter { it.macId == macId }) {
        interjectStateBoxes.remove(key)?.completeExceptionally(error)
    }
}

private suspend fun PhoneEngine.onSlotState(macId: String, slot: SlotState) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        val prev = rt.slotRev
        if (prev != null && slot.rev < prev) return
        if (slot.active) slotBoxes.remove(macId)?.complete(Unit)
        rt.slotRev = slot.rev
        rt.slot = com.naituw.humaninloop.protocol.SlotInfo(slot.active, slot.autoActivation)
        publishLocked()
    }
}

// MARK: Away Mode

private suspend fun PhoneEngine.onAwayState(macId: String, away: AwayState) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        val prev = rt.awayRev
        if (prev != null && away.rev < prev) return
        rt.awayRev = away.rev
        rt.away = away
        publishLocked()
    }
}

internal suspend fun PhoneEngine.setAwayImpl(macId: String, on: Boolean, note: String?) {
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.away) throw BackendException.Rejected("unsupported")
    }
    val ok = sendTyped(AwaySet.serializer(), AwaySet(Bytes.newMsgId(), on, AwayNote.clean(note)), macId)
    if (!ok) throw BackendException.MacOffline()
}

internal suspend fun PhoneEngine.sendMuteImpl(macId: String, request: (String) -> Plain): AwayMuteResult {
    val id = Bytes.newMsgId()
    val key = "$macId|$id"
    val deferred = CompletableDeferred<AwayMuteAck>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.agentMute) throw BackendException.Rejected("unsupported")
        muteBoxes[key] = deferred
    }
    try {
        val ack = withTimeoutOrNull(config.replyTimeoutMs) {
            if (!sendPlain(request(id), macId, muteKey = key) && !deferred.isCompleted) throw BackendException.MacOffline()
            deferred.await()
        } ?: throw BackendException.TimedOut()
        if (ack.ok) return AwayMuteResult.Ok
        return when (ack.reason) {
            "blockedByPending" -> AwayMuteResult.BlockedByPending(ack.count, ack.agents.orEmpty(), ack.firstRequestId)
            "restoring" -> AwayMuteResult.Restoring
            "invalidAgent" -> AwayMuteResult.InvalidAgent
            else -> throw BackendException.Rejected(ack.reason ?: "rejected")
        }
    } finally {
        withContext(NonCancellable) { mutex.withLock { muteBoxes.remove(key) } }
    }
}

internal suspend fun PhoneEngine.setSessionAwayImpl(macId: String, sessionId: String, setting: AwaySessionSetting, note: String?) {
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.away) throw BackendException.Rejected("unsupported")
    }
    val ok = sendTyped(
        AwaySessionSet.serializer(),
        AwaySessionSet(Bytes.newMsgId(), sessionId, setting, AwayNote.clean(note)),
        macId,
    )
    if (!ok) throw BackendException.MacOffline()
}

internal suspend fun PhoneEngine.endAllAwayImpl(): Map<String, EndAwayResult> {
    val targets = mutex.withLock { macs.values.filter { it.away?.activeGlobal != null }.map { it.record.macId } }
    val results = targets.associateWith { macId ->
        val issue = mutex.withLock {
            val rt = macs[macId]
            when {
                rt?.sync != PhoneEngine.SyncPhase.SYNCED -> EndAwayResult.OFFLINE
                !rt.caps.away -> EndAwayResult.UNSUPPORTED
                else -> null
            }
        }
        issue ?: if (sendTyped(AwaySet.serializer(), AwaySet(Bytes.newMsgId(), on = false), macId)) {
            EndAwayResult.PUBLISHED
        } else {
            EndAwayResult.FAILED
        }
    }
    mutex.withLock {
        endAwayResults = results
        publishLocked()
    }
    return results
}

// MARK: Session Marks & Titles

private suspend fun PhoneEngine.onMarksState(macId: String, state: MarksState) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (!rt.caps.sessionMarks) return
        val prev = rt.marksRev
        if (prev != null && state.rev < prev) return
        rt.marksRev = state.rev
        rt.marks.clear()
        for (entry in state.marks) rt.marks[entry.key] = entry
        val meta = storage.loadMacMeta(macId)
        storage.saveMacMeta(macId, meta.copy(marks = state.marks))
        publishLocked()
    }
}

internal suspend fun PhoneEngine.editSessionMarkImpl(macId: String, agentKey: String, mark: MarkView?): MarkView? {
    val result = sendSessionEdit(macId, SessionEdit(Bytes.newMsgId(), agentKey, SessionEditOp.SET_MARK, mark = mark))
    return result.mark
}

internal suspend fun PhoneEngine.editSessionTitleImpl(macId: String, agentKey: String, title: String): SessionTitleView {
    val result = sendSessionEdit(macId, SessionEdit(Bytes.newMsgId(), agentKey, SessionEditOp.SET_TITLE, title = title))
    return result.title ?: SessionTitleView(title = title)
}

private suspend fun PhoneEngine.sendSessionEdit(macId: String, edit: SessionEdit): SessionEditResult {
    val deferred = CompletableDeferred<SessionEditResult>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.sessionMarks) throw BackendException.Rejected("unsupported")
        sessionEditBoxes["$macId|${edit.clientMsgId}"] = deferred
    }
    try {
        if (!sendTyped(SessionEdit.serializer(), edit, macId)) {
            throw BackendException.MacOffline()
        }
        val res = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        if (!res.ok) throw BackendException.Rejected(res.error ?: "rejected")
        return res
    } finally {
        mutex.withLock { sessionEditBoxes.remove("$macId|${edit.clientMsgId}") }
    }
}

private suspend fun PhoneEngine.onSessionEditResult(macId: String, res: SessionEditResult) {
    mutex.withLock {
        sessionEditBoxes.remove("$macId|${res.clientMsgId}")?.complete(res)
    }
}

// MARK: Todos

internal suspend fun PhoneEngine.todoProjectsImpl(macId: String): TodoProjects {
    val deferred = CompletableDeferred<TodoProjects>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.todos) throw BackendException.Rejected("unsupported")
        todoProjectsBoxes.getOrPut(macId) { mutableListOf() }.add(deferred)
    }
    try {
        if (!sendTyped(TodoProjectsGet.serializer(), TodoProjectsGet, macId)) {
            throw BackendException.MacOffline()
        }
        return withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
    } finally {
        mutex.withLock { todoProjectsBoxes[macId]?.remove(deferred) }
    }
}

private suspend fun PhoneEngine.onTodoProjects(macId: String, projects: TodoProjects) {
    mutex.withLock {
        todoProjectsBoxes.remove(macId)?.forEach { it.complete(projects) }
    }
}

internal suspend fun PhoneEngine.todoListImpl(macId: String, projectId: String): ProjectTodos {
    val key = "$macId|$projectId"
    val deferred = CompletableDeferred<ProjectTodos>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.todos) throw BackendException.Rejected("unsupported")
        val queue = todoListBoxes.getOrPut(key) { mutableListOf() }
        queue.add(deferred)
        if (queue.size == 1) {
            scope.launch { drainTodoListQueue(macId, projectId, key, queue) }
        }
    }
    return deferred.await()
}

// ProjectTodos has no request ID. Keep the current wire request until its reply or timeout,
// even when its caller was cancelled by a new todo.changed refresh.
private suspend fun PhoneEngine.drainTodoListQueue(
    macId: String,
    projectId: String,
    key: String,
    queue: MutableList<CompletableDeferred<ProjectTodos>>,
) {
    while (true) {
        val head = mutex.withLock {
            if (todoListBoxes[key] !== queue) return
            queue.first()
        }
        if (!sendTyped(TodoListGet.serializer(), TodoListGet(projectId), macId)) {
            head.completeExceptionally(BackendException.MacOffline())
        } else if (withTimeoutOrNull(config.replyTimeoutMs) { head.join() } == null) {
            head.completeExceptionally(BackendException.TimedOut())
        }
        mutex.withLock {
            if (todoListBoxes[key] !== queue) return
            queue.removeAt(0)
            if (queue.isEmpty()) {
                todoListBoxes.remove(key)
                return
            }
        }
    }
}

private suspend fun PhoneEngine.onProjectTodos(macId: String, list: ProjectTodos) {
    mutex.withLock { todoListBoxes["$macId|${list.id}"]?.firstOrNull()?.complete(list) }
}

internal suspend fun PhoneEngine.todoApplyImpl(macId: String, operation: TodoOperation): TodoAck {
    if (operation.op !in TodoOperation.VALID_OPS) {
        throw BackendException.Invalid("unsupported")
    }
    val deferred = CompletableDeferred<TodoAck>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.todos) throw BackendException.Rejected("unsupported")
        todoAckBoxes[operation.clientMsgId] = deferred
    }
    try {
        if (!sendTyped(TodoOperation.serializer(), operation, macId)) {
            throw BackendException.MacOffline()
        }
        return withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
    } finally {
        mutex.withLock { todoAckBoxes.remove(operation.clientMsgId) }
    }
}

private suspend fun PhoneEngine.onTodoAck(ack: TodoAck) {
    mutex.withLock { todoAckBoxes.remove(ack.clientMsgId)?.complete(ack) }
}

internal suspend fun PhoneEngine.todoDetailImpl(macId: String, todoId: String): TodoDetail {
    val key = "$macId|$todoId"
    val deferred = CompletableDeferred<TodoDetail>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.messageRefs) throw BackendException.Rejected("unsupported")
        todoDetailBoxes.getOrPut(key) { mutableListOf() }.add(deferred)
    }
    try {
        if (!sendTyped(TodoGet.serializer(), TodoGet(todoId), macId)) {
            throw BackendException.MacOffline()
        }
        return withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
    } finally {
        mutex.withLock { todoDetailBoxes[key]?.remove(deferred) }
    }
}

private suspend fun PhoneEngine.onTodoDetail(macId: String, detail: TodoDetail) {
    val key = "$macId|${detail.todoId}"
    mutex.withLock { todoDetailBoxes.remove(key)?.forEach { it.complete(detail) } }
}

internal suspend fun PhoneEngine.todoWatchImpl(macId: String, on: Boolean) {
    val shouldSend = mutex.withLock {
        if (on) wantedTodoWatches.add(macId) else wantedTodoWatches.remove(macId)
        val rt = macs[macId]
        rt != null && rt.sync == PhoneEngine.SyncPhase.SYNCED && rt.caps.todos && uiForeground
    }
    if (shouldSend) {
        sendTyped(TodoWatch.serializer(), TodoWatch(on), macId)
    }
}

// MARK: Session History & Pictures

internal suspend fun PhoneEngine.sessionHistoryImpl(
    macId: String,
    agentKey: String,
    beforeMs: Long,
    beforeId: String?,
    limit: Int,
): SessionHistory {
    val deferred = CompletableDeferred<SessionHistory>()
    val (reqId, req) = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.sessionHistory) throw BackendException.Rejected("unsupported")
        seqCounter += 1L
        val id = "h$seqCounter"
        historySessionBoxes["$macId|$id"] = deferred
        id to SessionHistoryGet(
            reqId = id,
            agentKey = agentKey,
            beforeMs = beforeMs,
            beforeId = beforeId,
            limit = limit.coerceIn(1, Wire.SESSION_HISTORY_PAGE_MAX),
            pictures = rt.caps.historyPictures,
            inlineAssets = rt.caps.inlineAssets,
            refs = rt.caps.messageRefs,
        )
    }
    try {
        if (!sendTyped(SessionHistoryGet.serializer(), req, macId)) {
            throw BackendException.MacOffline()
        }
        return withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
    } finally {
        mutex.withLock { historySessionBoxes.remove("$macId|$reqId") }
    }
}

private suspend fun PhoneEngine.onSessionHistory(macId: String, page: SessionHistory) {
    mutex.withLock {
        val waiter = historySessionBoxes.remove("$macId|${page.reqId}") ?: return
        if (page.titleHistory.isNotEmpty()) {
            storage.saveTitleTimeline(macId, page.agentKey, page.titleHistory)
        }
        waiter.complete(page)
    }
}

internal suspend fun PhoneEngine.sessionExchangeImpl(macId: String, id: String): SessionExchange? {
    val deferred = CompletableDeferred<HistoryExchange>()
    val (reqId, req) = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        if (!rt.caps.historyPictures) throw BackendException.Rejected("unsupported")
        seqCounter += 1L
        val rid = "x$seqCounter"
        historyExchangeBoxes["$macId|$rid"] = deferred
        rid to HistoryExchangeGet(
            reqId = rid,
            id = id,
            inlineAssets = rt.caps.inlineAssets,
            refs = rt.caps.messageRefs,
        )
    }
    try {
        if (!sendTyped(HistoryExchangeGet.serializer(), req, macId)) {
            throw BackendException.MacOffline()
        }
        val reply = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        return reply.item
    } finally {
        mutex.withLock { historyExchangeBoxes.remove("$macId|$reqId") }
    }
}

private suspend fun PhoneEngine.onHistoryExchange(macId: String, reply: HistoryExchange) {
    mutex.withLock {
        historyExchangeBoxes.remove("$macId|${reply.reqId}")?.complete(reply)
    }
}

// MARK: Assets, HTML Block Dedup, Links & Uploads

internal suspend fun PhoneEngine.attachmentLinkImpl(
    macId: String,
    assetId: String,
    refKey: String,
    image: Boolean,
): AssetRef {
    val deferred = CompletableDeferred<AssetLink>()
    val reqId = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        val supported = if (image) rt.caps.attachmentImages else rt.caps.attachmentLinks
        if (!supported) throw BackendException.Rejected("unsupported")
        seqCounter += 1L
        val rid = "lnk$seqCounter"
        assetLinkBoxes[rid] = deferred
        rid
    }
    try {
        if (!sendTyped(AssetLinkGet.serializer(), AssetLinkGet(reqId, assetId, refKey, image), macId)) {
            throw BackendException.MacOffline()
        }
        val reply = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        return reply.asset ?: throw BackendException.Rejected(reply.reason ?: "notFound")
    } finally {
        mutex.withLock { assetLinkBoxes.remove(reqId) }
    }
}

private suspend fun PhoneEngine.onAssetLink(link: AssetLink) {
    mutex.withLock { assetLinkBoxes.remove(link.reqId)?.complete(link) }
}

internal suspend fun PhoneEngine.downloadImpl(
    macId: String,
    asset: AssetRef,
    wantPreview: Boolean,
    progress: (Double) -> Unit,
): ViewableAsset {
    if (asset.tooLarge) throw BackendException.TooLarge()
    if (asset.gone) throw BackendException.Unavailable("gone")

    // Check original cache first: an already-downloaded original satisfies both viewing and export.
    storage.getCachedAsset(macId, asset.assetId, asset.sha256, preview = false)?.let { cachedOriginal ->
        progress(1.0)
        return ViewableAsset(cachedOriginal, isPreview = false)
    }

    val (usePreview, useHtmlBlocks) = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        val canPreview = wantPreview && config.supportsAvifPreview && rt.caps.assetPreview && asset.preview
        val isHtml = asset.mime == "text/html"
        val canHtml = !canPreview && rt.takesBinary && rt.caps.htmlBlocks && isHtml && asset.size > Wire.ASSET_CHUNK_BYTES
        canPreview to canHtml
    }

    if (usePreview) {
        storage.getCachedAsset(macId, asset.assetId, asset.sha256, preview = true)?.let { cachedPreview ->
            progress(1.0)
            return ViewableAsset(cachedPreview, isPreview = true)
        }
    }

    val variant = if (usePreview) "preview" else null
    val key = PhoneEngine.DownloadKey(macId, asset.assetId, variant)
    val (active, isOwner) = mutex.withLock {
        val existing = downloads[key]
        if (existing != null) {
            existing to false
        } else {
            val dl = PhoneEngine.ActiveDownload(
                key = key,
                asset = asset,
                deferred = CompletableDeferred(),
                progress = progress,
                htmlDownload = if (useHtmlBlocks) HtmlDownload() else null,
            )
            downloads[key] = dl
            dl to true
        }
    }

    if (isOwner) {
        val html = active.htmlDownload
        val ok = if (html != null) {
            val req = html.nextRequest(asset.assetId)
            sendTyped(com.naituw.humaninloop.protocol.HtmlGet.serializer(), req, macId)
        } else {
            sendTyped(
                AssetGet.serializer(),
                AssetGet(assetId = asset.assetId, from = 0L, count = Wire.MAX_ASSET_CHUNKS_PER_GET.toLong(), variant = variant),
                macId,
            )
        }
        if (!ok) {
            mutex.withLock { downloads.entries.removeAll { it.value === active } }
            active.deferred.completeExceptionally(BackendException.MacOffline())
        }
    }

    return withTimeoutOrNull(60_000L) { active.deferred.await() }
        ?: run {
            mutex.withLock { downloads.entries.removeAll { it.value === active } }
            throw BackendException.TimedOut()
        }
}

private suspend fun PhoneEngine.onAssetChunk(macId: String, chunk: AssetChunk, blobBytes: ByteArray?) {
    val rawBytes = blobBytes ?: Bytes.b64uDecode(chunk.data) ?: return
    var nextWindow: AssetGet? = null
    mutex.withLock {
        val requestedVariant = if (chunk.variant == "preview") "preview" else null
        var dl = downloads[PhoneEngine.DownloadKey(macId, chunk.assetId, requestedVariant)]
        // Mac may answer a preview request with variant="original" fallback!
        if (dl == null && chunk.variant == "original") {
            val previewKey = PhoneEngine.DownloadKey(macId, chunk.assetId, "preview")
            val previewDl = downloads.remove(previewKey)
            if (previewDl != null) {
                previewDl.resolvedVariant = "original"
                downloads[PhoneEngine.DownloadKey(macId, chunk.assetId, null)] = previewDl
                dl = previewDl
            }
        }
        if (dl == null) return

        if (chunk.index == 0L) {
            dl.expectedSha256 = chunk.sha256
            dl.expectedSize = chunk.size
            dl.totalChunks = chunk.total
        }
        dl.chunks[chunk.index] = rawBytes
        val total = dl.totalChunks ?: chunk.total
        dl.progress(if (total > 0L) dl.chunks.size.toDouble() / total.toDouble() else 1.0)

        if (dl.chunks.size.toLong() >= total) {
            val out = ByteArrayOutputStream()
            for (i in 0L until total) {
                val part = dl.chunks[i]
                if (part == null) {
                    dl.deferred.completeExceptionally(BackendException.Unavailable("incomplete"))
                    downloads.entries.removeAll { it.value === dl }
                    return
                }
                out.write(part)
            }
            val bytes = out.toByteArray()
            val expectedHash = dl.expectedSha256
            if (expectedHash != null && Bytes.sha256Hex(bytes) != expectedHash) {
                dl.deferred.completeExceptionally(BackendException.Unavailable("hash mismatch"))
                downloads.entries.removeAll { it.value === dl }
                return
            }
            val isPreview = dl.resolvedVariant == "preview"
            finishDownloadLocked(dl, bytes, isPreview)
        } else if (chunk.index + 1L >= dl.nextFrom + Wire.MAX_ASSET_CHUNKS_PER_GET.toLong()) {
            val nextFrom = dl.chunks.size.toLong()
            if (nextFrom > dl.nextFrom && nextFrom < total) {
                dl.nextFrom = nextFrom
                val remaining = (total - nextFrom).coerceAtMost(Wire.MAX_ASSET_CHUNKS_PER_GET.toLong())
                nextWindow = AssetGet(
                    assetId = chunk.assetId,
                    from = nextFrom,
                    count = remaining,
                    variant = if (dl.resolvedVariant == "preview") "preview" else null,
                )
            }
        }
    }
    nextWindow?.let { sendAssetWindow(macId, it) }
}

private suspend fun PhoneEngine.onHtmlChunk(macId: String, chunk: HtmlChunk, blobBytes: ByteArray?) {
    val rawBytes = blobBytes ?: return
    var nextReq: com.naituw.humaninloop.protocol.HtmlGet? = null
    mutex.withLock {
        val key = PhoneEngine.DownloadKey(macId, chunk.assetId, null)
        val dl = downloads[key] ?: return
        val htmlDl = dl.htmlDownload ?: return
        try {
            when (val step = htmlDl.receive(chunk, rawBytes, macId, storage)) {
                HtmlDownload.Step.Waiting -> Unit
                is HtmlDownload.Step.More -> {
                    dl.progress(step.progress)
                    nextReq = htmlDl.nextRequest(chunk.assetId)
                }
                is HtmlDownload.Step.Complete -> {
                    dl.progress(1.0)
                    finishDownloadLocked(dl, step.bytes, false, step.manifest, step.sha256Hex)
                }
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            downloads.remove(key)
            dl.deferred.completeExceptionally(BackendException.Unavailable(error.message ?: "Invalid HTML asset"))
        }
    }
    nextReq?.let { request ->
        scope.launch {
            if (!sendTyped(com.naituw.humaninloop.protocol.HtmlGet.serializer(), request, macId)) {
                onAssetError(macId, AssetError(chunk.assetId, "connection"))
            }
        }
    }
}

private fun PhoneEngine.finishDownloadLocked(
    dl: PhoneEngine.ActiveDownload,
    bytes: ByteArray,
    preview: Boolean,
    manifest: ByteArray? = null,
    hash: String? = null,
) {
    downloads.entries.removeAll { it.value === dl }
    val (macId, assetId) = dl.key
    try {
        val file = storage.saveCachedAsset(macId, assetId, dl.asset.sha256 ?: hash, preview, bytes)
        if (manifest != null) storage.recordHtmlManifest(macId, assetId, manifest, bytes)
        dl.deferred.complete(ViewableAsset(file, preview))
    } catch (error: Exception) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        dl.deferred.completeExceptionally(BackendException.Unavailable(error.message ?: "Cannot cache attachment"))
    }
}

private fun PhoneEngine.sendAssetWindow(macId: String, request: AssetGet) {
    scope.launch {
        if (!sendTyped(AssetGet.serializer(), request, macId)) {
            onAssetError(macId, AssetError(request.assetId, "connection"))
        }
    }
}

private suspend fun PhoneEngine.onAssetError(macId: String, err: AssetError) {
    var fallbackAssetGet: AssetGet? = null
    mutex.withLock {
        val originalKey = PhoneEngine.DownloadKey(macId, err.assetId, null)
        val htmlDl = downloads[originalKey]
        if (err.reason == "changed" && htmlDl?.htmlDownload != null) {
            htmlDl.htmlDownload = null
            htmlDl.chunks.clear()
            htmlDl.nextFrom = 0L
            fallbackAssetGet = AssetGet(
                assetId = err.assetId,
                from = 0L,
                count = Wire.MAX_ASSET_CHUNKS_PER_GET.toLong(),
                variant = null,
            )
            return@withLock
        }
        val matching = downloads.entries.filter { it.key.macId == macId && it.key.assetId == err.assetId }
        val error = if (err.reason == "tooLarge") BackendException.TooLarge() else BackendException.Unavailable(err.reason)
        for ((k, dl) in matching) {
            downloads.remove(k)
            dl.deferred.completeExceptionally(error)
        }
    }
    fallbackAssetGet?.let { sendAssetWindow(macId, it) }
}

internal suspend fun PhoneEngine.uploadImpl(
    macId: String,
    scope: UploadScope,
    source: UploadSource,
    progress: (Double) -> Unit,
): String {
    if (source.data.isEmpty() || source.data.size > Wire.MAX_ASSET_BYTES) throw BackendException.TooLarge()
    val (p2mKey, takesBinary, topic) = mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        val broker = activeBrokerSettingsLocked() ?: throw BackendException.MacOffline()
        Triple(rt.record.p2mKey, rt.takesBinary, Wire.topicUp(broker.username, macId))
    }

    val uploadId = source.uploadId
    val key = "$macId|$uploadId"
    val totalChunks = maxOf(1L, ((source.data.size.toLong() + Wire.ASSET_CHUNK_BYTES - 1L) / Wire.ASSET_CHUNK_BYTES))
    val sha256 = Bytes.sha256Hex(source.data)
    val begin = UploadBegin(
        uploadId = uploadId,
        name = source.name,
        mime = source.mime,
        size = source.data.size.toLong(),
        chunks = totalChunks,
        sha256 = sha256,
        scope = scope,
    )

    fun mapUploadError(ack: UploadAck): BackendException = when (ack.reason) {
        "tooLarge" -> BackendException.TooLarge()
        "gone" -> BackendException.UnknownRequest()
        else -> BackendException.Rejected(ack.reason ?: "upload error")
    }

    val channel = Channel<UploadAck>(Channel.UNLIMITED)
    mutex.withLock {
        if (key in uploadChannels) throw BackendException.Unavailable("Upload already in progress")
        uploadChannels[key] = channel
    }

    suspend fun awaitAck(): UploadAck {
        return withTimeoutOrNull(config.replyTimeoutMs) {
            try {
                channel.receive()
            } catch (e: BackendException) {
                throw e
            } catch (_: kotlinx.coroutines.channels.ClosedReceiveChannelException) {
                throw BackendException.MacOffline()
            }
        } ?: throw BackendException.TimedOut()
    }

    var completed = false
    try {
        if (!sendTyped(UploadBegin.serializer(), begin, macId)) {
            throw BackendException.MacOffline()
        }
        val begun = awaitAck()
        if (begun.status == "error") throw mapUploadError(begun)
        if (begun.status == "complete") {
            progress(1.0)
            completed = true
            return uploadId
        }

        // Send windows of up to UPLOAD_ACK_EVERY_CHUNKS (4) chunks before awaiting upload.ack,
        // matching `src-tauri/src/ios/gateway/assets.rs` and `AHCore/PhoneEngine+Transfers.swift`.
        var nextIndex = begun.nextIndex
        var sinceAck = (nextIndex % Wire.UPLOAD_ACK_EVERY_CHUNKS).toInt()
        while (nextIndex < totalChunks) {
            val start = (nextIndex * Wire.ASSET_CHUNK_BYTES).toInt()
            val end = minOf(source.data.size, start + Wire.ASSET_CHUNK_BYTES)
            val slice = if (start < end) source.data.copyOfRange(start, end) else ByteArray(0)
            val chunkWire = WireCodec.sealUploadChunk(
                uploadId = uploadId,
                index = nextIndex,
                rawBytes = slice,
                nowMs = clock.nowMs(),
                key = p2mKey,
                scope = EnvelopeScope.Topic(topic),
                sender = storage.phoneId(),
                peerSupportsBinary = takesBinary,
            )
            if (!connection.publish(topic, chunkWire, retain = false)) {
                throw BackendException.MacOffline()
            }
            classifyAsset(true, chunkWire.size)
            nextIndex += 1L
            sinceAck += 1
            progress(minOf(0.98, nextIndex.toDouble() / totalChunks.toDouble()))

            if (sinceAck >= Wire.UPLOAD_ACK_EVERY_CHUNKS || nextIndex == totalChunks) {
                val ack = awaitAck()
                if (ack.status == "error") throw mapUploadError(ack)
                if (ack.status == "complete") break
                nextIndex = ack.nextIndex
                sinceAck = (nextIndex % Wire.UPLOAD_ACK_EVERY_CHUNKS).toInt()
            }
        }
        progress(1.0)
        completed = true
        return uploadId
    } catch (e: kotlinx.coroutines.CancellationException) {
        if (!completed) withContext(NonCancellable) {
            if (!sendTyped(UploadCancel.serializer(), UploadCancel(uploadId), macId)) {
                e.addSuppressed(BackendException.MacOffline())
            }
        }
        throw e
    } finally {
        withContext(NonCancellable) {
            mutex.withLock { uploadChannels.remove(key, channel) }
            channel.close()
        }
    }
}

private suspend fun PhoneEngine.onUploadAck(macId: String, ack: UploadAck) {
    mutex.withLock { uploadChannels["$macId|${ack.uploadId}"]?.trySend(ack) }
}

// MARK: Traffic Ledger Sync

private suspend fun PhoneEngine.onTrafficSync(macId: String, sync: TrafficSync) {
    val replyNeeded = mutex.withLock {
        storage.mergeRemoteTraffic(sync.records)
        trafficChanged()
        publishLocked()
        sync.want
    }
    if (replyNeeded) {
        scope.launch { flushTrafficIfDue(macId, want = false, force = true) }
    }
}

internal suspend fun PhoneEngine.refreshTrafficImpl() {
    persistTraffic()
    val targets = mutex.withLock {
        val now = clock.nowMs()
        macs.values
            .filter { it.sync == PhoneEngine.SyncPhase.SYNCED && it.caps.trafficUsage }
            .filter { (trafficAskedAtMs[it.record.macId] ?: 0L) + 60_000L <= now }
            .map {
                trafficAskedAtMs[it.record.macId] = now
                it.record.macId
            }
    }
    for (macId in targets) {
        flushTrafficIfDue(macId, want = true, force = true)
    }
}

internal suspend fun PhoneEngine.flushTrafficIfDue(macId: String, want: Boolean, force: Boolean = false) {
    val syncBody = mutex.withLock {
        val host = activeBrokerSettingsLocked()?.host ?: return
        val now = clock.nowMs()
        val lastSent = trafficSentAtMs[macId]
        if (!force && lastSent != null && now - lastSent < config.trafficIntervalMs) return
        trafficSentAtMs[macId] = now
        val records = storage.trafficRecordsForBroker(host, utcMonth(now))
        TrafficSync(records = records, want = want)
    }
    sendTyped(TrafficSync.serializer(), syncBody, macId)
}
