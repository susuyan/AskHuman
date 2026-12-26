package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.EnvelopeErrorReason
import com.naituw.humaninloop.protocol.EnvelopeException
import com.naituw.humaninloop.protocol.PushPlain
import com.naituw.humaninloop.protocol.Wire
import kotlinx.serialization.json.JsonObject

/**
 * Decrypted push notification: the sending Mac's id and the authenticated [PushPlain] payload.
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHStore/PushDecryptor.swift`.
 */
data class DecryptedPush(
    val macId: String,
    val plain: PushPlain,
) {
    sealed class Kind {
        data object Ask : Kind()
        data object Note : Kind()
        data object Confirm : Kind()
        data object FollowDone : Kind()
        data object FollowWaiting : Kind()
        data object FollowFailed : Kind()
        data object FollowIncomplete : Kind()
        data object Resolved : Kind()

        /** Forward-compatible fallback for push kinds sent by newer Macs. */
        data class Other(val wire: String) : Kind()

        companion object {
            fun fromWire(wire: String): Kind = when (wire) {
                "ask" -> Ask
                "note" -> Note
                "confirm" -> Confirm
                "follow.done" -> FollowDone
                "follow.waiting" -> FollowWaiting
                "follow.failed" -> FollowFailed
                "follow.incomplete" -> FollowIncomplete
                "resolved" -> Resolved
                else -> Other(wire)
            }
        }
    }

    val kind: Kind get() = Kind.fromWire(plain.k)
    val headerLines: PushPlain.HeaderLines get() = plain.headerLines
}

enum class PushDecryptFailure {
    /** Notification carried no `ah` field (plain non-AskHuman system notification). */
    NO_PAYLOAD,

    /** `ah` payload, envelope version/compression, or decrypted `PushPlain` JSON is malformed. */
    MALFORMED,

    /** Sender `macId` is not currently paired in [Vault]. */
    UNKNOWN_MAC,

    /** Key id mismatch or ChaCha20-Poly1305 AEAD tag verification failed. */
    NOT_AUTHENTIC,

    /** Timestamp outside `[now - 60 min, now + 5 min]`. */
    STALE,
}

sealed class PushDecryptResult {
    data class Success(val push: DecryptedPush) : PushDecryptResult()
    data class Failure(val reason: PushDecryptFailure) : PushDecryptResult()
}

/**
 * Stateless E2E push payload decryptor matching `AHStore/PushDecryptor.swift`.
 *
 * Uses `AhEnvelope.parsePush` (defaults missing `"v"` to `1`, rejects compression `"z"`),
 * authenticates against the paired Mac's `m2p` key with AAD `"ah1|push|<sender>|<kid>"`,
 * and enforces the 60-minute max age and 5-minute future clock-skew window.
 */
object PushDecryptor {
    /**
     * Decrypts a notification payload JSON object containing an `"ah"` field (`{"ah": {...}}`).
     */
    fun decryptNotificationJson(
        payloadJson: String?,
        vault: Vault,
        nowMs: Long = System.currentTimeMillis(),
    ): PushDecryptResult {
        if (payloadJson.isNullOrBlank()) return PushDecryptResult.Failure(PushDecryptFailure.NO_PAYLOAD)
        val root = try {
            AhJson.parseToJsonElement(payloadJson) as? JsonObject
        } catch (_: Exception) {
            return PushDecryptResult.Failure(PushDecryptFailure.MALFORMED)
        } ?: return PushDecryptResult.Failure(PushDecryptFailure.MALFORMED)

        val ahElement = root["ah"] ?: return PushDecryptResult.Failure(PushDecryptFailure.NO_PAYLOAD)
        val ahObj = ahElement as? JsonObject
            ?: return PushDecryptResult.Failure(PushDecryptFailure.MALFORMED)
        return decryptAhJson(ahObj.toString().toByteArray(Charsets.UTF_8), vault, nowMs)
    }

    /**
     * Decrypts a notification data map (e.g. FCM `RemoteMessage.data` where `data["ah"]` holds
     * the JSON string of `{f, k, n, c}`).
     */
    fun decryptDataMap(
        data: Map<String, String>,
        vault: Vault,
        nowMs: Long = System.currentTimeMillis(),
    ): PushDecryptResult {
        val rawAh = data["ah"] ?: return PushDecryptResult.Failure(PushDecryptFailure.NO_PAYLOAD)
        return decryptAhJson(rawAh.toByteArray(Charsets.UTF_8), vault, nowMs)
    }

    /**
     * Decrypts raw UTF-8 JSON bytes of the `"ah"` envelope object (`{f, k, n, c}` with optional `v: 1`).
     */
    fun decryptAhJson(
        ahBytes: ByteArray?,
        vault: Vault,
        nowMs: Long = System.currentTimeMillis(),
    ): PushDecryptResult {
        if (ahBytes == null || ahBytes.isEmpty()) {
            return PushDecryptResult.Failure(PushDecryptFailure.NO_PAYLOAD)
        }
        val envelope = try {
            AhEnvelope.parsePush(ahBytes)
        } catch (_: EnvelopeException) {
            return PushDecryptResult.Failure(PushDecryptFailure.MALFORMED)
        }

        val pairing = vault.pairing(envelope.f)
            ?: return PushDecryptResult.Failure(PushDecryptFailure.UNKNOWN_MAC)
        if (envelope.k != pairing.kid) {
            return PushDecryptResult.Failure(PushDecryptFailure.NOT_AUTHENTIC)
        }

        val plaintext = try {
            AhEnvelope.open(key = pairing.m2p, scope = EnvelopeScope.Push, envelope = envelope)
        } catch (e: EnvelopeException) {
            return when (e.reason) {
                EnvelopeErrorReason.AUTH -> PushDecryptResult.Failure(PushDecryptFailure.NOT_AUTHENTIC)
                else -> PushDecryptResult.Failure(PushDecryptFailure.MALFORMED)
            }
        }

        val plain = try {
            AhJson.decodeFromString(PushPlain.serializer(), plaintext.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            return PushDecryptResult.Failure(PushDecryptFailure.MALFORMED)
        }

        if (plain.ts > nowMs + Wire.CLOCK_SKEW_MS || nowMs - plain.ts > Wire.PUSH_MAX_AGE_MS) {
            return PushDecryptResult.Failure(PushDecryptFailure.STALE)
        }

        return PushDecryptResult.Success(DecryptedPush(macId = pairing.macId, plain = plain))
    }
}
