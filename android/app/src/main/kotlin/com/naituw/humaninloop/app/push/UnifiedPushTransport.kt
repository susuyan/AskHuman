package com.naituw.humaninloop.app.push

import android.app.BroadcastOptions
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import com.naituw.humaninloop.app.AskHumanApplication
import com.naituw.humaninloop.crypto.Bytes
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.WebPushCrypto
import com.naituw.humaninloop.store.PushDecryptResult
import com.naituw.humaninloop.store.PushDecryptor
import com.naituw.humaninloop.store.PushRegistration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.Executors

private const val DISTRIBUTOR = "org.unifiedpush.android.distributor."
private const val CONNECTOR = "org.unifiedpush.android.connector."
private const val REGISTER = DISTRIBUTOR + "REGISTER"
private const val UNREGISTER = DISTRIBUTOR + "UNREGISTER"
private const val MESSAGE_ACK = DISTRIBUTOR + "MESSAGE_ACK"
private const val NEW_ENDPOINT = CONNECTOR + "NEW_ENDPOINT"
private const val MESSAGE = CONNECTOR + "MESSAGE"
private const val UNREGISTERED = CONNECTOR + "UNREGISTERED"
private const val REGISTRATION_FAILED = CONNECTOR + "REGISTRATION_FAILED"
private const val TEMP_UNAVAILABLE = CONNECTOR + "TEMP_UNAVAILABLE"

class UnifiedPushTransport(context: Context) {
    private val app = context.applicationContext
    private val state = app.getSharedPreferences("unified-push", Context.MODE_PRIVATE)
    private val container get() = (app as AskHumanApplication).container

    val distributorPackage: String? get() = state.getString("distributor", null)
    val endpoint: String? get() = state.getString("endpoint", null)
    private val token: String? get() = state.getString("token", null)

    fun distributors(): List<String> = app.packageManager.queryBroadcastReceivers(Intent(REGISTER), 0)
        .filter { it.activityInfo.exported }.map { it.activityInfo.packageName }.distinct()

    fun isAvailable(): Boolean = distributors().isNotEmpty()

    suspend fun enable() = withContext(Dispatchers.IO) {
        registrationLock.withLock {
            val available = distributors()
            val target = distributorPackage?.takeIf { it in available } ?: available.firstOrNull() ?: return@withLock
            state.edit().putString("distributor", target).apply()
            ensureKeyPair()
            requestDistributorEndpointLocked()
        }
    }

    suspend fun refreshEndpoint() = withContext(Dispatchers.IO) {
        registrationLock.withLock {
            val available = distributors()
            val target = distributorPackage?.takeIf { it in available } ?: available.firstOrNull() ?: return@withLock
            token?.let { send(target, UNREGISTER, it) }
            state.edit()
                .putString("distributor", target)
                .remove("token")
                .remove("endpoint")
                .apply()
            ensureKeyPair()
            requestDistributorEndpointLocked()
        }
    }

    suspend fun disable() = withContext(Dispatchers.IO) {
        registrationLock.withLock { disableLocalLocked() }
        container.activeSession.value.backend.unregisterUnifiedPush()
    }

    private fun disableLocalLocked() {
        val target = distributorPackage
        val registration = token
        state.edit().clear().apply()
        container.vault.push = null
        if (target != null && registration != null) send(target, UNREGISTER, registration)
    }

    private fun ensureKeyPair(): PushRegistration {
        container.vault.push?.takeIf { !it.privateKeyPkcs8.isNullOrBlank() && !it.p256dh.isNullOrBlank() && !it.auth.isNullOrBlank() }
            ?.let { return it }
        val generated = WebPushCrypto.generateKeys()
        val nowSec = System.currentTimeMillis() / 1000
        val registration = PushRegistration(
            handle = endpoint.orEmpty(),
            env = "direct",
            expiresAt = nowSec + 365L * 24 * 3600,
            tokenDigest = Bytes.sha256Hex(generated.p256dh.encodeToByteArray()),
            provider = "unifiedpush",
            p256dh = generated.p256dh,
            auth = generated.auth,
            privateKeyPkcs8 = generated.privateKeyPkcs8,
        )
        container.vault.push = registration
        return registration
    }

    private fun requestDistributorEndpointLocked() {
        val target = distributorPackage ?: return
        val registration = token ?: Bytes.newMsgId().also { state.edit().putString("token", it).apply() }
        send(target, REGISTER, registration, message = "AskHuman")
    }

    private suspend fun submitEndpointLocked(url: String) {
        val keys = ensureKeyPair()
        val nowSec = System.currentTimeMillis() / 1000
        container.vault.push = keys.copy(
            handle = url,
            expiresAt = nowSec + 365L * 24 * 3600,
            tokenDigest = Bytes.sha256Hex("$url|${keys.p256dh}".encodeToByteArray()),
        )
        container.activeSession.value.backend.registerUnifiedPush(url, keys.p256dh!!, keys.auth!!)
    }

    private fun send(target: String, action: String, registration: String, id: String? = null, message: String? = null) {
        val intent = Intent(action).setPackage(target).putExtra("token", registration)
        if (id != null) intent.putExtra("id", id)
        if (message != null) intent.putExtra("message", message)
        if (Build.VERSION.SDK_INT >= 34) {
            val options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true)
            app.sendBroadcast(intent, null, options.toBundle())
        } else {
            val identity = PendingIntent.getBroadcast(
                app, 0, Intent().setPackage("org.unifiedpush.dummy_app"), PendingIntent.FLAG_IMMUTABLE,
            )
            app.sendBroadcast(intent.putExtra("pi", identity))
        }
    }

    internal fun receive(intent: Intent) {
        val registration = token ?: return
        if (intent.getStringExtra("token") != registration) return
        val target = distributorPackage ?: return
        when (intent.action) {
            NEW_ENDPOINT -> {
                val url = intent.getStringExtra("endpoint")?.trim() ?: return
                if (!WebPushCrypto.isValidUnifiedPushEndpoint(url)) {
                    state.edit().remove("endpoint").apply()
                    return
                }
                state.edit().putString("endpoint", url).apply()
                runBlocking {
                    registrationLock.withLock { runCatching { submitEndpointLocked(url) } }
                }
            }
            MESSAGE -> {
                val bytes = intent.getByteArrayExtra("bytesMessage")
                    ?: intent.getStringExtra("message")?.encodeToByteArray()
                    ?: return
                val data = decryptIncomingMessage(bytes) ?: return
                handleDecryptedMessage(data)
            }
            UNREGISTERED, REGISTRATION_FAILED -> {
                state.edit().clear().apply()
                runBlocking {
                    registrationLock.withLock {
                        container.vault.push = null
                        runCatching { container.activeSession.value.backend.unregisterUnifiedPush() }
                    }
                }
            }
            TEMP_UNAVAILABLE -> Unit
            else -> return
        }
        intent.getStringExtra("id")?.let { send(target, MESSAGE_ACK, registration, it) }
    }

    private fun decryptIncomingMessage(bytes: ByteArray): ByteArray? {
        val keys = container.vault.push
        if (keys?.privateKeyPkcs8 != null && keys.p256dh != null && keys.auth != null) {
            WebPushCrypto.decryptAes128Gcm(keys.privateKeyPkcs8!!, keys.p256dh!!, keys.auth!!, bytes)?.let { return it }
        }
        return bytes.takeIf { it.isNotEmpty() && it[0] == '{'.code.toByte() }
    }

    fun handleDecryptedMessage(data: ByteArray) {
        val payload = try {
            AhJson.parseToJsonElement(data.decodeToString()) as? JsonObject ?: return
        } catch (_: Exception) {
            return
        }
        val envelope = when (val ah = payload["ah"]) {
            null -> payload.toString()
            is JsonObject -> ah.toString()
            is JsonPrimitive -> ah.content
            else -> return
        }
        when (val result = PushDecryptor.decryptAhJson(envelope.encodeToByteArray(), container.vault)) {
            is PushDecryptResult.Success -> {
                val plain = result.push.plain
                if (plain.k == "probe") {
                    runBlocking {
                        runCatching {
                            container.activeSession.value.backend.ackUnifiedPushProbe(result.push.macId, plain.text)
                        }
                    }
                } else {
                    container.notificationManager.notifyPush(result.push)
                }
            }
            is PushDecryptResult.Failure -> Unit
        }
    }

    companion object {
        private val registrationLock = Mutex()
    }
}

class UnifiedPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        worker.execute {
            try {
                UnifiedPushTransport(context).receive(intent)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val worker = Executors.newSingleThreadExecutor()
    }
}

class UnifiedPushBindingService : Service() {
    override fun onBind(intent: Intent) = Binder()
}
