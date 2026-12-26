package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.RawDeflate
import com.naituw.humaninloop.protocol.EnvelopeErrorReason
import com.naituw.humaninloop.protocol.EnvelopeException
import com.naituw.humaninloop.protocol.HtmlBlock
import com.naituw.humaninloop.protocol.HtmlChunk
import com.naituw.humaninloop.protocol.HtmlGet
import com.naituw.humaninloop.protocol.HtmlRange
import com.naituw.humaninloop.protocol.Wire
import java.io.ByteArrayOutputStream

/**
 * Abstraction for looking up reusable 32-byte SHA-256 blocks from recently cached HTML files.
 * Implemented by `:core-store`'s `HtmlBlockCache` in production and in-memory maps in tests.
 */
interface HtmlBlockLookup {
    /**
     * Returns already-verified blocks keyed by 64-char lowercase hex SHA-256 digest.
     */
    fun reuseBlocks(macId: String, neededDigestsHex: Set<String>): Map<String, ByteArray>
}

/**
 * Content-defined HTML block dedup download state machine (`asset.html.get` / `asset.html.chunk`).
 * Mirrors `AHCore/HtmlDownload.swift`.
 */
class HtmlDownload {
    var ticket: String = ""
        private set
    var manifestBytes: ByteArray = ByteArray(0)
        private set
    var wholeFileDigestHex: String? = null
        private set

    private var blocks: List<HtmlBlock> = emptyList()
    private val piecesByDigestHex: MutableMap<String, ByteArray> = LinkedHashMap()
    private var pendingBlocks: List<HtmlBlock> = emptyList()
    private val windowParts: MutableMap<Long, ByteArray> = HashMap()
    private var firstWindowChunk: HtmlChunk? = null

    sealed class Step {
        data object Waiting : Step()
        data class More(val progress: Double) : Step()
        data class Complete(val bytes: ByteArray, val manifest: ByteArray, val sha256Hex: String) : Step() {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other !is Complete) return false
                return bytes.contentEquals(other.bytes) &&
                    manifest.contentEquals(other.manifest) &&
                    sha256Hex == other.sha256Hex
            }

            override fun hashCode(): Int {
                var result = bytes.contentHashCode()
                result = 31 * result + manifest.contentHashCode()
                result = 31 * result + sha256Hex.hashCode()
                return result
            }
        }
    }

    /**
     * Builds the next `asset.html.get` request.
     * On the first call (before manifest arrival), `ranges` is empty to request the manifest.
     * On subsequent calls, coalesces consecutive missing blocks up to `MAX_ASSET_CHUNKS_PER_GET * ASSET_CHUNK_BYTES`.
     */
    fun nextRequest(assetId: String): HtmlGet {
        ticket = Bytes.newId()
        firstWindowChunk = null
        windowParts.clear()
        val chosen = ArrayList<HtmlBlock>()
        val ranges = ArrayList<HtmlRange>()
        val seenDigests = HashSet<String>()
        var windowBytes = 0
        val budget = Wire.MAX_ASSET_CHUNKS_PER_GET * Wire.ASSET_CHUNK_BYTES

        for (block in blocks) {
            val digestHex = Bytes.hex(block.hash)
            if (digestHex in piecesByDigestHex) continue
            if (!seenDigests.add(digestHex)) continue
            if (windowBytes + block.size > budget && ranges.isNotEmpty()) break
            val last = ranges.lastOrNull()
            if (last != null && last.start + last.size == block.start) {
                ranges[ranges.lastIndex] = HtmlRange(last.start, last.size + block.size)
            } else {
                ranges.add(HtmlRange(block.start, block.size))
            }
            windowBytes += block.size
            chosen.add(block)
        }
        pendingBlocks = chosen
        return HtmlGet(assetId = assetId, ticket = ticket, ranges = ranges)
    }

    /**
     * Applies one incoming `asset.html.chunk` blob frame.
     */
    fun receive(chunk: HtmlChunk, data: ByteArray, macId: String, lookup: HtmlBlockLookup?): Step {
        if (chunk.ticket != ticket) {
            return Step.Waiting
        }
        if (blocks.isEmpty()) {
            val hash = chunk.sha256
            if (chunk.total != 1L || chunk.index != 0L || chunk.deflated || hash == null || hash.length != 64) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid HTML manifest chunk")
            }
            val parsed = HtmlBlock.parseManifest(data)
            blocks = parsed
            manifestBytes = data.copyOf()
            wholeFileDigestHex = hash
            if (lookup != null) {
                val needed = parsed.mapTo(HashSet()) { Bytes.hex(it.hash) }
                for ((digestHex, blockBytes) in lookup.reuseBlocks(macId, needed)) {
                    if (Bytes.sha256Hex(blockBytes) == digestHex) {
                        piecesByDigestHex[digestHex] = blockBytes
                    }
                }
            }
        } else {
            if (chunk.total <= 0L || chunk.total > Wire.MAX_ASSET_CHUNKS_PER_GET.toLong() ||
                chunk.index < 0L || chunk.index >= chunk.total
            ) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid HTML window chunk index/total")
            }
            val first = firstWindowChunk
            if (first != null) {
                if (first.total != chunk.total || first.deflated != chunk.deflated) {
                    throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Mismatched HTML window chunk metadata")
                }
            } else {
                firstWindowChunk = chunk
            }
            windowParts[chunk.index] = data
            if (windowParts.size.toLong() != chunk.total) {
                return Step.Waiting
            }
            val packetOut = ByteArrayOutputStream()
            for (i in 0L until chunk.total) {
                packetOut.write(windowParts[i]!!)
            }
            val packet = packetOut.toByteArray()
            val expectedSize = pendingBlocks.sumOf { it.size }
            val raw = if (chunk.deflated) {
                try {
                    RawDeflate.inflate(packet, limit = expectedSize)
                } catch (e: RawDeflate.DeflateException) {
                    throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Invalid deflated HTML window", e)
                }
            } else {
                packet
            }
            if (raw.size != expectedSize) {
                throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "HTML window size mismatch: ${raw.size} != $expectedSize")
            }
            var offset = 0
            for (block in pendingBlocks) {
                val slice = raw.copyOfRange(offset, offset + block.size)
                val digestHex = Bytes.hex(block.hash)
                if (Bytes.sha256Hex(slice) != digestHex) {
                    throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "HTML block SHA-256 mismatch")
                }
                piecesByDigestHex[digestHex] = slice
                offset += block.size
            }
        }

        val totalSize = blocks.last().endExclusive
        var receivedBytes = 0
        for (block in blocks) {
            if (Bytes.hex(block.hash) in piecesByDigestHex) {
                receivedBytes += block.size
            }
        }
        if (receivedBytes < totalSize) {
            return Step.More(if (totalSize > 0) receivedBytes.toDouble() / totalSize.toDouble() else 0.0)
        }
        val assembled = ByteArray(totalSize)
        var cursor = 0
        for (block in blocks) {
            val part = piecesByDigestHex[Bytes.hex(block.hash)]!!
            System.arraycopy(part, 0, assembled, cursor, part.size)
            cursor += part.size
        }
        val expectedWhole = wholeFileDigestHex
            ?: throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Missing HTML whole-file digest")
        if (Bytes.sha256Hex(assembled) != expectedWhole) {
            throw EnvelopeException(EnvelopeErrorReason.MALFORMED, "Assembled HTML SHA-256 mismatch")
        }
        return Step.Complete(bytes = assembled, manifest = manifestBytes, sha256Hex = expectedWhole)
    }
}
