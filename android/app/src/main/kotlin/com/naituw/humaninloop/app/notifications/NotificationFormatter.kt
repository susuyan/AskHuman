package com.naituw.humaninloop.app.notifications

import android.content.Context
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.protocol.PushPlain
import com.naituw.humaninloop.store.DecryptedPush

/**
 * Canonical Android NotificationChannel ids and pure routing rules for AskHuman notifications.
 */
object NotificationChannels {
    /** High-importance channel (sound, vibration, badge) for asks, confirmations, and follow alerts. */
    const val CHANNEL_ALERTS = "askhuman_alerts"

    /** Low-importance silent channel for non-blocking notes and resolved request updates. */
    const val CHANNEL_SILENT = "askhuman_silent"

    /** Minimum-importance ongoing channel for the persistent background MQTT Foreground Service. */
    const val CHANNEL_CONNECTION = "askhuman_connection"

    fun isSilent(kind: DecryptedPush.Kind): Boolean =
        kind == DecryptedPush.Kind.Note || kind == DecryptedPush.Kind.Resolved

    fun channelIdFor(kind: DecryptedPush.Kind): String =
        if (isSilent(kind)) CHANNEL_SILENT else CHANNEL_ALERTS

    fun channelIdForWireKind(wireKind: String): String =
        channelIdFor(DecryptedPush.Kind.fromWire(wireKind))

    private const val MAC_GROUP_PREFIX = "mac_"
    private const val REQUEST_TAG_PREFIX = "req:"

    fun groupKeyForMac(macId: String): String = "$MAC_GROUP_PREFIX$macId"

    internal fun isMacGroup(group: String?): Boolean = group?.startsWith(MAC_GROUP_PREFIX) == true

    internal fun isRequestTag(tag: String?): Boolean = tag?.startsWith(REQUEST_TAG_PREFIX) == true

    fun notificationTag(macId: String, requestId: String?): String =
        if (requestId.isNullOrEmpty()) "mac:$macId:general" else "$REQUEST_TAG_PREFIX$macId:$requestId"

    fun groupSummaryId(macId: String): Int = ("group:$macId").hashCode() and 0x7FFF_FFFF

    fun notificationId(macId: String, requestId: String?, kind: String, ts: Long): Int {
        val key = if (!requestId.isNullOrEmpty()) {
            "req:$macId:$requestId"
        } else {
            "evt:$macId:$kind:$ts"
        }
        // Keep away from the reserved Foreground Service id (1).
        val raw = key.hashCode() and 0x7FFF_FFFF
        return if (raw <= 10) raw + 100 else raw
    }
}

/** String lookup abstraction so [NotificationFormatter] is 100% pure-JVM testable. */
interface NotificationStrings {
    fun note(): String
    fun noteWithText(text: String): String
    fun confirm(): String
    fun confirmWithText(text: String): String
    fun finished(): String
    fun finishedWithText(text: String): String
    fun waiting(): String
    fun waitingWithText(text: String): String
    fun failed(): String
    fun failedWithText(text: String): String
    fun incomplete(): String
    fun incompleteWithReason(reason: String): String
    fun incompleteReasonMaxTurns(): String
    fun incompleteReasonNoProgress(): String
    fun answered(): String
    fun answeredOn(channel: String): String
    fun answeredElsewhere(): String
    fun cancelled(): String
    fun expired(): String
    fun handledElsewhere(): String
}

/** English defaults mirroring `ios/AskHumanNotification/Resources/Localizable.xcstrings`. */
object EnglishNotificationStrings : NotificationStrings {
    override fun note() = "Note"
    override fun noteWithText(text: String) = "Note: $text"
    override fun confirm() = "Needs your confirmation"
    override fun confirmWithText(text: String) = "Needs your confirmation: $text"
    override fun finished() = "Finished"
    override fun finishedWithText(text: String) = "Finished: $text"
    override fun waiting() = "Waiting for you"
    override fun waitingWithText(text: String) = "Waiting for you: $text"
    override fun failed() = "Failed"
    override fun failedWithText(text: String) = "Failed: $text"
    override fun incomplete() = "Task incomplete"
    override fun incompleteWithReason(reason: String) = "Task incomplete: $reason"
    override fun incompleteReasonMaxTurns() = "The Agent reached its run limit."
    override fun incompleteReasonNoProgress() = "The Agent stopped because it was not making progress."
    override fun answered() = "Answered"
    override fun answeredOn(channel: String) = "Answered on $channel"
    override fun answeredElsewhere() = "Answered elsewhere"
    override fun cancelled() = "Cancelled"
    override fun expired() = "Expired"
    override fun handledElsewhere() = "Handled elsewhere"
}

/** Android resource-backed strings using the SSOT localized `:core-design` string table. */
class AndroidNotificationStrings(
    private val base: Context,
) : NotificationStrings {
    private val context get() = com.naituw.humaninloop.app.locale.AppLocaleController.localized(base)

    override fun note() = context.getString(DesignR.string.notif_note)
    override fun noteWithText(text: String) = context.getString(DesignR.string.notif_note_arg, text)
    override fun confirm() = context.getString(DesignR.string.notif_needs_your_confirmation)
    override fun confirmWithText(text: String) = context.getString(DesignR.string.notif_needs_your_confirmation_arg, text)
    override fun finished() = context.getString(DesignR.string.notif_finished)
    override fun finishedWithText(text: String) = context.getString(DesignR.string.notif_finished_arg, text)
    override fun waiting() = context.getString(DesignR.string.notif_waiting_for_you)
    override fun waitingWithText(text: String) = context.getString(DesignR.string.notif_waiting_for_you_arg, text)
    override fun failed() = context.getString(DesignR.string.notif_failed)
    override fun failedWithText(text: String) = context.getString(DesignR.string.notif_failed_arg, text)
    override fun incomplete() = context.getString(DesignR.string.task_incomplete)
    override fun incompleteWithReason(reason: String) = context.getString(DesignR.string.task_incomplete_arg, reason)
    override fun incompleteReasonMaxTurns() = context.getString(DesignR.string.the_agent_reached_its_run_limit)
    override fun incompleteReasonNoProgress() =
        context.getString(DesignR.string.the_agent_stopped_because_it_was_not_making_progress)

    override fun answered() = context.getString(DesignR.string.notif_answered)
    override fun answeredOn(channel: String) = context.getString(DesignR.string.notif_answered_on_arg, channel)
    override fun answeredElsewhere() = context.getString(DesignR.string.notif_answered_elsewhere)
    override fun cancelled() = context.getString(DesignR.string.notif_cancelled)
    override fun expired() = context.getString(DesignR.string.notif_expired)
    override fun handledElsewhere() = context.getString(DesignR.string.notif_handled_elsewhere)
}

/** Fully formatted notification payload ready for Android `NotificationCompat.Builder`. */
data class RenderedNotification(
    val channelId: String,
    val groupKey: String,
    val tag: String,
    val notificationId: Int,
    val title: String,
    val subtitle: String,
    val body: String,
    val silent: Boolean,
    val cancelsExisting: Boolean,
    val hint: NotificationHint,
)

/**
 * Formats decrypted push / live-MQTT alert payloads with 100% parity to
 * `ios/AskHumanNotification/NotificationText.swift` and `PushPlain.headerLines`.
 */
object NotificationFormatter {
    fun format(
        push: DecryptedPush,
        strings: NotificationStrings,
        agentKey: String? = null,
    ): RenderedNotification {
        val plain = push.plain
        val lines = plain.headerLines
        val bodyText = formatBody(push.kind, plain.text, strings)
        val silent = NotificationChannels.isSilent(push.kind)
        val isResolved = push.kind == DecryptedPush.Kind.Resolved
        val hint = NotificationHint(
            macId = push.macId,
            requestId = plain.rid,
            kind = plain.k,
            agentKey = agentKey,
            title = if (isResolved) null else lines.title,
            subtitle = if (isResolved) null else lines.subtitle.takeIf { it.isNotEmpty() },
            body = if (isResolved) null else bodyText.takeIf { it.isNotEmpty() },
        )
        return RenderedNotification(
            channelId = NotificationChannels.channelIdFor(push.kind),
            groupKey = NotificationChannels.groupKeyForMac(push.macId),
            tag = NotificationChannels.notificationTag(push.macId, plain.rid),
            notificationId = NotificationChannels.notificationId(push.macId, plain.rid, plain.k, plain.ts),
            title = lines.title,
            subtitle = lines.subtitle,
            body = bodyText,
            silent = silent,
            cancelsExisting = isResolved,
            hint = hint,
        )
    }

    fun formatPlain(
        macId: String,
        plain: PushPlain,
        strings: NotificationStrings,
        agentKey: String? = null,
    ): RenderedNotification = format(DecryptedPush(macId = macId, plain = plain), strings, agentKey)

    fun formatBody(kind: DecryptedPush.Kind, rawText: String, strings: NotificationStrings): String {
        val text = rawText.trim()
        return when (kind) {
            DecryptedPush.Kind.Ask, is DecryptedPush.Kind.Other -> text
            DecryptedPush.Kind.Note ->
                if (text.isEmpty()) strings.note() else strings.noteWithText(text)
            DecryptedPush.Kind.Confirm ->
                if (text.isEmpty()) strings.confirm() else strings.confirmWithText(text)
            DecryptedPush.Kind.FollowDone ->
                if (text.isEmpty()) strings.finished() else strings.finishedWithText(text)
            DecryptedPush.Kind.FollowWaiting ->
                if (text.isEmpty()) strings.waiting() else strings.waitingWithText(text)
            DecryptedPush.Kind.FollowFailed ->
                if (text.isEmpty()) strings.failed() else strings.failedWithText(text)
            DecryptedPush.Kind.FollowIncomplete -> {
                val reason = when (text) {
                    "max_turns" -> strings.incompleteReasonMaxTurns()
                    "no_progress" -> strings.incompleteReasonNoProgress()
                    else -> text
                }
                if (reason.isEmpty()) strings.incomplete() else strings.incompleteWithReason(reason)
            }
            DecryptedPush.Kind.Resolved -> formatResolution(text, strings)
        }
    }

    /** Parses `"how"` or `"how: by"` (`answered`, `answeredElsewhere: Feishu`, `cancelled`, `expired`). */
    private fun formatResolution(text: String, strings: NotificationStrings): String {
        val colon = text.indexOf(':')
        val how = (if (colon < 0) text else text.substring(0, colon)).trim()
        val by = if (colon < 0) null else text.substring(colon + 1).trim().takeIf { it.isNotEmpty() }
        return when (how) {
            "answered" -> strings.answered()
            "answeredElsewhere" -> if (by != null) strings.answeredOn(by) else strings.answeredElsewhere()
            "cancelled" -> strings.cancelled()
            "expired" -> strings.expired()
            else -> strings.handledElsewhere()
        }
    }
}
