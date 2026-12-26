package com.naituw.humaninloop.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Authenticated encryption primitive used by [KeystoreBlobStore].
 */
interface BlobCipher {
    fun encrypt(plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray
    fun decrypt(ciphertext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray
}

/**
 * AES-256-GCM framing shared by hardware-backed [AndroidKeystoreAesGcmCipher] and JVM test ciphers.
 *
 * Wire layout: `[1B version = 0x01][1B ivLength = 12][12B IV][ciphertext || 16B GCM tag]`.
 */
class AesGcmBlobCipher(
    private val keyProvider: () -> SecretKey,
    private val callerGeneratesIv: Boolean,
    private val random: SecureRandom = SecureRandom(),
) : BlobCipher {

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val key = keyProvider()
        if (callerGeneratesIv) {
            val iv = ByteArray(IV_LENGTH_BYTES).also(random::nextBytes)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        } else {
            // AndroidKeyStore with randomizedEncryptionRequired=true generates its own IV.
            cipher.init(Cipher.ENCRYPT_MODE, key)
        }
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        val iv = cipher.iv
        if (iv == null || iv.size != IV_LENGTH_BYTES) {
            throw GeneralSecurityException("Unexpected AES-GCM IV length: ${iv?.size}")
        }
        val sealed = cipher.doFinal(plaintext)
        val out = ByteArray(2 + iv.size + sealed.size)
        out[0] = FORMAT_VERSION
        out[1] = iv.size.toByte()
        System.arraycopy(iv, 0, out, 2, iv.size)
        System.arraycopy(sealed, 0, out, 2 + iv.size, sealed.size)
        return out
    }

    override fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray {
        val minSize = 2 + IV_LENGTH_BYTES + (TAG_LENGTH_BITS / 8)
        if (ciphertext.size < minSize) {
            throw GeneralSecurityException("Encrypted blob truncated (${ciphertext.size} bytes)")
        }
        if (ciphertext[0] != FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported encrypted blob version: ${ciphertext[0]}")
        }
        val ivLen = ciphertext[1].toInt() and 0xFF
        if (ivLen != IV_LENGTH_BYTES || ciphertext.size < 2 + ivLen + (TAG_LENGTH_BITS / 8)) {
            throw GeneralSecurityException("Invalid AES-GCM IV length: $ivLen")
        }
        val iv = ciphertext.copyOfRange(2, 2 + ivLen)
        val payloadOffset = 2 + ivLen
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        if (aad.isNotEmpty()) {
            cipher.updateAAD(aad)
        }
        return cipher.doFinal(ciphertext, payloadOffset, ciphertext.size - payloadOffset)
    }

    companion object {
        const val FORMAT_VERSION: Byte = 0x01
        const val IV_LENGTH_BYTES: Int = 12
        const val TAG_LENGTH_BITS: Int = 128
        const val TRANSFORMATION: String = "AES/GCM/NoPadding"
    }
}

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher.
 */
class AndroidKeystoreAesGcmCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : BlobCipher {

    private val delegate = AesGcmBlobCipher(
        keyProvider = ::getOrCreateMasterKey,
        callerGeneratesIv = false,
    )

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray =
        delegate.encrypt(plaintext, aad)

    override fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray =
        delegate.decrypt(ciphertext, aad)

    @Synchronized
    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    /**
     * Deletes the master key alias (used only during explicit corruption recovery / reset).
     */
    @Synchronized
    fun deleteMasterKey() {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
    }

    companion object {
        const val ANDROID_KEYSTORE: String = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS: String = "com.naituw.humaninloop.vault.master.v1"
    }
}

/**
 * Tri-state lookup result mirroring iOS `SecretStore.getResult` so transient keystore errors
 * are never confused with an absent entry.
 */
sealed interface BlobReadResult {
    data class Found(val data: ByteArray) : BlobReadResult {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Found && data.contentEquals(other.data))

        override fun hashCode(): Int = data.contentHashCode()
    }

    data object NotFound : BlobReadResult
    data class Failed(val cause: Throwable) : BlobReadResult
}

/**
 * Process-safe file lock coordinating atomic vault reads and writes.
 */
internal class FileLocker(private val lockFile: File) {
    private val inProcessLock = Any()

    fun <T> withLock(block: () -> T): T = synchronized(inProcessLock) {
        lockFile.parentFile?.mkdirs()
        RandomAccessFile(lockFile, "rw").use { raf ->
            raf.channel.lock().use {
                block()
            }
        }
    }
}

/**
 * Encrypted atomic key-value store kept in `context.noBackupFilesDir`, ready to back
 * `:core-store`'s `SecretStore` without deprecated `EncryptedSharedPreferences`.
 *
 * All key names and values live inside a single AES-256-GCM authenticated envelope bound to AAD,
 * written via fsync + atomic rename under an OS file lock.
 */
class KeystoreBlobStore(
    private val directory: File,
    private val fileName: String = DEFAULT_FILE_NAME,
    private val cipher: BlobCipher = AndroidKeystoreAesGcmCipher(),
) {
    private val vaultFile = File(directory, fileName)
    private val tempFile = File(directory, "$fileName.tmp")
    private val locker = FileLocker(File(directory, "$fileName.lock"))
    private val aad = "$AAD_PREFIX|$fileName".toByteArray(Charsets.UTF_8)

    constructor(
        context: Context,
        fileName: String = DEFAULT_FILE_NAME,
        keyAlias: String = AndroidKeystoreAesGcmCipher.DEFAULT_KEY_ALIAS,
    ) : this(
        directory = context.noBackupFilesDir,
        fileName = fileName,
        cipher = AndroidKeystoreAesGcmCipher(keyAlias),
    )

    fun getResult(key: String): BlobReadResult = locker.withLock {
        val entries = try {
            readEntriesLocked()
        } catch (err: Throwable) {
            return@withLock BlobReadResult.Failed(err)
        }
        val found = entries[key]
        if (found != null) BlobReadResult.Found(found.copyOf()) else BlobReadResult.NotFound
    }

    fun get(key: String): ByteArray? = when (val result = getResult(key)) {
        is BlobReadResult.Found -> result.data
        BlobReadResult.NotFound, is BlobReadResult.Failed -> null
    }

    fun set(key: String, value: ByteArray) {
        locker.withLock {
            val entries = readEntriesLocked()
            entries[key] = value.copyOf()
            writeEntriesLocked(entries)
        }
    }

    fun delete(key: String) {
        locker.withLock {
            if (!vaultFile.exists()) return@withLock
            val entries = readEntriesLocked()
            if (entries.remove(key) != null) {
                writeEntriesLocked(entries)
            }
        }
    }

    fun keys(prefix: String = ""): List<String> = locker.withLock {
        val entries = try {
            readEntriesLocked()
        } catch (_: Throwable) {
            return@withLock emptyList()
        }
        entries.keys
            .filter { prefix.isEmpty() || it.startsWith(prefix) }
            .sorted()
    }

    fun clear() {
        locker.withLock {
            if (vaultFile.exists()) {
                vaultFile.delete()
            }
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    /**
     * Checks vault integrity and, if the persisted blob is unreadable/tampered, quarantines it as
     * `<fileName>.corrupt` and starts a fresh empty store. Returns true if recovery took place.
     */
    fun recoverIfCorrupted(): Boolean = locker.withLock {
        if (!vaultFile.exists()) return@withLock false
        val corrupted = try {
            readEntriesLocked()
            false
        } catch (_: Throwable) {
            true
        }
        if (!corrupted) return@withLock false

        val backup = File(directory, "$fileName.corrupt")
        if (backup.exists()) {
            backup.delete()
        }
        if (!vaultFile.renameTo(backup)) {
            vaultFile.delete()
        }
        if (tempFile.exists()) {
            tempFile.delete()
        }
        true
    }

    private fun readEntriesLocked(): MutableMap<String, ByteArray> {
        if (!vaultFile.exists()) return LinkedHashMap()
        val encrypted = vaultFile.readBytes()
        if (encrypted.isEmpty()) {
            throw IOException("Encrypted vault file is empty")
        }
        val plaintext = cipher.decrypt(encrypted, aad)
        return decodeMap(plaintext)
    }

    private fun writeEntriesLocked(entries: Map<String, ByteArray>) {
        directory.mkdirs()
        val plaintext = encodeMap(entries)
        val encrypted = cipher.encrypt(plaintext, aad)
        FileOutputStream(tempFile).use { fos ->
            fos.write(encrypted)
            fos.flush()
            fos.fd.sync()
        }
        try {
            Files.move(
                tempFile.toPath(),
                vaultFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: Throwable) {
            if (!tempFile.renameTo(vaultFile)) {
                Files.move(tempFile.toPath(), vaultFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }

    private fun encodeMap(entries: Map<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { out ->
            out.write(MAGIC)
            out.writeShort(MAP_VERSION)
            out.writeInt(entries.size)
            for ((key, value) in entries) {
                val keyBytes = key.toByteArray(Charsets.UTF_8)
                out.writeInt(keyBytes.size)
                out.write(keyBytes)
                out.writeInt(value.size)
                out.write(value)
            }
        }
        return baos.toByteArray()
    }

    private fun decodeMap(bytes: ByteArray): MutableMap<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            val magic = ByteArray(MAGIC.size)
            input.readFully(magic)
            if (!magic.contentEquals(MAGIC)) {
                throw IOException("Invalid vault magic header")
            }
            val version = input.readUnsignedShort()
            if (version != MAP_VERSION) {
                throw IOException("Unsupported vault map version: $version")
            }
            val count = input.readInt()
            if (count < 0 || count > MAX_ENTRIES) {
                throw IOException("Invalid vault entry count: $count")
            }
            repeat(count) {
                val keyLen = input.readInt()
                if (keyLen < 0 || keyLen > MAX_KEY_BYTES) {
                    throw IOException("Invalid vault key length: $keyLen")
                }
                val keyBytes = ByteArray(keyLen)
                input.readFully(keyBytes)
                val valLen = input.readInt()
                if (valLen < 0 || valLen > MAX_VALUE_BYTES) {
                    throw IOException("Invalid vault value length: $valLen")
                }
                val valBytes = ByteArray(valLen)
                input.readFully(valBytes)
                result[String(keyBytes, Charsets.UTF_8)] = valBytes
            }
            if (input.available() != 0) {
                throw IOException("Unexpected trailing bytes in vault payload")
            }
        }
        return result
    }

    companion object {
        const val DEFAULT_FILE_NAME: String = "askhuman_vault.bin"
        private const val AAD_PREFIX: String = "askhuman-keystore-blob-v1"
        private val MAGIC: ByteArray = byteArrayOf('A'.code.toByte(), 'H'.code.toByte(), 'K'.code.toByte(), 'V'.code.toByte())
        private const val MAP_VERSION: Int = 1
        private const val MAX_ENTRIES: Int = 10_000
        private const val MAX_KEY_BYTES: Int = 4_096
        private const val MAX_VALUE_BYTES: Int = 2 * 1024 * 1024
    }
}
