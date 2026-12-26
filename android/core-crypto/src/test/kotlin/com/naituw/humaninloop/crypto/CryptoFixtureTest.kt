package com.naituw.humaninloop.crypto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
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

class CryptoFixtureTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadCryptoFixture(): JsonObject {
        val fixturesDir = System.getProperty("askhuman.fixtures.dir")
            ?: File("../ios/Fixtures").canonicalPath
        val file = File(fixturesDir, "wire-v1/crypto.json")
        assertTrue("Fixture missing at ${file.absolutePath}", file.exists())
        return json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
    }

    private fun hex(str: String): ByteArray =
        Bytes.fromHex(str) ?: error("Invalid hex in fixture: $str")

    private fun scopeOf(item: JsonObject): EnvelopeScope {
        return if (item["scope"]!!.jsonPrimitive.content == "push") {
            EnvelopeScope.Push
        } else {
            EnvelopeScope.Topic(item["topic"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun base32AndBase64UrlVectorsMatchFixture() {
        val fx = loadCryptoFixture()
        for (el in fx["base32"]!!.jsonArray) {
            val obj = el.jsonObject
            val raw = hex(obj["hex"]!!.jsonPrimitive.content)
            val expectedText = obj["text"]!!.jsonPrimitive.content
            assertEquals(expectedText, Bytes.base32Lower(raw))
            assertArrayEquals(raw, Bytes.base32LowerDecode(expectedText))
        }
        for (el in fx["base64url"]!!.jsonArray) {
            val obj = el.jsonObject
            val raw = hex(obj["hex"]!!.jsonPrimitive.content)
            val expectedText = obj["text"]!!.jsonPrimitive.content
            assertEquals(expectedText, Bytes.b64u(raw))
            assertArrayEquals(raw, Bytes.b64uDecode(expectedText))
        }

        // Strict base64url rejections.
        assertNull("padding must be rejected", Bytes.b64uDecode("AA=="))
        assertNull("standard alphabet must be rejected", Bytes.b64uDecode("A+/"))
        assertNull("single char cannot form a base64 group", Bytes.b64uDecode("A"))

        // Strict base32 and identifier rejections.
        val validId = "mfx2c3rhs6kq7tw4dnb5vypa2e"
        val idBytes = Bytes.idToBytes(validId)
        assertNotNull(idBytes)
        assertEquals(16, idBytes!!.size)
        assertEquals(validId, Bytes.base32Lower(idBytes))

        repeat(200) {
            val generated = Bytes.newId()
            assertTrue(Bytes.isValidId(generated))
            assertEquals(generated, Bytes.idToBytes(generated)?.let(Bytes::base32Lower))
        }

        // 26 valid chars whose last 2 unused bits are non-zero must fail idToBytes.
        val nonCanonical = "a".repeat(25) + "b"
        assertTrue(Bytes.isValidId(nonCanonical))
        assertNull(Bytes.idToBytes(nonCanonical))
        assertNull(Bytes.base32LowerDecode("a"))
        assertNull(Bytes.base32LowerDecode("ab"))
        assertArrayEquals(byteArrayOf(0), Bytes.base32LowerDecode("aa"))
        assertNull(Bytes.base32LowerDecode("a="))
        assertNull(Bytes.base32LowerDecode("A"))

        for (bad in listOf("", "a", validId.dropLast(1), validId + "a", validId.uppercase(), validId.dropLast(1) + "0", validId.dropLast(1) + "1", validId.dropLast(1) + "8")) {
            assertNull("Expected null for bad id '$bad'", Bytes.idToBytes(bad))
        }
    }

    @Test
    fun standardBase64AndSha256Helpers() {
        val sample = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10)
        val encoded = Bytes.b64Standard(sample)
        assertEquals("/9j/4AAQ", encoded)
        assertArrayEquals(sample, Bytes.b64StandardDecode(encoded))
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Bytes.sha256Hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            Bytes.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun x25519MatchesFixtureAndRejectsLowOrderKeys() {
        val fx = loadCryptoFixture()
        val x = fx["x25519"]!!.jsonObject
        val mac = AhCrypto.KeyPair.fromSecret(hex(x["macPrivate"]!!.jsonPrimitive.content))
        val phone = AhCrypto.KeyPair.fromSecret(hex(x["phonePrivate"]!!.jsonPrimitive.content))

        assertEquals(x["macPublic"]!!.jsonPrimitive.content, Bytes.hex(mac.publicKey))
        assertEquals(x["phonePublic"]!!.jsonPrimitive.content, Bytes.hex(phone.publicKey))
        assertEquals(x["shared"]!!.jsonPrimitive.content, Bytes.hex(mac.sharedSecret(phone.publicKey)!!))
        assertEquals(x["shared"]!!.jsonPrimitive.content, Bytes.hex(phone.sharedSecret(mac.publicKey)!!))

        // Low-order all-zero peer key produces all-zero secret and must be refused.
        val ephemeral = AhCrypto.KeyPair()
        assertNull(ephemeral.sharedSecret(ByteArray(32)))
        assertNull(ephemeral.sharedSecret(ByteArray(31)))
    }

    @Test
    fun ticketKeyPairKeysAndSasCodeMatchFixture() {
        val fx = loadCryptoFixture()
        val t = fx["ticket"]!!.jsonObject
        val ticketKey = AhCrypto.ticketKey(
            ticketSecret = hex(t["ticketSecret"]!!.jsonPrimitive.content),
            ticketId = t["ticketId"]!!.jsonPrimitive.content,
        )
        assertEquals(t["key"]!!.jsonPrimitive.content, Bytes.hex(ticketKey))

        val p = fx["pair"]!!.jsonObject
        val expectedKeys = p["keys"]!!.jsonObject
        val derived = AhCrypto.derivePairKeys(
            sharedSecret = hex(p["shared"]!!.jsonPrimitive.content),
            context = AhCrypto.PairContext(
                macId = p["macId"]!!.jsonPrimitive.content,
                phoneId = p["phoneId"]!!.jsonPrimitive.content,
                ticketId = p["ticketId"]!!.jsonPrimitive.content,
                ticketSecret = hex(p["ticketSecret"]!!.jsonPrimitive.content),
                macPublic = hex(p["macPublic"]!!.jsonPrimitive.content),
                phonePublic = hex(p["phonePublic"]!!.jsonPrimitive.content),
            ),
        )
        assertEquals(expectedKeys["m2p"]!!.jsonPrimitive.content, Bytes.hex(derived.m2p))
        assertEquals(expectedKeys["p2m"]!!.jsonPrimitive.content, Bytes.hex(derived.p2m))
        assertEquals(expectedKeys["sas"]!!.jsonPrimitive.content, Bytes.hex(derived.sas))
        assertEquals(p["sasCode"]!!.jsonPrimitive.content, AhCrypto.sasCode(derived.sas))
    }

    @Test
    fun aeadMatchesFixtureEnvelopesAndCompressedEnvelopes() {
        val fx = loadCryptoFixture()

        for (el in fx["envelopes"]!!.jsonArray) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val key = hex(item["key"]!!.jsonPrimitive.content)
            val nonce = hex(item["nonce"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val envObj = json.parseToJsonElement(item["envelope"]!!.jsonPrimitive.content).jsonObject
            val sender = envObj["f"]!!.jsonPrimitive.content
            val kid = envObj["k"]!!.jsonPrimitive.int
            val ct = Bytes.b64uDecode(envObj["c"]!!.jsonPrimitive.content)!!
            val aad = AhCrypto.buildAad(scope, sender, kid, compressed = false)

            val plain = AhCrypto.open(key, nonce, aad, ct)
            assertNotNull("Failed to open $name", plain)
            assertEquals(name, item["plaintext"]!!.jsonPrimitive.content, plain!!.toString(Charsets.UTF_8))

            val resealed = AhCrypto.seal(key, nonce, aad, plain)
            assertArrayEquals(name, ct, resealed)

            // Flipping any bit in AAD or ciphertext must fail authentication.
            assertNull(AhCrypto.open(key, nonce, aad + byteArrayOf(0x78), ct))
            val flipped = ct.copyOf()
            flipped[0] = (flipped[0].toInt() xor 0x01).toByte()
            assertNull(AhCrypto.open(key, nonce, aad, flipped))
        }

        for (el in fx["compressedEnvelopes"]!!.jsonArray) {
            val item = el.jsonObject
            val name = item["name"]!!.jsonPrimitive.content
            val key = hex(item["key"]!!.jsonPrimitive.content)
            val nonce = hex(item["nonce"]!!.jsonPrimitive.content)
            val scope = scopeOf(item)
            val envObj = json.parseToJsonElement(item["envelope"]!!.jsonPrimitive.content).jsonObject
            val sender = envObj["f"]!!.jsonPrimitive.content
            val kid = envObj["k"]!!.jsonPrimitive.int
            val ct = Bytes.b64uDecode(envObj["c"]!!.jsonPrimitive.content)!!
            val aad = AhCrypto.buildAad(scope, sender, kid, compressed = true)

            val compressedPlain = AhCrypto.open(key, nonce, aad, ct)
            assertNotNull("Failed to open compressed $name", compressedPlain)
            val inflated = RawDeflate.inflate(compressedPlain!!, RawDeflate.DEFAULT_MAX_PLAIN_BYTES)
            assertEquals(name, item["plaintext"]!!.jsonPrimitive.content, inflated.toString(Charsets.UTF_8))

            // Opening without the |z1 AAD marker must fail authentication.
            val unmarkedAad = AhCrypto.buildAad(scope, sender, kid, compressed = false)
            assertNull(AhCrypto.open(key, nonce, unmarkedAad, ct))
        }
    }

    @Test
    fun aeadMatchesFixtureBinaryAndCompressedBinaryEnvelopes() {
        val fx = loadCryptoFixture()

        fun verifyBinaryList(list: JsonArray, expectCompressed: Boolean) {
            for (el in list) {
                val item = el.jsonObject
                val name = item["name"]!!.jsonPrimitive.content
                val wire = hex(item["envelope"]!!.jsonPrimitive.content)
                assertEquals(name, 0xA1.toByte(), wire[0])
                val flags = wire[1].toInt() and 0xFF
                assertEquals(name, if (expectCompressed) 1 else 0, flags)
                val kid = ((wire[2].toInt() and 0xFF) shl 8) or (wire[3].toInt() and 0xFF)
                val sender = Bytes.base32Lower(wire.copyOfRange(4, 20))
                val nonce = wire.copyOfRange(20, 32)
                val ct = wire.copyOfRange(32, wire.size)
                assertEquals(name, item["kid"]!!.jsonPrimitive.int, kid)
                assertEquals(name, item["from"]!!.jsonPrimitive.content, sender)
                assertArrayEquals(name, hex(item["nonce"]!!.jsonPrimitive.content), nonce)

                val key = hex(item["key"]!!.jsonPrimitive.content)
                val aad = AhCrypto.buildAad(scopeOf(item), sender, kid, compressed = expectCompressed)
                val opened = AhCrypto.open(key, nonce, aad, ct)
                assertNotNull(name, opened)
                val plain = if (expectCompressed) RawDeflate.inflate(opened!!) else opened!!
                assertEquals(name, item["plaintext"]!!.jsonPrimitive.content, plain.toString(Charsets.UTF_8))
            }
        }

        verifyBinaryList(fx["binaryEnvelopes"]!!.jsonArray, expectCompressed = false)
        verifyBinaryList(fx["compressedBinaryEnvelopes"]!!.jsonArray, expectCompressed = true)
    }

    @Test
    fun rawDeflateGuardsDecompressionBombAndTruncatedStreams() {
        val text = "a stable title of one agent, ".repeat(100).toByteArray(Charsets.UTF_8)
        val packed = RawDeflate.compress(text)
        assertTrue(packed.size < text.size / 4)
        assertArrayEquals(text, RawDeflate.inflate(packed, limit = text.size))
        try {
            RawDeflate.inflate(packed, limit = text.size - 1)
            fail("Expected TOO_LARGE")
        } catch (e: RawDeflate.DeflateException) {
            assertEquals(RawDeflate.ErrorReason.TOO_LARGE, e.reason)
        }

        // Incompressible random noise (stored blocks) round-trips cleanly.
        val noise = Bytes.random(40_000)
        assertArrayEquals(noise, RawDeflate.inflate(RawDeflate.compress(noise), limit = noise.size))

        // 16 MiB zero bomb compressed into a few KiB must be refused at 512 KiB cap.
        val bomb = RawDeflate.compress(ByteArray(16 * 1024 * 1024))
        assertTrue(bomb.size < 32 * 1024)
        try {
            RawDeflate.inflate(bomb, limit = RawDeflate.DEFAULT_MAX_PLAIN_BYTES)
            fail("Expected TOO_LARGE for bomb")
        } catch (e: RawDeflate.DeflateException) {
            assertEquals(RawDeflate.ErrorReason.TOO_LARGE, e.reason)
        }

        // Truncated, corrupt, and empty streams must throw MALFORMED.
        for (bad in listOf(
            packed.copyOfRange(0, packed.size / 2),
            packed.copyOfRange(0, packed.size - 1),
            ByteArray(64) { 0xFF.toByte() },
            ByteArray(0),
        )) {
            try {
                RawDeflate.inflate(bad, limit = 1 shl 20)
                fail("Expected MALFORMED for invalid deflate stream")
            } catch (e: RawDeflate.DeflateException) {
                assertEquals(RawDeflate.ErrorReason.MALFORMED, e.reason)
            }
        }
    }

    @Test
    fun aadFormattingMatchesWireSpec() {
        assertEquals(
            "ah1|ah/u/d/p|mac|1",
            AhCrypto.buildAad(EnvelopeScope.Topic("ah/u/d/p"), "mac", 1).toString(Charsets.UTF_8),
        )
        assertEquals(
            "ah1|ah/u/d/p|mac|1|z1",
            AhCrypto.buildAad(EnvelopeScope.Topic("ah/u/d/p"), "mac", 1, compressed = true).toString(Charsets.UTF_8),
        )
        assertEquals(
            "ah1|push|mac|1",
            AhCrypto.buildAad(EnvelopeScope.Push, "mac", 1).toString(Charsets.UTF_8),
        )
        assertFalse(AhCrypto.KeyPair().publicKey.contentEquals(ByteArray(32)))
    }
}
