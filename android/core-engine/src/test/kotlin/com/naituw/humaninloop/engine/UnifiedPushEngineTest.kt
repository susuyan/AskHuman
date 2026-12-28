package com.naituw.humaninloop.engine

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.crypto.EnvelopeScope
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.Hello
import com.naituw.humaninloop.protocol.HelloAck
import com.naituw.humaninloop.protocol.InboxSnapshot
import com.naituw.humaninloop.protocol.OpenedMessage
import com.naituw.humaninloop.protocol.Plain
import com.naituw.humaninloop.protocol.Presence
import com.naituw.humaninloop.protocol.PushProbe
import com.naituw.humaninloop.protocol.PushProbeAck
import com.naituw.humaninloop.protocol.PushRegister
import com.naituw.humaninloop.protocol.PushState
import com.naituw.humaninloop.protocol.SlotInfo
import com.naituw.humaninloop.protocol.WebPushCrypto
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
import com.naituw.humaninloop.transport.LoopbackBroker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList

class UnifiedPushEngineTest {
    @get:Rule val folder = TemporaryFolder()

    private suspend fun awaitUntil(label: String = "", timeoutMs: Long = 3_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(15)
        }
        assertTrue("Condition ($label) did not become true within ${timeoutMs}ms", predicate())
    }

    @Test
    fun unifiedPushRegistersOnHelloAckProbesWakesIdleBackgroundForAckAndDeduplicatesReconnects() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val broker = LoopbackBroker(mapOf("acct" to "pw"))
        val macMqtt = broker.makeClient()
        val phoneMqtt = broker.makeClient()
        val macId = Bytes.newId()
        val vault = Vault(InMemorySecretStore())
        val localStore = LocalStore(folder.newFolder("store"))
        val phoneId = vault.phoneId()
        val m2p = ByteArray(32) { (it + 1).toByte() }
        val p2m = ByteArray(32) { (it + 33).toByte() }
        val upTopic = Wire.topicUp("acct", macId)
        val downTopic = Wire.topicDown("acct", phoneId)
        val macPresenceTopic = Wire.topicPresence("acct", macId)
        val keys = WebPushCrypto.generateKeys()
        val endpoint = "https://ntfy.example.com/up_test_topic?up=1"

        val caps = Caps(
            newTask = false,
            interject = false,
            watch = false,
            binary = true,
            pushProbe = true,
            unifiedPush = true,
        )
        vault.broker = BrokerSettings("mq.example.invalid", 8883, 8084, "acct", "pw")
        vault.savePairing(
            PairingRecord(
                macId = macId,
                macName = "Test Mac",
                phoneId = phoneId,
                m2p = m2p,
                p2m = p2m,
                pairedAtMs = 1_000L,
                caps = caps,
            ),
        )

        val hellos = CopyOnWriteArrayList<Hello>()
        val registers = CopyOnWriteArrayList<PushRegister>()
        val probes = CopyOnWriteArrayList<PushProbe>()
        val probeAcks = CopyOnWriteArrayList<PushProbeAck>()
        val events = CopyOnWriteArrayList<EngineEvent>()

        macMqtt.connect(
            BrokerEndpoint(BrokerEndpoint.Kind.TLS, "mq.example.invalid", 8883),
            BrokerConnectParams(clientId = "mac-$macId", username = "acct", password = "pw"),
        )
        macMqtt.subscribe(listOf(upTopic))
        macMqtt.publish(
            macPresenceTopic,
            AhJson.encodeToString(
                Presence.serializer(),
                Presence(o = 1, t = System.currentTimeMillis() / 1000L, r = "mac", e = "ep-1"),
            ).encodeToByteArray(),
            retain = true,
        )

        fun <M : WireMessage> sendFromMac(serializer: KSerializer<M>, msg: M) {
            val plain = Plain.of(serializer, msg, nowMs = System.currentTimeMillis())
            val frame = WireCodec.sealPlain(plain, m2p, EnvelopeScope.Topic(downTopic), macId, Wire.KID_PAIR, peerSupportsBinary = true)
            scope.launch { macMqtt.publish(downTopic, frame, retain = false) }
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
                        hellos += hello
                        // Omit InboxSnapshot initially to verify PushRegister works in ACKED phase.
                        sendFromMac(
                            HelloAck.serializer(),
                            HelloAck(
                                nonce = hello.nonce,
                                epoch = "ep-1",
                                macName = "Test Mac",
                                caps = caps,
                                slot = SlotInfo(active = true, autoActivation = true),
                            ),
                        )
                    }
                    PushRegister.TYPE -> {
                        val reg = plain.body(PushRegister.serializer(), PushRegister.TYPE)
                        registers += reg
                        sendFromMac(
                            PushState.serializer(),
                            PushState(
                                status = "ok",
                                provider = "unifiedpush",
                                verified = false,
                                regGeneration = 7L,
                                probeStatus = null,
                            ),
                        )
                    }
                    PushProbe.TYPE -> {
                        val probe = plain.body(PushProbe.serializer(), PushProbe.TYPE)
                        probes += probe
                        sendFromMac(
                            PushState.serializer(),
                            PushState(
                                status = "ok",
                                provider = "unifiedpush",
                                verified = false,
                                regGeneration = probe.regGeneration,
                                probeStatus = "accepted",
                            ),
                        )
                    }
                    PushProbeAck.TYPE -> {
                        val ack = plain.body(PushProbeAck.serializer(), PushProbeAck.TYPE)
                        probeAcks += ack
                        sendFromMac(
                            PushState.serializer(),
                            PushState(
                                status = "ok",
                                provider = "unifiedpush",
                                verified = true,
                                regGeneration = ack.regGeneration,
                            ),
                        )
                    }
                }
            }
        }

        val engine = PhoneEngine(
            vault = vault,
            localStore = localStore,
            brokerClient = phoneMqtt,
            scope = scope,
            initialConfig = EngineConfig(
                deviceName = "Test Android",
                platform = "android",
                appVersion = "0.22.1",
                bundleId = "com.naituw.humaninloop.android",
                allowPlainLoopback = true,
                inactiveGraceMs = 10L,
            ),
        )
        scope.launch { engine.events.collect { events += it } }

        try {
            // Engine starts idle in background without Foreground Service (uiForeground=false, serviceActive=false).
            engine.start()
            assertEquals(ConnectionPhase.Idle, engine.state.value.phase)

            // Registering UnifiedPush wakes the engine to register and initiate the probe.
            engine.registerUnifiedPush(endpoint, keys.p256dh, keys.auth)
            awaitUntil("reg+probe (reg=${registers.size}, probe=${probes.size}, phase=${engine.state.value.phase}, mac=${engine.state.value.macs})") {
                registers.size == 1 && probes.size == 1
            }
            assertEquals(endpoint, registers.single().handle)
            assertEquals("unifiedpush", registers.single().provider)
            assertEquals(7L, probes.single().regGeneration)
            assertEquals(0, probes.single().delaySecs)
            awaitUntil("unverified status") { engine.state.value.macs.single().pushStatus == "unverified" }
            assertEquals(7L, localStore.meta(macId).lastPushGeneration)

            // Force background idle before delivering the decrypted probe broadcast to prove wake-on-ACK.
            engine.disconnectCleanly()
            assertEquals(ConnectionPhase.Idle, engine.state.value.phase)

            val probeNonce = probes.single().probeNonce
            engine.ackUnifiedPushProbe(macId, probeNonce)

            awaitUntil("ack+ok (acks=${probeAcks.size}, status=${engine.state.value.macs.single().pushStatus}, phase=${engine.state.value.phase})") {
                probeAcks.size == 1 && engine.state.value.macs.single().pushStatus == "ok"
            }
            assertEquals(probeNonce, probeAcks.single().probeNonce)
            assertEquals(7L, probeAcks.single().regGeneration)
            // Engine must not re-send PushRegister during the wake handshake or remain connected once verified.
            assertEquals(1, registers.size)
            awaitUntil("idle after verify (phase=${engine.state.value.phase})") { engine.state.value.phase == ConnectionPhase.Idle }

            // Re-entering foreground reconnects without re-sending PushRegister for an already-verified digest.
            engine.setUiForeground(true)
            sendFromMac(InboxSnapshot.serializer(), InboxSnapshot(epoch = "ep-1", rev = 1, items = emptyList()))
            awaitUntil("fg connected") { engine.state.value.phase is ConnectionPhase.Connected }
            delay(100)
            assertEquals(1, registers.size)
            assertFalse(hellos.last().bgMqttPush)

            // Toggling background keepalive updates bgMqttPush immediately via a fresh Hello.
            val hellosBeforeService = hellos.size
            engine.setServiceActive(true)
            awaitUntil("hello bgMqttPush=true") { hellos.size > hellosBeforeService && hellos.last().bgMqttPush }
            val hellosBeforeDisable = hellos.size
            engine.setServiceActive(false)
            awaitUntil("hello bgMqttPush=false") { hellos.size > hellosBeforeDisable && !hellos.last().bgMqttPush }
            delay(80)
            assertEquals(1, registers.size)

            // A 410 Gone PushState clears verified state and emits UnifiedPushEndpointGone for endpoint refresh.
            sendFromMac(
                PushState.serializer(),
                PushState(status = "gone", provider = "unifiedpush", verified = false, regGeneration = 7L),
            )
            awaitUntil("gone event") { events.any { it is EngineEvent.UnifiedPushEndpointGone && it.macId == macId } }
            assertEquals("gone", engine.state.value.macs.single().pushStatus)

            // Re-registering after a cold distributor attach race (first probe lost before `?since=none` connects)
            // automatically retransmits a bounded second probe and verifies cleanly.
            val rotatedEndpoint = "https://ntfy.example.com/up_rotated_topic?up=1"
            engine.registerUnifiedPush(rotatedEndpoint, keys.p256dh, keys.auth)
            awaitUntil("rotated first probe") { registers.size == 2 && probes.size == 2 }
            // Simulate first probe lost while distributor SubscriberService is still opening TLS; wait for retry.
            awaitUntil("automatic second probe retry", timeoutMs = 6_000L) { probes.size == 3 }
            engine.ackUnifiedPushProbe(macId, probes.last().probeNonce)
            awaitUntil("verified on second probe") {
                probeAcks.size == 2 && engine.state.value.macs.single().pushStatus == "ok"
            }
        } finally {
            engine.close()
            scope.cancel()
        }
    }
}
