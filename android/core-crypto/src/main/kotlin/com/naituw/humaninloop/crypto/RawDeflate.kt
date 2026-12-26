package com.naituw.humaninloop.crypto

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Raw DEFLATE (RFC 1951, no zlib header or Adler-32 trailer) compression and streaming decompression
 * with a strict output size ceiling to guard against decompression bombs.
 * Mirrors `AHEnvelope.inflate` / `AHEnvelope.compress` in `AHProtocol/Envelope.swift`.
 */
object RawDeflate {
    const val DEFAULT_MAX_PLAIN_BYTES = 512 * 1024
    private const val CHUNK_SIZE = 64 * 1024

    enum class ErrorReason {
        TOO_LARGE,
        MALFORMED,
    }

    class DeflateException(val reason: ErrorReason, message: String, cause: Throwable? = null) :
        Exception(message, cause)

    /**
     * Streaming raw DEFLATE inflation capped strictly at [limit] bytes.
     * Rejects empty, corrupt, truncated, dictionary-requiring, and oversized streams.
     */
    fun inflate(data: ByteArray, limit: Int = DEFAULT_MAX_PLAIN_BYTES): ByteArray {
        require(limit >= 0) { "limit must be non-negative" }
        if (data.isEmpty()) {
            throw DeflateException(ErrorReason.MALFORMED, "Empty deflate stream")
        }
        val inflater = Inflater(/* nowrap = */ true)
        val scratch = ByteArray(CHUNK_SIZE)
        val output = ByteArrayOutputStream(minOf(limit, maxOf(data.size * 4, 1024)))
        try {
            inflater.setInput(data)
            var total = 0
            while (!inflater.finished()) {
                val produced = try {
                    inflater.inflate(scratch)
                } catch (e: DataFormatException) {
                    throw DeflateException(ErrorReason.MALFORMED, "Malformed deflate stream", e)
                }
                if (produced > 0) {
                    if (total + produced > limit) {
                        throw DeflateException(ErrorReason.TOO_LARGE, "Inflated payload exceeds limit of $limit bytes")
                    }
                    output.write(scratch, 0, produced)
                    total += produced
                } else {
                    if (inflater.needsDictionary()) {
                        throw DeflateException(ErrorReason.MALFORMED, "Deflate stream requires a preset dictionary")
                    }
                    if (inflater.needsInput()) {
                        // All input consumed without reaching the end-of-block marker: truncated stream.
                        throw DeflateException(ErrorReason.MALFORMED, "Truncated deflate stream")
                    }
                }
            }
            return output.toByteArray()
        } finally {
            inflater.end()
        }
    }

    /**
     * Compresses [data] as raw DEFLATE (RFC 1951).
     * Note: mobile clients never send compressed envelopes on the wire; this is used for tests
     * simulating the Mac gateway and local helpers.
     */
    fun compress(data: ByteArray, level: Int = Deflater.DEFAULT_COMPRESSION): ByteArray {
        if (data.isEmpty()) return ByteArray(0)
        val deflater = Deflater(level, /* nowrap = */ true)
        val scratch = ByteArray(CHUNK_SIZE)
        val output = ByteArrayOutputStream(minOf(data.size + 1024, CHUNK_SIZE))
        try {
            deflater.setInput(data)
            deflater.finish()
            while (!deflater.finished()) {
                val produced = deflater.deflate(scratch)
                if (produced > 0) {
                    output.write(scratch, 0, produced)
                } else if (deflater.needsInput()) {
                    break
                }
            }
            return output.toByteArray()
        } finally {
            deflater.end()
        }
    }
}
