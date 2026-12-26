package com.naituw.humaninloop.transport

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PoliciesTest {

    @Test
    fun tlsIsTriedBeforeWebSocketByDefault() {
        val plan = EndpointPlan.endpoints(
            host = "mq.example.com",
            port = 8883,
            wsPort = 8084,
            lastTransport = null,
            allowPlainLoopback = false,
        )
        assertEquals(
            listOf(
                BrokerEndpoint(BrokerEndpoint.Kind.TLS, "mq.example.com", 8883),
                BrokerEndpoint(BrokerEndpoint.Kind.WSS, "mq.example.com", 8084),
            ),
            plan,
        )
    }

    @Test
    fun lastWorkingTransportComesFirst() {
        val wssFirst = EndpointPlan.endpoints("mq.example.com", 8883, 8084, "wss", false)
        assertEquals(listOf(BrokerEndpoint.Kind.WSS, BrokerEndpoint.Kind.TLS), wssFirst.map { it.kind })

        val tlsFirst = EndpointPlan.endpoints("mq.example.com", 8883, 8084, "tls", false)
        assertEquals(listOf(BrokerEndpoint.Kind.TLS, BrokerEndpoint.Kind.WSS), tlsFirst.map { it.kind })
    }

    @Test
    fun singleTransportPortsRespectZeroDisabledPort() {
        val tlsOnly = EndpointPlan.endpoints("mq.example.com", 8883, 0, "wss", false)
        assertEquals(listOf(BrokerEndpoint.Kind.TLS), tlsOnly.map { it.kind })

        val wssOnly = EndpointPlan.endpoints("broker.example.net", 0, 443, null, false)
        assertEquals(listOf(BrokerEndpoint(BrokerEndpoint.Kind.WSS, "broker.example.net", 443)), wssOnly)

        val wssOnlyPreferredTls = EndpointPlan.endpoints("broker.example.net", 0, 443, "tls", false)
        assertEquals(listOf(BrokerEndpoint(BrokerEndpoint.Kind.WSS, "broker.example.net", 443)), wssOnlyPreferredTls)
    }

    @Test
    fun plainTcpOnlyAllowedForLoopbackHostsInDebugMode() {
        for (host in listOf("localhost", "127.0.0.1", "::1", "LOCALHOST")) {
            val plan = EndpointPlan.endpoints(host, 1883, 8084, null, allowPlainLoopback = true)
            assertEquals(listOf(BrokerEndpoint(BrokerEndpoint.Kind.TCP, host, 1883)), plan)
        }
        val remote = EndpointPlan.endpoints("mq.example.com", 1883, 8084, null, allowPlainLoopback = true)
        assertFalse(remote.any { it.kind == BrokerEndpoint.Kind.TCP })

        val release = EndpointPlan.endpoints("localhost", 8883, 8084, null, allowPlainLoopback = false)
        assertFalse(release.any { it.kind == BrokerEndpoint.Kind.TCP })
    }

    @Test
    fun fastFallbackAppliesOnlyOnFirstPassWhenTlsPrecedesWss() {
        val tlsThenWss = listOf(
            BrokerEndpoint(BrokerEndpoint.Kind.TLS, "mq.example.com", 8883),
            BrokerEndpoint(BrokerEndpoint.Kind.WSS, "mq.example.com", 8084),
        )
        assertTrue(EndpointPlan.usesFastFallback(tlsThenWss, index = 0, fastFallbackUsed = false))
        assertEquals(2_000L, EndpointPlan.connectTimeoutMs(tlsThenWss, index = 0, fastFallbackUsed = false))
        assertEquals(250L, EndpointPlan.outerGraceMs(usedFastFallback = true))

        assertFalse(EndpointPlan.usesFastFallback(tlsThenWss, index = 0, fastFallbackUsed = true))
        assertEquals(8_000L, EndpointPlan.connectTimeoutMs(tlsThenWss, index = 0, fastFallbackUsed = true))
        assertEquals(4_000L, EndpointPlan.outerGraceMs(usedFastFallback = false))

        assertFalse(EndpointPlan.usesFastFallback(tlsThenWss, index = 1, fastFallbackUsed = false))

        val wssThenTls = tlsThenWss.reversed()
        assertFalse(EndpointPlan.usesFastFallback(wssThenTls, index = 0, fastFallbackUsed = false))
        assertEquals(8_000L, EndpointPlan.connectTimeoutMs(wssThenTls, index = 0, fastFallbackUsed = false))
    }

    @Test
    fun reconnectBackoffStepsUpToThirtySecondsAndResets() {
        val backoff = ReconnectBackoff()
        val delays = List(9) { backoff.nextDelaySeconds(jitter = 0.0) }
        assertEquals(listOf(1.0, 2.0, 4.0, 8.0, 15.0, 30.0, 30.0, 30.0, 30.0), delays)
        assertEquals(9, backoff.attempt)

        backoff.reset()
        assertEquals(0, backoff.attempt)
        assertEquals(1.0, backoff.nextDelaySeconds(jitter = 0.0), 1e-9)
    }

    @Test
    fun reconnectBackoffJitterAddsBetweenZeroAndTwentyPercent() {
        val backoff = ReconnectBackoff()
        repeat(300) {
            backoff.reset()
            val delay = backoff.nextDelaySeconds()
            assertTrue("expected delay >= 1.0, got $delay", delay >= 1.0)
            assertTrue("expected delay <= 1.2, got $delay", delay <= 1.2 + 1e-9)
        }
    }

    @Test
    fun tokenBucketAllowsBurstOfTenThenPacesAtSixPerSecond() {
        val bucket = TokenBucket(rate = 6.0, burst = 10.0, nowSeconds = 100.0)
        repeat(10) {
            assertEquals(0.0, bucket.takeSeconds(100.0), 1e-9)
        }
        assertEquals(1.0 / 6.0, bucket.takeSeconds(100.0), 1e-9)
        assertEquals(2.0 / 6.0, bucket.takeSeconds(100.0), 1e-9)
    }

    @Test
    fun tokenBucketRefillsWithTimeCappedAtBurst() {
        val bucket = TokenBucket(rate = 6.0, burst = 10.0, nowSeconds = 0.0)
        repeat(10) { bucket.takeSeconds(0.0) }

        // 1 second later: exactly 6 tokens refilled.
        repeat(6) {
            assertEquals(0.0, bucket.takeSeconds(1.0), 1e-9)
        }
        assertTrue(bucket.takeSeconds(1.0) > 0.0)

        // Long idle period caps tokens at burst (10), never exceeding it.
        repeat(10) {
            assertEquals(0.0, bucket.takeSeconds(1_000.0), 1e-9)
        }
        assertTrue(bucket.takeSeconds(1_000.0) > 0.0)
    }

    @Test
    fun publishRateLimiterPacesBurstInVirtualTime() = runTest {
        val limiter = PublishRateLimiter(
            ratePerSec = 6.0,
            burst = 10.0,
            clockMs = { currentTime },
        )
        repeat(10) {
            assertEquals(0L, limiter.acquire())
        }
        assertEquals(0L, currentTime)

        val wait1 = limiter.acquire()
        assertTrue("11th publish should wait ~167ms, got $wait1", wait1 in 166L..168L)
        assertEquals(wait1, currentTime)
    }

    @Test
    fun transportTopicsAndWireEstimatorMatchWireV1Layout() {
        assertTrue(TransportTopics.isValidUser("alice01"))
        assertFalse(TransportTopics.isValidUser("bad/user"))
        assertEquals("ah/u1/d/phone123", TransportTopics.downlink("u1", "phone123"))
        assertEquals("ah/u1/u/mac123", TransportTopics.uplink("u1", "mac123"))
        assertEquals("ah/u1/s/dev123", TransportTopics.presence("u1", "dev123"))
        assertEquals("ah/u1/s/+", TransportTopics.presenceWildcard("u1"))
        assertEquals("ah/u1/p/ticket1", TransportTopics.pairing("u1", "ticket1"))
        assertEquals("ah-phone123-deadbeef", TransportTopics.clientId("phone123", "deadbeef"))

        val presence = TransportTopics.presencePayload(online = false, timestampSec = 1792900000L, foreground = false)
        assertEquals("""{"o":0,"t":1792900000,"r":"phone","fg":0}""", presence.decodeToString())

        // Fixed header (1) + varint (1 for len 20) + topic len (2) + "ah/u1/u/m1" (10) + pktId (2) + payload (6) = 22
        assertEquals(22, MqttWireEstimator.publishBytes("ah/u1/u/m1", payloadBytes = 6, qos = 1))
        // Varint grows to 2 bytes when remaining length >= 128.
        assertEquals(1 + 2 + 2 + 10 + 2 + 200, MqttWireEstimator.publishBytes("ah/u1/u/m1", payloadBytes = 200, qos = 1))
    }
}
