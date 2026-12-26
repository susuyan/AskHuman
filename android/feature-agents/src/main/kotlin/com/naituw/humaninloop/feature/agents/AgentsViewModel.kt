package com.naituw.humaninloop.feature.agents

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TaskDraft
import com.naituw.humaninloop.engine.TaskProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Compact navigation removes the list and detail compositions. Keep their session state together. */
internal class AgentsViewModel : ViewModel() {
    var macFilter by mutableStateOf<String?>(null)
    val pendingMessages = mutableStateMapOf<String, InterjectAttempt>()
    val taskDrafts = mutableStateMapOf<String, TaskDraft>()

    // The engine can report a reply timeout before the Mac finishes matching a launched process.
    private val launched = mutableStateMapOf<String, Boolean>()
    val retrying = mutableStateMapOf<String, Boolean>()
    val retryErrors = mutableStateMapOf<String, String>()

    fun creationComplete(task: TaskProgress): Boolean =
        task.launched || task.foundAgent || task.unmatched || task.id in launched

    fun retry(backend: RemoteBackend, task: TaskProgress, fallback: String) {
        val current = backend.state.value
        if (task.id in retrying || current.tasks.none { it.id == task.id && it.canRetry } ||
            current.macs.none { it.id == task.macId && it.link == MacLink.ONLINE }
        ) return
        retrying[task.id] = true
        retryErrors.remove(task.id)
        viewModelScope.launch {
            try {
                backend.retryTask(task.id)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                retryErrors[task.id] = error.message ?: fallback
            } finally {
                retrying.remove(task.id)
            }
        }
    }

    fun retainUntilResolved(backend: RemoteBackend, id: String, draft: TaskDraft) {
        taskDrafts[id] = draft
        viewModelScope.launch { trackLaunch(backend.state, id) }
    }

    suspend fun trackLaunch(states: StateFlow<EngineState>, id: String) {
        states.first { state ->
            val task = state.tasks.firstOrNull { it.id == id }
            if (task?.launched == true) {
                launched[id] = true
                taskDrafts.remove(id)
            }
            task == null || task.foundAgent || task.unmatched
        }
        taskDrafts.remove(id)
        launched.remove(id)
        retryErrors.remove(id)
    }
}

@Composable
internal fun agentsViewModel(backend: RemoteBackend): AgentsViewModel =
    viewModel(key = "agents-${System.identityHashCode(backend)}")
