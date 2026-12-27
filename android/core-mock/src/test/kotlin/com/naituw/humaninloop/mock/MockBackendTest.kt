package com.naituw.humaninloop.mock

import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AgentLineage
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.AwayMuteResult
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EndAwayResult
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.InboxTypeFilter
import com.naituw.humaninloop.engine.InboxFilter
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.PairingStage
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskOptionsState
import com.naituw.humaninloop.engine.TaskSkillsKey
import com.naituw.humaninloop.engine.TaskSkillsState
import com.naituw.humaninloop.engine.TestEngineClock
import com.naituw.humaninloop.engine.TodoLoadState
import com.naituw.humaninloop.engine.TodoMutation
import com.naituw.humaninloop.engine.TodoSource
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

class MockBackendTest {

    private suspend fun awaitUntil(timeoutMs: Long = 3_000L, predicate: suspend () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) delay(15L)
        }
    }

    @Test
    fun demoScenarioDrivesAppStoreFoldingSearchAttachmentsAndConfirmEndToEnd() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempDir = Files.createTempDirectory("askhuman-mock-demo").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val backend = MockBackend(
                initialScenario = MockScenario.DEMO,
                scope = scope,
                clock = clock,
                latencyScale = 0.0,
                cacheDir = tempDir,
            )
            val appStore = AppStore(backend, scope, clock)
            backend.start()
            backend.setUiForeground(true)

            // Wait for AppStore projection of demo inbox:
            // - req-migration (1 standalone Ask showcase with table, Mermaid, todo refs & 5 attachments)
            // - folded session page (3 items -> 1 RequestPageRow with 2 notes, 1 awayReport, 1 active question)
            // - req-confirm-deploy (1 Confirm row on Mac Studio)
            // - notes-only session row (2 notes -> 1 notes-only RequestPageRow with question == null)
            awaitUntil { appStore.snapshot.value.orderedRows.size == 4 && appStore.snapshot.value.history.size == 4 }

            val rows = appStore.snapshot.value.orderedRows
            val foldedRow = rows.first { it.isGroup && it.question != null }
            assertEquals(3, foldedRow.count)
            assertEquals(2, foldedRow.notes.size)
            assertEquals(1, foldedRow.reportCount)
            assertEquals(MockData.REQ_FOLD_QUESTION_3_ID, foldedRow.question?.requestId)

            val notesOnlyRow = rows.first { it.isGroup && it.question == null }
            assertEquals(2, notesOnlyRow.count)

            // Verify filters isolate Confirm & Notes cleanly.
            appStore.setFilter(InboxFilter(type = InboxTypeFilter.CONFIRMATIONS))
            assertEquals(1, appStore.snapshot.value.orderedRows.size)
            assertEquals(MockData.REQ_CONFIRM_DEPLOY_ID, appStore.snapshot.value.orderedRows.first().anchor.requestId)
            appStore.setFilter(InboxFilter())

            // Verify former-session-title history search hits "Fix legacy socket leak".
            val formerHits = appStore.snapshot.value.searchHistory("legacy socket leak")
            assertEquals(1, formerHits.size)
            assertEquals("Fix legacy socket leak", formerHits.first().matchedFormerTitle)

            // Verify all 5 attachments on req-migration download valid real PNG / HTML / PDF / MD / diff files!
            val migration = backend.state.value.inbox.first { it.requestId == MockData.REQ_MIGRATION_ID }
            val files = migration.view!!.ask!!.message.files
            assertEquals(5, files.size)
            val pngAsset = backend.downloadForViewing(MockData.HOME_MAC_ID, files.first { it.assetId == MockData.ASSET_CHART_PNG_ID })
            assertTrue(pngAsset.isPreview)
            val pngBytes = pngAsset.file.readBytes()
            assertEquals(0x89.toByte(), pngBytes[0]) // Valid PNG signature!
            val pdfFile = backend.downloadForExport(MockData.HOME_MAC_ID, files.first { it.assetId == MockData.ASSET_BRIEF_PDF_ID })
            assertTrue(pdfFile.readText(Charsets.US_ASCII).startsWith("%PDF-1.4"))
            val htmlFile = backend.download(MockData.HOME_MAC_ID, files.first { it.assetId == MockData.ASSET_REPORT_HTML_ID })
            assertTrue(htmlFile.readText().contains("<!DOCTYPE html>"))

            // Verify submission failure -> retry -> history archival.
            backend.failNextSubmissionReason = "timeout"
            val failedId = backend.submitAnswer(MockData.HOME_MAC_ID, MockData.REQ_MIGRATION_ID, "send", listOf(AnswerItem(0, listOf(0))))
            assertTrue(backend.requestState(InboxItem.key(MockData.HOME_MAC_ID, MockData.REQ_MIGRATION_ID)) is RequestState.Failed)
            backend.retrySubmission(failedId)
            assertEquals(listOf(failedId, failedId), backend.submissions.map { it.clientMsgId })
            assertEquals(SubmissionVerdict.Accepted, backend.submissionVerdict(migration.macId, migration.requestId, failedId))
            assertTrue(backend.state.value.inbox.none { it.requestId == MockData.REQ_MIGRATION_ID })
            assertEquals(5, backend.history().size)

            // Verify Confirm decision submission (3 total recorded attempts: initial failed + retry + confirm).
            backend.submitConfirm(MockData.STUDIO_MAC_ID, MockData.REQ_CONFIRM_DEPLOY_ID, wireIndex = 0, dismiss = false, input = null)
            assertTrue(backend.state.value.inbox.none { it.requestId == MockData.REQ_CONFIRM_DEPLOY_ID })
            assertEquals(3, backend.submissions.size)

            backend.close()
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun hostMuteReplacesAwayAndPreservesIndependentAgentMutes() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val backend = MockBackend(MockScenario.NOTES_ONLY, scope)
        val id = MockData.HOME_MAC_ID
        fun mac() = backend.state.value.macs.single { it.id == id }
        try {
            backend.start()
            backend.setAway(id, true)
            assertEquals(AwayMuteResult.Ok, backend.setAgentMute(id, "codex", true))
            assertTrue(mac().isGlobalAway)
            assertFalse(AwayOverview.isAway("s1", mac(), "codex"))
            assertTrue(AwayOverview.isAway("s2", mac(), "claude"))
            assertEquals(AwayMuteResult.Ok, backend.setHostMute(id, true))
            val muted = mac().away
            assertTrue(mac().isHostMuted)
            assertNull(muted?.global)
            assertFalse(backend.state.value.awayOverview.isGlobal)
            backend.setAway(id, true, "Ignored while muted")
            assertEquals(muted, mac().away)
            backend.setAway(id, false)
            assertEquals(muted, mac().away)
            backend.setHostMute(id, false)
            assertFalse(mac().isHostMuted)
            assertFalse(mac().isGlobalAway)
            assertEquals(listOf("codex"), mac().mutedAgents)
            assertTrue(backend.state.value.awayOverview.startable.any { it.id == id })
            backend.simulateOfflineMac(id, true)
            assertTrue(backend.state.value.onlineMutedMacs.isEmpty())
            backend.simulateOfflineMac(id, false)
            assertEquals(listOf(mac()), backend.state.value.onlineMutedMacs)
            backend.setHostMute(id, false, allAgents = true)
            assertFalse(mac().hasAnyMute)
            assertFalse(mac().isGlobalAway)

            backend.setAway(id, true, "New away mode")
            backend.setHostMute(id, false, allAgents = true)
            assertEquals("New away mode", mac().away?.global?.note)

            backend.reset(MockScenario.MARKDOWN)
            val pending = backend.state.value.inbox.single()
            val kind = pending.summary.agent.kind
            val blocked = AwayMuteResult.BlockedByPending(1, listOf(kind), pending.requestId)
            assertEquals(blocked, backend.setHostMute(id, true))
            assertEquals(blocked, backend.setAgentMute(id, kind, true))
            val other = mac().configuredAgents.first { it != kind }
            assertEquals(AwayMuteResult.Ok, backend.setAgentMute(id, other, true))
            assertEquals(AwayMuteResult.Ok, backend.setHostMute(id, false, allAgents = true))
        } finally {
            backend.close()
            scope.cancel()
        }
    }

    @Test
    fun editableRecallLeavesFileBackedEntriesAndOfflineAwayIntact() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val backend = MockBackend(MockScenario.DEMO, scope)
        val mac = MockData.HOME_MAC_ID
        val agent = MockData.WORKING_AGENT_KEY
        try {
            backend.start()
            backend.sendInterject(mac, agent, "one")
            backend.sendInterject(mac, agent, "file", listOf(UploadSource("a", "text/plain", byteArrayOf(1), false)))
            backend.sendInterject(mac, agent, "two")
            val taken = backend.recallInterject(mac, agent)
            assertEquals("one\ntwo", taken.text)
            assertEquals(2L, taken.recalled)
            assertEquals(1, taken.pending)
            assertEquals("file", backend.queryInterject(mac, agent).text)
            assertEquals(0L, backend.recallInterject(mac, agent).recalled)
            backend.setAway(mac, true)
            backend.simulateOfflineMac(mac, true)
            assertEquals(EndAwayResult.OFFLINE, backend.endAllAwayResults()[mac])
            assertTrue(backend.state.value.awayOverview.globalMacs.any { it.id == mac })
        } finally {
            backend.close()
            scope.cancel()
        }
    }

    @Test
    fun agentsCollaborationWatchInterjectTasksMarksAwayAndPagination() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempDir = Files.createTempDirectory("askhuman-mock-agents").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val backend = MockBackend(MockScenario.DEMO, scope, clock, latencyScale = 0.0, cacheDir = tempDir)
            backend.start()

            // Verify full AgentLineage hierarchy: silent child, adopted child, detached child.
            val lineage = AgentLineage.resolve(backend.state.value.agents).associateBy { it.agent.agentKey }
            assertTrue(lineage[MockData.SILENT_CHILD_AGENT_KEY]!!.isNestedUnderParent)
            assertFalse(lineage[MockData.SILENT_CHILD_AGENT_KEY]!!.isDetachedChild)
            assertTrue(lineage[MockData.ADOPTED_CHILD_AGENT_KEY]!!.isAdoptedSupervised)
            assertTrue(lineage[MockData.DETACHED_CHILD_AGENT_KEY]!!.isDetachedChild)

            // Verify Watch opens & populates WatchState with latestText, steps, todos.
            backend.watch(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY, open = true)
            val watchKey = AgentItem.key(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY)
            val ws = backend.state.value.watches[watchKey]
            assertNotNull(ws?.frame?.latestText)
            assertTrue((ws?.frame?.steps?.size ?: 0) >= 3)
            backend.watch(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY, open = false)
            assertFalse(watchKey in backend.state.value.watches)

            // Verify Interject send -> query -> consume -> clear.
            val ij = backend.sendInterject(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY, "Add regression test")
            assertEquals("queued", ij.status)
            assertEquals(1, ij.pending)
            assertEquals("Add regression test", backend.queryInterject(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY).text)
            assertEquals(0, backend.clearInterject(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY))

            // Verify TaskOptions (markPreset gating), TaskSkills (9 skills for max-8 autocomplete), and 3-stage TaskProgress.
            backend.loadTaskOptions(MockData.HOME_MAC_ID)
            val opts = (backend.state.value.taskOptions[MockData.HOME_MAC_ID] as TaskOptionsState.Ready).options
            assertEquals(true, opts.agents.first { it.kind == "claude" }.markPreset)
            assertEquals(false, opts.agents.first { it.kind == "cursor" }.markPreset)

            val workspace = opts.workspaces.single { it.label == "SampleApp" }
            assertEquals(MockData.TODO_PROJECT_SAMPLE_APP, workspace.id)
            // Verify remote workspace management (unpin -> pin -> hide -> unhide -> forget).
            val unpinned = backend.editTaskWorkspace(MockData.HOME_MAC_ID, workspace.id, com.naituw.humaninloop.protocol.TaskWorkspaceEditOp.UNPIN)
            assertTrue(unpinned.ok)
            assertFalse(unpinned.workspaces!!.single { it.id == workspace.id }.pinned)
            val repinned = backend.editTaskWorkspace(MockData.HOME_MAC_ID, workspace.id, com.naituw.humaninloop.protocol.TaskWorkspaceEditOp.PIN)
            assertTrue(repinned.workspaces!!.single { it.id == workspace.id }.pinned)
            val docs = opts.workspaces.single { it.id == "ws-docs" }
            val hidden = backend.editTaskWorkspace(MockData.HOME_MAC_ID, docs.id, com.naituw.humaninloop.protocol.TaskWorkspaceEditOp.HIDE)
            assertTrue(hidden.workspaces!!.none { it.id == docs.id })
            assertTrue(hidden.hiddenWorkspaces!!.any { it.id == docs.id })
            val unhidden = backend.editTaskWorkspace(MockData.HOME_MAC_ID, docs.id, com.naituw.humaninloop.protocol.TaskWorkspaceEditOp.UNHIDE)
            assertTrue(unhidden.workspaces!!.any { it.id == docs.id })
            assertEquals(null, unhidden.hiddenWorkspaces)
            val forgotten = backend.editTaskWorkspace(MockData.HOME_MAC_ID, "ws-dotfiles", com.naituw.humaninloop.protocol.TaskWorkspaceEditOp.FORGET)
            assertTrue(forgotten.workspaces!!.none { it.id == "ws-dotfiles" })
            val roots = backend.browseTaskWorkspaces(MockData.HOME_MAC_ID)
            assertEquals("ok", roots.status)
            val childDir = backend.browseTaskWorkspaces(MockData.HOME_MAC_ID, roots.entries.first().dirToken)
            assertTrue(childDir.entries.any { it.label == "mobile-app" && it.isGitRepo })
            val added = backend.addTaskWorkspace(MockData.HOME_MAC_ID, "dir-mobile-app", pin = true)
            assertTrue(added.ok)
            assertEquals("mobile-app", added.workspace?.label)
            assertTrue(added.workspace?.pinned == true)
            val studio = MockData.taskOptions(MockData.STUDIO_MAC_ID, clock.nowMs())
            assertEquals(MockData.TODO_PROJECT_STUDIO_LOCAL, studio.workspaces.single { it.label == "SampleApp" }.id)
            val todo = backend.todoList(MockData.HOME_MAC_ID, workspace.id).pending.first()
            backend.loadTaskTodos(MockData.HOME_MAC_ID, workspace.id)
            val key = EngineState.todosKey(MockData.HOME_MAC_ID, workspace.id)
            assertTrue(backend.state.value.taskTodos.getValue(key).any { it.id == todo.id })
            backend.loadTaskSkills(MockData.HOME_MAC_ID, workspace.id, "codex")
            val skills = (backend.state.value.taskSkills[TaskSkillsKey(MockData.HOME_MAC_ID, workspace.id, "codex")] as TaskSkillsState.Ready).skills
            assertTrue(skills.skills.size >= 9)

            val taskId = backend.createTask(
                MockData.HOME_MAC_ID,
                TaskDraft(
                    workspaceId = workspace.id,
                    workspaceName = workspace.label,
                    todoId = todo.id,
                    agentKind = "codex",
                    agentLabel = "Codex",
                    permission = "default",
                    text = "Verify Compose previews",
                    mark = MarkView("P", "blue", "preview"),
                ),
            )
            awaitUntil { backend.state.value.tasks.firstOrNull { it.id == taskId }?.stage == "watching" }
            assertEquals(todo.id, backend.createdTasks.single().todoId)
            val spawnedKey = backend.state.value.tasks.first { it.id == taskId }.agentKey!!
            assertEquals("P", backend.state.value.marks.mark(MockData.HOME_MAC_ID, spawnedKey)?.glyph)

            // Verify Session Marks & Title Sync 3-layer report.
            val savedMark = backend.editSessionMark(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY, MarkView("i:star", "teal", "focus"))
            assertEquals("i:star", savedMark?.glyph)
            val titleReport = backend.editSessionTitle(MockData.HOME_MAC_ID, MockData.WORKING_AGENT_KEY, "Stabilize sidebar tests")
            assertEquals("Stabilize sidebar tests", titleReport.title)
            assertEquals(3, titleReport.layers.size)
            assertEquals("done", titleReport.layers.first { it.id == "askhuman" }.state)

            // Verify Away mode global + session + endAllAway.
            backend.setAway(MockData.HOME_MAC_ID, on = true, note = "At lunch")
            assertTrue(backend.state.value.awayOverview.isGlobal)
            backend.setSessionAway(MockData.HOME_MAC_ID, "cc-flaky", AwaySessionSetting.MUTE)
            assertEquals(1, backend.state.value.awayOverview.macs.first { it.id == MockData.HOME_MAC_ID }.muteSessions)
            backend.endAllAway()
            assertFalse(backend.state.value.awayOverview.isGlobal)

            // Verify paginated sessionHistory (20 items -> 8 + 8 + 4 across 3 pages!).
            val p1 = backend.sessionHistory(MockData.HOME_MAC_ID, MockData.WAITING_AGENT_KEY, beforeMs = clock.nowMs(), limit = 8)
            assertEquals(8, p1.items.size)
            assertTrue(p1.more)
            val last1 = p1.items.last()
            val p2 = backend.sessionHistory(MockData.HOME_MAC_ID, MockData.WAITING_AGENT_KEY, beforeMs = last1.at, beforeId = last1.id, limit = 8)
            assertEquals(8, p2.items.size)
            assertTrue(p2.more)
            val last2 = p2.items.last()
            val p3 = backend.sessionHistory(MockData.HOME_MAC_ID, MockData.WAITING_AGENT_KEY, beforeMs = last2.at, beforeId = last2.id, limit = 8)
            assertEquals(4, p3.items.size)
            assertFalse(p3.more)

            backend.close()
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun todosStorePairingAndLiveEventTriggersWorkEndToEnd() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val tempDir = Files.createTempDirectory("askhuman-mock-todos").toFile()
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val backend = MockBackend(
                initialScenario = MockScenario.DEMO,
                scope = scope,
                clock = clock,
                latencyScale = 0.0,
                autoConfirmPairing = false,
                cacheDir = tempDir,
            )
            val todosStore = TodosStore(backend, scope, clock)
            val events = CopyOnWriteArrayList<EngineEvent>()
            val evJob = scope.launch { backend.events.collect { events.add(it) } }
            backend.start()

            // 1. TodosStore discovers iCloud mode on HOME_MAC_ID, switches to iCloud & Mac Studio sources + optimistic Add/Done + TodoDetail + Collab ops.
            todosStore.refresh()
            assertEquals(TodoLoadState.Loaded, todosStore.uiState.value.loadState)
            assertTrue(todosStore.uiState.value.choices.any { it.source == TodoSource.ICloud })
            todosStore.selectSource(TodoSource.ICloud)
            assertEquals(TodoLoadState.Loaded, todosStore.uiState.value.loadState)
            assertEquals(TodoSource.ICloud, todosStore.uiState.value.source)
            val list = todosStore.loadList(MockData.HOME_MAC_ID, MockData.TODO_PROJECT_SAMPLE_APP)
            assertEquals(4, list.pending.size)

            assertTrue(todosStore.applyMutation(MockData.HOME_MAC_ID, MockData.TODO_PROJECT_SAMPLE_APP, TodoMutation.Add("tmp-1", "Verify QR scanner")))
            assertEquals(5, todosStore.uiState.value.listsByKey[TodosStore.key(MockData.HOME_MAC_ID, MockData.TODO_PROJECT_SAMPLE_APP)]?.pending?.size)

            val detail = todosStore.loadTodoDetail(MockData.HOME_MAC_ID, MockData.TODO_ID_WAITING)
            assertTrue(detail.found)
            assertEquals("Cursor", detail.claimedBy)
            assertEquals(4, detail.thread.size)
            assertTrue(todosStore.sendCollabOp(MockData.HOME_MAC_ID, MockData.TODO_PROJECT_SAMPLE_APP, "release", MockData.TODO_ID_WAITING))
            assertEquals(null, backend.todoDetail(MockData.HOME_MAC_ID, MockData.TODO_ID_WAITING).claimedBy)

            val goneDetail = backend.todoDetail(MockData.HOME_MAC_ID, MockData.TODO_ID_GONE)
            assertFalse(goneDetail.found)

            // Switch to Mac Studio local source.
            todosStore.selectSource(TodoSource.Mac(MockData.STUDIO_MAC_ID))
            assertEquals(TodoLoadState.Loaded, todosStore.uiState.value.loadState)
            assertEquals(MockData.STUDIO_MAC_ID, todosStore.uiState.value.servedByMacId)

            // 2. Interactive QR Pairing with 6-digit SAS verification.
            backend.reset(MockScenario.EMPTY)
            assertTrue(backend.state.value.macs.isEmpty())
            backend.startPairing(MockData.mockPairCode(clock.nowMs()))
            awaitUntil { backend.state.value.pairing?.stage == PairingStage.MacConfirming }
            val sas = backend.state.value.pairing?.sas
            assertNotNull(sas)
            assertEquals(6, sas!!.length)
            backend.approvePendingPairing()
            assertEquals(PairingStage.Done(MockData.PAIRED_MAC_ID), backend.state.value.pairing?.stage)
            assertEquals(1, backend.state.value.macs.size)
            awaitUntil { events.any { it is EngineEvent.PairingFinished && it.macId == MockData.PAIRED_MAC_ID } }

            // 3. Live triggers: simulateArrival, simulateEndedRequest, simulateOfflineMac, removeRequestForNow.
            val arrivedReq = MockData.migrationShowcaseAsk(clock.nowMs()).copy(id = "req-live-arrival")
            backend.simulateArrival(MockData.PAIRED_MAC_ID, arrivedReq)
            awaitUntil { events.any { it is EngineEvent.RequestArrived && it.requestId == "req-live-arrival" } }
            backend.simulateEndedRequest(MockData.PAIRED_MAC_ID, "req-live-arrival", HistoryOutcome.ANSWERED_ELSEWHERE, "Mac Popup")
            awaitUntil { events.any { it is EngineEvent.RequestFinished && it.requestId == "req-live-arrival" } }

            backend.simulateArrival(MockData.PAIRED_MAC_ID, arrivedReq.copy(id = "req-offline-hide"))
            backend.simulateOfflineMac(MockData.PAIRED_MAC_ID, offline = true)
            assertEquals(MacLink.MAC_OFFLINE, backend.state.value.macs.first().link)
            backend.removeRequestForNow(MockData.PAIRED_MAC_ID, "req-offline-hide")
            assertTrue(backend.state.value.inbox.none { it.requestId == "req-offline-hide" })

            // Verify QUOTA & SLOT_TAKEOVER scenarios.
            backend.reset(MockScenario.QUOTA)
            assertEquals(80, backend.state.value.brokerTraffic?.reminderPercent)
            backend.reset(MockScenario.SLOT_TAKEOVER)
            assertFalse(backend.state.value.macs.first { it.id == MockData.STUDIO_MAC_ID }.slot!!.active)
            backend.takeSlot(MockData.STUDIO_MAC_ID)
            assertTrue(backend.state.value.macs.first { it.id == MockData.STUDIO_MAC_ID }.slot!!.active)

            evJob.cancel()
            backend.close()
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun allScenariosInitializeCleanlyAndPayloadsAreStructurallyValid() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val backend = MockBackend(MockScenario.DEMO, scope, clock, latencyScale = 0.0)
            for (scenario in MockScenario.entries) {
                backend.reset(scenario)
                val st = backend.state.value
                when (scenario) {
                    MockScenario.EMPTY -> assertTrue(st.macs.isEmpty())
                    MockScenario.CAUGHT_UP -> {
                        assertEquals(2, st.macs.size)
                        assertTrue(st.inbox.isEmpty())
                    }
                    MockScenario.OFFLINE -> assertTrue(st.macs.all { it.link == MacLink.MAC_OFFLINE })
                    MockScenario.SYNCING -> assertTrue(st.macs.all { it.link == MacLink.CONNECTING })
                    MockScenario.AWAY_ON -> assertTrue(st.awayOverview.isGlobal)
                    MockScenario.OUTDATED -> assertTrue(st.macs.none { it.caps.todos || it.caps.sessionMarks || it.caps.away })
                    else -> assertTrue("Expected non-empty macs for $scenario", st.macs.isNotEmpty())
                }
            }
            backend.close()

            // Verify generated attachment payloads have valid file signatures.
            val png = MockPayloads.pngChart()
            assertEquals(0x89.toByte(), png[0])
            assertEquals('P'.code.toByte(), png[1])
            assertEquals('N'.code.toByte(), png[2])
            assertEquals('G'.code.toByte(), png[3])
            val pdf = MockPayloads.samplePdf()
            val pdfText = pdf.toString(Charsets.US_ASCII)
            assertTrue(pdfText.startsWith("%PDF-1.4"))
            assertTrue(pdfText.contains("%%EOF"))
            assertTrue(MockPayloads.sampleHtmlReport().toString(Charsets.UTF_8).contains("</html>"))
            assertTrue(MockPayloads.sampleMarkdownPlan().toString(Charsets.UTF_8).contains("# Migration Plan"))
            assertTrue(MockPayloads.sampleDiff().toString(Charsets.UTF_8).contains("diff --git"))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun mockBackendRejectsInvalidWireVerbsAndResolvesHashedProjectIds() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val clock = TestEngineClock(1_792_900_000_000L)
            val backend = MockBackend(MockScenario.DEMO, scope, clock, latencyScale = 0.0)
            backend.start()

            val badAction = runCatching {
                backend.submitAnswer(MockData.HOME_MAC_ID, MockData.REQ_MIGRATION_ID, "submit", emptyList())
            }.exceptionOrNull()
            assertTrue(badAction is BackendException.Invalid)
            assertEquals("unknown action", badAction?.message)

            val badPerm = runCatching {
                backend.createTask(
                    MockData.HOME_MAC_ID,
                    TaskDraft(MockData.TODO_PROJECT_SAMPLE_APP, "SampleApp", "claude", "Claude", permission = "ask", text = "Run"),
                )
            }.exceptionOrNull()
            assertTrue(badPerm is BackendException.Invalid)

            val hashedSampleId = TodoProjectId.of("proj-sample-app")
            val loaded = backend.todoList(MockData.HOME_MAC_ID, hashedSampleId)
            assertTrue(loaded.found)
            assertEquals(4, loaded.pending.size)

            val badTodo = backend.todoApply(
                MockData.HOME_MAC_ID,
                TodoOperation("msg-bad-op", hashedSampleId, op = "done", todoId = MockData.TODO_ID_WAITING),
            )
            assertEquals("rejected", badTodo.status)
            assertEquals("unsupported", badTodo.reason)

            val goodTodo = backend.todoApply(
                MockData.HOME_MAC_ID,
                TodoOperation("msg-good-op", hashedSampleId, op = TodoOperation.OP_COMPLETE, todoId = MockData.TODO_ID_WAITING),
            )
            assertEquals("ok", goodTodo.status)

            backend.close()
        } finally {
            scope.cancel()
        }
    }
}
