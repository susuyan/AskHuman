package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.EnvelopeException
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.PairAccept
import com.naituw.humaninloop.protocol.PairCode
import com.naituw.humaninloop.protocol.PairDone
import com.naituw.humaninloop.protocol.PairPending
import com.naituw.humaninloop.protocol.PairReject
import com.naituw.humaninloop.protocol.PairRequest
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WireFormat
import com.naituw.humaninloop.transport.BrokerConfig

/**
 * Pure pairing protocol state machine (`ahpair1.` QR -> X25519 -> ticket key `kid=0` ->
 * SAS verification -> `pair.accept` -> `pair.done` sealed with `k_p2m` `kid=1`).
 * Mirrors `AHCore/PhoneEngine+Pairing.swift`.
 */
class PairingSession private constructor(
    val code: PairCode,
    val brokerConfig: BrokerConfig,
    val keyPair: AhCrypto.KeyPair,
    val ticketKey: ByteArray,
    val pairKeys: AhCrypto.PairKeys,
    val sas: String,
    val expiresAtMs: Long,
    val pairTopic: String,
    val phoneId: String,
) {
    var stage: PairingStage = PairingStage.Connecting
        private set
    var requestSent: Boolean = false
        private set

    fun markRequestUnsent() {
        requestSent = false
        if (stage == PairingStage.WaitingForMac) stage = PairingStage.Connecting
    }
    var accepted: PairAccept? = null
        private set

    val macId: String get() = code.m

    fun toPairingState(): PairingState = PairingState(
        stage = stage,
        macName = code.mn,
        sas = sas,
        expiresAtMs = expiresAtMs,
    )

    /**
     * Builds the `pair.request` payload sealed under `ticketKey` (`kid = 0`, JSON envelope).
     */
    fun buildPairRequest(deviceName: String, appVersion: String, nowMs: Long): ByteArray {
        requestSent = true
        stage = PairingStage.WaitingForMac
        val body = PairRequest(
            phoneId = phoneId,
            name = deviceName,
            ek = Bytes.b64u(keyPair.publicKey),
            appVer = appVersion,
            proto = Wire.PROTO,
            platform = "android",
        )
        val plain = Plain.of(PairRequest.serializer(), body, nowMs = nowMs)
        return plain.sealed(
            key = ticketKey,
            scope = EnvelopeScope.Topic(pairTopic),
            sender = phoneId,
            kid = Wire.KID_TICKET,
            format = WireFormat.JSON,
        )
    }

    sealed class InboundOutcome {
        data object Ignored : InboundOutcome()
        data object Pending : InboundOutcome()
        data class Rejected(val reason: String) : InboundOutcome()
        data class Accepted(val accept: PairAccept, val pairDonePayload: ByteArray, val uplinkTopic: String) : InboundOutcome()
    }

    /**
     * Processes one inbound message arriving on [pairTopic] (`pair.pending` or `pair.reject`,
     * sealed with [ticketKey] and `kid = 0`).
     *
     * Note: `pair.accept` does NOT arrive on [pairTopic]; the Mac gateway sends it on the phone's
     * downlink topic (`ah/{u}/d/{phoneId}`) sealed with `pairKeys.m2p` and `kid = 1`
     * (see [tryHandlePairAccept]).
     */
    fun handlePairTopic(wireBytes: ByteArray, nowMs: Long): InboundOutcome {
        if (stage == PairingStage.Finishing) return InboundOutcome.Ignored
        val frame = try {
            AhEnvelope.parseFrame(wireBytes)
        } catch (_: EnvelopeException) {
            return InboundOutcome.Ignored
        }
        // Ignore our own echoes or frames from other senders/key ids.
        if (frame.sender != macId || frame.kid != Wire.KID_TICKET) {
            return InboundOutcome.Ignored
        }
        val opened = try {
            AhEnvelope.openMessage(ticketKey, EnvelopeScope.Topic(pairTopic), frame)
        } catch (_: EnvelopeException) {
            return InboundOutcome.Ignored
        }
        val plain = (opened as? OpenedMessage.Message)?.plain ?: return InboundOutcome.Ignored
        if (kotlin.math.abs(plain.ts - nowMs) > Wire.CLOCK_SKEW_MS) {
            return InboundOutcome.Ignored
        }
        return when (plain.t) {
            PairPending.TYPE -> {
                val pending = try {
                    plain.body(PairPending.serializer(), PairPending.TYPE)
                } catch (_: EnvelopeException) {
                    return InboundOutcome.Ignored
                }
                if (pending.macId != macId) return InboundOutcome.Ignored
                if (stage == PairingStage.WaitingForMac) {
                    stage = PairingStage.MacConfirming
                }
                InboundOutcome.Pending
            }

            PairReject.TYPE -> {
                val reject = try {
                    plain.body(PairReject.serializer(), PairReject.TYPE)
                } catch (_: EnvelopeException) {
                    return InboundOutcome.Ignored
                }
                stage = PairingStage.Failed(PairingFailure.Rejected(reject.reason))
                InboundOutcome.Rejected(reject.reason)
            }

            else -> InboundOutcome.Ignored
        }
    }

    /**
     * Tries one inbound message arriving on the phone's downlink topic (`ah/{u}/d/{phoneId}`) as
     * `pair.accept`, sealed by the Mac gateway with `pairKeys.m2p` and `kid = 1`
     * (`src-tauri/src/ios/gateway/pairing.rs` and `AHCore/PhoneEngine+Pairing.swift`).
     */
    fun tryHandlePairAccept(
        downTopic: String,
        wireBytes: ByteArray,
        nowMs: Long,
        deviceName: String,
        pushHandle: String? = null,
        pushEnv: String? = null,
        pushExpiresAtSec: Long? = null,
    ): InboundOutcome.Accepted? {
        if (!requestSent || accepted != null) return null
        val frame = try {
            AhEnvelope.parseFrame(wireBytes)
        } catch (_: EnvelopeException) {
            return null
        }
        if (frame.sender != macId || frame.kid != Wire.KID_PAIR) {
            return null
        }
        val opened = try {
            AhEnvelope.openMessage(pairKeys.m2p, EnvelopeScope.Topic(downTopic), frame)
        } catch (_: EnvelopeException) {
            return null
        }
        val plain = (opened as? OpenedMessage.Message)?.plain ?: return null
        if (plain.t != PairAccept.TYPE || kotlin.math.abs(plain.ts - nowMs) > Wire.CLOCK_SKEW_MS) {
            return null
        }
        val accept = try {
            plain.body(PairAccept.serializer(), PairAccept.TYPE)
        } catch (_: EnvelopeException) {
            return null
        }
        if (accept.macId != macId) return null
        accepted = accept
        stage = PairingStage.Finishing
        val uplinkTopic = Wire.topicUp(code.u, macId)
        val done = PairDone(
            name = deviceName,
            handle = pushHandle,
            env = pushEnv,
            expiresAt = pushExpiresAtSec,
        )
        val doneBytes = sealPairDone(done, nowMs, uplinkTopic, phoneId, pairKeys.p2m)
        return InboundOutcome.Accepted(accept = accept, pairDonePayload = doneBytes, uplinkTopic = uplinkTopic)
    }

    fun markDone() {
        check(stage == PairingStage.Finishing)
        stage = PairingStage.Done(macId)
    }

    fun markFailed(failure: PairingFailure) {
        stage = PairingStage.Failed(failure)
    }

    companion object {
        internal fun sealPairDone(done: PairDone, nowMs: Long, topic: String, phoneId: String, key: ByteArray): ByteArray =
            Plain.of(PairDone.serializer(), done, nowMs = nowMs).sealed(
                key = key,
                scope = EnvelopeScope.Topic(topic),
                sender = phoneId,
                kid = Wire.KID_PAIR,
                format = WireFormat.JSON,
            )

        sealed class StartResult {
            data class Ready(val session: PairingSession) : StartResult()
            data class Failed(val failure: PairingFailure, val macName: String) : StartResult()
        }

        /**
         * Validates [rawCode], enforces single-broker account consistency when Macs are already paired,
         * and derives ephemeral X25519 ticket/pair/SAS keys.
         */
        fun start(
            rawCode: String,
            phoneId: String,
            nowMs: Long,
            existingBroker: BrokerConfig?,
            hasExistingMacs: Boolean,
            allowPlainLoopback: Boolean = false,
            ephemeralKeyPair: AhCrypto.KeyPair = AhCrypto.KeyPair(),
        ): StartResult {
            val code = PairCode.decode(rawCode)
                ?: return StartResult.Failed(PairingFailure.InvalidCode, "")
            if (code.v != Wire.PROTO ||
                !Bytes.isValidId(code.m) ||
                !Bytes.isValidId(code.t) ||
                !Wire.isValidBrokerUser(code.u)
            ) {
                return StartResult.Failed(PairingFailure.InvalidCode, "")
            }
            if (code.isDirect) {
                if (code.u != Wire.DIRECT_USER || code.dp !in 1..65535) {
                    return StartResult.Failed(PairingFailure.InvalidCode, code.mn)
                }
            } else if (code.h.isEmpty()) {
                return StartResult.Failed(PairingFailure.InvalidCode, "")
            }
            val secret = Bytes.b64uDecode(code.ts)
                ?.takeIf { it.size == AhCrypto.KEY_LENGTH }
                ?: return StartResult.Failed(PairingFailure.InvalidCode, "")
            val macPublic = Bytes.b64uDecode(code.ek)
                ?.takeIf { it.size == AhCrypto.KEY_LENGTH }
                ?: return StartResult.Failed(PairingFailure.InvalidCode, "")

            val expiresAtMs = code.x * 1_000L
            if (expiresAtMs <= nowMs) {
                return StartResult.Failed(PairingFailure.Expired, code.mn)
            }

            val incoming = BrokerConfig(
                host = code.h,
                port = code.p,
                wsPort = code.w,
                username = code.u,
                password = code.pw,
                lastTransport = existingBroker?.takeIf { sameAccount(it, code) }?.lastTransport,
                allowPlainLoopback = allowPlainLoopback,
            )
            if (!code.isDirect && existingBroker != null && hasExistingMacs && !sameAccount(existingBroker, code)) {
                return StartResult.Failed(PairingFailure.DifferentBroker, code.mn)
            }

            val shared = ephemeralKeyPair.sharedSecret(macPublic)
                ?: return StartResult.Failed(PairingFailure.InvalidCode, code.mn)
            val ticketKey = AhCrypto.ticketKey(ticketSecret = secret, ticketId = code.t)
            val pairKeys = AhCrypto.derivePairKeys(
                sharedSecret = shared,
                context = AhCrypto.PairContext(
                    macId = code.m,
                    phoneId = phoneId,
                    ticketId = code.t,
                    ticketSecret = secret,
                    macPublic = macPublic,
                    phonePublic = ephemeralKeyPair.publicKey,
                ),
            )
            val sas = AhCrypto.sasCode(pairKeys.sas)
            val pairTopic = Wire.topicPair(code.u, code.t)
            return StartResult.Ready(
                PairingSession(
                    code = code,
                    brokerConfig = incoming,
                    keyPair = ephemeralKeyPair,
                    ticketKey = ticketKey,
                    pairKeys = pairKeys,
                    sas = sas,
                    expiresAtMs = expiresAtMs,
                    pairTopic = pairTopic,
                    phoneId = phoneId,
                ),
            )
        }

        /**
         * Matches iOS `BrokerSettings.sameAccount` (`host` case-insensitive + `username`).
         * Port changes on the same account are allowed; [PhoneEngine] handles reconnecting when
         * `port`, `wsPort`, or `password` differs from the active socket.
         */
        fun sameAccount(a: BrokerConfig, b: PairCode): Boolean =
            a.host.equals(b.h, ignoreCase = true) &&
                a.username == b.u

        fun sameAccount(a: BrokerConfig, b: BrokerConfig): Boolean =
            a.host.equals(b.host, ignoreCase = true) &&
                a.username == b.username
    }
}
