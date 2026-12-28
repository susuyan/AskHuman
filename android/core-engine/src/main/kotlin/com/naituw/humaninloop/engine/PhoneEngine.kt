package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AnswerAck
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.AssetChunk
import com.naituw.humaninloop.protocol.AssetError
import com.naituw.humaninloop.protocol.AssetGet
import com.naituw.humaninloop.protocol.AssetLink
import com.naituw.humaninloop.protocol.AssetLinkGet
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AwayAgentSet
import com.naituw.humaninloop.protocol.AwayMuteAck
import com.naituw.humaninloop.protocol.AwaySet
import com.naituw.humaninloop.protocol.AwaySessionSet
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmAck
import com.naituw.humaninloop.protocol.ConfirmDecide
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.DirectRequest
import com.naituw.humaninloop.protocol.EnvelopeException
import com.naituw.humaninloop.protocol.ErrorBody
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.FollowSet
import com.naituw.humaninloop.protocol.FollowState
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.HelloAck
import com.naituw.humaninloop.protocol.HistoryExchange
import com.naituw.humaninloop.protocol.HistoryExchangeGet
import com.naituw.humaninloop.protocol.HtmlChunk
import com.naituw.humaninloop.protocol.HtmlGet
import com.naituw.humaninloop.protocol.InboxSnapshot
import com.naituw.humaninloop.protocol.InterjectAck
import com.naituw.humaninloop.protocol.InterjectClear
import com.naituw.humaninloop.protocol.InterjectConsumed
import com.naituw.humaninloop.protocol.InterjectQuery
import com.naituw.humaninloop.protocol.InterjectSend
import com.naituw.humaninloop.protocol.InterjectState
import com.naituw.humaninloop.protocol.MacInfo
import com.naituw.humaninloop.protocol.MarkBook
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.MarksState
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.PairDone
import com.naituw.humaninloop.protocol.Ping
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Pong
import com.naituw.humaninloop.protocol.Presence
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
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.SessionTitleView
import com.naituw.humaninloop.protocol.SlotInfo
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
import com.naituw.humaninloop.protocol.TaskWorkspaceAddResult
import com.naituw.humaninloop.protocol.TaskWorkspaceBrowseResult
import com.naituw.humaninloop.protocol.TaskWorkspaceEditOp
import com.naituw.humaninloop.protocol.TaskWorkspaceEditResult
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoChanged
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoGet
import com.naituw.humaninloop.protocol.TodoListGet
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoOption
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoProjectsGet
import com.naituw.humaninloop.protocol.TodoWatch
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.protocol.TrafficSync
import com.naituw.humaninloop.protocol.Unpair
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
import com.naituw.humaninloop.protocol.WireMessage
import com.naituw.humaninloop.transport.BrokerClient
import com.naituw.humaninloop.transport.BrokerEvent
import com.naituw.humaninloop.transport.ConnectionState
import com.naituw.humaninloop.transport.DirectConnection
import com.naituw.humaninloop.transport.DirectDialer
import com.naituw.humaninloop.transport.ManagedBrokerConnection
import com.naituw.humaninloop.transport.PublishRateLimiter
import com.naituw.humaninloop.transport.RealDirectDialer
import com.naituw.humaninloop.transport.SelfEchoProbe
import com.naituw.humaninloop.transport.TrafficObserver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.KSerializer
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

/**
 * Serialized session engine driving MQTT transport, E2E wire protocol v1, pairing, multi-Mac
 * sync, outbox idempotency, agents/watch/interject, tasks, away mode, session marks, todos,
 * history, asset downloads/HTML block dedup, uploads, and traffic accounting.
 *
 * Mirrors iOS `PhoneEngine` actor with Android Foreground Service `fg = 1` support:
 * when [setServiceActive] is true and [setUiForeground] becomes false, the MQTT link stays alive
 * advertising `fg = 1` so Macs push live `request.new` / `request.resolved` / `follow.event`
 * directly without APNs/FCM, while `watch.open` and `todo.watch` are closed to minimize traffic.
 */
class PhoneEngine(
    internal val storage: EngineStorage,
    brokerClient: BrokerClient,
    internal val scope: CoroutineScope,
    internal val clock: EngineClock = SystemEngineClock,
    initialConfig: EngineConfig,
    internal val directDialer: DirectDialer = RealDirectDialer(),
) : RemoteBackend {
    constructor(
        vault: com.naituw.humaninloop.store.Vault,
        localStore: com.naituw.humaninloop.store.LocalStore,
        brokerClient: BrokerClient,
        scope: CoroutineScope,
        clock: EngineClock = SystemEngineClock,
        initialConfig: EngineConfig,
        directDialer: DirectDialer = RealDirectDialer(),
    ) : this(
        storage = CoreStoreEngineStorage(vault = vault, localStore = localStore, clock = clock),
        brokerClient = brokerClient,
        scope = scope,
        clock = clock,
        initialConfig = initialConfig,
        directDialer = directDialer,
    )

    internal val mutex = Mutex()
    internal var config: EngineConfig = initialConfig

    internal val connection: ManagedBrokerConnection = ManagedBrokerConnection(
        client = brokerClient,
        scope = scope,
        clockMs = { clock.nowMs() },
        echoProbe = SelfEchoProbe(clockMs = { System.nanoTime() / 1_000_000L }),
        rateLimiter = PublishRateLimiter(clockMs = { System.nanoTime() / 1_000_000L }),
    )

    private val _state = MutableStateFlow(EngineState())
    override val state: StateFlow<EngineState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(
        replay = 0,
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    private val trafficWrites = Channel<Unit>(Channel.CONFLATED)
    private val trafficWriter = Mutex()
    private var trafficStorageIssue = false
    private var pairingStorageIssue = false
    private var trafficJob: Job? = null

    internal fun trafficChanged() {
        trafficWrites.trySend(Unit)
    }

    internal fun classifyAsset(outbound: Boolean, payloadBytes: Int) {
        val host = currentBrokerHost ?: return
        storage.classifyAsset(host, clock.nowMs(), outbound, payloadBytes.toLong())
        trafficChanged()
    }

    internal suspend fun persistTraffic() {
        trafficWriter.withLock {
            val ok = withContext(Dispatchers.IO) { storage.persistTraffic() }
            mutex.withLock {
                trafficStorageIssue = !ok
                publishLocked()
            }
        }
    }

    /**
     * Traffic observer that can be passed to `HiveMqBrokerClient` / `LoopbackBroker.makeClient`
     * so exact MQTT wire bytes are recorded into [EngineStorage].
     */
    val trafficObserver: TrafficObserver = object : TrafficObserver {
        override fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean) {
            val host = currentBrokerHost ?: return
            if (!confirmed) return
            storage.recordPacket(host, clock.nowMs(), true, wireBytes.toLong(), payloadBytes.toLong())
            trafficChanged()
        }

        override fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean) {
            val host = currentBrokerHost ?: return
            storage.recordPacket(host, clock.nowMs(), false, wireBytes.toLong(), payloadBytes.toLong())
            trafficChanged()
        }
    }

    // Connection & lifecycle state.
    internal var started = false
    internal var uiForeground = false
    internal var serviceActive = false
    internal var backgroundedAtMonoMs: Long? = null
    internal var activeExports = 0
    internal var troubleNotice = false
    internal var phase: ConnectionPhase = ConnectionPhase.Idle
    internal var settings: StoredBrokerSettings? = null
    internal var subscribed = false
    internal var foregroundAnnounced = false
    internal var presenceSettled = false
    internal var lastNetworkPath: Pair<Boolean, String>? = null
    internal val lastRepairAtMs = HashMap<String, Long>()
    internal val timers = HashMap<String, Job>()
    internal var eventPumpJob: Job? = null
    internal var statePumpJob: Job? = null
    @Volatile
    internal var currentBrokerHost: String? = null

    // Domain runtime maps.
    internal val macs = LinkedHashMap<String, MacRuntime>()
    internal val requests = LinkedHashMap<String, RequestRuntime>()
    internal val removedForNowIds = LinkedHashSet<String>()
    internal val outbox = LinkedHashMap<String, StoredOutboxItem>()
    internal val submissions = LinkedHashMap<SubmissionKey, SubmissionVerdict>()
    internal var endAwayResults = emptyMap<String, EndAwayResult>()
    internal val presenceCache = LinkedHashMap<String, Presence>()
    internal var pairingSession: PairingSession? = null
    internal var candidate: PendingPairing? = null
    internal var candidateRuntime: MacRuntime? = null
    internal val directPeers = HashMap<String, DirectPeerRuntime>()
    internal val directAccel = HashMap<String, DirectAccelRuntime>()
    internal val directAccelUnreachable = HashSet<String>()
    internal val pages = HashMap<String, PageSession>()
    internal val previewBrokerBucket = BrokerRateBucket { clock.nowMs() }
    internal var pairingDirectConnection: DirectConnection? = null
    internal var pairingDirectJob: Job? = null
    private var pairDoneJob: Job? = null
    internal var terminalPairing: PairingState? = null
    internal var historyRevision = 0
    internal var priorityRequestKey: String? = null
    internal var pushStatus: PushStatus = PushStatus.NoToken
    internal val pendingProbeAcks = HashMap<String, String>()

    // Agents, watches, tasks, todos, history, transfers mailboxes.
    internal val wantedWatches = LinkedHashSet<String>()
    internal val watches = LinkedHashMap<String, WatchState>()
    internal val wantedTodoWatches = LinkedHashSet<String>()
    internal val taskOptionsRequests = HashMap<String, String>()
    internal val taskSkillsRequests = HashMap<TaskSkillsKey, String>()
    internal val slotBoxes = HashMap<String, CompletableDeferred<Unit>>()
    internal val taskOptions = LinkedHashMap<String, TaskOptionsState>()
    internal val refreshingTaskOptions = LinkedHashSet<String>()
    internal val taskSkills = LinkedHashMap<TaskSkillsKey, TaskSkillsState>()
    internal val taskTodos = LinkedHashMap<String, List<TodoOption>>()
    internal val tasks = ArrayList<TaskProgress>()
    internal val taskBodies = HashMap<String, TaskCreate>()
    internal val followRequests = HashMap<String, String>()
    internal val trafficSentAtMs = HashMap<String, Long>()
    internal val trafficAskedAtMs = HashMap<String, Long>()

    // Pending RPC mailboxes.
    internal val interjectBoxes = HashMap<String, CompletableDeferred<InterjectAck>>()
    internal data class QueryKey(val macId: String, val agentKey: String, val clientMsgId: String?)
    internal val interjectStateBoxes = HashMap<QueryKey, CompletableDeferred<InterjectState>>()
    internal val sessionEditBoxes = HashMap<String, CompletableDeferred<SessionEditResult>>()
    internal val muteBoxes = HashMap<String, CompletableDeferred<AwayMuteAck>>()
    internal val workspaceEditBoxes = HashMap<String, CompletableDeferred<TaskWorkspaceEditResult>>()
    internal val workspaceBrowseBoxes = HashMap<String, CompletableDeferred<TaskWorkspaceBrowseResult>>()
    internal val workspaceAddBoxes = HashMap<String, CompletableDeferred<TaskWorkspaceAddResult>>()
    internal val todoProjectsBoxes = HashMap<String, MutableList<CompletableDeferred<TodoProjects>>>()
    internal val todoListBoxes = HashMap<String, MutableList<CompletableDeferred<ProjectTodos>>>()
    internal val todoAckBoxes = HashMap<String, CompletableDeferred<TodoAck>>()
    internal val todoDetailBoxes = HashMap<String, MutableList<CompletableDeferred<TodoDetail>>>()
    internal val historySessionBoxes = HashMap<String, CompletableDeferred<SessionHistory>>()
    internal val historyExchangeBoxes = HashMap<String, CompletableDeferred<HistoryExchange>>()
    internal val assetLinkBoxes = HashMap<String, CompletableDeferred<AssetLink>>()
    internal val downloads = HashMap<DownloadKey, ActiveDownload>()
    internal val uploadChannels = HashMap<String, Channel<UploadAck>>()
    internal var seqCounter = 0L

    internal enum class SyncPhase { NONE, HELLO_SENT, ACKED, SYNCED }

    internal class MacRuntime(
        var record: StoredPairing,
        var lastSeenAtMs: Long? = null,
    ) {
        var sync: SyncPhase = SyncPhase.NONE
        var currentHelloNonce: String? = null
        var currentHelloAttempt: Int = 0
        val helloNonces: ArrayDeque<String> = ArrayDeque()
        var helloRounds: Int = 0
        var epoch: String? = null
        var caps: Caps = record.caps
        var slot: SlotInfo? = null
        var presence: Presence? = null
        var directOnline: Boolean = false
        var clockSkew: Boolean = false
        var pushStatus: String? = null
        var pushGeneration: Long = 0L
        var sentPushDigest: String? = null
        var verifiedPushDigest: String? = null
        var probedPushGeneration: Long? = null
        var pushProbeAttempts: Int = 0
        var resentMissingPushDigest: String? = null
        var away: AwayState? = null
        var awayRev: Long? = null
        var inboxRev: Long? = null
        var agentsRev: Long? = null
        var followRev: Long? = null
        var slotRev: Long? = null
        var marksRev: Long? = null
        val marks: LinkedHashMap<String, MarkEntry> = LinkedHashMap()
        val agents: LinkedHashMap<String, AgentView> = LinkedHashMap()
        val fetching = HashMap<String, String>()
        val recallIds = HashMap<String, String>()
        val ackSent: HashSet<String> = HashSet()
        val seenSent: HashSet<String> = HashSet()
        val replay: ReplayTable = ReplayTable()

        val online: Boolean get() = presence?.o == 1 || directOnline
        val isHandshaken: Boolean get() = sync == SyncPhase.ACKED || sync == SyncPhase.SYNCED
        val takesBinary: Boolean get() = isHandshaken && caps.binary

        fun awaitsHelloAck(nonce: String): Boolean = nonce in helloNonces
    }

    internal class RequestRuntime(
        val macId: String,
        val requestId: String,
        var summary: RequestSummary,
        var view: RequestView?,
        val receivedAtMs: Long,
        var unread: Boolean,
        var state: RequestState = RequestState.Pending,
        var submissionAction: String? = null,
        var arrivalPending: Boolean = false,
        var rejection: SubmissionVerdict.Rejected? = null,
    ) {
        val id: String get() = InboxItem.key(macId, requestId)
    }

    internal data class DownloadKey(val macId: String, val assetId: String, val variant: String?)

    internal class ActiveDownload(
        val key: DownloadKey,
        val asset: AssetRef,
        val deferred: CompletableDeferred<ViewableAsset>,
        val progress: (Double) -> Unit,
        var htmlDownload: HtmlDownload? = null,
    ) {
        val chunks = LinkedHashMap<Long, ByteArray>()
        var totalChunks: Long? = null
        var expectedSize: Long? = null
        var expectedSha256: String? = null
        var resolvedVariant: String? = key.variant
        var nextFrom: Long = 0L
    }

    // MARK: Lifecycle

    override suspend fun start() {
        mutex.withLock {
            if (started) return
            val pairings = storage.readPairings().getOrElse {
                pairingStorageIssue = true
                publishLocked()
                return
            }
            pairingStorageIssue = false
            started = true
            settings = storage.loadBroker()
            currentBrokerHost = settings?.host
            for (pairing in pairings) {
                val meta = storage.loadMacMeta(pairing.macId)
                val rt = MacRuntime(record = pairing, lastSeenAtMs = meta.lastSeenAtMs)
                rt.pushGeneration = meta.lastPushGeneration ?: 0L
                for (entry in meta.marks) rt.marks[entry.key] = entry
                macs[pairing.macId] = rt
            }
            for (item in storage.loadOutbox(macs.keys)) {
                outbox[item.clientMsgId] = item
                submissions[item.key] = SubmissionVerdict.Pending
            }
            for (cached in storage.loadCachedRequests()) {
                if (cached.macId !in macs) continue
                val pendingOut = outbox.values
                    .filter { it.macId == cached.macId && it.subject == cached.requestId }
                    .maxByOrNull { it.createdAtMs }
                val reqState = if (pendingOut != null) {
                    RequestState.Sending(pendingOut.clientMsgId, pendingOut.createdAtMs)
                } else {
                    RequestState.Pending
                }
                requests[cached.id] = RequestRuntime(
                    macId = cached.macId,
                    requestId = cached.requestId,
                    summary = cached.summary,
                    view = cached.view,
                    receivedAtMs = cached.receivedAtMs,
                    unread = cached.unread,
                    state = reqState,
                    submissionAction = pendingOut?.action,
                )
            }
            storage.loadCandidate()?.let { pending ->
                if (pending.expiresAtMs > clock.nowMs()) {
                    stageCandidateLocked(pending)
                } else {
                    storage.saveCandidate(null)
                    terminalPairing = PairingState(
                        PairingStage.Failed(PairingFailure.Timeout), pending.record.macName, null, pending.expiresAtMs,
                    )
                }
            }
            trafficJob = scope.launch {
                for (signal in trafficWrites) {
                    delay(1_000L)
                    trafficWrites.tryReceive()
                    persistTraffic()
                }
            }
            startEventPumpsLocked()
            if (wantsConnectionLocked()) {
                connectLocked()
            }
            startDirectPeersLocked()
            publishLocked()
        }
    }

    suspend fun close() {
        mutex.withLock {
            pairDoneJob?.cancel()
            pairDoneJob = null
            cancelAllTimersLocked()
            eventPumpJob?.cancel()
            statePumpJob?.cancel()
            eventPumpJob = null
            statePumpJob = null
            failAllMailboxesLocked(BackendException.Cancelled())
        }
        mutex.withLock {
            finishAllPagesLocked()
            stopAllDirectLocked()
        }
        connection.stop(publishOfflinePresence = false)
        connection.close()
        trafficJob?.cancel()
        persistTraffic()
    }

    override suspend fun setUiForeground(foreground: Boolean) {
        val actions: List<suspend () -> Unit> = mutex.withLock {
            cancelTimerLocked("inactive")
            if (uiForeground == foreground) return
            val wasWanting = wantsConnectionLocked()
            uiForeground = foreground
            val nowWants = wantsConnectionLocked()
            val pendingActions = mutableListOf<suspend () -> Unit>()

            if (foreground) {
                for (peer in directPeers.values) {
                    peer.connection?.setBackgroundKeepalive(false)
                }
                val awayMs = backgroundedAtMonoMs?.let { (clock.monoMs() - it).coerceAtLeast(0L) }
                backgroundedAtMonoMs = null
                if (!wasWanting && nowWants) {
                    connectLocked()
                } else if (nowWants && phase is ConnectionPhase.Backoff && lastNetworkPath?.first != false) {
                    pendingActions += { connection.wakeBackoff() }
                } else if (subscribed) {
                    // UI returned while Foreground Service kept MQTT alive: reopen open watches, todo watches & LAN direct accel.
                    for ((macId, rt) in macs) {
                        if (rt.sync == SyncPhase.SYNCED) {
                            if (!rt.record.isDirect) {
                                maybeStartDirectAccelLocked(macId)
                            }
                            pendingActions += { reopenWatchesForMac(macId) }
                            if (macId in wantedTodoWatches) {
                                pendingActions += { sendTyped(TodoWatch.serializer(), TodoWatch(on = true), macId) }
                            }
                        }
                    }
                    pendingActions += { ensureForegroundPresence() }
                    if (awayMs != null && awayMs >= FOREGROUND_PROBE_THRESHOLD_MS && lastNetworkPath?.first != false) {
                        pendingActions += { connection.probeLink(reconnectOnFailure = true) }
                    }
                }
            } else {
                backgroundedAtMonoMs = clock.monoMs()
                for (peer in directPeers.values) {
                    peer.connection?.setBackgroundKeepalive(serviceActive)
                }
                val closedAccel = closeAllDirectAccelLocked()
                if (subscribed) {
                    for ((macId, linkId) in closedAccel) {
                        pendingActions += {
                            sendTyped(DirectRequest.serializer(), DirectRequest(id = linkId, close = true), macId)
                        }
                    }
                }
                // UI left foreground: ALWAYS close live watch streams & todo watches to save bandwidth!
                if (subscribed) {
                    for (watchId in wantedWatches.toList()) {
                        val (macId, agentKey) = AgentItem.split(watchId) ?: continue
                        watches[watchId] = watches[watchId]?.resetStream() ?: continue
                        if (macs[macId]?.sync == SyncPhase.SYNCED) {
                            pendingActions += { sendTyped(WatchClose.serializer(), WatchClose(agentKey), macId) }
                        }
                    }
                    for (macId in wantedTodoWatches.toList()) {
                        if (macs[macId]?.sync == SyncPhase.SYNCED) {
                            pendingActions += { sendTyped(TodoWatch.serializer(), TodoWatch(on = false), macId) }
                        }
                    }
                }
                if (wasWanting && !nowWants) {
                    pendingActions += { disconnectCleanly() }
                }
            }
            publishLocked()
            pendingActions
        }
        for (action in actions) action()
    }

    override suspend fun setServiceActive(active: Boolean) {
        var shouldDisconnect = false
        var resyncTargets: List<String> = emptyList()
        mutex.withLock {
            if (serviceActive == active) return
            val wasWanting = wantsConnectionLocked()
            serviceActive = active
            val nowWants = wantsConnectionLocked()
            if (nowWants && !wasWanting) {
                cancelTimerLocked("inactive")
                connectLocked()
            } else if (!nowWants && wasWanting) {
                shouldDisconnect = true
            } else if (nowWants) {
                resyncTargets = connectedMacIdsForIdentitySyncLocked()
            }
            publishLocked()
        }
        if (shouldDisconnect) {
            disconnectCleanly()
        } else {
            for (macId in resyncTargets) {
                sendHello(macId, attempt = 1, force = true)
            }
        }
    }

    override suspend fun setInactive() {
        mutex.withLock {
            if (!uiForeground) return
            if ("inactive" in timers) return
            scheduleTimerLocked("inactive", config.inactiveGraceMs) {
                setUiForeground(false)
            }
        }
    }

    override suspend fun refresh() {
        if (mutex.withLock { !started && pairingStorageIssue }) return start()
        val actions = mutex.withLock {
            val out = mutableListOf<suspend () -> Unit>()
            when (phase) {
                is ConnectionPhase.Backoff, is ConnectionPhase.Refused, ConnectionPhase.Idle -> {
                    if (wantsConnectionLocked()) {
                        out += { connection.reconnectNow() }
                    }
                }
                is ConnectionPhase.Connecting -> Unit
                is ConnectionPhase.Connected -> {
                    if (subscribed) {
                        for ((macId, rt) in macs) {
                            if (!rt.online) continue
                            if (rt.isHandshaken) {
                                out += { sendTyped(Resync.serializer(), Resync("inbox"), macId) }
                            } else {
                                rt.helloRounds = 0
                                out += { sendHello(macId, attempt = 1) }
                            }
                        }
                    }
                }
            }
            out
        }
        for (action in actions) action()
    }

    override suspend fun checkLink(macId: String) {
        val action: (suspend () -> Unit)? = mutex.withLock {
            if (!wantsConnectionLocked() || macId !in macs) return
            val now = clock.nowMs()
            val last = lastRepairAtMs[macId]
            if (last != null && now - last < 10_000L) return
            lastRepairAtMs[macId] = now
            when (phase) {
                is ConnectionPhase.Backoff, is ConnectionPhase.Refused, ConnectionPhase.Idle -> {
                    { connection.reconnectNow() }
                }
                is ConnectionPhase.Connecting -> null
                is ConnectionPhase.Connected -> {
                    if (!subscribed) {
                        null
                    } else {
                        {
                            connection.probeLink(reconnectOnFailure = true)
                            mendSession(macId)
                        }
                    }
                }
            }
        }
        action?.invoke()
    }

    override suspend fun handleNetworkPathChanged(satisfied: Boolean, interfaceFingerprint: String) {
        val action: (suspend () -> Unit)? = mutex.withLock {
            val prev = lastNetworkPath
            if (prev != null && prev.first == satisfied && prev.second == interfaceFingerprint) return
            val interfaceChanged = prev == null || prev.second != interfaceFingerprint
            lastNetworkPath = satisfied to interfaceFingerprint
            if (interfaceChanged) {
                directAccelUnreachable.clear()
            }
            if (!satisfied) {
                if (closeAllDirectAccelLocked().isNotEmpty()) publishLocked()
                return
            }
            if (!wantsConnectionLocked()) return
            when (phase) {
                is ConnectionPhase.Backoff -> { { connection.wakeBackoff() } }
                ConnectionPhase.Idle -> { { connection.reconnectNow() } }
                is ConnectionPhase.Connected -> {
                    if (subscribed && prev != null && prev.second != interfaceFingerprint) {
                        if (uiForeground) {
                            for ((macId, rt) in macs) {
                                if (!rt.record.isDirect && rt.sync == SyncPhase.SYNCED) {
                                    maybeStartDirectAccelLocked(macId)
                                }
                            }
                        }
                        { connection.probeLink(reconnectOnFailure = true) }
                    } else {
                        null
                    }
                }
                is ConnectionPhase.Connecting, is ConnectionPhase.Refused -> null
            }
        }
        action?.invoke()
    }

    override suspend fun keepaliveTick() {
        val actions: List<suspend () -> Unit> = mutex.withLock {
            if (!started || !wantsConnectionLocked() || lastNetworkPath?.first == false) return
            val out = mutableListOf<suspend () -> Unit>()
            when (phase) {
                is ConnectionPhase.Backoff -> out += { connection.wakeBackoff() }
                ConnectionPhase.Idle -> out += { connection.reconnectNow() }
                is ConnectionPhase.Connected -> {
                    if (subscribed) {
                        out += { connection.probeLink(reconnectOnFailure = true) }
                        for ((macId, rt) in macs) {
                            if (rt.online && rt.sync == SyncPhase.NONE) {
                                out += { evaluateHello(macId) }
                            }
                        }
                    }
                }
                is ConnectionPhase.Connecting, is ConnectionPhase.Refused -> Unit
            }
            out
        }
        for (action in actions) action()
    }

    override suspend fun setDeviceName(name: String) {
        val cleaned = name.trim().take(60)
        if (cleaned.isEmpty()) return
        val targets = mutex.withLock {
            if (config.deviceName == cleaned) return
            config = config.copy(deviceName = cleaned)
            connectedMacIdsForIdentitySyncLocked()
        }
        for (macId in targets) {
            sendHello(macId, attempt = 1, force = true)
        }
    }

    override suspend fun setDeviceIcon(icon: String?) {
        val normalized = DeviceIcon.fromWireValue(icon)?.wireValue
        val targets = mutex.withLock {
            if (config.deviceIcon == normalized) return
            config = config.copy(deviceIcon = normalized)
            connectedMacIdsForIdentitySyncLocked()
        }
        for (macId in targets) {
            sendHello(macId, attempt = 1, force = true)
        }
    }

    private fun connectedMacIdsForIdentitySyncLocked(): List<String> {
        if (!subscribed || phase !is ConnectionPhase.Connected) return emptyList()
        return macs.entries
            .filter { (_, rt) -> rt.online && (rt.isHandshaken || rt.sync == SyncPhase.HELLO_SENT) }
            .map { (id, rt) ->
                rt.helloRounds = 0
                id
            }
            .sorted()
    }

    // MARK: Connection Orchestration

    internal fun wantsConnectionLocked(): Boolean {
        if (pairingSession != null || candidate != null) return true
        val hasBroker = settings != null && macs.values.any { !it.record.isDirect }
        val hasDirect = macs.values.any { it.record.isDirect }
        if (!hasBroker && !hasDirect) return pairingSession != null || candidate != null
        val pushWake = "push.wake" in timers || pendingProbeAcks.isNotEmpty()
        return uiForeground || serviceActive || activeExports > 0 || pushWake
    }

    internal fun activeBrokerSettingsLocked(): StoredBrokerSettings? =
        candidate?.broker ?: pairingSession?.let {
            StoredBrokerSettings(
                host = it.code.h,
                port = it.code.p,
                wsPort = it.code.w,
                username = it.code.u,
                password = it.code.pw,
                relayUrl = it.code.r,
                lastTransport = it.brokerConfig.lastTransport,
            )
        } ?: settings

    internal suspend fun connectLocked() {
        if (pairingSession?.code?.isDirect == true || (settings == null && macs.values.all { it.record.isDirect } && macs.isNotEmpty())) {
            startDirectPeersLocked()
            return
        }
        val brokerSettings = activeBrokerSettingsLocked() ?: return
        currentBrokerHost = brokerSettings.host
        val phoneId = storage.phoneId()
        val subs = mutableListOf(
            Wire.topicDown(brokerSettings.username, phoneId),
            Wire.topicPresenceFilter(brokerSettings.username),
        )
        if (candidate == null) pairingSession?.let { subs.add(it.pairTopic) }
        val brokerCfg = brokerSettings.toBrokerConfig(
            allowPlainLoopback = config.allowPlainLoopback,
            fastFallbackTimeoutMs = config.fastFallbackTimeoutMs,
            keepAliveSecs = config.keepAliveSecs,
        )
        // Register the connection before a later background transition can stop it.
        connection.start(brokerConfig = brokerCfg, phoneId = phoneId, subscriptions = subs)
    }

    internal suspend fun disconnectCleanly() {
        mutex.withLock {
            cancelConnectionTimersLocked()
            subscribed = false
            foregroundAnnounced = false
            presenceSettled = false
            resetMacSessionsLocked()
            phase = ConnectionPhase.Idle
            troubleNotice = false
            publishLocked()
        }
        connection.stop(publishOfflinePresence = true)
    }

    private fun startEventPumpsLocked() {
        if (eventPumpJob == null) {
            eventPumpJob = scope.launch {
                connection.events.collect { event ->
                    handleBrokerEvent(event)
                }
            }
        }
        if (statePumpJob == null) {
            statePumpJob = scope.launch {
                connection.connectionState.collect { connState ->
                    handleConnectionState(connState)
                }
            }
        }
    }

    private suspend fun handleConnectionState(connState: ConnectionState) {
        mutex.withLock {
            phase = when (connState) {
                ConnectionState.Idle -> ConnectionPhase.Idle
                is ConnectionState.Connecting -> ConnectionPhase.Connecting(connState.via.wireValue)
                is ConnectionState.Connected -> {
                    cancelTimerLocked("trouble")
                    troubleNotice = false
                    ConnectionPhase.Connected(connState.via.wireValue)
                }
                is ConnectionState.Backoff -> {
                    if ("trouble" !in timers && !troubleNotice) {
                        scheduleTimerLocked("trouble", config.troubleNoticeDelayMs) {
                            mutex.withLock {
                                if (phase is ConnectionPhase.Backoff || phase is ConnectionPhase.Connecting) {
                                    troubleNotice = true
                                    publishLocked()
                                }
                            }
                        }
                    }
                    ConnectionPhase.Backoff(connState.retryAtMs, connState.reason)
                }
                is ConnectionState.Refused -> {
                    cancelTimerLocked("trouble")
                    troubleNotice = false
                    ConnectionPhase.Refused(connState.reason)
                }
            }
            publishLocked()
        }
    }

    private suspend fun handleBrokerEvent(event: BrokerEvent) {
        when (event) {
            is BrokerEvent.Connected -> {
                mutex.withLock {
                    subscribed = false
                    foregroundAnnounced = false
                    presenceSettled = false
                    // Persist last working transport for future fast-connect.
                    val cur = settings
                    if (cur != null && candidate == null && pairingSession == null && cur.lastTransport != event.via.wireValue) {
                        val updated = cur.copy(lastTransport = event.via.wireValue)
                        settings = updated
                        storage.saveBroker(updated)
                    }
                    publishLocked()
                }
            }

            is BrokerEvent.Disconnected -> {
                mutex.withLock {
                    cancelConnectionTimersLocked()
                    subscribed = false
                    foregroundAnnounced = false
                    presenceSettled = false
                    resetMacSessionsLocked()
                    if ((pairingSession != null || candidate != null) && event.authFailed) {
                        failPairingLocked(PairingFailure.AuthFailed)
                    }
                    publishLocked()
                }
            }

            is BrokerEvent.ConnectionRefused -> {
                mutex.withLock {
                    cancelConnectionTimersLocked()
                    subscribed = false
                    resetMacSessionsLocked()
                    if (pairingSession != null || candidate != null) {
                        val failure = if (event.authFailed) {
                            PairingFailure.AuthFailed
                        } else {
                            PairingFailure.BrokerUnreachable(event.reason)
                        }
                        failPairingLocked(failure)
                    }
                    publishLocked()
                }
            }

            is BrokerEvent.Subscribed -> {
                if (event.failed.isNotEmpty()) return
                val pairToSend: Pair<String, ByteArray>?
                val macIdsToEvaluate: List<String>
                mutex.withLock {
                    if (!subscribed) candidate?.let { sendPairDoneLocked(it) }
                    subscribed = true
                    val ps = pairingSession
                    pairToSend = if (ps != null && !ps.requestSent && ps.pairTopic in event.topics) {
                        val payload = ps.buildPairRequest(config.deviceName, config.appVersion, clock.nowMs())
                        ps.pairTopic to payload
                    } else {
                        null
                    }
                    macIdsToEvaluate = (macs.keys + listOfNotNull(candidate?.record?.macId)).distinct()
                    if (macIdsToEvaluate.isNotEmpty() && !presenceSettled) {
                        scheduleTimerLocked("settle", config.settleDelayMs) {
                            mutex.withLock { presenceSettled = true }
                            ensureForegroundPresence()
                        }
                    }
                    publishLocked()
                }
                if (pairToSend != null) scope.launch {
                    val sent = connection.publish(pairToSend.first, pairToSend.second, retain = false)
                    if (!sent) mutex.withLock {
                        if (pairingSession?.pairTopic == pairToSend.first && candidate == null) {
                            failPairingLocked(PairingFailure.BrokerUnreachable("Could not publish pairing request"))
                            publishLocked()
                        }
                    }
                }
                for (macId in macIdsToEvaluate) scope.launch { evaluateHello(macId) }
            }

            is BrokerEvent.Message -> {
                handleInboundMessage(event.topic, event.payload)
            }

            is BrokerEvent.SelfEchoResult -> Unit
        }
    }

    internal suspend fun ensureForegroundPresence() {
        val toPublish = mutex.withLock {
            if (!subscribed || foregroundAnnounced) return
            if (!uiForeground && !serviceActive) return
            val broker = activeBrokerSettingsLocked() ?: return
            val anySynced = macs.values.any { it.sync == SyncPhase.SYNCED }
            if (!anySynced && !presenceSettled) return
            foregroundAnnounced = true
            cancelTimerLocked("settle")
            val topic = Wire.topicPresence(broker.username, storage.phoneId())
            val presence = Presence(
                o = 1,
                t = clock.nowMs() / 1_000L,
                r = "phone",
                fg = 1,
            )
            val bytes = AhJson.encodeToString(Presence.serializer(), presence).toByteArray(Charsets.UTF_8)
            topic to bytes
        }
        connection.publish(toPublish.first, toPublish.second, retain = true, pace = false)
    }

    // MARK: Pairing & Mac Management

    override suspend fun startPairing(code: String) {
        var subscribeOnlyTopic: String? = null
        var needReconnect = false
        mutex.withLock {
            clearPairingLocked()
            terminalPairing = null
            val existingBroker = settings?.toBrokerConfig(config.allowPlainLoopback, config.fastFallbackTimeoutMs)
            when (val res = PairingSession.start(
                rawCode = code,
                phoneId = storage.phoneId(),
                nowMs = clock.nowMs(),
                existingBroker = existingBroker,
                hasExistingMacs = macs.isNotEmpty(),
                allowPlainLoopback = config.allowPlainLoopback,
            )) {
                is PairingSession.Companion.StartResult.Failed -> {
                    terminalPairing = PairingState(
                        stage = PairingStage.Failed(res.failure),
                        macName = res.macName,
                        sas = null,
                        expiresAtMs = clock.nowMs(),
                    )
                    publishLocked()
                    return
                }
                is PairingSession.Companion.StartResult.Ready -> {
                    val session = res.session
                    pairingSession = session
                    val remaining = (session.expiresAtMs - clock.nowMs()).coerceAtLeast(1L)
                    scheduleTimerLocked("pairing", remaining) {
                        mutex.withLock {
                            if (pairingSession === session && candidate == null) {
                                failPairingLocked(PairingFailure.Expired)
                                publishLocked()
                            }
                        }
                    }
                    val active = settings
                    val sameConn = active != null &&
                        PairingSession.sameAccount(active.toBrokerConfig(), session.code) &&
                        active.port == session.code.p &&
                        active.wsPort == session.code.w &&
                        active.password == session.code.pw
                    if (session.code.isDirect) {
                        needReconnect = false
                    } else if (phase is ConnectionPhase.Connected && sameConn) {
                        subscribeOnlyTopic = session.pairTopic
                    } else {
                        needReconnect = true
                    }
                    publishLocked()
                }
            }
        }
        if (mutex.withLock { pairingSession?.code?.isDirect == true }) {
            mutex.withLock { dialDirectPairingLocked() }
        } else if (subscribeOnlyTopic != null) {
            connection.subscribe(listOf(subscribeOnlyTopic!!))
        } else if (needReconnect) {
            mutex.withLock { connectLocked() }
        }
    }

    override suspend fun cancelPairing() {
        val stop = mutex.withLock {
            clearPairingLocked()
            terminalPairing = null
            publishLocked()
            !wantsConnectionLocked()
        }
        if (stop) disconnectCleanly()
    }

    override suspend fun finishPairing() {
        mutex.withLock {
            terminalPairing = null
            publishLocked()
        }
    }

    override suspend fun unpair(macId: String) {
        val sendUnpair = mutex.withLock { macs[macId]?.isHandshaken == true }
        if (sendUnpair) {
            sendTyped(Unpair.serializer(), Unpair, macId)
        }
        removeMacLocally(macId, remote = false)
    }

    override suspend fun renameMac(macId: String, alias: String?) {
        mutex.withLock {
            val rt = macs[macId] ?: return
            val cleaned = alias?.trim()?.ifEmpty { null }
            rt.record = rt.record.copy(alias = cleaned)
            storage.savePairing(rt.record)
            publishLocked()
        }
    }

    override suspend fun setMacIcon(macId: String, icon: String?) {
        mutex.withLock {
            val rt = macs[macId] ?: return
            val valid = DeviceIcon.fromWireValue(icon)?.wireValue
            rt.record = rt.record.copy(iconOverride = valid)
            storage.savePairing(rt.record)
            publishLocked()
        }
    }

    override suspend fun forgetAll() {
        val macIds = mutex.withLock { macs.keys.toList() }
        for (macId in macIds) {
            if (mutex.withLock { macs[macId]?.isHandshaken == true }) {
                sendTyped(Unpair.serializer(), Unpair, macId)
            }
        }
        mutex.withLock {
            storage.deleteAllMacData()
            storage.clearAllSecrets()
            val removed = macs.values.map { EngineEvent.MacUnpaired(it.record.macId, it.record.displayName) }
            historyRevision += 1
            cancelAllTimersLocked()
            failAllMailboxesLocked(BackendException.Cancelled())
            macs.clear()
            candidate = null
            candidateRuntime = null
            pairDoneJob?.cancel()
            pairDoneJob = null
            presenceCache.clear()
            submissions.clear()
            endAwayResults = emptyMap()
            refreshingTaskOptions.clear()
            taskOptionsRequests.clear()
            taskSkillsRequests.clear()
            subscribed = false
            foregroundAnnounced = false
            presenceSettled = false
            requests.clear()
            outbox.clear()
            removedForNowIds.clear()
            watches.clear()
            wantedWatches.clear()
            wantedTodoWatches.clear()
            taskOptions.clear()
            taskSkills.clear()
            taskTodos.clear()
            tasks.clear()
            taskBodies.clear()
            pairingSession = null
            terminalPairing = null
            settings = null
            currentBrokerHost = null
            publishLocked()
            removed.forEach(::emitEvent)
        }
        connection.stop(publishOfflinePresence = true)
    }

    internal suspend fun removeMacLocally(macId: String, remote: Boolean) {
        var shouldDisconnect = false
        var cleanupFailed = false
        // A remote revocation is final even if one local store cannot be updated.
        fun cleanup(action: () -> Unit) {
            try {
                action()
            } catch (error: Exception) {
                if (!remote || error is kotlinx.coroutines.CancellationException) throw error
                cleanupFailed = true
            }
        }
        val removedName: String? = mutex.withLock {
            val rt = macs[macId] ?: return@withLock null
            if (candidate?.record?.macId == macId || pairingSession?.macId == macId) {
                cleanup { clearPairingLocked() }
            }
            cleanup { storage.deleteMacData(macId) }
            cleanup { storage.deletePairing(macId) }
            dropDirectForMacLocked(macId)
            macs.remove(macId)
            historyRevision += 1
            cancelMacTimersLocked(macId)
            outbox.values.removeAll { item ->
                if (item.macId != macId) return@removeAll false
                cancelTimerLocked("ack.${item.clientMsgId}")
                true
            }
            cancelPendingForMacLocked(macId)
            presenceCache.remove(macId)
            submissions.keys.removeAll { it.macId == macId }
            endAwayResults = endAwayResults - macId
            tasks.filter { it.macId == macId }.forEach { taskBodies.remove(it.id) }
            tasks.removeAll { it.macId == macId }
            requests.keys.removeAll { it.startsWith("$macId|") }
            removedForNowIds.removeAll { it.startsWith("$macId|") }
            watches.keys.removeAll { it.startsWith("$macId|") }
            wantedWatches.removeAll { it.startsWith("$macId|") }
            wantedTodoWatches.remove(macId)
            taskOptions.remove(macId)
            taskSkills.keys.removeAll { it.macId == macId }
            taskTodos.keys.removeAll { it.startsWith("$macId|") }
            if (macs.isEmpty()) {
                settings = null
                currentBrokerHost = null
                cleanup { storage.saveBroker(null) }
                shouldDisconnect = !wantsConnectionLocked()
            }
            publishLocked()
            rt.record.displayName
        }
        if (removedName != null) {
            _events.tryEmit(EngineEvent.MacUnpaired(macId, removedName, cleanupFailed))
        }
        if (shouldDisconnect) scope.launch {
            if (mutex.withLock { !wantsConnectionLocked() }) connection.stop(publishOfflinePresence = true)
        }
    }

    internal fun handshakeMac(macId: String): MacRuntime? =
        candidateRuntime?.takeIf { it.record.macId == macId } ?: macs[macId]

    private fun stageCandidateLocked(pending: PendingPairing) {
        candidate = pending
        val macId = pending.record.macId
        cancelTimerLocked("hello.$macId")
        cancelTimerLocked("hello.retry.$macId")
        candidateRuntime = MacRuntime(pending.record).apply { presence = presenceCache[macId] }
        val remaining = (pending.expiresAtMs - clock.nowMs()).coerceIn(1L, Wire.PAIR_DONE_TIMEOUT_SECS * 1_000L)
        scheduleTimerLocked("pairing", remaining) {
            mutex.withLock {
                if (candidate === pending) {
                    failPairingLocked(PairingFailure.Timeout)
                    publishLocked()
                }
            }
        }
    }

    private fun clearPairingLocked() {
        cancelTimerLocked("pairing")
        pairingSession?.let { connection.unsubscribe(listOf(it.pairTopic)) }
        pairingDirectJob?.cancel()
        pairingDirectJob = null
        pairingDirectConnection?.close()
        pairingDirectConnection = null
        pairingSession = null
        val pending = candidate
        candidate = null
        candidateRuntime = null
        pairDoneJob?.cancel()
        pairDoneJob = null
        if (pending != null) {
            cancelTimerLocked("hello.${pending.record.macId}")
            cancelTimerLocked("hello.retry.${pending.record.macId}")
            storage.saveCandidate(null)
        }
    }

    internal fun failPairingLocked(failure: PairingFailure) {
        val pending = candidate
        val session = pairingSession
        session?.markFailed(failure)
        terminalPairing = session?.toPairingState() ?: pending?.let {
            PairingState(PairingStage.Failed(failure), it.record.macName, null, it.expiresAtMs)
        }
        clearPairingLocked()
        currentBrokerHost = settings?.host
        if (!wantsConnectionLocked()) scope.launch {
            mutex.withLock {
                if (!wantsConnectionLocked()) connection.stop(publishOfflinePresence = false)
            }
        }
    }

    internal fun activateCandidateLocked(rt: MacRuntime): Boolean {
        val pending = candidate ?: return false
        if (rt !== candidateRuntime) return false
        val macId = rt.record.macId
        if (clock.nowMs() >= pending.expiresAtMs) {
            failPairingLocked(PairingFailure.Timeout)
            publishLocked()
            return false
        }
        try {
            storage.commitPairing(pending.copy(record = rt.record))
        } catch (error: Exception) {
            failPairingLocked(PairingFailure.Failed(error.message ?: "Cannot save pairing"))
            publishLocked()
            return false
        }
        settings = pending.broker
        macs[macId] = rt
        pairingSession?.markDone()
        terminalPairing = PairingState(PairingStage.Done(macId), rt.record.macName, pairingSession?.sas, pending.expiresAtMs)
        candidate = null
        clearPairingLocked()
        return true
    }

    // MARK: Handshake & Sync

    private fun canSendHelloLocked(rt: MacRuntime): Boolean {
        val linkReady = if (rt.record.isDirect) {
            directPeers[rt.record.macId]?.connection != null
        } else {
            subscribed
        }
        return linkReady && if (rt === candidateRuntime) pairDoneJob == null else rt.online
    }

    internal suspend fun evaluateHello(macId: String) {
        val shouldSend = mutex.withLock {
            val rt = handshakeMac(macId) ?: return
            if (!canSendHelloLocked(rt)) return
            when (rt.sync) {
                SyncPhase.NONE -> true
                SyncPhase.HELLO_SENT -> false
                SyncPhase.ACKED, SyncPhase.SYNCED -> {
                    val presenceEpoch = rt.presence?.e
                    presenceEpoch != null && presenceEpoch != rt.epoch
                }
            }
        }
        if (shouldSend) {
            sendHello(macId, attempt = 1)
        }
    }

    internal suspend fun sendHello(macId: String, attempt: Int, force: Boolean = false) {
        val plain = mutex.withLock {
            val rt = handshakeMac(macId) ?: return
            if (!canSendHelloLocked(rt)) return
            if (!force && attempt == 1 && rt.sync == SyncPhase.HELLO_SENT) return
            val nonce = Bytes.newMsgId()
            cancelTimerLocked("snapshot.$macId")
            rt.sync = SyncPhase.HELLO_SENT
            rt.currentHelloNonce = nonce
            rt.currentHelloAttempt = attempt
            rt.helloNonces.addLast(nonce)
            while (rt.helloNonces.size > HELLO_NONCES_KEPT) {
                rt.helloNonces.removeFirst()
            }
            cancelTimerLocked("hello.retry.$macId")
            val hello = Hello(
                nonce = nonce,
                proto = Wire.PROTO,
                appVer = config.appVersion,
                deviceName = config.deviceName,
                deviceIcon = DeviceIcon.fromWireValue(config.deviceIcon)?.wireValue,
                platform = config.platform.trim().lowercase(java.util.Locale.ROOT).ifEmpty { "android" },
                bgMqttPush = serviceActive,
                foreground = uiForeground,
                trafficUsage = true,
                lifecycleResults = true,
                leanWatch = true,
                leanAgents = true,
                compression = true,
                binary = true,
                inlineSnapshot = true,
                inlineAssets = true,
                messageRefs = true,
                sessionMarks = true,
            )
            // Mac references Plain.i when returning clock_skew error for hello.
            val p = Plain.of(Hello.serializer(), hello, nowMs = clock.nowMs(), msgId = nonce)
            scheduleTimerLocked("hello.$macId", config.helloTimeoutMs) {
                onHelloTimedOut(macId, nonce)
            }
            publishLocked()
            p
        }
        sendPlain(plain, macId, forceJson = true)
    }

    private suspend fun onHelloTimedOut(macId: String, nonce: String) {
        val nextAttempt: Int? = mutex.withLock {
            val rt = handshakeMac(macId) ?: return
            if (rt.sync != SyncPhase.HELLO_SENT || rt.currentHelloNonce != nonce) return
            if (rt.currentHelloAttempt < config.helloAttempts) {
                rt.currentHelloAttempt + 1
            } else {
                rt.sync = SyncPhase.NONE
                val delays = config.helloRetryDelaysMs
                val delayMs = delays[minOf(rt.helloRounds, delays.lastIndex)]
                rt.helloRounds += 1
                scheduleTimerLocked("hello.retry.$macId", delayMs) {
                    evaluateHello(macId)
                }
                publishLocked()
                null
            }
        }
        if (nextAttempt != null) {
            sendHello(macId, nextAttempt)
        }
    }

    internal suspend fun mendSession(macId: String) {
        val (online, handshaken) = mutex.withLock {
            val rt = macs[macId] ?: return
            rt.online to rt.isHandshaken
        }
        if (!online) return
        if (handshaken) {
            sendTyped(Resync.serializer(), Resync("inbox"), macId)
        } else {
            mutex.withLock { macs[macId]?.helloRounds = 0 }
            sendHello(macId, attempt = 1)
        }
    }

    // MARK: Inbound Dispatch

    private suspend fun handleInboundMessage(topic: String, payload: ByteArray) {
        val active = mutex.withLock { activeBrokerSettingsLocked() } ?: return
        // 1. Presence topic `ah/{u}/s/{deviceId}`
        Wire.presenceDevice(active.username, topic)?.let { deviceId ->
            handlePresence(deviceId, payload)
            return
        }
        // 2. Pairing topic `ah/{u}/p/{ticketId}` (`pair.pending` / `pair.reject`, kid = 0)
        val activePair = mutex.withLock { pairingSession }
        if (activePair != null && topic == activePair.pairTopic) {
            handlePairTopicMessage(activePair, payload)
            return
        }
        // 3. Downlink topic `ah/{u}/d/{phoneId}`
        val downTopic = Wire.topicDown(active.username, storage.phoneId())
        if (topic != downTopic) return

        // 3a. Active pairing `pair.accept` arrives on downTopic sealed with pairKeys.m2p (kid = 1).
        //     Check before stored macs so both fresh pairings and re-pairings of an existing Mac work.
        if (activePair != null && handlePairAcceptCandidate(activePair, downTopic, payload)) {
            return
        }

        val frame = try {
            WireCodec.parseFrame(payload)
        } catch (_: EnvelopeException) {
            return
        }
        if (frame.kid != Wire.KID_PAIR) return

        val macId = frame.sender
        val sender = mutex.withLock { handshakeMac(macId) } ?: return
        val m2pKey = sender.record.m2pKey
        val opened = try {
            WireCodec.openMessage(frame, m2pKey, EnvelopeScope.Topic(downTopic))
        } catch (_: EnvelopeException) {
            return
        }
        val plain = when (opened) {
            is OpenedMessage.Message -> opened.plain
            is OpenedMessage.Blob -> opened.head
        }
        val blobBytes = (opened as? OpenedMessage.Blob)?.bytes

        val accepted = mutex.withLock {
            if (handshakeMac(macId) !== sender) return
            if (sender === candidateRuntime && plain.t != HelloAck.TYPE && plain.t != ErrorBody.TYPE) return
            val result = sender.replay.checkAndInsert(plain.i, plain.ts, clock.nowMs())
            if (result == ReplayTable.Result.CLOCK_SKEW && sender.sync == SyncPhase.HELLO_SENT) {
                val ref = try {
                    when (plain.t) {
                        HelloAck.TYPE -> plain.body(HelloAck.serializer(), HelloAck.TYPE).nonce
                        ErrorBody.TYPE -> plain.body(ErrorBody.serializer(), ErrorBody.TYPE).takeIf { it.code == "clock_skew" }?.ref
                        else -> null
                    }
                } catch (_: EnvelopeException) {
                    return
                }
                if (ref != null && sender.currentHelloNonce == ref) {
                    sender.clockSkew = true
                    publishLocked()
                }
            }
            result
        }
        if (accepted != ReplayTable.Result.ACCEPTED) return

        if (plain.t == AssetChunk.TYPE || plain.t == HtmlChunk.TYPE) classifyAsset(false, payload.size)
        dispatchMacMessage(macId, plain, blobBytes, fromDirect = false)
    }

    private suspend fun handlePresence(deviceId: String, payload: ByteArray) {
        if (deviceId == storage.phoneId()) return
        val presence = try {
            AhJson.decodeFromString(Presence.serializer(), payload.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            return
        }
        if (presence.r != "mac") return
        val needHello = mutex.withLock {
            if (presenceCache.size < PRESENCE_CACHE_MAX || deviceId in presenceCache) {
                presenceCache[deviceId] = presence
            }
            val rt = handshakeMac(deviceId) ?: return
            rt.presence = presence
            if (presence.o == 0) {
                cancelTimerLocked("hello.$deviceId")
                cancelTimerLocked("hello.retry.$deviceId")
                rt.sync = SyncPhase.NONE
                rt.helloNonces.clear()
                rt.fetching.clear()
                cancelPendingForMacLocked(deviceId)
                rt.agents.clear()
                rt.agentsRev = null
                publishLocked()
                false
            } else {
                publishLocked()
                true
            }
        }
        if (needHello) {
            scope.launch { evaluateHello(deviceId) }
        }
    }

    internal suspend fun handlePairTopicMessage(session: PairingSession, payload: ByteArray) {
        mutex.withLock {
            if (pairingSession !== session) return
            when (session.handlePairTopic(payload, clock.nowMs())) {
                PairingSession.InboundOutcome.Ignored -> return
                PairingSession.InboundOutcome.Pending -> publishLocked()
                is PairingSession.InboundOutcome.Rejected -> {
                    cancelTimerLocked("pairing")
                    terminalPairing = session.toPairingState()
                    pairingSession = null
                    connection.unsubscribe(listOf(session.pairTopic))
                    publishLocked()
                }
                is PairingSession.InboundOutcome.Accepted -> Unit
            }
        }
    }

    internal suspend fun handlePairAcceptCandidate(
        session: PairingSession,
        downTopic: String,
        payload: ByteArray,
    ): Boolean {
        mutex.withLock {
            if (pairingSession !== session) return false
            val outcome = session.tryHandlePairAccept(downTopic, payload, clock.nowMs(), config.deviceName)
                ?: return false
            cancelTimerLocked("pairing")
            val brokerSettings = StoredBrokerSettings(
                host = session.code.h,
                port = session.code.p,
                wsPort = session.code.w,
                username = session.code.u,
                password = session.code.pw,
                relayUrl = session.code.r,
                lastTransport = connection.lastWorkingTransport?.wireValue ?: settings?.lastTransport,
            )
            currentBrokerHost = brokerSettings.host

            val existing = macs[outcome.accept.macId]?.record
            val resolvedName = outcome.accept.macName.ifEmpty { session.code.mn }
            val record = StoredPairing(
                macId = outcome.accept.macId,
                macName = resolvedName,
                alias = existing?.alias,
                macIcon = DeviceIcon.fromWireValue(outcome.accept.macIcon)?.wireValue ?: existing?.macIcon,
                iconOverride = existing?.iconOverride,
                m2pKey = session.pairKeys.m2p,
                p2mKey = session.pairKeys.p2m,
                caps = outcome.accept.caps,
                pairedAtMs = clock.nowMs(),
                direct = session.code.isDirect,
                directHosts = session.code.dh,
                directPort = session.code.dp,
                directFixedHost = session.code.df,
            )
            val pending = PendingPairing(brokerSettings, record, clock.nowMs() + Wire.PAIR_DONE_TIMEOUT_SECS * 1_000L)
            try {
                storage.saveCandidate(pending)
            } catch (error: Exception) {
                failPairingLocked(PairingFailure.Failed(error.message ?: "Cannot stage pairing"))
                publishLocked()
                return true
            }
            stageCandidateLocked(pending)
            sendPairDoneLocked(pending, outcome.pairDonePayload)
            publishLocked()
        }
        return true
    }

    private fun sendPairDoneLocked(pending: PendingPairing, initialPayload: ByteArray? = null) {
        // A restart can occur after staging the keys but before the Mac receives pair.done.
        val topic = Wire.topicUp(pending.broker.username, pending.record.macId)
        val payload = initialPayload ?: PairingSession.sealPairDone(
            PairDone(config.deviceName), clock.nowMs(), topic, storage.phoneId(), pending.record.p2mKey,
        )
        pairDoneJob?.cancel()
        pairDoneJob = scope.launch {
            // A missing PUBACK cannot tell us whether the Mac activated the pairing.
            if (pending.record.isDirect) {
                val conn = pairingDirectConnection ?: directPeers[pending.record.macId]?.connection
                if (conn != null && mutex.withLock { candidate === pending }) {
                    runCatching { conn.sendFrame(payload, priority = true) }
                }
            } else {
                connection.publishIf(topic, payload) { mutex.withLock { candidate === pending } }
            }
            mutex.withLock {
                if (candidate !== pending || pairDoneJob !== coroutineContext[Job]) return@launch
                pairDoneJob = null
            }
            evaluateHello(pending.record.macId)
        }
    }

    // MARK: Sending Helpers

    internal suspend fun <M : WireMessage> sendTyped(
        serializer: KSerializer<M>,
        body: M,
        macId: String,
        msgId: String = Bytes.newMsgId(),
        forceJson: Boolean = false,
        submission: StoredOutboxItem? = null,
    ): Boolean {
        val plain = Plain.of(serializer, body, nowMs = clock.nowMs(), msgId = msgId)
        return sendPlain(plain, macId, forceJson, submission)
    }

    internal suspend fun sendPlain(
        plain: Plain,
        macId: String,
        forceJson: Boolean = false,
        submission: StoredOutboxItem? = null,
        muteKey: String? = null,
    ): Boolean {
        val directKind = mutex.withLock {
            val rt = handshakeMac(macId)
            when {
                rt == null -> 0
                rt.record.isDirect -> 1
                !shouldKeepOnBroker(plain) && directAccel[macId]?.connection != null -> 2
                else -> 0
            }
        }
        if (directKind == 1) return sendDirectPlain(plain, macId, forceJson)
        if (directKind == 2 && sendDirectPlain(plain, macId, forceJson)) return true
        val target = mutex.withLock {
            val broker = activeBrokerSettingsLocked() ?: return false
            val rt = handshakeMac(macId) ?: return false
            if (rt === candidateRuntime && plain.t != Hello.TYPE) return false
            val topic = Wire.topicUp(broker.username, macId)
            val wire = WireCodec.sealPlain(
                plain = plain,
                key = rt.record.p2mKey,
                scope = EnvelopeScope.Topic(topic),
                sender = storage.phoneId(),
                kid = Wire.KID_PAIR,
                peerSupportsBinary = !forceJson && rt.takesBinary,
            )
            topic to wire
        }
        return connection.publishIf(target.first, target.second) {
            mutex.withLock {
                val rt = handshakeMac(macId) ?: return@withLock false
                when {
                    plain.t == Hello.TYPE -> rt.currentHelloNonce == plain.i
                    // A legacy Mac would read a queued host mute as an Away Mode change.
                    muteKey != null -> rt.sync == SyncPhase.SYNCED && rt.caps.agentMute && muteKey in muteBoxes
                    submission != null -> rt.sync == SyncPhase.SYNCED &&
                        outbox[submission.clientMsgId] === submission && submissions[submission.key] == SubmissionVerdict.Pending
                    else -> rt !== candidateRuntime
                }
            }
        }
    }

    // MARK: Snapshot Projection & Timers

    internal fun publishLocked() {
        val brokerHost = activeBrokerSettingsLocked()?.host
        val month = utcMonth(clock.nowMs())
        val macStates = macs.values.map { rt ->
            val link = when {
                rt.record.isDirect -> when {
                    !rt.online -> MacLink.MAC_OFFLINE
                    rt.sync == SyncPhase.SYNCED -> MacLink.ONLINE
                    else -> MacLink.CONNECTING
                }
                phase is ConnectionPhase.Backoff || phase is ConnectionPhase.Refused || phase is ConnectionPhase.Idle ->
                    MacLink.BROKER_DOWN
                phase is ConnectionPhase.Connecting || !subscribed || candidate?.record?.macId == rt.record.macId -> MacLink.CONNECTING
                !rt.online -> MacLink.MAC_OFFLINE
                rt.sync == SyncPhase.SYNCED -> MacLink.ONLINE
                else -> MacLink.CONNECTING
            }
            val pendingCount = requests.values.count { it.macId == rt.record.macId && it.id !in removedForNowIds }
            MacState(
                id = rt.record.macId,
                name = rt.record.displayName,
                macName = rt.record.macName,
                alias = rt.record.alias,
                macIcon = rt.record.macIcon,
                iconOverride = rt.record.iconOverride,
                link = link,
                caps = rt.caps,
                slot = rt.slot,
                pairedAtMs = rt.record.pairedAtMs,
                lastSeenAtMs = rt.lastSeenAtMs,
                pendingCount = pendingCount,
                pushStatus = rt.pushStatus,
                away = rt.away,
                update = rt.presence?.u,
                clockSkew = rt.clockSkew,
                isDirect = rt.record.isDirect,
                directConnected = hasActiveDirectLink(rt.record.macId),
            )
        }

        val inboxItems = requests.values
            .filter { it.id !in removedForNowIds }
            .sortedByDescending { it.summary.createdAt }
            .map { req ->
                val macName = macs[req.macId]?.record?.displayName ?: req.macId
                InboxItem(
                    macId = req.macId,
                    macName = macName,
                    requestId = req.requestId,
                    summary = req.summary,
                    view = req.view,
                    receivedAtMs = req.receivedAtMs,
                    unread = req.unread,
                    state = req.state,
                    submissionAction = req.submissionAction,
                    rejection = req.rejection,
                )
            }

        val agentItems = macs.values
            .filter { it.online && it.isHandshaken }
            .flatMap { rt ->
                val macName = rt.record.displayName
                rt.agents.values.map { AgentItem(rt.record.macId, macName, it) }
            }
            .sortedWith(
                compareBy<AgentItem> { agentStateRank(it.view.state) }
                    .thenByDescending { it.view.lastActivityAt },
            )

        var markBook = MarkBook()
        for ((id, rt) in macs) {
            if (rt.marks.isNotEmpty()) {
                markBook = markBook.withMacEntries(id, rt.marks.values.toList())
            }
        }

        val trafficStats = brokerHost?.let { storage.localPhoneTraffic(it, month) }
        val brokerTraffic = brokerHost?.let { host ->
            val recs = storage.trafficRecordsForBroker(host, month)
            if (recs.isEmpty()) {
                null
            } else {
                BrokerTraffic(
                    broker = TrafficRecord.brokerId(host),
                    month = month,
                    records = recs,
                    limitBytes = storage.trafficLimitBytes(),
                    reminderPercent = storage.trafficReminderPercent(host, month),
                )
            }
        }

        _state.value = EngineState(
            pairingsLoaded = started,
            pairingStorageIssue = pairingStorageIssue,
            phase = phase,
            uiForeground = uiForeground,
            serviceActive = serviceActive,
            troubleNotice = troubleNotice,
            macs = macStates,
            inbox = inboxItems,
            removedForNowIds = removedForNowIds.toSet(),
            pairing = candidate?.let {
                PairingState(PairingStage.Finishing, it.record.macName, pairingSession?.sas, it.expiresAtMs)
            } ?: pairingSession?.toPairingState() ?: terminalPairing,
            clockSkew = candidateRuntime?.clockSkew == true || macs.values.any { it.clockSkew },
            push = pushStatus,
            historyRevision = historyRevision,
            traffic = trafficStats,
            brokerTraffic = brokerTraffic,
            trafficStorageIssue = trafficStorageIssue,
            brokerHost = brokerHost,
            agents = agentItems,
            watches = watches.toMap(),
            taskOptions = taskOptions.toMap(),
            refreshingTaskOptions = refreshingTaskOptions.toSet(),
            taskSkills = taskSkills.toMap(),
            taskTodos = taskTodos.toMap(),
            tasks = tasks.toList(),
            marks = markBook,
            submissions = submissions.toMap(),
            endAwayResults = endAwayResults,
        )
    }

    internal fun emitEvent(event: EngineEvent) {
        _events.tryEmit(event)
    }

    internal fun scheduleTimerLocked(key: String, delayMs: Long, block: suspend () -> Unit) {
        timers.remove(key)?.cancel()
        timers[key] = scope.launch {
            delay(delayMs.coerceAtLeast(0L))
            var stillActive = false
            mutex.withLock {
                if (timers[key] === coroutineContext[Job]) {
                    timers.remove(key)
                    stillActive = true
                }
            }
            if (stillActive) block()
        }
    }

    internal fun cancelTimerLocked(key: String) {
        timers.remove(key)?.cancel()
    }

    internal fun cancelMacTimersLocked(macId: String) {
        val keys = timers.keys.filter { it.endsWith(".$macId") }
        for (k in keys) timers.remove(k)?.cancel()
    }

    internal fun cancelConnectionTimersLocked() {
        val keys = timers.keys.filter { it == "settle" || it == "trouble" || it.startsWith("hello.") }
        for (k in keys) timers.remove(k)?.cancel()
    }

    internal fun cancelAllTimersLocked() {
        for (job in timers.values) job.cancel()
        timers.clear()
    }

    internal fun resetMacSessionsLocked() {
        failAllMailboxesLocked(BackendException.MacOffline())
        closeAllDirectAccelLocked()
        directAccelUnreachable.clear()
        for ((macId, rt) in macs) {
            if (!rt.record.isDirect) finishPageLocked(macId)
        }
        for (macId in macs.keys) cancelPendingForMacLocked(macId)
        for (rt in macs.values + listOfNotNull(candidateRuntime)) {
            rt.sync = SyncPhase.NONE
            rt.currentHelloNonce = null
            rt.currentHelloAttempt = 0
            rt.helloNonces.clear()
            rt.helloRounds = 0
            rt.presence = null
            rt.inboxRev = null
            rt.agents.clear()
            rt.agentsRev = null
            rt.fetching.clear()
            rt.ackSent.clear()
            rt.seenSent.clear()
            rt.sentPushDigest = null
            rt.probedPushGeneration = null
            rt.pushProbeAttempts = 0
        }
        presenceCache.clear()
    }

    internal fun failActiveDownloadsLocked(error: Throwable) {
        for (dl in downloads.values) {
            if (!dl.deferred.isCompleted) dl.deferred.completeExceptionally(error)
        }
        downloads.clear()
    }

    internal fun failActiveUploadsLocked(error: Throwable) {
        uploadChannels.values.forEach { it.close(error) }
        uploadChannels.clear()
    }

    internal fun failAllMailboxesLocked(error: Throwable) {
        failActiveDownloadsLocked(error)
        failActiveUploadsLocked(error)
        slotBoxes.values.forEach { it.completeExceptionally(error) }
        slotBoxes.clear()
        interjectBoxes.values.forEach { it.completeExceptionally(error) }
        interjectBoxes.clear()
        interjectStateBoxes.values.forEach { it.completeExceptionally(error) }
        interjectStateBoxes.clear()
        sessionEditBoxes.values.forEach { it.completeExceptionally(error) }
        sessionEditBoxes.clear()
        muteBoxes.values.forEach { it.completeExceptionally(error) }
        muteBoxes.clear()
        workspaceEditBoxes.values.forEach { it.completeExceptionally(error) }
        workspaceEditBoxes.clear()
        workspaceBrowseBoxes.values.forEach { it.completeExceptionally(error) }
        workspaceBrowseBoxes.clear()
        workspaceAddBoxes.values.forEach { it.completeExceptionally(error) }
        workspaceAddBoxes.clear()
        todoProjectsBoxes.values.flatten().forEach { it.completeExceptionally(error) }
        todoProjectsBoxes.clear()
        todoListBoxes.values.flatten().forEach { it.completeExceptionally(error) }
        todoListBoxes.clear()
        todoAckBoxes.values.forEach { it.completeExceptionally(error) }
        todoAckBoxes.clear()
        todoDetailBoxes.values.flatten().forEach { it.completeExceptionally(error) }
        todoDetailBoxes.clear()
        historySessionBoxes.values.forEach { it.completeExceptionally(error) }
        historySessionBoxes.clear()
        historyExchangeBoxes.values.forEach { it.completeExceptionally(error) }
        historyExchangeBoxes.clear()
        assetLinkBoxes.values.forEach { it.completeExceptionally(error) }
        assetLinkBoxes.clear()
    }

    internal fun utcMonth(nowMs: Long): String {
        val zdt = Instant.ofEpochMilli(nowMs).atZone(ZoneOffset.UTC)
        return "%04d-%02d".format(zdt.year, zdt.monthValue)
    }

    private fun agentStateRank(state: String): Int = when (state) {
        "waiting" -> 0
        "working" -> 1
        "idle" -> 2
        else -> 3
    }

    // Domain methods delegated cleanly to PhoneEngineHandlers.kt.
    override suspend fun requestState(id: String): RequestState? = mutex.withLock { requests[id]?.state }
    override suspend fun markSeen(macId: String, requestId: String) = markSeenImpl(macId, requestId)
    override suspend fun prioritizeRequest(macId: String, requestId: String) {
        mutex.withLock { priorityRequestKey = InboxItem.key(macId, requestId) }
        scope.launch { fetchRequest(macId, requestId) }
    }

    override suspend fun submitAnswer(
        macId: String,
        requestId: String,
        action: String,
        answers: List<com.naituw.humaninloop.protocol.AnswerItem>,
        todoIds: List<String>,
        directive: com.naituw.humaninloop.protocol.AnswerDirective?,
        annotations: List<com.naituw.humaninloop.protocol.AnnotationItem>,
        attachmentAnnotations: List<com.naituw.humaninloop.protocol.AttachmentAnnotationGroup>,
        wake: Boolean,
    ): String = submitAnswerImpl(macId, requestId, action, answers, todoIds, directive, annotations, attachmentAnnotations, wake)

    override suspend fun submitConfirm(
        macId: String,
        requestId: String,
        wireIndex: Int?,
        dismiss: Boolean,
        input: String?,
    ): String = submitConfirmImpl(macId, requestId, wireIndex, dismiss, input)

    override suspend fun retrySubmission(clientMsgId: String) = retrySubmissionImpl(clientMsgId)
    override suspend fun discardSubmission(clientMsgId: String) = discardSubmissionImpl(clientMsgId)
    override suspend fun removeRequestForNow(macId: String, requestId: String) = removeRequestForNowImpl(macId, requestId)
    override suspend fun upload(macId: String, requestId: String, source: UploadSource, progress: (Double) -> Unit): String =
        uploadImpl(macId, UploadScope(requestId = requestId), source, progress)

    override suspend fun cancelUpload(macId: String, uploadId: String) {
        if (!Bytes.isValidId(uploadId)) throw BackendException.Invalid("Invalid upload ID")
        mutex.withLock {
            if (macs[macId]?.sync != SyncPhase.SYNCED) throw BackendException.MacOffline()
            uploadChannels.remove("$macId|$uploadId")?.close(BackendException.Cancelled())
        }
        if (!sendTyped(UploadCancel.serializer(), UploadCancel(uploadId), macId)) throw BackendException.MacOffline()
    }

    override suspend fun download(macId: String, asset: AssetRef, progress: (Double) -> Unit): File =
        downloadImpl(macId, asset, wantPreview = false, progress = progress).file

    override suspend fun downloadForViewing(macId: String, asset: AssetRef, progress: (Double) -> Unit): ViewableAsset =
        downloadImpl(macId, asset, wantPreview = true, progress = progress)

    override suspend fun downloadForExport(macId: String, asset: AssetRef, progress: (Double) -> Unit): File {
        mutex.withLock { activeExports += 1 }
        try {
            return downloadImpl(macId, asset, wantPreview = false, progress = progress).file
        } finally {
            val shouldDisconnect = mutex.withLock {
                activeExports = (activeExports - 1).coerceAtLeast(0)
                !wantsConnectionLocked()
            }
            if (shouldDisconnect) disconnectCleanly()
        }
    }

    override suspend fun attachmentLink(macId: String, assetId: String, refKey: String, image: Boolean): AssetRef =
        attachmentLinkImpl(macId, assetId, refKey, image)

    override suspend fun setFollow(macId: String, agentKey: String, on: Boolean) = setFollowImpl(macId, agentKey, on)
    override suspend fun watch(macId: String, agentKey: String, open: Boolean) = watchImpl(macId, agentKey, open)
    override suspend fun sendInterject(
        macId: String,
        agentKey: String,
        text: String,
        files: List<UploadSource>,
        clientMsgId: String?,
        progress: (Double) -> Unit,
    ): InterjectOutcome = sendInterjectImpl(macId, agentKey, text, files, clientMsgId, progress)

    override suspend fun clearInterject(macId: String, agentKey: String): Int = clearInterjectImpl(macId, agentKey)
    override suspend fun queryInterject(macId: String, agentKey: String): InterjectInfo = queryInterjectImpl(macId, agentKey)
    override suspend fun recallInterject(macId: String, agentKey: String): InterjectInfo =
        queryInterjectImpl(macId, agentKey, take = true)

    override suspend fun loadTaskOptions(macId: String, forceReload: Boolean, agentKind: String?) =
        loadTaskOptionsImpl(macId, forceReload, agentKind)

    override suspend fun editTaskWorkspace(
        macId: String,
        workspaceId: String,
        op: TaskWorkspaceEditOp,
    ): TaskWorkspaceEditResult = editTaskWorkspaceImpl(macId, workspaceId, op)

    override suspend fun browseTaskWorkspaces(
        macId: String,
        dirToken: String?,
        query: String?,
    ): TaskWorkspaceBrowseResult = browseTaskWorkspacesImpl(macId, dirToken, query)

    override suspend fun addTaskWorkspace(
        macId: String,
        dirToken: String,
        pin: Boolean,
    ): TaskWorkspaceAddResult = addTaskWorkspaceImpl(macId, dirToken, pin)

    override suspend fun loadTaskSkills(macId: String, workspaceId: String, agentKind: String, forceReload: Boolean) =
        loadTaskSkillsImpl(macId, workspaceId, agentKind, forceReload)

    override suspend fun loadTaskTodos(macId: String, workspaceId: String) = loadTaskTodosImpl(macId, workspaceId)
    override suspend fun createTask(macId: String, draft: TaskDraft, progress: (Double) -> Unit): String =
        createTaskImpl(macId, draft, progress)

    override suspend fun retryTask(id: String) = retryTaskImpl(id)
    override suspend fun dismissTask(id: String) = mutex.withLock {
        cancelTimerLocked("task.$id")
        tasks.removeAll { it.id == id }
        taskBodies.remove(id)
        publishLocked()
    }

    override suspend fun takeSlot(macId: String) = takeSlotImpl(macId)
    override suspend fun setAway(macId: String, on: Boolean, note: String?) = setAwayImpl(macId, on, note)
    override suspend fun setHostMute(macId: String, muted: Boolean, allAgents: Boolean) =
        sendMuteImpl(macId) { id ->
            val set = AwaySet(id, on = false, muteAll = muted, allAgents = if (muted) null else allAgents)
            Plain.of(AwaySet.serializer(), set, clock.nowMs())
        }

    override suspend fun setAgentMute(macId: String, agent: String, muted: Boolean) =
        sendMuteImpl(macId) { id -> Plain.of(AwayAgentSet.serializer(), AwayAgentSet(id, agent, muted), clock.nowMs()) }

    override suspend fun setSessionAway(macId: String, sessionId: String, setting: AwaySessionSetting, note: String?) =
        setSessionAwayImpl(macId, sessionId, setting, note)

    override suspend fun endAllAway() {
        endAllAwayImpl()
    }
    override suspend fun endAllAwayResults() = endAllAwayImpl()
    override suspend fun editSessionMark(macId: String, agentKey: String, mark: MarkView?): MarkView? =
        editSessionMarkImpl(macId, agentKey, mark)

    override suspend fun editSessionTitle(macId: String, agentKey: String, title: String): SessionTitleView =
        editSessionTitleImpl(macId, agentKey, title)

    override suspend fun todoProjects(macId: String): TodoProjects = todoProjectsImpl(macId)
    override suspend fun todoList(macId: String, projectId: String): ProjectTodos = todoListImpl(macId, projectId)
    override suspend fun todoApply(macId: String, operation: TodoOperation): TodoAck = todoApplyImpl(macId, operation)
    override suspend fun todoDetail(macId: String, todoId: String): TodoDetail = todoDetailImpl(macId, todoId)
    override suspend fun todoWatch(macId: String, on: Boolean) = todoWatchImpl(macId, on)
    override suspend fun sessionHistory(macId: String, agentKey: String, beforeMs: Long, beforeId: String?, limit: Int): SessionHistory =
        sessionHistoryImpl(macId, agentKey, beforeMs, beforeId, limit)

    override suspend fun sessionExchange(macId: String, id: String): SessionExchange? = sessionExchangeImpl(macId, id)
    override suspend fun history(): List<HistoryEntry> = storage.loadHistory()
    override suspend fun titleTimelines(): Map<String, List<SessionTitleChange>> = storage.loadTitleTimelines()
    override suspend fun deleteHistory(id: String) {
        storage.deleteHistory(id)
        mutex.withLock { historyRevision += 1; publishLocked() }
    }

    override suspend fun clearHistory() {
        storage.clearHistory()
        mutex.withLock { historyRevision += 1; publishLocked() }
    }

    override suspend fun updatePushToken(token: ByteArray?) {
        // Android uses Foreground Service MQTT fg=1 (relay is APNs-only); track status cleanly.
        mutex.withLock {
            pushStatus = if (token == null) PushStatus.NoToken else PushStatus.NoRelay
            publishLocked()
        }
    }

    override suspend fun refreshTraffic() = refreshTrafficImpl()

    override suspend fun openLocalPreview(macId: String, broker: Boolean): LocalPreviewChannel =
        openLocalPreviewImpl(macId, broker)

    override suspend fun registerUnifiedPush(handle: String, p256dh: String, auth: String) =
        registerUnifiedPushImpl(handle, p256dh, auth)

    override suspend fun unregisterUnifiedPush() = unregisterUnifiedPushImpl()

    override suspend fun ackUnifiedPushProbe(macId: String, probeNonce: String) =
        ackUnifiedPushProbeImpl(macId, probeNonce)

    companion object {
        internal const val HELLO_NONCES_KEPT = 8
        internal const val PRESENCE_CACHE_MAX = 512
        internal const val FOREGROUND_PROBE_THRESHOLD_MS = 10_000L
    }
}
