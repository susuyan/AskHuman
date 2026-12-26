package com.naituw.humaninloop.transport

import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.MqttClientSslConfig
import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.datatypes.MqttTopicFilter
import com.hivemq.client.mqtt.lifecycle.MqttDisconnectSource
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3ConnAckException
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3SubAckException
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAck
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAckReturnCode
import com.hivemq.client.mqtt.mqtt3.message.subscribe.Mqtt3Subscribe
import com.hivemq.client.mqtt.mqtt3.message.subscribe.Mqtt3Subscription
import com.hivemq.client.mqtt.mqtt3.message.subscribe.suback.Mqtt3SubAckReturnCode
import com.hivemq.client.mqtt.mqtt3.message.unsubscribe.Mqtt3Unsubscribe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.TimeUnit

/**
 * Production [BrokerClient] backed by HiveMQ MQTT Client 1.4.x (MQTT 3.1.1, clean session, QoS 1).
 *
 * Every [connect] call creates an isolated [Link] instance so callbacks from abandoned or timed-out
 * attempts can never leak into a newer connection. Supports raw TLS (8883), WebSocket over TLS on
 * `/mqtt` (443 / 8084), and loopback plain TCP (debug/tests only).
 */
class HiveMqBrokerClient internal constructor(
    private val trafficObserver: TrafficObserver,
    private val sslConfigOverride: ((BrokerEndpoint, Long) -> MqttClientSslConfig)?,
) : BrokerClient {

    constructor(
        trafficObserver: TrafficObserver = TrafficObserver.NoOp,
    ) : this(
        trafficObserver = trafficObserver,
        sslConfigOverride = null,
    )

    private val lock = Any()
    private val eventChannel = Channel<BrokerEvent>(Channel.UNLIMITED)
    override val events: Flow<BrokerEvent> = eventChannel.receiveAsFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private var activeLink: Link? = null
    private val inFlightPublishes = mutableSetOf<InFlightPublish>()

    override fun connect(endpoint: BrokerEndpoint, params: BrokerConnectParams) {
        val link: Link
        synchronized(lock) {
            teardownLocked(announce = false)
            _connectionState.value = ConnectionState.Connecting(endpoint.kind, params.attemptId)
            val built = try {
                buildMqttClient(endpoint, params)
            } catch (err: Throwable) {
                _connectionState.value = ConnectionState.Idle
                emitEvent(
                    BrokerEvent.Disconnected(
                        reason = err.message ?: "invalid connection settings",
                        authFailed = false,
                        requested = false,
                        attempt = params.attemptId,
                    ),
                )
                return
            }
            link = Link(
                mqtt = built.first,
                kind = endpoint.kind,
                attempt = params.attemptId,
                publishTimeoutMs = params.publishTimeoutMs,
                maxPacketBytes = params.maxPacketBytes,
            )
            built.second.link = link
            activeLink = link
        }

        // Register global publish consumer before connecting so retained bursts on subscribe are never lost.
        link.mqtt.publishes(MqttGlobalPublishFilter.ALL) { publish ->
            val topic = publish.topic.toString()
            val payload = publish.payloadAsBytes
            val retained = publish.isRetain
            val qosCode = publish.qos.code
            val shouldEmit = synchronized(lock) { activeLink === link && link.connected }
            if (shouldEmit) {
                trafficObserver.onBytesReceived(
                    topic = topic,
                    payloadBytes = payload.size,
                    wireBytes = MqttWireEstimator.publishBytes(topic, payload.size, qos = qosCode),
                    retained = retained,
                )
                emitEvent(BrokerEvent.Message(topic = topic, payload = payload, retained = retained))
            }
        }

        val connectBuilder = link.mqtt.connectWith()
            .cleanSession(true)
            .keepAlive(params.keepAliveSecs.coerceIn(1, 65_535))
            .restrictions()
            .sendMaximumPacketSize(params.maxPacketBytes)
            .applyRestrictions()

        if (params.username.isNotEmpty() || params.password.isNotEmpty()) {
            connectBuilder.simpleAuth()
                .username(params.username)
                .password(params.password.toByteArray(Charsets.UTF_8))
                .applySimpleAuth()
        }

        params.will?.let { will ->
            connectBuilder.willPublish()
                .topic(will.topic)
                .payload(will.payload)
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(true)
                .applyWillPublish()
        }

        val connectFuture = connectBuilder.send()
        val alreadyClosed = synchronized(lock) {
            link.connectFuture = connectFuture
            activeLink !== link || link.closed
        }
        if (alreadyClosed) {
            connectFuture.cancel(true)
            runCatching { link.mqtt.disconnect() }
            return
        }

        connectFuture.whenComplete { _, error ->
            if (error == null) {
                onConnected(link)
            } else {
                onConnectFailed(link, error)
            }
        }
    }

    override fun disconnect() {
        synchronized(lock) {
            teardownLocked(announce = true)
            _connectionState.value = ConnectionState.Idle
        }
    }

    override fun subscribe(topics: List<String>) {
        if (topics.isEmpty()) return
        val link = synchronized(lock) { activeLink?.takeIf { it.connected } } ?: return

        val subscriptions = topics.map { filter ->
            Mqtt3Subscription.builder()
                .topicFilter(filter)
                .qos(MqttQos.AT_LEAST_ONCE)
                .build()
        }
        val request = Mqtt3Subscribe.builder()
            .addSubscriptions(subscriptions)
            .build()

        link.mqtt.subscribe(request).whenComplete { subAck, error ->
            val isCurrent = synchronized(lock) { activeLink === link && link.connected }
            if (!isCurrent) return@whenComplete

            // HiveMQ completes exceptionally with Mqtt3SubAckException when any topic in a
            // batch returns 0x80 (FAILURE); unwrap it so per-topic success/failure is preserved.
            val resolvedSubAck = subAck ?: (error?.let(::unwrap) as? Mqtt3SubAckException)?.mqttMessage
            if (resolvedSubAck == null) {
                emitEvent(BrokerEvent.Subscribed(topics = emptyList(), failed = topics))
                return@whenComplete
            }

            val ok = mutableListOf<String>()
            val failed = mutableListOf<String>()
            val codes = resolvedSubAck.returnCodes
            for (i in topics.indices) {
                val code = codes.getOrNull(i)
                if (code != null && code != Mqtt3SubAckReturnCode.FAILURE) {
                    ok += topics[i]
                } else {
                    failed += topics[i]
                }
            }
            emitEvent(BrokerEvent.Subscribed(topics = ok, failed = failed))
        }
    }

    override fun unsubscribe(topics: List<String>) {
        if (topics.isEmpty()) return
        val link = synchronized(lock) { activeLink?.takeIf { it.connected } } ?: return
        val request = Mqtt3Unsubscribe.builder()
            .addTopicFilters(topics.map(MqttTopicFilter::of))
            .build()
        link.mqtt.unsubscribe(request)
    }

    override suspend fun publish(topic: String, payload: ByteArray, retain: Boolean): Boolean {
        val wireBytes = MqttWireEstimator.publishBytes(topic, payload.size, qos = 1)
        val link = synchronized(lock) { activeLink?.takeIf { it.connected } }
        if (link == null || payload.size > link.maxPacketBytes) {
            trafficObserver.onBytesSent(topic, payload.size, wireBytes, confirmed = false)
            return false
        }

        val deferred = CompletableDeferred<Boolean>()
        val inFlight = InFlightPublish(link = link, deferred = deferred)
        val registered = synchronized(lock) {
            if (activeLink === link && link.connected) {
                inFlightPublishes += inFlight
                true
            } else {
                false
            }
        }
        if (!registered) {
            trafficObserver.onBytesSent(topic, payload.size, wireBytes, confirmed = false)
            return false
        }

        try {
            link.mqtt.publishWith()
                .topic(topic)
                .payload(payload)
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(retain)
                .send()
                .whenComplete { _, error ->
                    val stillCurrent = synchronized(lock) {
                        inFlightPublishes.remove(inFlight)
                        activeLink === link
                    }
                    deferred.complete(stillCurrent && error == null)
                }

            val ok = withTimeoutOrNull(link.publishTimeoutMs) { deferred.await() } ?: false
            if (!ok) {
                synchronized(lock) { inFlightPublishes.remove(inFlight) }
                deferred.complete(false)
            }
            trafficObserver.onBytesSent(topic, payload.size, wireBytes, confirmed = ok)
            return ok
        } catch (_: Throwable) {
            synchronized(lock) { inFlightPublishes.remove(inFlight) }
            deferred.complete(false)
            trafficObserver.onBytesSent(topic, payload.size, wireBytes, confirmed = false)
            return false
        }
    }

    override fun close() {
        synchronized(lock) {
            teardownLocked(announce = false)
            _connectionState.value = ConnectionState.Idle
        }
        eventChannel.close()
    }

    private fun buildMqttClient(
        endpoint: BrokerEndpoint,
        params: BrokerConnectParams,
    ): Pair<Mqtt3AsyncClient, LinkHolder> {
        require(endpoint.host.isNotBlank()) { "broker host must not be blank" }
        require(endpoint.port in 1..65_535) { "broker port out of range: ${endpoint.port}" }

        val holder = LinkHolder()
        val timeoutMs = params.connectTimeoutMs.coerceAtLeast(100L)

        val builder = MqttClient.builder()
            .useMqttVersion3()
            .identifier(params.clientId)

        val transport = builder.transportConfig()
            .serverHost(endpoint.host)
            .serverPort(endpoint.port)
            .socketConnectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .mqttConnectTimeout(timeoutMs, TimeUnit.MILLISECONDS)

        when (endpoint.kind) {
            BrokerEndpoint.Kind.TLS -> {
                applySslConfig(transport, endpoint, timeoutMs)
            }
            BrokerEndpoint.Kind.WSS -> {
                ensureWebSocketRuntimeAvailable()
                applySslConfig(transport, endpoint, timeoutMs)
                transport.webSocketConfig()
                    .serverPath(params.wsPath)
                    .subprotocol(params.wsSubprotocol)
                    .handshakeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .applyWebSocketConfig()
            }
            BrokerEndpoint.Kind.TCP -> {
                // Plain TCP for local loopback test brokers only.
            }
        }
        transport.applyTransportConfig()

        builder.addConnectedListener {
            val link = holder.link ?: return@addConnectedListener
            val stale = synchronized(lock) { activeLink !== link || link.closed }
            if (stale) {
                runCatching { link.mqtt.disconnect() }
            }
        }

        builder.addDisconnectedListener { ctx ->
            val link = holder.link ?: return@addDisconnectedListener
            if (ctx.source == MqttDisconnectSource.USER) return@addDisconnectedListener
            onUnexpectedDisconnect(link, ctx.cause)
        }

        return builder.buildAsync() to holder
    }

    private fun applySslConfig(
        transport: com.hivemq.client.mqtt.MqttClientTransportConfigBuilder.Nested<*>,
        endpoint: BrokerEndpoint,
        timeoutMs: Long,
    ) {
        val override = sslConfigOverride?.invoke(endpoint, timeoutMs)
        if (override != null) {
            transport.sslConfig(override)
        } else {
            transport.sslConfig()
                .handshakeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .applySslConfig()
        }
    }

    private fun ensureWebSocketRuntimeAvailable() {
        try {
            Class.forName(
                "io.netty.handler.codec.http.websocketx.WebSocketVersion",
                false,
                HiveMqBrokerClient::class.java.classLoader,
            )
        } catch (err: Throwable) {
            throw IllegalStateException("WebSocket transport runtime classes are missing", err)
        }
    }

    private fun onConnected(link: Link) {
        val accepted = synchronized(lock) {
            link.connectFuture = null
            if (activeLink !== link || link.closed) {
                false
            } else {
                link.connected = true
                _connectionState.value = ConnectionState.Connected(link.kind, link.attempt)
                true
            }
        }
        if (accepted) {
            emitEvent(BrokerEvent.Connected(via = link.kind, attempt = link.attempt))
        } else {
            // Link was superseded while CONNECT was in flight; ensure socket closes cleanly.
            runCatching { link.mqtt.disconnect() }
        }
    }

    private fun onConnectFailed(link: Link, error: Throwable) {
        val unwrapped = unwrap(error)
        val connAckCode = (unwrapped as? Mqtt3ConnAckException)?.mqttMessage?.returnCode
        val authFailed = connAckCode == Mqtt3ConnAckReturnCode.BAD_USER_NAME_OR_PASSWORD ||
            connAckCode == Mqtt3ConnAckReturnCode.NOT_AUTHORIZED
        val reason = when {
            connAckCode != null -> "broker refused the connection ($connAckCode)"
            !unwrapped.message.isNullOrBlank() -> unwrapped.message!!
            else -> unwrapped.javaClass.simpleName
        }

        val emit = synchronized(lock) {
            link.connectFuture = null
            if (activeLink !== link || link.closed) {
                false
            } else {
                link.closed = true
                link.connected = false
                activeLink = null
                failPublishesLocked(link)
                _connectionState.value = if (authFailed) {
                    ConnectionState.Refused(reason = reason, authFailed = true)
                } else {
                    ConnectionState.Idle
                }
                true
            }
        }
        if (emit) {
            runCatching { link.mqtt.disconnect() }
            emitEvent(
                BrokerEvent.Disconnected(
                    reason = reason,
                    authFailed = authFailed,
                    requested = false,
                    attempt = link.attempt,
                ),
            )
        }
    }

    private fun onUnexpectedDisconnect(link: Link, cause: Throwable?) {
        val wasConnected = synchronized(lock) { link.connected }
        if (!wasConnected) {
            // Fail immediately if Netty/HiveMQ reports a fatal handshake error before connectFuture settles.
            if (cause != null) {
                onConnectFailed(link, cause)
            }
            return
        }

        val unwrapped = cause?.let(::unwrap)
        val connAckCode = (unwrapped as? Mqtt3ConnAckException)?.mqttMessage?.returnCode
        val authFailed = connAckCode == Mqtt3ConnAckReturnCode.BAD_USER_NAME_OR_PASSWORD ||
            connAckCode == Mqtt3ConnAckReturnCode.NOT_AUTHORIZED
        val reason = when {
            connAckCode != null -> "broker refused the connection ($connAckCode)"
            !unwrapped?.message.isNullOrBlank() -> unwrapped!!.message!!
            else -> "connection closed"
        }

        val emit = synchronized(lock) {
            link.connectFuture = null
            if (activeLink !== link || link.closed || !link.connected) {
                false
            } else {
                link.closed = true
                link.connected = false
                activeLink = null
                failPublishesLocked(link)
                _connectionState.value = if (authFailed) {
                    ConnectionState.Refused(reason = reason, authFailed = true)
                } else {
                    ConnectionState.Idle
                }
                true
            }
        }
        if (emit) {
            emitEvent(
                BrokerEvent.Disconnected(
                    reason = reason,
                    authFailed = authFailed,
                    requested = false,
                    attempt = link.attempt,
                ),
            )
        }
    }

    private fun teardownLocked(announce: Boolean) {
        val link = activeLink ?: return
        activeLink = null
        link.closed = true
        val wasConnected = link.connected
        link.connected = false
        failPublishesLocked(link)
        val pendingConnect = link.connectFuture
        link.connectFuture = null
        pendingConnect?.cancel(true)
        runCatching { link.mqtt.disconnect() }
        if (announce && wasConnected) {
            emitEvent(
                BrokerEvent.Disconnected(
                    reason = "closed",
                    authFailed = false,
                    requested = true,
                    attempt = link.attempt,
                ),
            )
        }
    }

    private fun failPublishesLocked(link: Link) {
        val iter = inFlightPublishes.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            if (item.link === link) {
                iter.remove()
                item.deferred.complete(false)
            }
        }
    }

    private fun emitEvent(event: BrokerEvent) {
        eventChannel.trySend(event)
    }

    private fun unwrap(error: Throwable): Throwable {
        var cur = error
        while (cur is CompletionException && cur.cause != null) {
            cur = cur.cause!!
        }
        return cur
    }

    private class LinkHolder {
        @Volatile
        var link: Link? = null
    }

    private class Link(
        val mqtt: Mqtt3AsyncClient,
        val kind: BrokerEndpoint.Kind,
        val attempt: Long,
        val publishTimeoutMs: Long,
        val maxPacketBytes: Int,
    ) {
        var connected: Boolean = false
        var closed: Boolean = false
        var connectFuture: CompletableFuture<Mqtt3ConnAck>? = null
    }

    private class InFlightPublish(
        val link: Link,
        val deferred: CompletableDeferred<Boolean>,
    )
}
