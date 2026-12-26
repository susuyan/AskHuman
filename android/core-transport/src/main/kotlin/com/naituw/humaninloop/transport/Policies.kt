package com.naituw.humaninloop.transport

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.ceil
import kotlin.math.min
import kotlin.random.Random

/**
 * Ordered endpoint selection and fast-fallback timeout policy.
 *
 * Tries the last working transport first (TLS 8883 before WSS 8084 by default).
 * Plain TCP is emitted only for loopback hosts when [allowPlainLoopback] is true.
 */
object EndpointPlan {
    private val loopbackHosts = setOf("localhost", "127.0.0.1", "::1")

    const val DEFAULT_FAST_FALLBACK_TIMEOUT_MS: Long = BrokerConfig.DEFAULT_FAST_FALLBACK_TIMEOUT_MS
    const val DEFAULT_CONNECT_TIMEOUT_MS: Long = BrokerConfig.DEFAULT_CONNECT_TIMEOUT_MS
    const val FAST_FALLBACK_GRACE_MS: Long = 250L
    const val DEFAULT_CONNECT_GRACE_MS: Long = 4_000L

    fun endpoints(
        host: String,
        port: Int,
        wsPort: Int,
        lastTransport: String?,
        allowPlainLoopback: Boolean,
    ): List<BrokerEndpoint> {
        val isLoopback = host.lowercase() in loopbackHosts
        if (allowPlainLoopback && isLoopback) {
            return listOf(BrokerEndpoint(BrokerEndpoint.Kind.TCP, host, port))
        }
        val list = mutableListOf<BrokerEndpoint>()
        if (port > 0) {
            list += BrokerEndpoint(BrokerEndpoint.Kind.TLS, host, port)
        }
        if (wsPort > 0) {
            list += BrokerEndpoint(BrokerEndpoint.Kind.WSS, host, wsPort)
        }
        if (list.isEmpty()) {
            list += BrokerEndpoint(BrokerEndpoint.Kind.TLS, host, port)
        }
        if (lastTransport == BrokerEndpoint.Kind.WSS.wireValue && list.size == 2) {
            list.reverse()
        }
        return list
    }

    fun endpoints(config: BrokerConfig): List<BrokerEndpoint> = endpoints(
        host = config.host,
        port = config.port,
        wsPort = config.wsPort,
        lastTransport = config.lastTransport,
        allowPlainLoopback = config.allowPlainLoopback,
    )

    /**
     * Returns true when this connection attempt should use the 2-second fast-fallback timeout:
     * first pass only, trying TLS while WSS is the immediately following candidate.
     */
    fun usesFastFallback(
        endpoints: List<BrokerEndpoint>,
        index: Int,
        fastFallbackUsed: Boolean,
        fastFallbackTimeoutMs: Long = DEFAULT_FAST_FALLBACK_TIMEOUT_MS,
    ): Boolean {
        if (fastFallbackUsed || fastFallbackTimeoutMs <= 0L) return false
        if (index < 0 || index + 1 >= endpoints.size) return false
        return endpoints[index].kind == BrokerEndpoint.Kind.TLS &&
            endpoints[index + 1].kind == BrokerEndpoint.Kind.WSS
    }

    fun connectTimeoutMs(
        endpoints: List<BrokerEndpoint>,
        index: Int,
        fastFallbackUsed: Boolean,
        fastFallbackTimeoutMs: Long = DEFAULT_FAST_FALLBACK_TIMEOUT_MS,
        defaultTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    ): Long = if (usesFastFallback(endpoints, index, fastFallbackUsed, fastFallbackTimeoutMs)) {
        fastFallbackTimeoutMs
    } else {
        defaultTimeoutMs
    }

    fun outerGraceMs(usedFastFallback: Boolean): Long =
        if (usedFastFallback) FAST_FALLBACK_GRACE_MS else DEFAULT_CONNECT_GRACE_MS
}

/**
 * Exponential reconnect backoff schedule: 1, 2, 4, 8, 15, then 30 seconds, plus 0..20% jitter.
 */
class ReconnectBackoff {
    var attempt: Int = 0
        private set

    fun nextDelaySeconds(jitter: Double = Random.nextDouble(0.0, MAX_JITTER)): Double {
        val clampedJitter = jitter.coerceIn(0.0, MAX_JITTER)
        val base = STEPS_SECONDS[min(attempt, STEPS_SECONDS.lastIndex)]
        attempt += 1
        return base * (1.0 + clampedJitter)
    }

    fun nextDelayMs(jitter: Double = Random.nextDouble(0.0, MAX_JITTER)): Long =
        (nextDelaySeconds(jitter) * 1_000.0).toLong()

    fun reset() {
        attempt = 0
    }

    companion object {
        val STEPS_SECONDS: DoubleArray = doubleArrayOf(1.0, 2.0, 4.0, 8.0, 15.0, 30.0)
        const val MAX_JITTER: Double = 0.2
    }
}

/**
 * Token bucket rate limiter for outbound MQTT publishes (default: 6 msg/s, burst of 10).
 */
class TokenBucket(
    val rate: Double = DEFAULT_RATE_PER_SEC,
    val burst: Double = DEFAULT_BURST,
    nowSeconds: Double = 0.0,
) {
    private var tokens: Double = burst
    private var lastSeconds: Double = nowSeconds

    init {
        require(rate > 0.0) { "rate must be positive" }
        require(burst >= 1.0) { "burst must be at least 1.0" }
    }

    /**
     * Consumes one token and returns seconds the caller should wait before publishing (0 when immediate).
     * Negative token debt accumulates so queued bursts pace smoothly at [rate].
     */
    fun takeSeconds(nowSeconds: Double): Double {
        val elapsed = (nowSeconds - lastSeconds).coerceAtLeast(0.0)
        tokens = min(burst, tokens + elapsed * rate)
        lastSeconds = nowSeconds
        if (tokens >= 1.0) {
            tokens -= 1.0
            return 0.0
        }
        val wait = (1.0 - tokens) / rate
        tokens -= 1.0
        return wait
    }

    /**
     * Millisecond convenience wrapper around [takeSeconds].
     */
    fun takeDelayMs(nowMs: Long): Long {
        val waitSec = takeSeconds(nowMs / 1_000.0)
        return if (waitSec <= 0.0) 0L else ceil(waitSec * 1_000.0).toLong()
    }

    companion object {
        const val DEFAULT_RATE_PER_SEC: Double = 6.0
        const val DEFAULT_BURST: Double = 10.0
    }
}

/**
 * Coroutine-friendly rate limiter backed by [TokenBucket] and a [Mutex].
 */
class PublishRateLimiter(
    ratePerSec: Double = TokenBucket.DEFAULT_RATE_PER_SEC,
    burst: Double = TokenBucket.DEFAULT_BURST,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val bucket = TokenBucket(rate = ratePerSec, burst = burst, nowSeconds = clockMs() / 1_000.0)

    /**
     * Reserves one outbound slot and suspends for the required pacing interval, if any.
     */
    suspend fun acquire(): Long {
        val waitMs = mutex.withLock {
            bucket.takeDelayMs(clockMs())
        }
        if (waitMs > 0L) {
            delay(waitMs)
        }
        return waitMs
    }
}
