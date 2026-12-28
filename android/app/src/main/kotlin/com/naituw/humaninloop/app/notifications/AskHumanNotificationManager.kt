package com.naituw.humaninloop.app.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.naituw.humaninloop.app.MainActivity
import com.naituw.humaninloop.app.R
import com.naituw.humaninloop.app.locale.AppLocaleController
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.protocol.PushPlain
import com.naituw.humaninloop.store.DecryptedPush

/**
 * Manages AskHuman Android notification channels, per-Mac grouping, foreground suppression,
 * resolved-request cancellation, and tap deep-link PendingIntents.
 */
class AskHumanNotificationManager(
    private val context: Context,
    private val strings: NotificationStrings = AndroidNotificationStrings(context),
) {
    private val systemManager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val compatManager: NotificationManagerCompat =
        NotificationManagerCompat.from(context)

    /**
     * Optional hook consulted before posting a notification. Return `true` when the foreground UI
     * already covers this alert (in Inbox or via `InAppBanner`) to suppress the system tray alert.
     */
    @Volatile
    var foregroundSuppressionHook: ((NotificationHint) -> Boolean)? = null

    /** Creates all three notification channels idempotently (safe to call on every app/service launch). */
    fun ensureChannels() {
        val localized = AppLocaleController.localized(context)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val alerts = NotificationChannel(
            NotificationChannels.CHANNEL_ALERTS,
            localized.getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = localized.getString(R.string.channel_alerts_desc)
            enableVibration(true)
            setShowBadge(true)
        }
        val silent = NotificationChannel(
            NotificationChannels.CHANNEL_SILENT,
            localized.getString(R.string.channel_silent_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = localized.getString(R.string.channel_silent_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        val connection = NotificationChannel(
            NotificationChannels.CHANNEL_CONNECTION,
            localized.getString(R.string.channel_connection_name),
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = localized.getString(R.string.channel_connection_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        systemManager.createNotificationChannels(listOf(alerts, silent, connection))
    }

    /** Returns whether the app currently holds runtime permission to post notifications. */
    fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return compatManager.areNotificationsEnabled()
    }

    /** The request channel can be blocked independently of the app-wide permission. */
    fun isRequestChannelEnabled(): Boolean =
        systemManager.getNotificationChannel(NotificationChannels.CHANNEL_ALERTS)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Posts (or cancels on `resolved`) a notification for a decrypted push payload. */
    fun notifyPush(
        push: DecryptedPush,
        agentKey: String? = null,
        inboxBadgeCount: Int = 0,
    ): Boolean {
        val rendered = NotificationFormatter.format(push, strings, agentKey)
        if (rendered.cancelsExisting) {
            val rid = push.plain.rid
            if (!rid.isNullOrEmpty()) {
                cancelForRequest(push.macId, rid)
            }
            return false
        }
        if (foregroundSuppressionHook?.invoke(rendered.hint) == true) {
            return false
        }
        return postRendered(rendered, macName = push.plain.mac, inboxBadgeCount = inboxBadgeCount)
    }

    /** Posts (or cancels on `resolved`) a notification from live background MQTT events. */
    fun notifyPlain(
        macId: String,
        plain: PushPlain,
        agentKey: String? = null,
        inboxBadgeCount: Int = 0,
    ): Boolean = notifyPush(DecryptedPush(macId = macId, plain = plain), agentKey, inboxBadgeCount)

    /** Cancels any active notification for a specific `(macId, requestId)` once resolved. */
    fun cancelForRequest(macId: String, requestId: String) {
        val tag = NotificationChannels.notificationTag(macId, requestId)
        val id = NotificationChannels.notificationId(macId, requestId, kind = "ask", ts = 0L)
        compatManager.cancel(tag, id)
        pruneEmptyGroupSummary(macId, excludingTag = tag, excludingId = id)
    }

    /** Only a synced Mac can confirm that a missing request has ended. Local reads apply offline too. */
    internal fun reconcileAlerts(engine: EngineState) {
        if (!engine.pairingsLoaded) return
        val online = engine.macs.associate { NotificationChannels.groupKeyForMac(it.id) to (it.link == MacLink.ONLINE) }
        val unread = engine.inbox.associate {
            NotificationChannels.notificationTag(it.macId, it.requestId) to it.unread
        }
        val groups = systemManager.activeNotifications
            .filter { it.notification.channelId != NotificationChannels.CHANNEL_CONNECTION }
            .groupBy { it.notification.group }
        for ((group, entries) in groups) {
            if (!NotificationChannels.isMacGroup(group)) continue
            val synced = online[group]
            val (summaries, children) = entries.partition {
                it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
            }
            var retained = false
            for (child in children) {
                val keep = when {
                    synced == null -> false
                    !NotificationChannels.isRequestTag(child.tag) -> true
                    else -> unread[child.tag] ?: !synced
                }
                if (keep) retained = true else compatManager.cancel(child.tag, child.id)
            }
            if (!retained) {
                for (summary in summaries) compatManager.cancel(summary.tag, summary.id)
            }
        }
    }

    /** Cancels all active notifications grouped under [macId] (e.g. on unpair). */
    fun cancelForMac(macId: String) {
        val groupKey = NotificationChannels.groupKeyForMac(macId)
        for (active in systemManager.activeNotifications) {
            if (active.notification.group == groupKey) {
                compatManager.cancel(active.tag, active.id)
            }
        }
        compatManager.cancel(NotificationChannels.groupSummaryId(macId))
    }

    /** Cancels all alert and silent notifications while leaving the ongoing service notification intact. */
    fun cancelAllAlerts() {
        for (active in systemManager.activeNotifications) {
            if (active.notification.channelId != NotificationChannels.CHANNEL_CONNECTION) {
                compatManager.cancel(active.tag, active.id)
            }
        }
    }

    /** Builds a launch/singleTop PendingIntent carrying [hint] back to [MainActivity]. */
    fun buildPendingIntent(hint: NotificationHint, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        hint.writeToIntent(intent)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun postRendered(
        rendered: RenderedNotification,
        macName: String,
        inboxBadgeCount: Int,
    ): Boolean {
        if (!canPostNotifications()) return false
        ensureChannels()

        val pendingIntent = buildPendingIntent(rendered.hint, rendered.notificationId)
        val builder = NotificationCompat.Builder(context, rendered.channelId)
            .setSmallIcon(R.drawable.ic_stat_askhuman)
            .setContentTitle(rendered.title)
            .setContentText(rendered.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(rendered.body))
            .setGroup(rendered.groupKey)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(
                if (rendered.silent) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH,
            )

        if (rendered.subtitle.isNotEmpty()) {
            builder.setSubText(rendered.subtitle)
        }
        if (rendered.silent) {
            builder.setSilent(true)
        }
        if (inboxBadgeCount > 0) {
            builder.setNumber(inboxBadgeCount)
        }

        val summary = NotificationCompat.Builder(context, rendered.channelId)
            .setSmallIcon(R.drawable.ic_stat_askhuman)
            .setContentTitle(macName.ifEmpty { context.getString(R.string.app_name) })
            .setSubText(macName.takeIf { it.isNotEmpty() })
            .setGroup(rendered.groupKey)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setSilent(true)
            .build()

        return try {
            compatManager.notify(rendered.tag, rendered.notificationId, builder.build())
            compatManager.notify(NotificationChannels.groupSummaryId(rendered.hint.macId), summary)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun pruneEmptyGroupSummary(macId: String, excludingTag: String? = null, excludingId: Int? = null) {
        val groupKey = NotificationChannels.groupKeyForMac(macId)
        val summaryId = NotificationChannels.groupSummaryId(macId)
        val remainingChildren = systemManager.activeNotifications.count { active ->
            active.notification.group == groupKey &&
                active.id != summaryId &&
                !(active.tag == excludingTag && active.id == excludingId)
        }
        if (remainingChildren == 0) {
            compatManager.cancel(summaryId)
        }
    }
}
