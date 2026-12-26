package com.naituw.humaninloop.feature.request

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.store.Draft
import com.naituw.humaninloop.store.DraftStore
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One composer per request. An empty form is a deletion only after a user edit. */
internal class RequestDraftSession(
    private val store: DraftStore?,
    private val key: String,
    private val questionCount: Int,
) {
    val items = mutableStateOf(List(questionCount) { QuestionComposerItem() })
    val selectedTodoIds = mutableStateOf(emptySet<String>())
    val annotations = mutableStateOf(emptyList<MessageAnnotationDraft>())
    val attachmentAnnotations = mutableStateMapOf<String, AttachmentAnnotationGroup>()
    var ready by mutableStateOf(store == null)
        private set
    private var finished = false
    private var saved = snapshot()
    private var tracked: SubmissionKey? = null
    var saveError by mutableStateOf<String?>(null)
        private set
    private val uploaded = mutableSetOf<String>()

    // Keep completed uploads discoverable after leaving a failed submission and reopening its draft.
    suspend fun recordUpload(id: String, io: CoroutineDispatcher = Dispatchers.IO) {
        uploaded.add(id)
        val drafts = store ?: return
        withContext(io) {
            val directory = drafts.draftFiles(key)
            if (directory.isDirectory) File(directory, ".$id.uploaded").createNewFile()
        }
    }

    fun wasUploaded(id: String): Boolean =
        id in uploaded || store?.draftFiles(key)?.resolve(".$id.uploaded")?.isFile == true

    val hasReply: Boolean
        get() = items.value.any { it.isAnswered || it.text.isNotEmpty() } || annotations.value.isNotEmpty() || attachmentAnnotations.isNotEmpty()

    // The Mac treats a note with only attachment marks as an empty acknowledgement.
    val hasOnlyAttachmentAnnotations: Boolean
        get() = attachmentAnnotations.isNotEmpty() && annotations.value.isEmpty() &&
            items.value.none { it.text.isNotBlank() || it.attachments.isNotEmpty() }

    private val remainingTotal: Int
        get() = MAX_TOTAL_ANNOTATIONS - RequestComposerLogic.totalAnnotationCount(
            annotations.value, attachmentAnnotations, items.value.flatMap { it.attachments },
        )

    val remainingMessages: Int
        get() = minOf(MAX_MESSAGE_ANNOTATIONS - annotations.value.size, remainingTotal).coerceAtLeast(0)

    fun remainingForTarget(count: Int): Int =
        minOf(MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET - count, remainingTotal).coerceAtLeast(0)

    fun remainingForAsset(id: String): Int = remainingForTarget(attachmentAnnotations.countForAsset(id))

    fun annotationGroups(): List<AttachmentAnnotationGroup> =
        RequestComposerLogic.buildAttachmentAnnotationGroups(attachmentAnnotations, items.value, emptyMap())

    fun updateGroup(group: AttachmentAnnotationGroup) {
        val target = group.target
        when {
            group is AttachmentAnnotationGroup.Image && target is AttachmentAnnotationTarget.ReplyImage ->
                target.imageId?.let { id -> changeAttachment(id) { it.copy(marks = group.marks) } }
            group.itemCount == 0 -> attachmentAnnotations.remove(group.annotationKey)
            else -> attachmentAnnotations[group.annotationKey] = group
        }
    }

    fun changeItem(index: Int, change: (QuestionComposerItem) -> QuestionComposerItem) {
        items.value = items.value.mapIndexed { i, item -> if (i == index) change(item) else item }
    }

    fun changeAttachment(id: String, change: (StagedReplyAttachment) -> StagedReplyAttachment?) {
        items.value = items.value.map { item ->
            item.copy(attachments = item.attachments.mapNotNull { if (it.id == id) change(it) else it })
        }
    }

    private fun snapshot() = RestoredDraftState(
        items.value,
        selectedTodoIds.value,
        annotations.value,
        attachmentAnnotations.toMap(),
    )

    suspend fun restoreAndObserve(io: CoroutineDispatcher = Dispatchers.IO) {
        val drafts = store ?: return
        val restored = withContext(io) {
            RequestComposerLogic.restoreDraftFromStore(drafts, key, questionCount)
        }
        if (restored != null) {
            items.value = restored.items.take(questionCount)
            selectedTodoIds.value = restored.selectedTodoIds
            annotations.value = restored.annotations
            attachmentAnnotations.putAll(restored.attachmentAnnotations)
        }
        saved = snapshot()
        ready = true
        try {
            snapshotFlow { snapshot() }.collect { saveChanges(it) }
        } finally {
            // Navigation or recreation may dispose the page before the last edit is observed.
            saveChanges(snapshot())
        }
    }

    private fun saveChanges(next: RestoredDraftState) {
        val drafts = store ?: return
        if (finished || saved == next) return
        try {
            RequestComposerLogic.saveDraftToStore(
                drafts, key, next.items, next.selectedTodoIds, next.annotations, next.attachmentAnnotations,
            )
            saved = next
            saveError = null
        } catch (error: java.io.IOException) {
            saveError = error.localizedMessage ?: error.toString()
        }
    }

    data class Revision(val state: RestoredDraftState, val stored: Draft?)

    fun captureRevision(): Revision {
        val state = snapshot()
        saveChanges(state)
        return Revision(state, store?.draft(key))
    }

    // The store replaces the cached Draft on each edit, including edits made by a reopened page.
    fun finishIfUnchanged(revision: Revision): Boolean {
        if (finished || snapshot() != revision.state || store?.draft(key) !== revision.stored) return false
        finished = true
        store?.removeDraftInBackground(key)
        return true
    }

    // Settlement must outlive a page transition. Discard removes the key and ends observation.
    fun track(
        states: StateFlow<EngineState>,
        submission: SubmissionKey,
        revision: Revision,
        dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    ) {
        if (tracked == submission || finished || store == null) return
        tracked = submission
        CoroutineScope(dispatcher).launch {
            val state = states.first {
                val verdict = it.submissions[submission]
                verdict != SubmissionVerdict.Pending && verdict !is SubmissionVerdict.Retryable
            }
            if (tracked == submission && state.submissions[submission] == SubmissionVerdict.Accepted) {
                finishIfUnchanged(revision)
            }
        }
    }
}
