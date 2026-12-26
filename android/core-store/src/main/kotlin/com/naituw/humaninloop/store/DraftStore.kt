package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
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
    fun saveDraft(draft: Draft, key: String): Boolean = saveDraftInBackground(draft, key).get()

    /** The result is true only if this version was written or the empty draft was removed. */
    fun saveDraftInBackground(draft: Draft, key: String): CompletableFuture<Boolean> {
        if (draft.isEmpty) return removeDraftInBackground(key)
        return lock.withLock {
            draftCache[key] = draft
            draftAbsentKeys.remove(key)
            draftExistingFiles?.add(draftFileName(key))
            val gen = (draftGeneration[key] ?: 0L) + 1L
            draftGeneration[key] = gen
            writeInBackground {
                val stillCurrent = lock.withLock { draftGeneration[key] == gen }
                stillCurrent && requestDrafts.save(draft, key)
            }
        }
    }

    /** Removes the reply draft and any staged attachment files for [key] synchronously. */
    fun removeDraft(key: String) {
        check(removeDraftInBackground(key).get()) { "Cannot remove draft" }
    }

    /** Moves staged files to a trash sibling synchronously and deletes JSON + trash off-thread. */
    fun removeDraftInBackground(key: String): CompletableFuture<Boolean> {
        val filesDir = draftFiles(key)
        val trashCandidate = File(draftFilesRoot, ".trash-${UUID.randomUUID()}")
        val hadFiles = filesDir.exists()
        val moved = hadFiles && filesDir.renameTo(trashCandidate)
        return lock.withLock {
            draftCache.remove(key)
            draftAbsentKeys.add(key)
            draftExistingFiles?.remove(draftFileName(key))
            val gen = (draftGeneration[key] ?: 0L) + 1L
            draftGeneration[key] = gen
            writeInBackground {
                val cleaned = !hadFiles || (moved && trashCandidate.deleteRecursively())
                val stillCurrent = lock.withLock { draftGeneration[key] == gen }
                if (stillCurrent) requestDrafts.remove(key)
                cleaned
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

    // ---- Agent composer drafts ----

    private fun interjectKey(macId: String, agentKey: String) = "$macId|$agentKey"

    // Opening a task from a todo must not replace an unrelated free-form task.
    private fun taskKey(macId: String, originTodo: String?) =
        if (originTodo == null) macId else "$macId|${Bytes.sha256Hex(originTodo.toByteArray())}"

    fun interjectFiles(macId: String, agentKey: String): File =
        draftFiles("interject/${interjectKey(macId, agentKey)}")

    fun taskFiles(macId: String, originTodo: String? = null): File =
        draftFiles("task/${taskKey(macId, originTodo)}")

    fun interjectDraft(macId: String, agentKey: String): InterjectDraft? =
        interjectDrafts.load(interjectKey(macId, agentKey))

    fun saveInterjectDraft(macId: String, draft: InterjectDraft): Boolean {
        if (!draft.isEmpty) return interjectDrafts.save(draft, interjectKey(macId, draft.agentKey))
        removeInterjectDraft(macId, draft.agentKey)
        return true
    }

    fun saveInterjectDraftInBackground(
        macId: String,
        draft: InterjectDraft,
        files: Map<String, ByteArray>,
    ): CompletableFuture<Boolean> = writeInBackground {
        if (draft.isEmpty) saveInterjectDraft(macId, draft)
        else writeAttachments(interjectFiles(macId, draft.agentKey), files) { saveInterjectDraft(macId, draft) }
    }

    fun removeInterjectDraft(macId: String, agentKey: String) {
        interjectDrafts.remove(interjectKey(macId, agentKey))
        check(interjectFiles(macId, agentKey).deleteRecursively()) { "Cannot remove interjection files" }
    }

    fun newTaskDraft(macId: String, originTodo: String? = null): NewTaskDraft? =
        taskDrafts.load(taskKey(macId, originTodo))

    fun saveNewTaskDraft(draft: NewTaskDraft, originTodo: String? = null): Boolean {
        if (!draft.isEmpty) return taskDrafts.save(draft, taskKey(draft.macId, originTodo))
        removeNewTaskDraft(draft.macId, originTodo)
        return true
    }

    fun saveNewTaskDraftInBackground(
        draft: NewTaskDraft,
        files: Map<String, ByteArray>,
        originTodo: String? = null,
    ): CompletableFuture<Boolean> = writeInBackground {
        if (draft.isEmpty) saveNewTaskDraft(draft, originTodo)
        else writeAttachments(taskFiles(draft.macId, originTodo), files) { saveNewTaskDraft(draft, originTodo) }
    }

    fun removeNewTaskDraft(macId: String, originTodo: String? = null) {
        taskDrafts.remove(taskKey(macId, originTodo))
        check(taskFiles(macId, originTodo).deleteRecursively()) { "Cannot remove task files" }
    }

    private fun writeInBackground(write: () -> Boolean): CompletableFuture<Boolean> =
        CompletableFuture.supplyAsync(write, ioExecutor)

    // Keep the previous attachment set intact until the new JSON is durable.
    private fun writeAttachments(dir: File, files: Map<String, ByteArray>, save: () -> Boolean): Boolean {
        if (files.keys.any { !Bytes.isValidId(it) }) return false
        for ((id, data) in files) {
            val file = File(dir, id)
            if (!file.isFile && !AtomicFileWriter.writeBytes(file, data)) return false
        }
        if (!save()) return false
        if (!dir.exists()) return true
        val staged = dir.listFiles() ?: return false
        return staged.all { it.name in files || it.delete() }
    }

    fun forgetMac(macId: String) = forget(macId)

    fun forgetAll() = forget(null)

    private fun forget(macId: String?) {
        flush()
        fun belongs(key: String) = macId == null || key == macId ||
            key.startsWith("$macId|") || key.startsWith("$macId/")

        lock.withLock {
            for (key in (draftCache.keys + draftGeneration.keys).filter(::belongs)) {
                draftCache.remove(key)
                draftGeneration[key] = (draftGeneration[key] ?: 0L) + 1L
            }
            draftExistingFiles = null
            draftAbsentKeys.removeAll(::belongs)
            for (dir in listOf(requestDrafts.directory, interjectDrafts.directory, taskDrafts.directory, draftFilesRoot)) {
                if (!dir.exists()) continue
                for (file in checkNotNull(dir.listFiles()) { "Cannot read draft directory" }) {
                    val key = Bytes.b64uDecode(file.name.removeSuffix(".json"))?.toString(Charsets.UTF_8)
                    val owner = key?.removePrefix("interject/")?.removePrefix("task/")
                    if (macId == null || (owner != null && belongs(owner))) {
                        check(file.deleteRecursively()) { "Cannot remove draft" }
                        if (dir == requestDrafts.directory && key != null) {
                            draftGeneration[key] = (draftGeneration[key] ?: 0L) + 1L
                        }
                    }
                }
            }
        }
    }
}
