package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.PushProbe
import com.naituw.humaninloop.protocol.PushProbeAck
import com.naituw.humaninloop.protocol.PushRegister
import com.naituw.humaninloop.protocol.PushState
import com.naituw.humaninloop.protocol.PushUnregister
import com.naituw.humaninloop.protocol.WebPushCrypto
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

private const val UNIFIED_PUSH_TTL_SECS = 365L * 24 * 3600
private const val PUSH_WAKE_TIMEOUT_MS = 20_000L

// UnifiedPush distributors (such as ntfy) broadcast NEW_ENDPOINT synchronously before WorkManager
// finishes opening the initial `?since=none` subscription stream (~1-4s on cold TLS connect).
// Bounded retransmission covers that attach window without unbounded polling.
internal val UNIFIED_PUSH_PROBE_RETRY_DELAYS_MS = longArrayOf(4_000L, 8_000L)

internal suspend fun PhoneEngine.registerUnifiedPushImpl(handle: String, p256dh: String, auth: String) {
    require(handle.length in 1..2048)
    require(p256dh.isNotBlank() && auth.isNotBlank())
    require(WebPushCrypto.isValidUnifiedPushEndpoint(handle)) { "UnifiedPush endpoint URL is not allowed" }
    start()
    val nowSec = clock.nowMs() / 1000
    val digest = Bytes.sha256Hex("unifiedpush|$handle|$p256dh|$auth".encodeToByteArray())
    val previousDigest = storage.loadPushRegistration()?.tokenDigest
    storage.savePushRegistration(
        StoredPushRegistration(
            handle = handle,
            env = "direct",
            expiresAtSec = nowSec + UNIFIED_PUSH_TTL_SECS,
            tokenDigest = digest,
            provider = "unifiedpush",
            p256dh = p256dh,
            auth = auth,
        ),
    )
    val macIds = mutex.withLock {
        if (previousDigest != digest) {
            for ((macId, rt) in macs) {
                cancelTimerLocked("push.probe.$macId")
                rt.sentPushDigest = null
                rt.verifiedPushDigest = null
                rt.probedPushGeneration = null
                rt.pushProbeAttempts = 0
                rt.resentMissingPushDigest = null
            }
        }
        val ids = macs.keys.toList()
        val needsWake = ids.isNotEmpty() && macs.values.any { it.verifiedPushDigest != digest && !it.isHandshaken }
        if (needsWake) {
            holdPushConnectionWakeLocked()
        }
        ids
    }
    for (macId in macIds) {
        sendUnifiedPushRegister(macId)
    }
}

internal suspend fun PhoneEngine.unregisterUnifiedPushImpl() {
    start()
    storage.savePushRegistration(null)
    val macIds = mutex.withLock {
        pendingProbeAcks.clear()
        cancelTimerLocked("push.wake")
        for ((macId, rt) in macs) {
            cancelTimerLocked("push.probe.$macId")
            rt.sentPushDigest = null
            rt.verifiedPushDigest = null
            rt.probedPushGeneration = null
            rt.pushProbeAttempts = 0
            rt.resentMissingPushDigest = null
        }
        macs.keys.toList()
    }
    for (macId in macIds) {
        sendTyped(PushUnregister.serializer(), PushUnregister(), macId)
    }
    val shouldDisconnect = mutex.withLock { !wantsConnectionLocked() && phase !is ConnectionPhase.Idle }
    if (shouldDisconnect) {
        disconnectCleanly()
    }
}

internal suspend fun PhoneEngine.sendUnifiedPushRegister(macId: String) {
    val registration = storage.loadPushRegistration() ?: return
    if (registration.provider != "unifiedpush") return
    val digest = registration.tokenDigest
    val shouldSend = mutex.withLock {
        val rt = macs[macId] ?: return@withLock false
        if (!rt.isHandshaken || !rt.caps.unifiedPush || !rt.caps.pushProbe) return@withLock false
        if (rt.sentPushDigest == digest || rt.verifiedPushDigest == digest) return@withLock false
        rt.sentPushDigest = digest
        true
    }
    if (!shouldSend) return
    val sent = sendTyped(
        PushRegister.serializer(),
        PushRegister(
            handle = registration.handle,
            env = registration.env,
            expiresAt = registration.expiresAtSec,
            provider = "unifiedpush",
            p256dh = registration.p256dh,
            auth = registration.auth,
        ),
        macId,
    )
    if (!sent) {
        mutex.withLock {
            val rt = macs[macId]
            if (rt != null && rt.sentPushDigest == digest) {
                rt.sentPushDigest = null
            }
        }
    }
}

internal suspend fun PhoneEngine.onPushState(macId: String, ps: PushState) {
    val registration = storage.loadPushRegistration()?.takeIf { it.provider == "unifiedpush" }
    var probeToSend: Pair<String, Long>? = null
    var resendRegister = false
    var endpointGone = false
    var releaseWakeDisconnect = false

    mutex.withLock {
        val rt = macs[macId] ?: return
        val unverifiedRelay = (ps.provider == "unifiedpush" || ps.provider == "fcm") &&
            ps.status == "ok" && ps.verified == false
        rt.pushStatus = if (unverifiedRelay) "unverified" else ps.status

        val generation = ps.regGeneration
        if (generation != null && generation != rt.pushGeneration) {
            rt.pushGeneration = generation
            val meta = storage.loadMacMeta(macId)
            storage.saveMacMeta(macId, meta.copy(lastPushGeneration = generation))
        }

        when {
            ps.status == "gone" -> {
                cancelTimerLocked("push.probe.$macId")
                rt.sentPushDigest = null
                rt.verifiedPushDigest = null
                rt.probedPushGeneration = null
                rt.pushProbeAttempts = 0
                pendingProbeAcks.remove(macId)
                if (registration != null) {
                    endpointGone = true
                }
            }

            ps.status == "missing" -> {
                cancelTimerLocked("push.probe.$macId")
                rt.verifiedPushDigest = null
                rt.probedPushGeneration = null
                rt.pushProbeAttempts = 0
                if (registration != null && rt.resentMissingPushDigest != registration.tokenDigest) {
                    rt.resentMissingPushDigest = registration.tokenDigest
                    rt.sentPushDigest = null
                    resendRegister = true
                }
            }

            ps.provider == "unifiedpush" && ps.status == "ok" && ps.verified == true -> {
                cancelTimerLocked("push.probe.$macId")
                rt.verifiedPushDigest = registration?.tokenDigest ?: rt.sentPushDigest
                rt.probedPushGeneration = null
                rt.pushProbeAttempts = 0
                rt.resentMissingPushDigest = null
                pendingProbeAcks.remove(macId)
                if (canReleasePushWakeLocked()) {
                    cancelTimerLocked("push.wake")
                    releaseWakeDisconnect = !wantsConnectionLocked() && phase !is ConnectionPhase.Idle
                }
            }

            ps.provider == "unifiedpush" && ps.status == "ok" && ps.verified == false && generation != null -> {
                rt.verifiedPushDigest = null
                if (ps.probeStatus == null && rt.probedPushGeneration != generation) {
                    rt.probedPushGeneration = generation
                    rt.pushProbeAttempts = 1
                    holdPushConnectionWakeLocked()
                    scheduleUnifiedPushProbeRetryLocked(macId, generation, retryIndex = 0)
                    probeToSend = Bytes.newMsgId() to generation
                } else if (ps.probeStatus == "failed") {
                    cancelTimerLocked("push.probe.$macId")
                    rt.probedPushGeneration = null
                    rt.pushProbeAttempts = 0
                    pendingProbeAcks.remove(macId)
                }
            }
        }
        publishLocked()
    }

    if (endpointGone) {
        emitEvent(EngineEvent.UnifiedPushEndpointGone(macId))
    }
    if (resendRegister) {
        sendUnifiedPushRegister(macId)
    }
    if (probeToSend != null) {
        val (nonce, generation) = probeToSend!!
        sendUnifiedPushProbe(macId, nonce, generation, resetOnFailure = true)
    }
    if (releaseWakeDisconnect) {
        disconnectCleanly()
    }
}

private suspend fun PhoneEngine.sendUnifiedPushProbe(
    macId: String,
    nonce: String,
    generation: Long,
    resetOnFailure: Boolean,
) {
    val sent = sendTyped(
        PushProbe.serializer(),
        PushProbe(probeNonce = nonce, regGeneration = generation, delaySecs = 0),
        macId,
    )
    if (!sent && resetOnFailure) {
        mutex.withLock {
            val rt = macs[macId]
            if (rt != null && rt.probedPushGeneration == generation) {
                cancelTimerLocked("push.probe.$macId")
                rt.probedPushGeneration = null
                rt.pushProbeAttempts = 0
            }
        }
    }
}

private fun PhoneEngine.scheduleUnifiedPushProbeRetryLocked(
    macId: String,
    generation: Long,
    retryIndex: Int,
) {
    if (retryIndex !in UNIFIED_PUSH_PROBE_RETRY_DELAYS_MS.indices) return
    val delayMs = UNIFIED_PUSH_PROBE_RETRY_DELAYS_MS[retryIndex]
    scheduleTimerLocked("push.probe.$macId", delayMs) {
        val retryProbe: Pair<String, Long>? = mutex.withLock {
            val rt = macs[macId] ?: return@withLock null
            if (rt.probedPushGeneration != generation || rt.verifiedPushDigest != null) return@withLock null
            if (!rt.isHandshaken || macId in pendingProbeAcks) return@withLock null
            rt.pushProbeAttempts += 1
            holdPushConnectionWakeLocked()
            scheduleUnifiedPushProbeRetryLocked(macId, generation, retryIndex + 1)
            Bytes.newMsgId() to generation
        }
        if (retryProbe != null) {
            sendUnifiedPushProbe(macId, retryProbe.first, retryProbe.second, resetOnFailure = false)
        }
    }
}

internal suspend fun PhoneEngine.ackUnifiedPushProbeImpl(macId: String, probeNonce: String) {
    if (probeNonce.isBlank()) return
    start()
    val immediateGeneration: Long? = mutex.withLock {
        val rt = macs[macId] ?: return
        cancelTimerLocked("push.probe.$macId")
        pendingProbeAcks[macId] = probeNonce
        holdPushConnectionWakeLocked()
        val gen = rt.pushGeneration
        if (rt.isHandshaken && gen > 0L) gen else null
    }
    if (immediateGeneration != null) {
        val sent = sendTyped(
            PushProbeAck.serializer(),
            PushProbeAck(probeNonce = probeNonce, regGeneration = immediateGeneration),
            macId,
        )
        if (sent) {
            mutex.withLock {
                if (pendingProbeAcks[macId] == probeNonce) {
                    pendingProbeAcks.remove(macId)
                }
            }
        }
    }
}

internal suspend fun PhoneEngine.flushPendingUnifiedPushProbeAck(macId: String): Boolean {
    val pending: Pair<String, Long> = mutex.withLock {
        val rt = macs[macId] ?: return false
        val nonce = pendingProbeAcks[macId] ?: return false
        val gen = rt.pushGeneration
        if (!rt.isHandshaken || gen <= 0L) return false
        nonce to gen
    }
    val (nonce, gen) = pending
    val sent = sendTyped(
        PushProbeAck.serializer(),
        PushProbeAck(probeNonce = nonce, regGeneration = gen),
        macId,
    )
    if (sent) {
        mutex.withLock {
            if (pendingProbeAcks[macId] == nonce) {
                pendingProbeAcks.remove(macId)
            }
        }
    }
    return sent
}

internal fun PhoneEngine.holdPushConnectionWakeLocked(durationMs: Long = PUSH_WAKE_TIMEOUT_MS) {
    scheduleTimerLocked("push.wake", durationMs) {
        val shouldDisconnect = mutex.withLock {
            pendingProbeAcks.clear()
            for (macId in macs.keys) cancelTimerLocked("push.probe.$macId")
            for (rt in macs.values) {
                rt.probedPushGeneration = null
                rt.pushProbeAttempts = 0
            }
            !wantsConnectionLocked() && phase !is ConnectionPhase.Idle
        }
        if (shouldDisconnect) {
            disconnectCleanly()
        }
    }
    if (started && wantsConnectionLocked() && phase is ConnectionPhase.Idle) {
        scope.launch {
            mutex.withLock {
                if (started && wantsConnectionLocked() && phase is ConnectionPhase.Idle) {
                    connectLocked()
                }
            }
        }
    }
}

private fun PhoneEngine.canReleasePushWakeLocked(): Boolean {
    if (pendingProbeAcks.isNotEmpty()) return false
    return macs.values.none { it.probedPushGeneration != null }
}
