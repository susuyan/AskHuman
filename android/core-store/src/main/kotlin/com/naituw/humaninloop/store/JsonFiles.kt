package com.naituw.humaninloop.store

import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AhJson
import kotlinx.serialization.KSerializer
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Crash-safe atomic file writer: writes to a sibling temporary file, fsyncs its descriptor,
 * and replaces [target] via atomic rename (falling back to non-atomic replace only when the
 * underlying filesystem refuses `ATOMIC_MOVE`).
 */
object AtomicFileWriter {
    fun writeBytes(target: File, data: ByteArray): Boolean {
        val parent = target.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs() && !parent.isDirectory) return false
        if (!parent.isDirectory) return false

        var tmp: File? = null
        return try {
            tmp = File.createTempFile(".tmp-", ".part", parent)
            FileOutputStream(tmp).use { out ->
                out.write(data)
                out.flush()
                runCatching { out.fd.sync() }
            }
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            tmp = null
            true
        } catch (_: Exception) {
            false
        } finally {
            tmp?.delete()
        }
    }
}

/**
 * Persists a single serializable value as an atomically written UTF-8 JSON file.
 * Corrupt or unreadable files safely return `null` instead of crashing the caller.
 */
class JsonFile<T>(
    val file: File,
    private val serializer: KSerializer<T>,
) {
    private val lock = ReentrantLock()

    fun load(): T? = lock.withLock {
        if (!file.isFile) return null
        return try {
            val text = file.readText(Charsets.UTF_8)
            AhJson.decodeFromString(serializer, text)
        } catch (_: Exception) {
            null
        }
    }

    fun save(value: T): Boolean = lock.withLock {
        val bytes = try {
            AhJson.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)
        } catch (_: Exception) {
            return false
        }
        AtomicFileWriter.writeBytes(file, bytes)
    }

    fun remove() {
        lock.withLock {
            Files.deleteIfExists(file.toPath())
        }
    }
}

/**
 * Directory of atomically written JSON files, one per logical key.
 * Keys are encoded with unpadded base64url so arbitrary strings remain safe filenames.
 */
class JsonDirectory<T>(
    val directory: File,
    private val serializer: KSerializer<T>,
) {
    private val lock = ReentrantLock()

    fun fileFor(key: String): File =
        File(directory, Bytes.b64u(key.toByteArray(Charsets.UTF_8)) + ".json")

    fun load(key: String): T? = lock.withLock {
        val target = fileFor(key)
        if (!target.isFile) return null
        return try {
            AhJson.decodeFromString(serializer, target.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    fun all(): List<T> = lock.withLock {
        val files = directory.listFiles() ?: return emptyList()
        val out = ArrayList<T>()
        for (file in files) {
            if (!file.isFile || !file.name.endsWith(".json")) continue
            val decoded = try {
                AhJson.decodeFromString(serializer, file.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                null
            }
            if (decoded != null) out.add(decoded)
        }
        out
    }

    fun existingFileNames(): Set<String> = lock.withLock {
        val files = directory.listFiles() ?: return emptySet()
        files.asSequence()
            .filter { it.isFile && it.name.endsWith(".json") }
            .map { it.name }
            .toSet()
    }

    fun save(value: T, key: String): Boolean = lock.withLock {
        val bytes = try {
            AhJson.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)
        } catch (_: Exception) {
            return false
        }
        AtomicFileWriter.writeBytes(fileFor(key), bytes)
    }

    fun remove(key: String) {
        lock.withLock {
            Files.deleteIfExists(fileFor(key).toPath())
        }
    }

    fun removeAll() {
        lock.withLock {
            runCatching { directory.deleteRecursively() }
        }
    }
}
