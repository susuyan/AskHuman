package com.naituw.humaninloop.app

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.naituw.humaninloop.app.service.AskHumanConnectionService
import com.naituw.humaninloop.app.service.ConnectionServiceStatus
import com.naituw.humaninloop.app.service.attemptForegroundService
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.feature.macssettings.KeepaliveState
import com.naituw.humaninloop.mock.MockBackend
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionLifecycleTest {
    private val process = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }

    @Test
    fun visibleProcessSurvivesTransientPausesAndSerializesRapidChanges() = runTest {
        for (keepalive in listOf(false, true)) {
            val controller = ConnectionLifecycle({ KeepaliveState.STARTING }, {})
            val closing = CompletableDeferred<Unit>()
            val mock = MockBackend(scope = backgroundScope)
            val backend = object : RemoteBackend by mock {
                override suspend fun setUiForeground(foreground: Boolean) {
                    if (!foreground && state.value.uiForeground) closing.await()
                    mock.setUiForeground(foreground)
                }

                override suspend fun setInactive() = error("Visible activity must not arm the inactivity timer")
            }
            controller.onStart(process)
            if (keepalive) controller.serviceStarted()
            val job = backgroundScope.launch { controller.bind(backend) }
            runCurrent()
            controller.onPause(process)
            advanceTimeBy(11_000)
            controller.onResume(process)
            advanceTimeBy(11_000)
            assertTrue(backend.state.value.uiForeground)
            assertEquals(keepalive, backend.state.value.serviceActive)

            controller.onStop(process)
            runCurrent()
            controller.onStart(process)
            runCurrent()
            closing.complete(Unit)
            runCurrent()
            assertTrue(backend.state.value.uiForeground)
            controller.onStop(process)
            runCurrent()
            assertFalse(backend.state.value.uiForeground)
            assertEquals(keepalive, backend.state.value.foreground)
            job.cancel()
            mock.close()
        }
    }

    @Test
    fun bootRequiresALivePairedSessionAndEnabledPreference() {
        for (demo in listOf(false, true)) {
            for (paired in listOf(false, true)) {
                for (enabled in listOf(false, true)) {
                    var starts = 0
                    val controller = ConnectionLifecycle(
                        start = {
                            starts++
                            KeepaliveState.STARTING
                        },
                        stop = {},
                    )
                    controller.updateEligibility(enabled, paired, demo, boot = true)
                    assertEquals(if (enabled && paired && !demo) 1 else 0, starts)
                }
            }
        }
    }

    @Test
    fun serviceTitleRequiresAnOnlineMac() {
        assertEquals(R.string.app_name, ConnectionServiceStatus().titleRes)
        val waiting = ConnectionServiceStatus(totalMacs = 2, brokerConnected = true)
        assertEquals(R.string.app_name, waiting.titleRes)
        assertEquals(R.string.service_title_connecting, waiting.copy(connecting = true).titleRes)
        assertEquals(R.string.service_title, waiting.copy(connectedMacs = 1).titleRes)
    }

    @Test
    fun serviceFailuresPreserveTheSystemReason() {
        assertEquals(KeepaliveState.RESTRICTED, attemptForegroundService { throw IllegalStateException() })
        assertEquals(KeepaliveState.NOT_PERMITTED, attemptForegroundService { throw SecurityException() })
    }

    @Test
    fun failedBootAndPromotionWaitForForegroundOrExplicitRetry() {
        var starts = 0
        var stops = 0
        val controller = ConnectionLifecycle(
            start = { if (++starts == 1) KeepaliveState.RESTRICTED else KeepaliveState.STARTING },
            stop = { stops++ },
        )
        controller.updateEligibility(true, true, false)
        assertEquals(0, starts)
        controller.updateEligibility(true, true, false, boot = true)
        assertEquals(KeepaliveState.RESTRICTED, controller.state.value.service)
        controller.onStart(process)
        assertEquals(2, starts)
        controller.serviceFailed(KeepaliveState.NOT_PERMITTED)
        controller.serviceStopped()
        controller.updateEligibility(true, true, false)
        assertEquals(2, starts)
        assertEquals(KeepaliveState.NOT_PERMITTED, controller.state.value.service)
        controller.updateEligibility(true, true, false, retry = true)
        controller.updateEligibility(true, true, false)
        assertEquals(3, starts)
        assertEquals(KeepaliveState.STARTING, controller.state.value.service)
        controller.serviceStarted()
        assertEquals(KeepaliveState.ACTIVE, controller.state.value.service)
        controller.updateEligibility(false, true, false)
        assertEquals(1, stops)
        assertEquals(KeepaliveState.PAUSED, controller.state.value.service)
    }

    @Test
    fun activityStartMarksForegroundSynchronouslyBeforeProcessLifecycle() {
        var starts = 0
        val controller = ConnectionLifecycle(
            start = {
                starts++
                KeepaliveState.STARTING
            },
            stop = {},
        )
        controller.updateEligibility(enabled = true, paired = true, demo = false)
        assertFalse(controller.state.value.visible)
        assertEquals(0, starts)

        controller.onActivityStarted()
        assertTrue(controller.state.value.visible)
        assertEquals(1, starts)

        // Subsequent ProcessLifecycleOwner.onStart() is idempotent and does not double-start.
        controller.onStart(process)
        assertTrue(controller.state.value.visible)
        assertEquals(1, starts)
    }

    @Test
    fun keepaliveAlarmIntervalStaysInsideBrokerLwtWindowAndShortensDuringBackoff() {
        val connected = ConnectionServiceStatus(connectedMacs = 1, totalMacs = 1, brokerConnected = true)
        val connectedInterval = AskHumanConnectionService.keepaliveIntervalMs(connected, keepAliveSecs = 60)
        assertEquals(45_000L, connectedInterval)
        assertTrue(connectedInterval < 60 * 1_500L)

        val backoff = ConnectionServiceStatus(totalMacs = 1, brokerConnected = false, brokerError = true)
        assertEquals(30_000L, AskHumanConnectionService.keepaliveIntervalMs(backoff, keepAliveSecs = 60))
    }
}
