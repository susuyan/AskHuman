package com.naituw.humaninloop.transport

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ManagedBrokerConnectionTest {

    private fun testConfig(
        username: String = "u1",
        password: String = "pw",
        lastTransport: String? = null,
    ) = BrokerConfig(
        host = "mq.example.com",
        port = 8883,
        wsPort = 8084,
        username = username,
        password = password,
        lastTransport = lastTransport,
    )

    @Test
    fun blackholedTlsTriggersTwoSecondFastFallbackToWss() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        client.blackholedKinds = setOf(BrokerEndpoint.Kind.TLS)

        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
        )

        managed.start(testConfig(), phoneId = "phone123456789012345678901")
        runCurrent()

        assertEquals(listOf(BrokerEndpoint.Kind.TLS), client.attempts)
        assertEquals(listOf(2_000L), client.connectTimeoutsMs)
        assertTrue(managed.connectionState.value is ConnectionState.Connecting)

        // Advance just past 2_000ms + 250ms grace -> switches to WSS with 8_000ms timeout.
        advanceTimeBy(2_251L)
        runCurrent()

        assertEquals(listOf(BrokerEndpoint.Kind.TLS, BrokerEndpoint.Kind.WSS), client.attempts)
        assertEquals(listOf(2_000L, 8_000L), client.connectTimeoutsMs)
        assertEquals(BrokerEndpoint.Kind.WSS, managed.lastWorkingTransport)
        assertTrue(managed.connectionState.value is ConnectionState.Connected)

        managed.stop(publishOfflinePresence = false)
    }

    @Test
    fun badCredentialsHaltReconnectLoopWithConnectionRefused() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "correct"))
        val client = broker.makeClient()
        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
        )

        managed.events.test {
            managed.start(testConfig(password = "wrong"), phoneId = "phone1")
            runCurrent()

            val refused = awaitItem()
            assertTrue("expected ConnectionRefused, got $refused", refused is BrokerEvent.ConnectionRefused)
            assertTrue((refused as BrokerEvent.ConnectionRefused).authFailed)

            val disconnected = awaitItem() as BrokerEvent.Disconnected
            assertTrue(disconnected.authFailed)

            assertTrue(managed.connectionState.value is ConnectionState.Refused)
            assertEquals(1, client.attempts.size)

            // Advancing five minutes must NOT trigger any hot retry loop.
            advanceTimeBy(300_000L)
            runCurrent()
            assertEquals(1, client.attempts.size)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun backoffIncreasesAcrossFailuresAndResetsOnStableConnection() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        client.refusedKinds = setOf(BrokerEndpoint.Kind.TLS, BrokerEndpoint.Kind.WSS)

        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
        )

        managed.start(testConfig(), phoneId = "phone1")
        runCurrent()
        // First cycle tried TLS + WSS, now in 1s backoff (attempt 1).
        assertEquals(2, client.attempts.size)
        val firstBackoff = managed.connectionState.value as ConnectionState.Backoff
        assertEquals(1, firstBackoff.attempt)
        assertEquals(1_000L, firstBackoff.retryAtMs)

        // Advance 1s -> second cycle fails -> 2s backoff (attempt 2).
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(4, client.attempts.size)
        val secondBackoff = managed.connectionState.value as ConnectionState.Backoff
        assertEquals(2, secondBackoff.attempt)
        assertEquals(3_000L, secondBackoff.retryAtMs)

        // Allow WSS to succeed on next cycle; verify backoff resets.
        client.refusedKinds = setOf(BrokerEndpoint.Kind.TLS)
        advanceTimeBy(2_000L)
        runCurrent()
        assertTrue(managed.connectionState.value is ConnectionState.Connected)

        // Drop again while both endpoints refused -> backoff starts back at 1s (attempt 1).
        client.refusedKinds = setOf(BrokerEndpoint.Kind.TLS, BrokerEndpoint.Kind.WSS)
        client.drop()
        runCurrent()
        val afterReset = managed.connectionState.value as ConnectionState.Backoff
        assertEquals(1, afterReset.attempt)
        assertEquals(currentTime + 1_000L, afterReset.retryAtMs)

        managed.stop(publishOfflinePresence = false)
    }

    @Test
    fun selfEchoProbeSucceedsOnHealthyLinkAndConsumesToken() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        val token = ByteArray(16) { (it + 1).toByte() }
        val probe = SelfEchoProbe(
            timeoutMs = 4_000L,
            tokenGenerator = { token },
            clockMs = { currentTime },
        )
        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
            echoProbe = probe,
        )

        managed.events.test {
            managed.start(testConfig(), phoneId = "phone1")
            runCurrent()
            assertTrue(awaitItem() is BrokerEvent.Connected)
            assertTrue(awaitItem() is BrokerEvent.Subscribed)

            client.publishDelayMs = 50L
            assertTrue(managed.probeLink())
            advanceTimeBy(50L)
            runCurrent()

            val echo = awaitItem() as BrokerEvent.SelfEchoResult
            assertTrue(echo.ok)
            assertEquals(50L, echo.latencyMs)
            // Raw 16-byte echo token must NOT leak downstream as a BrokerEvent.Message.
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }

        managed.stop(publishOfflinePresence = false)
    }

    @Test
    fun selfEchoProbeTimesOutAtFourSecondsOnZombieLinkAndReconnectsImmediately() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
        )

        managed.events.test {
            managed.start(testConfig(), phoneId = "phone1")
            runCurrent()
            assertTrue(awaitItem() is BrokerEvent.Connected)
            assertTrue(awaitItem() is BrokerEvent.Subscribed)
            assertEquals(1, client.attempts.size)

            // Simulate silent inbound death (PUBACK succeeds, echo never comes back).
            client.dropsInbound = true
            assertTrue(managed.probeLink(reconnectOnFailure = true))
            runCurrent()

            // Before 4s, no timeout yet.
            advanceTimeBy(3_999L)
            runCurrent()
            expectNoEvents()

            // At 4s, probe fails and immediately reconnects (zero backoff).
            advanceTimeBy(1L)
            runCurrent()

            val result = awaitItem() as BrokerEvent.SelfEchoResult
            assertFalse(result.ok)
            assertNotNull(result.reason)

            val closed = awaitItem() as BrokerEvent.Disconnected
            val connected = awaitItem() as BrokerEvent.Connected
            assertTrue(closed.attempt < connected.attempt)
            assertTrue(awaitItem() is BrokerEvent.Subscribed)
            assertEquals(2, client.attempts.size)
            assertFalse("fresh connection clears dropsInbound", client.dropsInbound)
            cancelAndIgnoreRemainingEvents()
        }

        managed.stop(publishOfflinePresence = false)
    }

    @Test
    fun cleanStopPublishesOfflinePresenceWithoutTriggeringLwt() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { 1_792_900_000_000L },
            jitterProvider = { 0.0 },
        )

        managed.start(testConfig(), phoneId = "phone1")
        runCurrent()
        assertTrue(managed.connectionState.value is ConnectionState.Connected)

        managed.stop(publishOfflinePresence = true)
        runCurrent()

        assertEquals(ConnectionState.Idle, managed.connectionState.value)
        val presence = broker.retainedPayload("ah/u1/s/phone1")?.decodeToString()
        assertEquals("""{"o":0,"t":1792900000,"r":"phone","fg":0}""", presence)
    }

    @Test
    fun selfEchoProbeFailsImmediatelyWhenPublishFails() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
        )

        managed.events.test {
            managed.start(testConfig(), phoneId = "phone1")
            runCurrent()
            assertTrue(awaitItem() is BrokerEvent.Connected)
            assertTrue(awaitItem() is BrokerEvent.Subscribed)

            client.failsPublishes = true
            assertTrue(managed.probeLink(reconnectOnFailure = true))
            runCurrent()

            // Must fail immediately at t = 0 rather than waiting the full 4-second timeout.
            assertEquals(0L, currentTime)
            val result = awaitItem() as BrokerEvent.SelfEchoResult
            assertFalse(result.ok)
            assertEquals(2, client.attempts.size)
            cancelAndIgnoreRemainingEvents()
        }

        managed.stop(publishOfflinePresence = false)
    }

    @Test
    fun missingSubackUsesBackoffAndResubscribesOnWake() = runTest {
        val client = LoopbackBroker(mapOf("u1" to "pw")).makeClient()
        val dropFirst = object : BrokerClient by client {
            var dropped = false
            override fun subscribe(topics: List<String>) {
                if (dropped) client.subscribe(topics) else dropped = true
            }
        }
        val managed = ManagedBrokerConnection(dropFirst, backgroundScope, { currentTime }, { 0.0 })
        managed.events.test {
            managed.start(testConfig().copy(publishTimeoutMs = 500L), "phone1")
            runCurrent()
            val first = awaitItem() as BrokerEvent.Connected
            advanceTimeBy(500L)
            runCurrent()
            assertEquals(first.attempt, (awaitItem() as BrokerEvent.Disconnected).attempt)
            assertTrue(managed.connectionState.value is ConnectionState.Backoff)
            managed.wakeBackoff()
            runCurrent()
            assertTrue(awaitItem() is BrokerEvent.Connected)
            assertTrue((awaitItem() as BrokerEvent.Subscribed).failed.isEmpty())
            advanceTimeBy(2_000L)
            runCurrent()
            assertTrue(managed.connectionState.value is ConnectionState.Connected)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun subackFailureTransitionsToRefusedAndHaltsRetries() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = broker.makeClient()
        val managed = ManagedBrokerConnection(
            client = client,
            scope = backgroundScope,
            clockMs = { currentTime },
            jitterProvider = { 0.0 },
        )

        managed.events.test {
            managed.start(
                brokerConfig = testConfig(),
                phoneId = "phone1",
                subscriptions = listOf("ah/u1/d/phone1", "ah/other/s/+"),
            )
            runCurrent()

            assertTrue(awaitItem() is BrokerEvent.Connected)
            val sub = awaitItem() as BrokerEvent.Subscribed
            assertEquals(listOf("ah/other/s/+"), sub.failed)
            val refused = awaitItem() as BrokerEvent.ConnectionRefused
            assertFalse(refused.authFailed)

            assertTrue(managed.connectionState.value is ConnectionState.Refused)
            advanceTimeBy(60_000L)
            runCurrent()
            assertEquals(1, client.attempts.size)
            managed.wakeBackoff()
            runCurrent()
            assertEquals(1, client.attempts.size)
            managed.reconnectNow()
            runCurrent()
            assertEquals(2, client.attempts.size)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
