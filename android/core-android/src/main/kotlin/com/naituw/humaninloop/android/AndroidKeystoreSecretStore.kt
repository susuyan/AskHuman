package com.naituw.humaninloop.android

import android.content.Context
import com.naituw.humaninloop.store.SecretReadResult
import com.naituw.humaninloop.store.SecretStore

/**
 * [SecretStore] adapter backed by [KeystoreBlobStore] (hardware-backed Android Keystore
 * AES-256-GCM encryption stored atomically in `noBackupFilesDir`).
 */
class AndroidKeystoreSecretStore(
    private val blobStore: KeystoreBlobStore,
) : SecretStore {

    constructor(
        context: Context,
        fileName: String = KeystoreBlobStore.DEFAULT_FILE_NAME,
        keyAlias: String = AndroidKeystoreAesGcmCipher.DEFAULT_KEY_ALIAS,
    ) : this(
        KeystoreBlobStore(
            context = context,
            fileName = fileName,
            keyAlias = keyAlias,
        ),
    )

    override fun get(key: String): ByteArray? = blobStore.get(key)

    override fun getResult(key: String): SecretReadResult = when (val result = blobStore.getResult(key)) {
        is BlobReadResult.Found -> SecretReadResult.Found(result.data)
        BlobReadResult.NotFound -> SecretReadResult.NotFound
        is BlobReadResult.Failed -> SecretReadResult.Failed(
            message = result.cause.message ?: "keystore read failed",
            cause = result.cause,
        )
    }

    override fun set(key: String, value: ByteArray) {
        blobStore.set(key, value)
    }

    override fun delete(key: String) {
        blobStore.delete(key)
    }

    override fun keys(): Set<String> = blobStore.keys().toSet()

    override fun keys(prefix: String): List<String> = blobStore.keys(prefix)

    override fun clear() {
        blobStore.clear()
    }

    fun recoverIfCorrupted(): Boolean = blobStore.recoverIfCorrupted()
}
