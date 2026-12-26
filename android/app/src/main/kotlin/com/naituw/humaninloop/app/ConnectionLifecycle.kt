package com.naituw.humaninloop.app

import androidx.annotation.MainThread
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.feature.macssettings.KeepaliveState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class ConnectionLifecycleState(
    val visible: Boolean = false,
    val service: KeepaliveState = KeepaliveState.PAUSED,
)

/** Process visibility survives activity recreation, permission dialogs, and singleTop intents. */
internal class ConnectionLifecycle(
    private val start: () -> KeepaliveState,
    private val stop: () -> Unit,
) : DefaultLifecycleObserver {
    private val current = MutableStateFlow(ConnectionLifecycleState())
    val state = current.asStateFlow()
    private var eligible = false

    /**
     * Synchronous foreground hint invoked from `MainActivity.onStart()` so opening the app never
     * races ahead of `ProcessLifecycleOwner.onStart()` and posts a duplicate system notification.
     */
    @MainThread
    fun onActivityStarted() {
        if (!current.value.visible) {
            current.value = current.value.copy(visible = true)
        }
        if (eligible) requestStart()
    }

    override fun onStart(owner: LifecycleOwner) {
        onActivityStarted()
    }

    override fun onStop(owner: LifecycleOwner) {
        current.value = current.value.copy(visible = false)
    }

    @MainThread
    fun updateEligibility(
        enabled: Boolean,
        paired: Boolean,
        demo: Boolean,
        boot: Boolean = false,
        retry: Boolean = false,
    ) {
        val wasEligible = eligible
        eligible = enabled && paired && !demo
        if (!eligible) {
            val previous = current.value.service
            current.value = current.value.copy(service = KeepaliveState.PAUSED)
            if (previous == KeepaliveState.ACTIVE || previous == KeepaliveState.STARTING) stop()
        } else if (boot || (current.value.visible && (retry || !wasEligible))) {
            requestStart()
        }
    }

    private fun requestStart() {
        val previous = current.value.service
        if (previous == KeepaliveState.ACTIVE || previous == KeepaliveState.STARTING) return
        current.value = current.value.copy(service = start())
    }

    @MainThread
    fun serviceStarted() {
        current.value = current.value.copy(service = KeepaliveState.ACTIVE)
    }

    @MainThread
    fun serviceFailed(reason: KeepaliveState) {
        current.value = current.value.copy(service = reason)
    }

    @MainThread
    fun serviceStopped() {
        // Android also calls onDestroy after a failed promotion. Keep the failure visible.
        if (current.value.service == KeepaliveState.ACTIVE || current.value.service == KeepaliveState.STARTING) {
            current.value = current.value.copy(service = KeepaliveState.PAUSED)
        }
    }

    /** Complete each transition before starting another, and keep the connection during handoff. */
    suspend fun bind(backend: RemoteBackend) {
        state.collect { next ->
            if (next.service == KeepaliveState.ACTIVE) backend.setServiceActive(true)
            backend.setUiForeground(next.visible)
            if (next.service != KeepaliveState.ACTIVE) backend.setServiceActive(false)
        }
    }
}
