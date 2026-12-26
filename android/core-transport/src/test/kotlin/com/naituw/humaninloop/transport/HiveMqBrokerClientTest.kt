package com.naituw.humaninloop.transport

import app.cash.turbine.test
import com.hivemq.client.mqtt.MqttClientSslConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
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
                        attempt = 7L,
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

    @Test
    fun connectsOverWssWithMqttSubprotocolAndExchangesMqtt311Packets() = runBlocking {
        val tlsMaterial = EphemeralLoopbackTls.create()
        val server = MiniMqttServer(
            connAckCode = 0x00,
            rejectTopic = "ah/other/d/x",
            webSocketTls = tlsMaterial.serverContext,
        )
        server.start()

        val client = HiveMqBrokerClient(
            trafficObserver = TrafficObserver.NoOp,
            sslConfigOverride = { _, timeoutMs ->
                MqttClientSslConfig.builder()
                    .trustManagerFactory(tlsMaterial.trustManagerFactory)
                    .handshakeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .build()
            },
        )
        try {
            val lwt = BrokerWill("ah/u1/s/phone1", """{"o":0,"t":1,"r":"phone","fg":0}""".encodeToByteArray())
            client.connect(
                endpoint = BrokerEndpoint(BrokerEndpoint.Kind.WSS, "localhost", server.port),
                params = BrokerConnectParams(
                    clientId = "ah-phone1-wss01",
                    username = "u1",
                    password = "secret",
                    keepAliveSecs = 30,
                    connectTimeoutMs = 5_000L,
                    maxPacketBytes = 1_000_000,
                    will = lwt,
                    attemptId = 11L,
                    wsPath = "/mqtt",
                    wsSubprotocol = "mqtt",
                ),
            )

            client.events.test {
                assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.WSS, 11L), awaitItem())
                assertEquals("/mqtt", server.observedWsPath)
                assertEquals("mqtt", server.observedWsSubprotocol)
                assertTrue("client WebSocket frames must be masked per RFC 6455", server.sawMaskedWsFrame.get())
                assertTrue(server.sawCleanSession.get())
                assertTrue(server.sawWillFlag.get())
                assertEquals("ah/u1/s/phone1", server.observedWillTopic)

                client.subscribe(listOf("ah/u1/d/phone1", "ah/other/d/x"))
                assertEquals(
                    BrokerEvent.Subscribed(
                        topics = listOf("ah/u1/d/phone1"),
                        failed = listOf("ah/other/d/x"),
                        attempt = 11L,
                    ),
                    awaitItem(),
                )

                val body = "cloudflare-wss-echo-payload".encodeToByteArray()
                assertTrue(client.publish("ah/u1/d/phone1", body, retain = false))

                val inbound = awaitItem() as BrokerEvent.Message
                assertEquals("ah/u1/d/phone1", inbound.topic)
                assertArrayEquals(body, inbound.payload)
                assertFalse(inbound.retained)

                client.disconnect()
                val closed = awaitItem() as BrokerEvent.Disconnected
                assertTrue(closed.requested)
                assertFalse(closed.authFailed)
                assertEquals(11L, closed.attempt)
                cancelAndIgnoreRemainingEvents()
            }

            assertTrue(server.disconnectLatch.await(3, TimeUnit.SECONDS))
        } finally {
            client.close()
            server.stop()
            tlsMaterial.cleanup()
        }
    }

    @Test
    fun cancellingInFlightHandshakeAllowsCleanSubsequentConnect() = runBlocking {
        // Silent socket accepts TCP and never sends CONNACK to simulate a stalled handshake.
        val silentServer = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val acceptedLatch = CountDownLatch(1)
        val silentAccepted = CopyOnWriteArrayList<Socket>()
        val silentThread = thread(isDaemon = true, name = "silent-mqtt-server") {
            runCatching {
                val sock = silentServer.accept()
                silentAccepted += sock
                acceptedLatch.countDown()
            }
        }

        val workingServer = MiniMqttServer(connAckCode = 0x00)
        workingServer.start()
        val client = HiveMqBrokerClient()
        try {
            client.connect(
                endpoint = BrokerEndpoint(BrokerEndpoint.Kind.TCP, "127.0.0.1", silentServer.localPort),
                params = BrokerConnectParams(
                    clientId = "ah-phone1-stall",
                    username = "u1",
                    password = "pw",
                    connectTimeoutMs = 15_000L,
                    attemptId = 1L,
                ),
            )
            assertTrue("expected silent server to accept TCP", acceptedLatch.await(3, TimeUnit.SECONDS))

            // Cancel while still in Connecting state; must settle to Idle without emitting stale errors.
            client.disconnect()
            assertEquals(ConnectionState.Idle, client.connectionState.value)

            // Subsequent connect attempt on the same client succeeds cleanly.
            client.connect(
                endpoint = BrokerEndpoint(BrokerEndpoint.Kind.TCP, "127.0.0.1", workingServer.port),
                params = BrokerConnectParams(
                    clientId = "ah-phone1-recover",
                    username = "u1",
                    password = "pw",
                    connectTimeoutMs = 5_000L,
                    attemptId = 2L,
                ),
            )
            client.events.test {
                assertEquals(BrokerEvent.Connected(BrokerEndpoint.Kind.TCP, 2L), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            client.close()
            workingServer.stop()
            silentAccepted.forEach { runCatching { it.close() } }
            runCatching { silentServer.close() }
            silentThread.join(2_000L)
        }
    }

    /**
     * Minimal RFC-compliant MQTT 3.1.1 single-connection server for unit testing HiveMQ client wiring
     * over either plain loopback TCP or TLS + RFC 6455 WebSocket (`/mqtt`, subprotocol `mqtt`).
     */
    private class MiniMqttServer(
        private val connAckCode: Int,
        private val rejectTopic: String? = null,
        private val webSocketTls: SSLContext? = null,
    ) {
        private val serverSocket: ServerSocket = if (webSocketTls != null) {
            webSocketTls.serverSocketFactory.createServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        } else {
            ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        }
        val port: Int = serverSocket.localPort
        val sawCleanSession = AtomicBoolean(false)
        val sawWillFlag = AtomicBoolean(false)
        val sawMaskedWsFrame = AtomicBoolean(false)
        val disconnectLatch = CountDownLatch(1)

        @Volatile
        var observedWillTopic: String? = null

        @Volatile
        var observedWsPath: String? = null

        @Volatile
        var observedWsSubprotocol: String? = null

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
                val rawIn = BufferedInputStream(s.getInputStream())
                val rawOut = BufferedOutputStream(s.getOutputStream())
                val mqttIn: DataInputStream
                val sendPacket: (ByteArray) -> Unit

                if (webSocketTls != null) {
                    performWebSocketUpgrade(rawIn, rawOut)
                    mqttIn = DataInputStream(WebSocketBinaryInputStream(rawIn, rawOut, sawMaskedWsFrame))
                    sendPacket = { packet ->
                        writeWsFrame(rawOut, opcode = 0x02, payload = packet)
                        rawOut.flush()
                    }
                } else {
                    mqttIn = DataInputStream(rawIn)
                    sendPacket = { packet ->
                        rawOut.write(packet)
                        rawOut.flush()
                    }
                }

                while (running) {
                    val header = mqttIn.read()
                    if (header < 0) break
                    val packetType = (header ushr 4) and 0x0F
                    val flags = header and 0x0F
                    val remaining = readVarInt(mqttIn)
                    val body = ByteArray(remaining)
                    mqttIn.readFully(body)

                    when (packetType) {
                        1 -> { // CONNECT
                            parseConnect(body)
                            sendPacket(byteArrayOf(0x20, 0x02, 0x00, connAckCode.toByte()))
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
                                sendPacket(
                                    byteArrayOf(
                                        0x40,
                                        0x02,
                                        ((packetId ushr 8) and 0xFF).toByte(),
                                        (packetId and 0xFF).toByte(),
                                    ),
                                )
                            }
                            val payload = body.copyOfRange(pos, body.size)
                            sendPacket(encodePublishQoS0(topic, payload))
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
                            val subAck = ByteArrayOutputStream()
                            val out = DataOutputStream(subAck)
                            out.write(0x90)
                            writeVarInt(out, 2 + returnBytes.size)
                            out.write((packetId ushr 8) and 0xFF)
                            out.write(packetId and 0xFF)
                            out.write(returnBytes)
                            sendPacket(subAck.toByteArray())
                        }

                        12 -> { // PINGREQ
                            sendPacket(byteArrayOf(0xD0.toByte(), 0x00))
                        }

                        14 -> { // DISCONNECT
                            disconnectLatch.countDown()
                            break
                        }
                    }
                }
            }
        }

        private fun performWebSocketUpgrade(rawIn: InputStream, rawOut: OutputStream) {
            val headerBytes = ByteArrayOutputStream()
            var state = 0
            while (true) {
                val b = rawIn.read()
                require(b >= 0) { "EOF during WebSocket HTTP upgrade" }
                headerBytes.write(b)
                state = when {
                    state == 0 && b == '\r'.code -> 1
                    state == 1 && b == '\n'.code -> 2
                    state == 2 && b == '\r'.code -> 3
                    state == 3 && b == '\n'.code -> 4
                    b == '\r'.code -> 1
                    else -> 0
                }
                if (state == 4) break
            }
            val lines = headerBytes.toString(Charsets.US_ASCII).split("\r\n").filter { it.isNotEmpty() }
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            require(requestLine.size >= 2 && requestLine[0] == "GET") { "Unexpected HTTP request line: $lines" }
            observedWsPath = requestLine[1]

            val headers = HashMap<String, String>()
            for (line in lines.drop(1)) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                }
            }
            val key = requireNotNull(headers["sec-websocket-key"]) { "Missing Sec-WebSocket-Key" }
            val offeredProto = headers["sec-websocket-protocol"]
                ?.split(",")
                ?.map { it.trim() }
                ?.firstOrNull { it.equals("mqtt", ignoreCase = true) || it.equals("mqttv3.1", ignoreCase = true) }
            observedWsSubprotocol = offeredProto

            val acceptDigest = MessageDigest.getInstance("SHA-1")
                .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII))
            val accept = Base64.getEncoder().encodeToString(acceptDigest)

            val response = buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: ").append(accept).append("\r\n")
                if (offeredProto != null) {
                    append("Sec-WebSocket-Protocol: ").append(offeredProto).append("\r\n")
                }
                append("\r\n")
            }
            rawOut.write(response.toByteArray(Charsets.US_ASCII))
            rawOut.flush()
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

        private fun encodePublishQoS0(topic: String, payload: ByteArray): ByteArray {
            val topicBytes = topic.toByteArray(Charsets.UTF_8)
            val remLen = 2 + topicBytes.size + payload.size
            val buf = ByteArrayOutputStream()
            val out = DataOutputStream(buf)
            out.write(0x30)
            writeVarInt(out, remLen)
            out.write((topicBytes.size ushr 8) and 0xFF)
            out.write(topicBytes.size and 0xFF)
            out.write(topicBytes)
            out.write(payload)
            return buf.toByteArray()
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

        companion object {
            fun writeWsFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
                out.write(0x80 or (opcode and 0x0F))
                val len = payload.size
                when {
                    len < 126 -> out.write(len)
                    len < 65_536 -> {
                        out.write(126)
                        out.write((len ushr 8) and 0xFF)
                        out.write(len and 0xFF)
                    }
                    else -> {
                        out.write(127)
                        val len64 = len.toLong()
                        for (shift in 56 downTo 0 step 8) {
                            out.write(((len64 ushr shift) and 0xFFL).toInt())
                        }
                    }
                }
                out.write(payload)
            }
        }
    }

    /** Decodes client->server RFC 6455 binary WebSocket frames into a contiguous MQTT byte stream. */
    private class WebSocketBinaryInputStream(
        private val rawIn: InputStream,
        private val rawOut: OutputStream,
        private val sawMaskedFrame: AtomicBoolean,
    ) : InputStream() {
        private val dataIn = DataInputStream(rawIn)
        private var current: ByteArray = ByteArray(0)
        private var offset: Int = 0

        override fun read(): Int {
            while (offset >= current.size) {
                if (!readNextBinaryFrame()) return -1
            }
            return current[offset++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (offset >= current.size) {
                if (!readNextBinaryFrame()) return -1
            }
            val count = minOf(len, current.size - offset)
            System.arraycopy(current, offset, b, off, count)
            offset += count
            return count
        }

        private fun readNextBinaryFrame(): Boolean {
            while (true) {
                val b0 = rawIn.read()
                if (b0 < 0) return false
                val b1 = rawIn.read()
                if (b1 < 0) return false
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                if (masked) sawMaskedFrame.set(true)
                val payloadLen: Int = when (val len7 = b1 and 0x7F) {
                    126 -> dataIn.readUnsignedShort()
                    127 -> dataIn.readLong().toInt()
                    else -> len7
                }
                val mask = if (masked) ByteArray(4).also { dataIn.readFully(it) } else null
                val payload = ByteArray(payloadLen).also { dataIn.readFully(it) }
                if (mask != null) {
                    for (i in payload.indices) {
                        payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                    }
                }
                when (opcode) {
                    0x00, 0x02 -> {
                        current = payload
                        offset = 0
                        return true
                    }
                    0x08 -> return false // Close frame
                    0x09 -> { // Ping -> Pong
                        MiniMqttServer.writeWsFrame(rawOut, opcode = 0x0A, payload = payload)
                        rawOut.flush()
                    }
                    else -> Unit // Ignore pong/other control frames
                }
            }
        }
    }

    /** Generates a throwaway loopback self-signed PKCS12 certificate for real TLS+WSS tests. */
    private class EphemeralLoopbackTls(
        private val keystoreFile: File,
        val serverContext: SSLContext,
        val trustManagerFactory: TrustManagerFactory,
    ) {
        fun cleanup() {
            keystoreFile.delete()
        }

        companion object {
            fun create(): EphemeralLoopbackTls {
                val file = Files.createTempFile("askhuman-wss-test-", ".p12").toFile()
                file.delete()
                val password = "changeit".toCharArray()
                val keytool = File(System.getProperty("java.home"), "bin/keytool").absolutePath
                val proc = ProcessBuilder(
                    keytool,
                    "-genkeypair",
                    "-alias",
                    "test",
                    "-keyalg",
                    "RSA",
                    "-keysize",
                    "2048",
                    "-validity",
                    "1",
                    "-dname",
                    "CN=localhost",
                    "-ext",
                    "SAN=DNS:localhost,IP:127.0.0.1",
                    "-storetype",
                    "PKCS12",
                    "-keystore",
                    file.absolutePath,
                    "-storepass",
                    String(password),
                    "-keypass",
                    String(password),
                ).redirectErrorStream(true).start()
                val output = proc.inputStream.bufferedReader().readText()
                val exit = proc.waitFor()
                require(exit == 0) { "keytool failed (exit $exit): $output" }

                val ks = KeyStore.getInstance("PKCS12")
                file.inputStream().use { ks.load(it, password) }

                val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                kmf.init(ks, password)
                val serverContext = SSLContext.getInstance("TLS")
                serverContext.init(kmf.keyManagers, null, null)

                val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                tmf.init(ks)

                return EphemeralLoopbackTls(file, serverContext, tmf)
            }
        }
    }
}
