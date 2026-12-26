package com.naituw.humaninloop.app.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.naituw.humaninloop.app.MainActivity
import com.naituw.humaninloop.app.R
import com.naituw.humaninloop.app.locale.AppLocaleController
import com.naituw.humaninloop.app.notifications.AskHumanNotificationManager
import com.naituw.humaninloop.app.notifications.NotificationChannels
import com.naituw.humaninloop.feature.macssettings.KeepaliveState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Live status snapshot rendered in [AskHumanConnectionService]'s ongoing notification. */
data class ConnectionServiceStatus(
    val connectedMacs: Int = 0,
    val totalMacs: Int = 0,
    val connecting: Boolean = false,
    val brokerConnected: Boolean = false,
    val detail: String? = null,
    val brokerError: Boolean = false,
) {
    val brokerMessageRes: Int? get() = when {
        brokerError -> R.string.service_broker_unreachable
        brokerConnected -> null
        connecting -> R.string.service_broker_connecting
        else -> R.string.service_disconnected
    }

    val titleRes: Int get() = when {
        brokerConnected && connectedMacs > 0 -> R.string.service_title
        connecting -> R.string.service_title_connecting
        else -> R.string.app_name
    }
}

/**
 * Bridge contract implemented by `AppContainer` (`PhoneEngine`) so [AskHumanConnectionService]
 * can activate/deactivate background MQTT (`fg = 1` with UI watches closed) without coupling to
 * engine internals at compile time.
 */
interface ConnectionServiceDelegate {
    val status: StateFlow<ConnectionServiceStatus>
    fun canStartService(): Boolean
    fun onServiceStarted()
    fun onServiceFailed(reason: KeepaliveState)
    fun onServiceStopped()
    fun onDisconnectRequested()
}

/** Process-local bridge attaching `AppContainer`'s [ConnectionServiceDelegate] to the service. */
object ConnectionServiceBridge {
    @Volatile
    var delegate: ConnectionServiceDelegate? = null
}

/**
 * Persistent foreground service (`foregroundServiceType="remoteMessaging"`) that keeps the
 * E2E-encrypted MQTT connection alive with `fg: 1` when the UI is backgrounded, enabling real-time
 * request and follow alerts on Android without requiring an APNs/FCM relay.
 */
class AskHumanConnectionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var statusJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AskHumanNotificationManager(this).ensureChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                ConnectionServiceBridge.delegate?.onDisconnectRequested()
                stopForegroundCleanly()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                ConnectionServiceBridge.delegate?.onServiceStopped()
                stopForegroundCleanly()
                return START_NOT_STICKY
            }
            else -> {
                val delegate = ConnectionServiceBridge.delegate
                if (delegate == null || !delegate.canStartService()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val result = promoteToForeground(delegate.status.value)
                if (result != KeepaliveState.ACTIVE) {
                    delegate.onServiceFailed(result)
                    stopSelf()
                    return START_NOT_STICKY
                }
                delegate.onServiceStarted()
                observeStatus(delegate)
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        statusJob?.cancel()
        statusJob = null
        serviceScope.cancel()
        ConnectionServiceBridge.delegate?.onServiceStopped()
        super.onDestroy()
    }

    private fun observeStatus(delegate: ConnectionServiceDelegate) {
        statusJob?.cancel()
        statusJob = serviceScope.launch {
            delegate.status.combine(AppLocaleController.notificationLanguage) { status, _ -> status }
                .collect { next ->
                    updateOngoingNotification(next)
                }
        }
    }

    private fun promoteToForeground(status: ConnectionServiceStatus): KeepaliveState {
        val notification = buildOngoingNotification(status)
        return attemptForegroundService {
            val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            KeepaliveState.ACTIVE
        }
    }

    private fun updateOngoingNotification(status: ConnectionServiceStatus) {
        val notification = buildOngoingNotification(status)
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Ignore when POST_NOTIFICATIONS permission was revoked while running.
        }
    }

    private fun buildOngoingNotification(status: ConnectionServiceStatus): Notification {
        val localized = AppLocaleController.localized(this)
        val title = localized.getString(status.titleRes)
        val contentText = status.brokerMessageRes?.let { localized.getString(it) } ?: status.detail ?: when {
            status.connectedMacs == 1 && status.totalMacs <= 1 ->
                localized.getString(R.string.service_connected_one)
            status.connectedMacs > 0 && status.totalMacs > status.connectedMacs ->
                localized.getString(R.string.service_connected_partial, status.connectedMacs, status.totalMacs)
            status.connectedMacs > 1 ->
                localized.getString(R.string.service_connected_many, status.connectedMacs)
            else -> localized.getString(R.string.service_waiting_macs)
        }

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val disconnectIntent = Intent(this, AskHumanConnectionService::class.java).apply {
            action = ACTION_DISCONNECT
        }
        val disconnectPending = PendingIntent.getService(
            this,
            REQUEST_CODE_DISCONNECT,
            disconnectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, NotificationChannels.CHANNEL_CONNECTION)
            .setSmallIcon(R.drawable.ic_stat_askhuman)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPending)
            .addAction(0, localized.getString(R.string.service_action_disconnect), disconnectPending)
            .build()
    }

    private fun stopForegroundCleanly() {
        statusJob?.cancel()
        statusJob = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "com.naituw.humaninloop.action.CONNECTION_START"
        const val ACTION_STOP = "com.naituw.humaninloop.action.CONNECTION_STOP"
        const val ACTION_DISCONNECT = "com.naituw.humaninloop.action.CONNECTION_DISCONNECT"

        private const val REQUEST_CODE_OPEN = 1001
        private const val REQUEST_CODE_DISCONNECT = 1002

        fun start(context: Context): KeepaliveState {
            val intent = Intent(context, AskHumanConnectionService::class.java).apply {
                action = ACTION_START
            }
            return attemptForegroundService {
                ContextCompat.startForegroundService(context, intent)
                KeepaliveState.STARTING
            }
        }

        /** Stops the foreground service cleanly. */
        fun stop(context: Context) {
            val intent = Intent(context, AskHumanConnectionService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
        }
    }
}

internal inline fun attemptForegroundService(action: () -> KeepaliveState): KeepaliveState =
    try {
        action()
    } catch (_: SecurityException) {
        KeepaliveState.NOT_PERMITTED
    } catch (_: IllegalStateException) {
        // Includes ForegroundServiceStartNotAllowedException on Android 12 and later.
        KeepaliveState.RESTRICTED
    }
