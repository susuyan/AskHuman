package com.naituw.humaninloop.transport

import app.cash.turbine.test
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Real wire-level tests exercising [HiveMqBrokerClient] over local TCP against a minimal in-process
 * MQTT 3.1.1 server socket (no external broker or network access required).
 */
class HiveMqBrokerClientTest {

    @Test
    fun connectsSubscribesPublishesReceivesAndCountsTrafficBytes() = runBlocking {
        val server = MiniMqttServer(connAckCode = 0x00, rejectTopic = "ah/other/d/x")
        server.start()

        val sentRecords = CopyOnWriteArrayList<Triple<String, Int, Boolean>>()
        val receivedRecords = CopyOnWriteArrayList<Pair<String, Int>>()
        val observer = object : TrafficObserver {
            override fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean) {
                assertTrue(wireBytes > payloadBytes)
                sentRecords += Triple(topic, payloadBytes, confirmed)
            }

            override fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean) {
                assertTrue(wireBytes > payloadBytes)
                receivedRecords += topic to payloadBytes
            }
        }

        val client = HiveMqBrokerClient(trafficObserver = observer)
        try {
            val lwt = BrokerWill("ah/u1/s/phone1", """{"o":0,"t":1,"r":"phone","fg":0}""".encodeToByteArray())
            client.connect(
                endpoint = BrokerEndpoint(BrokerEndpoint.Kind.TCP, "127.0.0.1", server.port),
                params = BrokerConnectParams(
                    clientId = "ah-phone1-01020304",
                    username = "u1",
                    password = "secret",
                    keepAliveSecs = 30,
                    connectTimeoutMs = 5_000L,
                    maxPacketBytes = 1024,
                    will = lwt,
                    attemptId = 7L,
                ),
            )

            client.events.test {
                assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.TCP, 7L), awaitItem())
                assertTrue(server.sawCleanSession.get())
                assertTrue(server.sawWillFlag.get())
                assertEquals("ah/u1/s/phone1", server.observedWillTopic)

                client.subscribe(listOf("ah/u1/d/phone1", "ah/other/d/x"))
                assertEquals(
                    BrokerEvent.Subscribed(
                        topics = listOf("ah/u1/d/phone1"),
                        failed = listOf("ah/other/d/x"),
                    ),
                    awaitItem(),
                )

                val body = "ping-echo-payload".encodeToByteArray()
                assertTrue(client.publish("ah/u1/d/phone1", body, retain = false))

                // MiniMqttServer echoes QoS 1 publishes back to the client.
                val inbound = awaitItem() as BrokerEvent.Message
                assertEquals("ah/u1/d/phone1", inbound.topic)
                assertArrayEquals(body, inbound.payload)
                assertFalse(inbound.retained)

                // Oversized payload is rejected before sending over the socket.
                assertFalse(client.publish("ah/u1/d/phone1", ByteArray(2048), retain = false))

                client.disconnect()
                val closed = awaitItem() as BrokerEvent.Disconnected
                assertTrue(closed.requested)
                assertFalse(closed.authFailed)
                assertEquals(7L, closed.attempt)
                cancelAndIgnoreRemainingEvents()
            }

            assertTrue(server.disconnectLatch.await(3, TimeUnit.SECONDS))
            assertEquals(
                listOf(
                    Triple("ah/u1/d/phone1", "ping-echo-payload".length, true),
                    Triple("ah/u1/d/phone1", 2048, false),
                ),
                sentRecords.toList(),
            )
            assertEquals(listOf("ah/u1/d/phone1" to "ping-echo-payload".length), receivedRecords.toList())
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun reportsAuthFailureOnBadCredentialsConnAck() = runBlocking {
        // 0x04 = BAD_USER_NAME_OR_PASSWORD
        val server = MiniMqttServer(connAckCode = 0x04)
        server.start()
        val client = HiveMqBrokerClient()
        try {
            client.connect(
                endpoint = BrokerEndpoint(BrokerEndpoint.Kind.TCP, "127.0.0.1", server.port),
                params = BrokerConnectParams(
                    clientId = "ah-phone1-auth",
                    username = "u1",
                    password = "bad",
                    connectTimeoutMs = 5_000L,
                    attemptId = 3L,
                ),
            )

            client.events.test {
                val event = awaitItem() as BrokerEvent.Disconnected
                assertTrue("expected authFailed=true", event.authFailed)
                assertFalse(event.requested)
                assertEquals(3L, event.attempt)
                cancelAndIgnoreRemainingEvents()
            }
            assertTrue(client.connectionState.value is ConnectionState.Refused)
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun reportsUnexpectedDisconnectWhenServerDropsSocket() = runBlocking {
        val server = MiniMqttServer(connAckCode = 0x00)
        server.start()
        val client = HiveMqBrokerClient()
        try {
            client.connect(
                endpoint = BrokerEndpoint(BrokerEndpoint.Kind.TCP, "127.0.0.1", server.port),
                params = BrokerConnectParams(
                    clientId = "ah-phone1-drop",
                    username = "u1",
                    password = "pw",
                    connectTimeoutMs = 5_000L,
                    attemptId = 9L,
                ),
            )

            client.events.test {
                assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.TCP, 9L), awaitItem())
                server.dropClientSocket()
                val dropped = awaitItem() as BrokerEvent.Disconnected
                assertFalse(dropped.requested)
                assertFalse(dropped.authFailed)
                assertEquals(9L, dropped.attempt)
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            client.close()
            server.stop()
        }
    }

    /**
     * Minimal RFC-compliant MQTT 3.1.1 single-connection server for unit testing HiveMQ client wiring.
     */
    private class MiniMqttServer(
        private val connAckCode: Int,
        private val rejectTopic: String? = null,
    ) {
        private val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val port: Int = serverSocket.localPort
        val sawCleanSession = AtomicBoolean(false)
        val sawWillFlag = AtomicBoolean(false)
        val disconnectLatch = CountDownLatch(1)

        @Volatile
        var observedWillTopic: String? = null

        @Volatile
        private var running = true

        @Volatile
        private var activeSocket: Socket? = null

        @Volatile
        private var worker: Thread? = null

        fun start() {
            worker = thread(isDaemon = true, name = "mini-mqtt-server") {
                try {
                    val socket = serverSocket.accept()
                    activeSocket = socket
                    handleClient(socket)
                } catch (_: Throwable) {
                    // Socket closed during teardown.
                }
            }
        }

        fun dropClientSocket() {
            running = false
            runCatching { activeSocket?.close() }
        }

        fun stop() {
            running = false
            runCatching { activeSocket?.close() }
            runCatching { serverSocket.close() }
            worker?.join(2_000L)
        }

        private fun handleClient(socket: Socket) {
            socket.use { s ->
                val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                val output = DataOutputStream(s.getOutputStream())
                while (running) {
                    val header = input.read()
                    if (header < 0) break
                    val packetType = (header ushr 4) and 0x0F
                    val flags = header and 0x0F
                    val remaining = readVarInt(input)
                    val body = ByteArray(remaining)
                    input.readFully(body)

                    when (packetType) {
                        1 -> { // CONNECT
                            parseConnect(body)
                            output.write(byteArrayOf(0x20, 0x02, 0x00, connAckCode.toByte()))
                            output.flush()
                            if (connAckCode != 0) break
                        }

                        3 -> { // PUBLISH
                            val qos = (flags ushr 1) and 0x03
                            var pos = 0
                            val topicLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                            pos += 2
                            val topic = String(body, pos, topicLen, Charsets.UTF_8)
                            pos += topicLen
                            var packetId = 0
                            if (qos > 0) {
                                packetId = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                                pos += 2
                                // Send PUBACK
                                output.write(
                                    byteArrayOf(
                                        0x40,
                                        0x02,
                                        ((packetId ushr 8) and 0xFF).toByte(),
                                        (packetId and 0xFF).toByte(),
                                    ),
                                )
                            }
                            val payload = body.copyOfRange(pos, body.size)
                            // Echo back as QoS 0 PUBLISH so client receives the message immediately.
                            writePublishQoS0(output, topic, payload)
                            output.flush()
                        }

                        8 -> { // SUBSCRIBE
                            var pos = 0
                            val packetId = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                            pos += 2
                            val codes = ByteArrayOutputStream()
                            while (pos < body.size) {
                                val len = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                                pos += 2
                                val filter = String(body, pos, len, Charsets.UTF_8)
                                pos += len
                                pos += 1 // requested QoS
                                codes.write(if (filter == rejectTopic) 0x80 else 0x01)
                            }
                            val returnBytes = codes.toByteArray()
                            val remLen = 2 + returnBytes.size
                            output.write(0x90)
                            writeVarInt(output, remLen)
                            output.write((packetId ushr 8) and 0xFF)
                            output.write(packetId and 0xFF)
                            output.write(returnBytes)
                            output.flush()
                        }

                        12 -> { // PINGREQ
                            output.write(byteArrayOf(0xD0.toByte(), 0x00))
                            output.flush()
                        }

                        14 -> { // DISCONNECT
                            disconnectLatch.countDown()
                            break
                        }
                    }
                }
            }
        }

        private fun parseConnect(body: ByteArray) {
            var pos = 0
            val protoLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
            pos += 2 + protoLen
            pos += 1 // protocol level (4)
            val connectFlags = body[pos].toInt() and 0xFF
            pos += 1
            pos += 2 // keepalive
            sawCleanSession.set((connectFlags and 0x02) != 0)
            val hasWill = (connectFlags and 0x04) != 0
            sawWillFlag.set(hasWill)

            // Client ID
            val cidLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
            pos += 2 + cidLen
            if (hasWill) {
                val willTopicLen = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                pos += 2
                observedWillTopic = String(body, pos, willTopicLen, Charsets.UTF_8)
            }
        }

        private fun writePublishQoS0(out: DataOutputStream, topic: String, payload: ByteArray) {
            val topicBytes = topic.toByteArray(Charsets.UTF_8)
            val remLen = 2 + topicBytes.size + payload.size
            out.write(0x30)
            writeVarInt(out, remLen)
            out.write((topicBytes.size ushr 8) and 0xFF)
            out.write(topicBytes.size and 0xFF)
            out.write(topicBytes)
            out.write(payload)
        }

        private fun readVarInt(input: DataInputStream): Int {
            var multiplier = 1
            var value = 0
            while (true) {
                val encoded = input.read()
                require(encoded >= 0) { "unexpected EOF reading MQTT remaining length" }
                value += (encoded and 0x7F) * multiplier
                if ((encoded and 0x80) == 0) break
                multiplier *= 128
            }
            return value
        }

        private fun writeVarInt(out: DataOutputStream, value: Int) {
            var x = value
            do {
                var encoded = x % 128
                x /= 128
                if (x > 0) encoded = encoded or 0x80
                out.write(encoded)
            } while (x > 0)
        }
    }
}
