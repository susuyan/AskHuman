package com.naituw.humaninloop.feature.agents

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.InterjectInfo
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.store.DraftAttachment
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.store.InterjectDraft
import com.naituw.humaninloop.store.NewTaskDraft
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext

internal data class InterjectAttempt(
    val text: String,
    val files: List<UploadSource>,
    val clientMsgId: String = Bytes.newMsgId(),
)

internal fun needsDeliveryReview(status: String): Boolean = when (status) {
    "unknown", "uncertain", "left", "desktopUnknown", "controlUnknown",
    "interrupted", "conflict", "terminalLeftover" -> true
    else -> false
}

internal fun pendingQueue(current: Long, info: InterjectInfo?): InterjectInfo = when {
    current == 0L || info?.pending == 0 -> InterjectInfo(0, null)
    info == null || info.pending > current -> InterjectInfo(current.toInt(), null)
    else -> info
}

internal fun mergeRecall(recalled: String?, draft: String): String = when {
    recalled.isNullOrBlank() -> draft
    draft.isBlank() -> recalled
    else -> recalled.trimEnd() + "\n\n" + draft
}

// Rejected tasks must not read or overwrite an unrelated free-form or Todo draft.
internal fun rejectedDraftKey(taskId: String): String = "rejected-task/$taskId"

internal data class TaskSeed(val options: NewTaskDraft, val files: List<UploadSource>) {
    companion object {
        fun rejected(macId: String, draft: TaskDraft) = TaskSeed(
            NewTaskDraft(
                macId = macId, workspaceId = draft.workspaceId, agentKind = draft.agentKind,
                permission = draft.permission, todoId = draft.todoId, text = draft.text,
                model = draft.model, effort = draft.effort, speed = draft.speed,
                allowMax = draft.allowMax, skills = draft.skills, mark = draft.mark,
            ),
            draft.files,
        )
    }
}

/** Keeps attachment bytes out of Android saved state. A null store is a transient session. */
internal class AgentDraftSession(
    private val store: DraftStore?,
    private val macId: String,
    private val agentKey: String? = null,
    private val originTodo: String? = null,
    private val seed: TaskSeed? = null,
) {
    val attachments = mutableStateListOf<UploadSource>()
    var ready by mutableStateOf(store == null && seed == null)
        private set
    var restoredText: String? = null
        private set
    var restoredTask: NewTaskDraft? = null
        private set
    var missingFiles by mutableStateOf(false)
        private set
    var openedExistingTask by mutableStateOf(false)
        private set
    private var finished = false
    private val failed = MutableStateFlow(false)
    val saveFailed = failed.asStateFlow()
    private var retry by mutableIntStateOf(0)

    fun retrySave() {
        if (failed.value) retry++
    }

    fun interjection(text: String) = InterjectAttempt(text.trim(), attachments.toList())

    fun rotateUploadIds() {
        attachments.indices.forEach { index ->
            attachments[index] = attachments[index].copy(draftAttachmentId = Bytes.newId())
        }
    }

    fun addAttachment(file: UploadSource) {
        attachments.add(file.copy(draftAttachmentId = Bytes.newId()))
    }

    suspend fun restore() {
        val files = withContext(Dispatchers.IO) {
            val drafts = store ?: return@withContext emptyList()
            // A just-disposed editor can still have a final save on the store queue.
            drafts.flush()
            if (agentKey != null) {
                val saved = drafts.interjectDraft(macId, agentKey)
                restoredText = saved?.text
                readFiles(drafts.interjectFiles(macId, agentKey), saved?.attachments.orEmpty())
            } else {
                val saved = drafts.newTaskDraft(macId, originTodo)
                restoredTask = saved
                restoredText = saved?.text
                readFiles(drafts.taskFiles(macId, originTodo), saved?.attachments.orEmpty())
            }
        }
        if (seed != null && restoredTask == null) {
            restoredTask = seed.options
            restoredText = seed.options.text
            seed.files.forEach(::addAttachment)
        } else {
            openedExistingTask = seed != null
            attachments.addAll(files)
        }
        ready = true
    }

    private fun readFiles(dir: File, entries: List<DraftAttachment>): List<UploadSource> =
        entries.mapNotNull { item ->
            if (!Bytes.isValidId(item.localName)) return@mapNotNull null
            val file = File(dir, item.localName)
            val data = try {
                file.readBytes()
            } catch (error: IOException) {
                return@mapNotNull null
            }
            if (data.size.toLong() != item.size) return@mapNotNull null
            UploadSource(item.name, item.mime, data, item.isImage, draftAttachmentId = item.localName)
        }.also { missingFiles = it.size != entries.size }

    private data class Content(val text: String, val files: List<UploadSource>, val task: NewTaskDraft?)

    suspend fun observe(text: () -> String, options: () -> NewTaskDraft? = { null }) {
        val drafts = store ?: return
        check(ready)
        fun current() = Content(text(), attachments.toList(), options())
        var saved: Content? = if (seed != null && !openedExistingTask) null else current()
        fun enqueue(next: Content): CompletableFuture<Boolean> {
            val data = next.files.associate { checkNotNull(it.draftAttachmentId) to it.data }
            val refs = next.files.map { file ->
                val id = checkNotNull(file.draftAttachmentId)
                DraftAttachment(id, file.name, file.mime, file.data.size.toLong(), file.isImage, localName = id)
            }
            if (agentKey != null) {
                val draft = InterjectDraft(agentKey, next.text, refs)
                return drafts.saveInterjectDraftInBackground(macId, draft, data)
            }
            val task = (next.task ?: NewTaskDraft(macId)).copy(
                text = next.text, attachments = refs, updatedAtMs = System.currentTimeMillis(),
            )
            return drafts.saveNewTaskDraftInBackground(task, data, originTodo)
        }

        var pending: Content? = null
        try {
            snapshotFlow { current() to retry }.collect { (next, _) ->
                if (finished) return@collect
                if (next == saved) {
                    failed.value = false
                    return@collect
                }
                pending = next
                // Await a dependent stage so disposal cannot cancel the store's queued write.
                val written = enqueue(next).handle { ok, error -> error == null && ok == true }.await()
                pending = null
                saved = next.takeIf { written }
                failed.value = !written
            }
        } finally {
            // Queue the last edit before a replacement editor flushes the store during restore.
            val last = current()
            if (!finished && last != (pending ?: saved)) enqueue(last)
        }
    }

    fun finishTask() {
        finished = true
        store?.saveNewTaskDraftInBackground(NewTaskDraft(macId), emptyMap(), originTodo)
    }
}
