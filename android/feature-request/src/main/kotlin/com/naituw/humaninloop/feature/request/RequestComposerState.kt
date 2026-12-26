package com.naituw.humaninloop.feature.request

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.EndedRequestBanner
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.engine.TodosUiState
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.HtmlAnnotationEntry as ProtocolHtmlEntry
import com.naituw.humaninloop.protocol.HtmlAnnotationKind as ProtocolHtmlKind
import com.naituw.humaninloop.protocol.HtmlAreaElement as ProtocolHtmlAreaElement
import com.naituw.humaninloop.protocol.HtmlRect as ProtocolHtmlRect
import com.naituw.humaninloop.protocol.HtmlViewport as ProtocolHtmlViewport
import com.naituw.humaninloop.protocol.ImageMark as ProtocolImageMark
import com.naituw.humaninloop.protocol.ImageMarkGeometry as ProtocolImageGeometry
import com.naituw.humaninloop.protocol.InlineRef
import com.naituw.humaninloop.protocol.NoteReplyMode
import com.naituw.humaninloop.protocol.PreviewLimits
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectId
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.store.Draft
import com.naituw.humaninloop.store.DraftAnnotation
import com.naituw.humaninloop.store.DraftAnswer
import com.naituw.humaninloop.store.DraftAttachment
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.webview.HtmlAnnotationEntry as WebHtmlEntry
import com.naituw.humaninloop.webview.HtmlAnnotationKind as WebHtmlKind
import com.naituw.humaninloop.webview.HtmlAreaElement as WebHtmlAreaElement
import com.naituw.humaninloop.webview.HtmlRect as WebHtmlRect
import com.naituw.humaninloop.webview.HtmlViewport as WebHtmlViewport
import com.naituw.humaninloop.webview.ImageMark as WebImageMark
import com.naituw.humaninloop.webview.ImageMarkGeometry as WebImageGeometry
import com.naituw.humaninloop.webview.WebNoteItem
import java.io.File
import java.util.Locale

/** Outgoing staged reply attachment prepared via `MediaAttachmentHelper`. */
data class StagedReplyAttachment(
    val id: String,
    val name: String,
    val mime: String,
    val size: Long,
    val isImage: Boolean,
    val localFile: File? = null,
    val bytes: ByteArray? = null,
    val marks: List<ProtocolImageMark> = emptyList(),
    val preparing: Boolean = false,
    val error: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is StagedReplyAttachment) return false
        return id == other.id &&
            name == other.name &&
            mime == other.mime &&
            size == other.size &&
            isImage == other.isImage &&
            localFile == other.localFile &&
            preparing == other.preparing && error == other.error &&
            marks == other.marks &&
            (bytes == null && other.bytes == null || bytes != null && other.bytes != null && bytes.contentEquals(other.bytes))
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + mime.hashCode()
        result = 31 * result + size.hashCode()
        result = 31 * result + isImage.hashCode()
        result = 31 * result + (localFile?.hashCode() ?: 0)
        result = 31 * result + (bytes?.contentHashCode() ?: 0)
        result = 31 * result + marks.hashCode()
        result = 31 * result + preparing.hashCode()
        result = 31 * result + (error?.hashCode() ?: 0)
        return result
    }
}

internal fun StagedReplyAttachment.readForSharing(): ByteArray =
    bytes ?: checkNotNull(localFile).readBytes()

/** Per-question draft state held by the composer. */
data class QuestionComposerItem(
    val selected: Set<Int> = emptySet(),
    val text: String = "",
    val attachments: List<StagedReplyAttachment> = emptyList(),
) {
    val isAnswered: Boolean
        get() = selected.isNotEmpty() || text.trim().isNotEmpty() || attachments.isNotEmpty()
}

/** Local message-body text annotation draft rendered in `WebMarkdownView` and sent on submit. */
data class MessageAnnotationDraft(
    val id: Int,
    val start: Int,
    val end: Int,
    val quote: String,
    val note: String,
) {
    fun toWebNoteItem(): WebNoteItem = WebNoteItem(id = id, start = start, end = end, quote = quote)
    fun toWireItem(): AnnotationItem = AnnotationItem(quote = quote, note = note)
    fun toDraftAnnotation(): DraftAnnotation = DraftAnnotation(id = id, start = start, end = end, quote = quote, note = note)
}

/** Primary action resolved for the smart `SendBar`. */
sealed interface SendBarPrimaryAction {
    /** Jump to the next unanswered question (`Next ↓`) with a brief `LandingFlash`. */
    data class NextQuestion(val targetIndex: Int) : SendBarPrimaryAction

    /** Submit the answer (optionally carrying an armed Away or Mute directive). */
    data class Send(val directive: AnswerDirectiveChoice?) : SendBarPrimaryAction
}

/** Structured counts shown in the destructive Cancel confirmation dialog. */
data class RequestDiscardCounts(
    val questionCount: Int,
    val noteCount: Int,
    val textAnswers: Int,
    val selectedOptions: Int,
    val savedAnnotations: Int,
    val selectedTodos: Int,
    val stagedFiles: Int,
    val armedDirectives: Int,
)

/** Attachment viewer routing bucket derived from MIME type and file extension. */
enum class AttachmentViewerKind {
    IMAGE,
    HTML,
    MARKDOWN,
    PDF,
    DIFF,
    CODE_OR_TEXT,
    EXTERNAL,
}

/**
 * Pure state-machine and validation logic for `RequestDetailScreen`, `SendBar`, `ConfirmCard`,
 * `EndedStateBanner`, and `DraftStore` persistence. Kept pure for fast JVM unit testing.
 */
object RequestComposerLogic {

    fun isQuestionAnswered(question: QuestionView, item: QuestionComposerItem): Boolean {
        val validSelection = item.selected.any { it in question.options.indices }
        return validSelection || item.text.trim().isNotEmpty() || item.attachments.isNotEmpty()
    }

    fun answeredCount(questions: List<QuestionView>, items: List<QuestionComposerItem>): Int {
        var count = 0
        for (idx in questions.indices) {
            val item = items.getOrNull(idx) ?: continue
            if (isQuestionAnswered(questions[idx], item)) count++
        }
        return count
    }

    /**
     * Returns the first question index lacking a valid option choice when `ask.selectOnly` is true,
     * or `null` when every select-only question has an option selected.
     */
    fun firstUnansweredSelectOnly(ask: AskView, items: List<QuestionComposerItem>): Int? {
        if (!ask.selectOnly) return null
        for (idx in ask.questions.indices) {
            val q = ask.questions[idx]
            val item = items.getOrNull(idx) ?: QuestionComposerItem()
            val hasOption = item.selected.any { it in q.options.indices }
            if (!hasOption) return idx
        }
        return null
    }

    /**
     * Implements iOS `QuestionNavigator`: given the currently focused/visible question index,
     * finds the next unanswered question strictly ahead (wrapping only if the user is not yet at
     * the final question and an earlier question was skipped). Returns `null` when ready to send.
     */
    fun nextUnansweredQuestionIndex(
        currentIndex: Int,
        questions: List<QuestionView>,
        items: List<QuestionComposerItem>,
    ): Int? {
        if (questions.size <= 1) return null
        val safeCurrent = currentIndex.coerceIn(0, questions.lastIndex)
        for (idx in (safeCurrent + 1) until questions.size) {
            val item = items.getOrNull(idx) ?: QuestionComposerItem()
            if (!isQuestionAnswered(questions[idx], item)) return idx
        }
        return null
    }

    /**
     * Resolves whether the smart `SendBar` shows `Next ↓` or `Send` (with optional Away/Mute mode):
     * - Multi-question asks show `Next ↓` while not yet at the last question and an unanswered
     *   question exists ahead (or the user scrolled back before the last question with remaining work).
     * - Once at the last question or all later questions are answered, transitions to `Send`.
     */
    fun resolveSendBarAction(
        questions: List<QuestionView>,
        items: List<QuestionComposerItem>,
        currentQuestionIndex: Int,
        reachedLastQuestion: Boolean,
        directive: AnswerDirectiveChoice?,
    ): SendBarPrimaryAction {
        if (questions.size > 1) {
            val nextAhead = nextUnansweredQuestionIndex(currentQuestionIndex, questions, items)
            if (nextAhead != null) {
                return SendBarPrimaryAction.NextQuestion(nextAhead)
            }
            if (!reachedLastQuestion && currentQuestionIndex < questions.lastIndex) {
                return SendBarPrimaryAction.NextQuestion(questions.lastIndex)
            }
        }
        return SendBarPrimaryAction.Send(directive)
    }

    /**
     * Validates whether a multi-question Ask request can be submitted.
     */
    fun canSubmitAsk(
        ask: AskView,
        items: List<QuestionComposerItem>,
        selectedTodoIds: Set<String>,
        annotations: List<MessageAnnotationDraft>,
        attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
        macOnline: Boolean,
    ): Boolean {
        if (!macOnline || !items.attachmentsReady()) return false
        if (ask.isNote) return true
        if (ask.selectOnly) {
            return (ask.listsTodoQueue && selectedTodoIds.isNotEmpty()) || firstUnansweredSelectOnly(ask, items) == null
        }
        if (ask.questions.isEmpty()) {
            return selectedTodoIds.isNotEmpty() ||
                annotations.isNotEmpty() ||
                attachmentAnnotations.values.any { it.itemCount > 0 }
        }
        val anyQuestionContent = answeredCount(ask.questions, items) > 0
        val anyExtras = selectedTodoIds.isNotEmpty() ||
            annotations.isNotEmpty() ||
            attachmentAnnotations.values.any { it.itemCount > 0 }
        return anyQuestionContent || anyExtras
    }

    /**
     * Returns true when a confirmation's conditional text input card should be displayed.
     */
    fun isConfirmInputVisible(confirm: ConfirmView, selectedWireIndex: Int?): Boolean {
        val input = confirm.input ?: return false
        if (input.visibleWhenIndices.isNotEmpty()) {
            return selectedWireIndex != null && selectedWireIndex in input.visibleWhenIndices
        }
        val target = input.visibleWhenIndex
        return target == null || selectedWireIndex == target
    }

    /**
     * Validates whether a Confirmation request can be submitted.
     */
    fun canSubmitConfirm(
        confirm: ConfirmView,
        selectedWireIndex: Int?,
        inputText: String,
        macOnline: Boolean,
        isExpired: Boolean,
    ): Boolean {
        if (!macOnline || isExpired) return false
        if (selectedWireIndex == null) return false
        if (confirm.choices.none { it.wireIndex == selectedWireIndex }) return false
        val input = confirm.input
        if (input != null && isConfirmInputVisible(confirm, selectedWireIndex)) {
            if (input.required && inputText.trim().isEmpty()) return false
            if (input.maxChars > 0 && inputText.length > input.maxChars) return false
        }
        return true
    }

    /**
     * Determines whether the pinned `EndedStateBanner` auto-advance countdown must pause and
     * switch to "Stay" so the user never loses focus or gets navigated away mid-interaction.
     */
    fun shouldPauseEndedCountdown(
        isTyping: Boolean,
        hasSheetOrDialogOpen: Boolean,
        isAnnotating: Boolean,
        banner: EndedRequestBanner?,
    ): Boolean {
        if (banner == null || banner.staying) return false
        return isTyping || hasSheetOrDialogOpen || isAnnotating
    }

    fun answerActionForCancel(isNote: Boolean): String =
        if (isNote) AnswerSubmit.ACTION_SEND else AnswerSubmit.ACTION_CANCEL

    /**
     * Builds the `answers` payload for acknowledging or replying to a note.
     * Matches iOS `AnswerComposer.noteSubmission`: carries reply text when present, or selects
     * option 0 ("Received") when acknowledging without text and option 0 exists on the note.
     */
    fun noteSubmitAnswers(ask: AskView?, replyText: String): List<AnswerItem> {
        val trimmed = replyText.trim()
        if (trimmed.isNotEmpty()) {
            return listOf(AnswerItem(q = 0, text = trimmed))
        }
        return if (ask?.questions?.firstOrNull()?.options?.isNotEmpty() == true) {
            listOf(AnswerItem(q = 0, sel = listOf(0)))
        } else {
            emptyList()
        }
    }

    /**
     * Inline project todos are fetched only when the Mac advertises both `todos` and `answerTodos`
     * capabilities and the current ask accepts todo picks.
     */
    fun shouldLoadInlineTodos(macCaps: Caps?, hasProject: Boolean, ask: AskView?): Boolean {
        if (macCaps?.todos != true || !macCaps.answerTodos || !hasProject || ask == null) return false
        return !ask.isNote && (!ask.selectOnly || ask.listsTodoQueue)
    }

    /**
     * Wire project ID sent to `todo.list.get` and `todo.op` (first 8 bytes of SHA-256 of project key).
     */
    fun inlineTodoProjectId(projectKey: String): String = TodoProjectId.of(projectKey)

    fun buildInlineTodoCompleteOp(
        projectKey: String,
        todoId: String,
        clientMsgId: String = Bytes.newMsgId(),
    ): TodoOperation = TodoOperation(
        clientMsgId = clientMsgId,
        id = inlineTodoProjectId(projectKey),
        op = TodoOperation.OP_COMPLETE,
        todoId = todoId,
    )

    fun buildInlineTodoRemoveOp(
        projectKey: String,
        todoId: String,
        clientMsgId: String = Bytes.newMsgId(),
    ): TodoOperation = TodoOperation(
        clientMsgId = clientMsgId,
        id = inlineTodoProjectId(projectKey),
        op = TodoOperation.OP_REMOVE,
        todoId = todoId,
    )

    fun buildInlineTodoAddOp(
        projectKey: String,
        text: String,
        clientMsgId: String = Bytes.newMsgId(),
    ): TodoOperation = TodoOperation(
        clientMsgId = clientMsgId,
        id = inlineTodoProjectId(projectKey),
        op = TodoOperation.OP_ADD,
        text = text,
    )

    fun toggleOptionSelection(
        current: Set<Int>,
        optionIndex: Int,
        singleSelect: Boolean,
    ): Set<Int> {
        return if (singleSelect) {
            if (optionIndex in current) emptySet() else setOf(optionIndex)
        } else {
            if (optionIndex in current) current - optionIndex else current + optionIndex
        }
    }

    fun totalAnnotationCount(
        messageAnnotations: List<MessageAnnotationDraft>,
        attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
        stagedReplyAttachments: List<StagedReplyAttachment>,
    ): Int {
        val attachmentCount = attachmentAnnotations.values.sumOf { it.itemCount }
        val replyMarksCount = stagedReplyAttachments.sumOf { it.marks.size }
        return messageAnnotations.size + attachmentCount + replyMarksCount
    }

    fun buildDiscardCounts(
        row: RequestPageRow,
        questionItems: List<QuestionComposerItem>,
        noteReplies: Map<String, String>,
        annotations: List<MessageAnnotationDraft>,
        attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
        selectedTodoIds: Set<String>,
        directive: AnswerDirectiveChoice?,
    ): RequestDiscardCounts {
        val textAnswers = questionItems.count { it.text.trim().isNotEmpty() } +
            noteReplies.values.count { it.trim().isNotEmpty() }
        val selectedOptions = questionItems.sumOf { it.selected.size }
        val stagedFiles = questionItems.sumOf { it.attachments.size }
        val savedAnnotations = totalAnnotationCount(
            annotations,
            attachmentAnnotations,
            questionItems.flatMap { it.attachments },
        )
        return RequestDiscardCounts(
            questionCount = if (row.question != null) 1 else 0,
            noteCount = row.notes.size,
            textAnswers = textAnswers,
            selectedOptions = selectedOptions,
            savedAnnotations = savedAnnotations,
            selectedTodos = selectedTodoIds.size,
            stagedFiles = stagedFiles,
            armedDirectives = if (directive != null) 1 else 0,
        )
    }

    fun classifyAttachment(asset: AssetRef): AttachmentViewerKind {
        if (asset.tooLarge || asset.size > PreviewLimits.SOURCE_BYTES) return AttachmentViewerKind.EXTERNAL
        val mime = asset.mime.lowercase(Locale.ROOT)
        val ext = asset.name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            asset.isImage || mime.startsWith("image/") -> AttachmentViewerKind.IMAGE
            mime == "application/pdf" || ext == "pdf" -> AttachmentViewerKind.PDF
            mime == "text/html" || ext == "html" || ext == "htm" -> AttachmentViewerKind.HTML
            mime == "text/markdown" || ext == "md" || ext == "markdown" || ext == "mdx" -> AttachmentViewerKind.MARKDOWN
            mime == "text/x-diff" || mime == "text/x-patch" || ext == "diff" || ext == "patch" -> AttachmentViewerKind.DIFF
            mime.startsWith("text/") || ext in TEXT_EXTENSIONS -> AttachmentViewerKind.CODE_OR_TEXT
            else -> AttachmentViewerKind.EXTERNAL
        }
    }

    fun previewLimitsKindFor(viewerKind: AttachmentViewerKind): PreviewLimits.Kind? = when (viewerKind) {
        AttachmentViewerKind.HTML -> PreviewLimits.Kind.HTML
        AttachmentViewerKind.MARKDOWN -> PreviewLimits.Kind.MARKDOWN
        AttachmentViewerKind.DIFF -> PreviewLimits.Kind.DIFF
        AttachmentViewerKind.CODE_OR_TEXT -> PreviewLimits.Kind.TEXT
        AttachmentViewerKind.IMAGE, AttachmentViewerKind.PDF, AttachmentViewerKind.EXTERNAL -> null
    }

    fun buildAnswerItems(
        questions: List<QuestionView>,
        items: List<QuestionComposerItem>,
        uploadedIdsByAttachmentId: Map<String, Pair<String, Boolean>>,
    ): List<AnswerItem> {
        return questions.indices.map { idx ->
            val item = items.getOrNull(idx) ?: QuestionComposerItem()
            val images = mutableListOf<String>()
            val files = mutableListOf<String>()
            for (att in item.attachments) {
                val uploaded = checkNotNull(uploadedIdsByAttachmentId[att.id]) { "Missing upload for ${att.name}" }
                if (uploaded.second) images.add(uploaded.first) else files.add(uploaded.first)
            }
            AnswerItem(
                q = idx,
                sel = item.selected.sorted(),
                text = item.text.trim().takeIf { it.isNotEmpty() },
                images = images,
                files = files,
            )
        }
    }

    fun buildAttachmentAnnotationGroups(
        incomingGroups: Map<String, AttachmentAnnotationGroup>,
        questionItems: List<QuestionComposerItem>,
        uploadedIdsByAttachmentId: Map<String, Pair<String, Boolean>>,
    ): List<AttachmentAnnotationGroup> {
        val result = incomingGroups.values.filter { it.itemCount > 0 }.toMutableList()
        questionItems.forEachIndexed { qIdx, item ->
            var imgIdx = 0
            for (att in item.attachments) {
                if (!att.isImage) continue
                if (att.marks.isNotEmpty()) {
                    val uploadId = uploadedIdsByAttachmentId[att.id]?.first
                    result.add(
                        AttachmentAnnotationGroup.Image(
                            target = AttachmentAnnotationTarget.ReplyImage(
                                questionIndex = qIdx,
                                imageIndex = imgIdx,
                                imageId = att.id,
                                uploadId = uploadId,
                                filename = att.name,
                            ),
                            marks = att.marks,
                        ),
                    )
                }
                imgIdx++
            }
        }
        return result
    }

    fun saveDraftToStore(
        draftStore: DraftStore,
        requestKey: String,
        items: List<QuestionComposerItem>,
        selectedTodoIds: Set<String>,
        annotations: List<MessageAnnotationDraft>,
        attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
    ) {
        val filesDir = draftStore.draftFiles(requestKey)
        val draftAnswers = items.map { q ->
            // Keep missing files visible after recreation. A reply must not silently lose a slot.
            val persistedAtts = q.attachments.map { att ->
                val localName = "${att.id}_${att.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
                val targetFile = File(filesDir, localName)
                if (!att.preparing && att.error == null && (!targetFile.isFile || targetFile.length() != att.size)) {
                    filesDir.mkdirs()
                    when {
                        att.localFile != null -> att.localFile.copyTo(targetFile, overwrite = true)
                        att.bytes != null -> targetFile.writeBytes(att.bytes)
                        else -> error("Missing attachment file: ${att.name}")
                    }
                }
                DraftAttachment(
                    id = att.id,
                    name = att.name,
                    mime = att.mime,
                    size = att.size,
                    isImage = att.isImage,
                    localName = localName,
                )
            }
            DraftAnswer(
                selected = q.selected.sorted(),
                text = q.text,
                attachments = persistedAtts,
            )
        }
        val draft = Draft(
            answers = draftAnswers,
            todoIds = selectedTodoIds.toList(),
            annotations = annotations.map { it.toDraftAnnotation() },
            attachmentAnnotations = buildAttachmentAnnotationGroups(attachmentAnnotations, items, emptyMap()),
        )
        draftStore.saveDraftInBackground(draft.withStableUploadIds(), requestKey)
    }

    fun restoreDraftFromStore(
        draftStore: DraftStore,
        requestKey: String,
        questionCount: Int,
    ): RestoredDraftState? {
        val stored = draftStore.draft(requestKey) ?: return null
        val draft = stored.withStableUploadIds()
        if (draft !== stored) draftStore.saveDraftInBackground(draft, requestKey)
        if (draft.isEmpty) return null
        val filesDir = draftStore.draftFiles(requestKey)
        val replyMarksByImageId = HashMap<String, List<ProtocolImageMark>>()
        val incomingGroups = LinkedHashMap<String, AttachmentAnnotationGroup>()
        for (group in draft.attachmentAnnotations) {
            val target = group.target
            if (group is AttachmentAnnotationGroup.Image && target is AttachmentAnnotationTarget.ReplyImage && target.imageId != null) {
                replyMarksByImageId[target.imageId!!] = group.marks
            } else {
                incomingGroups[group.annotationKey] = group
            }
        }
        val items = (0 until questionCount.coerceAtLeast(draft.answers.size)).map { idx ->
            val ans = draft.answers.getOrNull(idx) ?: DraftAnswer()
            val atts = ans.attachments.map { att ->
                val file = File(filesDir, att.localName)
                StagedReplyAttachment(
                    error = if (file.isFile && file.length() == att.size) null else "",
                    id = att.id,
                    name = att.name,
                    mime = att.mime,
                    size = att.size,
                    isImage = att.isImage,
                    localFile = file,
                    marks = replyMarksByImageId[att.id].orEmpty(),
                )
            }
            QuestionComposerItem(
                selected = ans.selected.toSet(),
                text = ans.text,
                attachments = atts,
            )
        }
        val annotations = draft.annotations.map {
            MessageAnnotationDraft(id = it.id, start = it.start, end = it.end, quote = it.quote, note = it.note)
        }
        return RestoredDraftState(
            items = items,
            selectedTodoIds = draft.todoIds.toSet(),
            annotations = annotations,
            attachmentAnnotations = incomingGroups,
        )
    }

    private val TEXT_EXTENSIONS = setOf(
        "txt", "log", "json", "yaml", "yml", "toml", "xml", "csv", "tsv", "ini", "cfg", "conf",
        "kt", "kts", "java", "swift", "rs", "ts", "tsx", "js", "jsx", "mjs", "cjs", "py", "rb",
        "go", "c", "h", "cpp", "hpp", "cc", "cs", "php", "sh", "bash", "zsh", "sql", "css",
        "scss", "less", "gradle", "properties", "dockerfile", "makefile", "env", "gitignore",
    )
}

data class RestoredDraftState(
    val items: List<QuestionComposerItem>,
    val selectedTodoIds: Set<String>,
    val annotations: List<MessageAnnotationDraft>,
    val attachmentAnnotations: Map<String, AttachmentAnnotationGroup>,
)

// ---- Protocol <-> WebView Annotation Model Mappers ----

internal fun ProtocolImageMark.toWebMark(): WebImageMark = WebImageMark(
    number = number,
    geometry = when (val g = geometry) {
        is ProtocolImageGeometry.Box -> WebImageGeometry.Box(g.x, g.y, g.w, g.h)
        is ProtocolImageGeometry.Arrow -> WebImageGeometry.Arrow(g.x1, g.y1, g.x2, g.y2)
        is ProtocolImageGeometry.Pin -> WebImageGeometry.Pin(g.x, g.y)
    },
    note = note,
)

internal fun WebImageGeometry.toProtocolGeometry(): ProtocolImageGeometry = when (this) {
    is WebImageGeometry.Box -> ProtocolImageGeometry.Box(x, y, w, h)
    is WebImageGeometry.Arrow -> ProtocolImageGeometry.Arrow(x1, y1, x2, y2)
    is WebImageGeometry.Pin -> ProtocolImageGeometry.Pin(x, y)
}

internal fun ProtocolHtmlEntry.toWebHtmlEntry(viewport: ProtocolHtmlViewport?): WebHtmlEntry = WebHtmlEntry(
    number = number,
    payload = when (val p = payload) {
        is ProtocolHtmlKind.Element -> WebHtmlKind.Element(
            label = p.label,
            selector = p.selector,
            htmlSnippet = p.htmlSnippet,
            bbox = WebHtmlRect(p.bbox.x, p.bbox.y, p.bbox.w, p.bbox.h),
        )
        is ProtocolHtmlKind.Area -> WebHtmlKind.Area(
            bbox = WebHtmlRect(p.bbox.x, p.bbox.y, p.bbox.w, p.bbox.h),
            container = p.container,
            elements = p.elements.map { WebHtmlAreaElement(it.label, it.selector) },
            totalElements = p.totalElements,
        )
        is ProtocolHtmlKind.Text -> WebHtmlKind.Text(
            quote = p.quote,
            prefix = p.prefix,
            suffix = p.suffix,
            label = p.label,
            selector = p.selector,
            bbox = p.bbox?.let { WebHtmlRect(it.x, it.y, it.w, it.h) },
        )
    },
    note = note,
    viewport = viewport?.let { WebHtmlViewport(it.width, it.height) },
)

internal fun WebHtmlKind.toProtocolHtmlKind(): ProtocolHtmlKind = when (this) {
    is WebHtmlKind.Element -> ProtocolHtmlKind.Element(
        label = label,
        selector = selector,
        htmlSnippet = htmlSnippet,
        bbox = ProtocolHtmlRect(bbox.x, bbox.y, bbox.w, bbox.h),
    )
    is WebHtmlKind.Area -> ProtocolHtmlKind.Area(
        bbox = ProtocolHtmlRect(bbox.x, bbox.y, bbox.w, bbox.h),
        container = container,
        elements = elements.map { ProtocolHtmlAreaElement(it.label, it.selector) },
        totalElements = totalElements,
    )
    is WebHtmlKind.Text -> ProtocolHtmlKind.Text(
        quote = quote,
        prefix = prefix,
        suffix = suffix,
        label = label,
        selector = selector,
        bbox = bbox?.let { ProtocolHtmlRect(it.x, it.y, it.w, it.h) },
    )
}

internal fun WebHtmlViewport.toProtocolViewport(): ProtocolHtmlViewport =
    ProtocolHtmlViewport(width = width, height = height)

internal fun formatByteSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

internal fun formatCompactTokens(tokens: Long): String {
    if (tokens >= 1_000_000L) return String.format(Locale.US, "%.1fM", tokens / 1_000_000.0)
    if (tokens >= 1_000L) return String.format(Locale.US, "%.1fk", tokens / 1_000.0)
    return tokens.toString()
}

internal const val MAX_MESSAGE_ANNOTATIONS: Int = Wire.MAX_ANNOTATIONS
internal const val MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET: Int = Wire.MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET
internal const val MAX_TOTAL_ANNOTATIONS: Int = Wire.MAX_TOTAL_ANNOTATIONS
internal const val MAX_REPLY_ATTACHMENTS: Int = Wire.MAX_REPLY_ATTACHMENTS
internal const val MAX_NOTE_CHARS: Int = Wire.MAX_NOTE_CHARS

internal fun List<QuestionComposerItem>.remainingAttachmentSlots(): Int =
    (MAX_REPLY_ATTACHMENTS - sumOf { it.attachments.size }).coerceAtLeast(0)

internal fun List<QuestionComposerItem>.attachmentsReady(): Boolean =
    sumOf { it.attachments.size } <= MAX_REPLY_ATTACHMENTS &&
        all { item -> item.attachments.all { !it.preparing && it.error == null } }

internal fun List<QuestionComposerItem>.afterTodoSelection(single: Boolean): List<QuestionComposerItem> =
    if (single) map { it.copy(selected = emptySet()) } else this

internal fun Set<String>.afterOptionSelection(single: Boolean): Set<String> = if (single) emptySet() else this

internal fun TodosUiState.inlineTodos(macId: String, projectId: String): List<TodoItem> =
    listsByKey[TodosStore.key(macId, projectId)]?.takeIf { it.found }?.pending.orEmpty()

// The daemon deliberately clears the legacy annotatable flag on asynchronous notes.
internal fun AskView.canAnnotate(caps: Caps?, mode: NoteReplyMode): Boolean =
    if (isNote) mode != NoteReplyMode.OFF && caps?.notes == true && caps.annotations else annotatable

private val documentScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

internal fun documentLinkKey(href: String, projectFileLinks: Boolean): String? {
    val path = href.trim()
    if (path.isEmpty() || path.first() in "~\\?#" || documentScheme.containsMatchIn(path)) return null
    if (path.startsWith("/") && (!projectFileLinks || path.startsWith("//"))) return null
    return InlineRef.normalize(path)?.refKey
}

internal fun AskView.availableReplies(items: List<QuestionComposerItem>, local: List<String>): List<String> {
    if (selectOnly || isNote || questions.indices.none { items.getOrNull(it)?.isAnswered == false }) return emptyList()
    return (quickReplies + local).map { it.trim() }.filter { it.isNotEmpty() && it.length <= Wire.MAX_ANSWER_TEXT_CHARS }.distinct()
}

internal val AttachmentAnnotationGroup.annotationKey: String
    get() = when (this) {
        is AttachmentAnnotationGroup.Html -> "html:${target.stableKey}"
        is AttachmentAnnotationGroup.Text -> "text:${target.stableKey}"
        is AttachmentAnnotationGroup.Image -> "image:${target.stableKey}"
    }

internal fun Map<String, AttachmentAnnotationGroup>.countForAsset(id: String): Int =
    values.sumOf { if (it.target.stableKey == "att:asset:$id") it.itemCount else 0 }

private fun Draft.withStableUploadIds(): Draft {
    val ids = answers.flatMap { it.attachments }.filterNot { Bytes.isValidId(it.id) }.associate { it.id to Bytes.newId() }
    if (ids.isEmpty()) return this
    return copy(
        answers = answers.map { answer ->
            answer.copy(attachments = answer.attachments.map { it.copy(id = ids[it.id] ?: it.id) })
        },
        attachmentAnnotations = attachmentAnnotations.map { group ->
            val target = group.target as? AttachmentAnnotationTarget.ReplyImage
            if (group is AttachmentAnnotationGroup.Image && target != null && target.imageId in ids) {
                group.copy(target = target.copy(imageId = ids[target.imageId]))
            } else group
        },
    )
}

internal fun AttachmentAnnotationGroup.withNote(index: Int, note: String?): AttachmentAnnotationGroup = when (this) {
    is AttachmentAnnotationGroup.Text -> copy(entries = entries.mapIndexedNotNull { i, entry ->
        if (i != index) entry else note?.let { entry.copy(note = it) }
    })
    is AttachmentAnnotationGroup.Image -> copy(marks = marks.mapIndexedNotNull { i, mark ->
        if (i != index) mark else note?.let { mark.copy(note = it) }
    }.mapIndexed { i, mark -> mark.copy(number = i + 1) })
    is AttachmentAnnotationGroup.Html -> copy(entries = entries.mapIndexedNotNull { i, entry ->
        if (i != index) entry else note?.let { entry.copy(note = it) }
    }.mapIndexed { i, entry -> entry.copy(number = i + 1) })
}

internal fun WebImageMark.toWireMark() = ProtocolImageMark(number, geometry.toProtocolGeometry(), note)
