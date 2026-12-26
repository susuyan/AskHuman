package com.naituw.humaninloop.store

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Result of reading a secret so callers can distinguish a missing entry from a transient
 * Keystore/storage failure.
 */
sealed class SecretReadResult {
    data class Found(val bytes: ByteArray) : SecretReadResult() {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Found && bytes.contentEquals(other.bytes))

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    data object NotFound : SecretReadResult()

    data class Failed(
        val message: String,
        val cause: Throwable? = null,
    ) : SecretReadResult()
}

/**
 * Small key-value store for sensitive device secrets: phone id, broker credentials, pairing keys,
 * and push registration handles. Backed by Android Keystore in `:core-android` and by
 * [InMemorySecretStore] in pure-JVM tests and mocks.
 */
interface SecretStore {
    fun get(key: String): ByteArray?

    fun getResult(key: String): SecretReadResult =
        get(key)?.let { SecretReadResult.Found(it) } ?: SecretReadResult.NotFound

    fun set(key: String, value: ByteArray)

    fun delete(key: String)

    fun keys(): Set<String>

    fun keys(prefix: String): List<String> =
        keys().filter { it.startsWith(prefix) }.sorted()

    fun clear()
}

/**
 * Thread-safe in-memory [SecretStore] for pure-JVM unit tests, previews, and mock mode.
 */
class InMemorySecretStore : SecretStore {
    private val lock = ReentrantLock()
    private val items = LinkedHashMap<String, ByteArray>()

    override fun get(key: String): ByteArray? = lock.withLock {
        items[key]?.copyOf()
    }

    override fun set(key: String, value: ByteArray) {
        lock.withLock {
            items[key] = value.copyOf()
        }
    }

    override fun delete(key: String) {
        lock.withLock {
            items.remove(key)
        }
    }

    override fun keys(): Set<String> = lock.withLock {
        items.keys.toSet()
    }

    override fun clear() {
        lock.withLock {
            items.clear()
        }
    }
}
