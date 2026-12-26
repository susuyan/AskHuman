package com.naituw.humaninloop.android

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.store.BrokerSettings
import com.naituw.humaninloop.store.PairingRecord
import com.naituw.humaninloop.store.SecretReadResult
import com.naituw.humaninloop.store.Vault
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class KeystoreBlobStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun testCipher(): BlobCipher {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        return AesGcmBlobCipher(keyProvider = { key }, callerGeneratesIv = true)
    }

    @Test
    fun aesGcmRoundTripAndTamperAndAadDetection() {
        val cipher = testCipher()
        val aad = "askhuman-test-aad".encodeToByteArray()
        val plaintext = "secret-pairing-key-material".encodeToByteArray()

        val sealed1 = cipher.encrypt(plaintext, aad)
        val sealed2 = cipher.encrypt(plaintext, aad)
        assertFalse("each seal must use a fresh random IV", sealed1.contentEquals(sealed2))
        assertArrayEquals(plaintext, cipher.decrypt(sealed1, aad))
        assertArrayEquals(plaintext, cipher.decrypt(sealed2, aad))

        // Flip a single bit in ciphertext -> GCM authentication must fail.
        val tampered = sealed1.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
        assertThrowsSecurityException { cipher.decrypt(tampered, aad) }

        // Wrong AAD must fail authentication.
        assertThrowsSecurityException { cipher.decrypt(sealed1, "wrong-aad".encodeToByteArray()) }

        // Truncated blob must fail.
        assertThrowsSecurityException { cipher.decrypt(ByteArray(10), aad) }

        // Unsupported version must fail.
        val badVersion = sealed1.copyOf().apply { this[0] = 0x02 }
        assertThrowsSecurityException { cipher.decrypt(badVersion, aad) }
    }

    @Test
    fun blobStoreCrudPersistsEncryptedWithoutLeakingPlaintext() {
        val dir = tempFolder.newFolder("vault")
        val cipher = testCipher()
        val store = KeystoreBlobStore(dir, "vault.bin", cipher)

        assertEquals(BlobReadResult.NotFound, store.getResult("phone.id"))
        assertNull(store.get("phone.id"))

        store.set("phone.id", "abcdefghijklmnopqrstuvwx22".encodeToByteArray())
        store.set("pairing.mac1", """{"macId":"mac1","secret":"top-secret-bytes"}""".encodeToByteArray())
        store.set("pairing.mac2", """{"macId":"mac2"}""".encodeToByteArray())

        // On-disk bytes must not expose key names or secret values in plaintext.
        val rawOnDisk = File(dir, "vault.bin").readBytes().decodeToString()
        assertFalse(rawOnDisk.contains("top-secret-bytes"))
        assertFalse(rawOnDisk.contains("pairing.mac1"))

        // Reopen with a new store instance backed by the same file and key.
        val reopened = KeystoreBlobStore(dir, "vault.bin", cipher)
        assertEquals(
            BlobReadResult.Found("abcdefghijklmnopqrstuvwx22".encodeToByteArray()),
            reopened.getResult("phone.id"),
        )
        assertEquals(listOf("pairing.mac1", "pairing.mac2"), reopened.keys("pairing."))
        assertEquals(listOf("pairing.mac1", "pairing.mac2", "phone.id"), reopened.keys())

        reopened.delete("pairing.mac1")
        assertEquals(BlobReadResult.NotFound, reopened.getResult("pairing.mac1"))
        assertEquals(listOf("pairing.mac2"), reopened.keys("pairing."))

        reopened.clear()
        assertTrue(reopened.keys().isEmpty())
    }

    @Test
    fun corruptedVaultReportsFailedAndRecoversCleanlyWhenRequested() {
        val dir = tempFolder.newFolder("vault-corrupt")
        val cipher = testCipher()
        val store = KeystoreBlobStore(dir, "vault.bin", cipher)
        store.set("phone.id", "phone-1".encodeToByteArray())

        // Corrupt the encrypted file on disk.
        val file = File(dir, "vault.bin")
        val corrupted = file.readBytes()
        corrupted[corrupted.size / 2] = (corrupted[corrupted.size / 2].toInt() xor 0xFF).toByte()
        file.writeBytes(corrupted)

        // Must surface Failed rather than silently pretending the key does not exist.
        assertTrue(store.getResult("phone.id") is BlobReadResult.Failed)

        assertTrue(store.recoverIfCorrupted())
        assertTrue(File(dir, "vault.bin.corrupt").exists())
        assertEquals(BlobReadResult.NotFound, store.getResult("phone.id"))

        store.set("phone.id", "phone-2".encodeToByteArray())
        assertArrayEquals("phone-2".encodeToByteArray(), store.get("phone.id"))
        assertFalse(store.recoverIfCorrupted())
    }

    @Test
    fun vaultRoundTripAndFailurePropagationThroughAndroidKeystoreSecretStore() {
        val dir = tempFolder.newFolder("vault-adapter")
        val cipher = testCipher()
        val adapter = AndroidKeystoreSecretStore(KeystoreBlobStore(dir, "vault.bin", cipher))
        val vault = Vault(adapter)

        val phoneId = vault.stablePhoneId()
        assertNotNull(phoneId)
        assertTrue(Bytes.isValidId(phoneId!!))

        vault.deviceName = "Pixel Test"
        vault.broker = BrokerSettings(
            host = "mq.example.com",
            port = 8883,
            wsPort = 8084,
            username = "u1",
            password = "pw",
        )

        val macId = Bytes.newId()
        val m2p = ByteArray(32) { (it + 1).toByte() }
        val p2m = ByteArray(32) { (it + 33).toByte() }
        val record = PairingRecord(
            macId = macId,
            macName = "Studio Mac",
            phoneId = phoneId,
            m2p = m2p,
            p2m = p2m,
            pairedAtMs = 1_792_900_000_000L,
            caps = Caps(newTask = true, interject = true, watch = true, todos = true, answerTodos = true, away = true),
        )
        vault.savePairing(record)

        // Reopen cleanly from disk using the same cipher.
        val reopenedAdapter = AndroidKeystoreSecretStore(KeystoreBlobStore(dir, "vault.bin", cipher))
        val reopenedVault = Vault(reopenedAdapter)
        assertEquals(phoneId, reopenedVault.stablePhoneId())
        assertEquals("Pixel Test", reopenedVault.deviceName)
        assertEquals("mq.example.com", reopenedVault.broker?.host)

        val restored = reopenedVault.pairing(macId)
        assertNotNull(restored)
        assertEquals("Studio Mac", restored!!.macName)
        assertArrayEquals(m2p, restored.m2p)
        assertArrayEquals(p2m, restored.p2m)

        // Corrupt vault on disk -> SecretReadResult.Failed prevents Vault from silently minting a new phoneId.
        val file = File(dir, "vault.bin")
        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        file.writeBytes(bytes)

        val damagedAdapter = AndroidKeystoreSecretStore(KeystoreBlobStore(dir, "vault.bin", cipher))
        assertTrue(damagedAdapter.getResult("phone.id") is SecretReadResult.Failed)
        assertNull(Vault(damagedAdapter).stablePhoneId())
    }

    private fun assertThrowsSecurityException(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected GeneralSecurityException")
        } catch (_: GeneralSecurityException) {
            // Expected.
        }
    }
}
