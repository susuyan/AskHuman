package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.PushProbeAck
import com.naituw.humaninloop.protocol.PushRegister
import com.naituw.humaninloop.protocol.PushUnregister
import com.naituw.humaninloop.protocol.WebPushCrypto
import kotlinx.coroutines.sync.withLock

private const val UNIFIED_PUSH_TTL_SECS = 365L * 24 * 3600

internal suspend fun PhoneEngine.registerUnifiedPushImpl(handle: String, p256dh: String, auth: String) {
    require(handle.length in 1..2048)
    require(p256dh.isNotBlank() && auth.isNotBlank())
    require(WebPushCrypto.isValidUnifiedPushEndpoint(handle)) { "UnifiedPush endpoint URL is not allowed" }
    val nowSec = clock.nowMs() / 1000
    storage.savePushRegistration(
        StoredPushRegistration(
            handle = handle,
            env = "direct",
            expiresAtSec = nowSec + UNIFIED_PUSH_TTL_SECS,
            tokenDigest = Bytes.sha256Hex("$handle|$p256dh".encodeToByteArray()),
            provider = "unifiedpush",
            p256dh = p256dh,
            auth = auth,
        ),
    )
    val macIds = mutex.withLock { macs.keys.toList() }
    for (macId in macIds) {
        sendUnifiedPushRegister(macId)
    }
}

internal suspend fun PhoneEngine.unregisterUnifiedPushImpl() {
    storage.savePushRegistration(null)
    val macIds = mutex.withLock { macs.keys.toList() }
    for (macId in macIds) {
        sendTyped(PushUnregister.serializer(), PushUnregister(), macId)
    }
}

internal suspend fun PhoneEngine.sendUnifiedPushRegister(macId: String) {
    val registration = storage.loadPushRegistration() ?: return
    if (registration.provider != "unifiedpush") return
    val supported = mutex.withLock {
        val rt = macs[macId] ?: return@withLock false
        rt.sync == PhoneEngine.SyncPhase.SYNCED && rt.caps.unifiedPush && rt.caps.pushProbe
    }
    if (!supported) return
    sendTyped(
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
}

internal suspend fun PhoneEngine.ackUnifiedPushProbeImpl(macId: String, probeNonce: String) {
    val generation = mutex.withLock { macs[macId]?.pushGeneration ?: 0L }
    sendTyped(
        PushProbeAck.serializer(),
        PushProbeAck(probeNonce = probeNonce, regGeneration = generation),
        macId,
    )
}
