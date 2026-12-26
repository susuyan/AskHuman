package com.naituw.humaninloop.feature.request

import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.NoteReplyMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal val InboxItem.replyMode: NoteReplyMode
    get() = noteReplyRejection?.mode ?: view?.ask?.noteReplyMode ?: NoteReplyMode.OFF

internal data class PageAction(
    val onlyNote: String? = null,
    val cancel: Boolean = false,
    val dismiss: Boolean = false,
    val quickReply: String? = null,
)

internal suspend fun RemoteBackend.submitMember(
    member: InboxItem,
    draft: RequestDraftSession,
    action: PageAction,
    directive: AnswerDirectiveChoice?,
    choice: Int?,
    input: String,
    wake: Boolean,
    canSubmit: () -> Boolean,
    onSubmitted: (SubmissionKey) -> Unit,
    onProgress: (Float) -> Unit,
): Boolean {
    val view = checkNotNull(member.view)
    val confirm = view.confirm
    val ask = view.ask
    val note = ask?.isNote == true
    val revision = draft.captureRevision()
    val state = revision.state
    val items = state.items
    check(items.attachmentsReady())
    val uploads = linkedMapOf<String, Pair<String, Boolean>>()
    if (!action.cancel) {
        val attachments = items.flatMap { it.attachments }
        attachments.forEachIndexed { index, file ->
            val bytes = file.bytes ?: withContext(Dispatchers.IO) { checkNotNull(file.localFile).readBytes() }
            val id = upload(member.macId, member.requestId, UploadSource(file.name, file.mime, bytes, file.isImage, file.id)) {
                onProgress(((index + it) / attachments.size).toFloat())
            }
            check(id == file.id) { file.name }
            draft.recordUpload(id)
            uploads[file.id] = id to file.isImage
        }
    }

    // Once the engine has written the outbox, keep the correlation even if the page closes.
    fun track(key: SubmissionKey) {
        onSubmitted(key)
        draft.track(this.state, key, revision)
    }
    val key = withContext(NonCancellable) {
        val live = stateOfMember(member) ?: return@withContext null
        if (!canSubmit() || live.state != RequestState.Pending || live.replyMode != member.replyMode) return@withContext null
        val id = try {
            when {
                confirm != null -> {
                    if (confirm.expiresAt > 0 && System.currentTimeMillis() >= confirm.expiresAt) return@withContext null
                    submitConfirm(
                        member.macId, member.requestId,
                        wireIndex = choice.takeUnless { action.dismiss },
                        dismiss = action.dismiss,
                        input = input.trim().takeIf {
                            !action.dismiss && it.isNotEmpty() && RequestComposerLogic.isConfirmInputVisible(confirm, choice)
                        },
                    )
                }
                action.cancel -> submitAnswer(
                    member.macId, member.requestId, RequestComposerLogic.answerActionForCancel(note),
                    if (note) RequestComposerLogic.noteSubmitAnswers(ask, "") else emptyList(),
                )
                else -> {
                    val answers = if (note) {
                        val reply = items.single()
                        if (reply.attachments.isEmpty()) RequestComposerLogic.noteSubmitAnswers(ask, reply.text)
                        else listOf(AnswerItem(
                            q = 0, text = reply.text.trim().ifEmpty { null },
                            images = reply.attachments.filter { it.isImage }.map { uploads.getValue(it.id).first },
                            files = reply.attachments.filterNot { it.isImage }.map { uploads.getValue(it.id).first },
                        ))
                    } else {
                        RequestComposerLogic.buildAnswerItems(checkNotNull(ask).questions, items, uploads)
                    }
                    submitAnswer(
                        member.macId, member.requestId, AnswerSubmit.ACTION_SEND, answers,
                        todoIds = state.selectedTodoIds.toList(),
                        directive = directive?.wire.takeUnless { note },
                        annotations = state.annotations.sortedBy { it.start }.map { it.toWireItem() },
                        attachmentAnnotations = RequestComposerLogic.buildAttachmentAnnotationGroups(
                            state.attachmentAnnotations, items, uploads,
                        ),
                        wake = wake,
                    )
                }
            }
        } catch (error: Exception) {
            stateOfMember(member)?.state?.submissionId?.let {
                track(SubmissionKey(member.macId, member.requestId, it))
            }
            throw error
        }
        SubmissionKey(member.macId, member.requestId, id).also(::track)
    } ?: return false
    this.state.first { it.submissions[key] != SubmissionVerdict.Pending }
    return submissionVerdict(key.macId, key.requestId, key.clientMsgId) == SubmissionVerdict.Accepted
}

private fun RemoteBackend.stateOfMember(member: InboxItem) = state.value.inbox.firstOrNull { it.id == member.id }
