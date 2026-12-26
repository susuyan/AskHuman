package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.PairCode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultAndSecretStoreTest {
    private val caps = Caps(newTask = true, interject = true, watch = true, todos = true, away = true)

    private fun pairing(macId: String, name: String, pairedAtMs: Long) = PairingRecord(
        macId = macId,
        macName = name,
        macIcon = "mac-studio",
        phoneId = Bytes.newId(),
        kid = 1,
        m2p = ByteArray(32) { 1 },
        p2m = ByteArray(32) { 2 },
        pairedAtMs = pairedAtMs,
        caps = caps,
        lastEpoch = "a1b2c3d4e5f60708",
        lastRev = 12L,
        lastMarksRev = 3L,
    )

    @Test
    fun inMemorySecretStoreMakesDefensiveCopiesAndListsPrefixes() {
        val store = InMemorySecretStore()
        val raw = byteArrayOf(1, 2, 3)
        store.set("pairing.b", raw)
        raw[0] = 99
        assertArrayEquals(byteArrayOf(1, 2, 3), store.get("pairing.b"))

        val readBack = store.get("pairing.b")!!
        readBack[1] = 88
        assertArrayEquals(byteArrayOf(1, 2, 3), store.get("pairing.b"))

        store.set("pairing.a", byteArrayOf(4))
        store.set("broker", byteArrayOf(5))
        assertEquals(listOf("pairing.a", "pairing.b"), store.keys("pairing."))
        assertEquals(setOf("pairing.a", "pairing.b", "broker"), store.keys())

        store.delete("pairing.a")
        assertNull(store.get("pairing.a"))
        store.clear()
        assertTrue(store.keys().isEmpty())
    }

    @Test
    fun vaultPersistsStablePhoneIdAndHandlesTransientReadFailures() {
        val secrets = InMemorySecretStore()
        val vault = Vault(secrets)
        val first = vault.stablePhoneId()
        assertNotNull(first)
        assertTrue(Bytes.isValidId(first!!))
        assertEquals(first, vault.stablePhoneId())
        assertEquals(first, Vault(secrets).stablePhoneId())

        // Transient failure must return null rather than minting and overwriting the phone id.
        val failingSecrets = object : SecretStore by InMemorySecretStore() {
            override fun getResult(key: String): SecretReadResult = SecretReadResult.Failed("keystore locked")
        }
        assertNull(Vault(failingSecrets).stablePhoneId())
    }

    @Test
    fun activationJournalRecoversBothRecordsAndRollsBackAnInterruptedPairingWrite() {
        val secrets = InMemorySecretStore()
        val vault = Vault(secrets)
        val broker = BrokerSettings("broker.example.com", 8883, 8084, "user", "test")
        val pending = PairingCandidate(broker, pairing(Bytes.newId(), "Mac", 1L), 120_000L)
        vault.candidate = pending
        assertTrue(vault.pairings().isEmpty())
        val failing = Vault(object : SecretStore by secrets {
            override fun set(key: String, value: ByteArray) {
                if (key.startsWith("pairing.")) throw java.io.IOException("Unavailable")
                secrets.set(key, value)
            }
        })
        assertTrue(runCatching { failing.commitPairing(pending) }.exceptionOrNull() is java.io.IOException)
        assertNull(vault.broker)
        assertTrue(vault.pairings().isEmpty())
        assertEquals(pending, vault.candidate)

        vault.candidate = pending.copy(confirmed = true)
        val restored = Vault(secrets)
        assertEquals(broker, restored.broker)
        assertEquals(listOf(pending.record), restored.pairings())
        assertNull(restored.candidate)
    }

    @Test
    fun vaultCrudPairingsBrokerPushDeviceNameAndReinstallDetection() {
        val secrets = InMemorySecretStore()
        val vault = Vault(secrets)
        val macA = Bytes.newId()
        val macB = Bytes.newId()

        assertFalse(vault.hasLeftoverPairings(hasLaunched = false))

        val recB = pairing(macB, "Work Mac", pairedAtMs = 200L)
        val recA = pairing(macA, "Home Mac", pairedAtMs = 100L).copy(alias = "Studio", iconOverride = "macbook")
        vault.savePairing(recB)
        vault.savePairing(recA)

        // Pairings sorted oldest-first; displayName & effectiveIcon honor local overrides.
        val all = vault.pairings()
        assertEquals(listOf(recA, recB), all)
        assertEquals("Studio", all[0].displayName)
        assertEquals(DeviceIcon.MACBOOK, all[0].effectiveIcon)
        assertEquals("Work Mac", all[1].displayName)
        assertEquals(DeviceIcon.MAC_STUDIO, all[1].effectiveIcon)
        assertEquals(recA, vault.pairing(macA))

        // Reinstall detection triggers when pairings exist before first launch flag is set.
        assertTrue(vault.hasLeftoverPairings(hasLaunched = false))
        assertFalse(vault.hasLeftoverPairings(hasLaunched = true))

        val broker = BrokerSettings.fromPairCode(
            PairCode(
                v = 1, h = "Broker.Example.com", p = 8883, w = 8084, u = "user1", pw = "secret",
                r = "https://relay.example.invalid", m = macA, mn = "Home", t = Bytes.newId(),
                ts = Bytes.b64u(ByteArray(32)), ek = Bytes.b64u(ByteArray(32)), x = 9_999_999_999L,
            ),
        )
        vault.broker = broker
        assertEquals(broker, vault.broker)
        assertTrue(broker.sameAccount(broker.copy(host = "broker.example.com", password = "new")))
        assertFalse(broker.isLoopback)
        assertTrue(broker.copy(host = "127.0.0.1").isLoopback)

        val push = PushRegistration(handle = "opaque-handle", env = "prod", expiresAt = 12345L, tokenDigest = "abcd")
        vault.push = push
        assertEquals(push, vault.push)

        vault.deviceName = "Pixel 9"
        assertEquals("Pixel 9", vault.deviceName)

        vault.removePairing(macA)
        assertNull(vault.pairing(macA))
        assertEquals(1, vault.pairings().size)

        val stableId = vault.stablePhoneId()
        vault.forgetAll(keepPhoneId = true)
        assertTrue(vault.pairings().isEmpty())
        assertNull(vault.broker)
        assertNull(vault.push)
        assertFalse(vault.hasLeftoverPairings(hasLaunched = false))
        assertEquals(stableId, vault.stablePhoneId())
    }
}
