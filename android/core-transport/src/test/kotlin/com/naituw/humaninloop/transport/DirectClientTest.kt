package com.naituw.humaninloop.transport

import com.naituw.humaninloop.crypto.AhCrypto
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.DirectOffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class DirectClientTest {
    private fun ip(a: Int, b: Int, c: Int, d: Int) = "$a.$b.$c.$d"

    @Test
    fun directHostPolicyAllowsOnlyPrivateLocalAndTailnetAddresses() {
        assertTrue(isAllowedDirectHost(ip(10, 0, 0, 1)))
        assertTrue(isAllowedDirectHost(ip(172, 16, 0, 1)))
        assertTrue(isAllowedDirectHost(ip(172, 31, 255, 254)))
        assertTrue(isAllowedDirectHost(ip(192, 168, 1, 50)))
        assertTrue(isAllowedDirectHost(ip(169, 254, 1, 2)))
        assertTrue(isAllowedDirectHost(ip(100, 64, 0, 1)))
        assertTrue(isAllowedDirectHost(ip(100, 127, 255, 255)))
        assertTrue(isAllowedDirectHost("fc00::1"))
        assertTrue(isAllowedDirectHost("fd7a:115c:a1e0::1"))

        assertFalse(isAllowedDirectHost(ip(127, 0, 0, 1)))
        assertTrue(isAllowedDirectHost(ip(127, 0, 0, 1), allowLoopback = true))
        assertFalse(isAllowedDirectHost("::1"))
        assertTrue(isAllowedDirectHost("::1", allowLoopback = true))

        assertFalse(isAllowedDirectHost("192.0.2.1"))
        assertFalse(isAllowedDirectHost("198.51.100.1"))
        assertFalse(isAllowedDirectHost(ip(172, 15, 0, 1)))
        assertFalse(isAllowedDirectHost(ip(172, 32, 0, 1)))
        assertFalse(isAllowedDirectHost(ip(100, 63, 255, 255)))
        assertFalse(isAllowedDirectHost(ip(100, 128, 0, 1)))
        assertFalse(isAllowedDirectHost("2001:db8::1"))
        assertFalse(isAllowedDirectHost("mac.example"))
    }

    @Test
    fun fixedHostPolicyAcceptsValidDnsAndNonLoopbackUnicastOnly() {
        assertTrue(isAllowedFixedHost("mac.tailnet.ts.net"))
        assertTrue(isAllowedFixedHost("studio-01.home.arpa."))
        assertTrue(isAllowedFixedHost("192.0.2.10"))
        assertTrue(isAllowedFixedHost("fd00::1"))
        assertTrue(isAllowedFixedHost("2001:db8::1"))

        assertFalse(isAllowedFixedHost(""))
        assertFalse(isAllowedFixedHost("0.0.0.0"))
        assertFalse(isAllowedFixedHost("224.0.0.1"))
        assertFalse(isAllowedFixedHost("127.0.0.1"))
        assertTrue(isAllowedFixedHost("127.0.0.1", allowLoopback = true))
        assertFalse(isAllowedFixedHost("::1"))
        assertTrue(isAllowedFixedHost("::1", allowLoopback = true))
        assertFalse(isAllowedFixedHost("::"))
        assertFalse(isAllowedFixedHost("ff02::1"))
        assertFalse(isAllowedFixedHost("-bad.example"))
        assertFalse(isAllowedFixedHost("bad-.example"))
        assertFalse(isAllowedFixedHost("123.456"))
        assertFalse(isAllowedFixedHost("192.0.2.1:48791"))
    }

    @Test
    fun dialerRacesCandidatesAndConnectionFramesAndKeepsAlive() = runBlocking {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val acceptJob = async(Dispatchers.IO) { server.accept() }
            val dialer = RealDirectDialer(connectTimeoutMs = 2_000L)
            val targets = listOf(
                DirectDialTarget.Host("192.0.2.1", 1),
                DirectDialTarget.Host("127.0.0.1", server.localPort),
            )
            assertNull(dialer.dial(targets, allowLoopback = false))

            val dialed = dialer.dial(targets, allowLoopback = true)
            assertNotNull(dialed)
            val peer = acceptJob.await()
            val conn = dialed!!.connection
            try {
                val peerIn = DataInputStream(peer.getInputStream())
                val peerOut = DataOutputStream(peer.getOutputStream())

                val outbound = "hello-direct".encodeToByteArray()
                conn.sendFrame(outbound, priority = true)
                val len = peerIn.readInt()
                val received = ByteArray(len)
                peerIn.readFully(received)
                assertArrayEquals(outbound, received)

                peerOut.writeInt(0)
                val inbound = "ack-direct".encodeToByteArray()
                peerOut.writeInt(inbound.size)
                peerOut.write(inbound)
                peerOut.flush()

                val got = withTimeout(2_000L) { conn.readFrame() }
                assertArrayEquals(inbound, got)

                conn.setBackgroundKeepalive(true)
                delay(50)
                peerOut.writeInt(inbound.size)
                peerOut.write(inbound)
                peerOut.flush()
                assertArrayEquals(inbound, withTimeout(2_000L) { conn.readFrame() })
            } finally {
                conn.close()
                peer.close()
            }
        }
    }

    @Test
    fun writerEmitsZeroLengthHeartbeatWhenIdle() = runBlocking {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val acceptJob = async(Dispatchers.IO) { server.accept() }
            val raw = Socket("127.0.0.1", server.localPort)
            val peer = acceptJob.await()
            val conn = RealDirectConnection(
                socket = raw,
                target = DirectDialTarget.Host("127.0.0.1", server.localPort),
                foregroundKeepaliveMs = 80L,
                foregroundReadTimeoutMs = 2_000L,
            )
            try {
                val peerIn = DataInputStream(peer.getInputStream())
                val heartbeatLen = withTimeout(1_000L) {
                    async(Dispatchers.IO) { peerIn.readInt() }.await()
                }
                assertEquals(0, heartbeatLen)
            } finally {
                conn.close()
                peer.close()
            }
        }
    }

    @Test
    fun dialerReturnsWinnerImmediatelyWithoutWaitingForHangingSibling() = runBlocking {
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val acceptJob = async(Dispatchers.IO) { server.accept() }
            val dialer = RealDirectDialer(connectTimeoutMs = 4_000L)
            val targets = listOf(
                DirectDialTarget.FixedHost("192.0.2.1", server.localPort),
                DirectDialTarget.Host("127.0.0.1", server.localPort),
            )
            val started = System.nanoTime()
            val dialed = withTimeout(1_500L) { dialer.dial(targets, allowLoopback = true) }
            val elapsedMs = (System.nanoTime() - started) / 1_000_000L
            assertNotNull(dialed)
            assertEquals("127.0.0.1", dialed!!.target.host)
            assertTrue("Expected fast winner without blocking on hanging sibling, took ${elapsedMs}ms", elapsedMs < 1_500L)
            dialed.connection.close()
            acceptJob.await().close()
        }
    }

    @Test
    fun dialOfferVerifiesMutualAeadProofAndRejectsTamperedServer() = runBlocking {
        val secret = ByteArray(32) { (it + 11).toByte() }
        val offerId = "offer-test-1"
        val aad = offerId.encodeToByteArray()
        val serverProof = AhCrypto.seal(secret, ByteArray(AhCrypto.NONCE_LENGTH) { 1 }, aad, ByteArray(0))

        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val peerJob = async(Dispatchers.IO) {
                val peer = server.accept()
                val input = DataInputStream(peer.getInputStream())
                val clientTag = ByteArray(AhCrypto.TAG_LENGTH)
                input.readFully(clientTag)
                AhCrypto.open(secret, ByteArray(AhCrypto.NONCE_LENGTH) { 0 }, aad, clientTag)
                peer.getOutputStream().write(serverProof)
                peer.getOutputStream().flush()
                peer
            }
            val offer = DirectOffer(offerId, listOf("192.0.2.1", "127.0.0.1"), server.localPort, Bytes.b64u(secret))
            val dialer = RealDirectDialer(connectTimeoutMs = 2_000L)
            assertNull(dialer.dialOffer(offer, allowLoopback = false))
            val dialed = dialer.dialOffer(offer, allowLoopback = true)
            assertNotNull(dialed)
            val peer = peerJob.await()
            try {
                val payload = "accel-frame".encodeToByteArray()
                dialed!!.connection.sendFrame(payload, priority = true)
                val peerIn = DataInputStream(peer.getInputStream())
                val len = peerIn.readInt()
                val got = ByteArray(len)
                peerIn.readFully(got)
                assertArrayEquals(payload, got)
            } finally {
                dialed!!.connection.close()
                peer.close()
            }
        }

        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { server ->
            val peerJob = async(Dispatchers.IO) {
                val peer = server.accept()
                val clientTag = ByteArray(AhCrypto.TAG_LENGTH)
                DataInputStream(peer.getInputStream()).readFully(clientTag)
                val badProof = serverProof.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
                peer.getOutputStream().write(badProof)
                peer.getOutputStream().flush()
                peer
            }
            val offer = DirectOffer(offerId, listOf("127.0.0.1"), server.localPort, Bytes.b64u(secret))
            val dialed = RealDirectDialer(connectTimeoutMs = 2_000L).dialOffer(offer, allowLoopback = true)
            assertNull(dialed)
            peerJob.await().close()
        }
    }
}
