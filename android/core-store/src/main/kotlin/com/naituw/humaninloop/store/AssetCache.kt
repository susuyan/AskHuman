@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.HtmlBlock
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Whether a cached attachment file holds a compressed preview (e.g. AVIF) or the full original. */
enum class AssetVariant {
    ORIGINAL,
    PREVIEW,
}

/**
 * Content-addressed disk cache for downloaded request/history attachments, keyed by lowercase
 * 64-char SHA-256 hex digest and/or 26-char `assetId`, with distinct preview vs original variants
 * and LRU eviction under [maxBytes].
 */
class AssetCache(
    val directory: File,
    val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    private val lock = ReentrantLock()

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 128L * 1024L * 1024L // 128 MiB
        private const val PREVIEW_SUFFIX = ".preview"
        private const val HTML_INDEX_PREFIX = "html-index-"
    }

    /** Returns an existing cached [File] if present (updating its access mtime), or `null`. */
    fun fileFor(
        assetId: String? = null,
        sha256: String? = null,
        variant: AssetVariant = AssetVariant.ORIGINAL,
    ): File? = lock.withLock {
        val candidates = candidateFiles(assetId, sha256, variant)
        for (file in candidates) {
            if (file.isFile) {
                touch(file)
                return file
            }
        }
        null
    }

    /** Reads cached bytes for the requested asset (verifying [sha256] on original reads if given). */
    fun get(
        assetId: String? = null,
        sha256: String? = null,
        variant: AssetVariant = AssetVariant.ORIGINAL,
    ): ByteArray? = lock.withLock {
        val normalizedHash = normalizeSha256(sha256)
        val candidates = candidateFiles(assetId, normalizedHash, variant)
        for (file in candidates) {
            if (!file.isFile) continue
            val bytes = try {
                file.readBytes()
            } catch (_: Exception) {
                continue
            }
            if (variant == AssetVariant.ORIGINAL && normalizedHash != null) {
                if (!Bytes.sha256Hex(bytes).equals(normalizedHash, ignoreCase = true)) {
                    runCatching { file.delete() }
                    continue
                }
            }
            touch(file)
            return bytes
        }
        null
    }

    /**
     * Atomically stores [bytes] under the canonical content-addressed key (`sha256` when provided
     * or computed for originals, plus `assetId` alias when valid) and enforces the LRU size budget.
     */
    fun put(
        bytes: ByteArray,
        assetId: String? = null,
        sha256: String? = null,
        variant: AssetVariant = AssetVariant.ORIGINAL,
        nowMs: Long = System.currentTimeMillis(),
    ): File = lock.withLock {
        directory.mkdirs()
        val normalizedHash = normalizeSha256(sha256)
            ?: if (variant == AssetVariant.ORIGINAL) Bytes.sha256Hex(bytes) else null
        if (variant == AssetVariant.ORIGINAL && normalizedHash != null) {
            val actual = Bytes.sha256Hex(bytes)
            require(actual == normalizedHash) {
                "Asset SHA-256 mismatch: expected $normalizedHash, got $actual"
            }
        }
        val targets = candidateFiles(assetId, normalizedHash, variant)
        require(targets.isNotEmpty()) { "At least one valid assetId or sha256 is required" }

        val created = mutableListOf<File>()
        for (target in targets) {
            val existed = target.isFile
            if (!AtomicFileWriter.writeBytes(target, bytes)) {
                for (partial in created) java.nio.file.Files.deleteIfExists(partial.toPath())
                throw IOException("Cannot write asset cache")
            }
            if (!existed) created.add(target)
            target.setLastModified(nowMs)
        }
        evictToBudgetLocked(protect = targets.toSet())
        targets.first()
    }

    /** Deletes cached files matching [assetId] and/or [sha256] for [variant]. */
    fun remove(
        assetId: String? = null,
        sha256: String? = null,
        variant: AssetVariant = AssetVariant.ORIGINAL,
    ) = lock.withLock {
        for (file in candidateFiles(assetId, normalizeSha256(sha256), variant)) {
            runCatching { file.delete() }
        }
    }

    /** Total bytes currently occupied by cached asset blobs (excluding `html-index-*` metadata). */
    fun totalBytes(): Long = lock.withLock {
        managedAssetFiles().sumOf { it.length() }
    }

    /** Evicts least-recently-used cached asset files until [totalBytes] <= [maxBytes]. */
    fun evictToBudget() = lock.withLock {
        evictToBudgetLocked(protect = emptySet())
    }

    /** Removes every file in the asset cache directory. */
    fun clear() = lock.withLock {
        runCatching { directory.deleteRecursively() }
    }

    /** Returns an [HtmlBlockCache] sharing this cache directory for [macId]. */
    fun htmlBlockCache(macId: String): HtmlBlockCache = HtmlBlockCache(directory, macId)

    private fun candidateFiles(
        assetId: String?,
        normalizedSha256: String?,
        variant: AssetVariant,
    ): List<File> {
        val suffix = if (variant == AssetVariant.PREVIEW) PREVIEW_SUFFIX else ""
        val out = ArrayList<File>(2)
        if (normalizedSha256 != null) {
            out.add(File(directory, normalizedSha256 + suffix))
        }
        val validId = assetId?.takeIf { Bytes.isValidId(it) }
        if (validId != null) {
            out.add(File(directory, validId + suffix))
        }
        return out
    }

    private fun normalizeSha256(raw: String?): String? {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (cleaned.length != 64) return null
        return if (cleaned.all { it in '0'..'9' || it in 'a'..'f' }) cleaned else null
    }

    private fun managedAssetFiles(): List<File> {
        val files = directory.listFiles() ?: return emptyList()
        return files.filter { file ->
            file.isFile &&
                !file.name.startsWith(".") &&
                !file.name.startsWith(HTML_INDEX_PREFIX)
        }
    }

    private fun evictToBudgetLocked(protect: Set<File>) {
        if (maxBytes < 0) return
        val files = managedAssetFiles()
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return

        // Oldest lastModified first (deterministic tie-break by filename).
        val ordered = files
            .filter { it !in protect }
            .sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
        for (file in ordered) {
            if (total <= maxBytes) break
            val size = file.length()
            if (file.delete()) {
                total -= size
            }
        }
    }

    private fun touch(file: File) {
        runCatching { file.setLastModified(System.currentTimeMillis()) }
    }
}

/**
 * Per-Mac index of recent verified HTML block manifests (`asset.html.get` Gear-hash dedup).
 * Stores up to [MAX_RECENT_FILES] (8) manifests and verifies every reused 32-byte SHA-256 block
 * before handing bytes back to `HtmlDownload`.
 *
 * Mirrors `HtmlBlockIndex` in `ios/Packages/AskHumanKit/Sources/AHCore/HtmlDownload.swift`.
 */
class HtmlBlockCache(
    val directory: File,
    val macId: String,
) {
    @Serializable
    private data class IndexEntry(
        val assetId: String,
        @Serializable(with = Base64UrlByteArraySerializer::class)
        val map: ByteArray,
    )

    private val indexFile: JsonFile<List<IndexEntry>> = JsonFile(
        file = File(directory, "html-index-${Bytes.sha256Hex(macId.toByteArray(Charsets.UTF_8))}.json"),
        serializer = ListSerializer(IndexEntry.serializer()),
    )

    companion object {
        const val MAX_RECENT_FILES: Int = 8
    }

    /** Records a verified HTML [assetId] and its raw 36-byte-per-block manifest [map]. */
    fun record(assetId: String, map: ByteArray) {
        require(Bytes.isValidId(assetId)) { "assetId must be a valid 26-char base32 id" }
        val existing = indexFile.load().orEmpty().filter { it.assetId != assetId }
        val updated = (listOf(IndexEntry(assetId = assetId, map = map.copyOf())) + existing)
            .take(MAX_RECENT_FILES)
        if (!indexFile.save(updated)) throw IOException("Cannot write HTML asset index")
    }

    /** Returns asset ids currently tracked in this Mac's HTML block index (most recent first). */
    fun recentAssetIds(): List<String> =
        indexFile.load().orEmpty().map { it.assetId }

    /**
     * Looks up blocks from [blocks] whose 32-byte SHA-256 hashes already exist inside any recent
     * cached HTML file for this Mac, re-verifying each block's SHA-256 before returning it.
     * Returned map is keyed by lowercase 64-char hex SHA-256.
     */
    fun reuse(blocks: List<HtmlBlock>): Map<String, ByteArray> {
        val missing = blocks.mapTo(HashSet()) { Bytes.hex(it.hash) }
        val reused = LinkedHashMap<String, ByteArray>()
        for (entry in indexFile.load().orEmpty()) {
            if (missing.isEmpty()) break
            if (!Bytes.isValidId(entry.assetId)) continue
            val previous = try {
                HtmlBlock.parseManifest(entry.map)
            } catch (_: Exception) {
                continue
            }
            val expectedSize = previous.lastOrNull()?.endExclusive ?: continue
            if (previous.none { Bytes.hex(it.hash) in missing }) continue
            val cachedFile = File(directory, entry.assetId)
            if (!cachedFile.isFile || cachedFile.length() != expectedSize.toLong()) continue
            val data = try {
                cachedFile.readBytes()
            } catch (_: Exception) {
                continue
            }
            if (data.size != expectedSize) continue
            for (block in previous) {
                val hashHex = Bytes.hex(block.hash)
                if (hashHex !in missing) continue
                val slice = data.copyOfRange(block.start, block.endExclusive)
                if (Bytes.sha256(slice).contentEquals(block.hash)) {
                    reused[hashHex] = slice
                    missing.remove(hashHex)
                }
            }
        }
        return reused
    }

    /**
     * Assembles a full HTML document from [blocks] by combining locally reused blocks with newly
     * fetched blocks ([fetchedByHashHex], keyed by lowercase 64-char hex SHA-256).
     * Verifies every block's SHA-256 and optional [expectedFileSha256]; returns `null` if any
     * block is missing or fails verification.
     */
    fun assemble(
        blocks: List<HtmlBlock>,
        fetchedByHashHex: Map<String, ByteArray> = emptyMap(),
        expectedFileSha256: String? = null,
    ): ByteArray? {
        if (blocks.isEmpty()) return null
        val reused = reuse(blocks)
        val totalSize = blocks.last().endExclusive
        val out = ByteArrayOutputStream(totalSize)
        for (block in blocks) {
            val hashHex = Bytes.hex(block.hash)
            val piece = fetchedByHashHex[hashHex] ?: reused[hashHex] ?: return null
            if (piece.size != block.size) return null
            if (!Bytes.sha256(piece).contentEquals(block.hash)) return null
            out.write(piece)
        }
        val assembled = out.toByteArray()
        if (assembled.size != totalSize) return null
        if (expectedFileSha256 != null &&
            !Bytes.sha256Hex(assembled).equals(expectedFileSha256, ignoreCase = true)
        ) {
            return null
        }
        return assembled
    }

    /** Removes this Mac's HTML block index file. */
    fun clear() {
        indexFile.remove()
    }
}
