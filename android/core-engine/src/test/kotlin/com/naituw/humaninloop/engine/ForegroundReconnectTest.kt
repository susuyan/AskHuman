package com.naituw.humaninloop.engine

import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.store.BrokerSettings
import com.naituw.humaninloop.store.InMemorySecretStore
import com.naituw.humaninloop.store.LocalStore
import com.naituw.humaninloop.store.PairingRecord
import com.naituw.humaninloop.store.Vault
import com.naituw.humaninloop.transport.BrokerEndpoint
import com.naituw.humaninloop.transport.LoopbackBroker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class ForegroundReconnectTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun foregroundWakesBackoffOnTheSameNetworkWithoutRestartingAHealthyLink() = runTest {
        val vault = Vault(InMemorySecretStore())
        vault.broker = BrokerSettings("mq.example.invalid", 8883, 8084, "acct", "pw")
        vault.savePairing(
            PairingRecord(
                macId = "aaaaaaaaaaaaaaaaaaaaaaaaaa",
                macName = "Test Mac",
                phoneId = vault.phoneId(),
                m2p = ByteArray(32),
                p2m = ByteArray(32),
                pairedAtMs = 0,
                caps = Caps(newTask = false, interject = false, watch = true),
            ),
        )
        val client = LoopbackBroker(mapOf("acct" to "pw")).makeClient()
        client.refusedKinds = setOf(BrokerEndpoint.Kind.TLS, BrokerEndpoint.Kind.WSS)
        val engine = PhoneEngine(
            vault, LocalStore(folder.newFolder()), client, backgroundScope,
            initialConfig = EngineConfig(deviceName = "Phone", appVersion = "1"),
        )
        try {
            engine.start()
            engine.handleNetworkPathChanged(true, "wifi")
            engine.setServiceActive(true)
            runCurrent()
            assertTrue(engine.state.value.phase is ConnectionPhase.Backoff)
            client.refusedKinds = emptySet()
            engine.handleNetworkPathChanged(true, "wifi")
            engine.setUiForeground(true)
            runCurrent()
            assertTrue(client.isConnected)
            val attempts = client.attempts.size
            engine.setUiForeground(false)
            engine.setUiForeground(true)
            advanceTimeBy(11_000)
            runCurrent()
            assertEquals(attempts, client.attempts.size)
            assertTrue(client.isConnected)
            engine.setServiceActive(false)
            assertTrue(client.isConnected)
            engine.setUiForeground(false)
            runCurrent()
            assertFalse(client.isConnected)

            // Stop before the transport gets a chance to process the next connection.
            engine.setUiForeground(true)
            engine.setUiForeground(false)
            runCurrent()
            assertFalse(client.isConnected)
        } finally {
            engine.close()
        }
    }
}
