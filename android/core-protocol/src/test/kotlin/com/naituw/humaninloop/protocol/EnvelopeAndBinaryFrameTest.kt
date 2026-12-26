package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.crypto.RawDeflate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class EnvelopeAndBinaryFrameTest {
    private val macId = "mfx2c3rhs6kq7tw4dnb5vypa2e"
    private val topic = "ah/askhuman01/d/3qjxfkln6hdpmcvbtzaswe4r5y"
    private val key = ByteArray(32) { 7 }
    private val nonce = ByteArray(12) { (it + 1).toByte() }

    private fun loadCryptoFixture(): JsonObject {
        val fixturesDir = System.getProperty("askhuman.fixtures.dir")
            ?: File("../ios/Fixtures").canonicalPath
        val file = File(fixturesDir, "wire-v1/crypto.json")
        assertTrue("Missing fixture ${file.absolutePath}", file.exists())
        return AhJson.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    private fun hex(str: String): ByteArray = Bytes.fromHex(str) ?: error("Invalid hex: $str")

    private fun scopeOf(item: JsonObject): EnvelopeScope =
        if (item["scope"]!!.jsonPrimitive.content == "push") {
            EnvelopeScope.Push
        } else {
            EnvelopeScope.Topic(item["topic"]!!.jsonPrimitive.content)
        }

    @Test
    fun envelopesFromFixtureOpenAndReseal() {
        val fx = loadCryptoFixture()
        for (el in fx["envelopes"]!!.jsonArray) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val k = hex(item["key"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val env = AhEnvelope.parse(item["envelope"]!!.jsonPrimitive.content.toByteArray(Charsets.UTF_8))
            assertEquals(name, item["from"]!!.jsonPrimitive.content, env.f)
            assertEquals(name, item["kid"]!!.jsonPrimitive.int, env.k)

            val opened = AhEnvelope.open(k, scope, env)
            assertEquals(name, item["plaintext"]!!.jsonPrimitive.content, opened.toString(Charsets.UTF_8))

            val resealed = AhEnvelope.seal(
                key = k,
                scope = scope,
                sender = env.f,
                kid = env.k,
                nonce = hex(item["nonce"]!!.jsonPrimitive.content),
                plaintext = opened,
            )
            assertEquals(name, env, resealed)
        }
    }

    @Test
    fun compressedEnvelopesFromFixtureOpenAndEnforceAadAndPushRule() {
        val fx = loadCryptoFixture()
        val samples = fx["compressedEnvelopes"]!!.jsonArray
        assertTrue(samples.isNotEmpty())
        for (el in samples) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val k = hex(item["key"]!!.jsonPrimitive.content)
            val t = item["topic"]!!.jsonPrimitive.content
            val text = item["envelope"]!!.jsonPrimitive.content
            val env = AhEnvelope.parse(text.toByteArray(Charsets.UTF_8))
            assertEquals(name, 1, env.z)

            val opened = AhEnvelope.open(k, EnvelopeScope.Topic(t), env)
            val expectedPlain = item["plaintext"]!!.jsonPrimitive.content
            assertEquals(name, expectedPlain, opened.toString(Charsets.UTF_8))
            assertTrue(expectedPlain.contains("\u91cd\u6784\u6a21\u5757"))
            assertTrue(text.toByteArray(Charsets.UTF_8).size * 2 < expectedPlain.toByteArray(Charsets.UTF_8).size)

            val msg = Plain.open(k, EnvelopeScope.Topic(t), env)
            assertEquals(name, "agents.snapshot", msg.t)

            // Stripping z breaks AAD authentication.
            assertEnvelopeError(EnvelopeErrorReason.AUTH) {
                AhEnvelope.open(k, EnvelopeScope.Topic(t), env.copy(z = null))
            }
            // Wrong topic breaks AAD authentication.
            assertEnvelopeError(EnvelopeErrorReason.AUTH) {
                AhEnvelope.open(k, EnvelopeScope.Topic(t + "x"), env)
            }
            // Push envelopes are never compressed.
            assertEnvelopeError(EnvelopeErrorReason.MALFORMED) {
                AhEnvelope.open(k, EnvelopeScope.Push, env)
            }
        }
    }

    @Test
    fun binaryAndCompressedBinaryEnvelopesFromFixtureOpenAndReseal() {
        val fx = loadCryptoFixture()
        for (el in fx["binaryEnvelopes"]!!.jsonArray) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val k = hex(item["key"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val wire = hex(item["envelope"]!!.jsonPrimitive.content)

            val frame = AhEnvelope.parseFrame(wire)
            assertTrue(name, frame.binary && !frame.compressed)
            assertEquals(name, item["from"]!!.jsonPrimitive.content, frame.sender)
            assertEquals(name, item["kid"]!!.jsonPrimitive.int, frame.kid)
            assertArrayEquals(name, hex(item["nonce"]!!.jsonPrimitive.content), frame.nonce)

            val opened = AhEnvelope.openFrame(k, scope, frame)
            assertEquals(name, item["plaintext"]!!.jsonPrimitive.content, opened.toString(Charsets.UTF_8))

            val resealed = AhEnvelope.sealFrame(
                key = k,
                scope = scope,
                sender = frame.sender,
                kid = frame.kid,
                nonce = frame.nonce,
                plaintext = opened,
            )
            assertArrayEquals(name, wire, resealed.encodeBinary())

            // Same ciphertext opens identically as JSON envelope.
            val asJson = AhEnvelope.parseFrame(AhEnvelope.encode(frame.toEnvelope()))
            assertFalse(name, asJson.binary)
            assertArrayEquals(name, opened, AhEnvelope.openFrame(k, scope, asJson))
        }

        for (el in fx["compressedBinaryEnvelopes"]!!.jsonArray) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val k = hex(item["key"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val wire = hex(item["envelope"]!!.jsonPrimitive.content)

            val frame = AhEnvelope.parseFrame(wire)
            assertTrue(name, frame.binary && frame.compressed)
            val opened = AhEnvelope.openFrame(k, scope, frame)
            assertEquals(name, item["plaintext"]!!.jsonPrimitive.content, opened.toString(Charsets.UTF_8))
            assertEquals(name, "agents.snapshot", AhEnvelope.openMessage(k, scope, frame).messageType)

            // Clearing compression bit fails AAD.
            val cleared = wire.copyOf()
            cleared[1] = 0
            assertEnvelopeError(EnvelopeErrorReason.AUTH) {
                AhEnvelope.openFrame(k, scope, AhEnvelope.parseFrame(cleared))
            }
        }
    }

    @Test
    fun blobFramesFromFixtureOpenAndReseal() {
        val fx = loadCryptoFixture()
        val samples = fx["blobFrames"]!!.jsonArray
        assertTrue(samples.size >= 2)
        for (el in samples) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val k = hex(item["key"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val wire = hex(item["frame"]!!.jsonPrimitive.content)
            val frame = AhEnvelope.parseFrame(wire)
            assertTrue(name, frame.binary && !frame.compressed)

            val headBytes = item["head"]!!.jsonPrimitive.content.toByteArray(Charsets.UTF_8)
            val expectedHead = Plain.decodePlain(headBytes)
            val expectedBytes = hex(item["bytes"]!!.jsonPrimitive.content)

            val opened = AhEnvelope.openMessage(k, scope, frame)
            assertEquals(name, OpenedMessage.Blob(expectedHead, expectedBytes), opened)
            assertNull(name, expectedHead.b.jsonObject["data"])
            when (expectedHead.t) {
                AssetChunk.TYPE -> assertEquals(name, "", expectedHead.body(AssetChunk.serializer(), AssetChunk.TYPE).data)
                UploadChunk.TYPE -> assertEquals(name, "", expectedHead.body(UploadChunk.serializer(), UploadChunk.TYPE).data)
                else -> fail("Unexpected blob type ${expectedHead.t}")
            }

            // Verify raw plaintext layout and byte-for-byte reseal.
            val plaintext = AhEnvelope.openFrame(k, scope, frame)
            val resealed = AhEnvelope.sealFrame(
                key = k,
                scope = scope,
                sender = frame.sender,
                kid = frame.kid,
                nonce = frame.nonce,
                plaintext = plaintext,
            )
            assertArrayEquals(name, wire, resealed.encodeBinary())

            // Scope bindings still hold.
            assertEnvelopeError(EnvelopeErrorReason.AUTH) {
                AhEnvelope.openMessage(k, EnvelopeScope.Topic("ah/askhuman01/d/other"), frame)
            }
            assertEnvelopeError(EnvelopeErrorReason.AUTH) {
                AhEnvelope.openMessage(k, EnvelopeScope.Push, frame)
            }
        }
    }

    @Test
    fun malformedFramesFromFixtureAreAllRefused() {
        val fx = loadCryptoFixture()
        val cases = fx["malformedFrames"]!!.jsonArray
        assertTrue(cases.size >= 20)
        for (el in cases) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val k = hex(item["key"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val wire = hex(item["frame"]!!.jsonPrimitive.content)
            try {
                AhEnvelope.openMessage(k, scope, AhEnvelope.parseFrame(wire))
                fail("Expected malformed frame '$name' to fail")
            } catch (_: EnvelopeException) {
                // Expected.
            }
        }
    }

    @Test
    fun strictEnvelopeParsingRulesAndPushVersionDefault() {
        assertEnvelopeError(EnvelopeErrorReason.MALFORMED) { AhEnvelope.parse("{".toByteArray()) }
        assertEnvelopeError(EnvelopeErrorReason.VERSION) {
            AhEnvelope.parse("""{"v":2,"f":"a","k":1,"n":"x","c":"y"}""".toByteArray())
        }
        assertEnvelopeError(EnvelopeErrorReason.TOO_LARGE) {
            AhEnvelope.parse(ByteArray(Wire.MAX_ENVELOPE_BYTES + 1))
        }

        val plain = AhEnvelope.parse("""{"v":1,"f":"a","k":1,"n":"x","c":"y"}""".toByteArray())
        assertNull(plain.z)
        val marked = AhEnvelope.parse("""{"v":1,"f":"a","k":1,"n":"x","c":"y","z":1}""".toByteArray())
        assertEquals(1, marked.z)

        // Only the exact JSON integer 1 is accepted for z.
        for (bad in listOf("2", "0", "-1", "true", "false", "1.0", "1.5", "\"1\"", "null", "[1]", "{}")) {
            val text = """{"v":1,"f":"a","k":1,"n":"x","c":"y","z":$bad}"""
            assertEnvelopeError(EnvelopeErrorReason.MALFORMED, "z = $bad") {
                AhEnvelope.parse(text.toByteArray())
            }
        }

        // Relay push envelope omits "v" and defaults to 1, while still rejecting "z".
        val pushEnv = AhEnvelope.parsePush("""{"f":"a","k":1,"n":"x","c":"y"}""".toByteArray())
        assertEquals(1, pushEnv.v)
        assertEnvelopeError(EnvelopeErrorReason.MALFORMED) {
            AhEnvelope.parsePush("""{"f":"a","k":1,"n":"x","c":"y","z":1}""".toByteArray())
        }
    }

    @Test
    fun decompressionBombRejectedThroughEnvelopeOpen() {
        val bomb = RawDeflate.compress(ByteArray(16 * 1024 * 1024))
        val randKey = Bytes.random(32)
        val randNonce = Bytes.random(AhCrypto.NONCE_LENGTH)
        val aad = "ah1|ah/u/d/p|mac|1|z1".toByteArray(Charsets.UTF_8)
        val ct = AhCrypto.seal(randKey, randNonce, aad, bomb)
        val env = Envelope(f = "mac", k = 1, n = Bytes.b64u(randNonce), c = Bytes.b64u(ct), z = 1)
        assertEnvelopeError(EnvelopeErrorReason.TOO_LARGE) {
            AhEnvelope.open(randKey, EnvelopeScope.Topic("ah/u/d/p"), env)
        }
    }

    @Test
    fun binaryFallbackAndBlobRoundTrip() {
        val ping = Plain.of(Ping.serializer(), Ping(t = 1), nowMs = 1_792_900_000_000L, msgId = "AAAAAAAAAAAAAAAAAAAAAA")
        val binWire = ping.sealed(key, EnvelopeScope.Topic(topic), macId, Wire.KID_PAIR, WireFormat.BINARY)
        val jsonWire = ping.sealed(key, EnvelopeScope.Topic(topic), macId, Wire.KID_PAIR, WireFormat.JSON)
        assertEquals(AhEnvelope.BINARY_MAGIC, binWire[0])
        assertEquals('{'.code.toByte(), jsonWire[0])
        assertTrue(binWire.size * 4 < jsonWire.size * 3)
        assertEquals(OpenedMessage.Message(ping), AhEnvelope.openMessage(key, EnvelopeScope.Topic(topic), AhEnvelope.parseFrame(binWire)))
        assertEquals(OpenedMessage.Message(ping), AhEnvelope.openMessage(key, EnvelopeScope.Topic(topic), AhEnvelope.parseFrame(jsonWire)))

        // Push scope or non-canonical sender falls back to JSON even when BINARY is requested.
        val pushWire = ping.sealed(key, EnvelopeScope.Push, macId, Wire.KID_PAIR, WireFormat.BINARY)
        assertEquals('{'.code.toByte(), pushWire[0])
        val badSenderWire = ping.sealed(key, EnvelopeScope.Topic(topic), "short", Wire.KID_PAIR, WireFormat.BINARY)
        assertEquals('{'.code.toByte(), badSenderWire[0])

        // Blob round-trip with Plain.blobHeader omitting "data".
        val chunkHead = Plain.blobHeader(
            AssetChunk.serializer(),
            AssetChunk(assetId = "a1", index = 1, total = 3, size = 500_000),
            nowMs = 1_792_900_000_000L,
            msgId = "BBBBBBBBBBBBBBBBBBBBBB",
        )
        assertNull(chunkHead.b.jsonObject["data"])
        val rawChunk = ByteArray(1024) { (it * 7).toByte() }
        val sealedBlob = AhEnvelope.sealBlob(key, EnvelopeScope.Topic(topic), macId, Wire.KID_PAIR, chunkHead, rawChunk, nonce)
        assertNotNull(sealedBlob)
        assertEquals(
            OpenedMessage.Blob(chunkHead, rawChunk),
            AhEnvelope.openMessage(key, EnvelopeScope.Topic(topic), AhEnvelope.parseFrame(sealedBlob!!)),
        )
        // Push scope or oversized payload returns null from sealBlob.
        assertNull(AhEnvelope.sealBlob(key, EnvelopeScope.Push, macId, Wire.KID_PAIR, chunkHead, rawChunk, nonce))
        assertNull(AhEnvelope.sealBlob(key, EnvelopeScope.Topic(topic), macId, Wire.KID_PAIR, chunkHead, ByteArray(Wire.ASSET_CHUNK_BYTES + 1), nonce))
    }

    private fun assertEnvelopeError(expected: EnvelopeErrorReason, label: String = "", block: () -> Unit) {
        try {
            block()
            fail("Expected EnvelopeException($expected) ${if (label.isNotEmpty()) "for $label" else ""}")
        } catch (e: EnvelopeException) {
            assertEquals(label, expected, e.reason)
        }
    }
}
