package com.naituw.humaninloop.transport

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Network endpoint used to reach an MQTT broker.
 */
data class BrokerEndpoint(
    val kind: Kind,
    val host: String,
    val port: Int,
) {
    enum class Kind(val wireValue: String) {
        /** MQTT 3.1.1 over raw TLS (default port 8883). */
        TLS("tls"),

        /** MQTT 3.1.1 over WebSocket TLS on /mqtt (default port 8084). */
        WSS("wss"),

        /** Plain TCP; strictly restricted to loopback test brokers in debug builds. */
        TCP("tcp"),
    }
}

/**
 * Retained Last Will and Testament message published by the broker when the link drops uncleanly.
 */
data class BrokerWill(
    val topic: String,
    val payload: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BrokerWill) return false
        return topic == other.topic && payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = topic.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}

/** Alias matching LWT terminology in configuration APIs. */
typealias LwtConfig = BrokerWill

/**
 * High-level broker configuration used by [EndpointPlan] and [ManagedBrokerConnection].
 */
data class BrokerConfig(
    val host: String,
    val port: Int = DEFAULT_TLS_PORT,
    val wsPort: Int = DEFAULT_WSS_PORT,
    val username: String,
    val password: String,
    val lastTransport: String? = null,
    val allowPlainLoopback: Boolean = false,
    val keepAliveSecs: Int = DEFAULT_KEEP_ALIVE_SECS,
    val fastFallbackTimeoutMs: Long = DEFAULT_FAST_FALLBACK_TIMEOUT_MS,
    val connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    val publishTimeoutMs: Long = DEFAULT_PUBLISH_TIMEOUT_MS,
    val maxPacketBytes: Int = DEFAULT_MAX_PACKET_BYTES,
    val wsPath: String = DEFAULT_WS_PATH,
    val wsSubprotocol: String = DEFAULT_WS_SUBPROTOCOL,
) {
    companion object {
        const val DEFAULT_TLS_PORT: Int = 8883
        const val DEFAULT_WSS_PORT: Int = 8084
        const val DEFAULT_KEEP_ALIVE_SECS: Int = 30
        const val DEFAULT_FAST_FALLBACK_TIMEOUT_MS: Long = 2_000L
        const val DEFAULT_CONNECT_TIMEOUT_MS: Long = 8_000L
        const val DEFAULT_PUBLISH_TIMEOUT_MS: Long = 10_000L
        const val DEFAULT_MAX_PACKET_BYTES: Int = 1_000_000
        const val DEFAULT_WS_PATH: String = "/mqtt"
        const val DEFAULT_WS_SUBPROTOCOL: String = "mqtt"
    }
}

/**
 * Per-attempt parameters passed to [BrokerClient.connect].
 */
data class BrokerConnectParams(
    val clientId: String,
    val username: String,
    val password: String,
    val keepAliveSecs: Int = BrokerConfig.DEFAULT_KEEP_ALIVE_SECS,
    val connectTimeoutMs: Long = BrokerConfig.DEFAULT_CONNECT_TIMEOUT_MS,
    val publishTimeoutMs: Long = BrokerConfig.DEFAULT_PUBLISH_TIMEOUT_MS,
    val maxPacketBytes: Int = BrokerConfig.DEFAULT_MAX_PACKET_BYTES,
    val will: BrokerWill? = null,
    val attemptId: Long = 0L,
    val wsPath: String = BrokerConfig.DEFAULT_WS_PATH,
    val wsSubprotocol: String = BrokerConfig.DEFAULT_WS_SUBPROTOCOL,
)

/**
 * Observable connection lifecycle state for UI status banners and session engines.
 */
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data class Connecting(val via: BrokerEndpoint.Kind, val attempt: Long) : ConnectionState
    data class Connected(val via: BrokerEndpoint.Kind, val attempt: Long) : ConnectionState
    data class Backoff(val retryAtMs: Long, val attempt: Int, val reason: String) : ConnectionState
    data class Refused(val reason: String, val authFailed: Boolean = true) : ConnectionState
}

/**
 * Ordered events emitted by [BrokerClient] and [ManagedBrokerConnection].
 */
sealed interface BrokerEvent {
    data class Connected(
        val via: BrokerEndpoint.Kind,
        val attempt: Long = 0L,
    ) : BrokerEvent

    /**
     * The broker link went down. [requested] is true when [BrokerClient.disconnect] initiated it.
     */
    data class Disconnected(
        val reason: String,
        val authFailed: Boolean,
        val requested: Boolean,
        val attempt: Long = 0L,
    ) : BrokerEvent

    /**
     * Terminal refusal from the broker (e.g. invalid credentials or ACL rejection).
     * Reconnect loops must halt until credentials or configuration change.
     */
    data class ConnectionRefused(
        val reason: String,
        val authFailed: Boolean = true,
        val attempt: Long = 0L,
    ) : BrokerEvent

    /** Result of a QoS 1 subscribe request (SUBACK). */
    data class Subscribed(
        val topics: List<String>,
        val failed: List<String>,
        val attempt: Long? = null,
    ) : BrokerEvent

    /** Inbound MQTT PUBLISH message. */
    data class Message(
        val topic: String,
        val payload: ByteArray,
        val retained: Boolean,
        val attempt: Long? = null,
    ) : BrokerEvent {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Message) return false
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

    /** Result of a 4-second bidirectional self-echo probe on the phone's downlink topic. */
    data class SelfEchoResult(
        val ok: Boolean,
        val latencyMs: Long? = null,
        val reason: String? = null,
    ) : BrokerEvent
}

/**
 * Callback hooks for byte-level traffic accounting (used by TrafficLedger).
 *
 * [payloadBytes] is the exact application payload byte count (matching iOS TrafficLedger);
 * [wireBytes] includes MQTT 3.1.1 PUBLISH fixed header, topic length, and packet identifier bytes.
 */
interface TrafficObserver {
    fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean)
    fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean)

    companion object {
        val NoOp: TrafficObserver = object : TrafficObserver {
            override fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean) = Unit
            override fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean) = Unit
        }
    }
}

/**
 * Exact MQTT 3.1.1 PUBLISH packet wire-length estimator.
 */
object MqttWireEstimator {
    fun publishBytes(topic: String, payloadBytes: Int, qos: Int = 1): Int {
        val topicBytes = topic.toByteArray(Charsets.UTF_8).size
        val variableHeaderBytes = 2 + topicBytes + if (qos > 0) 2 else 0
        val remainingLength = variableHeaderBytes + payloadBytes.coerceAtLeast(0)
        return 1 + remainingLengthVarintSize(remainingLength) + remainingLength
    }

    private fun remainingLengthVarintSize(length: Int): Int = when {
        length < 128 -> 1
        length < 16_384 -> 2
        length < 2_097_152 -> 3
        else -> 4
    }
}

/**
 * Wire-v1 MQTT topic builders and compact presence payload formatting.
 * Kept self-contained so :core-transport stays decoupled from :core-protocol DTOs.
 */
object TransportTopics {
    private val validUserRegex = Regex("^[A-Za-z0-9]{1,64}$")

    fun isValidUser(user: String): Boolean = validUserRegex.matches(user)

    fun downlink(user: String, phoneId: String): String = "ah/$user/d/$phoneId"

    fun uplink(user: String, macId: String): String = "ah/$user/u/$macId"

    fun presence(user: String, deviceId: String): String = "ah/$user/s/$deviceId"

    fun presenceWildcard(user: String): String = "ah/$user/s/+"

    fun pairing(user: String, ticketId: String): String = "ah/$user/p/$ticketId"

    fun clientId(phoneId: String, suffixHex: String): String = "ah-$phoneId-$suffixHex"

    /**
     * Compact plaintext JSON presence payload matching wire-v1 Presence schema.
     * Used for CONNECT Last Will and clean disconnect goodbye presence updates.
     */
    fun presencePayload(
        online: Boolean,
        timestampSec: Long,
        foreground: Boolean,
        role: String = "phone",
    ): ByteArray {
        val o = if (online) 1 else 0
        val fg = if (foreground) 1 else 0
        val safeRole = role.replace("\\", "\\\\").replace("\"", "\\\"")
        return """{"o":$o,"t":$timestampSec,"r":"$safeRole","fg":$fg}""".toByteArray(Charsets.UTF_8)
    }
}

/**
 * Low-level MQTT broker client abstraction (single event consumer, QoS 1, clean session).
 *
 * Production uses [HiveMqBrokerClient]; unit tests and previews use [LoopbackClient].
 */
interface BrokerClient {
    /** Ordered connection, subscription, and inbound message events. Intended for a single collector. */
    val events: Flow<BrokerEvent>

    /** Current connection state of this client instance. */
    val connectionState: StateFlow<ConnectionState>

    /** Starts one connection attempt; outcome arrives via [events] as Connected or Disconnected. */
    fun connect(endpoint: BrokerEndpoint, params: BrokerConnectParams)

    /** Closes the active connection cleanly (broker does not publish the Last Will). */
    fun disconnect()

    /** Subscribes to all given topic filters at QoS 1; result arrives as [BrokerEvent.Subscribed]. */
    fun subscribe(topics: List<String>)

    /** Unsubscribes from the given topic filters. */
    fun unsubscribe(topics: List<String>)

    /**
     * Publishes at QoS 1 and suspends until PUBACK or timeout.
     * Returns false when disconnected, oversized, timed out, or rejected.
     */
    suspend fun publish(topic: String, payload: ByteArray, retain: Boolean = false): Boolean

    /** Releases underlying resources. */
    fun close() {
        disconnect()
    }
}
