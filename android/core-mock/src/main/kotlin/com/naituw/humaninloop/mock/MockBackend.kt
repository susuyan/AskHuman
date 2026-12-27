package com.naituw.humaninloop.mock

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AwayMuteResult
import com.naituw.humaninloop.engine.AwayNote
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineClock
import com.naituw.humaninloop.engine.EndAwayResult
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.InterjectInfo
import com.naituw.humaninloop.engine.InterjectOutcome
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.PairingFailure
import com.naituw.humaninloop.engine.PairingStage
import com.naituw.humaninloop.engine.PairingState
import com.naituw.humaninloop.engine.PushStatus
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SystemEngineClock
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskLaunchLocation
import com.naituw.humaninloop.engine.TaskOptionsState
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.TaskSkillsKey
import com.naituw.humaninloop.engine.TaskSkillsState
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.engine.ViewableAsset
import com.naituw.humaninloop.engine.WatchState
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwayGlobal
import com.naituw.humaninloop.protocol.AwaySession
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.CanInterject
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.MarkBook
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.PairCode
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.TaskWorkspaceAddResult
import com.naituw.humaninloop.protocol.TaskWorkspaceBrowseResult
import com.naituw.humaninloop.protocol.TaskWorkspaceEditOp
import com.naituw.humaninloop.protocol.TaskWorkspaceEditResult
import com.naituw.humaninloop.protocol.WorkspaceBrowseEntry
import com.naituw.humaninloop.protocol.WorkspaceOption
import com.naituw.humaninloop.protocol.SessionMarkRules
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.SessionTitleLayer
import com.naituw.humaninloop.protocol.SessionTitleView
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.TaskCreate
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoDetailProject
import com.naituw.humaninloop.protocol.TodoDoneItem
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoOption
import com.naituw.humaninloop.protocol.TodoProjectId
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoThreadEntry
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Full-parity in-memory [RemoteBackend] powering automated Android UI tests, Compose previews,
 * and interactive Demo Mode.
 *
 * Set [latencyScale] to `0.0` for instant deterministic tests or `1.0` for realistic demo timing.
 */
class MockBackend(
    initialScenario: MockScenario = MockScenario.DEMO,
    private val scope: CoroutineScope,
    private val clock: EngineClock = SystemEngineClock,
    private val latencyScale: Double = 0.0,
    private val autoConfirmPairing: Boolean = true,
    private val syncSettleDelayMs: Long? = null,
    private val cacheDir: File = File(System.getProperty("java.io.tmpdir"), "askhuman-mock-${Bytes.newId()}"),
) : RemoteBackend {

    private val mutex = Mutex()

    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    // Observable audit logs for automated tests.
    val submissions = CopyOnWriteArrayList<MockSubmission>()
    val interjects = CopyOnWriteArrayList<MockInterjectRecord>()
    val createdTasks = CopyOnWriteArrayList<TaskDraft>()
    val awayCalls = CopyOnWriteArrayList<MockAwayCall>()
    val sessionEditCalls = CopyOnWriteArrayList<MockSessionEditCall>()
    val sessionHistoryCalls = CopyOnWriteArrayList<MockSessionHistoryCall>()
    val todoOps = CopyOnWriteArrayList<TodoOperation>()

    // Fault-injection and tuning controls for tests.
    @Volatile var failNextSubmissionReason: String? = null
    @Volatile var failNextTaskReason: String? = null
    @Volatile var failNextInterjectReason: String? = null
    @Volatile var failNextSessionEditReason: String? = null
    @Volatile var failNextTodoWriteReason: String? = null
    @Volatile var followLimit: Int = Wire.MAX_FOLLOW
    @Volatile var watchTickIntervalMs: Long = 1_500L

    // Internal mutable state guarded by [mutex].
    private var scenario: MockScenario = initialScenario
    private var deviceName: String = "Android Phone"
    private var deviceIcon: String? = DeviceIcon.ANDROID.wireValue
    private var started = false
    private val historyEntries = ArrayList<HistoryEntry>()
    private val titleTimelinesByKey = LinkedHashMap<String, MutableList<SessionTitleChange>>()
    private val sessionHistoriesByAgent = LinkedHashMap<String, List<SessionExchange>>()
    private val failedSubmissions = LinkedHashMap<String, MockSubmission>()
    private val removedForNow = LinkedHashSet<String>()

    private val todoRowsByMac = LinkedHashMap<String, MutableList<TodoProjectRow>>()
    private val todoListsByKey = LinkedHashMap<String, ProjectTodos>()
    private val todoCollabById = LinkedHashMap<String, MockTodoCollab>()
    private val todoAcksByMsgId = LinkedHashMap<String, TodoAck>()
    private val syncingTodoMacs = LinkedHashSet<String>()
    private val todoWatchers = LinkedHashSet<String>()
    private var todoRev = 1L

    private val interjectQueues = LinkedHashMap<String, MutableList<MockInterjectRecord>>()
    private val stagedUploads = mutableSetOf<Pair<String, String>>()
    private val taskDraftsById = LinkedHashMap<String, TaskDraft>()
    private val watchJobs = LinkedHashMap<String, Job>()
    private val taskJobs = LinkedHashMap<String, Job>()
    private val downloadedAssets = LinkedHashMap<String, File>()
    private var pairingJob: Job? = null
    private var pendingPairCode: PairCode? = null
    private var settleJob: Job? = null
    private var seq = 0L

    init {
        loadScenarioLocked(initialScenario)
    }

    // MARK: Lifecycle

    override suspend fun start() {
        mutex.withLock {
            if (started) return
            started = true
            if (scenario == MockScenario.SYNCING && syncSettleDelayMs != null) {
                settleJob?.cancel()
                settleJob = scope.launch {
                    delay(syncSettleDelayMs)
                    mutex.withLock {
                        if (scenario == MockScenario.SYNCING) {
                            loadScenarioLocked(MockScenario.DEMO)
                        }
                    }
                }
            }
        }
    }

    suspend fun reset(nextScenario: MockScenario) {
        mutex.withLock {
            cancelBackgroundJobsLocked()
            submissions.clear()
            interjects.clear()
            createdTasks.clear()
            awayCalls.clear()
            sessionEditCalls.clear()
            sessionHistoryCalls.clear()
            todoOps.clear()
            loadScenarioLocked(nextScenario)
        }
    }

    suspend fun close() {
        mutex.withLock {
            cancelBackgroundJobsLocked()
        }
    }

    override suspend fun setUiForeground(foreground: Boolean) {
        mutex.withLock {
            val cur = _state.value
            if (!foreground) {
                watchJobs.values.forEach { it.cancel() }
                watchJobs.clear()
                todoWatchers.clear()
            }
            _state.value = cur.copy(uiForeground = foreground)
        }
    }

    override suspend fun setServiceActive(active: Boolean) {
        mutex.withLock {
            _state.value = _state.value.copy(serviceActive = active)
        }
    }

    override suspend fun setInactive() {
        // No-op in mock unless explicitly backgrounded.
    }

    override suspend fun refresh() {
        pause(120L)
        mutex.withLock {
            val cur = _state.value
            if (cur.macs.isNotEmpty() && cur.macs.any { it.link == MacLink.ONLINE }) {
                removedForNow.clear()
                _state.value = cur.copy(
                    phase = ConnectionPhase.Connected("tls"),
                    removedForNowIds = emptySet(),
                )
            }
        }
    }

    override suspend fun checkLink(macId: String) {
        pause(120L)
    }

    override suspend fun handleNetworkPathChanged(satisfied: Boolean, interfaceFingerprint: String) {
        if (satisfied) refresh()
    }

    override suspend fun setDeviceName(name: String) {
        mutex.withLock { deviceName = name }
    }

    override suspend fun setDeviceIcon(icon: String?) {
        mutex.withLock { deviceIcon = DeviceIcon.fromWireValue(icon)?.wireValue }
    }

    // MARK: Pairing & Mac Management

    override suspend fun startPairing(code: String) {
        val raw = if (code.trim().equals("mock", ignoreCase = true)) {
            MockData.mockPairCode(clock.nowMs())
        } else {
            code.trim()
        }
        val decoded = try {
            PairCode.decode(raw)
        } catch (_: Exception) {
            null
        }
        if (decoded == null) {
            mutex.withLock {
                _state.value = _state.value.copy(
                    pairing = PairingState(
                        stage = PairingStage.Failed(PairingFailure.InvalidCode),
                        macName = "",
                        sas = null,
                        expiresAtMs = clock.nowMs(),
                    ),
                )
            }
            return
        }

        val expiresAtMs = decoded.x * 1_000L
        if (expiresAtMs <= clock.nowMs()) {
            mutex.withLock {
                _state.value = _state.value.copy(
                    pairing = PairingState(
                        stage = PairingStage.Failed(PairingFailure.Expired),
                        macName = decoded.mn,
                        sas = null,
                        expiresAtMs = expiresAtMs,
                    ),
                )
            }
            return
        }

        val macPub = Bytes.b64uDecode(decoded.ek)
        val ticketSecret = Bytes.b64uDecode(decoded.ts)
        if (macPub == null || macPub.size != 32 || ticketSecret == null || ticketSecret.size != 32) {
            mutex.withLock {
                _state.value = _state.value.copy(
                    pairing = PairingState(
                        stage = PairingStage.Failed(PairingFailure.InvalidCode),
                        macName = decoded.mn,
                        sas = null,
                        expiresAtMs = expiresAtMs,
                    ),
                )
            }
            return
        }
        val phoneKp = AhCrypto.KeyPair()
        val ss = phoneKp.sharedSecret(macPub)
        val sas = if (ss != null) {
            val keys = AhCrypto.derivePairKeys(
                ss,
                AhCrypto.PairContext(decoded.m, "mockphone00000000000000001", decoded.t, ticketSecret, macPub, phoneKp.publicKey),
            )
            AhCrypto.sasCode(keys.sas)
        } else {
            "482910"
        }

        mutex.withLock {
            pairingJob?.cancel()
            pendingPairCode = decoded
            _state.value = _state.value.copy(
                pairing = PairingState(
                    stage = PairingStage.Connecting,
                    macName = decoded.mn,
                    sas = sas,
                    expiresAtMs = expiresAtMs,
                ),
            )
            pairingJob = scope.launch {
                pause(180L)
                mutex.withLock {
                    if (pendingPairCode !== decoded) return@launch
                    _state.value = _state.value.copy(
                        pairing = PairingState(
                            stage = PairingStage.MacConfirming,
                            macName = decoded.mn,
                            sas = sas,
                            expiresAtMs = expiresAtMs,
                        ),
                    )
                }
                if (autoConfirmPairing) {
                    pause(650L)
                    approvePendingPairing()
                }
            }
        }
    }

    /** Completes an active `MacConfirming` mock pairing session (used when `autoConfirmPairing = false`). */
    suspend fun approvePendingPairing() {
        val pairedMacId = mutex.withLock {
            val code = pendingPairCode ?: return
            pendingPairCode = null
            val existing = _state.value.macs.filterNot { it.id == code.m }
            val newMac = MacState(
                id = code.m,
                name = code.mn,
                macName = code.mn,
                macIcon = DeviceIcon.MAC_MINI.wireValue,
                link = MacLink.ONLINE,
                caps = MockData.fullCaps,
                away = AwayState(rev = 0, configuredAgents = MockData.configuredAgents),
                slot = SlotInfo(active = true, autoActivation = true),
                pairedAtMs = clock.nowMs(),
                lastSeenAtMs = clock.nowMs(),
                pendingCount = 0,
                pushStatus = "ok",
            )
            val curPairing = _state.value.pairing
            _state.value = _state.value.copy(
                phase = ConnectionPhase.Connected("tls"),
                brokerHost = code.h,
                macs = existing + newMac,
                pairing = curPairing?.copy(stage = PairingStage.Done(code.m)),
            )
            code.m
        }
        _events.tryEmit(EngineEvent.PairingFinished(pairedMacId))
    }

    /** Rejects an active mock pairing session with [reason]. */
    suspend fun rejectPendingPairing(reason: String = "denied") {
        mutex.withLock {
            pendingPairCode = null
            val cur = _state.value.pairing ?: return
            _state.value = _state.value.copy(
                pairing = cur.copy(stage = PairingStage.Failed(PairingFailure.Rejected(reason))),
            )
        }
    }

    override suspend fun cancelPairing() {
        mutex.withLock {
            pairingJob?.cancel()
            pairingJob = null
            pendingPairCode = null
            _state.value = _state.value.copy(pairing = null)
        }
    }

    override suspend fun finishPairing() {
        mutex.withLock {
            _state.value = _state.value.copy(pairing = null)
        }
    }

    override suspend fun unpair(macId: String) {
        val removedName = mutex.withLock {
            val cur = _state.value
            val target = cur.macs.firstOrNull { it.id == macId } ?: return
            val nextMacs = cur.macs.filterNot { it.id == macId }
            val nextInbox = cur.inbox.filterNot { it.macId == macId }
            val nextAgents = cur.agents.filterNot { it.macId == macId }
            val nextMarks = cur.marks.withoutMac(macId)
            historyEntries.removeAll { it.macId == macId }
            titleTimelinesByKey.keys.removeAll { it.startsWith("$macId|") }
            failedSubmissions.values.removeAll { it.macId == macId }
            interjectQueues.keys.removeAll { it.startsWith("$macId|") }
            stagedUploads.removeAll { it.first == macId }
            removedForNow.removeAll { it.startsWith("$macId|") }
            watchJobs.keys.filter { it.startsWith("$macId|") }.forEach { watchJobs.remove(it)?.cancel() }
            cur.tasks.filter { it.macId == macId }.forEach {
                taskJobs.remove(it.id)?.cancel()
                taskDraftsById.remove(it.id)
            }
            _state.value = cur.copy(
                phase = if (nextMacs.isEmpty()) ConnectionPhase.Idle else cur.phase,
                macs = nextMacs,
                inbox = nextInbox,
                agents = nextAgents,
                marks = nextMarks,
                tasks = cur.tasks.filterNot { it.macId == macId },
                taskOptions = cur.taskOptions - macId,
                refreshingTaskOptions = cur.refreshingTaskOptions - macId,
                taskSkills = cur.taskSkills.filterKeys { it.macId != macId },
                taskTodos = cur.taskTodos.filterKeys { !it.startsWith("$macId|") },
                removedForNowIds = removedForNow.toSet(),
                watches = cur.watches.filterValues { it.macId != macId },
                endAwayResults = cur.endAwayResults - macId,
                submissions = cur.submissions.filterKeys { it.macId != macId },
                historyRevision = cur.historyRevision + 1,
            )
            refreshCountsLocked()
            target.name
        }
        _events.tryEmit(EngineEvent.MacUnpaired(macId, removedName))
    }

    override suspend fun renameMac(macId: String, alias: String?) {
        mutex.withLock {
            val cleaned = alias?.trim()?.ifEmpty { null }
            val cur = _state.value
            val nextMacs = cur.macs.map { m ->
                if (m.id == macId) m.copy(alias = cleaned, name = cleaned ?: m.macName) else m
            }
            val display = nextMacs.firstOrNull { it.id == macId }?.name ?: return
            _state.value = cur.copy(
                macs = nextMacs,
                inbox = cur.inbox.map { if (it.macId == macId) it.copy(macName = display) else it },
                agents = cur.agents.map { if (it.macId == macId) it.copy(macName = display) else it },
            )
        }
    }

    override suspend fun setMacIcon(macId: String, icon: String?) {
        mutex.withLock {
            val valid = DeviceIcon.fromWireValue(icon)?.wireValue
            _state.value = _state.value.copy(
                macs = _state.value.macs.map { m ->
                    if (m.id == macId) m.copy(iconOverride = valid) else m
                },
            )
        }
    }

    override suspend fun forgetAll() {
        mutex.withLock {
            cancelBackgroundJobsLocked()
            historyEntries.clear()
            titleTimelinesByKey.clear()
            sessionHistoriesByAgent.clear()
            removedForNow.clear()
            failedSubmissions.clear()
            stagedUploads.clear()
            taskDraftsById.clear()
            interjectQueues.clear()
            val old = _state.value
            _state.value = EngineState(
                pairingsLoaded = true,
                traffic = old.traffic,
                brokerTraffic = old.brokerTraffic,
                phase = ConnectionPhase.Idle,
                uiForeground = _state.value.uiForeground,
                serviceActive = _state.value.serviceActive,
                historyRevision = _state.value.historyRevision + 1,
            )
            old.macs.forEach { _events.tryEmit(EngineEvent.MacUnpaired(it.id, it.name)) }
        }
    }

    // MARK: Requests & Submissions

    override suspend fun requestState(id: String): RequestState? = mutex.withLock {
        _state.value.inbox.firstOrNull { it.id == id }?.state
    }

    override suspend fun markSeen(macId: String, requestId: String) {
        mutex.withLock {
            val cur = _state.value
            val next = cur.inbox.map { item ->
                if (item.macId == macId && item.requestId == requestId && item.unread) {
                    item.copy(unread = false)
                } else {
                    item
                }
            }
            if (next != cur.inbox) {
                _state.value = cur.copy(inbox = next)
            }
        }
    }

    override suspend fun prioritizeRequest(macId: String, requestId: String) = Unit

    override suspend fun submitAnswer(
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
        return submit(
            MockSubmission(
                macId, requestId, action, answers, todoIds = todoIds, directive = directive,
                annotations = annotations, attachmentAnnotations = attachmentAnnotations,
                wake = wake, clientMsgId = Bytes.newMsgId(),
            ),
        )
    }

    override suspend fun submitConfirm(
        macId: String,
        requestId: String,
        wireIndex: Int?,
        dismiss: Boolean,
        input: String?,
    ): String = submit(
        MockSubmission(
            macId, requestId, if (dismiss) "dismiss" else "confirm", wireIndex = wireIndex,
            dismiss = dismiss, input = input, clientMsgId = Bytes.newMsgId(),
        ),
    )

    private suspend fun submit(record: MockSubmission): String {
        val key = SubmissionKey(record.macId, record.requestId, record.clientMsgId)
        val (macId, requestId, id) = key
        val action = record.action.takeIf { it in AnswerSubmit.VALID_ACTIONS }
        val item = mutex.withLock {
            requireOnlineMacLocked(macId)
            val item = _state.value.inbox.firstOrNull { it.id == key.memberId } ?: throw BackendException.UnknownRequest()
            if (item.state != RequestState.Pending && (item.state as? RequestState.Failed)?.clientMsgId != id) {
                throw BackendException.Invalid("Submission already pending")
            }
            failedSubmissions.remove(id)
            updateRequestStateLocked(macId, requestId, RequestState.Sending(id, clock.nowMs()), action)
            _state.value = _state.value.copy(submissions = _state.value.submissions + (key to SubmissionVerdict.Pending))
            submissions.add(record)
            item
        }
        pause(180L)
        mutex.withLock {
            if (_state.value.submissions[key] != SubmissionVerdict.Pending) return id
            val online = _state.value.macs.any { it.id == macId && it.link == MacLink.ONLINE }
            val failure = if (online) failNextSubmissionReason else "connection"
            failNextSubmissionReason = null
            if (failure == "lost" || failure == "expired") {
                val outcome = if (failure == "lost") HistoryOutcome.ANSWERED_ELSEWHERE else HistoryOutcome.EXPIRED
                completeRequestLocked(macId, requestId, outcome, null, null)
            } else if (failure != null) {
                val rejected = failure in setOf("invalid", "needsWake", "unavailable")
                val rejection = if (rejected) SubmissionVerdict.Rejected(failure, failure) else null
                val verdict = rejection ?: SubmissionVerdict.Retryable(failure)
                if (!rejected) failedSubmissions[id] = record
                val state = if (rejected) RequestState.Pending else RequestState.Failed(id, failure)
                updateRequestStateLocked(macId, requestId, state, if (rejected) null else action, rejection)
                _state.value = _state.value.copy(submissions = _state.value.submissions + (key to verdict))
                _events.tryEmit(EngineEvent.SubmissionFailed(macId, requestId, failure, rejection?.code, id))
                if (failure == "connection") throw BackendException.MacOffline()
            } else {
                record.directive?.let { applyDirectiveLocked(it, macId, item) }
                val cancelled = action == "cancel" || record.dismiss
                val outcome = if (cancelled) HistoryOutcome.CANCELLED else HistoryOutcome.ANSWERED
                val choice = item.view?.confirm?.choices?.firstOrNull { it.wireIndex == record.wireIndex }?.label
                val summary = (listOfNotNull(choice, record.input) + record.answers.mapNotNull { it.text })
                    .joinToString(" · ").ifEmpty { null }
                completeRequestLocked(macId, requestId, outcome, "Phone", summary, record, choice)
            }
        }
        return id
    }

    override suspend fun retrySubmission(clientMsgId: String) {
        val record = mutex.withLock { failedSubmissions[clientMsgId] ?: throw BackendException.UnknownRequest() }
        submit(record)
    }

    override suspend fun discardSubmission(clientMsgId: String) {
        mutex.withLock {
            val rec = failedSubmissions.remove(clientMsgId) ?: return
            updateRequestStateLocked(rec.macId, rec.requestId, RequestState.Pending, null)
            _state.value = _state.value.copy(submissions = _state.value.submissions - SubmissionKey(rec.macId, rec.requestId, clientMsgId))
        }
    }

    override suspend fun removeRequestForNow(macId: String, requestId: String) {
        mutex.withLock {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: return
            if (mac.link == MacLink.ONLINE) return
            val key = InboxItem.key(macId, requestId)
            removedForNow.add(key)
            _state.value = _state.value.copy(
                inbox = _state.value.inbox.filterNot { it.id == key },
                removedForNowIds = removedForNow.toSet(),
            )
            refreshCountsLocked()
        }
    }

    // MARK: Assets & Uploads

    override suspend fun upload(
        macId: String,
        requestId: String,
        source: UploadSource,
        progress: (Double) -> Unit,
    ): String {
        mutex.withLock { requireOnlineMacLocked(macId) }
        if (source.data.size > Wire.MAX_ASSET_BYTES) throw BackendException.TooLarge()
        progress(0.5)
        pause(120L)
        progress(1.0)
        mutex.withLock { stagedUploads.add(macId to source.uploadId) }
        return source.uploadId
    }

    override suspend fun cancelUpload(macId: String, uploadId: String) {
        mutex.withLock {
            requireOnlineMacLocked(macId)
            stagedUploads.remove(macId to uploadId)
        }
    }

    override suspend fun download(macId: String, asset: AssetRef, progress: (Double) -> Unit): File =
        downloadInternal(macId, asset, wantPreview = false, progress = progress).file

    override suspend fun downloadForViewing(macId: String, asset: AssetRef, progress: (Double) -> Unit): ViewableAsset =
        downloadInternal(macId, asset, wantPreview = true, progress = progress)

    override suspend fun downloadForExport(macId: String, asset: AssetRef, progress: (Double) -> Unit): File =
        downloadInternal(macId, asset, wantPreview = false, progress = progress).file

    private suspend fun downloadInternal(
        macId: String,
        asset: AssetRef,
        wantPreview: Boolean,
        progress: (Double) -> Unit,
    ): ViewableAsset {
        if (asset.tooLarge) throw BackendException.TooLarge()
        if (asset.gone) throw BackendException.Unavailable("gone")
        val canPreview = mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            wantPreview && mac.caps.assetPreview && asset.preview
        }
        val cacheKey = "${asset.assetId}|${if (canPreview) "preview" else "orig"}"
        downloadedAssets[cacheKey]?.takeIf { it.isFile }?.let { cached ->
            progress(1.0)
            return ViewableAsset(cached, isPreview = canPreview)
        }
        progress(0.4)
        pause(100L)
        val bytes = when (asset.assetId) {
            MockData.ASSET_CHART_PNG_ID -> MockPayloads.pngChart(accentRgb = Triple(59, 130, 246))
            MockData.ASSET_HISTORY_PIC_OK_ID -> MockPayloads.pngChart(accentRgb = Triple(16, 185, 129))
            MockData.ASSET_REPORT_HTML_ID -> MockPayloads.sampleHtmlReport()
            MockData.ASSET_BRIEF_PDF_ID -> MockPayloads.samplePdf()
            MockData.ASSET_PLAN_MD_ID -> MockPayloads.sampleMarkdownPlan()
            MockData.ASSET_SCHEMA_DIFF_ID -> MockPayloads.sampleDiff()
            else -> when {
                asset.isImage || asset.mime.startsWith("image/") -> MockPayloads.pngChart()
                asset.mime.equals("application/pdf", ignoreCase = true) -> MockPayloads.samplePdf(asset.name)
                asset.mime.equals("text/html", ignoreCase = true) -> MockPayloads.sampleHtmlReport()
                asset.mime.equals("text/markdown", ignoreCase = true) -> MockPayloads.sampleMarkdownPlan()
                else -> MockPayloads.sampleDiff()
            }
        }
        cacheDir.mkdirs()
        val safeName = asset.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val file = File(cacheDir, "${asset.assetId}_${if (canPreview) "preview_" else ""}$safeName")
        file.writeBytes(bytes)
        downloadedAssets[cacheKey] = file
        progress(1.0)
        return ViewableAsset(file, isPreview = canPreview)
    }

    override suspend fun attachmentLink(macId: String, assetId: String, refKey: String, image: Boolean): AssetRef {
        mutex.withLock { requireOnlineMacLocked(macId) }
        val bytes = if (image) MockPayloads.pngChart() else MockPayloads.sampleMarkdownPlan()
        return AssetRef(
            assetId = Bytes.newId(),
            name = refKey.substringAfterLast('/').ifEmpty { if (image) "diagram.png" else "linked.md" },
            size = bytes.size.toLong(),
            mime = if (image) "image/png" else "text/markdown",
            isImage = image,
            sha256 = Bytes.sha256Hex(bytes),
        )
    }

    // MARK: Agents, Watch, Follow & Interject

    override suspend fun setFollow(macId: String, agentKey: String, on: Boolean) {
        var refused = false
        mutex.withLock {
            requireOnlineMacLocked(macId)
            val cur = _state.value
            val followedCount = cur.agents.count { it.macId == macId && it.view.followed }
            val already = cur.agents.firstOrNull { it.macId == macId && it.agentKey == agentKey }?.view?.followed == true
            if (on && !already && followedCount >= followLimit) {
                refused = true
            } else {
                _state.value = cur.copy(
                    agents = cur.agents.map { a ->
                        if (a.macId == macId && a.agentKey == agentKey) a.copy(view = a.view.copy(followed = on)) else a
                    },
                )
            }
        }
        if (refused) _events.tryEmit(EngineEvent.FollowRefused(macId, agentKey))
    }

    override suspend fun watch(macId: String, agentKey: String, open: Boolean) {
        val id = AgentItem.key(macId, agentKey)
        mutex.withLock {
            watchJobs.remove(id)?.cancel()
            if (!open) {
                _state.value = _state.value.copy(watches = _state.value.watches - id)
                return
            }
            val agent = _state.value.agents.firstOrNull { it.macId == macId && it.agentKey == agentKey } ?: return
            val initialFrame = MockData.watchFrame(agent.view, tick = 0, nowMs = clock.nowMs())
            val initialWatch = WatchState(macId, agentKey, seq = 1L, frame = initialFrame, latestHeld = initialFrame.latestText, receivedAtMs = clock.nowMs())
            _state.value = _state.value.copy(watches = _state.value.watches + (id to initialWatch))

            if (agent.isWorking) {
                watchJobs[id] = scope.launch {
                    var tick = 1
                    while (isActive && tick <= 6) {
                        delay(maxOf(100L, (watchTickIntervalMs * maxOf(latencyScale, 0.1)).toLong()))
                        mutex.withLock {
                            val currentWatch = _state.value.watches[id] ?: return@launch
                            val liveAgent = _state.value.agents.firstOrNull { it.id == id } ?: return@launch
                            val nextFrame = MockData.watchFrame(liveAgent.view, tick = tick, nowMs = clock.nowMs())
                            val merged = currentWatch.mergingFrame((tick + 1).toLong(), nextFrame, clock.nowMs())
                            _state.value = _state.value.copy(watches = _state.value.watches + (id to merged))
                        }
                        tick += 1
                    }
                }
            }
        }
    }

    override suspend fun sendInterject(
        macId: String,
        agentKey: String,
        text: String,
        files: List<UploadSource>,
        clientMsgId: String?,
        progress: (Double) -> Unit,
    ): InterjectOutcome {
        mutex.withLock { requireOnlineMacLocked(macId) }
        if (files.isNotEmpty()) {
            progress(0.5)
            pause(100L)
            progress(1.0)
        }
        val fail = failNextInterjectReason
        if (fail != null) {
            failNextInterjectReason = null
            throw BackendException.Rejected(fail)
        }
        val id = AgentItem.key(macId, agentKey)
        val record = MockInterjectRecord(macId, agentKey, text, files.size)
        interjects.add(record)
        val pendingCount = mutex.withLock {
            val q = interjectQueues.getOrPut(id) { mutableListOf() }
            q.add(record)
            updatePendingInterjectLocked(macId, agentKey, q.size.toLong())
            q.size
        }
        return InterjectOutcome(status = "queued", pending = pendingCount, notificationRegistered = true)
    }

    override suspend fun clearInterject(macId: String, agentKey: String): Int = mutex.withLock {
        requireOnlineMacLocked(macId)
        val id = AgentItem.key(macId, agentKey)
        interjectQueues.remove(id)
        updatePendingInterjectLocked(macId, agentKey, 0L)
        0
    }

    override suspend fun queryInterject(macId: String, agentKey: String): InterjectInfo = mutex.withLock {
        requireOnlineMacLocked(macId)
        val q = interjectQueues[AgentItem.key(macId, agentKey)].orEmpty()
        InterjectInfo(pending = q.size, text = q.joinToString("\n") { it.text }.ifEmpty { null })
    }

    override suspend fun recallInterject(macId: String, agentKey: String): InterjectInfo = mutex.withLock {
        requireOnlineMacLocked(macId)
        val queue = interjectQueues[AgentItem.key(macId, agentKey)]
        val editable = queue.orEmpty().filter { it.filesCount == 0 }
        queue?.removeAll { it.filesCount == 0 }
        val remaining = queue.orEmpty().size
        updatePendingInterjectLocked(macId, agentKey, remaining.toLong())
        InterjectInfo(remaining, editable.joinToString("\n") { it.text }, editable = 0L, recalled = editable.size.toLong())
    }

    /** Simulates the working agent picking up all queued interjections. */
    suspend fun consumeInterjects(macId: String, agentKey: String) {
        val hadAny = mutex.withLock {
            val removed = interjectQueues.remove(AgentItem.key(macId, agentKey))
            updatePendingInterjectLocked(macId, agentKey, 0L)
            !removed.isNullOrEmpty()
        }
        if (hadAny) _events.tryEmit(EngineEvent.InterjectConsumed(macId, agentKey))
    }

    // MARK: Tasks & Slot

    override suspend fun loadTaskOptions(macId: String, forceReload: Boolean, agentKind: String?) {
        mutex.withLock {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: return
            if (mac.link != MacLink.ONLINE) {
                _state.value = _state.value.copy(
                    taskOptions = _state.value.taskOptions + (macId to TaskOptionsState.Failed("Mac is offline")),
                )
                return
            }
            val existing = (_state.value.taskOptions[macId] as? TaskOptionsState.Ready)?.options
            val opts = existing ?: MockData.taskOptions(macId, clock.nowMs())
            _state.value = _state.value.copy(
                taskOptions = _state.value.taskOptions + (macId to TaskOptionsState.Ready(opts)),
            )
        }
    }

    override suspend fun editTaskWorkspace(
        macId: String,
        workspaceId: String,
        op: TaskWorkspaceEditOp,
    ): TaskWorkspaceEditResult {
        return mutex.withLock {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: throw BackendException.UnknownMac()
            if (mac.link != MacLink.ONLINE) throw BackendException.MacOffline()
            if (!mac.caps.taskWorkspacesManage) throw BackendException.Rejected("unsupported")
            val current = (_state.value.taskOptions[macId] as? TaskOptionsState.Ready)?.options
                ?: throw BackendException.Rejected("workspaceExpired")
            val visible = current.workspaces.toMutableList()
            val hidden = current.hiddenWorkspaces.orEmpty().toMutableList()
            when (op) {
                TaskWorkspaceEditOp.PIN -> {
                    val idx = visible.indexOfFirst { it.id == workspaceId }
                    if (idx < 0) throw BackendException.Rejected("notFound")
                    visible[idx] = visible[idx].copy(pinned = true)
                }
                TaskWorkspaceEditOp.UNPIN -> {
                    val idx = visible.indexOfFirst { it.id == workspaceId }
                    if (idx < 0) throw BackendException.Rejected("notFound")
                    visible[idx] = visible[idx].copy(pinned = false)
                }
                TaskWorkspaceEditOp.HIDE -> {
                    val idx = visible.indexOfFirst { it.id == workspaceId }
                    if (idx < 0) throw BackendException.Rejected("notFound")
                    hidden.add(visible.removeAt(idx))
                }
                TaskWorkspaceEditOp.UNHIDE -> {
                    val idx = hidden.indexOfFirst { it.id == workspaceId }
                    if (idx < 0) throw BackendException.Rejected("notFound")
                    visible.add(hidden.removeAt(idx))
                }
                TaskWorkspaceEditOp.FORGET -> {
                    val removed = visible.removeAll { it.id == workspaceId } || hidden.removeAll { it.id == workspaceId }
                    if (!removed) throw BackendException.Rejected("notFound")
                }
            }
            val sortedVisible = visible.sortedWith(
                compareByDescending<WorkspaceOption> { it.pinned }
                    .thenByDescending { it.lastUsedAt }
                    .thenBy { it.id },
            )
            val hiddenOpt = hidden.takeIf { it.isNotEmpty() }
            val updatedOptions = current.copy(
                enabled = sortedVisible.isNotEmpty(),
                blocked = if (sortedVisible.isEmpty()) "noWorkspace" else null,
                workspaces = sortedVisible,
                hiddenWorkspaces = hiddenOpt,
                agents = if (current.agents.isEmpty() && sortedVisible.isNotEmpty()) {
                    MockData.taskOptions(macId, clock.nowMs()).agents
                } else {
                    current.agents
                },
            )
            _state.value = _state.value.copy(
                taskOptions = _state.value.taskOptions + (macId to TaskOptionsState.Ready(updatedOptions)),
            )
            TaskWorkspaceEditResult(
                clientMsgId = "mock-we-${++seq}",
                workspaceId = workspaceId,
                op = op,
                ok = true,
                workspaces = sortedVisible,
                hiddenWorkspaces = hiddenOpt,
            )
        }
    }

    override suspend fun browseTaskWorkspaces(
        macId: String,
        dirToken: String?,
        query: String?,
    ): TaskWorkspaceBrowseResult {
        return mutex.withLock {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: throw BackendException.UnknownMac()
            if (mac.link != MacLink.ONLINE) throw BackendException.MacOffline()
            if (!mac.caps.taskWorkspaceBrowse) throw BackendException.Rejected("unsupported")
            val existingLabels = (_state.value.taskOptions[macId] as? TaskOptionsState.Ready)
                ?.options?.workspaces.orEmpty().map { it.label }.toSet()
            val needle = query?.trim().orEmpty()
            fun matches(label: String) = needle.isEmpty() || label.contains(needle, ignoreCase = true)
            when (dirToken) {
                null -> TaskWorkspaceBrowseResult(
                    reqId = "mock-wb-${++seq}",
                    status = "ok",
                    breadcrumb = emptyList(),
                    entries = listOf(
                        WorkspaceBrowseEntry("root-workspace", "Workspace", hasChildren = true, isGitRepo = false, alreadyAdded = false),
                    ).filter { matches(it.label) },
                )
                "root-workspace" -> TaskWorkspaceBrowseResult(
                    reqId = "mock-wb-${++seq}",
                    status = "ok",
                    currentToken = "root-workspace",
                    currentAlreadyAdded = false,
                    breadcrumb = listOf("Workspace"),
                    entries = listOf(
                        WorkspaceBrowseEntry("dir-mobile-app", "mobile-app", hasChildren = true, isGitRepo = true, alreadyAdded = "mobile-app" in existingLabels),
                        WorkspaceBrowseEntry("dir-api-gateway", "api-gateway", hasChildren = false, isGitRepo = true, alreadyAdded = "api-gateway" in existingLabels),
                    ).filter { matches(it.label) },
                )
                else -> throw BackendException.Rejected("expired")
            }
        }
    }

    override suspend fun addTaskWorkspace(
        macId: String,
        dirToken: String,
        pin: Boolean,
    ): TaskWorkspaceAddResult {
        return mutex.withLock {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: throw BackendException.UnknownMac()
            if (mac.link != MacLink.ONLINE) throw BackendException.MacOffline()
            if (!mac.caps.taskWorkspaceBrowse) throw BackendException.Rejected("unsupported")
            val label = when (dirToken) {
                "root-workspace" -> "Workspace"
                "dir-mobile-app" -> "mobile-app"
                "dir-api-gateway" -> "api-gateway"
                else -> throw BackendException.Rejected("expired")
            }
            val current = (_state.value.taskOptions[macId] as? TaskOptionsState.Ready)?.options
                ?: MockData.taskOptions(macId, clock.nowMs())
            val wsId = "ws-$dirToken"
            val added = WorkspaceOption(
                id = wsId,
                label = label,
                subtitle = if (dirToken == "root-workspace") "~" else "~/Workspace",
                pinned = pin,
                lastUsedAt = clock.nowMs(),
            )
            val visible = (current.workspaces.filterNot { it.id == wsId } + added).sortedWith(
                compareByDescending<WorkspaceOption> { it.pinned }
                    .thenByDescending { it.lastUsedAt }
                    .thenBy { it.id },
            )
            val hidden = current.hiddenWorkspaces.orEmpty().filterNot { it.id == wsId }.takeIf { it.isNotEmpty() }
            val updated = current.copy(
                enabled = true,
                blocked = null,
                workspaces = visible,
                hiddenWorkspaces = hidden,
                agents = current.agents.ifEmpty { MockData.taskOptions(macId, clock.nowMs()).agents },
            )
            _state.value = _state.value.copy(
                taskOptions = _state.value.taskOptions + (macId to TaskOptionsState.Ready(updated)),
            )
            TaskWorkspaceAddResult(
                clientMsgId = "mock-wa-${++seq}",
                ok = true,
                workspace = added,
                workspaces = visible,
                hiddenWorkspaces = hidden,
            )
        }
    }

    override suspend fun loadTaskSkills(macId: String, workspaceId: String, agentKind: String, forceReload: Boolean) {
        mutex.withLock {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: return
            val key = TaskSkillsKey(macId, workspaceId, agentKind)
            if (mac.link != MacLink.ONLINE || !mac.caps.taskSkills) {
                _state.value = _state.value.copy(
                    taskSkills = _state.value.taskSkills + (key to TaskSkillsState.Failed("unsupported")),
                )
                return
            }
            seq += 1L
            val skills = MockData.taskSkills("sk-$seq", workspaceId, agentKind)
            _state.value = _state.value.copy(
                taskSkills = _state.value.taskSkills + (key to TaskSkillsState.Ready(skills)),
            )
        }
    }

    override suspend fun loadTaskTodos(macId: String, workspaceId: String) {
        mutex.withLock {
            val todos = todoListsByKey["$macId|$workspaceId"]?.pending?.map {
                TodoOption(it.id, it.text, it.auto, it.att)
            } ?: MockData.taskTodos(workspaceId)
            _state.value = _state.value.copy(
                taskTodos = _state.value.taskTodos + (EngineState.todosKey(macId, workspaceId) to todos),
            )
        }
    }

    override suspend fun createTask(macId: String, draft: TaskDraft, progress: (Double) -> Unit): String {
        if (draft.permission !in TaskCreate.VALID_PERMISSIONS ||
            (draft.speed != null && draft.agentKind != "codex") ||
            (draft.allowMax && draft.agentKind != "cursor")
        ) {
            throw BackendException.Invalid("invalid")
        }
        mutex.withLock { requireOnlineMacLocked(macId) }
        if (draft.files.isNotEmpty()) {
            progress(0.5)
            pause(100L)
            progress(1.0)
        }
        val id = Bytes.newMsgId()
        createdTasks.add(draft)
        val initial = TaskProgress(
            id = id,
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
        )
        mutex.withLock {
            taskDraftsById[id] = draft
            _state.value = _state.value.copy(tasks = listOf(initial) + _state.value.tasks)
            scheduleTaskProgressionLocked(id, macId, draft)
        }
        return id
    }

    override suspend fun retryTask(id: String) {
        mutex.withLock {
            val existing = _state.value.tasks.firstOrNull { it.id == id } ?: throw BackendException.UnknownRequest()
            val draft = taskDraftsById[id] ?: throw BackendException.UnknownRequest()
            requireOnlineMacLocked(existing.macId)
            if (!existing.canRetry) return
            updateTaskLocked(id) { it.copy(stage = "sending", reason = null) }
            scheduleTaskProgressionLocked(id, existing.macId, draft)
        }
    }

    override suspend fun dismissTask(id: String) {
        mutex.withLock {
            taskJobs.remove(id)?.cancel()
            taskDraftsById.remove(id)
            _state.value = _state.value.copy(tasks = _state.value.tasks.filterNot { it.id == id })
        }
    }

    override suspend fun takeSlot(macId: String) {
        mutex.withLock {
            requireOnlineMacLocked(macId)
            _state.value = _state.value.copy(
                macs = _state.value.macs.map { m ->
                    if (m.id == macId) m.copy(slot = SlotInfo(active = true, autoActivation = m.slot?.autoActivation ?: false)) else m
                },
            )
        }
    }

    // MARK: Away Mode

    private fun AwayState.withGlobalAway(value: AwayGlobal?): AwayState =
        if (muteAll == true) this else copy(global = value)

    override suspend fun setAway(macId: String, on: Boolean, note: String?) {
        val cleaned = AwayNote.clean(note)
        mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            if (!mac.caps.away) throw BackendException.Rejected("unsupported")
            awayCalls.add(MockAwayCall(macId, null, if (on) "on" else "off", cleaned))
            mutateAwayLocked(macId) { cur ->
                cur.withGlobalAway(if (on) AwayGlobal(clock.nowMs(), cleaned, 0) else null)
            }
        }
    }

    override suspend fun setHostMute(macId: String, muted: Boolean, allAgents: Boolean) =
        setMute(macId, null, muted, allAgents)

    override suspend fun setAgentMute(macId: String, agent: String, muted: Boolean) =
        setMute(macId, agent, muted, allAgents = false)

    private suspend fun setMute(macId: String, agent: String?, muted: Boolean, allAgents: Boolean): AwayMuteResult = mutex.withLock {
        val mac = requireOnlineMacLocked(macId)
        if (!mac.caps.agentMute) throw BackendException.Rejected("unsupported")
        if (agent != null && agent !in mac.configuredAgents && agent !in mac.mutedAgents) {
            return@withLock AwayMuteResult.InvalidAgent
        }
        if (muted) {
            val pending = _state.value.muteBlockers(macId, agent)
            if (pending.isNotEmpty()) {
                return@withLock AwayMuteResult.BlockedByPending(
                    pending.size, pending.map { it.summary.agent.kind }.distinct(), pending.first().requestId,
                )
            }
        }
        mutateAwayLocked(macId) { state ->
            if (agent == null) {
                state.copy(
                    global = if (muted || mac.isHostMuted) null else state.global,
                    muteAll = muted,
                    mutedAgents = if (!muted && allAgents) null else state.mutedAgents,
                )
            } else {
                val agents = mac.mutedAgents.toMutableSet()
                if (muted) agents.add(agent) else agents.remove(agent)
                state.copy(mutedAgents = agents.toList().ifEmpty { null })
            }
        }
        AwayMuteResult.Ok
    }

    override suspend fun setSessionAway(macId: String, sessionId: String, setting: AwaySessionSetting, note: String?) {
        val cleaned = AwayNote.clean(note)
        mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            if (!mac.caps.away) throw BackendException.Rejected("unsupported")
            awayCalls.add(MockAwayCall(macId, sessionId, setting.wireValue, cleaned))
            mutateAwayLocked(macId) { cur ->
                val filtered = cur.sessions.filterNot { it.sessionId == sessionId }
                val updated = if (setting == AwaySessionSetting.FOLLOW) {
                    filtered
                } else {
                    filtered + AwaySession(sessionId, setting.wireValue, clock.nowMs(), cleaned)
                }
                cur.copy(sessions = updated)
            }
        }
    }

    override suspend fun endAllAway() {
        endAllAwayResults()
    }

    override suspend fun endAllAwayResults(): Map<String, EndAwayResult> = mutex.withLock {
        val results = _state.value.macs.filter { it.isGlobalAway }.associate { mac ->
            mac.id to when {
                mac.link != MacLink.ONLINE -> EndAwayResult.OFFLINE
                !mac.caps.away -> EndAwayResult.UNSUPPORTED
                else -> {
                    awayCalls.add(MockAwayCall(mac.id, null, "off", null))
                    mutateAwayLocked(mac.id) { it.withGlobalAway(null) }
                    EndAwayResult.PUBLISHED
                }
            }
        }
        _state.value = _state.value.copy(endAwayResults = results)
        results
    }

    // MARK: Session Marks & Titles

    override suspend fun editSessionMark(macId: String, agentKey: String, mark: MarkView?): MarkView? {
        sessionEditCalls.add(MockSessionEditCall(macId, agentKey, mark, null))
        val fail = failNextSessionEditReason
        if (fail != null) {
            failNextSessionEditReason = null
            throw BackendException.Rejected(fail)
        }
        return mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            if (!mac.caps.sessionMarks) throw BackendException.Rejected("unsupported")
            val stored = mark?.let { m ->
                if (!SessionMarkRules.isColor(m.color)) throw BackendException.Rejected("invalid color")
                val glyph = SessionMarkRules.normalizeGlyph(m.glyph)
                    ?: throw BackendException.Rejected("invalid glyph")
                val label = SessionMarkRules.normalizeLabel(m.label)
                    ?: throw BackendException.Rejected("invalid label")
                MarkView(glyph = glyph, color = m.color, label = label)
            }
            val entries = _state.value.marks.entries(macId).filterNot { it.key == agentKey }.toMutableList()
            if (stored != null) {
                entries.add(MarkEntry(agentKey, stored.glyph, stored.color, stored.label, clock.nowMs()))
            }
            val nextBook = _state.value.marks.withMacEntries(macId, entries)
            _state.value = _state.value.copy(marks = nextBook)
            stored
        }
    }

    override suspend fun editSessionTitle(macId: String, agentKey: String, title: String): SessionTitleView {
        sessionEditCalls.add(MockSessionEditCall(macId, agentKey, null, title))
        val fail = failNextSessionEditReason
        if (fail != null) {
            failNextSessionEditReason = null
            throw BackendException.Rejected(fail)
        }
        return mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            if (!mac.caps.sessionMarks) throw BackendException.Rejected("unsupported")
            val cleaned = title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            if (cleaned.isEmpty()) throw BackendException.Rejected("empty title")

            val running = _state.value.agents.firstOrNull { it.macId == macId && it.agentKey == agentKey }?.isWorking == true
            _state.value = _state.value.copy(
                agents = _state.value.agents.map { a ->
                    if (a.macId == macId && a.agentKey == agentKey) a.copy(view = a.view.copy(title = cleaned)) else a
                },
                inbox = _state.value.inbox.map { item ->
                    if (item.macId == macId && item.view?.agentKey == agentKey) {
                        item.copy(
                            summary = item.summary.copy(sessionTitle = cleaned),
                            view = item.view?.copy(sessionTitle = cleaned),
                        )
                    } else {
                        item
                    }
                },
            )
            val tlKey = "$macId|$agentKey"
            val list = titleTimelinesByKey.getOrPut(tlKey) { mutableListOf() }
            list.add(SessionTitleChange(clock.nowMs(), cleaned, "manual"))

            SessionTitleView(
                title = cleaned,
                layers = listOf(
                    SessionTitleLayer("askhuman", "done", "saved"),
                    SessionTitleLayer(
                        id = "terminal",
                        state = if (running) "done" else "skipped",
                        detail = if (running) "updated tab title" else "the Agent is not running",
                    ),
                    SessionTitleLayer("native", "queued", "synced on next turn", level = "later"),
                ),
            )
        }
    }

    // MARK: Todos

    override suspend fun todoProjects(macId: String): TodoProjects = mutex.withLock {
        val mac = requireOnlineMacLocked(macId)
        if (!mac.caps.todos) throw BackendException.Rejected("unsupported")
        val isIcloud = macId in syncingTodoMacs
        val rows = todoRowsByMac[macId].orEmpty().map { row ->
            val list = todoListsByKey["$macId|${row.id}"]
            if (list != null) {
                row.copy(pending = list.pending.size.toLong(), history = list.history.size.toLong())
            } else {
                row
            }
        }
        TodoProjects(
            rev = todoRev,
            mode = if (isIcloud) "icloud" else "local",
            sync = if (isIcloud) MockData.todoSyncInfo(clock.nowMs()) else null,
            projects = rows,
        )
    }

    private fun resolveMockTodoProjectId(projectId: String): String = when (projectId) {
        TodoProjectId.of("proj-sample-app") -> MockData.TODO_PROJECT_SAMPLE_APP
        TodoProjectId.of("proj-billing") -> MockData.TODO_PROJECT_BILLING
        TodoProjectId.of("proj-docs") -> MockData.TODO_PROJECT_DOCS
        else -> projectId
    }

    override suspend fun todoList(macId: String, projectId: String): ProjectTodos = mutex.withLock {
        val mac = requireOnlineMacLocked(macId)
        if (!mac.caps.todos) throw BackendException.Rejected("unsupported")
        val resolvedId = resolveMockTodoProjectId(projectId)
        val base = todoListsByKey["$macId|$resolvedId"]
            ?: ProjectTodos(id = projectId, found = false, rev = todoRev, name = projectId)
        applyCollabOverlayLocked(base)
    }

    override suspend fun todoApply(macId: String, operation: TodoOperation): TodoAck {
        todoOps.add(operation)
        val fail = failNextTodoWriteReason
        if (fail != null) {
            failNextTodoWriteReason = null
            throw BackendException.Rejected(fail)
        }
        return mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            if (!mac.caps.todos) throw BackendException.Rejected("unsupported")
            todoAcksByMsgId[operation.clientMsgId]?.let { return@withLock it }

            val resolvedId = resolveMockTodoProjectId(operation.id)
            val key = "$macId|$resolvedId"
            val current = todoListsByKey[key] ?: return@withLock TodoAck(operation.clientMsgId, "notFound")
            var pending = current.pending.toMutableList()
            var history = current.history.toMutableList()
            var createdTodoId: String? = operation.todoId

            when (operation.op) {
                TodoOperation.OP_ADD -> {
                    seq += 1L
                    val newId = "todo-new-$seq"
                    createdTodoId = newId
                    pending.add(TodoItem(newId, operation.text.orEmpty(), clock.nowMs(), auto = operation.auto == true))
                }
                TodoOperation.OP_EDIT -> {
                    val idx = pending.indexOfFirst { it.id == operation.todoId }
                    if (idx < 0) return@withLock TodoAck(operation.clientMsgId, "notFound")
                    val old = pending[idx]
                    pending[idx] = old.copy(
                        text = operation.text ?: old.text,
                        auto = operation.auto ?: old.auto,
                    )
                }
                TodoOperation.OP_COMPLETE -> {
                    val idx = pending.indexOfFirst { it.id == operation.todoId }
                    if (idx < 0) return@withLock TodoAck(operation.clientMsgId, "notFound")
                    val item = pending.removeAt(idx)
                    history.add(0, TodoDoneItem(item.id, item.text, item.createdAtMs, clock.nowMs(), item.agent, item.att))
                }
                TodoOperation.OP_RESTORE -> {
                    val idx = history.indexOfFirst { it.id == operation.todoId }
                    if (idx < 0) return@withLock TodoAck(operation.clientMsgId, "notFound")
                    val item = history.removeAt(idx)
                    pending.add(TodoItem(item.id, item.text, item.createdAtMs, item.agent, att = item.att))
                }
                TodoOperation.OP_REMOVE -> {
                    val removedP = pending.removeAll { it.id == operation.todoId }
                    val removedH = history.removeAll { it.id == operation.todoId }
                    if (!removedP && !removedH) return@withLock TodoAck(operation.clientMsgId, "notFound")
                }
                TodoOperation.OP_REORDER -> {
                    val order = operation.order.orEmpty()
                    val byId = pending.associateBy { it.id }
                    val reordered = order.mapNotNull { byId[it] } + pending.filterNot { it.id in order }
                    pending = reordered.toMutableList()
                }
                TodoOperation.OP_RELEASE -> {
                    val tid = operation.todoId ?: return@withLock TodoAck(operation.clientMsgId, "notFound")
                    val prev = todoCollabById[tid] ?: MockTodoCollab()
                    todoCollabById[tid] = prev.copy(claimedBy = null, claimUntilMs = 0L)
                }
                TodoOperation.OP_REMIND -> {
                    val tid = operation.todoId ?: return@withLock TodoAck(operation.clientMsgId, "notFound")
                    val on = operation.on ?: return@withLock TodoAck(operation.clientMsgId, "rejected", reason = "invalid")
                    val prev = todoCollabById[tid] ?: MockTodoCollab()
                    todoCollabById[tid] = prev.copy(reminderOnly = on)
                }
                TodoOperation.OP_NOTE -> {
                    val tid = operation.todoId ?: return@withLock TodoAck(operation.clientMsgId, "notFound")
                    val prev = todoCollabById[tid] ?: MockTodoCollab()
                    seq += 1L
                    val entry = TodoThreadEntry("entry-human-$seq", clock.nowMs(), human = true, kind = "note", text = operation.text.orEmpty())
                    todoCollabById[tid] = prev.copy(thread = prev.thread + entry)
                }
                else -> return@withLock TodoAck(operation.clientMsgId, "rejected", reason = "unsupported")
            }

            todoRev += 1L
            val saved = current.copy(
                rev = todoRev,
                pending = pending,
                pendingTotal = pending.size.toLong(),
                history = history,
                historyTotal = history.size.toLong(),
            )
            todoListsByKey[key] = saved
            val ack = TodoAck(
                clientMsgId = operation.clientMsgId,
                status = "ok",
                todoId = createdTodoId,
                list = applyCollabOverlayLocked(saved),
            )
            todoAcksByMsgId[operation.clientMsgId] = ack
            ack
        }
    }

    override suspend fun todoDetail(macId: String, todoId: String): TodoDetail = mutex.withLock {
        val mac = requireOnlineMacLocked(macId)
        if (!mac.caps.messageRefs) throw BackendException.Rejected("unsupported")
        val collab = todoCollabById[todoId]
        for ((key, list) in todoListsByKey) {
            if (!key.startsWith("$macId|")) continue
            val pendingItem = list.pending.firstOrNull { it.id == todoId }
            if (pendingItem != null) {
                return@withLock TodoDetail(
                    todoId = todoId,
                    found = true,
                    rev = list.rev,
                    state = "pending",
                    project = TodoDetailProject(list.id, list.name),
                    text = pendingItem.text,
                    createdAtMs = pendingItem.createdAtMs,
                    agent = pendingItem.agent,
                    att = pendingItem.att,
                    claimedBy = if (collab != null) collab.claimedBy else pendingItem.claimedBy,
                    claimUntilMs = collab?.claimUntilMs ?: 0L,
                    reminderOnly = if (collab != null) collab.reminderOnly else pendingItem.reminderOnly,
                    thread = collab?.thread.orEmpty(),
                    threadTotal = (collab?.thread?.size ?: 0).toLong(),
                )
            }
            val doneItem = list.history.firstOrNull { it.id == todoId }
            if (doneItem != null) {
                return@withLock TodoDetail(
                    todoId = todoId,
                    found = true,
                    rev = list.rev,
                    state = "done",
                    project = TodoDetailProject(list.id, list.name),
                    text = doneItem.text,
                    createdAtMs = doneItem.createdAtMs,
                    agent = doneItem.agent,
                    att = doneItem.att,
                    doneAtMs = doneItem.doneAtMs,
                    doneBy = if (collab != null) collab.doneBy else doneItem.doneBy,
                    thread = collab?.thread.orEmpty(),
                    threadTotal = (collab?.thread?.size ?: 0).toLong(),
                )
            }
        }
        TodoDetail(todoId = todoId, found = false, rev = todoRev, state = "gone", text = "")
    }

    override suspend fun todoWatch(macId: String, on: Boolean) {
        mutex.withLock {
            if (on) todoWatchers.add(macId) else todoWatchers.remove(macId)
        }
    }

    // MARK: History & Session History

    override suspend fun sessionHistory(
        macId: String,
        agentKey: String,
        beforeMs: Long,
        beforeId: String?,
        limit: Int,
    ): SessionHistory {
        sessionHistoryCalls.add(MockSessionHistoryCall(macId, agentKey, beforeMs, beforeId, limit))
        return mutex.withLock {
            val mac = requireOnlineMacLocked(macId)
            if (!mac.caps.sessionHistory) throw BackendException.Rejected("unsupported")
            val all = sessionHistoriesByAgent[agentKey].orEmpty()
            val clamped = limit.coerceIn(1, Wire.SESSION_HISTORY_PAGE_MAX)
            val older = all.filter { ex ->
                ex.at < beforeMs || (ex.at == beforeMs && beforeId != null && ex.id < beforeId)
            }
            val page = older.take(clamped)
            val more = older.size > clamped
            val titles = titleTimelinesByKey["$macId|$agentKey"]?.toList().orEmpty()
            SessionHistory(
                reqId = Bytes.newMsgId(),
                agentKey = agentKey,
                items = page,
                more = more,
                titleHistory = titles,
            )
        }
    }

    override suspend fun sessionExchange(macId: String, id: String): SessionExchange? = mutex.withLock {
        val mac = requireOnlineMacLocked(macId)
        if (!mac.caps.historyPictures) throw BackendException.Rejected("unsupported")
        sessionHistoriesByAgent.values.asSequence().flatten().firstOrNull { it.id == id }
    }

    override suspend fun history(): List<HistoryEntry> = mutex.withLock { historyEntries.toList() }

    override suspend fun titleTimelines(): Map<String, List<SessionTitleChange>> = mutex.withLock {
        titleTimelinesByKey.mapValues { it.value.toList() }
    }

    override suspend fun deleteHistory(id: String) {
        mutex.withLock {
            historyEntries.removeAll { it.id == id }
            _state.value = _state.value.copy(historyRevision = _state.value.historyRevision + 1)
        }
    }

    override suspend fun clearHistory() {
        mutex.withLock {
            historyEntries.clear()
            _state.value = _state.value.copy(historyRevision = _state.value.historyRevision + 1)
        }
    }

    // MARK: Push & Traffic

    override suspend fun updatePushToken(token: ByteArray?) {
        mutex.withLock {
            _state.value = _state.value.copy(
                push = if (token != null && token.isNotEmpty()) {
                    PushStatus.Registered(clock.nowMs() + 30L * 86_400_000L)
                } else {
                    PushStatus.NoToken
                },
            )
        }
    }

    override suspend fun refreshTraffic() {
        mutex.withLock {
            val (stats, broker) = MockData.trafficSnapshot(clock.nowMs(), nearQuota = scenario == MockScenario.QUOTA)
            _state.value = _state.value.copy(traffic = stats, brokerTraffic = broker)
        }
    }

    // MARK: Live UI-Test & Demo Trigger Helpers

    /** Injects a live arriving request into the inbox and emits [EngineEvent.RequestArrived]. */
    suspend fun simulateArrival(
        macId: String = MockData.HOME_MAC_ID,
        request: RequestView,
        glowOnly: Boolean = request.isQuietNote,
    ) {
        val inBg = mutex.withLock {
            val macName = _state.value.macs.firstOrNull { it.id == macId }?.name ?: "MacBook Pro"
            val item = MockData.toInboxItem(macId, macName, request, unread = true, receivedAtMs = clock.nowMs())
            val next = listOf(item) + _state.value.inbox.filterNot { it.id == item.id }
            _state.value = _state.value.copy(inbox = next)
            refreshCountsLocked()
            !_state.value.uiForeground && _state.value.serviceActive
        }
        _events.tryEmit(
            EngineEvent.RequestArrived(
                macId = macId,
                requestId = request.id,
                glowOnly = glowOnly,
                observedMonoMs = clock.monoMs(),
                inBackgroundService = inBg,
            ),
        )
    }

    /** Resolves an active inbox request externally (e.g. answered on desktop) and emits [EngineEvent.RequestFinished]. */
    suspend fun simulateEndedRequest(
        macId: String,
        requestId: String,
        outcome: HistoryOutcome = HistoryOutcome.ANSWERED_ELSEWHERE,
        answeredBy: String? = "Desktop Popup",
    ) {
        mutex.withLock {
            completeRequestLocked(macId, requestId, outcome, answeredBy = answeredBy, summary = null)
        }
    }

    /** Transitions [macId] between [MacLink.MAC_OFFLINE] and [MacLink.ONLINE]. */
    suspend fun simulateOfflineMac(macId: String, offline: Boolean) {
        mutex.withLock {
            val nextLink = if (offline) MacLink.MAC_OFFLINE else MacLink.ONLINE
            _state.value = _state.value.copy(
                macs = _state.value.macs.map { m ->
                    if (m.id == macId) m.copy(link = nextLink) else m
                },
                tasks = _state.value.tasks.map { task ->
                    if (!offline || task.macId != macId || !task.isActive) return@map task
                    taskJobs.remove(task.id)?.cancel()
                    task.copy(stage = if (task.stage == "sending") "failed" else "lost", reason = "connection")
                },
            )
        }
    }

    /** Emits a live [EngineEvent.FollowEventReceived] notification for a followed agent. */
    suspend fun simulateFollowEvent(
        macId: String = MockData.HOME_MAC_ID,
        agentKey: String = MockData.WORKING_AGENT_KEY,
        kind: String = "finished",
        preview: String? = "All 42 regression tests passed.",
    ) {
        val (agent, inBg) = mutex.withLock {
            val a = _state.value.agents.firstOrNull { it.macId == macId && it.agentKey == agentKey }
            a to (!_state.value.uiForeground && _state.value.serviceActive)
        }
        val event = FollowEvent(
            agentKey = agentKey,
            kind = kind,
            title = agent?.view?.title ?: "Agent task",
            project = agent?.view?.project?.name ?: "SampleApp",
            preview = preview.orEmpty(),
        )
        _events.tryEmit(EngineEvent.FollowEventReceived(macId, event, inBackgroundService = inBg))
    }

    /** Bumps todo rev and notifies watchers via [EngineEvent.TodoChangedEvent]. */
    suspend fun simulateTodoChange(macId: String = MockData.HOME_MAC_ID) {
        val rev = mutex.withLock {
            todoRev += 1L
            todoRev
        }
        _events.tryEmit(EngineEvent.TodoChangedEvent(macId, rev))
    }

    // MARK: Internal Helpers

    private fun loadScenarioLocked(target: MockScenario) {
        scenario = target
        val nowMs = clock.nowMs()
        removedForNow.clear()
        failedSubmissions.clear()
        stagedUploads.clear()
        interjectQueues.clear()
        taskDraftsById.clear()
        todoAcksByMsgId.clear()
        todoWatchers.clear()
        todoRev = 1L

        val todoSample = MockData.todoSample(nowMs)
        todoRowsByMac.clear()
        todoSample.rows.forEach { (k, v) -> todoRowsByMac[k] = v.toMutableList() }
        todoListsByKey.clear()
        todoListsByKey.putAll(todoSample.lists)
        todoCollabById.clear()
        todoCollabById.putAll(todoSample.collab)
        syncingTodoMacs.clear()
        syncingTodoMacs.add(MockData.HOME_MAC_ID)

        historyEntries.clear()
        titleTimelinesByKey.clear()
        sessionHistoriesByAgent.clear()

        if (target == MockScenario.EMPTY) {
            _state.value = EngineState(
                pairingsLoaded = true,
                phase = ConnectionPhase.Idle,
                uiForeground = _state.value.uiForeground,
                serviceActive = _state.value.serviceActive,
                historyRevision = _state.value.historyRevision + 1,
            )
            return
        }

        MockData.titleTimelines(nowMs).forEach { (k, v) -> titleTimelinesByKey[k] = v.toMutableList() }
        sessionHistoriesByAgent.putAll(MockData.sessionHistories(nowMs))
        historyEntries.addAll(MockData.historyEntries(nowMs))

        val link = when (target) {
            MockScenario.OFFLINE -> MacLink.MAC_OFFLINE
            MockScenario.SYNCING -> MacLink.CONNECTING
            else -> MacLink.ONLINE
        }
        val caps = if (target == MockScenario.OUTDATED) MockData.outdatedCaps else MockData.fullCaps
        val macs = MockData.macs(
            nowMs = nowMs,
            link = link,
            caps = caps,
            awayOnHome = target == MockScenario.AWAY_ON,
            studioSlotHeldElsewhere = target == MockScenario.SLOT_TAKEOVER,
        )
        val inbox = when (target) {
            MockScenario.CAUGHT_UP, MockScenario.SYNCING -> emptyList()
            MockScenario.MARKDOWN -> listOf(
                MockData.toInboxItem(MockData.HOME_MAC_ID, "MacBook Pro", MockData.migrationShowcaseAsk(nowMs), true, nowMs - 95_000L),
            )
            MockScenario.SESSION_PAGE -> MockData.foldedSessionPageItems(nowMs)
            MockScenario.CONFIRM -> listOf(
                MockData.toInboxItem(MockData.STUDIO_MAC_ID, "Mac Studio", MockData.deployConfirm(nowMs), true, nowMs - 45_000L),
            )
            MockScenario.NOTES_ONLY -> MockData.notesOnlyItems(nowMs)
            else -> MockData.demoInbox(nowMs, escalatedMigration = target == MockScenario.AWAY_ON)
        }
        val agents = if (target == MockScenario.SYNCING) emptyList() else MockData.agents(nowMs)
        val tasks = if (target == MockScenario.AGENTS_COLLAB || target == MockScenario.DEMO) {
            MockData.initialStartingTasks(nowMs)
        } else {
            emptyList()
        }
        val marks = if (caps.sessionMarks) MockData.marks(nowMs) else MarkBook()
        val (phoneTraffic, brokerTraffic) = MockData.trafficSnapshot(nowMs, nearQuota = target == MockScenario.QUOTA)
        val phase = when (target) {
            MockScenario.SYNCING -> ConnectionPhase.Connecting("tls")
            else -> ConnectionPhase.Connected("tls")
        }

        _state.value = EngineState(
            pairingsLoaded = true,
            phase = phase,
            uiForeground = _state.value.uiForeground,
            serviceActive = _state.value.serviceActive,
            macs = macs,
            inbox = inbox,
            brokerHost = "broker.example.invalid",
            traffic = phoneTraffic,
            brokerTraffic = brokerTraffic,
            agents = agents,
            tasks = tasks,
            marks = marks,
            push = PushStatus.Registered(nowMs + 30L * 86_400_000L),
            historyRevision = _state.value.historyRevision + 1,
        )
        refreshCountsLocked()
    }

    private fun requireOnlineMacLocked(macId: String): MacState {
        val mac = _state.value.macs.firstOrNull { it.id == macId } ?: throw BackendException.UnknownMac()
        if (mac.link != MacLink.ONLINE) throw BackendException.MacOffline()
        return mac
    }

    private fun updateRequestStateLocked(
        macId: String,
        requestId: String,
        state: RequestState,
        action: String?,
        rejection: SubmissionVerdict.Rejected? = null,
    ) {
        _state.value = _state.value.copy(
            inbox = _state.value.inbox.map { item ->
                if (item.macId == macId && item.requestId == requestId) {
                    item.copy(state = state, submissionAction = action, unread = false, rejection = rejection)
                } else {
                    item
                }
            },
        )
    }

    private fun completeRequestLocked(
        macId: String,
        requestId: String,
        outcome: HistoryOutcome,
        answeredBy: String?,
        summary: String?,
        record: MockSubmission? = null,
        choice: String? = null,
    ) {
        val cur = _state.value
        val existing = cur.inbox.firstOrNull { it.macId == macId && it.requestId == requestId }
        if (existing?.view != null) {
            historyEntries.removeAll { it.id == existing.id }
            historyEntries.add(
                0,
                HistoryEntry(
                    id = existing.id,
                    macId = macId,
                    macName = existing.macName,
                    request = existing.view!!,
                    outcome = outcome,
                    answeredBy = answeredBy,
                    answeredAtMs = clock.nowMs(),
                    answerSummary = summary,
                    answers = record?.answers.orEmpty(),
                    annotations = record?.annotations.orEmpty(),
                    attachmentAnnotations = record?.attachmentAnnotations.orEmpty(),
                    confirmChoice = choice,
                    confirmWireIndex = record?.wireIndex,
                    confirmInput = record?.input,
                ),
            )
        }
        val id = existing?.state?.submissionId
        val verdicts = if (id == null) cur.submissions else {
            failedSubmissions.remove(id)
            val verdict = if (id == record?.clientMsgId) SubmissionVerdict.Accepted
                else SubmissionVerdict.EndedElsewhere(outcome, answeredBy)
            cur.submissions + (SubmissionKey(macId, requestId, id) to verdict)
        }
        _state.value = cur.copy(
            submissions = verdicts,
            inbox = cur.inbox.filterNot { it.macId == macId && it.requestId == requestId },
            historyRevision = cur.historyRevision + 1,
        )
        refreshCountsLocked()
        _events.tryEmit(EngineEvent.RequestFinished(macId, requestId, outcome, answeredBy, record?.clientMsgId))
    }

    private fun refreshCountsLocked() {
        val cur = _state.value
        val counts = cur.inbox.groupingBy { it.macId }.eachCount()
        _state.value = cur.copy(
            macs = cur.macs.map { m -> m.copy(pendingCount = counts[m.id] ?: 0) },
        )
    }

    private fun updatePendingInterjectLocked(macId: String, agentKey: String, pending: Long) {
        _state.value = _state.value.copy(
            agents = _state.value.agents.map { a ->
                if (a.macId == macId && a.agentKey == agentKey) a.copy(view = a.view.copy(pendingInterject = pending)) else a
            },
        )
    }

    private fun updateTaskLocked(id: String, transform: (TaskProgress) -> TaskProgress) {
        _state.value = _state.value.copy(
            tasks = _state.value.tasks.map { if (it.id == id) transform(it) else it },
        )
    }

    private fun scheduleTaskProgressionLocked(taskId: String, macId: String, draft: TaskDraft) {
        taskJobs.remove(taskId)?.cancel()
        taskJobs[taskId] = scope.launch {
            pause(150L)
            val fail = failNextTaskReason
            if (fail != null) {
                failNextTaskReason = null
                mutex.withLock {
                    updateTaskLocked(taskId) {
                        if (fail == "unmatched") it.copy(stage = "unmatched") else it.copy(stage = "failed", reason = fail)
                    }
                }
                return@launch
            }
            mutex.withLock {
                updateTaskLocked(taskId) {
                    it.copy(stage = "launching", launchLocation = TaskLaunchLocation.from("terminal", draft.agentKind))
                }
            }
            pause(250L)
            mutex.withLock {
                seq += 1L
                val sessionId = "task-$seq"
                val newKey = "${draft.agentKind}:$sessionId"
                val macName = _state.value.macs.firstOrNull { it.id == macId }?.name ?: "MacBook Pro"
                val spawned = AgentItem(
                    macId = macId,
                    macName = macName,
                    view = AgentView(
                        key = newKey,
                        kind = draft.agentKind,
                        kindLabel = draft.agentLabel,
                        sessionId = sessionId,
                        title = draft.text.lineSequence().firstOrNull()?.take(60)?.ifBlank { "New task" } ?: "New task",
                        project = ProjectRef(draft.workspaceId, draft.workspaceName),
                        state = "working",
                        startedAt = clock.nowMs(),
                        lastActivityAt = clock.nowMs(),
                        canInterject = CanInterject(ok = true),
                        followed = true,
                    ),
                )
                val nextBook = if (draft.mark != null) {
                    val entries = _state.value.marks.entries(macId).filterNot { it.key == newKey } +
                        MarkEntry(newKey, draft.mark!!.glyph, draft.mark!!.color, draft.mark!!.label, clock.nowMs())
                    _state.value.marks.withMacEntries(macId, entries)
                } else {
                    _state.value.marks
                }
                _state.value = _state.value.copy(
                    agents = listOf(spawned) + _state.value.agents,
                    marks = nextBook,
                )
                updateTaskLocked(taskId) {
                    it.copy(
                        stage = "watching",
                        agentKey = newKey,
                        launchLocation = TaskLaunchLocation.from("terminal", draft.agentKind),
                    )
                }
            }
        }
    }

    private fun applyDirectiveLocked(directive: AnswerDirective, macId: String, item: InboxItem) {
        val sessionId = item.view?.agentKey?.substringAfter(':', "")?.takeIf { it.isNotEmpty() }
        mutateAwayLocked(macId) { cur ->
            when {
                directive.kind == "away" && directive.scope == "global" ->
                    cur.withGlobalAway(AwayGlobal(clock.nowMs(), directive.note, 0))
                directive.kind == "away" && sessionId != null ->
                    cur.copy(sessions = cur.sessions.filterNot { it.sessionId == sessionId } + AwaySession(sessionId, "away", clock.nowMs(), directive.note))
                directive.kind == "mute" && sessionId != null ->
                    cur.copy(sessions = cur.sessions.filterNot { it.sessionId == sessionId } + AwaySession(sessionId, "mute", clock.nowMs()))
                else -> cur
            }
        }
    }

    private fun mutateAwayLocked(macId: String, transform: (AwayState) -> AwayState) {
        _state.value = _state.value.copy(
            macs = _state.value.macs.map { m ->
                if (m.id == macId) {
                    val base = m.away ?: AwayState(rev = 0L)
                    val updated = transform(base)
                    if (updated == base) m else m.copy(away = updated.copy(rev = base.rev + 1L))
                } else {
                    m
                }
            },
        )
    }

    private fun applyCollabOverlayLocked(list: ProjectTodos): ProjectTodos {
        val pending = list.pending.map { item ->
            val c = todoCollabById[item.id] ?: return@map item
            item.copy(
                claimedBy = c.claimedBy,
                reminderOnly = c.reminderOnly,
                waiting = c.waiting,
                thread = c.thread.size.toLong(),
            )
        }
        val history = list.history.map { done ->
            val c = todoCollabById[done.id] ?: return@map done
            done.copy(doneBy = c.doneBy ?: done.doneBy, thread = c.thread.size.toLong())
        }
        return list.copy(pending = pending, history = history)
    }

    private fun cancelBackgroundJobsLocked() {
        watchJobs.values.forEach { it.cancel() }
        watchJobs.clear()
        taskJobs.values.forEach { it.cancel() }
        taskJobs.clear()
        pairingJob?.cancel()
        pairingJob = null
        settleJob?.cancel()
        settleJob = null
    }

    private suspend fun pause(baseMs: Long) {
        val scaled = (baseMs * latencyScale).toLong()
        if (scaled > 0L) delay(scaled)
    }
}
