package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.ProjectTodos
import com.naituw.humaninloop.protocol.TodoAck
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.TodoOperation
import com.naituw.humaninloop.protocol.TodoProjectRow
import com.naituw.humaninloop.protocol.TodoProjects
import com.naituw.humaninloop.protocol.TodoSyncInfo
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodosStoreTest {
    @Test
    fun offlineSelectionCannotInheritProjectsOrAcceptLateReplies() = runTest {
        val backend = Backend(mac("a"), mac("b", MacLink.MAC_OFFLINE))
        val store = TodosStore(backend, backgroundScope)
        store.refresh()
        assertEquals("a", store.uiState.value.servedByMacId)
        val entered = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<TodoProjects>()
        backend.projects = {
            entered.complete(Unit)
            reply.await()
        }
        val late = async { store.refresh() }
        entered.await()
        store.selectSource(TodoSource.Mac("b"))
        fun assertIsolated() {
            val state = store.uiState.value
            assertEquals(TodoSource.Mac("b"), state.source)
            assertEquals(TodoLoadState.Failed(TodoFailure.Offline), state.loadState)
            assertNull(state.servedByMacId)
            assertNull(state.projects)
            assertNull(state.syncLine)
            assertTrue(state.listedProjects.isEmpty() && state.sections.isEmpty())
        }
        assertIsolated()
        reply.complete(sampleProjects("a"))
        late.await()
        assertIsolated()
        assertFalse(store.applyMutation("a", "p", TodoMutation.Add("tmp", "wrong source")))
        assertTrue(backend.writes.isEmpty())
    }

    @Test
    fun mergedSourceIncludesEachSyncedMacAndSkipsStandaloneMacs() = runTest {
        val backend = Backend(mac("a"), mac("b"), mac("c"))
        backend.projects = { sampleProjects(it, if (it == "c") "local" else "icloud") }
        val store = TodosStore(backend, backgroundScope)
        store.refresh()
        val state = store.uiState.value
        assertEquals(TodoSource.ICloud, state.source)
        assertEquals(listOf("a", "b"), state.sections.map { it.macId })
        assertEquals(listOf(TodoSource.ICloud, TodoSource.Mac("c")), state.choices.map { it.source })
    }

    @Test
    fun rejectionRollsBackAndMissingProjectBlocksAllWrites() = runTest {
        val backend = Backend(mac("a"))
        val store = TodosStore(backend, backgroundScope)
        store.refresh()
        val original = store.loadList("a", "p")
        for (op in listOf(TodoMutation.Add("tmp", "new"), TodoMutation.Remove("1"), TodoMutation.Reorder(listOf("2", "1")))) {
            assertFalse(store.applyMutation("a", "p", op))
            assertEquals(original, store.uiState.value.listsByKey[TodosStore.key("a", "p")])
        }
        backend.list = original.copy(found = false)
        store.loadList("a", "p")
        assertFalse(store.applyMutation("a", "p", TodoMutation.Add("tmp", "new")))
        assertFalse(store.sendCollabOp("a", "p", "remind", "1", on = true))
        assertEquals(3, backend.writes.size)
    }

    @Test
    fun lateRejectedEditRefreshesInsteadOfReplacingASubsequentEdit() = runTest {
        val backend = Backend(mac("a"))
        val store = TodosStore(backend, backgroundScope)
        store.refresh()
        val original = store.loadList("a", "p")
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        backend.apply = { op ->
            if (op.op == "remove") {
                started.complete(Unit)
                finish.await()
                TodoAck(op.clientMsgId, "rejected")
            } else {
                backend.list = original.copy(pending = listOf(TodoItem("1", "one"), TodoItem("2", "edited")))
                TodoAck(op.clientMsgId, "ok", list = backend.list)
            }
        }
        val rejected = async { store.mutate("a", "p", TodoMutation.Remove("1")) }
        started.await()
        assertTrue(store.applyMutation("a", "p", TodoMutation.Edit("2", "edited")))
        finish.complete(Unit)
        assertFalse(rejected.await().accepted)
        yield()
        assertEquals(2, backend.reads)
        assertEquals(backend.list, store.uiState.value.listsByKey[TodosStore.key("a", "p")])
    }

    @Test
    fun switchingWhileAnEditIsPendingDoesNotPublishItsAckOnTheNewSource() = runTest {
        val backend = Backend(mac("a"), mac("b"))
        val store = TodosStore(backend, backgroundScope)
        store.refresh()
        store.loadList("a", "p")
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        backend.apply = { op ->
            started.complete(Unit)
            finish.await()
            TodoAck(op.clientMsgId, "rejected", list = backend.list)
        }
        val pending = async { store.mutate("a", "p", TodoMutation.Remove("1")) }
        started.await()
        store.selectSource(TodoSource.Mac("b"))
        finish.complete(Unit)
        pending.await()
        assertNull(store.uiState.value.notice)
        assertTrue(store.uiState.value.listsByKey.isEmpty())
        assertEquals(listOf("b"), store.uiState.value.listedProjects.map { it.macId })
    }

    @Test
    fun sharedWatchEndsOnlyAfterLastReaderLeaves() = runTest {
        val backend = Backend(mac("a"))
        val store = TodosStore(backend, backgroundScope)
        store.withWatch("a") {
            store.withWatch("a") { assertEquals(listOf(true), backend.watches) }
            assertEquals(listOf(true), backend.watches)
        }
        assertEquals(listOf(true, false), backend.watches)
    }

    private fun mac(id: String, link: MacLink = MacLink.ONLINE) = MacState(
        id, id, id, link = link, pairedAtMs = 0,
        caps = Caps(newTask = true, interject = true, watch = true, todos = true, messageRefs = true),
    )

    private fun sampleProjects(id: String, mode: String = "local") = TodoProjects(
        rev = 1, mode = mode, sync = TodoSyncInfo(),
        projects = listOf(TodoProjectRow("p", id, scope = "localOnly", pending = 2)),
    )

    private inner class Backend(vararg macs: MacState) : RemoteBackend by (Proxy.newProxyInstance(
        RemoteBackend::class.java.classLoader, arrayOf(RemoteBackend::class.java),
    ) { _, method, _ -> error("Unexpected call to ${method.name}") } as RemoteBackend) {
        override val state = MutableStateFlow(EngineState(macs = macs.toList()))
        override val events = MutableSharedFlow<EngineEvent>()
        val writes = mutableListOf<TodoOperation>()
        val watches = mutableListOf<Boolean>()
        var projects: suspend (String) -> TodoProjects = { sampleProjects(it) }
        var apply: suspend (TodoOperation) -> TodoAck = { TodoAck(it.clientMsgId, "rejected") }
        var reads = 0
        var list = ProjectTodos("p", name = "Project", pending = listOf(TodoItem("1", "one"), TodoItem("2", "two")))

        override suspend fun todoProjects(macId: String) = projects(macId)
        override suspend fun todoList(macId: String, projectId: String): ProjectTodos {
            reads++
            return list
        }
        override suspend fun todoApply(macId: String, operation: TodoOperation): TodoAck {
            writes.add(operation)
            return apply(operation)
        }
        override suspend fun todoWatch(macId: String, on: Boolean) {
            watches.add(on)
        }
    }
}
