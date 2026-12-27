package com.naituw.humaninloop.feature.todos

import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AwayMuteResult
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.InterjectInfo
import com.naituw.humaninloop.engine.InterjectOutcome
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoListedProject
import com.naituw.humaninloop.engine.TodoWriteResult
import com.naituw.humaninloop.engine.TodoNotice
import com.naituw.humaninloop.engine.TodoMutation
import com.naituw.humaninloop.engine.TodoRows
import com.naituw.humaninloop.engine.TodosUiState
import com.naituw.humaninloop.engine.TodoSection
import com.naituw.humaninloop.engine.TodoSource
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.protocol.AgentView
import com.naituw.humaninloop.protocol.AgentRef
import com.naituw.humaninloop.protocol.AnnotationItem
import com.naituw.humaninloop.protocol.AnswerDirective
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AskView
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.AttachmentAnnotationGroup
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.MessageView
import com.naituw.humaninloop.protocol.ProjectRef
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.QuestionView
import com.naituw.humaninloop.protocol.RequestSummary
import com.naituw.humaninloop.protocol.RequestView
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionHistory
import com.naituw.humaninloop.protocol.SessionTitleChange
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoDetail
import com.naituw.humaninloop.protocol.TodoDetailProject
import com.naituw.humaninloop.protocol.TodoDoneItem
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoThreadEntry
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TodosFeatureTest {

    // MARK: 1. Project filtering

    @Test
    fun filterSections_respectsCloudOnlyAndCollapsibleEmptySection() {
        val projects = listOf(
            listed("mac-1", "MacBook Pro", TodoProjectRow(id = "p1", name = "SampleApp", pending = 2, scope = "synced", section = "withTodos")),
            listed("mac-1", "MacBook Pro", TodoProjectRow(id = "p2", name = "CloudOnlyApp", pending = 1, scope = "cloudOnly", section = "synced")),
            listed("mac-1", "MacBook Pro", TodoProjectRow(id = "p3", name = "IdleRepo", pending = 0, scope = "local", section = "empty")),
            listed("mac-2", "Mac Studio", TodoProjectRow(id = "p4", name = "LocalTool", pending = 3, scope = "localOnly", section = "localOnly")),
        )

        // Single-Mac source hides cloudOnly rows and keeps empty section collapsed until expanded.
        val collapsed = TodoRows.sections(
            listed = projects,
            source = TodoSource.Mac("mac-1"),
            query = "",
            emptyExpanded = false,
        )
        assertEquals(listOf(TodoSection.Kind.WITH_TODOS, TodoSection.Kind.EMPTY, TodoSection.Kind.LOCAL_ONLY), collapsed.map { it.kind })
        val emptyCollapsed = collapsed.first { it.kind == TodoSection.Kind.EMPTY }
        assertTrue(emptyCollapsed.collapsed)
        assertTrue(emptyCollapsed.rows.isEmpty())
        assertEquals(1, emptyCollapsed.total)

        // Expanding empty projects reveals its rows.
        val expanded = TodoRows.sections(
            listed = projects,
            source = TodoSource.Mac("mac-1"),
            query = "",
            emptyExpanded = true,
        )
        val emptyExpanded = expanded.first { it.kind == TodoSection.Kind.EMPTY }
        assertFalse(emptyExpanded.collapsed)
        assertEquals(listOf("p3"), emptyExpanded.rows.map { it.id })

        // iCloud source includes cloudOnly rows.
        val icloud = TodoRows.sections(
            listed = projects,
            source = TodoSource.ICloud,
            query = "",
            emptyExpanded = false,
        )
        assertEquals(
            listOf(TodoSection.Kind.WITH_TODOS, TodoSection.Kind.SYNCED, TodoSection.Kind.EMPTY, TodoSection.Kind.LOCAL_ONLY),
            icloud.map { it.kind },
        )
    }

    @Test
    fun projectSearchIsIndependentOfPreviouslyOpenedLists() {
        val alpha = listed(
            "mac-1",
            "MacBook Pro",
            TodoProjectRow(id = "p1", name = "AlphaService", repo = "example/alpha-service", pending = 1, section = "withTodos"),
        )
        val beta = listed(
            "mac-1",
            "MacBook Pro",
            TodoProjectRow(id = "p2", name = "BetaClient", pending = 1, section = "withTodos"),
        )
        val empty = listed(
            "mac-1",
            "MacBook Pro",
            TodoProjectRow(id = "p3", name = "GammaDocs", hint = "docs", pending = 0, section = "empty"),
        )
        val projects = listOf(alpha, beta, empty)
        val state = TodosUiState(
            listedProjects = projects,
            source = TodoSource.ICloud,
        )
        val visited = state.copy(listsByKey = mapOf(
            beta.key to ProjectTodos("p2", name = "BetaClient", pending = listOf(TodoItem("1", "PKCE refresh"))),
        ))
        for (snapshot in listOf(state, visited)) {
            assertTrue(snapshot.copy(searchQuery = "PKCE").filteredSections().isEmpty())
            assertEquals(listOf(beta), snapshot.copy(searchQuery = "beta client").filteredSections().single().rows)
        }

        // Query matching an empty project auto-expands the EMPTY section even when emptyExpanded=false.
        val emptyHit = TodoRows.sections(
            listed = listOf(alpha, beta, empty),
            source = TodoSource.ICloud,
            query = "gamma docs",
            emptyExpanded = false,
        )
        assertEquals(1, emptyHit.size)
        assertEquals(TodoSection.Kind.EMPTY, emptyHit[0].kind)
        assertFalse(emptyHit[0].collapsed)
        assertEquals(listOf("p3"), emptyHit[0].rows.map { it.id })
    }

    // MARK: 2. Section partitioning (open vs done)

    @Test
    fun partitionProjectTodos_separatesOpenAndDoneAndComputesStatusPrecedence() {
        val list = ProjectTodos(
            id = "p1",
            name = "SampleApp",
            pending = listOf(
                TodoItem(id = "t1", text = "Waiting item", waiting = true, claimedBy = "claude", reminderOnly = true),
                TodoItem(id = "t2", text = "Claimed item", claimedBy = "codex"),
                TodoItem(id = "t3", text = "Reminder item", reminderOnly = true),
                TodoItem(id = "t4", text = "Plain item", thread = 2),
            ),
            pendingTotal = 10,
            history = listOf(
                TodoDoneItem(id = "d1", text = "Ship release notes", doneAtMs = 1_000L, doneBy = "cursor"),
                TodoDoneItem(id = "d2", text = "Update CI cache", doneAtMs = 2_000L, doneOn = "MacBook Pro"),
            ),
            historyTotal = 2,
        )

        val partition = partitionProjectTodos(list)
        assertEquals(4, partition.openItems.size)
        assertEquals(2, partition.completedItems.size)
        assertEquals(10L, partition.pendingTotal)
        assertEquals(2L, partition.historyTotal)
        assertTrue(partition.hasMorePending)
        assertFalse(partition.hasMoreHistory)

        // Status priority: waiting > claimed > reminder > plain.
        assertEquals(TodoRowStatus.Waiting(by = "claude"), list.pending[0].rowStatus)
        assertEquals(TodoRowStatus.Working(by = "codex"), list.pending[1].rowStatus)
        assertEquals(TodoRowStatus.Reminder, list.pending[2].rowStatus)
        assertEquals(TodoRowStatus.Plain, list.pending[3].rowStatus)
        assertTrue(list.pending[3].hasCollaboration)

        assertEquals(1, partition.waitingCount)
        assertEquals(1, partition.inProgressCount)
        assertEquals(1, partition.reminderCount)

        // Filtering across open and completed items matches normalized Agent labels too.
        val claudeOnly = partitionProjectTodos(list, query = "claude code")
        assertEquals(listOf("t1"), claudeOnly.openItems.map { it.id })
        assertTrue(claudeOnly.completedItems.isEmpty())

        val doneFilter = partitionProjectTodos(list, query = "release cursor")
        assertTrue(doneFilter.openItems.isEmpty())
        assertEquals(listOf("d1"), doneFilter.completedItems.map { it.id })
    }

    // MARK: 3. Reorder index calculation

    @Test
    fun reorderCalculator_computesExactOrderForMovesAndBounds() {
        val items = listOf(
            TodoItem(id = "a", text = "First"),
            TodoItem(id = "b", text = "Second"),
            TodoItem(id = "c", text = "Third"),
            TodoItem(id = "d", text = "Fourth"),
        )

        assertFalse(TodoReorderCalculator.canMoveUp(0, items.size))
        assertTrue(TodoReorderCalculator.canMoveUp(1, items.size))
        assertTrue(TodoReorderCalculator.canMoveDown(2, items.size))
        assertFalse(TodoReorderCalculator.canMoveDown(3, items.size))

        assertNull(TodoReorderCalculator.moveUp(items, "a"))
        assertNull(TodoReorderCalculator.moveDown(items, "d"))
        assertNull(TodoReorderCalculator.moveItem(items, 1, 1))
        assertNull(TodoReorderCalculator.moveItem(items, -1, 2))
        assertNull(TodoReorderCalculator.moveItem(items, 0, 9))
        assertNull(TodoReorderCalculator.moveItem(listOf(items[0]), 0, 0))

        // Move up and move down adjacent steps.
        assertEquals(listOf("a", "c", "b", "d"), TodoReorderCalculator.moveUp(items, "c"))
        assertEquals(listOf("b", "a", "c", "d"), TodoReorderCalculator.moveDown(items, "a"))

        // Arbitrary drag moves: head -> tail, tail -> head, middle shift.
        assertEquals(listOf("b", "c", "d", "a"), TodoReorderCalculator.moveItem(items, 0, 3))
        assertEquals(listOf("d", "a", "b", "c"), TodoReorderCalculator.moveItem(items, 3, 0))
        assertEquals(listOf("a", "c", "d", "b"), TodoReorderCalculator.moveItem(items, 1, 3))

        // Verify computed order plugs directly into TodoMutation.Reorder.apply.
        val reorderedIds = TodoReorderCalculator.moveItem(items, 3, 1)!!
        val originalList = ProjectTodos(id = "p1", name = "SampleApp", pending = items)
        val applied = TodoMutation.Reorder(reorderedIds).apply(originalList, nowMs = 100L)
        assertEquals(listOf("a", "d", "b", "c"), applied.pending.map { it.id })
    }

    // MARK: 4. Live Agent activity & TodoProjectId

    @Test
    fun activityIndex_resolvesHighestPriorityByRepoAndDirectoryHash() {
        val dirKey = "/Users/me/projects/sample-app"
        val hashedId = TodoProjectId.of(dirKey)
        assertEquals(16, hashedId.length)

        val agents = listOf(
            agentItem("mac-1", "a1", state = "idle", project = ProjectRef(key = dirKey, name = "SampleApp", repo = "example/sample")),
            agentItem("mac-2", "a2", state = "waiting", project = ProjectRef(key = "/Users/me/wt/sample", name = "SampleApp", repo = "example/sample")),
            agentItem("mac-1", "a3", state = "working", project = ProjectRef(key = "/Users/me/local-only", name = "LocalOnly", repo = null)),
            agentItem("mac-1", "a4", state = "ended", project = ProjectRef(key = "/Users/me/ended-only", name = "EndedOnly", repo = null)),
        )
        val index = TodoActivityIndex.fromAgents(agents)

        val repoProject = listed("mac-1", "MacBook Pro", TodoProjectRow(id = hashedId, name = "SampleApp", repo = "example/sample"))
        assertEquals(TodoActivity.WAITING, index.activityOf(repoProject))

        val localHash = TodoProjectId.of("/Users/me/local-only")
        val localProject = listed("mac-1", "MacBook Pro", TodoProjectRow(id = localHash, name = "LocalOnly"))
        assertEquals(TodoActivity.WORKING, index.activityOf(localProject))

        val endedHash = TodoProjectId.of("/Users/me/ended-only")
        val endedProject = listed("mac-1", "MacBook Pro", TodoProjectRow(id = endedHash, name = "EndedOnly"))
        assertNull(index.activityOf(endedProject))
    }

    // MARK: 5. TodoRefResolver

    @Test
    fun todoRefResolver_normalizesRefsAndResolvesAcrossPairedMacs() = runTest {
        assertEquals("todo_42", TodoRefResolver.normalizeTodoId("askhuman://todo/todo_42"))
        assertEquals("todo_42", TodoRefResolver.normalizeTodoId("[Fix crash](askhuman://todo/todo_42)"))
        assertEquals("todo_42", TodoRefResolver.normalizeTodoId("todo_42"))
        assertNull(TodoRefResolver.normalizeTodoId("javascript:alert(1)"))
        assertNull(TodoRefResolver.normalizeTodoId("   "))

        val mac1 = macState(id = "mac-1", name = "MacBook Pro", link = MacLink.ONLINE, todos = true, messageRefs = true)
        val mac2 = macState(id = "mac-2", name = "Mac Studio", link = MacLink.ONLINE, todos = true, messageRefs = true)
        val mac3 = macState(id = "mac-3", name = "Mac Mini", link = MacLink.MAC_OFFLINE, todos = true, messageRefs = true)

        assertEquals(listOf("mac-2", "mac-1", "mac-3"), TodoRefResolver.candidateMacIds(listOf(mac1, mac2, mac3), preferredMacId = "mac-2"))

        val foundDetail = TodoDetail(
            todoId = "todo_42",
            found = true,
            state = "claimed",
            project = TodoDetailProject(id = "p1", name = "SampleApp"),
            text = "Implement offline cache",
            claimedBy = "claude",
        )
        val backend = FakeTodoBackend(
            initialState = EngineState(macs = listOf(mac1, mac2, mac3)),
            detailsByKey = mapOf(
                ("mac-1" to "todo_42") to TodoDetail(todoId = "todo_42", found = false, state = "gone", text = ""),
                ("mac-2" to "todo_42") to foundDetail,
            ),
        )

        val resolved = TodoRefResolver.resolve(backend, "askhuman://todo/todo_42", preferredMacId = "mac-1")
        assertTrue(resolved is TodoRefResolution.Found)
        val found = resolved as TodoRefResolution.Found
        assertEquals("mac-2", found.macId)
        assertEquals("Implement offline cache", found.detail.text)

        val missing = TodoRefResolver.resolve(backend, "askhuman://todo/missing_99", preferredMacId = "mac-1")
        assertTrue(missing is TodoRefResolution.NotFound)

        assertEquals(
            TodoRefResolution.Offline("Mac Mini"),
            TodoRefResolver.resolve(backend, "missing_99", preferredMacId = "mac-3"),
        )
        assertTrue(TodoRefResolver.resolve(backend, "todo_42", "mac-3") is TodoRefResolution.Found)

        val offlineBackend = FakeTodoBackend(initialState = EngineState(macs = listOf(mac3)))
        val offlineRes = TodoRefResolver.resolve(offlineBackend, "todo_42", preferredMacId = "mac-3")
        assertTrue(offlineRes is TodoRefResolution.Offline)
        assertEquals("Mac Mini", (offlineRes as TodoRefResolution.Offline).macName)

        val unpairedBackend = FakeTodoBackend(initialState = EngineState(macs = emptyList()))
        val unpairedRes = TodoRefResolver.resolve(unpairedBackend, "todo_42")
        assertTrue(unpairedRes is TodoRefResolution.Failed)
        assertEquals(TodoFailure.NoMacs, (unpairedRes as TodoRefResolution.Failed).failure)
    }

    // MARK: 6. Thread filtering & text validation

    @Test
    fun threadFilterAndTextValidation_enforceWireLimits() {
        val detail = TodoDetail(
            todoId = "t1",
            found = true,
            state = "claimed",
            text = "Check logs",
            claimedBy = "claude",
            thread = listOf(
                TodoThreadEntry(id = "e1", atMs = 1L, human = true, kind = "note", text = "Please check prod logs"),
                TodoThreadEntry(id = "e2", atMs = 2L, human = false, kind = "future_unknown_kind", text = "Ignored"),
                TodoThreadEntry(id = "e3", atMs = 3L, human = false, kind = "question", text = "Which env?"),
            ),
            threadTotal = 5,
        )
        val visible = TodoThreadFilter.visibleEntries(detail)
        assertEquals(listOf("e1", "e3"), visible.map { it.id })
        assertEquals(2, TodoThreadFilter.leftOutCount(detail))
        assertTrue(TodoThreadFilter.acceptsNotes(detail))
        assertEquals("claude", TodoThreadFilter.releasableClaim(detail))

        val doneDetail = detail.copy(state = "done")
        assertFalse(TodoThreadFilter.acceptsNotes(doneDetail))
        assertNull(TodoThreadFilter.releasableClaim(doneDetail))

        assertFalse(TodoTextValidation.evaluate("   ").isValid)
        val nearLimit = "a".repeat(Wire.TODO_TEXT_MAX_CHARS - 100)
        val nearState = TodoTextValidation.evaluate(nearLimit)
        assertTrue(nearState.isValid)
        assertTrue(nearState.showCounter)
        assertFalse(nearState.isOverLimit)

        val overLimit = "a".repeat(Wire.TODO_TEXT_MAX_CHARS + 1)
        val overState = TodoTextValidation.evaluate(overLimit)
        assertFalse(overState.isValid)
        assertTrue(overState.isOverLimit)
        assertNotNull(TodoAgentNames.badgeKind("Claude Code"))
        assertEquals("DeepSeek Harness", TodoAgentNames.label("dsh"))
    }

    @Test
    fun completionUndoRequiresHistoryForThatExactId() {
        val list = ProjectTodos("p", name = "P", history = listOf(TodoDoneItem("a", "same")))
        val ack = TodoAck("m", "ok", list = list)
        assertTrue(TodoWriteResult(ack).canRestore("a"))
        assertFalse(TodoWriteResult(ack).canRestore("b"))
        assertFalse(TodoWriteResult(ack.copy(list = null)).canRestore("a"))
        assertFalse(TodoWriteResult(ack.copy(list = list.copy(history = emptyList()))).canRestore("a"))
    }

    @Test
    fun claimerCandidatesRequireTheSameMacProjectAndKind() {
        val project = ProjectRef(key = "sample", name = "Sample")
        val agents = listOf(
            agentItem("m", "a", "working", project), agentItem("m", "b", "idle", project),
            agentItem("other", "c", "working", project), agentItem("m", "d", "working", project.copy(key = "other")),
        )
        val detail = TodoDetail("t", state = "claimed", text = "x", claimedBy = "claude",
            project = TodoDetailProject(TodoProjectId.of("sample"), "Sample"))
        assertEquals(listOf("a", "b"), claimerCandidates(agents, "m", detail).map { it.agentKey })
        assertTrue(claimerCandidates(agents, "m", detail.copy(project = null)).isEmpty())
    }

    @Test
    fun reminderUsesOnlyTheAcknowledgedIdAndReportsPartialSuccess() = runTest {
        val mac = macState("a", "A", MacLink.ONLINE, todos = true, messageRefs = true)
        val backend = FakeTodoBackend(EngineState(macs = listOf(mac)))
        val store = TodosStore(backend, backgroundScope)
        val target = OpenedTodoProject("a", "A", TodoProjectRow("p", "Project"))
        val list = ProjectTodos("p", name = "Project", pending = listOf(TodoItem("other", "same")))
        backend.apply = { op ->
            if (op.op == "add") TodoAck(op.clientMsgId, "ok", todoId = "added", list = list)
            else TodoAck(op.clientMsgId, "rejected")
        }
        val created = mutableListOf<Boolean>()
        assertNull(store.addTodo(target, "same", true) { created.add(it) })
        assertEquals(listOf(true), created)
        assertEquals("added", backend.writes.last().todoId)
        backend.apply = { throw BackendException.TimedOut() }
        repeat(2) {
            val error = store.addTodo(target, "same", false) { created.add(it) }
            assertEquals(TodoNotice.Unconfirmed, error)
        }
        assertEquals(listOf(true), created)
    }

    @Test
    fun waitingQuestionRequiresOneActiveCardForThisTodoOnThisMac() {
        val project = ProjectRef("sample", "Sample")
        val agent = AgentRef("agent", "Agent")
        val detail = TodoDetail(
            "t1", state = "waiting", text = "Review  draft",
            project = TodoDetailProject(TodoProjectId.of(project.key), project.name),
            thread = listOf(TodoThreadEntry("q1", 0, kind = "question", text = "Proceed?")),
        )
        fun card(id: String, text: String): InboxItem {
            val view = RequestView(
                id, kind = "ask", createdAt = 0, agent = agent, project = project,
                source = "Todo question", contentHash = "hash",
                ask = AskView(false, MessageView("Todo: $text", emptyList()),
                    listOf(QuestionView("Proceed?", emptyList())), false, true),
            )
            return InboxItem("a", "Mac", id, RequestSummary(id, "ask", project, agent,
                createdAt = 0, preview = "", contentHash = "hash", size = 0), view, 0, false, RequestState.Pending)
        }
        val match = card("r1", "Review draft")
        val other = card("r2", "Review release")
        assertEquals(match, pendingQuestion(listOf(other, match), "a", detail))
        assertNull(pendingQuestion(listOf(other), "a", detail))
        assertNull(pendingQuestion(listOf(match), "b", detail))
        assertNull(pendingQuestion(listOf(match, card("r3", "Review draft")), "a", detail))
        val exact = card("todo-question/t1/q1", "Earlier text")
        assertEquals(exact, pendingQuestion(listOf(match, exact), "a", detail))
    }

    // MARK: Test fixtures

    private fun listed(macId: String, macName: String, row: TodoProjectRow) =
        TodoListedProject(macId = macId, macName = macName, row = row)

    private fun macState(
        id: String,
        name: String,
        link: MacLink,
        todos: Boolean,
        messageRefs: Boolean,
    ): MacState = MacState(
        id = id,
        name = name,
        macName = name,
        link = link,
        caps = Caps(
            newTask = true,
            interject = true,
            watch = true,
            todos = todos,
            messageRefs = messageRefs,
        ),
        pairedAtMs = 1_000L,
    )

    private fun agentItem(
        macId: String,
        key: String,
        state: String,
        project: ProjectRef,
    ): AgentItem = AgentItem(
        macId = macId,
        macName = "MacBook Pro",
        view = AgentView(
            key = key,
            kind = "claude",
            kindLabel = "Claude Code",
            sessionId = "sess-$key",
            title = "Sample session",
            project = project,
            state = state,
            startedAt = 1_000L,
            lastActivityAt = 2_000L,
        ),
    )

    private class FakeTodoBackend(
        initialState: EngineState,
        private val detailsByKey: Map<Pair<String, String>, TodoDetail> = emptyMap(),
    ) : RemoteBackend {
        private val _state = MutableStateFlow(initialState)
        override val state: StateFlow<EngineState> = _state
        private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 8)
        override val events: SharedFlow<EngineEvent> = _events

        override suspend fun todoDetail(macId: String, todoId: String): TodoDetail {
            val mac = _state.value.macs.firstOrNull { it.id == macId } ?: throw BackendException.UnknownMac()
            if (mac.link != MacLink.ONLINE) throw BackendException.MacOffline()
            return detailsByKey[macId to todoId]
                ?: TodoDetail(todoId = todoId, found = false, state = "gone", text = "")
        }

        override suspend fun start() = Unit
        override suspend fun setUiForeground(foreground: Boolean) = Unit
        override suspend fun setServiceActive(active: Boolean) = Unit
        override suspend fun setInactive() = Unit
        override suspend fun refresh() = Unit
        override suspend fun checkLink(macId: String) = Unit
        override suspend fun handleNetworkPathChanged(satisfied: Boolean, interfaceFingerprint: String) = Unit
        override suspend fun setDeviceName(name: String) = Unit
        override suspend fun setDeviceIcon(icon: String?) = Unit
        override suspend fun startPairing(code: String) = Unit
        override suspend fun cancelPairing() = Unit
        override suspend fun finishPairing() = Unit
        override suspend fun unpair(macId: String) = Unit
        override suspend fun renameMac(macId: String, alias: String?) = Unit
        override suspend fun setMacIcon(macId: String, icon: String?) = Unit
        override suspend fun forgetAll() = Unit
        override suspend fun requestState(id: String): RequestState? = null
        override suspend fun markSeen(macId: String, requestId: String) = Unit
        override suspend fun prioritizeRequest(macId: String, requestId: String) = Unit
        override suspend fun submitAnswer(
            macId: String,
            requestId: String,
            action: String,
            answers: List<AnswerItem>,
            todoIds: List<String>,
            directive: AnswerDirective?,
            annotations: List<AnnotationItem>,
            attachmentAnnotations: List<AttachmentAnnotationGroup>,
            wake: Boolean,
        ): String = ""
        override suspend fun submitConfirm(
            macId: String,
            requestId: String,
            wireIndex: Int?,
            dismiss: Boolean,
            input: String?,
        ): String = ""
        override suspend fun retrySubmission(clientMsgId: String) = Unit
        override suspend fun discardSubmission(clientMsgId: String) = Unit
        override suspend fun removeRequestForNow(macId: String, requestId: String) = Unit
        override suspend fun upload(macId: String, requestId: String, source: UploadSource, progress: (Double) -> Unit): String = ""
        override suspend fun download(macId: String, asset: AssetRef, progress: (Double) -> Unit): File = error("unused")
        override suspend fun setFollow(macId: String, agentKey: String, on: Boolean) = Unit
        override suspend fun watch(macId: String, agentKey: String, open: Boolean) = Unit
        override suspend fun sendInterject(
            macId: String,
            agentKey: String,
            text: String,
            files: List<UploadSource>,
            clientMsgId: String?,
            progress: (Double) -> Unit,
        ): InterjectOutcome = InterjectOutcome("ok", 0)
        override suspend fun clearInterject(macId: String, agentKey: String): Int = 0
        override suspend fun queryInterject(macId: String, agentKey: String): InterjectInfo = InterjectInfo(0, null)
        override suspend fun loadTaskOptions(macId: String, forceReload: Boolean, agentKind: String?) = Unit
        override suspend fun loadTaskSkills(macId: String, workspaceId: String, agentKind: String, forceReload: Boolean) = Unit
        override suspend fun loadTaskTodos(macId: String, workspaceId: String) = Unit
        override suspend fun createTask(macId: String, draft: TaskDraft, progress: (Double) -> Unit): String = ""
        override suspend fun retryTask(id: String) = Unit
        override suspend fun dismissTask(id: String) = Unit
        override suspend fun takeSlot(macId: String) = Unit
        override suspend fun setAway(macId: String, on: Boolean, note: String?) = Unit
        override suspend fun setHostMute(macId: String, muted: Boolean, allAgents: Boolean): AwayMuteResult = error("unused")
        override suspend fun setAgentMute(macId: String, agent: String, muted: Boolean): AwayMuteResult = error("unused")
        override suspend fun setSessionAway(macId: String, sessionId: String, setting: AwaySessionSetting, note: String?) = Unit
        override suspend fun endAllAway() = Unit
        override suspend fun todoProjects(macId: String): TodoProjects = TodoProjects(rev = 1L, mode = "local", projects = emptyList())
        override suspend fun todoList(macId: String, projectId: String): ProjectTodos = ProjectTodos(id = projectId, name = projectId)
        val writes = mutableListOf<TodoOperation>()
        var apply: suspend (TodoOperation) -> TodoAck = { TodoAck(it.clientMsgId, "ok") }
        override suspend fun todoApply(macId: String, operation: TodoOperation): TodoAck {
            writes.add(operation)
            return apply(operation)
        }
        override suspend fun todoWatch(macId: String, on: Boolean) = Unit
        override suspend fun sessionHistory(
            macId: String,
            agentKey: String,
            beforeMs: Long,
            beforeId: String?,
            limit: Int,
        ): SessionHistory = SessionHistory(reqId = "r1", agentKey = agentKey)
        override suspend fun sessionExchange(macId: String, id: String): SessionExchange? = null
        override suspend fun history(): List<HistoryEntry> = emptyList()
        override suspend fun titleTimelines(): Map<String, List<SessionTitleChange>> = emptyMap()
        override suspend fun deleteHistory(id: String) = Unit
        override suspend fun clearHistory() = Unit
        override suspend fun updatePushToken(token: ByteArray?) = Unit
        override suspend fun refreshTraffic() = Unit
    }
}
