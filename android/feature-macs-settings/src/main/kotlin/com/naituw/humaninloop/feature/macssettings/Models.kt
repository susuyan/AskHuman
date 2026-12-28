package com.naituw.humaninloop.feature.macssettings

import androidx.compose.runtime.Immutable
import com.naituw.humaninloop.android.update.AppUpdateState
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.Wire
import com.naituw.humaninloop.store.TrafficLedger
import com.naituw.humaninloop.store.TrafficReminderStep
import java.util.Locale

/** Supported app appearance themes. */
enum class ThemeMode(val prefValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark"),
    ;

    companion object {
        fun fromPreference(value: String?): ThemeMode =
            entries.firstOrNull { it.prefValue.equals(value?.trim(), ignoreCase = true) } ?: SYSTEM
    }
}

/** Supported per-app language preferences matching `:app` `AppLocaleOption`. */
enum class AppLanguageOption(val prefValue: String) {
    SYSTEM("system"),
    ENGLISH("en"),
    SIMPLIFIED_CHINESE("zh-CN"),
    ;

    companion object {
        fun fromPreference(value: String?): AppLanguageOption {
            val normalized = value?.trim()?.lowercase(Locale.ROOT) ?: return SYSTEM
            return when {
                normalized == "en" || normalized.startsWith("en-") -> ENGLISH
                normalized == "zh" || normalized.startsWith("zh-") -> SIMPLIFIED_CHINESE
                else -> SYSTEM
            }
        }
    }
}

/** Android runtime notification permission state surfaced in Settings. */
enum class NotificationPermissionState {
    GRANTED,
    NOT_DETERMINED,
    RETRY,
    DENIED,
}

/**
 * Optional protocol/sync metadata for a paired Mac displayed on [MacDetailScreen] alongside
 * [MacState] fields.
 */
@Immutable
data class MacProtocolDetails(
    val transport: String? = null,
    val lastEpoch: String? = null,
    val lastRev: Long? = null,
    val lastMarksRev: Long? = null,
    val protocolVersion: Int = Wire.PROTO,
)

/**
 * Canonical section order rendered on the unified [MacsScreen] tab, matching iOS `MacsScreen.swift`
 * (Paired Macs, Notifications, Appearance, General, Quick Replies, Device Identity, Developer,
 * compact Data Usage, and About) with zero duplicate Settings push screen.
 */
enum class MacsTabSection(val key: String) {
    PAIRED_MACS("paired-macs"),
    BACKGROUND_NOTIFICATIONS("background-notifications"),
    APPEARANCE("appearance"),
    GENERAL("general"),
    QUICK_REPLIES("quick-replies"),
    DEVICE_IDENTITY("device-identity"),
    DEVELOPER("developer"),
    DATA_USAGE("data-usage"),
    ABOUT("about"),
}

/**
 * Immutable preference and host state bundle consumed by [MacsScreen] and [TrafficDetailScreen].
 */
@Immutable
data class MacsSettingsState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguageOption = AppLanguageOption.SYSTEM,
    val autoAdvance: Boolean = true,
    val backgroundServiceEnabled: Boolean = true,
    val unifiedPushEnabled: Boolean = false,
    val unifiedPushAvailable: Boolean = false,
    val keepaliveState: KeepaliveState = KeepaliveState.PAUSED,
    val requestsEnabled: Boolean = true,
    val alertImportance: Int? = null,
    val notificationPermission: NotificationPermissionState = NotificationPermissionState.GRANTED,
    val deviceName: String = "Android",
    val deviceIconOverride: DeviceIcon? = null,
    val detectedDeviceIcon: DeviceIcon = DeviceIcon.ANDROID,
    val phoneId: String = "",
    val quickReplies: List<String> = emptyList(),
    val trafficReminderStep: TrafficReminderStep = TrafficReminderStep.STANDARD,
    val trafficLedger: TrafficLedger? = null,
    val demoModeEnabled: Boolean = false,
    val developerModeEnabled: Boolean = false,
    val appVersion: String = "1.0.0",
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
    val autoCheckUpdates: Boolean = true,
    val protocolDetailsByMacId: Map<String, MacProtocolDetails> = emptyMap(),
) {
    companion object {
        // Match the UTF-16 limit in PhoneEngine.setDeviceName.
        const val DEVICE_NAME_LIMIT = 60
    }
}

/**
 * Cross-feature and app-shell callbacks keeping `:feature-macs-settings` decoupled from `:app`.
 */
@Immutable
data class MacsSettingsCallbacks(
    val onPairNewMac: () -> Unit = {},
    val onThemeChanged: (ThemeMode) -> Unit = {},
    val onLanguageChanged: (AppLanguageOption) -> Unit = {},
    val onAutoAdvanceChanged: (Boolean) -> Unit = {},
    val onToggleBackgroundService: (Boolean) -> Unit = {},
    val onToggleUnifiedPush: (Boolean) -> Unit = {},
    val onRequestNotificationPermission: () -> Unit = {},
    val onOpenNotificationSettings: () -> Unit = {},
    val onOpenAlertChannel: () -> Unit = {},
    val onQuickRepliesChanged: (List<String>) -> Unit = {},
    val onDeviceNameChanged: (String) -> Unit = {},
    val onDeviceIconChanged: (DeviceIcon?) -> Unit = {},
    val onTrafficReminderStepChanged: (TrafficReminderStep) -> Unit = {},
    val onToggleDemoMode: (Boolean) -> Unit = {},
    val onDeveloperModeChanged: (Boolean) -> Unit = {},
    val onCopyDiagnostics: (String) -> Unit = {},
    val onShareDiagnostics: (String) -> Unit = {},
    val onOpenLink: (String) -> Unit = {},
    val onCheckForUpdates: () -> Unit = {},
    val onDownloadUpdate: () -> Unit = {},
    val onCancelUpdateDownload: () -> Unit = {},
    val onInstallUpdate: () -> Unit = {},
    val onOpenUnknownSourcesSettings: () -> Unit = {},
    val onSkipUpdateVersion: (Long) -> Unit = {},
    val onAutoCheckUpdatesChanged: (Boolean) -> Unit = {},
    val onForgotAll: () -> Unit = {},
    val onOpenInbox: (macId: String, requestId: String?) -> Unit = { _, _ -> },
)

/** Derived high-level status pill classification for a paired Mac row or detail header. */
enum class MacStatusPillKind {
    CONNECTED,
    CONNECTING,
    UPDATING,
    UPDATE_PENDING,
    SLOT_TAKEN,
    OFFLINE,
    BROKER_REFUSED,
    BROKER_UNREACHABLE,
}

/** Computes the primary live connection pill for [mac] given the current [phase]. */
fun resolveMacStatusPill(mac: MacState, phase: ConnectionPhase): MacStatusPillKind {
    if (phase is ConnectionPhase.Refused) return MacStatusPillKind.BROKER_REFUSED
    if (mac.isUpdating) return MacStatusPillKind.UPDATING
    if (mac.update == "pending") return MacStatusPillKind.UPDATE_PENDING
    return when (mac.link) {
        MacLink.ONLINE -> {
            val slot = mac.slot
            if (slot != null && slot.autoActivation && !slot.active) {
                MacStatusPillKind.SLOT_TAKEN
            } else {
                MacStatusPillKind.CONNECTED
            }
        }
        MacLink.CONNECTING -> MacStatusPillKind.CONNECTING
        MacLink.MAC_OFFLINE -> MacStatusPillKind.OFFLINE
        MacLink.BROKER_DOWN -> MacStatusPillKind.BROKER_UNREACHABLE
    }
}

/** Resolves the active transport label (`TLS`, `WSS`, `TCP`) from [phase] when available. */
fun resolveTransportLabel(phase: ConnectionPhase, fallback: String? = null): String? {
    val raw = when (phase) {
        is ConnectionPhase.Connected -> phase.via
        is ConnectionPhase.Connecting -> phase.via
        else -> fallback
    }?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return raw.uppercase(Locale.ROOT)
}

enum class KeepaliveState {
    PAUSED,
    STARTING,
    ACTIVE,
    RESTRICTED,
    NOT_PERMITTED,
}

/** Delivery mode surfaced in [MacDetailScreen] for Android's zero-FCM MQTT connection. */
enum class AndroidDeliveryMode {
    LIVE_MQTT_KEEPALIVE,
    BACKGROUND_PAUSED,
    FOREGROUND_ONLY,
}

internal val AndroidDeliveryMode.labelRes: Int
    get() = when (this) {
        AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE -> R.string.ms_keepalive_status_active
        AndroidDeliveryMode.BACKGROUND_PAUSED -> R.string.ms_keepalive_status_paused
        AndroidDeliveryMode.FOREGROUND_ONLY -> R.string.ms_keepalive_status_off
    }

/** Resolves the accurate Android notification delivery mode for a paired Mac detail card. */
fun resolveAndroidDeliveryMode(
    serviceActive: Boolean,
    backgroundServiceEnabled: Boolean = serviceActive,
): AndroidDeliveryMode =
    when {
        serviceActive -> AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE
        backgroundServiceEnabled -> AndroidDeliveryMode.BACKGROUND_PAUSED
        else -> AndroidDeliveryMode.FOREGROUND_ONLY
    }

/** Accurate Android background keepalive status surfaced in Settings -> Notifications. */
enum class BackgroundKeepaliveStatus {
    ACTIVE,
    PAUSED,
    PAIR_MAC_TO_ENABLE,
}

/** Resolves the Settings notification keepalive status without relying on iOS APNs push tokens. */
fun resolveBackgroundKeepaliveStatus(
    serviceActive: Boolean,
    backgroundServiceEnabled: Boolean,
    hasPairedMacs: Boolean,
): BackgroundKeepaliveStatus = when {
    serviceActive -> BackgroundKeepaliveStatus.ACTIVE
    !backgroundServiceEnabled -> BackgroundKeepaliveStatus.PAUSED
    !hasPairedMacs -> BackgroundKeepaliveStatus.PAIR_MAC_TO_ENABLE
    else -> BackgroundKeepaliveStatus.PAUSED
}

/** Validation failure for a quick-reply template edit or insertion. */
sealed class QuickReplyValidationError {
    data object Empty : QuickReplyValidationError()
    data class TooLong(val count: Int, val max: Int = Wire.QUICK_REPLY_MAX_CHARS) : QuickReplyValidationError()
    data class LimitReached(val max: Int = Wire.QUICK_REPLIES_MAX) : QuickReplyValidationError()
    data object Duplicate : QuickReplyValidationError()
}

/** Result of validating a quick-reply template candidate. */
sealed class QuickReplyValidationResult {
    data class Valid(val cleaned: String) : QuickReplyValidationResult()
    data class Invalid(val error: QuickReplyValidationError) : QuickReplyValidationResult()
}

/**
 * Pure validator and list mutator for quick reply templates enforcing [Wire.QUICK_REPLIES_MAX] (10)
 * and [Wire.QUICK_REPLY_MAX_CHARS] (200).
 */
object QuickReplyValidator {
    const val MAX_TEMPLATES: Int = Wire.QUICK_REPLIES_MAX
    const val MAX_CHARS: Int = Wire.QUICK_REPLY_MAX_CHARS

    /** Counts user-entered Unicode code points after trimming leading/trailing whitespace. */
    fun characterCount(raw: String): Int {
        val trimmed = raw.trim()
        return trimmed.codePointCount(0, trimmed.length)
    }

    /**
     * Validates [raw] for adding a new template (when [editingIndex] is `null`) or updating the
     * template at [editingIndex] within [existing].
     */
    fun validate(
        raw: String,
        existing: List<String>,
        editingIndex: Int? = null,
    ): QuickReplyValidationResult {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) {
            return QuickReplyValidationResult.Invalid(QuickReplyValidationError.Empty)
        }
        val count = cleaned.codePointCount(0, cleaned.length)
        if (count > MAX_CHARS) {
            return QuickReplyValidationResult.Invalid(
                QuickReplyValidationError.TooLong(count = count, max = MAX_CHARS),
            )
        }
        if (editingIndex == null && existing.size >= MAX_TEMPLATES) {
            return QuickReplyValidationResult.Invalid(
                QuickReplyValidationError.LimitReached(max = MAX_TEMPLATES),
            )
        }
        val hasDuplicate = existing.withIndex().any { (index, item) ->
            index != editingIndex && item.trim() == cleaned
        }
        if (hasDuplicate) {
            return QuickReplyValidationResult.Invalid(QuickReplyValidationError.Duplicate)
        }
        return QuickReplyValidationResult.Valid(cleaned)
    }

    /** Returns updated list with [raw] added if valid, else `null`. */
    fun add(existing: List<String>, raw: String): List<String>? {
        val result = validate(raw, existing, editingIndex = null)
        return (result as? QuickReplyValidationResult.Valid)?.let { existing + it.cleaned }
    }

    /** Returns updated list with [index] replaced by [raw] if valid, else `null`. */
    fun update(existing: List<String>, index: Int, raw: String): List<String>? {
        if (index !in existing.indices) return null
        val result = validate(raw, existing, editingIndex = index)
        val valid = result as? QuickReplyValidationResult.Valid ?: return null
        return existing.toMutableList().apply { set(index, valid.cleaned) }
    }

    /** Removes the template at [index], returning the unchanged list if out of bounds. */
    fun remove(existing: List<String>, index: Int): List<String> {
        if (index !in existing.indices) return existing
        return existing.toMutableList().apply { removeAt(index) }
    }

    /** Restore into the current list so undo cannot overwrite edits made after deletion. */
    fun restore(existing: List<String>, index: Int, text: String): List<String>? {
        val valid = validate(text, existing) as? QuickReplyValidationResult.Valid ?: return null
        return existing.toMutableList().apply { add(index.coerceIn(0, size), valid.cleaned) }
    }

    /** Moves template from [fromIndex] to [toIndex] cleanly. */
    fun move(existing: List<String>, fromIndex: Int, toIndex: Int): List<String> {
        if (fromIndex !in existing.indices || toIndex !in existing.indices || fromIndex == toIndex) {
            return existing
        }
        val list = existing.toMutableList()
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        return list
    }

    /** Sanitizes an externally loaded list so it always obeys max-items and max-chars invariants. */
    fun sanitize(items: List<String>): List<String> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<String>(minOf(items.size, MAX_TEMPLATES))
        for (raw in items) {
            if (out.size >= MAX_TEMPLATES) break
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) continue
            if (cleaned.codePointCount(0, cleaned.length) > MAX_CHARS) continue
            if (seen.add(cleaned)) out.add(cleaned)
        }
        return out
    }
}

/**
 * Pure binary-unit byte formatter (`B`, `KB`, `MB`, `GB`, `TB`) aligned with
 * `TrafficReminder.GIGABYTE` (`1024^3`) for deterministic display across Android and JVM unit tests.
 */
object TrafficByteFormatter {
    const val KB: Long = 1_024L
    const val MB: Long = KB * 1_024L
    const val GB: Long = MB * 1_024L
    const val TB: Long = GB * 1_024L

    /** Formats [bytes] into human-readable `B` / `KB` / `MB` / `GB` / `TB` strings. */
    fun format(bytes: Long, locale: Locale = Locale.US): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < KB -> "$safe B"
            safe < MB -> formatUnit(safe.toDouble() / KB.toDouble(), "KB", locale)
            safe < GB -> formatUnit(safe.toDouble() / MB.toDouble(), "MB", locale)
            safe < TB -> formatUnit(safe.toDouble() / GB.toDouble(), "GB", locale)
            else -> formatUnit(safe.toDouble() / TB.toDouble(), "TB", locale)
        }
    }

    private fun formatUnit(value: Double, unit: String, locale: Locale): String {
        val pattern = when {
            value >= 100.0 -> "%.0f %s"
            value >= 10.0 -> "%.1f %s"
            else -> "%.2f %s"
        }
        return String.format(locale, pattern, value, unit)
    }
}

/** The mobile guide includes Android setup and the direct MQTT privacy model. */
object AskHumanLinks {
    private const val GUIDE = "https://github.com/Naituw/AskHuman/blob/main/docs/wiki/ios-setup"

    fun setupGuideUrl(usesChinese: Boolean): String = if (usesChinese) "$GUIDE.md" else "$GUIDE.en.md"

    fun privacyPolicyUrl(usesChinese: Boolean): String =
        setupGuideUrl(usesChinese) + if (usesChinese) "#%E5%AE%83%E6%80%8E%E4%B9%88%E5%B7%A5%E4%BD%9C%E4%BB%A5%E5%8F%8A%E8%B0%81%E8%83%BD%E7%9C%8B%E5%88%B0%E4%BB%80%E4%B9%88" else "#how-it-works-and-who-can-see-what"
}
