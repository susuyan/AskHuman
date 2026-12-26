package com.naituw.humaninloop.transport

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Recorded publish entry stored by [LoopbackBroker] for test assertions.
 */
data class PublishedRecord(
    val topic: String,
    val payload: ByteArray,
    val retained: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PublishedRecord) return false
        return topic == other.topic &&
            retained == other.retained &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = topic.hashCode()
        result = 31 * result + payload.contentHashCode()
        result = 31 * result + retained.hashCode()
        return result
    }
}

/**
 * Full in-memory multi-client MQTT broker with retained storage, Last Will delivery, `+` and `#`
 * wildcard matching, and per-user topic ACL (`ah/<username>/#`).
 *
 * Used by `:core-engine`, `:core-mock`, and unit tests without touching the network.
 */
class LoopbackBroker(
    accounts: Map<String, String>,
) {
    private val lock = Any()
    private val accounts: MutableMap<String, String> = accounts.toMutableMap()
    private val retained: MutableMap<String, ByteArray> = LinkedHashMap()
    private val clients: MutableSet<LoopbackClient> = LinkedHashSet()
    private val publishLog: MutableList<PublishedRecord> = mutableListOf()

    /** All messages published by any client (including triggered LWTs), in order. */
    val log: List<PublishedRecord>
        get() = synchronized(lock) { publishLog.toList() }

    /** Creates a new client connected to this in-memory broker. */
    fun makeClient(trafficObserver: TrafficObserver = TrafficObserver.NoOp): LoopbackClient =
        LoopbackClient(broker = this, trafficObserver = trafficObserver)

    /** Returns the currently retained payload for [topic], or null if none exists. */
    fun retainedPayload(topic: String): ByteArray? =
        synchronized(lock) { retained[topic]?.copyOf() }

    /** Adds or updates a broker credential pair at runtime (useful for credential-rotation tests). */
    fun setAccount(username: String, password: String) {
        synchronized(lock) {
            accounts[username] = password
        }
    }

    internal fun authenticate(username: String, password: String): Boolean =
        synchronized(lock) { accounts[username] == password }

    internal fun register(client: LoopbackClient) {
        synchronized(lock) { clients += client }
    }

    internal fun unregister(client: LoopbackClient) {
        synchronized(lock) { clients -= client }
    }

    internal fun allowsSubscribe(username: String, filter: String): Boolean =
        filter.startsWith("ah/$username/")

    internal fun publish(
        user: String,
        topic: String,
        payload: ByteArray,
        retain: Boolean,
    ): Boolean {
        if (!topic.startsWith("ah/$user/")) return false
        val copy = payload.copyOf()
        val targets = synchronized(lock) {
            publishLog += PublishedRecord(topic = topic, payload = copy, retained = retain)
            if (retain) {
                if (copy.isEmpty()) {
                    retained.remove(topic)
                } else {
                    retained[topic] = copy
                }
            }
            clients.toList()
        }
        for (target in targets) {
            target.deliver(topic = topic, payload = copy, retained = false)
        }
        return true
    }

    internal fun retainedMatching(filter: String): List<Pair<String, ByteArray>> =
        synchronized(lock) {
            retained.entries
                .filter { matches(filter = filter, topic = it.key) }
                .sortedBy { it.key }
                .map { it.key to it.value.copyOf() }
        }

    companion object {
        /**
         * MQTT topic filter matching supporting `+` (single-level) and `#` (multi-level) wildcards.
         */
        fun matches(filter: String, topic: String): Boolean {
            val f = filter.split('/')
            val t = topic.split('/')
            var i = 0
            while (i < f.size) {
                if (f[i] == "#") return true
                if (i >= t.size) return false
                if (f[i] != "+" && f[i] != t[i]) return false
                i += 1
            }
            return f.size == t.size
        }
    }
}

/**
 * One client attached to a [LoopbackBroker], exposing deterministic fault-injection hooks for
 * transport, reconnection, fast-fallback, and zombie-link tests.
 */
class LoopbackClient internal constructor(
    private val broker: LoopbackBroker,
    private val trafficObserver: TrafficObserver = TrafficObserver.NoOp,
) : BrokerClient {

    private val lock = Any()
    private val eventChannel = Channel<BrokerEvent>(Channel.UNLIMITED)
    override val events: Flow<BrokerEvent> = eventChannel.receiveAsFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private var user: String = ""
    private var will: BrokerWill? = null
    private var maxPacketBytes: Int = BrokerConfig.DEFAULT_MAX_PACKET_BYTES
    private val filters: MutableSet<String> = LinkedHashSet()
    private var connected: Boolean = false
    private var currentAttempt: Long = 0L
    private var via: BrokerEndpoint.Kind = BrokerEndpoint.Kind.TLS

    private val attemptLog: MutableList<BrokerEndpoint.Kind> = mutableListOf()
    private val timeoutLogMs: MutableList<Long> = mutableListOf()

    /** Endpoint kinds that immediately fail with "port unreachable". */
    @Volatile
    var refusedKinds: Set<BrokerEndpoint.Kind> = emptySet()

    /**
     * Endpoint kinds whose CONNECT never responds (simulating a blackholed firewall port so
     * caller connect timers / 2s fast-fallback trigger).
     */
    @Volatile
    var blackholedKinds: Set<BrokerEndpoint.Kind> = emptySet()

    /** When true, outbound publishes return false while the client still appears connected. */
    @Volatile
    var failsPublishes: Boolean = false

    /**
     * When true, outbound publishes succeed, but inbound messages are silently dropped (half-open
     * zombie socket). Resets to false on the next successful [connect].
     */
    @Volatile
    var dropsInbound: Boolean = false

    /** Artificial latency injected before each publish completes. */
    @Volatile
    var publishDelayMs: Long = 0L

    /** Optional predicate returning true to silently drop delivery of specific inbound messages. */
    @Volatile
    var dropInboundPredicate: ((topic: String, payload: ByteArray) -> Boolean)? = null

    /** Optional suspending hook awaited with the topic before each publish executes. */
    @Volatile
    var beforePublish: (suspend (topic: String) -> Unit)? = null

    val isConnected: Boolean
        get() = synchronized(lock) { connected }

    /** Recorded endpoint kinds for every [connect] invocation, in order. */
    val attempts: List<BrokerEndpoint.Kind>
        get() = synchronized(lock) { attemptLog.toList() }

    /** Recorded connect timeouts (ms) for every [connect] invocation, in order. */
    val connectTimeoutsMs: List<Long>
        get() = synchronized(lock) { timeoutLogMs.toList() }

    override fun connect(endpoint: BrokerEndpoint, params: BrokerConnectParams) {
        synchronized(lock) {
            attemptLog += endpoint.kind
            timeoutLogMs += params.connectTimeoutMs
            currentAttempt = params.attemptId
            _connectionState.value = ConnectionState.Connecting(endpoint.kind, params.attemptId)
        }

        if (endpoint.kind in blackholedKinds) {
            // Intentionally emit neither Connected nor Disconnected so caller timeout fires.
            return
        }

        if (endpoint.kind in refusedKinds) {
            synchronized(lock) {
                connected = false
                _connectionState.value = ConnectionState.Idle
            }
            eventChannel.trySend(
                BrokerEvent.Disconnected(
                    reason = "port unreachable",
                    authFailed = false,
                    requested = false,
                    attempt = params.attemptId,
                ),
            )
            return
        }

        if (!broker.authenticate(params.username, params.password)) {
            synchronized(lock) {
                connected = false
                _connectionState.value = ConnectionState.Refused(reason = "bad credentials", authFailed = true)
            }
            eventChannel.trySend(
                BrokerEvent.Disconnected(
                    reason = "bad credentials",
                    authFailed = true,
                    requested = false,
                    attempt = params.attemptId,
                ),
            )
            return
        }

        synchronized(lock) {
            user = params.username
            will = params.will
            maxPacketBytes = params.maxPacketBytes
            filters.clear()
            connected = true
            dropsInbound = false
            via = endpoint.kind
            _connectionState.value = ConnectionState.Connected(endpoint.kind, params.attemptId)
        }
        broker.register(this)
        eventChannel.trySend(BrokerEvent.Connected(via = endpoint.kind, attempt = params.attemptId))
    }

    override fun disconnect() {
        val (wasConnected, attempt) = synchronized(lock) {
            val was = connected
            val att = currentAttempt
            connected = false
            will = null
            filters.clear()
            _connectionState.value = ConnectionState.Idle
            was to att
        }
        broker.unregister(this)
        if (wasConnected) {
            eventChannel.trySend(
                BrokerEvent.Disconnected(
                    reason = "closed",
                    authFailed = false,
                    requested = true,
                    attempt = attempt,
                ),
            )
        }
    }

    /**
     * Simulates an abrupt network drop: unregisters the client and asks the broker to publish
     * the registered Last Will as a retained message.
     */
    fun drop(reason: String = "connection lost") {
        val snapshot = synchronized(lock) {
            if (!connected) return
            val s = DropSnapshot(
                attempt = currentAttempt,
                will = will,
                owner = user,
            )
            connected = false
            will = null
            filters.clear()
            _connectionState.value = ConnectionState.Idle
            s
        }
        broker.unregister(this)
        snapshot.will?.let { lwt ->
            broker.publish(user = snapshot.owner, topic = lwt.topic, payload = lwt.payload, retain = true)
        }
        eventChannel.trySend(
            BrokerEvent.Disconnected(
                reason = reason,
                authFailed = false,
                requested = false,
                attempt = snapshot.attempt,
            ),
        )
    }

    override fun subscribe(topics: List<String>) {
        if (topics.isEmpty()) return
        val (owner, live) = synchronized(lock) { user to connected }
        if (!live) return

        val ok = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (filter in topics) {
            if (broker.allowsSubscribe(owner, filter)) {
                ok += filter
            } else {
                failed += filter
            }
        }
        synchronized(lock) {
            filters.addAll(ok)
        }
        eventChannel.trySend(BrokerEvent.Subscribed(topics = ok, failed = failed))

        for (filter in ok) {
            for ((topic, payload) in broker.retainedMatching(filter)) {
                if (!dropsInbound && dropInboundPredicate?.invoke(topic, payload) != true) {
                    trafficObserver.onBytesReceived(
                        topic = topic,
                        payloadBytes = payload.size,
                        wireBytes = MqttWireEstimator.publishBytes(topic, payload.size, qos = 1),
                        retained = true,
                    )
                    eventChannel.trySend(BrokerEvent.Message(topic = topic, payload = payload, retained = true))
                }
            }
        }
    }

    override fun unsubscribe(topics: List<String>) {
        synchronized(lock) {
            filters.removeAll(topics.toSet())
        }
    }

    override suspend fun publish(topic: String, payload: ByteArray, retain: Boolean): Boolean {
        beforePublish?.invoke(topic)
        val delayMs = publishDelayMs
        if (delayMs > 0L) {
            delay(delayMs)
        }
        val wireBytes = MqttWireEstimator.publishBytes(topic, payload.size, qos = 1)
        val (owner, live, limit) = synchronized(lock) { Triple(user, connected, maxPacketBytes) }
        if (!live || failsPublishes || payload.size > limit) {
            trafficObserver.onBytesSent(topic, payload.size, wireBytes, confirmed = false)
            return false
        }
        val ok = broker.publish(user = owner, topic = topic, payload = payload, retain = retain)
        trafficObserver.onBytesSent(topic, payload.size, wireBytes, confirmed = ok)
        return ok
    }

    override fun close() {
        disconnect()
        eventChannel.close()
    }

    internal fun deliver(topic: String, payload: ByteArray, retained: Boolean) {
        val wanted = synchronized(lock) {
            connected && !dropsInbound && filters.any { LoopbackBroker.matches(filter = it, topic = topic) }
        }
        if (!wanted) return
        if (dropInboundPredicate?.invoke(topic, payload) == true) return
        val copy = payload.copyOf()
        trafficObserver.onBytesReceived(
            topic = topic,
            payloadBytes = copy.size,
            wireBytes = MqttWireEstimator.publishBytes(topic, copy.size, qos = 1),
            retained = retained,
        )
        eventChannel.trySend(BrokerEvent.Message(topic = topic, payload = copy, retained = retained))
    }

    private class DropSnapshot(
        val attempt: Long,
        val will: BrokerWill?,
        val owner: String,
    )
}
