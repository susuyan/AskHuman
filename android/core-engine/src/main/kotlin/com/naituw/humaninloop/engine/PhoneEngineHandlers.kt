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
import com.naituw.humaninloop.protocol.AwaySessionSet
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.AwaySet
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.ConfirmAck
import com.naituw.humaninloop.protocol.ConfirmDecide
import com.naituw.humaninloop.protocol.DeviceIcon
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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream

// Inbound wire message dispatch and outbound domain operations for PhoneEngine.

internal suspend fun PhoneEngine.dispatchMacMessage(macId: String, plain: Plain, blobBytes: ByteArray?) {
    try {
        when (plain.t) {
            HelloAck.TYPE -> onHelloAck(macId, plain.body(HelloAck.serializer(), HelloAck.TYPE))
            ErrorBody.TYPE -> onError(macId, plain.body(ErrorBody.serializer(), ErrorBody.TYPE))
            Ping.TYPE -> {
                val ping = plain.body(Ping.serializer(), Ping.TYPE)
                sendTyped(Pong.serializer(), Pong(ping.t), macId)
            }
            Pong.TYPE -> Unit
            MacInfo.TYPE -> onMacInfo(macId, plain.body(MacInfo.serializer(), MacInfo.TYPE))
            Unpaired.TYPE -> removeMacLocally(macId, notifyEvent = true)
            PushState.TYPE -> {
                val ps = plain.body(PushState.serializer(), PushState.TYPE)
                mutex.withLock {
                    macs[macId]?.pushStatus = ps.status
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
            TaskSkills.TYPE -> onTaskSkills(macId, plain.body(TaskSkills.serializer(), TaskSkills.TYPE))
            TaskTodos.TYPE -> onTaskTodos(macId, plain.body(TaskTodos.serializer(), TaskTodos.TYPE))
            TaskStatus.TYPE -> onTaskStatus(macId, plain.body(TaskStatus.serializer(), TaskStatus.TYPE))
            SlotState.TYPE -> onSlotState(macId, plain.body(SlotState.serializer(), SlotState.TYPE))

            AwayState.TYPE -> onAwayState(macId, plain.body(AwayState.serializer(), AwayState.TYPE))
            MarksState.TYPE -> onMarksState(macId, plain.body(MarksState.serializer(), MarksState.TYPE))
            SessionEditResult.TYPE -> onSessionEditResult(plain.body(SessionEditResult.serializer(), SessionEditResult.TYPE))

            TodoProjects.TYPE -> onTodoProjects(macId, plain.body(TodoProjects.serializer(), TodoProjects.TYPE))
            ProjectTodos.TYPE -> onProjectTodos(macId, plain.body(ProjectTodos.serializer(), ProjectTodos.TYPE))
            TodoAck.TYPE -> onTodoAck(plain.body(TodoAck.serializer(), TodoAck.TYPE))
            TodoDetail.TYPE -> onTodoDetail(macId, plain.body(TodoDetail.serializer(), TodoDetail.TYPE))
            TodoChanged.TYPE -> {
                val msg = plain.body(TodoChanged.serializer(), TodoChanged.TYPE)
                emitEvent(EngineEvent.TodoChangedEvent(macId, msg.rev))
            }

            SessionHistory.TYPE -> onSessionHistory(macId, plain.body(SessionHistory.serializer(), SessionHistory.TYPE))
            HistoryExchange.TYPE -> onHistoryExchange(plain.body(HistoryExchange.serializer(), HistoryExchange.TYPE))

            AssetLink.TYPE -> onAssetLink(plain.body(AssetLink.serializer(), AssetLink.TYPE))
            AssetChunk.TYPE -> onAssetChunk(macId, plain.body(AssetChunk.serializer(), AssetChunk.TYPE), blobBytes)
            HtmlChunk.TYPE -> onHtmlChunk(macId, plain.body(HtmlChunk.serializer(), HtmlChunk.TYPE), blobBytes)
            AssetError.TYPE -> onAssetError(macId, plain.body(AssetError.serializer(), AssetError.TYPE))
            UploadAck.TYPE -> onUploadAck(plain.body(UploadAck.serializer(), UploadAck.TYPE))

            TrafficSync.TYPE -> onTrafficSync(macId, plain.body(TrafficSync.serializer(), TrafficSync.TYPE))
        }
    } catch (_: EnvelopeException) {
        // Ignore malformed bodies from peer without tearing down the session.
    }
}

// MARK: Handshake & Lifecycle Inbound

private suspend fun PhoneEngine.onHelloAck(macId: String, ack: HelloAck) {
    val postHelloActions: Pair<String, Boolean>? = mutex.withLock {
        val rt = macs[macId] ?: return
        if (!rt.awaitsHelloAck(ack.nonce)) return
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
        if (rt.record != prevRecord) storage.savePairing(rt.record)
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
        }
    }
}

private suspend fun PhoneEngine.onError(macId: String, err: ErrorBody) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (err.code == "clock_skew" && (rt.awaitsHelloAck(err.ref) || err.ref.isEmpty())) {
            rt.clockSkew = true
            publishLocked()
        }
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

private suspend fun PhoneEngine.onInboxSnapshot(macId: String, snap: InboxSnapshot) {
    val fetchIds = mutableListOf<String>()
    val replayOutbox = mutableListOf<StoredOutboxItem>()
    mutex.withLock {
        val rt = macs[macId] ?: return
        if (rt.epoch != snap.epoch) return
        rt.inboxRev = snap.rev
        rt.sync = PhoneEngine.SyncPhase.SYNCED
        rt.lastSeenAtMs = clock.nowMs()
        removedForNowIds.removeAll { it.startsWith("$macId|") }

        val inlineById = snap.inlineViews.associateBy { it.id }
        val presentIds = HashSet<String>(snap.items.size)

        for (summary in snap.items) {
            val key = InboxItem.key(macId, summary.id)
            presentIds.add(key)
            val inlineView = inlineById[summary.id]
            val existing = requests[key]
            if (existing != null) {
                val hashChanged = existing.summary.contentHash != summary.contentHash
                existing.summary = summary
                if (inlineView != null) {
                    existing.view = inlineView
                } else if (hashChanged) {
                    existing.view = null
                }
                if (existing.view == null && rt.fetching.add(summary.id)) {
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
                )
                requests[key] = runtime
                if (inlineView == null && rt.fetching.add(summary.id)) {
                    fetchIds.add(summary.id)
                }
                storage.saveCachedRequest(
                    StoredCachedRequest(macId, summary.id, summary, inlineView, runtime.receivedAtMs, true),
                )
            }
        }

        // Remove requests that are no longer pending on this Mac.
        val toRemove = requests.keys.filter { it.startsWith("$macId|") && it !in presentIds }
        for (k in toRemove) {
            val removed = requests.remove(k)
            if (removed != null) {
                storage.deleteCachedRequest(macId, removed.requestId)
                val deadOutbox = outbox.values.filter { it.macId == macId && it.subject == removed.requestId }
                for (o in deadOutbox) {
                    outbox.remove(o.clientMsgId)
                    storage.deleteOutboxItem(o.clientMsgId)
                    cancelTimerLocked("ack.${o.clientMsgId}")
                }
            }
        }

        // Replay durable outbox submissions whose request is still pending.
        for (item in outbox.values) {
            val reqKey = InboxItem.key(macId, item.subject)
            if (item.macId == macId && reqKey in presentIds) {
                requests[reqKey]?.state = RequestState.Sending(item.clientMsgId, item.createdAtMs)
                requests[reqKey]?.submissionAction = item.action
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
    }

    ensureForegroundPresence()
    for (reqId in fetchIds) {
        sendTyped(RequestGet.serializer(), RequestGet(reqId), macId)
    }
    for (item in replayOutbox) {
        transmitOutboxItem(item)
    }
}

private suspend fun PhoneEngine.onRequestNew(macId: String, msg: RequestNew) {
    var needResync = false
    var needAck = false
    var needFull = false
    var arriveEvent: EngineEvent.RequestArrived? = null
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
            ).also { requests[key] = it }
        }
        storage.saveCachedRequest(
            StoredCachedRequest(macId, view.id, summary, runtime.view, runtime.receivedAtMs, runtime.unread),
        )
        if (rt.ackSent.add(view.id)) needAck = true
        if (!msg.full && runtime.view == null && rt.fetching.add(view.id)) needFull = true
        arriveEvent = EngineEvent.RequestArrived(
            macId = macId,
            requestId = view.id,
            glowOnly = view.isQuietNote,
            observedMonoMs = clock.monoMs(),
            inBackgroundService = !uiForeground && serviceActive,
        )
        publishLocked()
    }
    if (needResync) {
        sendTyped(Resync.serializer(), Resync("inbox"), macId)
        return
    }
    if (needAck) sendTyped(RequestAck.serializer(), RequestAck(msg.request.id), macId)
    if (needFull) sendTyped(RequestGet.serializer(), RequestGet(msg.request.id), macId)
    arriveEvent?.let { emitEvent(it) }
}

private suspend fun PhoneEngine.onRequestFull(macId: String, msg: RequestFull) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        rt.fetching.remove(msg.request.id)
        val key = InboxItem.key(macId, msg.request.id)
        val existing = requests[key] ?: return
        existing.view = msg.request
        storage.saveCachedRequest(
            StoredCachedRequest(macId, existing.requestId, existing.summary, msg.request, existing.receivedAtMs, existing.unread),
        )
        publishLocked()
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
        val key = InboxItem.key(macId, msg.requestId)
        removedForNowIds.remove(key)
        val removed = requests.remove(key)
        storage.deleteCachedRequest(macId, msg.requestId)
        val matchingOutbox = outbox.values.filter { it.macId == macId && it.subject == msg.requestId }
        val summaryText = matchingOutbox.firstNotNullOfOrNull { it.answerSummary }
        for (o in matchingOutbox) {
            outbox.remove(o.clientMsgId)
            storage.deleteOutboxItem(o.clientMsgId)
            cancelTimerLocked("ack.${o.clientMsgId}")
        }
        val outcome = HistoryOutcome.fromWire(msg.how)
        if (removed?.view != null) {
            storage.appendHistory(
                HistoryEntry(
                    id = key,
                    macId = macId,
                    macName = rt.record.displayName,
                    request = removed.view!!,
                    outcome = outcome,
                    answeredBy = msg.by,
                    answeredAtMs = clock.nowMs(),
                    answerSummary = summaryText,
                ),
            )
            historyRevision += 1
        }
        event = EngineEvent.RequestFinished(macId, msg.requestId, outcome, msg.by)
        publishLocked()
    }
    if (needResync) {
        sendTyped(Resync.serializer(), Resync("inbox"), macId)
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
        outbox[clientMsgId] = outItem
        storage.saveOutboxItem(outItem)
        req.state = RequestState.Sending(clientMsgId, nowMs)
        req.submissionAction = action
        req.unread = false
        publishLocked()
        outItem
    }
    transmitOutboxItem(item)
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
        outbox[clientMsgId] = outItem
        storage.saveOutboxItem(outItem)
        req.state = RequestState.Sending(clientMsgId, nowMs)
        req.submissionAction = null
        req.unread = false
        publishLocked()
        outItem
    }
    transmitOutboxItem(item)
    return item.clientMsgId
}

internal suspend fun PhoneEngine.transmitOutboxItem(item: StoredOutboxItem) {
    mutex.withLock {
        scheduleTimerLocked("ack.${item.clientMsgId}", config.replyTimeoutMs) {
            onOutboxAckTimedOut(item.clientMsgId)
        }
    }
    val sent = when (item.kind) {
        StoredOutboxItem.Kind.ANSWER -> {
            val body = AhJson.decodeFromString(AnswerSubmit.serializer(), item.payloadJson)
            sendTyped(AnswerSubmit.serializer(), body, item.macId)
        }
        StoredOutboxItem.Kind.CONFIRM -> {
            val body = AhJson.decodeFromString(ConfirmDecide.serializer(), item.payloadJson)
            sendTyped(ConfirmDecide.serializer(), body, item.macId)
        }
    }
    if (!sent) {
        onOutboxAckTimedOut(item.clientMsgId)
    }
}

private suspend fun PhoneEngine.onOutboxAckTimedOut(clientMsgId: String) {
    var failedEvent: EngineEvent.SubmissionFailed? = null
    mutex.withLock {
        val item = outbox[clientMsgId] ?: return
        val req = requests[InboxItem.key(item.macId, item.subject)] ?: return
        if (req.state.submissionId == clientMsgId) {
            req.state = RequestState.Failed(clientMsgId, "timeout")
            failedEvent = EngineEvent.SubmissionFailed(item.macId, item.subject, "timeout")
            publishLocked()
        }
    }
    failedEvent?.let { emitEvent(it) }
}

internal suspend fun PhoneEngine.retrySubmissionImpl(clientMsgId: String) {
    val item = mutex.withLock {
        val existing = outbox[clientMsgId] ?: throw BackendException.UnknownRequest()
        val rt = macs[existing.macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        requests[InboxItem.key(existing.macId, existing.subject)]?.state =
            RequestState.Sending(clientMsgId, clock.nowMs())
        publishLocked()
        existing
    }
    transmitOutboxItem(item)
}

internal suspend fun PhoneEngine.discardSubmissionImpl(clientMsgId: String) {
    mutex.withLock {
        cancelTimerLocked("ack.$clientMsgId")
        val item = outbox.remove(clientMsgId) ?: return
        storage.deleteOutboxItem(clientMsgId)
        val req = requests[InboxItem.key(item.macId, item.subject)]
        if (req != null && req.state.submissionId == clientMsgId) {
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
    handleSubmissionAck(macId, ack.clientMsgId, ack.requestId, ack.status, ack.reason)
}

private suspend fun PhoneEngine.onConfirmAck(macId: String, ack: ConfirmAck) {
    handleSubmissionAck(macId, ack.clientMsgId, ack.requestId, ack.status, ack.reason)
}

private suspend fun PhoneEngine.handleSubmissionAck(
    macId: String,
    clientMsgId: String,
    requestId: String,
    status: String,
    reason: String?,
) {
    var failedEvent: EngineEvent.SubmissionFailed? = null
    mutex.withLock {
        cancelTimerLocked("ack.$clientMsgId")
        val item = outbox.remove(clientMsgId)
        storage.deleteOutboxItem(clientMsgId)
        val key = InboxItem.key(macId, requestId)
        val req = requests[key]
        when (status) {
            "accepted" -> {
                if (req?.view != null) {
                    val macName = macs[macId]?.record?.displayName ?: macId
                    val outcome = if (item?.action == "cancel") HistoryOutcome.CANCELLED else HistoryOutcome.ANSWERED
                    storage.appendHistory(
                        HistoryEntry(
                            id = key,
                            macId = macId,
                            macName = macName,
                            request = req.view!!,
                            outcome = outcome,
                            answeredAtMs = clock.nowMs(),
                            answerSummary = item?.answerSummary,
                        ),
                    )
                    historyRevision += 1
                }
                requests.remove(key)
                storage.deleteCachedRequest(macId, requestId)
            }
            "lost", "expired" -> {
                requests.remove(key)
                storage.deleteCachedRequest(macId, requestId)
            }
            else -> {
                val msg = reason ?: status
                if (req != null) {
                    req.state = RequestState.Failed(clientMsgId, msg)
                }
                failedEvent = EngineEvent.SubmissionFailed(macId, requestId, msg)
            }
        }
        publishLocked()
    }
    failedEvent?.let { emitEvent(it) }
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
    if (needResync) sendTyped(Resync.serializer(), Resync("agents"), macId)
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
            if (id !in watches) {
                watches[id] = WatchState(macId = macId, agentKey = agentKey, receivedAtMs = clock.nowMs())
            }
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
        wantedWatches.mapNotNull { id ->
            val (m, k) = AgentItem.split(id) ?: return@mapNotNull null
            if (m == macId) k else null
        }.take(Wire.MAX_LIVE_WATCH_PER_PHONE)
    }
    for (agentKey in keys) {
        sendTyped(WatchOpen.serializer(), WatchOpen(agentKey), macId)
    }
}

private suspend fun PhoneEngine.onWatchFrame(macId: String, msg: WatchFrame) {
    val id = AgentItem.key(macId, msg.agentKey)
    val shouldClose = mutex.withLock { !uiForeground || id !in wantedWatches }
    if (shouldClose) {
        sendTyped(WatchClose.serializer(), WatchClose(msg.agentKey), macId)
        return
    }
    val parsed = WatchFrameData.fromJson(msg.frame) ?: return
    mutex.withLock {
        val current = watches[id] ?: WatchState(macId = macId, agentKey = msg.agentKey, receivedAtMs = clock.nowMs())
        watches[id] = current.mergingFrame(msg.seq, parsed, clock.nowMs())
        publishLocked()
    }
}

private suspend fun PhoneEngine.onWatchClosed(macId: String, msg: WatchClosed) {
    val id = AgentItem.key(macId, msg.agentKey)
    mutex.withLock {
        val current = watches[id] ?: return
        watches[id] = current.copy(closed = msg.reason)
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
    mutex.withLock { interjectBoxes[msgId] = deferred }
    try {
        val ok = sendTyped(
            InterjectSend.serializer(),
            InterjectSend(msgId, agentKey, text, uploadedIds),
            macId,
        )
        if (!ok) throw BackendException.MacOffline()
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

internal suspend fun PhoneEngine.clearInterjectImpl(macId: String, agentKey: String): Int {
    val msgId = Bytes.newMsgId()
    val key = AgentItem.key(macId, agentKey)
    val deferred = CompletableDeferred<InterjectState>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        interjectStateBoxes[key] = deferred
    }
    try {
        if (!sendTyped(InterjectClear.serializer(), InterjectClear(msgId, agentKey), macId)) {
            throw BackendException.MacOffline()
        }
        val state = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        return state.pending.toInt()
    } finally {
        mutex.withLock { interjectStateBoxes.remove(key) }
    }
}

internal suspend fun PhoneEngine.queryInterjectImpl(macId: String, agentKey: String): InterjectInfo {
    val key = AgentItem.key(macId, agentKey)
    val deferred = CompletableDeferred<InterjectState>()
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        interjectStateBoxes[key] = deferred
    }
    try {
        if (!sendTyped(InterjectQuery.serializer(), InterjectQuery(agentKey), macId)) {
            throw BackendException.MacOffline()
        }
        val state = withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
        return InterjectInfo(state.pending.toInt(), state.text)
    } finally {
        mutex.withLock { interjectStateBoxes.remove(key) }
    }
}

private suspend fun PhoneEngine.onInterjectState(macId: String, state: InterjectState) {
    val key = AgentItem.key(macId, state.agentKey)
    mutex.withLock {
        macs[macId]?.agents?.get(state.agentKey)?.let { agent ->
            macs[macId]!!.agents[state.agentKey] = agent.copy(pendingInterject = state.pending)
        }
        interjectStateBoxes.remove(key)?.complete(state)
        publishLocked()
    }
}

// MARK: Tasks & Slot

internal suspend fun PhoneEngine.loadTaskOptionsImpl(macId: String, forceReload: Boolean, agentKind: String?) {
    val reqId = mutex.withLock {
        val rt = macs[macId] ?: return
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) {
            taskOptions[macId] = TaskOptionsState.Failed("Mac is offline")
            publishLocked()
            return
        }
        if (forceReload) {
            refreshingTaskOptions.add(macId)
        } else if (macId !in taskOptions) {
            taskOptions[macId] = TaskOptionsState.Loading
        }
        publishLocked()
        Bytes.newMsgId()
    }
    sendTyped(
        TaskOptionsGet.serializer(),
        TaskOptionsGet(reqId = reqId, forceReload = if (forceReload) true else null, agentKind = agentKind),
        macId,
    )
}

private suspend fun PhoneEngine.onTaskOptions(macId: String, options: TaskOptions) {
    mutex.withLock {
        refreshingTaskOptions.remove(macId)
        taskOptions[macId] = TaskOptionsState.Ready(options)
        publishLocked()
    }
}

internal suspend fun PhoneEngine.loadTaskSkillsImpl(macId: String, workspaceId: String, agentKind: String, forceReload: Boolean) {
    val key = TaskSkillsKey(macId, workspaceId, agentKind)
    val reqId = mutex.withLock {
        val rt = macs[macId] ?: return
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED || !rt.caps.taskSkills) {
            taskSkills[key] = TaskSkillsState.Failed("unsupported")
            publishLocked()
            return
        }
        taskSkills[key] = TaskSkillsState.Loading
        publishLocked()
        Bytes.newMsgId()
    }
    sendTyped(
        TaskSkillsGet.serializer(),
        TaskSkillsGet(reqId, workspaceId, agentKind, forceReload = if (forceReload) true else null),
        macId,
    )
}

private suspend fun PhoneEngine.onTaskSkills(macId: String, skills: TaskSkills) {
    val key = TaskSkillsKey(macId, skills.workspaceId, skills.agentKind)
    mutex.withLock {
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
    val sent = sendTyped(TaskCreate.serializer(), body, macId)
    if (!sent) {
        mutex.withLock {
            val idx = tasks.indexOfFirst { it.id == clientMsgId }
            if (idx >= 0) tasks[idx] = tasks[idx].copy(stage = "failed", reason = "connection")
            publishLocked()
        }
    }
    return clientMsgId
}

internal suspend fun PhoneEngine.retryTaskImpl(id: String) {
    val (macId, body) = mutex.withLock {
        val idx = tasks.indexOfFirst { it.id == id }
        if (idx < 0) throw BackendException.UnknownRequest()
        val task = tasks[idx]
        val savedBody = taskBodies[id] ?: throw BackendException.UnknownRequest()
        if (macs[task.macId]?.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
        tasks[idx] = task.copy(stage = "sending", reason = null)
        publishLocked()
        task.macId to savedBody
    }
    sendTyped(TaskCreate.serializer(), body, macId)
}

private suspend fun PhoneEngine.onTaskStatus(macId: String, status: TaskStatus) {
    mutex.withLock {
        val idx = tasks.indexOfFirst { it.id == status.clientMsgId && it.macId == macId }
        if (idx < 0) return
        val current = tasks[idx]
        val agentKind = taskBodies[status.clientMsgId]?.agentKind.orEmpty()
        val loc = status.launchTarget?.let { TaskLaunchLocation.from(it, agentKind) } ?: current.launchLocation
        tasks[idx] = current.copy(
            stage = status.stage,
            reason = status.reason,
            agentKey = status.agentKey ?: current.agentKey,
            launchLocation = loc,
        )
        publishLocked()
    }
}

internal suspend fun PhoneEngine.takeSlotImpl(macId: String) {
    mutex.withLock {
        val rt = macs[macId] ?: throw BackendException.UnknownMac()
        if (rt.sync != PhoneEngine.SyncPhase.SYNCED) throw BackendException.MacOffline()
    }
    if (!sendTyped(SlotTake.serializer(), SlotTake(Bytes.newMsgId()), macId)) {
        throw BackendException.MacOffline()
    }
}

private suspend fun PhoneEngine.onSlotState(macId: String, slot: SlotState) {
    mutex.withLock {
        val rt = macs[macId] ?: return
        val prev = rt.slotRev
        if (prev != null && slot.rev < prev) return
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

internal suspend fun PhoneEngine.endAllAwayImpl() {
    val targetIds = mutex.withLock {
        macs.values
            .filter { it.sync == PhoneEngine.SyncPhase.SYNCED && it.caps.away && it.away?.global != null }
            .map { it.record.macId }
    }
    for (macId in targetIds) {
        sendTyped(AwaySet.serializer(), AwaySet(Bytes.newMsgId(), on = false), macId)
    }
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
        sessionEditBoxes[edit.clientMsgId] = deferred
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
        mutex.withLock { sessionEditBoxes.remove(edit.clientMsgId) }
    }
}

private suspend fun PhoneEngine.onSessionEditResult(res: SessionEditResult) {
    mutex.withLock {
        sessionEditBoxes.remove(res.clientMsgId)?.complete(res)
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
        todoListBoxes.getOrPut(key) { mutableListOf() }.add(deferred)
    }
    try {
        if (!sendTyped(TodoListGet.serializer(), TodoListGet(projectId), macId)) {
            throw BackendException.MacOffline()
        }
        return withTimeoutOrNull(config.replyTimeoutMs) { deferred.await() }
            ?: throw BackendException.TimedOut()
    } finally {
        mutex.withLock { todoListBoxes[key]?.remove(deferred) }
    }
}

private suspend fun PhoneEngine.onProjectTodos(macId: String, list: ProjectTodos) {
    val key = "$macId|${list.id}"
    mutex.withLock {
        todoListBoxes.remove(key)?.forEach { it.complete(list) }
    }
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
        historySessionBoxes[id] = deferred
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
        mutex.withLock { historySessionBoxes.remove(reqId) }
    }
}

private suspend fun PhoneEngine.onSessionHistory(macId: String, page: SessionHistory) {
    if (page.titleHistory.isNotEmpty()) {
        storage.saveTitleTimeline(macId, page.agentKey, page.titleHistory)
    }
    mutex.withLock {
        historySessionBoxes.remove(page.reqId)?.complete(page)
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
        historyExchangeBoxes[rid] = deferred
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
        mutex.withLock { historyExchangeBoxes.remove(reqId) }
    }
}

private suspend fun PhoneEngine.onHistoryExchange(reply: HistoryExchange) {
    mutex.withLock {
        historyExchangeBoxes.remove(reply.reqId)?.complete(reply)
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
            mutex.withLock { downloads.remove(key) }
            active.deferred.completeExceptionally(BackendException.MacOffline())
        }
    }

    return withTimeoutOrNull(60_000L) { active.deferred.await() }
        ?: run {
            mutex.withLock { downloads.remove(key) }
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
            val out = ByteArrayOutputStream(dl.expectedSize?.toInt()?.coerceAtLeast(0) ?: 0)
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
            val file = storage.saveCachedAsset(macId, chunk.assetId, dl.asset.sha256, preview = isPreview, bytes = bytes)
            downloads.entries.removeAll { it.value === dl }
            dl.deferred.complete(ViewableAsset(file, isPreview = isPreview))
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
    nextWindow?.let { sendTyped(AssetGet.serializer(), it, macId) }
}

private suspend fun PhoneEngine.onHtmlChunk(macId: String, chunk: HtmlChunk, blobBytes: ByteArray?) {
    val rawBytes = blobBytes ?: return
    var nextReq: com.naituw.humaninloop.protocol.HtmlGet? = null
    var fallbackAssetGet: AssetGet? = null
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
                    val file = storage.saveCachedAsset(macId, chunk.assetId, dl.asset.sha256 ?: step.sha256Hex, preview = false, bytes = step.bytes)
                    storage.recordHtmlManifest(macId, chunk.assetId, step.manifest, step.bytes)
                    downloads.remove(key)
                    dl.deferred.complete(ViewableAsset(file, isPreview = false))
                }
            }
        } catch (_: Exception) {
            // File may have changed between manifest and range read: fall back to verified AssetGet.
            dl.htmlDownload = null
            dl.chunks.clear()
            dl.nextFrom = 0L
            fallbackAssetGet = AssetGet(
                assetId = chunk.assetId,
                from = 0L,
                count = Wire.MAX_ASSET_CHUNKS_PER_GET.toLong(),
                variant = null,
            )
        }
    }
    nextReq?.let { sendTyped(com.naituw.humaninloop.protocol.HtmlGet.serializer(), it, macId) }
    fallbackAssetGet?.let { sendTyped(AssetGet.serializer(), it, macId) }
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
    fallbackAssetGet?.let { sendTyped(AssetGet.serializer(), it, macId) }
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

    val uploadId = source.draftAttachmentId?.takeIf { Bytes.isValidId(it) } ?: Bytes.newId()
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
    mutex.withLock { uploadChannels[uploadId] = channel }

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
        var sinceAck = 0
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
            nextIndex += 1L
            sinceAck += 1
            progress(minOf(0.98, nextIndex.toDouble() / totalChunks.toDouble()))

            if (sinceAck >= Wire.UPLOAD_ACK_EVERY_CHUNKS || nextIndex == totalChunks) {
                sinceAck = 0
                val ack = awaitAck()
                if (ack.status == "error") throw mapUploadError(ack)
                if (ack.status == "complete") break
                nextIndex = ack.nextIndex
            }
        }
        progress(1.0)
        completed = true
        return uploadId
    } catch (e: kotlinx.coroutines.CancellationException) {
        if (!completed) sendTyped(UploadCancel.serializer(), UploadCancel(uploadId), macId)
        throw e
    } finally {
        mutex.withLock { uploadChannels.remove(uploadId)?.close() }
    }
}

private suspend fun PhoneEngine.onUploadAck(ack: UploadAck) {
    mutex.withLock { uploadChannels[ack.uploadId]?.trySend(ack) }
}

// MARK: Traffic Ledger Sync

private suspend fun PhoneEngine.onTrafficSync(macId: String, sync: TrafficSync) {
    val replyNeeded = mutex.withLock {
        storage.mergeRemoteTraffic(sync.records)
        publishLocked()
        sync.want
    }
    if (replyNeeded) {
        flushTrafficIfDue(macId, want = false, force = true)
    }
}

internal suspend fun PhoneEngine.refreshTrafficImpl() {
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
