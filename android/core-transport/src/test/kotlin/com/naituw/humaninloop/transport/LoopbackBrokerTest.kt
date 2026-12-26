package com.naituw.humaninloop.transport

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoopbackBrokerTest {

    private fun connectClient(
        broker: LoopbackBroker,
        user: String = "u1",
        password: String = "pw",
        will: BrokerWill? = null,
        trafficObserver: TrafficObserver = TrafficObserver.NoOp,
    ): LoopbackClient {
        val client = broker.makeClient(trafficObserver)
        client.connect(
            endpoint = BrokerEndpoint(BrokerEndpoint.Kind.TLS, "mq.example.com", 8883),
            params = BrokerConnectParams(
                clientId = "c-${System.nanoTime()}",
                username = user,
                password = password,
                will = will,
            ),
        )
        return client
    }

    @Test
    fun badCredentialsAreReportedAsAuthFailure() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = connectClient(broker, password = "wrong")

        client.events.test {
            assertEquals(
                BrokerEvent.Disconnected(
                    reason = "bad credentials",
                    authFailed = true,
                    requested = false,
                    attempt = 0L,
                ),
                awaitItem(),
            )
            cancelAndIgnoreRemainingEvents()
        }
        assertFalse(client.isConnected)
        assertTrue(client.connectionState.value is ConnectionState.Refused)
    }

    @Test
    fun topicsOutsideUsersNamespaceAreRefused() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = connectClient(broker)

        client.events.test {
            assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.TLS, 0L), awaitItem())
            client.subscribe(listOf("ah/u1/d/x", "ah/other/d/x"))
            assertEquals(
                BrokerEvent.Subscribed(topics = listOf("ah/u1/d/x"), failed = listOf("ah/other/d/x")),
                awaitItem(),
            )
            cancelAndIgnoreRemainingEvents()
        }

        assertFalse(client.publish("ah/other/u/x", byteArrayOf(1), retain = false))
    }

    @Test
    fun retainedMessagesDeliveredOnSubscribeWithWildcardsInSortedOrder() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val publisher = connectClient(broker)
        assertTrue(publisher.publish("ah/u1/s/mac2", "two".encodeToByteArray(), retain = true))
        assertTrue(publisher.publish("ah/u1/s/mac1", "one".encodeToByteArray(), retain = true))
        assertTrue(publisher.publish("ah/u1/d/phone", "down".encodeToByteArray(), retain = true))

        val subscriber = connectClient(broker)
        subscriber.events.test {
            assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.TLS, 0L), awaitItem())
            subscriber.subscribe(listOf("ah/u1/s/+"))
            assertEquals(BrokerEvent.Subscribed(listOf("ah/u1/s/+"), emptyList()), awaitItem())

            val first = awaitItem() as BrokerEvent.Message
            val second = awaitItem() as BrokerEvent.Message
            assertTrue(first.retained)
            assertTrue(second.retained)
            assertEquals(listOf("ah/u1/s/mac1", "ah/u1/s/mac2"), listOf(first.topic, second.topic))
            assertArrayEquals("one".encodeToByteArray(), first.payload)
            assertArrayEquals("two".encodeToByteArray(), second.payload)
            cancelAndIgnoreRemainingEvents()
        }
        assertNull(broker.retainedPayload("ah/u1/nothing"))
    }

    @Test
    fun multiLevelHashWildcardAndUnsubscribeWork() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val mac = connectClient(broker)
        val phone = connectClient(broker)

        phone.events.test {
            assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.TLS, 0L), awaitItem())
            phone.subscribe(listOf("ah/u1/#"))
            assertEquals(BrokerEvent.Subscribed(listOf("ah/u1/#"), emptyList()), awaitItem())

            assertTrue(mac.publish("ah/u1/d/phone/nested", "hello".encodeToByteArray(), retain = false))
            val msg = awaitItem() as BrokerEvent.Message
            assertEquals("ah/u1/d/phone/nested", msg.topic)
            assertFalse(msg.retained)

            phone.unsubscribe(listOf("ah/u1/#"))
            assertTrue(mac.publish("ah/u1/d/phone/nested", "after-unsub".encodeToByteArray(), retain = false))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun emptyRetainedPayloadClearsRetainedEntry() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val client = connectClient(broker)
        assertTrue(client.publish("ah/u1/s/a", byteArrayOf(1), retain = true))
        assertNotNull(broker.retainedPayload("ah/u1/s/a"))

        assertTrue(client.publish("ah/u1/s/a", ByteArray(0), retain = true))
        assertNull(broker.retainedPayload("ah/u1/s/a"))
    }

    @Test
    fun lastWillPublishedOnDropButNotOnCleanDisconnect() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val will = BrokerWill(topic = "ah/u1/s/dev", payload = "gone".encodeToByteArray())

        val crashing = connectClient(broker, will = will)
        crashing.drop()
        assertArrayEquals("gone".encodeToByteArray(), broker.retainedPayload("ah/u1/s/dev"))

        assertTrue(connectClient(broker).publish("ah/u1/s/dev", "here".encodeToByteArray(), retain = true))
        val polite = connectClient(broker, will = will)
        polite.disconnect()
        assertArrayEquals("here".encodeToByteArray(), broker.retainedPayload("ah/u1/s/dev"))
    }

    @Test
    fun refusedKindsAndOversizedPayloadAndLatencyHooksWork() = runTest {
        val broker = LoopbackBroker(mapOf("u1" to "pw"))
        val sent = mutableListOf<Triple<String, Int, Boolean>>()
        val received = mutableListOf<Pair<String, Int>>()
        val observer = object : TrafficObserver {
            override fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean) {
                assertTrue(wireBytes > payloadBytes)
                sent += Triple(topic, payloadBytes, confirmed)
            }

            override fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean) {
                assertTrue(wireBytes > payloadBytes)
                received += topic to payloadBytes
            }
        }

        val client = broker.makeClient(observer)
        client.refusedKinds = setOf(BrokerEndpoint.Kind.TLS)
        client.connect(
            BrokerEndpoint(BrokerEndpoint.Kind.TLS, "mq.example.com", 8883),
            BrokerConnectParams(clientId = "c", username = "u1", password = "pw", maxPacketBytes = 16),
        )
        client.connect(
            BrokerEndpoint(BrokerEndpoint.Kind.WSS, "mq.example.com", 8084),
            BrokerConnectParams(clientId = "c", username = "u1", password = "pw", maxPacketBytes = 16),
        )
        assertEquals(listOf(BrokerEndpoint.Kind.TLS, BrokerEndpoint.Kind.WSS), client.attempts)

        client.subscribe(listOf("ah/u1/d/phone"))
        client.publishDelayMs = 250L
        assertTrue(client.publish("ah/u1/d/phone", ByteArray(8), retain = false))
        assertEquals(250L, currentTime)

        // Payload exceeding maxPacketBytes is rejected cleanly.
        assertFalse(client.publish("ah/u1/d/phone", ByteArray(32), retain = false))

        assertEquals(
            listOf(
                Triple("ah/u1/d/phone", 8, true),
                Triple("ah/u1/d/phone", 32, false),
            ),
            sent,
        )
        assertEquals(listOf("ah/u1/d/phone" to 8), received)
    }
}
