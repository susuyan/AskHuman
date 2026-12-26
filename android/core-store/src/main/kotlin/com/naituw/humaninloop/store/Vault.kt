package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AhJson
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@Serializable
data class PairingCandidate(
    val broker: BrokerSettings,
    val record: PairingRecord,
    val expiresAtMs: Long,
    val confirmed: Boolean = false,
)

/**
 * Everything secret about this phone: its stable 26-char [phoneId], device metadata, broker
 * credentials, per-Mac pairing keys (`m2p`/`p2m`), and push registration handle.
 *
 * Every secret stays strictly inside [SecretStore] (never written to plaintext cache files).
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHStore/Vault.swift`.
 */
class Vault(
    private val secrets: SecretStore,
) {
    private val lock = ReentrantLock()
    // Cache immutable phone id in memory to avoid synchronous Keystore reads per packet.
    private var cachedPhoneId: String? = null

    private object Key {
        const val PHONE_ID = "phone.id"
        const val DEVICE_NAME = "phone.device_name"
        const val BROKER = "broker"
        const val PUSH = "push"
        const val CANDIDATE = "pendingPairing"
        const val PAIRING_PREFIX = "pairing."
    }

    /**
     * Stable 26-char lowercase base32 phone id, created on first use and persisted in [SecretStore].
     * Returns `null` if [SecretStore] is transiently unreadable or unwritable.
     */
    fun stablePhoneId(): String? = lock.withLock {
        cachedPhoneId?.let { return it }
        return when (val result = secrets.getResult(Key.PHONE_ID)) {
            is SecretReadResult.Found -> {
                val existing = result.bytes.toString(Charsets.UTF_8)
                if (Bytes.isValidId(existing)) {
                    cachedPhoneId = existing
                    existing
                } else {
                    mintAndPersistPhoneIdLocked()
                }
            }
            SecretReadResult.NotFound -> mintAndPersistPhoneIdLocked()
            is SecretReadResult.Failed -> null
        }
    }

    /** Convenience accessor falling back to an ephemeral id only when [SecretStore] fails transiently. */
    fun phoneId(): String = stablePhoneId() ?: Bytes.newId()

    /** Optional user-visible name of this Android device reported in `hello` / `pair.request`. */
    var deviceName: String?
        get() = secrets.get(Key.DEVICE_NAME)?.toString(Charsets.UTF_8)?.takeIf { it.isNotEmpty() }
        set(value) {
            val clean = value?.trim()?.takeIf { it.isNotEmpty() }
            if (clean == null) {
                secrets.delete(Key.DEVICE_NAME)
            } else {
                runCatching { secrets.set(Key.DEVICE_NAME, clean.toByteArray(Charsets.UTF_8)) }
            }
        }

    // The confirmed journal entry commits both records. Finish any interrupted writes on restart.
    init {
        candidate?.takeIf { it.confirmed }?.let { commitPairing(it) }
    }

    var candidate: PairingCandidate?
        get() = lock.withLock { readJson(PairingCandidate.serializer(), Key.CANDIDATE) }
        set(value) = lock.withLock {
            if (value == null) secrets.delete(Key.CANDIDATE)
            else secrets.set(Key.CANDIDATE, AhJson.encodeToString(PairingCandidate.serializer(), value).encodeToByteArray())
        }

    fun commitPairing(value: PairingCandidate) = lock.withLock {
        val previous = secrets.get(Key.BROKER)
        if (!value.confirmed) candidate = value.copy(confirmed = true)
        secrets.set(Key.BROKER, AhJson.encodeToString(BrokerSettings.serializer(), value.broker).encodeToByteArray())
        try {
            savePairing(value.record)
        } catch (error: Exception) {
            if (previous == null) secrets.delete(Key.BROKER) else secrets.set(Key.BROKER, previous)
            if (!value.confirmed) candidate = value
            throw error
        }
        candidate = null
    }

    /** Shared broker account credentials across all paired Macs. */
    var broker: BrokerSettings?
        get() = lock.withLock { readJson(BrokerSettings.serializer(), Key.BROKER) }
        set(value) = writeJson(BrokerSettings.serializer(), value, Key.BROKER)

    /** Push relay registration handle (unused while Foreground Service mode is active). */
    var push: PushRegistration?
        get() = readJson(PushRegistration.serializer(), Key.PUSH)
        set(value) = writeJson(PushRegistration.serializer(), value, Key.PUSH)

    /** All paired Macs ordered oldest-paired first. */
    fun pairings(): List<PairingRecord> = readPairings().getOrDefault(emptyList())

    /** Only a complete read can authorize deletion of data for absent Macs. */
    fun readPairings(): Result<List<PairingRecord>> = lock.withLock {
        try {
            val records = secrets.keys(Key.PAIRING_PREFIX).map { key ->
                val bytes = when (val read = secrets.getResult(key)) {
                    is SecretReadResult.Found -> read.bytes
                    is SecretReadResult.Failed -> return Result.failure(java.io.IOException(read.message, read.cause))
                    SecretReadResult.NotFound -> return Result.failure(java.io.IOException("Pairing disappeared during read"))
                }
                val record = AhJson.decodeFromString(PairingRecord.serializer(), bytes.decodeToString())
                check(key == Key.PAIRING_PREFIX + record.macId) { "Pairing key mismatch" }
                record
            }
            Result.success(records.sortedBy { it.pairedAtMs })
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    /** Looks up one paired Mac by its 26-char [macId]. */
    fun pairing(macId: String): PairingRecord? =
        lock.withLock { readJson(PairingRecord.serializer(), Key.PAIRING_PREFIX + macId) }

    /** Persists or replaces a [PairingRecord]. Throws if [SecretStore] fails to write. */
    fun savePairing(record: PairingRecord) {
        val bytes = AhJson.encodeToString(PairingRecord.serializer(), record).toByteArray(Charsets.UTF_8)
        secrets.set(Key.PAIRING_PREFIX + record.macId, bytes)
    }

    /** Removes a single Mac's pairing record from [SecretStore]. */
    fun removePairing(macId: String) {
        secrets.delete(Key.PAIRING_PREFIX + macId)
    }

    /**
     * Returns `true` when [SecretStore] still holds pairings across a fresh launch
     * (`hasLaunched == false`), allowing the UI to prompt the user to keep or remove them.
     */
    fun hasLeftoverPairings(hasLaunched: Boolean): Boolean =
        !hasLaunched && pairings().isNotEmpty()

    /**
     * Removes all pairings, broker credentials, and push registration from [SecretStore].
     * When [keepPhoneId] is `false`, also rotates/clears the cached phone id.
     */
    fun forgetAll(keepPhoneId: Boolean = true) {
        candidate = null
        for (key in secrets.keys(Key.PAIRING_PREFIX)) {
            secrets.delete(key)
        }
        secrets.delete(Key.BROKER)
        secrets.delete(Key.PUSH)
        if (!keepPhoneId) {
            lock.withLock {
                cachedPhoneId = null
                secrets.delete(Key.PHONE_ID)
            }
        }
    }

    private fun mintAndPersistPhoneIdLocked(): String? {
        val id = Bytes.newId()
        return try {
            secrets.set(Key.PHONE_ID, id.toByteArray(Charsets.UTF_8))
            cachedPhoneId = id
            id
        } catch (_: Exception) {
            null
        }
    }

    private fun <T> readJson(serializer: KSerializer<T>, key: String): T? {
        val data = secrets.get(key) ?: return null
        return try {
            AhJson.decodeFromString(serializer, data.toString(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    private fun <T> writeJson(serializer: KSerializer<T>, value: T?, key: String) {
        if (value == null) {
            secrets.delete(key)
            return
        }
        runCatching {
            val bytes = AhJson.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)
            secrets.set(key, bytes)
        }
    }
}
