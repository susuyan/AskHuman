package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.crypto.RawDeflate
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.PushPlain
import com.naituw.humaninloop.protocol.Wire
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PushDecryptorTest {
    private val macId = Bytes.newId()
    private val key = ByteArray(32) { 7 }
    private val baseNowMs = 1_700_000_000_000L

    private fun makeVault(): Vault {
        val vault = Vault(InMemorySecretStore())
        vault.savePairing(
            PairingRecord(
                macId = macId,
                macName = "Home",
                phoneId = Bytes.newId(),
                kid = 1,
                m2p = key,
                p2m = ByteArray(32) { 9 },
                pairedAtMs = 0L,
                caps = Caps(newTask = false, interject = false, watch = false),
            ),
        )
        return vault
    }

    private fun plain(kind: String = "ask", ts: Long = baseNowMs) = PushPlain(
        k = kind,
        rid = "req-1",
        mac = "Home",
        agent = "Claude Code",
        project = "relay",
        session = "Auth flow",
        text = "Pick a database",
        ts = ts,
    )

    private fun ahJson(
        sealedWith: ByteArray = key,
        scope: EnvelopeScope = EnvelopeScope.Push,
        sender: String = macId,
        kid: Int = 1,
        body: PushPlain = plain(),
        withVersion: Boolean = false,
        extraFields: Map<String, JsonPrimitive> = emptyMap(),
    ): String {
        val plaintext = AhJson.encodeToString(PushPlain.serializer(), body).toByteArray(Charsets.UTF_8)
        val env = AhEnvelope.seal(
            key = sealedWith,
            scope = scope,
            sender = sender,
            kid = kid,
            plaintext = plaintext,
        )
        val obj = buildJsonObject {
            if (withVersion) put("v", env.v)
            put("f", env.f)
            put("k", env.k)
            put("n", env.n)
            put("c", env.c)
            for ((k, v) in extraFields) put(k, v)
        }
        return obj.toString()
    }

    @Test
    fun decryptsPushFromPairedMacAndBuildsHeaderLines() {
        val vault = makeVault()
        val payload = """{"aps":{"alert":{"loc-key":"PUSH_ASK"}},"ah":${ahJson()}}"""
        val result = PushDecryptor.decryptNotificationJson(payload, vault, nowMs = baseNowMs)
        val success = result as PushDecryptResult.Success
        assertEquals(macId, success.push.macId)
        assertEquals(plain(), success.push.plain)
        assertEquals(DecryptedPush.Kind.Ask, success.push.kind)
        assertEquals("Auth flow", success.push.headerLines.title)
        assertEquals("Claude Code · relay · Home", success.push.headerLines.subtitle)
    }

    @Test
    fun decryptDataMapWorksForFcmDataMessagesAndAcceptsExplicitVersion() {
        val vault = makeVault()
        val data = mapOf("ah" to ahJson(body = plain(kind = "note"), withVersion = true))
        val success = PushDecryptor.decryptDataMap(data, vault, nowMs = baseNowMs) as PushDecryptResult.Success
        assertEquals(DecryptedPush.Kind.Note, success.push.kind)
        assertEquals("req-1", success.push.plain.rid)
    }

    @Test
    fun staleAndFuturePushesAreRejected() {
        val vault = makeVault()
        val expired = ahJson(body = plain(ts = baseNowMs - Wire.PUSH_MAX_AGE_MS - 1_000L))
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.STALE),
            PushDecryptor.decryptAhJson(expired.toByteArray(), vault, nowMs = baseNowMs),
        )
        val future = ahJson(body = plain(ts = baseNowMs + Wire.CLOCK_SKEW_MS + 1_000L))
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.STALE),
            PushDecryptor.decryptAhJson(future.toByteArray(), vault, nowMs = baseNowMs),
        )
    }

    @Test
    fun mismatchedKeyIdUnknownMacWrongKeyAndTopicScopeAreRejected() {
        val vault = makeVault()
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.NOT_AUTHENTIC),
            PushDecryptor.decryptAhJson(ahJson(kid = 2).toByteArray(), vault, nowMs = baseNowMs),
        )
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.UNKNOWN_MAC),
            PushDecryptor.decryptAhJson(ahJson(sender = Bytes.newId()).toByteArray(), vault, nowMs = baseNowMs),
        )
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.NOT_AUTHENTIC),
            PushDecryptor.decryptAhJson(ahJson(sealedWith = ByteArray(32) { 1 }).toByteArray(), vault, nowMs = baseNowMs),
        )
        // A message sealed for a topic must never authenticate in push scope.
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.NOT_AUTHENTIC),
            PushDecryptor.decryptAhJson(
                ahJson(scope = EnvelopeScope.Topic("ah/u/d/p")).toByteArray(),
                vault,
                nowMs = baseNowMs,
            ),
        )
    }

    @Test
    fun compressedUnsupportedVersionAndMalformedPushesAreRejected() {
        val vault = makeVault()
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.NO_PAYLOAD),
            PushDecryptor.decryptNotificationJson("""{"aps":{"alert":"hi"}}""", vault, nowMs = baseNowMs),
        )
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.MALFORMED),
            PushDecryptor.decryptAhJson(
                ahJson(extraFields = mapOf("v" to JsonPrimitive(2))).toByteArray(),
                vault,
                nowMs = baseNowMs,
            ),
        )

        // Even validly compressed + authenticated push must be refused (`z` forbidden on push).
        val bodyBytes = AhJson.encodeToString(PushPlain.serializer(), plain()).toByteArray(Charsets.UTF_8)
        val nonce = Bytes.random(AhCrypto.NONCE_LENGTH)
        val aad = "ah1|push|$macId|1|z1".toByteArray(Charsets.UTF_8)
        val ct = AhCrypto.seal(key, nonce, aad, RawDeflate.compress(bodyBytes))
        val compressedAh = JsonObject(
            mapOf(
                "f" to JsonPrimitive(macId),
                "k" to JsonPrimitive(1),
                "n" to JsonPrimitive(Bytes.b64u(nonce)),
                "c" to JsonPrimitive(Bytes.b64u(ct)),
                "z" to JsonPrimitive(1),
            ),
        ).toString()
        assertTrue(
            PushDecryptor.decryptAhJson(compressedAh.toByteArray(), vault, nowMs = baseNowMs) is PushDecryptResult.Failure,
        )

        // Validly sealed non-PushPlain JSON fails as malformed.
        val notPushEnv = AhEnvelope.seal(key, EnvelopeScope.Push, macId, 1, plaintext = """{"hello":1}""".toByteArray())
        val notPushJson = AhJson.encodeToString(com.naituw.humaninloop.protocol.Envelope.serializer(), notPushEnv)
        assertEquals(
            PushDecryptResult.Failure(PushDecryptFailure.MALFORMED),
            PushDecryptor.decryptAhJson(notPushJson.toByteArray(), vault, nowMs = baseNowMs),
        )
    }

    @Test
    fun pushKindsMapIncludingFutureUnknownKind() {
        assertEquals(DecryptedPush.Kind.Confirm, DecryptedPush.Kind.fromWire("confirm"))
        assertEquals(DecryptedPush.Kind.FollowDone, DecryptedPush.Kind.fromWire("follow.done"))
        assertEquals(DecryptedPush.Kind.FollowWaiting, DecryptedPush.Kind.fromWire("follow.waiting"))
        assertEquals(DecryptedPush.Kind.FollowFailed, DecryptedPush.Kind.fromWire("follow.failed"))
        assertEquals(DecryptedPush.Kind.FollowIncomplete, DecryptedPush.Kind.fromWire("follow.incomplete"))
        assertEquals(DecryptedPush.Kind.Resolved, DecryptedPush.Kind.fromWire("resolved"))
        assertEquals(DecryptedPush.Kind.Other("from-future"), DecryptedPush.Kind.fromWire("from-future"))
    }
}
