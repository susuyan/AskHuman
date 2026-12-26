package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.EnvelopeFrame
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.UploadChunk
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WireFormat
import com.naituw.humaninloop.protocol.WireMessage
import kotlinx.serialization.KSerializer

/**
 * Wire-v1 envelope codec negotiating `0xA1` binary envelopes and `0x01` blob frames per Mac.
 *
 * Rules enforced by the wire protocol:
 * - `hello`, pairing (`kid = 0`), and pushes ALWAYS use JSON envelopes.
 * - After `hello.ack` announces `Caps.binary == true`, topic messages use `0xA1` binary envelopes
 *   and `upload.chunk` uses `0x01` blob frames.
 * - Mobile clients NEVER compress outbound envelopes; inbound compressed envelopes (`z = 1` or
 *   binary flag bit 0) are inflated via streaming raw DEFLATE capped at 512 KiB.
 */
object WireCodec {
    fun wireFormatFor(plain: Plain, kid: Int, scope: EnvelopeScope, peerSupportsBinary: Boolean): WireFormat {
        if (!peerSupportsBinary) return WireFormat.JSON
        if (kid != Wire.KID_PAIR || scope == EnvelopeScope.Push) return WireFormat.JSON
        if (plain.t == Hello.TYPE) return WireFormat.JSON
        return WireFormat.BINARY
    }

    fun <M : WireMessage> sealMessage(
        serializer: KSerializer<M>,
        body: M,
        nowMs: Long,
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        kid: Int,
        peerSupportsBinary: Boolean,
        msgId: String = Bytes.newMsgId(),
    ): ByteArray {
        val plain = Plain.of(serializer, body, nowMs = nowMs, msgId = msgId)
        return sealPlain(plain, key, scope, sender, kid, peerSupportsBinary)
    }

    fun sealPlain(
        plain: Plain,
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        kid: Int,
        peerSupportsBinary: Boolean,
    ): ByteArray {
        val format = wireFormatFor(plain, kid, scope, peerSupportsBinary)
        return plain.sealed(key = key, scope = scope, sender = sender, kid = kid, format = format)
    }

    /**
     * Seals an `upload.chunk` as a `0x01` blob frame when [peerSupportsBinary] is true, falling back
     * to a standard JSON envelope with base64url `data` otherwise.
     */
    fun sealUploadChunk(
        uploadId: String,
        index: Long,
        rawBytes: ByteArray,
        nowMs: Long,
        key: ByteArray,
        scope: EnvelopeScope,
        sender: String,
        peerSupportsBinary: Boolean,
        msgId: String = Bytes.newMsgId(),
    ): ByteArray {
        if (peerSupportsBinary && scope != EnvelopeScope.Push) {
            val head = Plain.blobHeader(
                UploadChunk.serializer(),
                UploadChunk(uploadId = uploadId, index = index, data = ""),
                nowMs = nowMs,
                msgId = msgId,
            )
            AhEnvelope.sealBlob(
                key = key,
                scope = scope,
                sender = sender,
                kid = Wire.KID_PAIR,
                head = head,
                bytes = rawBytes,
            )?.let { return it }
        }
        val body = UploadChunk(uploadId = uploadId, index = index, data = Bytes.b64u(rawBytes))
        val plain = Plain.of(UploadChunk.serializer(), body, nowMs = nowMs, msgId = msgId)
        return plain.sealed(
            key = key,
            scope = scope,
            sender = sender,
            kid = Wire.KID_PAIR,
            format = if (peerSupportsBinary) WireFormat.BINARY else WireFormat.JSON,
        )
    }

    /**
     * Parses an outer JSON or `0xA1` binary frame without decrypting yet (so caller can look up sender & key id).
     */
    fun parseFrame(wireBytes: ByteArray): EnvelopeFrame = AhEnvelope.parseFrame(wireBytes)

    /**
     * Decrypts, optionally inflates, and parses either a JSON [Plain] message or a `0x01` blob frame.
     */
    fun openMessage(frame: EnvelopeFrame, key: ByteArray, scope: EnvelopeScope): OpenedMessage =
        AhEnvelope.openMessage(key = key, scope = scope, frame = frame)
}
