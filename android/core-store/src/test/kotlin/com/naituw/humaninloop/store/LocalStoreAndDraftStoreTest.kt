package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AwayState
import com.naituw.humaninloop.protocol.MarkEntry
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.TrafficRecord
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalStoreAndDraftStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleSummary(id: String) = RequestSummary(
        id = id,
        kind = "ask",
        project = ProjectRef(key = "p1", name = "SampleApp"),
        agent = AgentRef(kind = "claude", label = "Claude Code"),
        createdAt = 1_700_000_000_000L,
        preview = "Pick one",
        contentHash = "hash-$id",
        size = 64L,
    )

    private fun sampleView(id: String) = RequestView(
        id = id,
        kind = "ask",
        createdAt = 1_700_000_000_000L,
        agent = AgentRef(kind = "claude", label = "Claude Code"),
        project = ProjectRef(key = "p1", name = "SampleApp"),
        source = "mcp",
        contentHash = "hash-$id",
        ask = AskView(
            isMarkdown = true,
            message = MessageView(text = "Hello", files = emptyList()),
            questions = emptyList(),
            selectOnly = false,
            single = true,
        ),
    )

    @Test
    fun atomicPersistenceAndCorruptionRecovery() {
        val root = tempFolder.newFolder("store")
        val store = LocalStore(root)
        val macId = Bytes.newId()

        val req = CachedRequest(
            macId = macId,
            requestId = "req-1",
            summary = sampleSummary("req-1"),
            view = sampleView("req-1"),
            receivedAtMs = 1_700_000_000_000L,
            removedForNow = true,
        )
        assertTrue(store.saveRequest(req))
        assertEquals(req, LocalStore(root).cachedRequest(macId, "req-1"))

        val meta = MacMeta(
            lastSeenAtMs = 5000L,
            lastEpoch = "epoch1",
            lastRev = 7L,
            lastMarksRev = 2L,
            away = AwayState(rev = 4, muteAll = true, mutedAgents = listOf("codex"), configuredAgents = listOf("claude")),
            follow = listOf("claude:s1"),
            marks = listOf(MarkEntry(key = "claude:s1", glyph = "i:star", color = "blue", label = "API", updatedAtMs = 100L)),
            quickReplies = listOf("Yes", "No"),
        )
        assertTrue(store.saveMeta(meta, macId))
        assertEquals(meta, LocalStore(root).meta(macId))

        // Corrupt preferences.json and history.json: store degrades gracefully to defaults.
        File(root, "preferences.json").writeText("{truncated json")
        File(root, "history.json").writeText("not-json")
        val reopened = LocalStore(root)
        assertEquals(AppPreferences(), reopened.preferences())
        assertTrue(reopened.history().isEmpty())

        val updatedPrefs = reopened.updatePreferences {
            it.copy(
                themeMode = "dark",
                language = "zh-CN",
                lastTaskWorkspaces = mapOf(macId to "ws-1"),
                hasLaunched = true,
            )
        }
        assertEquals("dark", updatedPrefs.themeMode)
        assertEquals(mapOf(macId to "ws-1"), updatedPrefs.lastTaskWorkspaces)
        assertEquals(updatedPrefs, LocalStore(root).preferences())
    }

    @Test
    fun outboxHistoryTitleTimelinesAndForgetPreserveTrafficLedger() {
        val root = tempFolder.newFolder("lifecycle")
        val store = LocalStore(root)
        val macA = Bytes.newId()
        val macB = Bytes.newId()
        val now = 2_000_000_000_000L

        store.saveOutbox(
            OutboxItem(
                clientMsgId = "m2", macId = macA, kind = OutboxKind.ANSWER, subject = "r2",
                type = "answer.submit", body = buildJsonObject { put("ok", true) }, createdAtMs = 200L,
            ),
        )
        store.saveOutbox(
            OutboxItem(
                clientMsgId = "m1", macId = macB, kind = OutboxKind.CONFIRM, subject = "r1",
                type = "confirm.decide", body = buildJsonObject { put("ok", true) }, createdAtMs = 100L,
            ),
        )
        assertEquals(listOf("m1", "m2"), store.outboxItems().map { it.clientMsgId })

        // History prunes expired (>90 days) and caps at 500 newest.
        val expiredEntry = HistoryEntry(
            id = "old", macId = macA, macName = "A", request = sampleView("old"),
            outcome = HistoryOutcome.EXPIRED, receivedAtMs = 1L,
            finishedAtMs = now - LocalStore.HISTORY_MAX_AGE_MS - 1_000L,
        )
        val freshEntryA = HistoryEntry(
            id = "hA", macId = macA, macName = "A", request = sampleView("hA"),
            outcome = HistoryOutcome.ANSWERED, receivedAtMs = now - 10L, finishedAtMs = now - 5L,
        )
        val freshEntryB = HistoryEntry(
            id = "hB", macId = macB, macName = "B", request = sampleView("hB"),
            outcome = HistoryOutcome.ANSWERED, receivedAtMs = now - 20L, finishedAtMs = now,
        )
        store.appendHistory(expiredEntry, nowMs = now)
        store.appendHistory(freshEntryA, nowMs = now)
        store.appendHistory(freshEntryB, nowMs = now)
        assertEquals(listOf("hB", "hA"), store.history().map { it.id })

        // Title timeline no-ops on identical list and returns true on changes.
        val timeline = listOf(SessionTitleChange(t = 10L, title = "Fix tests", src = "user"))
        assertTrue(store.saveTitleTimeline(timeline, macA, "claude:s1", nowMs = now))
        assertFalse(store.saveTitleTimeline(timeline, macA, "claude:s1", nowMs = now))
        assertEquals(timeline, store.titleTimelines()[LocalStore.titleTimelineKey(macA, "claude:s1")])

        // Traffic ledger survives unpairing macA.
        val ledger = TrafficLedger(
            records = listOf(TrafficRecord(broker = "b.test", month = "2026-12", macId = macA, bytesOut = 42L, updatedAt = 1L)),
        )
        assertTrue(store.saveTrafficLedger(ledger))

        store.saveRequest(CachedRequest(macA, "rA", sampleSummary("rA"), receivedAtMs = now))
        store.saveDraft(Draft(answers = listOf(DraftAnswer(text = "wip")), updatedAtMs = now), CachedRequest.key(macA, "rA"))

        val draft = Draft(answers = listOf(DraftAnswer(text = "draft")), updatedAtMs = now)
        store.saveDraftInBackground(draft, "$macA|rA")
        store.saveDraftInBackground(draft, "$macB|rB")
        val staged = store.draftFiles("$macA|unsubmitted")
        staged.mkdirs()
        File(staged, "sample").writeText("pending")
        store.updatePreferences {
            it.copy(themeMode = "dark", lastTaskWorkspaces = mapOf(macA to "ws-a", macB to "ws-b"))
        }
        store.forget(macA)
        val reopened = LocalStore(root)
        assertEquals(mapOf(macB to "ws-b"), reopened.preferences().lastTaskWorkspaces)
        assertEquals("dark", reopened.preferences().themeMode)
        assertFalse(reopened.hasDraft("$macA|rA"))
        assertFalse(staged.exists())
        assertTrue(reopened.hasDraft("$macB|rB"))
        assertEquals(listOf("m1"), reopened.outboxItems().map { it.clientMsgId })
        assertTrue(store.cachedRequests().none { it.macId == macA })
        assertEquals(listOf("m1"), store.outboxItems().map { it.clientMsgId })
        assertEquals(listOf("hB"), store.history().map { it.id })
        assertTrue(store.titleTimelines().isEmpty())
        assertFalse(store.hasDraft(CachedRequest.key(macA, "rA")))
        assertEquals(ledger, LocalStore(root).trafficLedger())
        store.forgetAll()
        val cleared = LocalStore(root)
        assertTrue(cleared.preferences().lastTaskWorkspaces.isEmpty())
        assertEquals("dark", cleared.preferences().themeMode)
        assertTrue(cleared.outboxItems().isEmpty())
        assertTrue(cleared.history().isEmpty())
        assertFalse(cleared.hasDraft("$macB|rB"))
        assertEquals(ledger, cleared.trafficLedger())
    }

    @Test
    fun draftWritesReportAttachmentAndJsonFailuresAndPreserveTheLastSavedVersion() {
        val root = tempFolder.newFolder("save-results")
        val drafts = DraftStore(root)
        val macId = Bytes.newId()
        val agent = "agent:session"
        val saved = InterjectDraft(agent, "saved")
        assertTrue(drafts.saveInterjectDraft(macId, saved))
        val id = Bytes.newId()
        val files = mapOf(id to byteArrayOf(1, 2, 3))
        val dir = drafts.interjectFiles(macId, agent)
        dir.parentFile!!.mkdirs()
        dir.writeText("blocked")
        val changed = saved.copy(text = "changed")
        assertFalse(drafts.saveInterjectDraftInBackground(macId, changed, files).get())
        assertEquals(saved, DraftStore(root).interjectDraft(macId, agent))
        assertTrue(dir.delete())
        assertTrue(drafts.saveInterjectDraftInBackground(macId, changed, files).get())
        assertEquals(changed, DraftStore(root).interjectDraft(macId, agent))

        File(root, "drafts-task").writeText("blocked")
        val task = NewTaskDraft(macId, text = "task")
        assertFalse(drafts.saveNewTaskDraft(task))
        assertFalse(drafts.saveNewTaskDraftInBackground(task, files).get())
        File(root, "drafts").writeText("blocked")
        assertFalse(drafts.saveDraft(Draft(answers = listOf(DraftAnswer(text = "reply"))), "$macId|request"))
    }

    @Test
    fun draftStorePersistsReplyInterjectAndNewTaskDraftsAcrossRestarts() {
        val root = tempFolder.newFolder("drafts")
        val macId = Bytes.newId()
        val key = CachedRequest.key(macId, "req-42")
        val drafts = DraftStore(root)

        assertFalse(drafts.hasDraft(key))
        val draft = Draft(
            answers = listOf(DraftAnswer(selected = listOf(0), text = "Sounds good")),
            todoIds = listOf("todo-1"),
            annotations = listOf(DraftAnnotation(id = 1, start = 0, end = 5, quote = "Hello", note = "Check")),
            updatedAtMs = 1000L,
        )
        drafts.saveDraft(draft, key)
        assertTrue(drafts.hasDraft(key))
        assertEquals(draft, DraftStore(root).draft(key))

        // Staged draft files are cleaned up when draft is removed.
        val filesDir = drafts.draftFiles(key)
        filesDir.mkdirs()
        val stagedFile = File(filesDir, "img1.jpg")
        stagedFile.writeBytes(byteArrayOf(1, 2, 3))
        assertTrue(stagedFile.isFile)

        // Saving an empty draft removes it and cleans staged files.
        drafts.saveDraft(Draft(answers = listOf(DraftAnswer()), updatedAtMs = 2000L), key)
        assertFalse(drafts.hasDraft(key))
        assertNull(DraftStore(root).draft(key))
        assertFalse(filesDir.exists())

        // Interject & NewTask drafts survive reopen.
        val interject = InterjectDraft(agentKey = "claude:s1", text = "Please check edge case", updatedAtMs = 3000L)
        drafts.saveInterjectDraft(macId, interject)
        assertEquals(interject, DraftStore(root).interjectDraft(macId, "claude:s1"))

        val newTask = NewTaskDraft(
            macId = macId,
            workspaceId = "ws-1",
            agentKind = "codex",
            text = "Add tests",
            skills = listOf("hunt"),
            mark = MarkView(glyph = "i:bug", color = "red", label = "Fix"),
            updatedAtMs = 4000L,
        )
        drafts.saveNewTaskDraft(newTask)
        assertEquals(newTask, DraftStore(root).newTaskDraft(macId))

        drafts.forgetMac(macId)
        assertNull(DraftStore(root).interjectDraft(macId, "claude:s1"))
        assertNull(DraftStore(root).newTaskDraft(macId))
        assertNotNull(root)
    }
}
