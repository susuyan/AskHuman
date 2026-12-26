package com.naituw.humaninloop.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import kotlin.random.Random

/**
 * High-level broker connection orchestrator layering endpoint fallback, reconnect backoff,
 * outbound token-bucket pacing, LWT/clean-goodbye presence updates, and 4-second self-echo
 * zombie detection over any [BrokerClient].
 *
 * PhoneEngine may either drive [BrokerClient] directly (mirroring iOS PhoneEngine) or delegate
 * connection management to this orchestrator.
 */
class ManagedBrokerConnection(
    private val client: BrokerClient,
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val jitterProvider: () -> Double = { Random.nextDouble(0.0, ReconnectBackoff.MAX_JITTER) },
    private val echoProbe: SelfEchoProbe = SelfEchoProbe(clockMs = clockMs),
    private val rateLimiter: PublishRateLimiter = PublishRateLimiter(clockMs = clockMs),
    private val clientIdSuffixProvider: () -> String = defaultSuffixProvider,
) {
    private val stateMutex = Mutex()
    private val eventChannel = Channel<BrokerEvent>(Channel.UNLIMITED)
    val events: Flow<BrokerEvent> = eventChannel.receiveAsFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private var config: BrokerConfig? = null
    private var phoneId: String = ""
    private var role: String = "phone"
    @Volatile private var autoSubscriptions: List<String> = emptyList()
    private var wantConnected: Boolean = false

    private var endpoints: List<BrokerEndpoint> = emptyList()
    private var endpointIndex: Int = 0
    private var attemptId: Long = 0L
    private var fastFallbackUsed: Boolean = false
    private var attemptUsedFastFallback: Boolean = false
    private var lastSucceededTransport: BrokerEndpoint.Kind? = null

    private val backoff = ReconnectBackoff()
    private var connectTimeoutJob: Job? = null
    private var subscribeTimeoutJob: Job? = null
    private var reconnectJob: Job? = null
    private var pumpJob: Job? = null
    private val clientIdSuffix: String = clientIdSuffixProvider()

    val lastWorkingTransport: BrokerEndpoint.Kind?
        get() = lastSucceededTransport

    /**
     * Begins maintaining a connection to [brokerConfig] for [phoneId], automatically setting the
     * retained LWT on `ah/{u}/s/{phoneId}` and subscribing to [subscriptions] on CONNACK.
     */
    suspend fun start(
        brokerConfig: BrokerConfig,
        phoneId: String,
        subscriptions: List<String> = listOf(
            TransportTopics.downlink(brokerConfig.username, phoneId),
            TransportTopics.presenceWildcard(brokerConfig.username),
        ),
        role: String = "phone",
    ) {
        stateMutex.withLock {
            connectTimeoutJob?.cancel()
            connectTimeoutJob = null
            reconnectJob?.cancel()
            reconnectJob = null
            echoProbe.cancel()
            replaceSessionLocked()
            this.config = brokerConfig
            this.phoneId = phoneId
            this.role = role
            this.autoSubscriptions = subscriptions
            this.wantConnected = true
            this.fastFallbackUsed = false
            this.backoff.reset()
            ensurePumpLocked()
            startConnectingLocked()
        }
    }

    /**
     * Publishes an offline presence update on `ah/{u}/s/{phoneId}` (if currently connected and
     * [publishOfflinePresence] is true) and disconnects cleanly without triggering the LWT.
     */
    suspend fun stop(publishOfflinePresence: Boolean = true) {
        val goodbyeTarget = stateMutex.withLock {
            wantConnected = false
            subscribeTimeoutJob?.cancel()
            connectTimeoutJob?.cancel()
            connectTimeoutJob = null
            reconnectJob?.cancel()
            reconnectJob = null
            echoProbe.cancel()
            val cfg = config
            val shouldAnnounce = publishOfflinePresence &&
                _connectionState.value is ConnectionState.Connected &&
                cfg != null &&
                phoneId.isNotEmpty()
            if (shouldAnnounce) cfg else null
        }

        if (goodbyeTarget != null) {
            val presenceTopic = TransportTopics.presence(goodbyeTarget.username, phoneId)
            val payload = TransportTopics.presencePayload(
                online = false,
                timestampSec = clockMs() / 1_000L,
                foreground = false,
                role = role,
            )
            publish(topic = presenceTopic, payload = payload, retain = true, pace = false)
        }

        stateMutex.withLock {
            if (wantConnected) return
            attemptId += 1L
            client.disconnect()
            _connectionState.value = ConnectionState.Idle
        }
    }

    /**
     * Publishes through the underlying [BrokerClient], optionally pacing through the 6 msg/s
     * (burst 10) token bucket.
     */
    suspend fun publish(
        topic: String,
        payload: ByteArray,
        retain: Boolean = false,
        pace: Boolean = true,
    ): Boolean {
        if (pace) {
            rateLimiter.acquire()
        }
        return client.publish(topic = topic, payload = payload, retain = retain)
    }

    /** A paced packet may become obsolete while waiting for a token. */
    suspend fun publishIf(topic: String, payload: ByteArray, stillNeeded: suspend () -> Boolean): Boolean {
        val session = connectionState.value as? ConnectionState.Connected ?: return false
        rateLimiter.acquire()
        if (!stillNeeded() || connectionState.value !== session) return false
        return client.publish(topic = topic, payload = payload, retain = false)
    }

    fun subscribe(topics: List<String>) {
        client.subscribe(topics)
    }

    fun unsubscribe(topics: List<String>) {
        autoSubscriptions = autoSubscriptions - topics.toSet()
        client.unsubscribe(topics)
    }

    /**
     * Runs a 4-second bidirectional self-echo probe on `ah/{u}/d/{phoneId}`.
     * If the probe fails or times out, immediately drops and reconnects with zero backoff.
     */
    suspend fun probeLink(reconnectOnFailure: Boolean = true): Boolean {
        val (downlink, attempt) = stateMutex.withLock {
            val cfg = config ?: return false
            if (_connectionState.value !is ConnectionState.Connected || phoneId.isEmpty()) return false
            TransportTopics.downlink(cfg.username, phoneId) to attemptId
        }
        echoProbe.start(
            scope = scope,
            downlinkTopic = downlink,
            publish = { topic, payload -> client.publish(topic = topic, payload = payload, retain = false) },
            onResult = { result ->
                eventChannel.trySend(result)
                if (!result.ok && reconnectOnFailure) {
                    scope.launch { reconnect(attempt) }
                }
            },
        )
        return true
    }

    /** Wake only a pending retry. A concurrent connection or refusal must remain untouched. */
    suspend fun wakeBackoff() {
        stateMutex.withLock {
            if (wantConnected && _connectionState.value is ConnectionState.Backoff) {
                startConnectingLocked()
            }
        }
    }

    /**
     * Immediately drops any active or pending connection and reconnects with zero backoff.
     */
    suspend fun reconnectNow() = reconnect(null)

    private suspend fun reconnect(probeAttempt: Long?) {
        stateMutex.withLock {
            if (config == null) return
            if (probeAttempt != null && (!wantConnected || probeAttempt != attemptId)) return
            if (!wantConnected && _connectionState.value !is ConnectionState.Refused) return
            wantConnected = true
            connectTimeoutJob?.cancel()
            connectTimeoutJob = null
            reconnectJob?.cancel()
            reconnectJob = null
            echoProbe.cancel()
            replaceSessionLocked()
            backoff.reset()
            fastFallbackUsed = false
            _connectionState.value = ConnectionState.Idle
            startConnectingLocked()
        }
    }

    private fun replaceSessionLocked() {
        subscribeTimeoutJob?.cancel()
        val state = _connectionState.value
        if (state is ConnectionState.Connected) {
            // The client's close callback will be stale once the clean session starts.
            eventChannel.trySend(BrokerEvent.Disconnected("session replaced", false, true, attemptId))
        }
        if (state is ConnectionState.Connected || state is ConnectionState.Connecting) {
            attemptId += 1L
            client.disconnect()
            _connectionState.value = ConnectionState.Idle
        }
    }

    fun close() {
        subscribeTimeoutJob?.cancel()
        connectTimeoutJob?.cancel()
        reconnectJob?.cancel()
        echoProbe.cancel()
        pumpJob?.cancel()
        client.close()
        eventChannel.close()
    }

    private fun ensurePumpLocked() {
        if (pumpJob != null) return
        pumpJob = scope.launch {
            client.events.collect { event ->
                handleClientEvent(event)
            }
        }
    }

    private fun startConnectingLocked() {
        val cfg = config ?: return
        if (!wantConnected) return
        if (_connectionState.value is ConnectionState.Connecting ||
            _connectionState.value is ConnectionState.Connected
        ) {
            return
        }
        reconnectJob?.cancel()
        reconnectJob = null
        val preferred = lastSucceededTransport?.wireValue ?: cfg.lastTransport
        endpoints = EndpointPlan.endpoints(
            host = cfg.host,
            port = cfg.port,
            wsPort = cfg.wsPort,
            lastTransport = preferred,
            allowPlainLoopback = cfg.allowPlainLoopback,
        )
        endpointIndex = 0
        attemptConnectLocked()
    }

    private fun attemptConnectLocked() {
        val cfg = config ?: return
        if (!wantConnected || endpointIndex >= endpoints.size) return

        val endpoint = endpoints[endpointIndex]
        attemptId += 1L
        val currentAttempt = attemptId

        val useFastFallback = EndpointPlan.usesFastFallback(
            endpoints = endpoints,
            index = endpointIndex,
            fastFallbackUsed = fastFallbackUsed,
            fastFallbackTimeoutMs = cfg.fastFallbackTimeoutMs,
        )
        attemptUsedFastFallback = useFastFallback
        val timeoutMs = if (useFastFallback) cfg.fastFallbackTimeoutMs else cfg.connectTimeoutMs
        val graceMs = EndpointPlan.outerGraceMs(useFastFallback)

        val lwt = if (phoneId.isNotEmpty()) {
            BrokerWill(
                topic = TransportTopics.presence(cfg.username, phoneId),
                payload = TransportTopics.presencePayload(
                    online = false,
                    timestampSec = clockMs() / 1_000L,
                    foreground = false,
                    role = role,
                ),
            )
        } else {
            null
        }

        val params = BrokerConnectParams(
            clientId = TransportTopics.clientId(phoneId.ifEmpty { "anon" }, clientIdSuffix),
            username = cfg.username,
            password = cfg.password,
            keepAliveSecs = cfg.keepAliveSecs,
            connectTimeoutMs = timeoutMs,
            publishTimeoutMs = cfg.publishTimeoutMs,
            maxPacketBytes = cfg.maxPacketBytes,
            will = lwt,
            attemptId = currentAttempt,
            wsPath = cfg.wsPath,
            wsSubprotocol = cfg.wsSubprotocol,
        )

        _connectionState.value = ConnectionState.Connecting(endpoint.kind, currentAttempt)
        client.connect(endpoint, params)

        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(timeoutMs + graceMs)
            onConnectAttemptFailed(currentAttempt, "connection timed out")
        }
    }

    private suspend fun onConnectAttemptFailed(failedAttempt: Long, reason: String) {
        stateMutex.withLock {
            if (failedAttempt != attemptId || _connectionState.value !is ConnectionState.Connecting) return
            connectTimeoutJob?.cancel()
            connectTimeoutJob = null
            if (attemptUsedFastFallback) {
                fastFallbackUsed = true
            }
            attemptId += 1L
            client.disconnect()
            if (endpointIndex + 1 < endpoints.size) {
                endpointIndex += 1
                attemptConnectLocked()
            } else {
                scheduleReconnectLocked(reason)
            }
        }
    }

    private suspend fun handleClientEvent(event: BrokerEvent) {
        when (event) {
            is BrokerEvent.Connected -> {
                stateMutex.withLock {
                    if (event.attempt != attemptId || !wantConnected) return
                    connectTimeoutJob?.cancel()
                    connectTimeoutJob = null
                    lastSucceededTransport = event.via
                    fastFallbackUsed = false
                    _connectionState.value = ConnectionState.Connected(event.via, event.attempt)
                    eventChannel.trySend(event)
                    val topics = autoSubscriptions
                    if (topics.isNotEmpty()) {
                        client.subscribe(topics)
                        val timeout = checkNotNull(config).publishTimeoutMs
                        subscribeTimeoutJob = scope.launch {
                            delay(timeout)
                            stateMutex.withLock {
                                if (event.attempt != attemptId || !wantConnected || subscribeTimeoutJob !== coroutineContext[Job]) return@launch
                                eventChannel.trySend(BrokerEvent.Disconnected("SUBACK timed out", false, false, attemptId))
                                attemptId += 1L
                                client.disconnect()
                                scheduleReconnectLocked("SUBACK timed out")
                            }
                        }
                    } else {
                        backoff.reset()
                    }
                }
            }

            is BrokerEvent.Disconnected -> {
                var emitRefused: BrokerEvent.ConnectionRefused? = null
                var emitDisconnected = false
                stateMutex.withLock {
                    if (event.attempt != attemptId) return@withLock
                    connectTimeoutJob?.cancel()
                    connectTimeoutJob = null
                    echoProbe.cancel()

                    subscribeTimeoutJob?.cancel()
                    if (event.authFailed) {
                        wantConnected = false
                        _connectionState.value = ConnectionState.Refused(event.reason, authFailed = true)
                        emitRefused = BrokerEvent.ConnectionRefused(
                            reason = event.reason,
                            authFailed = true,
                            attempt = event.attempt,
                        )
                        emitDisconnected = true
                        return@withLock
                    }

                    if (event.requested || !wantConnected) {
                        _connectionState.value = ConnectionState.Idle
                        emitDisconnected = true
                        return@withLock
                    }

                    if (_connectionState.value is ConnectionState.Connecting) {
                        if (attemptUsedFastFallback) {
                            fastFallbackUsed = true
                        }
                        if (endpointIndex + 1 < endpoints.size) {
                            endpointIndex += 1
                            attemptConnectLocked()
                        } else {
                            emitDisconnected = true
                            scheduleReconnectLocked(event.reason)
                        }
                    } else {
                        emitDisconnected = true
                        scheduleReconnectLocked(event.reason)
                    }
                }
                emitRefused?.let { eventChannel.trySend(it) }
                if (emitDisconnected) {
                    eventChannel.trySend(event)
                }
            }

            is BrokerEvent.Subscribed -> stateMutex.withLock {
                if (_connectionState.value !is ConnectionState.Connected ||
                    (event.attempt != null && event.attempt != attemptId)
                ) return
                eventChannel.trySend(event)
                if (event.failed.isNotEmpty()) {
                    wantConnected = false
                    subscribeTimeoutJob?.cancel()
                    echoProbe.cancel()
                    val reason = "broker refused subscription to ${event.failed.joinToString(", ")}"
                    _connectionState.value = ConnectionState.Refused(reason, authFailed = false)
                    eventChannel.trySend(BrokerEvent.ConnectionRefused(reason, false, attemptId))
                    attemptId += 1L
                    client.disconnect()
                } else if (event.topics.containsAll(autoSubscriptions)) {
                    subscribeTimeoutJob?.cancel()
                    subscribeTimeoutJob = null
                    backoff.reset()
                }
            }

            is BrokerEvent.Message -> stateMutex.withLock {
                if (_connectionState.value !is ConnectionState.Connected ||
                    (event.attempt != null && event.attempt != attemptId)
                ) return
                eventChannel.trySend(echoProbe.handleInbound(event.topic, event.payload) ?: event)
            }

            is BrokerEvent.ConnectionRefused,
            is BrokerEvent.SelfEchoResult -> {
                eventChannel.trySend(event)
            }
        }
    }

    private fun scheduleReconnectLocked(reason: String) {
        if (!wantConnected) {
            _connectionState.value = ConnectionState.Idle
            return
        }
        val delayMs = backoff.nextDelayMs(jitterProvider())
        val retryAtMs = clockMs() + delayMs
        _connectionState.value = ConnectionState.Backoff(
            retryAtMs = retryAtMs,
            attempt = backoff.attempt,
            reason = reason,
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(delayMs)
            stateMutex.withLock {
                if (_connectionState.value is ConnectionState.Backoff) {
                    _connectionState.value = ConnectionState.Idle
                }
                startConnectingLocked()
            }
        }
    }

    companion object {
        private val secureRandom = SecureRandom()
        private val defaultSuffixProvider: () -> String = {
            val bytes = ByteArray(4)
            secureRandom.nextBytes(bytes)
            bytes.joinToString("") { b -> "%02x".format(b.toInt() and 0xFF) }
        }
    }
}
