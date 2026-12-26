@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.crypto.RawDeflate
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.ByteArrayOutputStream

enum class EnvelopeErrorReason {
    TOO_LARGE,
    MALFORMED,
    VERSION,
    AUTH,
}

class EnvelopeException(
    val reason: EnvelopeErrorReason,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

enum class WireFormat {
    JSON,
    BINARY,
}

/**
 * UTF-8 JSON envelope of wire protocol v1:
 * `{"v":1,"f":"<sender>","k":<kid>,"n":"<b64u 12B>","c":"<b64u ct||tag>"[,"z":1]}`.
 */
@Serializable
data class Envelope(
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val v: Int = Wire.PROTO,
    val f: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val k: Int,
    val n: String,
    val c: String,
    val z: Int? = null,
)

/**
 * Decoded envelope fields independent of whether the wire frame was JSON or `0xA1` binary.
 */
data class EnvelopeFrame(
    val sender: String,
    val kid: Int,
    val nonce: ByteArray,
    val ciphertext: ByteArray,
    val compressed: Boolean = false,
    val binary: Boolean = false,
) {
    fun toEnvelope(): Envelope = Envelope(
        v = Wire.PROTO,
        f = sender,
        k = kid,
        n = Bytes.b64u(nonce),
        c = Bytes.b64u(ciphertext),
        z = if (compressed) 1 else null,
    )

    /**
     * Encodes this frame in the `0xA1` binary envelope layout, or returns `null` if [sender] is not a
     * canonical 16-byte base32 id, [kid] does not fit in an unsigned 16-bit integer, or [nonce] is not 12 bytes.
     */
    fun encodeBinary(): ByteArray? {
        val senderBytes = Bytes.idToBytes(sender) ?: return null
        if (kid < 0 || kid > 0xFFFF || nonce.size != AhCrypto.NONCE_LENGTH) return null
        val out = ByteArray(AhEnvelope.BINARY_HEADER_LENGTH + ciphertext.size)
        out[0] = AhEnvelope.BINARY_MAGIC
        out[1] = if (compressed) AhEnvelope.BINARY_COMPRESSED_FLAG.toByte() else 0
        out[2] = ((kid ushr 8) and 0xFF).toByte()
        out[3] = (kid and 0xFF).toByte()
        System.arraycopy(senderBytes, 0, out, 4, 16)
        System.arraycopy(nonce, 0, out, 20, AhCrypto.NONCE_LENGTH)
        System.arraycopy(ciphertext, 0, out, AhEnvelope.BINARY_HEADER_LENGTH, ciphertext.size)
        return out
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EnvelopeFrame) return false
        return sender == other.sender &&
            kid == other.kid &&
            nonce.contentEquals(other.nonce) &&
            ciphertext.contentEquals(other.ciphertext) &&
            compressed == other.compressed &&
            binary == other.binary
    }

    override fun hashCode(): Int {
        var result = sender.hashCode()
        result = 31 * result + kid
        result = 31 * result + nonce.contentHashCode()
        result = 31 * result + ciphertext.contentHashCode()
        result = 31 * result + compressed.hashCode()
        result = 31 * result + binary.hashCode()
        return result
    }

    companion object {
        fun fromEnvelope(envelope: Envelope): EnvelopeFrame {
            val compressed = when (envelope.z) {
                null -> false
                1 -> true
                else -> throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid compression marker z=${envelope.z}")
            }
            val nonce = Bytes.b64uDecode(envelope.n)
                ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid base64url nonce")
            if (nonce.size != AhCrypto.NONCE_LENGTH) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Nonce must be ${AhCrypto.NONCE_LENGTH} bytes")
            }
            val ciphertext = Bytes.b64uDecode(envelope.c)
                ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid base64url ciphertext")
            return EnvelopeFrame(
                sender = envelope.f,
                kid = envelope.k,
                nonce = nonce,
                ciphertext = ciphertext,
                compressed = compressed,
                binary = false,
            )
        }
    }
}

/**
 * Decrypted application message (`{"i":<msgId>,"t":<type>,"ts":<unix ms>,"b":<body>}`).
 */
@Serializable
data class Plain(
    val i: String = Bytes.newMsgId(),
    val t: String,
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val ts: Long,
    val b: JsonElement,
) {
    /**
     * Decodes [b] as [M], verifying that [t] matches [expectedType].
     */
    fun <M : WireMessage> body(serializer: KSerializer<M>, expectedType: String): M {
        if (t != expectedType) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Expected message type '$expectedType', got '$t'")
        }
        return try {
            AhJson.decodeFromJsonElement(serializer, b)
        } catch (e: Exception) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Failed to decode body for '$t'", e)
        }
    }

    /**
     * Encrypts and encodes this message into wire bytes (JSON or `0xA1` binary when eligible).
     */
    fun sealed(
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        kid: Int,
        format: WireFormat = WireFormat.JSON,
    ): ByteArray {
        val plaintext = AhJson.encodeToString(serializer(), this).toByteArray(Charsets.UTF_8)
        val frame = AhEnvelope.sealFrame(
            key = key,
            scope = scope,
            sender = sender,
            kid = kid,
            nonce = Bytes.random(AhCrypto.NONCE_LENGTH),
            plaintext = plaintext,
        )
        return AhEnvelope.encode(frame, scope, format)
    }

    companion object {
        fun <M : WireMessage> of(
            serializer: KSerializer<M>,
            body: M,
            nowMs: Long,
            msgId: String = Bytes.newMsgId(),
        ): Plain = Plain(
            i = msgId,
            t = body.wireType,
            ts = nowMs,
            b = AhJson.encodeToJsonElement(serializer, body),
        )

        /**
         * Builds the header `Plain` for a `0x01` blob frame by removing the `"data"` field from [body].
         */
        fun <M : WireMessage> blobHeader(
            serializer: KSerializer<M>,
            body: M,
            nowMs: Long,
            msgId: String = Bytes.newMsgId(),
        ): Plain {
            val tree = AhJson.encodeToJsonElement(serializer, body)
            val stripped = if (tree is JsonObject) {
                JsonObject(tree.filterKeys { it != "data" })
            } else {
                tree
            }
            return Plain(i = msgId, t = body.wireType, ts = nowMs, b = stripped)
        }

        fun open(key: ByteArray, scope: EnvelopeScope, envelope: Envelope): Plain {
            val plaintext = AhEnvelope.open(key, scope, envelope)
            return decodePlain(plaintext)
        }

        internal fun decodePlain(bytes: ByteArray): Plain {
            val text = bytes.toString(Charsets.UTF_8)
            val obj = try {
                AhJson.parseToJsonElement(text) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Plaintext is not a JSON object")
            if ("i" !in obj || "t" !in obj || "ts" !in obj || "b" !in obj) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Plaintext missing required envelope keys")
            }
            return try {
                AhJson.decodeFromJsonElement(serializer(), obj)
            } catch (e: Exception) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid Plain message", e)
            }
        }
    }
}

/**
 * Opened payload inside an envelope: either a standard JSON [Plain] message or a `0x01` blob frame.
 */
sealed class OpenedMessage {
    data class Message(val plain: Plain) : OpenedMessage()

    data class Blob(val head: Plain, val bytes: ByteArray) : OpenedMessage() {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Blob) return false
            return head == other.head && bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int = 31 * head.hashCode() + bytes.contentHashCode()
    }

    val messageType: String?
        get() = (this as? Message)?.plain?.t
}

/**
 * Wire protocol v1 JSON envelope, `0xA1` binary envelope, raw DEFLATE inflation, and `0x01` blob framing.
 * Mirrors `AHProtocol/Envelope.swift` and `src-tauri/src/ios/envelope.rs`.
 */
object AhEnvelope {
    const val BINARY_MAGIC: Byte = 0xA1.toByte()
    const val BLOB_MARKER: Byte = 0x01
    const val BINARY_COMPRESSED_FLAG: Int = 0b0000_0001
    const val BINARY_HEADER_LENGTH: Int = 1 + 1 + 2 + 16 + AhCrypto.NONCE_LENGTH
    const val BINARY_MIN_LENGTH: Int = BINARY_HEADER_LENGTH + AhCrypto.TAG_LENGTH

    fun aad(scope: EnvelopeScope, sender: String, kid: Int, compressed: Boolean = false): ByteArray =
        AhCrypto.buildAad(scope, sender, kid, compressed)

    /**
     * Parses and validates a JSON envelope. Requires `v == 1` and accepts `"z"` strictly as the JSON integer `1`.
     */
    fun parse(bytes: ByteArray): Envelope = parseJsonObject(bytes, allowMissingVersion = false)

    /**
     * Parses a relay push envelope where `"v"` may be omitted (defaulting to `1`). Rejects any `"z"` marker.
     */
    fun parsePush(bytes: ByteArray): Envelope {
        val env = parseJsonObject(bytes, allowMissingVersion = true)
        if (env.z != null) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Push envelopes cannot be compressed")
        }
        return env
    }

    private fun parseJsonObject(bytes: ByteArray, allowMissingVersion: Boolean): Envelope {
        if (bytes.size > Wire.MAX_ENVELOPE_BYTES) {
            throw EnvelopeException(EnvelopeErrorReason.TOO_LARGE, "Envelope exceeds ${Wire.MAX_ENVELOPE_BYTES} bytes")
        }
        val element = try {
            AhJson.parseToJsonElement(bytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Envelope is not valid JSON", e)
        }
        val obj = element as? JsonObject
            ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Envelope root must be a JSON object")

        val zValue: Int? = if ("z" in obj) {
            val zElem = obj["z"]
            if (zElem is JsonPrimitive && !zElem.isString && zElem.content == "1") {
                1
            } else {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid compression marker z=$zElem")
            }
        } else {
            null
        }

        val vElem = obj["v"]
        val vValue: Int = if (vElem == null) {
            if (allowMissingVersion) Wire.PROTO else throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Missing envelope version")
        } else {
            val parsedV = (vElem as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
                ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid envelope version")
            if (parsedV != Wire.PROTO) {
                throw EnvelopeException(EnvelopeErrorReason.VERSION, "Unsupported envelope version $parsedV")
            }
            parsedV
        }

        val f = (obj["f"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Missing or invalid sender 'f'")
        val k = (obj["k"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Missing or invalid key id 'k'")
        val n = (obj["n"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Missing or invalid nonce 'n'")
        val c = (obj["c"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Missing or invalid ciphertext 'c'")

        return Envelope(v = vValue, f = f, k = k, n = n, c = c, z = zValue)
    }

    fun encode(env: Envelope): ByteArray =
        AhJson.encodeToString(Envelope.serializer(), env).toByteArray(Charsets.UTF_8)

    fun encode(frame: EnvelopeFrame, scope: EnvelopeScope, format: WireFormat): ByteArray {
        if (format == WireFormat.BINARY && scope != EnvelopeScope.Push) {
            val binary = frame.encodeBinary()
            if (binary != null) return binary
        }
        return encode(frame.toEnvelope())
    }

    /**
     * Parses either a `0xA1` binary envelope or a JSON envelope based on the first byte.
     */
    fun parseFrame(bytes: ByteArray): EnvelopeFrame {
        if (bytes.isNotEmpty() && bytes[0] == BINARY_MAGIC) {
            return parseBinary(bytes)
        }
        return EnvelopeFrame.fromEnvelope(parse(bytes))
    }

    private fun parseBinary(bytes: ByteArray): EnvelopeFrame {
        if (bytes.size > Wire.MAX_ENVELOPE_BYTES) {
            throw EnvelopeException(EnvelopeErrorReason.TOO_LARGE, "Binary envelope exceeds ${Wire.MAX_ENVELOPE_BYTES} bytes")
        }
        if (bytes.size < BINARY_MIN_LENGTH) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Binary envelope shorter than $BINARY_MIN_LENGTH bytes")
        }
        val flags = bytes[1].toInt() and 0xFF
        if ((flags and BINARY_COMPRESSED_FLAG.inv()) != 0) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Binary envelope has reserved flags set: $flags")
        }
        val kid = ((bytes[2].toInt() and 0xFF) shl 8) or (bytes[3].toInt() and 0xFF)
        val sender = Bytes.base32Lower(bytes.copyOfRange(4, 20))
        val nonce = bytes.copyOfRange(20, BINARY_HEADER_LENGTH)
        val ciphertext = bytes.copyOfRange(BINARY_HEADER_LENGTH, bytes.size)
        return EnvelopeFrame(
            sender = sender,
            kid = kid,
            nonce = nonce,
            ciphertext = ciphertext,
            compressed = (flags and BINARY_COMPRESSED_FLAG) != 0,
            binary = true,
        )
    }

    fun seal(
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        kid: Int,
        nonce: ByteArray = Bytes.random(AhCrypto.NONCE_LENGTH),
        plaintext: ByteArray,
    ): Envelope = sealFrame(key, scope, sender, kid, nonce, plaintext).toEnvelope()

    fun sealFrame(
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        kid: Int,
        nonce: ByteArray = Bytes.random(AhCrypto.NONCE_LENGTH),
        plaintext: ByteArray,
        compressed: Boolean = false,
    ): EnvelopeFrame {
        val ct = AhCrypto.seal(
            key = key,
            nonce = nonce,
            aad = aad(scope, sender, kid, compressed),
            plaintext = plaintext,
        )
        return EnvelopeFrame(
            sender = sender,
            kid = kid,
            nonce = nonce,
            ciphertext = ct,
            compressed = compressed,
            binary = false,
        )
    }

    fun open(key: ByteArray, scope: EnvelopeScope, envelope: Envelope): ByteArray =
        openFrame(key, scope, EnvelopeFrame.fromEnvelope(envelope))

    fun openFrame(key: ByteArray, scope: EnvelopeScope, frame: EnvelopeFrame): ByteArray {
        if (frame.compressed && scope == EnvelopeScope.Push) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Compressed push envelopes are forbidden")
        }
        val decrypted = AhCrypto.open(
            key = key,
            nonce = frame.nonce,
            aad = aad(scope, frame.sender, frame.kid, frame.compressed),
            ciphertext = frame.ciphertext,
        ) ?: throw EnvelopeException(EnvelopeErrorReason.AUTH, "AEAD authentication failed")
        if (!frame.compressed) return decrypted
        return try {
            RawDeflate.inflate(decrypted, Wire.MAX_PLAIN_BYTES)
        } catch (e: RawDeflate.DeflateException) {
            val reason = when (e.reason) {
                RawDeflate.ErrorReason.TOO_LARGE -> EnvelopeErrorReason.TOO_LARGE
                RawDeflate.ErrorReason.MALFORMED -> EnvelopeErrorReason.MALFORMED
            }
            throw EnvelopeException(reason, e.message ?: "Deflate failed", e)
        }
    }

    /**
     * Decrypts [frame] and parses either a `0x01` blob frame or a JSON [Plain] message.
     */
    fun openMessage(key: ByteArray, scope: EnvelopeScope, frame: EnvelopeFrame): OpenedMessage {
        val plaintext = openFrame(key, scope, frame)
        if (plaintext.isNotEmpty() && plaintext[0] == BLOB_MARKER) {
            if (frame.compressed || scope == EnvelopeScope.Push) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Blob frames cannot be compressed or pushed")
            }
            val (head, bytes) = decodeBlob(plaintext)
            return OpenedMessage.Blob(head, bytes)
        }
        return OpenedMessage.Message(Plain.decodePlain(plaintext))
    }

    /**
     * Encodes the plaintext of a `0x01` blob frame: `0x01 | headerLen(u32 BE) | headerJson | rawBytes`.
     */
    fun encodeBlob(head: Plain, bytes: ByteArray): ByteArray {
        val header = AhJson.encodeToString(Plain.serializer(), head).toByteArray(Charsets.UTF_8)
        if (header.size > Wire.BLOB_HEADER_MAX_BYTES || bytes.size > Wire.ASSET_CHUNK_BYTES) {
            throw EnvelopeException(EnvelopeErrorReason.TOO_LARGE, "Blob header or payload exceeds wire limit")
        }
        val out = ByteArrayOutputStream(1 + 4 + header.size + bytes.size)
        out.write(BLOB_MARKER.toInt())
        val len = header.size
        out.write((len ushr 24) and 0xFF)
        out.write((len ushr 16) and 0xFF)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
        out.write(header)
        out.write(bytes)
        return out.toByteArray()
    }

    /**
     * Decodes a `0x01` blob frame plaintext into its header [Plain] and raw chunk bytes.
     */
    fun decodeBlob(plaintext: ByteArray): Pair<Plain, ByteArray> {
        if (plaintext.size < 5 || plaintext[0] != BLOB_MARKER || plaintext.size > Wire.MAX_PLAIN_BYTES) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid blob frame marker or size")
        }
        val headerLenLong = ((plaintext[1].toLong() and 0xFFL) shl 24) or
            ((plaintext[2].toLong() and 0xFFL) shl 16) or
            ((plaintext[3].toLong() and 0xFFL) shl 8) or
            (plaintext[4].toLong() and 0xFFL)
        if (headerLenLong > Wire.BLOB_HEADER_MAX_BYTES.toLong() || 5L + headerLenLong > plaintext.size.toLong()) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Blob header length out of bounds: $headerLenLong")
        }
        val headerLen = headerLenLong.toInt()
        val head = Plain.decodePlain(plaintext.copyOfRange(5, 5 + headerLen))
        val payload = plaintext.copyOfRange(5 + headerLen, plaintext.size)
        if (payload.size > Wire.ASSET_CHUNK_BYTES) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Blob payload exceeds ${Wire.ASSET_CHUNK_BYTES} bytes")
        }
        return head to payload
    }

    /**
     * Seals a `0x01` blob frame inside an uncompressed `0xA1` binary envelope.
     * Returns `null` if scope is push, header/bytes exceed limits, or sender/kid cannot fit the binary header.
     */
    fun sealBlob(
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        kid: Int,
        head: Plain,
        bytes: ByteArray,
        nonce: ByteArray = Bytes.random(AhCrypto.NONCE_LENGTH),
    ): ByteArray? {
        if (scope == EnvelopeScope.Push) return null
        val plaintext = try {
            encodeBlob(head, bytes)
        } catch (_: EnvelopeException) {
            return null
        }
        return sealFrame(
            key = key,
            scope = scope,
            sender = sender,
            kid = kid,
            nonce = nonce,
            plaintext = plaintext,
            compressed = false,
        ).encodeBinary()
    }
}
