package com.naituw.humaninloop.feature.agents

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InterjectInfo
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.TaskSpeed
import com.naituw.humaninloop.store.Draft
import com.naituw.humaninloop.store.DraftAnswer
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.store.InterjectDraft
import com.naituw.humaninloop.store.NewTaskDraft
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentDraftTest {
    @get:Rule val folder = TemporaryFolder()

    private val file = UploadSource("test.jpg", "image/jpeg", byteArrayOf(1, 2, 3), true)

    @Test
    fun recallPreservesUnsentTextAndNeverCopiesTheRemainingFilePreview() {
        assertEquals("A\nB\n\nC", mergeRecall("A\nB\n", "C"))
        assertEquals("A", mergeRecall("A", ""))
        assertEquals(" C ", mergeRecall(null, " C "))
        assertTrue(needsDeliveryReview("controlUnknown"))
        assertTrue(needsDeliveryReview("terminalLeftover"))
        assertFalse(needsDeliveryReview("queued"))
    }

    @Test
    fun consumedQueueCannotResurrectAnOlderPreview() {
        val stale = InterjectInfo(2, "Already read")
        assertEquals(InterjectInfo(0, null), pendingQueue(0, stale))
        assertEquals(InterjectInfo(1, null), pendingQueue(1, stale))
        assertEquals(InterjectInfo(0, null), pendingQueue(2, InterjectInfo(0, null)))
        val filesRemain = InterjectInfo(1, null, editable = 0)
        assertEquals(filesRemain, pendingQueue(2, filesRemain))
    }

    @Test
    fun deliveryReviewRetainsTheOriginalMessageAndUploadIds() {
        val editor = AgentDraftSession(null, "mac", agentKey = "agent")
        editor.addAttachment(file)
        val attempt = editor.interjection("Hello")
        editor.attachments.clear()
        assertEquals(1, attempt.files.size)
        val session = AgentsViewModel()
        session.pendingMessages["mac|agent"] = attempt
        val retry = session.pendingMessages.getValue("mac|agent")
        assertEquals(attempt.clientMsgId, retry.clientMsgId)
        assertEquals(attempt.files.single().uploadId, retry.files.single().uploadId)
        assertEquals(attempt.files.single().draftAttachmentId, attempt.files.single().uploadId)
    }

    @Test
    fun launchConfirmationOutlivesTheShorterReplyTimeout() = runTest {
        val session = AgentsViewModel()
        val task = TaskProgress("task", "mac", "project", "Agent", "Prompt", "sending", createdAtMs = 1)
        val state = MutableStateFlow(EngineState(tasks = listOf(task)))
        session.taskDrafts[task.id] = TaskDraft("project", "Sample", "agent", "Agent", "default", text = "Prompt")
        val tracking = launch { session.trackLaunch(state, task.id) }
        testScheduler.runCurrent()
        val rejected = task.copy(stage = "failed", reason = "invalid")
        state.value = EngineState(tasks = listOf(rejected))
        testScheduler.runCurrent()
        assertTrue(task.id in session.taskDrafts)
        assertFalse(session.creationComplete(rejected))
        state.value = EngineState(tasks = listOf(task.copy(stage = "launched")))
        testScheduler.runCurrent()
        assertFalse(task.id in session.taskDrafts)
        val lost = task.copy(stage = "lost", reason = "connection")
        state.value = EngineState(tasks = listOf(lost))
        testScheduler.runCurrent()
        assertTrue(session.creationComplete(lost))
        assertTrue(lost.canRetry)
        val unmatched = task.copy(stage = "unmatched")
        state.value = EngineState(tasks = listOf(unmatched))
        tracking.join()
        assertTrue(session.creationComplete(unmatched))
    }

    @Test
    fun rejectedTaskCanBeEditedWithItsFullPayloadAndFreshUploadIds() = runTest {
        val task = TaskDraft(
            "project", "Sample", "cursor", "Cursor", "yolo", todoId = "todo",
            model = "model", effort = "high", allowMax = true, files = listOf(file),
            skills = listOf("check"), mark = MarkView("A", "red"), text = "Run",
        )
        val editor = AgentDraftSession(null, "mac", seed = TaskSeed.rejected("mac", task))
        editor.restore()
        val saved = editor.restoredTask!!
        assertEquals("project", saved.workspaceId)
        assertEquals("cursor", saved.agentKind)
        assertEquals("yolo", saved.permission)
        assertEquals("todo", saved.todoId)
        assertEquals("model", saved.model)
        assertEquals("high", saved.effort)
        assertTrue(saved.allowMax)
        assertEquals(task.mark, saved.mark)
        assertEquals(task.skills, saved.skills)
        assertEquals(task.text, editor.restoredText)
        assertTrue(file.data.contentEquals(editor.attachments.single().data))
        assertNotEquals(file.uploadId, editor.attachments.single().uploadId)
    }

    @Test
    fun rejectedEditsSurviveRecreationWithoutReplacingOtherTasks() = runTest {
        val root = folder.newFolder()
        val store = DraftStore(root)
        store.saveNewTaskDraft(NewTaskDraft("mac", text = "General"))
        val rejected = TaskDraft("project", "Sample", "agent", "Agent", "default", files = listOf(file), text = "Run")
        val seed = TaskSeed.rejected("mac", rejected)
        fun editor(id: String) = AgentDraftSession(
            DraftStore(root), "mac", originTodo = rejectedDraftKey(id), seed = seed,
        )
        val first = AgentDraftSession(store, "mac", originTodo = rejectedDraftKey("one"), seed = seed)
        first.restore()
        assertEquals("Run", first.restoredText)
        val text = mutableStateOf("Run")
        val writer = launch { first.observe({ text.value }, { seed.options }) }
        testScheduler.runCurrent()
        text.value = "Try again"
        first.attachments.clear()
        first.addAttachment(file.copy(name = "revised.jpg", data = byteArrayOf(4)))
        writer.cancelAndJoin()
        store.flush()

        val reopened = editor("one")
        reopened.restore()
        assertEquals("Try again", reopened.restoredText)
        assertEquals("revised.jpg", reopened.attachments.single().name)
        assertTrue(reopened.attachments.single().data.contentEquals(byteArrayOf(4)))
        val cold = AgentDraftSession(DraftStore(root), "mac", originTodo = rejectedDraftKey("one"))
        cold.restore()
        assertEquals("Try again", cold.restoredText)
        assertEquals("revised.jpg", cold.attachments.single().name)
        val different = editor("two")
        different.restore()
        assertEquals("Run", different.restoredText)
        assertEquals("General", store.newTaskDraft("mac")?.text)
    }

    @Test
    fun failedAttachmentWriteCanRetryWithoutAnotherEdit() = runTest {
        val store = DraftStore(folder.newFolder())
        val blocked = store.taskFiles("mac")
        blocked.parentFile!!.mkdirs()
        blocked.writeText("Not a directory")
        val editor = AgentDraftSession(store, "mac")
        editor.restore()
        val writer = launch { editor.observe({ "Keep me" }) }
        testScheduler.runCurrent()
        editor.addAttachment(file)
        Snapshot.sendApplyNotifications()
        editor.saveFailed.first { it }
        assertNull(store.newTaskDraft("mac"))

        assertTrue(blocked.delete())
        editor.retrySave()
        Snapshot.sendApplyNotifications()
        editor.saveFailed.first { !it }
        assertEquals("Keep me", store.newTaskDraft("mac")?.text)
        assertEquals(1, store.newTaskDraft("mac")?.attachments?.size)
        writer.cancelAndJoin()
    }

    @Test
    fun failedInterjectRemovalStaysDirtyUntilDisposal() = runTest {
        val root = folder.newFolder()
        val store = DraftStore(root)
        store.saveInterjectDraft("mac", InterjectDraft("agent", "Keep me"))
        val editor = AgentDraftSession(store, "mac", agentKey = "agent")
        editor.restore()
        val text = mutableStateOf(editor.restoredText.orEmpty())
        val writer = launch { editor.observe({ text.value }) }
        testScheduler.runCurrent()

        // A nonempty directory at the metadata path forces the delete operation to throw.
        val metadata = root.resolve("drafts-interject").listFiles()!!.single()
        val original = root.resolve("previous.json")
        assertTrue(metadata.renameTo(original))
        assertTrue(metadata.mkdir())
        val blocker = metadata.resolve("blocker")
        blocker.writeText("busy")
        text.value = ""
        Snapshot.sendApplyNotifications()
        editor.saveFailed.first { it }

        assertTrue(blocker.delete())
        assertTrue(metadata.delete())
        assertTrue(original.renameTo(metadata))
        writer.cancelAndJoin()
        store.flush()
        assertNull(store.interjectDraft("mac", "agent"))
        assertFalse(store.interjectFiles("mac", "agent").exists())
    }

    @Test
    fun explicitSwitchCarriesFilesWithoutReplacingAnExistingDraft() = runTest {
        val store = DraftStore(folder.newFolder())
        val seed = TaskSeed(NewTaskDraft("target", text = "Carry"), listOf(file))
        val editor = AgentDraftSession(store, "target", seed = seed)
        editor.restore()
        assertEquals("Carry", editor.restoredText)
        assertEquals(1, editor.attachments.size)
        store.saveNewTaskDraft(NewTaskDraft("target", text = "Original"))
        val reopened = AgentDraftSession(store, "target", seed = seed)
        reopened.restore()
        assertTrue(reopened.openedExistingTask)
        assertEquals("Original", reopened.restoredText)
        assertTrue(reopened.attachments.isEmpty())
    }

    @Test
    fun interjectionsSurviveRecreationAndAreIsolatedByStoreMacAndAgent() = runTest {
        val root = folder.newFolder()
        val store = DraftStore(root)
        val draft = AgentDraftSession(store, "mac", agentKey = "agent")
        draft.restore()
        val text = mutableStateOf("")
        val writer = launch { draft.observe({ text.value }) }
        testScheduler.runCurrent()
        text.value = "A draft"
        draft.addAttachment(file)
        writer.cancelAndJoin()
        store.flush()
        assertNull(store.interjectDraft("other", "agent"))
        assertNull(store.interjectDraft("mac", "other"))
        assertNull(DraftStore(folder.newFolder()).interjectDraft("mac", "agent"))
        assertNull(store.newTaskDraft("mac"))

        val cold = DraftStore(root)
        val restored = AgentDraftSession(cold, "mac", agentKey = "agent")
        restored.restore()
        assertEquals("A draft", restored.restoredText)
        assertTrue(restored.attachments.single().data.contentEquals(file.data))
        val writer2 = launch { restored.observe({ text.value }) }
        testScheduler.runCurrent()
        text.value = ""
        restored.attachments.clear()
        writer2.cancelAndJoin()
        cold.flush()
        assertNull(DraftStore(root).interjectDraft("mac", "agent"))
        assertFalse(store.interjectFiles("mac", "agent").exists())
    }

    @Test
    fun taskOptionsAndFilesSurviveProcessRestartAndSeparateTodoLaunches() = runTest {
        val root = folder.newFolder()
        val store = DraftStore(root)
        store.saveNewTaskDraft(NewTaskDraft("mac", text = "General"))
        val task = NewTaskDraft(
            macId = "mac", workspaceId = "project", agentKind = "sample", todoId = "todo",
            skills = listOf("lint"), model = "basic", effort = "low", speed = TaskSpeed.FAST,
            mark = MarkView(glyph = "i:bug", color = "red", label = "Fix"), updatedAtMs = 0,
        )
        val draft = AgentDraftSession(store, "mac", originTodo = "todo")
        draft.restore()
        val text = mutableStateOf("")
        val writer = launch { draft.observe({ text.value }, { task }) }
        testScheduler.runCurrent()
        text.value = "Check this"
        draft.addAttachment(file)
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
        writer.cancelAndJoin()
        store.flush()
        val cold = DraftStore(root)
        val restored = AgentDraftSession(cold, "mac", originTodo = "todo")
        restored.restore()
        assertEquals("Check this", restored.restoredText)
        assertEquals(task, restored.restoredTask!!.copy(text = "", attachments = emptyList(), updatedAtMs = 0))
        assertTrue(restored.attachments.single().data.contentEquals(file.data))
        assertNull(cold.newTaskDraft("mac", "other"))
        restored.finishTask()
        cold.flush()
        assertFalse(cold.taskFiles("mac", "todo").exists())
        assertNull(cold.newTaskDraft("mac", "todo"))
        assertEquals("General", cold.newTaskDraft("mac")!!.text)
    }

    @Test
    fun unpairRemovesStagedFilesAndBothReplyKeyFormatsForOnlyThatMac() = runTest {
        val store = DraftStore(folder.newFolder())
        for (key in listOf("mac|request", "mac/request", "other|request")) {
            store.saveDraft(Draft(answers = listOf(DraftAnswer(text = "text"))), key)
        }
        for (editor in listOf(
            AgentDraftSession(store, "mac", agentKey = "agent"),
            AgentDraftSession(store, "mac", originTodo = "todo"),
        )) {
            editor.restore()
            val writer = launch { editor.observe({ "" }) }
            testScheduler.runCurrent()
            editor.addAttachment(file)
            writer.cancelAndJoin()
        }
        store.flush()
        assertTrue(store.interjectFiles("mac", "agent").exists())
        assertTrue(store.taskFiles("mac", "todo").exists())
        DraftStore(store.root).forgetMac("mac")
        val cold = DraftStore(store.root)
        assertFalse(cold.interjectFiles("mac", "agent").exists())
        assertFalse(cold.taskFiles("mac", "todo").exists())
        assertNull(cold.draft("mac|request"))
        assertNull(cold.draft("mac/request"))
        assertTrue(cold.hasDraft("other|request"))
    }
}
