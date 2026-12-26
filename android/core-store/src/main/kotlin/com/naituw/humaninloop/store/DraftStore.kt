package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Persists unsent request-reply drafts, interjection drafts, new-task drafts, and staged
 * attachment files across navigation and process death.
 *
 * Maintains an O(1) in-memory presence index so Compose lists can query [hasDraft] without
 * synchronous disk I/O, while serializing background writes in exact mutation order.
 */
class DraftStore(
    val root: File,
) {
    private val requestDrafts = JsonDirectory(File(root, "drafts"), Draft.serializer())
    private val interjectDrafts = JsonDirectory(File(root, "drafts-interject"), InterjectDraft.serializer())
    private val taskDrafts = JsonDirectory(File(root, "drafts-task"), NewTaskDraft.serializer())
    private val draftFilesRoot = File(root, "draft-files")

    private val lock = ReentrantLock()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "askhuman-draftstore-io").apply { isDaemon = true }
    }

    private val draftCache = HashMap<String, Draft>()
    private val draftAbsentKeys = HashSet<String>()
    private var draftExistingFiles: MutableSet<String>? = null
    private val draftGeneration = HashMap<String, Long>()

    private fun draftFileName(key: String): String =
        Bytes.b64u(key.toByteArray(Charsets.UTF_8)) + ".json"

    private fun ensureDraftIndexLocked(): MutableSet<String> {
        draftExistingFiles?.let { return it }
        val loaded = requestDrafts.existingFileNames().toMutableSet()
        draftExistingFiles = loaded
        return loaded
    }

    /** O(1) check whether a non-empty reply draft exists for [key] (`CachedRequest.key(macId, requestId)`). */
    fun hasDraft(key: String): Boolean {
        lock.withLock {
            draftCache[key]?.let { return !it.isEmpty }
            if (key in draftAbsentKeys) return false
            val existing = ensureDraftIndexLocked()
            if (draftFileName(key) !in existing) {
                draftAbsentKeys.add(key)
                return false
            }
        }
        return draft(key)?.isEmpty == false
    }

    /** Loads the reply draft for [key], caching the result in memory. */
    fun draft(key: String): Draft? {
        val genBeforeLoad: Long = lock.withLock {
            draftCache[key]?.let { return it }
            if (key in draftAbsentKeys) return null
            val existing = ensureDraftIndexLocked()
            if (draftFileName(key) !in existing) {
                draftAbsentKeys.add(key)
                return null
            }
            draftGeneration[key] ?: 0L
        }
        val loaded = requestDrafts.load(key)
        return lock.withLock {
            if ((draftGeneration[key] ?: 0L) != genBeforeLoad) {
                return draftCache[key]
            }
            if (loaded != null) {
                draftCache[key] = loaded
                draftAbsentKeys.remove(key)
            } else {
                draftAbsentKeys.add(key)
            }
            loaded
        }
    }

    /** Saves [draft] for [key] synchronously (or removes it when [Draft.isEmpty]). */
    fun saveDraft(draft: Draft, key: String) {
        saveDraftInBackground(draft, key)
        flush()
    }

    /** Updates in-memory cache immediately and writes atomically on the serial I/O thread. */
    fun saveDraftInBackground(draft: Draft, key: String) {
        if (draft.isEmpty) {
            removeDraftInBackground(key)
            return
        }
        lock.withLock {
            draftCache[key] = draft
            draftAbsentKeys.remove(key)
            draftExistingFiles?.add(draftFileName(key))
            val gen = (draftGeneration[key] ?: 0L) + 1L
            draftGeneration[key] = gen
            ioExecutor.execute {
                val stillCurrent = lock.withLock { draftGeneration[key] == gen }
                if (stillCurrent) {
                    requestDrafts.save(draft, key)
                }
            }
        }
    }

    /** Removes the reply draft and any staged attachment files for [key] synchronously. */
    fun removeDraft(key: String) {
        removeDraftInBackground(key)
        flush()
    }

    /** Moves staged files to a trash sibling synchronously and deletes JSON + trash off-thread. */
    fun removeDraftInBackground(key: String) {
        val filesDir = draftFiles(key)
        val trashCandidate = File(draftFilesRoot, ".trash-${UUID.randomUUID()}")
        val trashedDir: File? = if (filesDir.exists() && filesDir.renameTo(trashCandidate)) {
            trashCandidate
        } else {
            null
        }
        lock.withLock {
            draftCache.remove(key)
            draftAbsentKeys.add(key)
            draftExistingFiles?.remove(draftFileName(key))
            val gen = (draftGeneration[key] ?: 0L) + 1L
            draftGeneration[key] = gen
            ioExecutor.execute {
                trashedDir?.deleteRecursively()
                val stillCurrent = lock.withLock { draftGeneration[key] == gen }
                if (stillCurrent) {
                    requestDrafts.remove(key)
                }
            }
        }
    }

    /** Blocks until every previously queued background draft save/remove finishes on disk. */
    fun flush() {
        ioExecutor.submit {}.get()
    }

    /** Directory holding staged reply attachment files for [key]. */
    fun draftFiles(key: String): File =
        File(draftFilesRoot, Bytes.b64u(key.toByteArray(Charsets.UTF_8)))

    // ---- Interjection drafts ----

    private fun interjectKey(macId: String, agentKey: String): String = "$macId|$agentKey"

    fun interjectDraft(macId: String, agentKey: String): InterjectDraft? =
        interjectDrafts.load(interjectKey(macId, agentKey))

    fun saveInterjectDraft(macId: String, draft: InterjectDraft) {
        val key = interjectKey(macId, draft.agentKey)
        if (draft.isEmpty) {
            interjectDrafts.remove(key)
        } else {
            interjectDrafts.save(draft, key)
        }
    }

    fun removeInterjectDraft(macId: String, agentKey: String) {
        interjectDrafts.remove(interjectKey(macId, agentKey))
    }

    // ---- New-task drafts ----

    fun newTaskDraft(macId: String): NewTaskDraft? = taskDrafts.load(macId)

    fun saveNewTaskDraft(draft: NewTaskDraft) {
        if (draft.isEmpty) {
            taskDrafts.remove(draft.macId)
        } else {
            taskDrafts.save(draft, draft.macId)
        }
    }

    fun removeNewTaskDraft(macId: String) {
        taskDrafts.remove(macId)
    }

    /** Clears all drafts owned by [macId] (called when a Mac is unpaired). */
    fun forgetMac(macId: String) {
        flush()
        val prefix = "$macId/"
        val keysToRemove = ArrayList<String>()
        lock.withLock {
            for (k in draftCache.keys) {
                if (k.startsWith(prefix)) keysToRemove.add(k)
            }
        }
        // Also scan disk for keys that were not yet loaded into draftCache.
        val files = requestDrafts.directory.listFiles().orEmpty()
        for (file in files) {
            if (!file.isFile || !file.name.endsWith(".json")) continue
            val encoded = file.name.removeSuffix(".json")
            val decoded = Bytes.b64uDecode(encoded)?.toString(Charsets.UTF_8) ?: continue
            if (decoded.startsWith(prefix) && decoded !in keysToRemove) {
                keysToRemove.add(decoded)
            }
        }
        for (key in keysToRemove) {
            removeDraft(key)
        }

        // Clean interject drafts belonging to this Mac.
        val interjectPrefix = "$macId|"
        for (file in interjectDrafts.directory.listFiles().orEmpty()) {
            if (!file.isFile || !file.name.endsWith(".json")) continue
            val decoded = Bytes.b64uDecode(file.name.removeSuffix(".json"))?.toString(Charsets.UTF_8) ?: continue
            if (decoded.startsWith(interjectPrefix)) {
                runCatching { file.delete() }
            }
        }

        removeNewTaskDraft(macId)
    }
}
