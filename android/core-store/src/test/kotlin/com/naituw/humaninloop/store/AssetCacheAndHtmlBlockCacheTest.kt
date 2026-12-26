package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.HtmlBlock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class AssetCacheAndHtmlBlockCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildManifest(blocks: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream(blocks.size * HtmlBlock.RECORD_BYTES)
        for (block in blocks) {
            val size = block.size
            out.write((size ushr 24) and 0xFF)
            out.write((size ushr 16) and 0xFF)
            out.write((size ushr 8) and 0xFF)
            out.write(size and 0xFF)
            out.write(Bytes.sha256(block))
        }
        return out.toByteArray()
    }

    @Test
    fun assetCacheContentAddressedVariantsVerificationAndLruEviction() {
        val dir = tempFolder.newFolder("assets")
        val cache = AssetCache(dir, maxBytes = 100L)

        val payload1 = ByteArray(40) { 1 }
        val hash1 = Bytes.sha256Hex(payload1)
        val id1 = Bytes.newId()
        cache.put(payload1, assetId = id1, sha256 = hash1, nowMs = 1_000L)

        // Lookup by either sha256 or assetId succeeds.
        assertArrayEquals(payload1, cache.get(sha256 = hash1))
        assertArrayEquals(payload1, cache.get(assetId = id1))

        // Preview variant stored independently from original.
        val previewBytes = byteArrayOf(9, 8, 7, 6)
        cache.put(previewBytes, assetId = id1, variant = AssetVariant.PREVIEW, nowMs = 2_000L)
        assertArrayEquals(previewBytes, cache.get(assetId = id1, variant = AssetVariant.PREVIEW))
        assertArrayEquals(payload1, cache.get(assetId = id1, variant = AssetVariant.ORIGINAL))

        // Corrupted file on disk fails SHA-256 verification and is evicted on read.
        val fileByHash = cache.fileFor(sha256 = hash1)!!
        fileByHash.writeBytes(ByteArray(40) { 99 })
        assertNull(cache.get(sha256 = hash1))

        // LRU eviction trims oldest entries once budget is exceeded.
        val budgetCache = AssetCache(tempFolder.newFolder("lru"), maxBytes = 100L)
        val a = ByteArray(45) { 0x11 }
        val b = ByteArray(45) { 0x22 }
        val c = ByteArray(45) { 0x33 }
        val hashA = Bytes.sha256Hex(a)
        val hashB = Bytes.sha256Hex(b)
        val hashC = Bytes.sha256Hex(c)

        budgetCache.put(a, sha256 = hashA, nowMs = 10_000L)
        budgetCache.put(b, sha256 = hashB, nowMs = 20_000L)
        assertEquals(90L, budgetCache.totalBytes())

        // Adding `c` pushes total to 135 > 100, so oldest `a` is evicted while `b` and `c` stay.
        budgetCache.put(c, sha256 = hashC, nowMs = 30_000L)
        assertTrue(budgetCache.totalBytes() <= 100L)
        assertNull(budgetCache.get(sha256 = hashA))
        assertArrayEquals(b, budgetCache.get(sha256 = hashB))
        assertArrayEquals(c, budgetCache.get(sha256 = hashC))
    }

    @Test
    fun htmlBlockCacheReusesVerifiedBlocksAssemblesAndCapsRecentFiles() {
        val dir = tempFolder.newFolder("html-cache")
        val cache = AssetCache(dir)
        val macId = Bytes.newId()
        val htmlCache = cache.htmlBlockCache(macId)

        // Two Gear-hash sized blocks (>= 4096 bytes each, final block may be smaller).
        val blockA = ByteArray(4096) { (it % 251).toByte() }
        val blockB = ByteArray(4096) { ((it * 7) % 251).toByte() }
        val blockC = ByteArray(1024) { ((it * 13) % 251).toByte() }

        val asset1 = Bytes.newId()
        val file1 = blockA + blockB
        val manifest1 = buildManifest(listOf(blockA, blockB))
        cache.put(file1, assetId = asset1)
        htmlCache.record(asset1, manifest1)

        // Second HTML file shares blockA and replaces blockB with blockC.
        val manifest2 = buildManifest(listOf(blockA, blockC))
        val parsed2 = HtmlBlock.parseManifest(manifest2)

        val reused = htmlCache.reuse(parsed2)
        assertEquals(1, reused.size)
        assertArrayEquals(blockA, reused[Bytes.sha256Hex(blockA)])

        // Assemble completes using reused blockA + fetched blockC.
        val expected2 = blockA + blockC
        val assembled = htmlCache.assemble(
            blocks = parsed2,
            fetchedByHashHex = mapOf(Bytes.sha256Hex(blockC) to blockC),
            expectedFileSha256 = Bytes.sha256Hex(expected2),
        )
        assertNotNull(assembled)
        assertArrayEquals(expected2, assembled)

        // Tampered fetched block fails assembly verification.
        val badC = blockC.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
        assertNull(
            htmlCache.assemble(
                blocks = parsed2,
                fetchedByHashHex = mapOf(Bytes.sha256Hex(blockC) to badC),
            ),
        )

        // Recording more than 8 manifests retains only the 8 most recent.
        for (i in 0 until 10) {
            htmlCache.record(Bytes.newId(), manifest1)
        }
        assertEquals(HtmlBlockCache.MAX_RECENT_FILES, htmlCache.recentAssetIds().size)
    }
}
