package com.naituw.humaninloop.transport

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom

/**
 * Bidirectional 4-second self-echo probe on the phone's own downlink topic (`ah/{u}/d/{phoneId}`).
 *
 * A QoS 1 PUBACK only proves the outbound direction; receiving our own random 16-byte token back
 * proves both directions are alive and detects half-open sockets or silent slot takeovers.
 */
class SelfEchoProbe(
    val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val tokenGenerator: () -> ByteArray = defaultTokenGenerator,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var active: PendingProbe? = null

    val isInFlight: Boolean
        get() = synchronized(lock) { active != null }

    /**
     * Starts a self-echo probe by publishing a fresh 16-byte token to [downlinkTopic].
     *
     * The timeout runs independently of [publish], so a stalled 10s PUBACK never delays the 4s
     * zombie detection window.
     */
    fun start(
        scope: CoroutineScope,
        downlinkTopic: String,
        publish: suspend (topic: String, payload: ByteArray) -> Boolean,
        onResult: suspend (BrokerEvent.SelfEchoResult) -> Unit,
    ): ByteArray {
        val token = tokenGenerator().copyOf()
        require(token.size == TOKEN_BYTES) { "self-echo probe token must be $TOKEN_BYTES bytes" }
        val startedAtMs = clockMs()

        val probe = PendingProbe(
            token = token,
            downlinkTopic = downlinkTopic,
            startedAtMs = startedAtMs,
            onResult = onResult,
        )

        val previous = synchronized(lock) {
            val prev = active
            active = probe
            prev
        }
        previous?.cancelJobs()

        probe.timeoutJob = scope.launch {
            delay(timeoutMs)
            completeFailure(probe, reason = "self-echo probe timed out")
        }

        probe.publishJob = scope.launch {
            val published = try {
                publish(downlinkTopic, token)
            } catch (_: Throwable) {
                false
            }
            if (!published) {
                completeFailure(probe, reason = "self-echo probe publish failed")
            }
        }

        return token
    }

    /**
     * Checks whether an inbound message on [topic] matches the active self-echo token.
     *
     * Returns [BrokerEvent.SelfEchoResult] (with `ok = true`) when consumed as an echo so the caller
     * drops the raw token instead of handing it to envelope decryption; returns null otherwise.
     */
    fun handleInbound(topic: String, payload: ByteArray): BrokerEvent.SelfEchoResult? {
        val matched = synchronized(lock) {
            val current = active ?: return null
            if (current.downlinkTopic == topic && current.token.contentEquals(payload)) {
                active = null
                current
            } else {
                null
            }
        } ?: return null

        matched.cancelJobs()
        val latencyMs = (clockMs() - matched.startedAtMs).coerceAtLeast(0L)
        return BrokerEvent.SelfEchoResult(ok = true, latencyMs = latencyMs)
    }

    /**
     * Cancels any in-flight probe without firing a failure callback (used on disconnect/reconnect).
     */
    fun cancel() {
        val previous = synchronized(lock) {
            val prev = active
            active = null
            prev
        }
        previous?.cancelJobs()
    }

    private suspend fun completeFailure(probe: PendingProbe, reason: String) {
        val shouldNotify = synchronized(lock) {
            if (active === probe) {
                active = null
                true
            } else {
                false
            }
        }
        if (shouldNotify) {
            probe.cancelJobs()
            probe.onResult(BrokerEvent.SelfEchoResult(ok = false, latencyMs = null, reason = reason))
        }
    }

    private class PendingProbe(
        val token: ByteArray,
        val downlinkTopic: String,
        val startedAtMs: Long,
        val onResult: suspend (BrokerEvent.SelfEchoResult) -> Unit,
    ) {
        @Volatile
        var timeoutJob: Job? = null

        @Volatile
        var publishJob: Job? = null

        fun cancelJobs() {
            timeoutJob?.cancel()
            publishJob?.cancel()
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS: Long = 4_000L
        const val TOKEN_BYTES: Int = 16

        private val secureRandom = SecureRandom()
        private val defaultTokenGenerator: () -> ByteArray = {
            ByteArray(TOKEN_BYTES).also(secureRandom::nextBytes)
        }
    }
}
