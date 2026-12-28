package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhEnvelope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DirectOffer
import com.naituw.humaninloop.protocol.DirectRequest
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.HelloAck
import com.naituw.humaninloop.protocol.InboxSnapshot
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Presence
import com.naituw.humaninloop.protocol.PreviewData
import com.naituw.humaninloop.protocol.PreviewEnd
import com.naituw.humaninloop.protocol.PreviewReady
import com.naituw.humaninloop.protocol.PreviewStart
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.protocol.WireMessage
import com.naituw.humaninloop.store.BrokerSettings
import com.naituw.humaninloop.store.InMemorySecretStore
import com.naituw.humaninloop.store.LocalStore
import com.naituw.humaninloop.store.PairingRecord
import com.naituw.humaninloop.store.Vault
import com.naituw.humaninloop.transport.BrokerConnectParams
import com.naituw.humaninloop.transport.BrokerEndpoint
import com.naituw.humaninloop.transport.BrokerEvent
import com.naituw.humaninloop.transport.DirectConnection
import com.naituw.humaninloop.transport.DirectDialResult
import com.naituw.humaninloop.transport.DirectDialTarget
import com.naituw.humaninloop.transport.DirectDialer
import com.naituw.humaninloop.transport.LoopbackBroker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class DirectAccelAndPreviewTest {
    @get:Rule val folder = TemporaryFolder()

    private class PipeDirectConnection(
        override val target: DirectDialTarget,
        private val inbound: Channel<ByteArray>,
        private val outbound: Channel<ByteArray>,
    ) : DirectConnection {
        private val closed = AtomicBoolean(false)
        override val lastReceivedElapsedMs: Long = 0L

        override suspend fun readFrame(): ByteArray? = inbound.receiveCatching().getOrNull()

        override suspend fun sendFrame(frame: ByteArray, priority: Boolean) {
            if (closed.get()) throw java.io.IOException("closed")
            outbound.send(frame)
        }

        override fun setBackgroundKeepalive(background: Boolean) = Unit

        override fun close() {
            if (closed.compareAndSet(false, true)) {
                inbound.close()
                outbound.close()
            }
        }
    }

    private class FakeOfferDialer : DirectDialer {
        val phoneToMac = Channel<ByteArray>(Channel.UNLIMITED)
        val macToPhone = Channel<ByteArray>(Channel.UNLIMITED)
        @Volatile var lastOffer: DirectOffer? = null
        @Volatile var rejectOffers: Boolean = false

        override suspend fun dial(targets: List<DirectDialTarget>, allowLoopback: Boolean): DirectDialResult? = null

        override suspend fun dialOffer(offer: DirectOffer, allowLoopback: Boolean): DirectDialResult? {
            lastOffer = offer
            if (rejectOffers || offer.port !in 1..65535 || offer.hosts.isEmpty() || offer.secret.isBlank()) {
                return null
            }
            val target = DirectDialTarget.Host(offer.hosts.first(), offer.port)
            return DirectDialResult(PipeDirectConnection(target, macToPhone, phoneToMac), target)
        }
    }

    private suspend fun awaitUntil(timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(15)
        }
        assertTrue("Condition did not become true within ${timeoutMs}ms", predicate())
    }

    @Test
    fun brokerPairedMacNegotiatesLanDirectAccelAndTunnelsLocalPreview() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val broker = LoopbackBroker(mapOf("acct" to "pw"))
        val macMqtt = broker.makeClient()
        val phoneMqtt = broker.makeClient()
        val macId = Bytes.newId()
        val vault = Vault(InMemorySecretStore())
        val phoneId = vault.phoneId()
        val m2p = ByteArray(32) { (it + 1).toByte() }
        val p2m = ByteArray(32) { (it + 33).toByte() }
        val upTopic = Wire.topicUp("acct", macId)
        val downTopic = Wire.topicDown("acct", phoneId)

        // Broker-paired record has directPort = 0 and directHosts = emptyList().
        vault.broker = BrokerSettings("mq.example.invalid", 8883, 8084, "acct", "pw")
        vault.savePairing(
            PairingRecord(
                macId = macId,
                macName = "Test Mac",
                phoneId = phoneId,
                m2p = m2p,
                p2m = p2m,
                pairedAtMs = 1_000L,
                caps = Caps(newTask = false, interject = false, watch = false, binary = true, localTransfer = true),
            ),
        )

        val dialer = FakeOfferDialer()
        val brokerRequests = CopyOnWriteArrayList<DirectRequest>()
        val directFrames = CopyOnWriteArrayList<Pair<Plain, ByteArray?>>()

        macMqtt.connect(
            BrokerEndpoint(BrokerEndpoint.Kind.TLS, "mq.example.invalid", 8883),
            BrokerConnectParams(clientId = "mac-$macId", username = "acct", password = "pw"),
        )
        macMqtt.subscribe(listOf(upTopic))

        fun <M : WireMessage> sendFromMacMqtt(serializer: KSerializer<M>, msg: M) {
            val plain = Plain.of(serializer, msg, nowMs = System.currentTimeMillis())
            val frame = WireCodec.sealPlain(plain, m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, peerSupportsBinary = true)
            scope.launch { macMqtt.publish(downTopic, frame, retain = false) }
        }

        fun <M : WireMessage> sendFromMacDirect(serializer: KSerializer<M>, msg: M, blob: ByteArray? = null) {
            val frame = if (blob == null) {
                val plain = Plain.of(serializer, msg, nowMs = System.currentTimeMillis())
                WireCodec.sealPlain(plain, m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, peerSupportsBinary = true)
            } else {
                val head = Plain.blobHeader(serializer, msg, nowMs = System.currentTimeMillis())
                AhEnvelope.sealBlob(m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, head, blob)!!
            }
            scope.launch { dialer.macToPhone.send(frame) }
        }

        scope.launch {
            macMqtt.events.collect { ev ->
                if (ev !is BrokerEvent.Message || ev.topic != upTopic) return@collect
                val frame = WireCodec.parseFrame(ev.payload)
                val opened = WireCodec.openMessage(frame, p2m, EnvelopeScope.Topic(upTopic))
                val plain = (opened as OpenedMessage.Message).plain
                when (plain.t) {
                    Hello.TYPE -> {
                        val hello = plain.body(Hello.serializer(), Hello.TYPE)
                        // In Broker mode, HelloAck omits directHosts and directPort (null).
                        sendFromMacMqtt(
                            HelloAck.serializer(),
                            HelloAck(
                                nonce = hello.nonce,
                                epoch = "ep-1",
                                macName = "Test Mac",
                                caps = Caps(newTask = false, interject = false, watch = false, binary = true, localTransfer = true),
                                slot = SlotInfo(active = true, autoActivation = true),
                            ),
                        )
                        sendFromMacMqtt(
                            InboxSnapshot.serializer(),
                            InboxSnapshot(epoch = "ep-1", rev = 1, items = emptyList()),
                        )
                    }
                    DirectRequest.TYPE -> {
                        val req = plain.body(DirectRequest.serializer(), DirectRequest.TYPE)
                        assertTrue("DirectRequest.id must satisfy Rust crypto::is_valid_id", Bytes.isValidId(req.id))
                        brokerRequests += req
                        if (!req.close) {
                            sendFromMacMqtt(
                                DirectOffer.serializer(),
                                DirectOffer(
                                    id = req.id,
                                    hosts = listOf("192.0.2.10"),
                                    port = 49152,
                                    secret = Bytes.b64u(Bytes.random(32)),
                                ),
                            )
                        }
                    }
                }
            }
        }

        scope.launch {
            for (raw in dialer.phoneToMac) {
                val frame = WireCodec.parseFrame(raw)
                val opened = WireCodec.openMessage(frame, p2m, EnvelopeScope.Topic(upTopic))
                when (opened) {
                    is OpenedMessage.Message -> {
                        directFrames += opened.plain to null
                        if (opened.plain.t == PreviewStart.TYPE) {
                            val start = opened.plain.body(PreviewStart.serializer(), PreviewStart.TYPE)
                            assertTrue("PreviewStart.id must satisfy Rust crypto::is_valid_id", Bytes.isValidId(start.id))
                            assertFalse(start.broker)
                            sendFromMacDirect(PreviewReady.serializer(), PreviewReady(id = start.id))
                        }
                    }
                    is OpenedMessage.Blob -> {
                        directFrames += opened.head to opened.bytes
                        if (opened.head.t == PreviewData.TYPE) {
                            val pd = opened.head.body(PreviewData.serializer(), PreviewData.TYPE)
                            val response = PreviewRecord(1u, 0, "HTTP/1.1 200 OK\r\n\r\nOK".encodeToByteArray()).encode()
                            sendFromMacDirect(PreviewData.serializer(), PreviewData(id = pd.id, seq = 0), blob = response)
                        }
                    }
                }
            }
        }

        val presenceBytes = AhJson.encodeToString(
            Presence.serializer(),
            Presence(o = 1, t = System.currentTimeMillis() / 1000L, r = "mac", e = "ep-1"),
        ).encodeToByteArray()
        macMqtt.publish(Wire.topicPresence("acct", macId), presenceBytes, retain = true)

        val engine = PhoneEngine(
            vault = vault,
            localStore = LocalStore(folder.newFolder()),
            brokerClient = phoneMqtt,
            scope = scope,
            initialConfig = EngineConfig(deviceName = "Android", appVersion = "0.22.1", allowPlainLoopback = true),
            directDialer = dialer,
        )

        try {
            // 1. Simulate AskHumanConnectionService background connect first (uiForeground = false),
            //    followed by MainActivity entering foreground (setUiForeground(true)).
            engine.start()
            engine.handleNetworkPathChanged(true, "wifi-1")
            engine.setServiceActive(true)
            awaitUntil { engine.state.value.macs.firstOrNull()?.link == MacLink.ONLINE }
            assertFalse(engine.state.value.macs.first().directConnected)
            assertTrue(brokerRequests.isEmpty())

            // Entering foreground starts Broker LAN Direct Acceleration even though directPort=0/directHosts=[].
            engine.setUiForeground(true)
            awaitUntil { engine.state.value.macs.firstOrNull()?.directConnected == true }
            assertEquals(1, brokerRequests.count { !it.close })
            assertNotNull(dialer.lastOffer)

            // 2. Tunnel localhost preview over the negotiated LAN Direct Acceleration link.
            val channel = engine.openLocalPreview(macId, broker = false)
            val ready = channel.events.receive()
            assertTrue(ready is LocalPreviewChannel.Event.Ready)

            val reqRecord = PreviewRecord(1u, 8080, "GET / HTTP/1.1\r\nHost: localhost:8080\r\n\r\n".encodeToByteArray()).encode()
            assertTrue(channel.send(reqRecord))

            val dataEvent = channel.events.receive() as LocalPreviewChannel.Event.Data
            val decoded = PreviewRecord.decode(dataEvent.bytes)
            assertEquals(1, decoded.size)
            assertArrayEquals("HTTP/1.1 200 OK\r\n\r\nOK".encodeToByteArray(), decoded.first().data)

            channel.close()
            awaitUntil { directFrames.any { it.first.t == PreviewEnd.TYPE } }

            // 3. Leaving foreground tears down directAccel and notifies Mac with DirectRequest(close = true).
            engine.setUiForeground(false)
            awaitUntil { !engine.state.value.macs.first().directConnected && brokerRequests.any { it.close } }
            val openReq = brokerRequests.first { !it.close }
            val closeReq = brokerRequests.first { it.close }
            assertEquals(openReq.id, closeReq.id)
        } finally {
            engine.close()
            macMqtt.disconnect()
            scope.cancel()
        }
    }
}
