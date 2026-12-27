package com.naituw.humaninloop.feature.request

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.EndedRequestBanner
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SentReceipt
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.engine.projectRequestPages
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
import com.naituw.humaninloop.protocol.HtmlAnnotationEntry
import com.naituw.humaninloop.protocol.HtmlAnnotationKind
import com.naituw.humaninloop.protocol.HtmlRect
import com.naituw.humaninloop.protocol.ImageMark as ProtocolImageMark
import com.naituw.humaninloop.protocol.ImageMarkGeometry as ProtocolImageGeometry
import com.naituw.humaninloop.protocol.InlineAssetRef
import com.naituw.humaninloop.protocol.InlineAssetStatus
import com.naituw.humaninloop.protocol.InlineRef
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.NoteReplyMode
import com.naituw.humaninloop.protocol.OptionView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.TextAnnotationViewMode
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectId
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.webview.InlineAssetClickEvent
import com.naituw.humaninloop.webview.WideBlockContent
import com.naituw.humaninloop.webview.WideBlockItem
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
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
    fun aModalOwnsFocusWhileItsCurrentResumedPageCanStillSubmit() {
        val dialog = RequestActions(current = true, resumed = true, exposed = false, ready = true)
        assertFalse(dialog.surface)
        assertTrue(dialog.confirm)
        assertFalse(dialog.copy(current = false).confirm)
        assertFalse(dialog.copy(resumed = false).confirm)
        assertFalse(dialog.copy(ready = false).confirm)
        assertTrue(dialog.copy(exposed = true).surface)
    }

    @Test
    fun noteAnnotationsUseReplyModeAndCapabilitiesInsteadOfTheLegacyAskFlag() {
        val caps = Caps(newTask = false, interject = false, watch = false, annotations = true, notes = true)
        val note = AskView(true, MessageView("Note", emptyList()), emptyList(), false, false, isNote = true)
        assertTrue(note.canAnnotate(caps, NoteReplyMode.INTERJECT))
        assertTrue(note.canAnnotate(caps, NoteReplyMode.WAKE))
        assertFalse(note.canAnnotate(caps, NoteReplyMode.OFF))
        assertFalse(note.canAnnotate(caps.copy(notes = false), NoteReplyMode.INTERJECT))
        assertFalse(note.canAnnotate(caps.copy(annotations = false), NoteReplyMode.INTERJECT))
        assertFalse(note.copy(isNote = false).canAnnotate(caps, NoteReplyMode.INTERJECT))
        assertTrue(note.copy(isNote = false, annotatable = true).canAnnotate(caps, NoteReplyMode.OFF))
    }

    @Test
    fun findWalksMembersInReadingOrderAndWrapsInEitherDirection() {
        val page = RequestMatches(linkedMapOf("first" to 2, "empty" to 0, "second" to 1, "ask" to 3))
        assertEquals(6, page.total)
        val first = RequestMatch("first", 0)
        val last = RequestMatch("ask", 2)
        assertEquals(first, page.step(null, 1))
        assertEquals(last, page.step(null, -1))
        assertEquals(last, page.step(first, -1))
        assertEquals(first, page.step(last, 1))
        assertEquals(RequestMatch("second", 0), page.step(RequestMatch("first", 1), 1))
        assertEquals(4, page.position(RequestMatch("ask", 0)))
        assertNull(RequestMatches(emptyMap()).step(first, 1))
    }

    @Test
    fun shareUsesTheSelectedImageBytesBeforeAndAfterDraftRestoration() {
        val bytes = byteArrayOf(1, 3, 7)
        val item = StagedReplyAttachment(Bytes.newId(), "photo.jpg", "image/jpeg", 3, true, bytes = bytes)
        assertTrue(item.readForSharing().contentEquals(bytes))
        val file = tempFolder.newFile("photo.jpg").apply { writeBytes(bytes) }
        assertTrue(item.copy(bytes = null, localFile = file).readForSharing().contentEquals(bytes))
    }

    @Test
    fun attachmentLinksUseTheDocumentReferenceAndIgnoreExternalDestinations() {
        assertEquals(InlineRef.refKey("version.md"), documentLinkKey("version.md#L2", false))
        assertEquals(InlineRef.refKey("dir/a b.kt"), documentLinkKey("dir/a%20b.kt:7", false))
        assertNull(documentLinkKey("/src/file.md", false))
        assertEquals(InlineRef.refKey("/src/file.md"), documentLinkKey("/src/file.md", true))
        for (href in listOf("//example.invalid", "https://example.invalid", "file:///tmp/file", "#heading")) {
            assertNull(documentLinkKey(href, true))
        }
    }

    @Test
    fun inlineTodosFollowTheStoresProjectSnapshotEvenWithoutAnAckList() = runTest {
        val project = "sample"
        val id = RequestComposerLogic.inlineTodoProjectId(project)
        val caps = Caps(newTask = false, interject = false, watch = false, todos = true, answerTodos = true)
        val mac = MacState("mac", "Sample", "Sample", link = MacLink.ONLINE, caps = caps, pairedAtMs = 0)
        var list = ProjectTodos(id, name = "Sample")
        val backend = object : RemoteBackend by (Proxy.newProxyInstance(
            RemoteBackend::class.java.classLoader, arrayOf(RemoteBackend::class.java),
        ) { _, method, _ -> error("Unexpected call to ${method.name}") } as RemoteBackend) {
            override val state = MutableStateFlow(EngineState(macs = listOf(mac)))
            override suspend fun todoList(macId: String, projectId: String): ProjectTodos {
                assertEquals(mac.id, macId)
                assertEquals(id, projectId)
                return list
            }
            override suspend fun todoApply(macId: String, operation: TodoOperation) =
                TodoAck(operation.clientMsgId, status = "ok", list = null)
        }
        val store = TodosStore(backend, this)
        store.loadList(mac.id, id)
        val row = TodoItem("one", "Check")
        list = list.copy(pending = listOf(row), rev = 1)
        store.writeDetail(mac.id, RequestComposerLogic.buildInlineTodoAddOp(project, row.text))
        testScheduler.runCurrent()
        assertEquals(listOf(row), store.uiState.value.inlineTodos(mac.id, id))
        assertTrue(store.uiState.value.inlineTodos("other", id).isEmpty())
        list = list.copy(pending = emptyList(), rev = 2)
        store.writeDetail(mac.id, RequestComposerLogic.buildInlineTodoCompleteOp(project, row.id))
        testScheduler.runCurrent()
        assertTrue(store.uiState.value.inlineTodos(mac.id, id).isEmpty())
    }

    @Test
    fun previewAndSourceNotesSurviveTogetherAndEmbeddedHtmlIsIsolated() {
        val target = AttachmentAnnotationTarget.Attachment(assetId = "page")
        val html = AttachmentAnnotationGroup.Html(target, entries = listOf(
            HtmlAnnotationEntry(1, HtmlAnnotationKind.Element("Link", "a", "<a>", HtmlRect(0, 0, 1, 1)), "Preview"),
        ))
        val text = AttachmentAnnotationGroup.Text(target, listOf(
            TextAttachmentEntry(quote = "src", note = "Source", viewMode = TextAnnotationViewMode.RAW, lineStart = 1),
        ))
        val groups = listOf(html, text).associateBy { it.annotationKey }
        assertEquals(2, groups.size)
        assertEquals(2, groups.countForAsset("page"))
        val owner = RequestDraftSession(null, "note", 1)
        owner.updateGroup(html)
        owner.updateGroup(text.copy(entries = List(48) { text.entries.single() }))
        assertEquals(1, owner.remainingForAsset("page"))
        assertTrue(owner.hasOnlyAttachmentAnnotations)
        owner.updateGroup(text.copy(entries = List(49) { text.entries.single() }))
        assertEquals(0, owner.remainingForAsset("page"))
        owner.changeItem(0) { it.copy(text = "Follow up") }
        assertFalse(owner.hasOnlyAttachmentAnnotations)
        repeat(5) { index ->
            owner.updateGroup(text.copy(
                target = AttachmentAnnotationTarget.Attachment(assetId = "other-$index"),
                entries = List(50) { text.entries.single() },
            ))
        }
        assertEquals(0, owner.remainingForAsset("new"))
        assertEquals(0, owner.remainingMessages)
        owner.updateGroup(html.copy(entries = emptyList()))
        assertEquals(1, owner.remainingForAsset("new"))
        assertEquals(1, owner.remainingMessages)
        val store = DraftStore(tempFolder.newFolder("dual"))
        RequestComposerLogic.saveDraftToStore(store, "key", emptyList(), emptySet(), emptyList(), groups)
        store.flush()
        val restored = RequestComposerLogic.restoreDraftFromStore(DraftStore(store.root), "key", 0)!!
        assertEquals(groups, restored.attachmentAnnotations)
        assertEquals(listOf(html, text), RequestComposerLogic.buildAttachmentAnnotationGroups(groups, emptyList(), emptyMap()))
        val block = WideBlockItem(content = WideBlockContent.Html("Title", "<p>Text</p>", blockIndex = 2))
        for (origin in BlockOrigin.entries) {
            val expanded = ExpandedBlock("member", origin, block)
            assertEquals(origin == BlockOrigin.MESSAGE, expanded.target != null)
        }
    }

    @Test
    fun attachmentBudgetAndPreparationApplyAcrossQuestions() {
        val file = StagedReplyAttachment(Bytes.newId(), "one", "text/plain", 1, false, bytes = byteArrayOf(1))
        val pending = file.copy(id = Bytes.newId(), preparing = true)
        val items = listOf(QuestionComposerItem(attachments = List(4) { file }), QuestionComposerItem(attachments = listOf(pending)))
        assertEquals(0, items.remainingAttachmentSlots())
        assertFalse(items.attachmentsReady())
        assertFalse(listOf(QuestionComposerItem(attachments = listOf(file.copy(error = "Failed")))).attachmentsReady())
        assertTrue(items.take(1).attachmentsReady())
        val session = RequestDraftSession(null, "draft", 2)
        session.items.value = items
        session.changeAttachment(pending.id) { null }
        session.changeAttachment(pending.id) { it.copy(preparing = false) }
        assertTrue(session.items.value.last().attachments.isEmpty())
        assertTrue(runCatching { RequestComposerLogic.buildAnswerItems(sampleQuestions(1), items, emptyMap()) }.isFailure)
    }

    @Test
    fun interruptedPreparationBlocksSubmissionAndCompletedUploadsSurviveNavigation() = runTest {
        val store = DraftStore(tempFolder.newFolder("uploads"))
        val first = StagedReplyAttachment(Bytes.newId(), "one", "text/plain", 1, false, bytes = byteArrayOf(1))
        val preparing = StagedReplyAttachment(Bytes.newId(), "two", "", 0, false, preparing = true)
        val key = "mac|note"
        val draft = RequestDraftSession(store, key, 1)
        draft.items.value = listOf(QuestionComposerItem(attachments = listOf(first, preparing)))
        draft.captureRevision()
        draft.recordUpload(first.id, StandardTestDispatcher(testScheduler))
        store.flush()

        val reopened = RequestDraftSession(DraftStore(store.root), key, 1)
        val job = launch { reopened.restoreAndObserve(StandardTestDispatcher(testScheduler)) }
        testScheduler.runCurrent()
        assertTrue(reopened.wasUploaded(first.id))
        assertFalse(reopened.wasUploaded(preparing.id))
        assertFalse(reopened.items.value.attachmentsReady())
        reopened.changeAttachment(preparing.id) { null }
        assertTrue(reopened.items.value.attachmentsReady())
        job.cancelAndJoin()
    }

    @Test
    fun localQuickRepliesRequireAFillableQuestionAndSingleSelectionExcludesTodos() {
        val ask = AskView(true, MessageView("Choose", emptyList()), sampleQuestions(1), false, true,
            quickReplies = listOf("Go", "Wait"))
        val blank = listOf(QuestionComposerItem())
        assertEquals(listOf("Go", "Wait", "Stop"), ask.availableReplies(blank, listOf("Wait", "Stop", " ")))
        val filled = listOf(QuestionComposerItem(selected = setOf(1)))
        assertTrue(ask.availableReplies(filled, listOf("Stop")).isEmpty())
        assertTrue(ask.copy(selectOnly = true).availableReplies(blank, listOf("Go")).isEmpty())
        assertTrue(filled.afterTodoSelection(ask.single).single().selected.isEmpty())
        assertEquals(filled, filled.afterTodoSelection(false))
        assertTrue(setOf("todo").afterOptionSelection(ask.single).isEmpty())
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
            marks = listOf(ProtocolImageMark(1, ProtocolImageGeometry.Pin(0.2, 0.8), "Reply mark")),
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

        val restored = RequestComposerLogic.restoreDraftFromStore(DraftStore(root), key, questionCount = 2)
        assertNotNull(restored)
        assertEquals(setOf(1), restored!!.items[0].selected)
        assertEquals("Looks good", restored.items[0].text)
        assertEquals(1, restored.items[0].attachments.size)
        assertEquals("screen.jpg", restored.items[0].attachments[0].name)
        val image = restored.items[0].attachments.single()
        assertTrue(image.localFile!!.readBytes().contentEquals(sampleImgBytes))
        assertEquals(att.marks, image.marks)
        assertTrue(Bytes.isValidId(image.id))
        val reopened = RequestComposerLogic.restoreDraftFromStore(DraftStore(root), key, questionCount = 2)!!
        assertEquals(image.id, reopened.items.first().attachments.single().id)
        val session = RequestDraftSession(null, key, 2)
        session.items.value = reopened.items
        val group = session.annotationGroups().single()
        session.updateGroup(group.withNote(0, null))
        assertTrue(session.annotationGroups().isEmpty())
        assertTrue(session.items.value.first().attachments.single().marks.isEmpty())
        assertEquals("Second answer", restored.items[1].text)
        assertEquals(setOf("t1", "t2"), restored.selectedTodoIds)
        assertEquals(1, restored.annotations.size)
        assertEquals("Fix typo", restored.annotations[0].note)
        assertEquals(1, restored.attachmentAnnotations.size)
    }

    @Test
    fun pendingRestoreAndRequestChangesDoNotReplaceDrafts() = runTest {
        val root = tempFolder.newFolder("draft-restore")
        val store = DraftStore(root)
        val key = "mac1|one"
        val otherKey = "mac1|two"
        val image = StagedReplyAttachment("photo", "photo.jpg", "image/jpeg", 3, true, bytes = byteArrayOf(1, 2, 3))
        val answer = QuestionComposerItem(setOf(0), "Keep me", listOf(image))
        val note = MessageAnnotationDraft(1, 0, 2, "Go", "Check")
        RequestComposerLogic.saveDraftToStore(store, key, listOf(answer), setOf("todo"), listOf(note), emptyMap())
        store.flush()
        val original = store.draft(key)
        val io = StandardTestDispatcher(testScheduler)
        val first = RequestDraftSession(store, key, 1)
        val pending = launch(start = CoroutineStart.UNDISPATCHED) { first.restoreAndObserve(io) }
        assertFalse(first.ready)
        pending.cancelAndJoin()

        val other = RequestDraftSession(store, otherKey, 1)
        val second = launch { other.restoreAndObserve(io) }
        testScheduler.runCurrent()
        assertTrue(other.ready)
        other.items.value = listOf(QuestionComposerItem(text = "Other"))
        second.cancelAndJoin()
        store.flush()
        val coldStore = DraftStore(root)
        assertEquals(original, coldStore.draft(key))
        assertEquals("Other", coldStore.draft(otherKey)!!.answers.single().text)

        val reopened = RequestDraftSession(coldStore, key, 1)
        val job = launch { reopened.restoreAndObserve(io) }
        testScheduler.runCurrent()
        assertTrue(reopened.ready)
        val restored = reopened.items.value.single()
        assertEquals("Keep me", restored.text)
        assertEquals(setOf(0), restored.selected)
        assertEquals(listOf(note), reopened.annotations.value)
        assertEquals(setOf("todo"), reopened.selectedTodoIds.value)
        val file = restored.attachments.single().localFile!!
        assertTrue(file.readBytes().contentEquals(image.bytes!!))
        assertEquals(original, coldStore.draft(key))
        reopened.items.value = listOf(QuestionComposerItem())
        reopened.annotations.value = emptyList()
        reopened.selectedTodoIds.value = emptySet()
        job.cancelAndJoin()
        coldStore.flush()
        assertFalse(file.exists())
        assertNull(DraftStore(root).draft(key))
        assertTrue(coldStore.hasDraft(otherKey))
    }

    @Test
    fun settlementRequiresTheExactAcceptedAttemptAndAnUnchangedDraft() = runTest {
        val store = DraftStore(tempFolder.newFolder("verdict"))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val first = SubmissionKey("mac", "request", "first")
        val second = first.copy(clientMsgId = "second")
        val states = MutableStateFlow(EngineState())
        val session = RequestDraftSession(store, first.memberId, 1)
        session.items.value = listOf(QuestionComposerItem(text = "Ready"))

        fun publish(key: SubmissionKey, verdict: SubmissionVerdict) {
            states.value = EngineState(submissions = mapOf(key to verdict))
            testScheduler.runCurrent()
        }

        publish(first, SubmissionVerdict.Pending)
        session.track(states, first, session.captureRevision(), dispatcher)
        publish(first, SubmissionVerdict.Retryable("timeout"))
        assertTrue(store.hasDraft(first.memberId))
        publish(first, SubmissionVerdict.Rejected("invalid", "Check the reply"))
        assertTrue(store.hasDraft(first.memberId))

        publish(second, SubmissionVerdict.Pending)
        session.track(states, second, session.captureRevision(), dispatcher)
        testScheduler.runCurrent()
        states.value = EngineState(submissions = states.value.submissions + (first to SubmissionVerdict.Accepted))
        testScheduler.runCurrent()
        assertTrue(store.hasDraft(first.memberId))
        publish(second, SubmissionVerdict.Accepted)
        assertFalse(store.hasDraft(first.memberId))
        store.flush()
    }

    @Test
    fun stoppingRetryKeepsNewEditsEvenIfThePreviousAttemptArrivesLate() = runTest {
        val store = DraftStore(tempFolder.newFolder("stopped"))
        val key = SubmissionKey("mac", "request", "pending")
        val session = RequestDraftSession(store, key.memberId, 1)
        session.items.value = listOf(QuestionComposerItem(text = "Original"))
        val states = MutableStateFlow(EngineState(submissions = mapOf(key to SubmissionVerdict.Retryable("timeout"))))
        session.track(states, key, session.captureRevision(), StandardTestDispatcher(testScheduler))
        testScheduler.runCurrent()
        states.value = EngineState()
        testScheduler.runCurrent()
        val reopened = RequestDraftSession(store, key.memberId, 1)
        reopened.items.value = listOf(QuestionComposerItem(text = "Updated"))
        reopened.captureRevision()
        states.value = EngineState(submissions = mapOf(key to SubmissionVerdict.Accepted))
        testScheduler.runCurrent()
        store.flush()
        assertEquals("Updated", store.draft(key.memberId)!!.answers.single().text)
    }

    @Test
    fun submittedDraftCannotBeRecreatedByPendingEdits() = runTest {
        val root = tempFolder.newFolder("submitted")
        val key = "mac1|submitted"
        val store = DraftStore(root)
        val session = RequestDraftSession(store, key, 1)
        val job = launch { session.restoreAndObserve(StandardTestDispatcher(testScheduler)) }
        testScheduler.runCurrent()
        session.items.value = listOf(QuestionComposerItem(text = "Ready"))
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
        assertTrue(store.hasDraft(key))
        session.items.value = listOf(QuestionComposerItem(text = "Sent"))
        val revision = session.captureRevision()
        session.items.value = listOf(QuestionComposerItem(text = "Newer"))
        assertFalse(session.finishIfUnchanged(revision))
        assertTrue(store.hasDraft(key))
        assertTrue(session.finishIfUnchanged(session.captureRevision()))
        job.cancelAndJoin()
        store.flush()
        assertNull(DraftStore(root).draft(key))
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
    fun buildRequestInlineFilesConfigWiresInlineMapImagesAndOpenCallbacks() = runTest {
        val thumbBytes = byteArrayOf(0xfb.toByte(), 0xff.toByte())
        val imgAsset = AssetRef(
            assetId = "img_inline_1",
            name = "diagram.png",
            size = 2048L,
            mime = "image/png",
            isImage = true,
            thumb = "-_8",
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
        assertEquals("+/8=", cfg.inlineMap["docs/diagram.png"]?.thumbnailBase64)
        assertEquals("+/8=", cfg.loadDocumentThumbnail?.invoke("docs/diagram.png"))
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
    fun notificationFindsTheFoldedMemberOutsideTheFilterAndReadsOnlyVisibleContent() {
        fun member(id: String, sequence: Long, note: Boolean): InboxItem {
            val agent = AgentRef(kind = "sample", label = "Example")
            val project = ProjectRef(key = "p", name = "SampleApp")
            val view = RequestView(
                id = id, sequence = sequence, kind = "ask", createdAt = sequence,
                agent = agent, project = project, agentKey = "sample:session", source = "test",
                contentHash = id,
                ask = AskView(
                    isMarkdown = false, message = MessageView(id, emptyList()),
                    questions = if (note) emptyList() else sampleQuestions(1),
                    selectOnly = false, single = false, isNote = note,
                ),
            )
            val summary = RequestSummary(
                id = id, kind = "ask", project = project, agent = agent, createdAt = sequence,
                preview = id, contentHash = id, size = 1L,
            )
            return InboxItem("mac", "Sample", id, summary, view, sequence, true, RequestState.Pending)
        }

        val first = member("first", 1, true)
        val target = member("second", 2, true)
        val question = member("question", 3, false)
        val snapshot = AppUiSnapshot(engine = EngineState(inbox = listOf(question, target, first)))
        assertNull(snapshot.requestPage(first.id, null))
        val page = snapshot.requestPage(first.id, target.id)!!
        assertEquals(question.id, page.displayed.id)
        assertEquals(first.id, page.id)
        assertEquals(3, page.focusIndex(target.id, historyCount = 0, hasHistoryHeader = true))
        assertEquals(8, page.focusIndex(target.id, historyCount = 4, hasHistoryHeader = true))
        assertEquals(4, page.focusIndex(question.id, historyCount = 0, hasHistoryHeader = true))
        assertNull(page.focusIndex("missing", 0, true))
        assertTrue(page.visibleUnreadMembers(setOf("request-header")).isEmpty())
        assertEquals(listOf(target), page.visibleUnreadMembers(setOf("note-${target.id}")))
        assertEquals(listOf(question), page.visibleUnreadMembers(setOf("message-card", "question-0")))
        assertEquals(listOf(first, target), page.visibleUnreadMembers(setOf("note-${first.id}", "note-${target.id}")))
        assertNull(snapshot.requestPage(first.id, "other|second"))
        val next = member("next", 4, false)
        val last = member("last", 5, false)
        val filtered = snapshot.copy(
            unfilteredRows = listOf(page) + projectRequestPages(listOf(next, last)).rows,
        )
        assertEquals(page, filtered.requestPage(first.id, null))
        assertEquals(page.id, filtered.nextPendingPage(setOf(last.id), 2))
        val inFlight = SubmissionKey("mac", first.requestId, "sending")
        assertEquals(next.id, filtered.copy(engine = EngineState(submissions = mapOf(inFlight to SubmissionVerdict.Pending)))
            .nextPendingPage(setOf(last.id), 2))
    }

    @Test
    fun retainedViewerBelongsToOneRequestAndOldPageDisposalCannotCloseANewViewer() {
        val viewer = RequestViewerModel()
        val block = WideBlockItem(content = WideBlockContent.Code("kt", "val n = 1"))
        viewer.open("first", block)
        assertEquals(block, viewer.blockFor("first"))
        assertNull(viewer.blockFor("second"))
        viewer.open("second", block)
        viewer.close("first")
        assertEquals(block, viewer.blockFor("second"))
        viewer.close("second")
        assertNull(viewer.blockFor("second"))
    }

    @Test
    fun aReceiptCannotAdvancePastAnUnacceptedPageMember() {
        val ask = SubmissionKey("mac", "ask", "new")
        val note = SubmissionKey("mac", "note", "current")
        val receipt = SentReceipt(ask.macId, ask.requestId, "Question", 1L)
        val active = mapOf(ask to SubmissionVerdict.Accepted, note to SubmissionVerdict.Accepted)
        val snapshot = AppUiSnapshot(engine = EngineState(submissions = active), activeSubmissions = active, sentReceipt = receipt)
        val page = listOf(ask.memberId)
        assertTrue(snapshot.acceptedPageReceipt(page, listOf(ask, note)))
        assertFalse(snapshot.acceptedPageReceipt(page, listOf(ask, note.copy(clientMsgId = "other"))))
        assertFalse(snapshot.copy(engine = EngineState(submissions = active + (note to SubmissionVerdict.Pending)))
            .acceptedPageReceipt(page, listOf(ask, note)))
        assertFalse(snapshot.acceptedPageReceipt(listOf(note.memberId), listOf(note)))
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
