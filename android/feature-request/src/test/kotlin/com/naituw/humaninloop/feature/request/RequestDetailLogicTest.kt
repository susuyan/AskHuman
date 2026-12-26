package com.naituw.humaninloop.feature.request

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.EndedRequestBanner
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SentReceipt
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AttachmentAnnotationTarget
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ConfirmChoiceView
import com.naituw.humaninloop.protocol.ConfirmDetailView
import com.naituw.humaninloop.protocol.ConfirmInputView
import com.naituw.humaninloop.protocol.ConfirmView
import com.naituw.humaninloop.protocol.ImageMark as ProtocolImageMark
import com.naituw.humaninloop.protocol.ImageMarkGeometry as ProtocolImageGeometry
import com.naituw.humaninloop.protocol.InlineAssetRef
import com.naituw.humaninloop.protocol.InlineAssetStatus
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.OptionView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectId
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.webview.InlineAssetClickEvent
import java.io.File
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RequestDetailLogicTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleQuestions(count: Int): List<QuestionView> = (0 until count).map { idx ->
        QuestionView(
            text = "Question ${idx + 1}",
            options = listOf(
                OptionView(text = "Option A", recommended = idx == 0),
                OptionView(text = "Option B", recommended = false),
            ),
        )
    }

    @Test
    fun sendBarSkipsAlreadyAnsweredQuestionsAndTransitionsToSend() {
        val questions = sampleQuestions(4)
        // Q0 focused, Q1 already answered, Q2 unanswered, Q3 unanswered -> skips Q1, lands on Q2!
        val items = listOf(
            QuestionComposerItem(selected = setOf(0)),
            QuestionComposerItem(text = "Already answered"),
            QuestionComposerItem(),
            QuestionComposerItem(),
        )

        val action1 = RequestComposerLogic.resolveSendBarAction(
            questions = questions,
            items = items,
            currentQuestionIndex = 0,
            reachedLastQuestion = false,
            directive = null,
        )
        assertEquals(SendBarPrimaryAction.NextQuestion(2), action1)

        // From Q2, Q3 is unanswered -> lands on Q3
        val action2 = RequestComposerLogic.resolveSendBarAction(
            questions = questions,
            items = items,
            currentQuestionIndex = 2,
            reachedLastQuestion = false,
            directive = null,
        )
        assertEquals(SendBarPrimaryAction.NextQuestion(3), action2)

        // At Q3 (last question) -> transitions to Send carrying armed Away directive
        val action3 = RequestComposerLogic.resolveSendBarAction(
            questions = questions,
            items = items,
            currentQuestionIndex = 3,
            reachedLastQuestion = true,
            directive = AnswerDirectiveChoice.Away,
        )
        assertEquals(SendBarPrimaryAction.Send(AnswerDirectiveChoice.Away), action3)

        // Even from Q0, once all later questions are answered AND last question was reached -> Send
        val allAnswered = questions.indices.map { QuestionComposerItem(selected = setOf(0)) }
        val action4 = RequestComposerLogic.resolveSendBarAction(
            questions = questions,
            items = allAnswered,
            currentQuestionIndex = 0,
            reachedLastQuestion = true,
            directive = AnswerDirectiveChoice.Mute,
        )
        assertEquals(SendBarPrimaryAction.Send(AnswerDirectiveChoice.Mute), action4)

        // Single-question ask always shows Send immediately
        val singleAction = RequestComposerLogic.resolveSendBarAction(
            questions = sampleQuestions(1),
            items = listOf(QuestionComposerItem()),
            currentQuestionIndex = 0,
            reachedLastQuestion = true,
            directive = null,
        )
        assertEquals(SendBarPrimaryAction.Send(null), singleAction)
    }

    @Test
    fun endedStateBannerPausesCountdownWhenTypingOrModalOpen() {
        val activeBanner = EndedRequestBanner(
            macId = "mac1",
            requestId = "req1",
            outcome = HistoryOutcome.ANSWERED_ELSEWHERE,
            answeredBy = "popup",
            remainingSecs = 2,
            staying = false,
        )

        assertFalse(
            RequestComposerLogic.shouldPauseEndedCountdown(
                isTyping = false,
                hasSheetOrDialogOpen = false,
                isAnnotating = false,
                banner = activeBanner,
            ),
        )
        assertTrue(
            RequestComposerLogic.shouldPauseEndedCountdown(
                isTyping = true,
                hasSheetOrDialogOpen = false,
                isAnnotating = false,
                banner = activeBanner,
            ),
        )
        assertTrue(
            RequestComposerLogic.shouldPauseEndedCountdown(
                isTyping = false,
                hasSheetOrDialogOpen = true,
                isAnnotating = false,
                banner = activeBanner,
            ),
        )
        assertTrue(
            RequestComposerLogic.shouldPauseEndedCountdown(
                isTyping = false,
                hasSheetOrDialogOpen = false,
                isAnnotating = true,
                banner = activeBanner,
            ),
        )

        // Already staying -> does not re-trigger pause
        assertFalse(
            RequestComposerLogic.shouldPauseEndedCountdown(
                isTyping = true,
                hasSheetOrDialogOpen = true,
                isAnnotating = true,
                banner = activeBanner.copy(staying = true),
            ),
        )
        assertFalse(
            RequestComposerLogic.shouldPauseEndedCountdown(
                isTyping = true,
                hasSheetOrDialogOpen = false,
                isAnnotating = false,
                banner = null,
            ),
        )
    }

    @Test
    fun multiQuestionSelectOnlyAndFreeformComposerValidation() {
        val questions = sampleQuestions(2)
        val selectOnlyAsk = AskView(
            isMarkdown = true,
            message = MessageView("Pick one for each", emptyList()),
            questions = questions,
            selectOnly = true,
            single = true,
        )

        // Missing Q1 option -> blocked and reports index 1
        val partial = listOf(
            QuestionComposerItem(selected = setOf(0)),
            QuestionComposerItem(text = "Typed text doesn't satisfy selectOnly"),
        )
        assertEquals(1, RequestComposerLogic.firstUnansweredSelectOnly(selectOnlyAsk, partial))
        assertFalse(
            RequestComposerLogic.canSubmitAsk(
                ask = selectOnlyAsk,
                items = partial,
                selectedTodoIds = emptySet(),
                annotations = emptyList(),
                attachmentAnnotations = emptyMap(),
                macOnline = true,
            ),
        )

        // Both options picked -> valid when online, blocked when offline
        val complete = listOf(
            QuestionComposerItem(selected = setOf(0)),
            QuestionComposerItem(selected = setOf(1)),
        )
        assertNull(RequestComposerLogic.firstUnansweredSelectOnly(selectOnlyAsk, complete))
        assertTrue(
            RequestComposerLogic.canSubmitAsk(
                ask = selectOnlyAsk,
                items = complete,
                selectedTodoIds = emptySet(),
                annotations = emptyList(),
                attachmentAnnotations = emptyMap(),
                macOnline = true,
            ),
        )
        assertFalse(
            RequestComposerLogic.canSubmitAsk(
                ask = selectOnlyAsk,
                items = complete,
                selectedTodoIds = emptySet(),
                annotations = emptyList(),
                attachmentAnnotations = emptyMap(),
                macOnline = false,
            ),
        )

        // Freeform ask allows submission with only annotations or todos attached
        val freeformAsk = selectOnlyAsk.copy(selectOnly = false, single = false)
        val emptyItems = listOf(QuestionComposerItem(), QuestionComposerItem())
        assertFalse(
            RequestComposerLogic.canSubmitAsk(
                ask = freeformAsk,
                items = emptyItems,
                selectedTodoIds = emptySet(),
                annotations = emptyList(),
                attachmentAnnotations = emptyMap(),
                macOnline = true,
            ),
        )
        assertTrue(
            RequestComposerLogic.canSubmitAsk(
                ask = freeformAsk,
                items = emptyItems,
                selectedTodoIds = emptySet(),
                annotations = listOf(MessageAnnotationDraft(1, 0, 4, "Pick", "Clarify")),
                attachmentAnnotations = emptyMap(),
                macOnline = true,
            ),
        )
        assertTrue(
            RequestComposerLogic.canSubmitAsk(
                ask = freeformAsk,
                items = emptyItems,
                selectedTodoIds = setOf("todo_1"),
                annotations = emptyList(),
                attachmentAnnotations = emptyMap(),
                macOnline = true,
            ),
        )
    }

    @Test
    fun confirmRequestValidationRespectsConditionalRequiredInputAndExpiry() {
        val confirm = ConfirmView(
            title = "Approve deployment?",
            context = emptyList(),
            detail = ConfirmDetailView(summary = "Release v2", bodyMd = "**Release v2**"),
            choices = listOf(
                ConfirmChoiceView(wireIndex = 0, label = "Allow", description = "", role = "primary", recommended = true),
                ConfirmChoiceView(wireIndex = 1, label = "Deny", description = "", role = "destructive", recommended = false),
            ),
            defaultIndex = null,
            input = ConfirmInputView(
                id = "reason",
                label = "Reason",
                placeholder = "Why?",
                maxChars = 20,
                visibleWhenIndex = 1,
                required = true,
            ),
            submitLabel = "Submit",
            expiresAt = 9_999_999_999_999L,
        )

        assertFalse(RequestComposerLogic.isConfirmInputVisible(confirm, 0))
        assertTrue(RequestComposerLogic.isConfirmInputVisible(confirm, 1))

        // Choice 0 does not require input -> valid
        assertTrue(RequestComposerLogic.canSubmitConfirm(confirm, 0, "", macOnline = true, isExpired = false))
        // Choice 1 requires non-empty input <= 20 chars
        assertFalse(RequestComposerLogic.canSubmitConfirm(confirm, 1, "   ", macOnline = true, isExpired = false))
        assertTrue(RequestComposerLogic.canSubmitConfirm(confirm, 1, "Need tests", macOnline = true, isExpired = false))
        assertFalse(RequestComposerLogic.canSubmitConfirm(confirm, 1, "123456789012345678901", macOnline = true, isExpired = false))
        // Expired or offline -> blocked
        assertFalse(RequestComposerLogic.canSubmitConfirm(confirm, 0, "", macOnline = true, isExpired = true))
        assertFalse(RequestComposerLogic.canSubmitConfirm(confirm, 0, "", macOnline = false, isExpired = false))
    }

    @Test
    fun draftStoreSaveAndRestorePreservesAnswersAttachmentsAndAnnotations() {
        val root = tempFolder.newFolder("drafts-test")
        val store = DraftStore(root)
        val key = "mac1|req42"
        val sampleImgBytes = byteArrayOf(1, 2, 3, 4, 5)
        val att = StagedReplyAttachment(
            id = "att1",
            name = "screen.jpg",
            mime = "image/jpeg",
            size = sampleImgBytes.size.toLong(),
            isImage = true,
            bytes = sampleImgBytes,
        )
        val items = listOf(
            QuestionComposerItem(selected = setOf(1), text = "Looks good", attachments = listOf(att)),
            QuestionComposerItem(text = "Second answer"),
        )
        val notes = listOf(MessageAnnotationDraft(id = 1, start = 5, end = 12, quote = "snippet", note = "Fix typo"))
        val attAnnotations = mapOf(
            "att:asset:a1" to AttachmentAnnotationGroup.Image(
                target = AttachmentAnnotationTarget.Attachment(assetId = "a1", name = "a1.png"),
                marks = listOf(ProtocolImageMark(1, ProtocolImageGeometry.Pin(0.5, 0.5), "Check here")),
            ),
        )

        RequestComposerLogic.saveDraftToStore(
            draftStore = store,
            requestKey = key,
            items = items,
            selectedTodoIds = setOf("t1", "t2"),
            annotations = notes,
            attachmentAnnotations = attAnnotations,
        )
        store.flush()

        val restored = RequestComposerLogic.restoreDraftFromStore(store, key, questionCount = 2)
        assertNotNull(restored)
        assertEquals(setOf(1), restored!!.items[0].selected)
        assertEquals("Looks good", restored.items[0].text)
        assertEquals(1, restored.items[0].attachments.size)
        assertEquals("screen.jpg", restored.items[0].attachments[0].name)
        assertTrue(restored.items[0].attachments[0].localFile?.isFile == true)
        assertEquals("Second answer", restored.items[1].text)
        assertEquals(setOf("t1", "t2"), restored.selectedTodoIds)
        assertEquals(1, restored.annotations.size)
        assertEquals("Fix typo", restored.annotations[0].note)
        assertEquals(1, restored.attachmentAnnotations.size)
    }

    @Test
    fun attachmentClassificationRoutesAllKindsAndOversizedToExternal() {
        fun asset(name: String, mime: String, isImage: Boolean = false, size: Long = 1024L, tooLarge: Boolean = false) =
            AssetRef(assetId = "id", name = name, size = size, mime = mime, isImage = isImage, tooLarge = tooLarge)

        assertEquals(AttachmentViewerKind.IMAGE, RequestComposerLogic.classifyAttachment(asset("a.png", "image/png", isImage = true)))
        assertEquals(AttachmentViewerKind.HTML, RequestComposerLogic.classifyAttachment(asset("report.html", "text/html")))
        assertEquals(AttachmentViewerKind.MARKDOWN, RequestComposerLogic.classifyAttachment(asset("README.md", "text/markdown")))
        assertEquals(AttachmentViewerKind.PDF, RequestComposerLogic.classifyAttachment(asset("spec.pdf", "application/pdf")))
        assertEquals(AttachmentViewerKind.DIFF, RequestComposerLogic.classifyAttachment(asset("changes.diff", "text/plain")))
        assertEquals(AttachmentViewerKind.CODE_OR_TEXT, RequestComposerLogic.classifyAttachment(asset("Main.kt", "application/octet-stream")))
        assertEquals(AttachmentViewerKind.EXTERNAL, RequestComposerLogic.classifyAttachment(asset("archive.zip", "application/zip")))
        assertEquals(
            AttachmentViewerKind.EXTERNAL,
            RequestComposerLogic.classifyAttachment(asset("huge.png", "image/png", isImage = true, tooLarge = true)),
        )
    }

    @Test
    fun buildRequestInlineFilesConfigWiresInlineMapImagesAndOpenCallbacks() {
        val thumbBytes = byteArrayOf(10, 20, 30, 40)
        val thumbB64 = Base64.getEncoder().encodeToString(thumbBytes)
        val imgAsset = AssetRef(
            assetId = "img_inline_1",
            name = "diagram.png",
            size = 2048L,
            mime = "image/png",
            isImage = true,
            thumb = thumbB64,
            projectFileLinks = true,
        )
        val docAsset = AssetRef(
            assetId = "doc_inline_2",
            name = "Main.kt",
            size = 512L,
            mime = "text/plain",
            isImage = false,
        )
        val inlineAssets = listOf(
            InlineAssetRef(
                refKeys = listOf("docs/diagram.png"),
                status = InlineAssetStatus.FILE,
                asset = imgAsset,
            ),
            InlineAssetRef(
                refKeys = listOf("src/Main.kt"),
                status = InlineAssetStatus.FILE,
                asset = docAsset,
            ),
            InlineAssetRef(
                refKeys = listOf("missing.txt"),
                status = InlineAssetStatus.MISSING,
                asset = null,
            ),
        )
        val annotations = mapOf(
            "att:asset:img_inline_1" to AttachmentAnnotationGroup.Image(
                target = AttachmentAnnotationTarget.Attachment(assetId = "img_inline_1", name = "diagram.png"),
                marks = listOf(ProtocolImageMark(1, ProtocolImageGeometry.Pin(0.3, 0.4), "Note")),
            ),
        )

        val previewFile = tempFolder.newFile("preview.png").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        var openedImage: AssetRef? = null
        var openedFile: AssetRef? = null
        var upgradedImage: AssetRef? = null

        val cfg = buildRequestInlineFilesConfig(
            inlineAssets = inlineAssets,
            fallbackAssets = emptyList(),
            attachmentAnnotations = annotations,
            previewFiles = emptyMap(),
            originalFiles = emptyMap(),
            onOpenImage = { openedImage = it },
            onOpenFile = { openedFile = it },
            onUpgradeImage = { upgradedImage = it },
        )

        assertTrue(cfg.attachmentLinks)
        assertTrue(cfg.projectFileLinks)
        assertTrue(cfg.inlineAutoUpgrade)
        assertEquals("file", cfg.inlineMap["docs/diagram.png"]?.status)
        assertEquals("img_inline_1", cfg.inlineMap["docs/diagram.png"]?.assetId)
        assertEquals(1, cfg.inlineMap["docs/diagram.png"]?.annotationCount)
        assertEquals(1, cfg.annotationCounts["docs/diagram.png"])
        assertEquals("missing", cfg.inlineMap["missing.txt"]?.status)

        // Resolves thumbnail bytes before preview/original is downloaded
        val fromThumb = cfg.resolveInlineImageBytes?.invoke("img_inline_1")
        assertNotNull(fromThumb)
        assertEquals("image/png", fromThumb!!.first)
        assertTrue(fromThumb.second.contentEquals(thumbBytes))

        // Requests upgrade when image is not yet cached locally
        cfg.onRequestInlineImageUpgrade?.invoke("img_inline_1")
        assertEquals("img_inline_1", upgradedImage?.assetId)

        // Prefers downloaded preview/original file bytes once cached
        val cfgCached = buildRequestInlineFilesConfig(
            inlineAssets = inlineAssets,
            fallbackAssets = emptyList(),
            attachmentAnnotations = annotations,
            previewFiles = mapOf("img_inline_1" to previewFile),
            originalFiles = emptyMap(),
            onOpenImage = { openedImage = it },
            onOpenFile = { openedFile = it },
            onUpgradeImage = { upgradedImage = it },
        )
        val fromPreview = cfgCached.resolveInlineImageBytes?.invoke("img_inline_1")
        assertNotNull(fromPreview)
        assertTrue(fromPreview!!.second.contentEquals(byteArrayOf(9, 8, 7)))

        // Routes inline taps to image gallery vs file viewer
        cfg.onOpenInlineAsset?.invoke(InlineAssetClickEvent(refKey = "docs/diagram.png", href = "docs/diagram.png"))
        assertEquals("img_inline_1", openedImage?.assetId)
        cfg.onOpenInlineAsset?.invoke(InlineAssetClickEvent(refKey = "src/Main.kt", href = "src/Main.kt#L10-L20"))
        assertEquals("doc_inline_2", openedFile?.assetId)
    }

    @Test
    fun sentReceiptMatchesAfterItemRemovedFromInboxAndOnFoldedSessionPage() {
        val confirmReceipt = SentReceipt(
            macId = "mac-1",
            requestId = "req-confirm",
            displayTitle = "Approve deployment",
            sentAtMs = 1_000L,
        )
        // Direct match via rowId even when primaryItem has already become null
        assertTrue(
            matchesSentReceiptForRow(
                rowId = InboxItem.key("mac-1", "req-confirm"),
                primaryItem = null,
                receipt = confirmReceipt,
            ),
        )

        // Folded session page where rowId is the anchor note, while primaryItem was the question
        val foldedQuestion = InboxItem(
            macId = "mac-1",
            macName = "Work Mac",
            requestId = "req-fold-q-1",
            summary = RequestSummary(
                id = "req-fold-q-1",
                kind = "ask",
                project = ProjectRef(key = "p1", name = "SampleApp"),
                agent = AgentRef(kind = "claude", label = "Claude"),
                sessionTitle = "Folded question",
                createdAt = 1_000L,
                preview = "Question preview",
                contentHash = "hash-1",
                size = 128L,
            ),
            view = null,
            receivedAtMs = 1_000L,
            unread = false,
            state = RequestState.Pending,
        )
        val foldedReceipt = SentReceipt(
            macId = "mac-1",
            requestId = "req-fold-q-1",
            displayTitle = "Folded question",
            sentAtMs = 1_500L,
        )
        assertTrue(
            matchesSentReceiptForRow(
                rowId = InboxItem.key("mac-1", "req-fold-note-1"),
                primaryItem = foldedQuestion,
                receipt = foldedReceipt,
            ),
        )

        // Unrelated receipt does not match
        assertFalse(
            matchesSentReceiptForRow(
                rowId = InboxItem.key("mac-1", "req-other"),
                primaryItem = foldedQuestion,
                receipt = confirmReceipt,
            ),
        )
    }

    @Test
    fun requestWireVerbsAndInlineTodoOpsMatchRustGatewayContract() {
        // Cancel action sends "send" for notes and "cancel" for normal questions (never "submit").
        assertEquals(AnswerSubmit.ACTION_SEND, RequestComposerLogic.answerActionForCancel(isNote = true))
        assertEquals(AnswerSubmit.ACTION_CANCEL, RequestComposerLogic.answerActionForCancel(isNote = false))
        assertTrue(RequestComposerLogic.answerActionForCancel(true) in AnswerSubmit.VALID_ACTIONS)
        assertTrue(RequestComposerLogic.answerActionForCancel(false) in AnswerSubmit.VALID_ACTIONS)

        // Note acknowledgement selects option 0 when present and text is blank, or sends trimmed text.
        val noteWithOpt = AskView(
            isMarkdown = true,
            message = MessageView("Done", emptyList()),
            questions = listOf(QuestionView("Ack", listOf(OptionView("Received", recommended = true)))),
            selectOnly = false,
            single = true,
            isNote = true,
        )
        assertEquals(listOf(AnswerItem(q = 0, sel = listOf(0))), RequestComposerLogic.noteSubmitAnswers(noteWithOpt, "   "))
        assertEquals(listOf(AnswerItem(q = 0, text = "Thanks")), RequestComposerLogic.noteSubmitAnswers(noteWithOpt, " Thanks "))
        assertEquals(emptyList<AnswerItem>(), RequestComposerLogic.noteSubmitAnswers(noteWithOpt.copy(questions = emptyList()), ""))

        // Inline todo fetch requires both todos and answerTodos capabilities.
        val ask = AskView(
            isMarkdown = true,
            message = MessageView("Next?", emptyList()),
            questions = sampleQuestions(1),
            selectOnly = false,
            single = true,
        )
        val capsWithoutAnswerTodos = Caps(newTask = false, interject = false, watch = false, todos = true, answerTodos = false)
        val capsWithAnswerTodos = Caps(newTask = false, interject = false, watch = false, todos = true, answerTodos = true)
        assertFalse(RequestComposerLogic.shouldLoadInlineTodos(capsWithoutAnswerTodos, hasProject = true, ask = ask))
        assertTrue(RequestComposerLogic.shouldLoadInlineTodos(capsWithAnswerTodos, hasProject = true, ask = ask))
        assertFalse(RequestComposerLogic.shouldLoadInlineTodos(capsWithAnswerTodos, hasProject = false, ask = ask))

        // Inline todo ops use 16-hex SHA-256 project ID, canonical Rust ops ("complete", not "done"), and valid clientMsgId.
        val rawProjectKey = "/Users/me/SampleApp"
        val expectedId = TodoProjectId.of(rawProjectKey)
        assertEquals(16, expectedId.length)
        assertEquals(expectedId, RequestComposerLogic.inlineTodoProjectId(rawProjectKey))

        val completeOp = RequestComposerLogic.buildInlineTodoCompleteOp(rawProjectKey, "todo-1")
        assertEquals(TodoOperation.OP_COMPLETE, completeOp.op)
        assertEquals(expectedId, completeOp.id)
        assertEquals("todo-1", completeOp.todoId)
        assertEquals(16, Bytes.b64uDecode(completeOp.clientMsgId)?.size)

        val removeOp = RequestComposerLogic.buildInlineTodoRemoveOp(rawProjectKey, "todo-1")
        assertEquals(TodoOperation.OP_REMOVE, removeOp.op)
        assertEquals(expectedId, removeOp.id)
        assertEquals("todo-1", removeOp.todoId)

        val addOp = RequestComposerLogic.buildInlineTodoAddOp(rawProjectKey, "Follow up")
        assertEquals(TodoOperation.OP_ADD, addOp.op)
        assertEquals(expectedId, addOp.id)
        assertEquals("Follow up", addOp.text)
    }
}
