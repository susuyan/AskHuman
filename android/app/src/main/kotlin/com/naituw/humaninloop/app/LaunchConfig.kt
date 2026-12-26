package com.naituw.humaninloop.app

import android.content.Intent
import com.naituw.humaninloop.app.locale.AppLocaleOption
import com.naituw.humaninloop.app.notifications.NotificationHint
import com.naituw.humaninloop.app.service.ConnectionServiceStatus
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.feature.macssettings.AppLanguageOption
import com.naituw.humaninloop.feature.macssettings.ThemeMode
import com.naituw.humaninloop.markdown.PreviewLine
import com.naituw.humaninloop.mock.MockScenario
import com.naituw.humaninloop.protocol.FollowEvent
import com.naituw.humaninloop.protocol.PushPlain
import java.util.Locale

/** Top-level navigation tabs matching iOS `AppTabs.swift`. */
enum class AppTab(val routeKey: String) {
    INBOX("inbox"),
    AGENTS("agents"),
    TODOS("todos"),
    HISTORY("history"),
    MACS("macs"),
    ;

    companion object {
        fun fromKey(raw: String?): AppTab? {
            val cleaned = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.routeKey == cleaned || it.name.equals(cleaned, ignoreCase = true) }
        }
    }
}

/**
 * Optional launch overrides supplied via `adb shell am start` extras for Compose UI tests,
 * Demo Mode shortcuts, and automated emulator screenshot QA:
 * - `--es scenario demo|empty|caught_up|offline|quota|markdown|session_page|confirm|notes_only|agents_collab|away_on|todos_collab|session_history|marks|syncing|slot_takeover|outdated`
 * - `--es tab inbox|agents|todos|history|macs`
 * - `--es theme light|dark|system`
 * - `--es lang en|zh-CN|system`
 * - `--ez dev_overlay true|false`
 */
data class LaunchOverrides(
    val scenario: MockScenario? = null,
    val tab: AppTab? = null,
    val theme: ThemeMode? = null,
    val language: AppLocaleOption? = null,
    val developerOverlay: Boolean? = null,
) {
    val hasAny: Boolean
        get() = scenario != null || tab != null || theme != null || language != null || developerOverlay != null

    companion object {
        const val EXTRA_SCENARIO = "scenario"
        const val EXTRA_TAB = "tab"
        const val EXTRA_THEME = "theme"
        const val EXTRA_LANG = "lang"
        const val EXTRA_DEV_OVERLAY = "dev_overlay"

        fun parseScenario(raw: String?): MockScenario? {
            val normalized = raw?.trim()
                ?.replace('-', '_')
                ?.uppercase(Locale.ROOT)
                ?.takeIf { it.isNotEmpty() }
                ?: return null
            return MockScenario.entries.firstOrNull { it.name == normalized }
        }

        fun parseTheme(raw: String?): ThemeMode? {
            val cleaned = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            return ThemeMode.entries.firstOrNull { it.prefValue.equals(cleaned, ignoreCase = true) }
        }

        fun parseLanguage(raw: String?): AppLocaleOption? {
            val cleaned = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
            return when {
                cleaned == "system" -> AppLocaleOption.SYSTEM
                cleaned == "en" || cleaned.startsWith("en-") -> AppLocaleOption.ENGLISH
                cleaned == "zh" || cleaned.startsWith("zh-") -> AppLocaleOption.SIMPLIFIED_CHINESE
                else -> null
            }
        }

        fun fromExtras(
            scenario: String? = null,
            tab: String? = null,
            theme: String? = null,
            lang: String? = null,
            devOverlay: Boolean? = null,
        ): LaunchOverrides = LaunchOverrides(
            scenario = parseScenario(scenario),
            tab = AppTab.fromKey(tab),
            theme = parseTheme(theme),
            language = parseLanguage(lang),
            developerOverlay = devOverlay,
        )

        fun fromIntent(intent: Intent?): LaunchOverrides {
            if (intent == null) return LaunchOverrides()
            val devOverlay = if (intent.hasExtra(EXTRA_DEV_OVERLAY)) {
                intent.getBooleanExtra(EXTRA_DEV_OVERLAY, false)
            } else {
                null
            }
            return fromExtras(
                scenario = intent.getStringExtra(EXTRA_SCENARIO),
                tab = intent.getStringExtra(EXTRA_TAB),
                theme = intent.getStringExtra(EXTRA_THEME),
                lang = intent.getStringExtra(EXTRA_LANG),
                devOverlay = devOverlay,
            )
        }
    }
}

/** Leave the mock session before asking the shell to present the live scanner. */
internal fun openLivePairing(mode: BackendMode, exitDemo: () -> Unit, open: () -> Unit) {
    if (mode.isDemo) exitDemo()
    open()
}

/** Converts `:feature-macs-settings`'s [AppLanguageOption] to `:app`'s [AppLocaleOption]. */
fun AppLanguageOption.toAppLocaleOption(): AppLocaleOption = when (this) {
    AppLanguageOption.SYSTEM -> AppLocaleOption.SYSTEM
    AppLanguageOption.ENGLISH -> AppLocaleOption.ENGLISH
    AppLanguageOption.SIMPLIFIED_CHINESE -> AppLocaleOption.SIMPLIFIED_CHINESE
}

/** Converts `:app`'s [AppLocaleOption] to `:feature-macs-settings`'s [AppLanguageOption]. */
fun AppLocaleOption.toFeatureLanguageOption(): AppLanguageOption = when (this) {
    AppLocaleOption.SYSTEM -> AppLanguageOption.SYSTEM
    AppLocaleOption.ENGLISH -> AppLanguageOption.ENGLISH
    AppLocaleOption.SIMPLIFIED_CHINESE -> AppLanguageOption.SIMPLIFIED_CHINESE
}

/** Projects [EngineState] into [ConnectionServiceStatus] for the ongoing background notification. */
fun buildConnectionServiceStatus(engine: EngineState): ConnectionServiceStatus {
    val total = engine.macs.size
    val connected = engine.macs.count { it.link == MacLink.ONLINE }
    val brokerConnected = engine.phase is ConnectionPhase.Connected
    val connecting = engine.phase is ConnectionPhase.Connecting ||
        (brokerConnected && engine.macs.any { it.link == MacLink.CONNECTING })
    return ConnectionServiceStatus(
        connectedMacs = connected,
        totalMacs = total,
        connecting = connecting,
        brokerConnected = brokerConnected,
        brokerError = engine.phase is ConnectionPhase.Backoff || engine.phase is ConnectionPhase.Refused,
    )
}

/** Builds a [PushPlain] payload from a live [InboxItem] for local Android notification rendering. */
fun buildNotificationPlainForRequest(
    item: InboxItem,
    nowMs: Long = System.currentTimeMillis(),
    glowOnly: Boolean = item.view?.isQuietNote == true,
): PushPlain {
    val kind = when {
        item.view?.confirm != null || item.summary.kind == "confirm" -> "confirm"
        glowOnly -> "note"
        else -> "ask"
    }
    val preview = PreviewLine.make(item.summary.preview, PreviewLine.MAX_CHARS)
    return PushPlain(
        k = kind,
        rid = item.requestId,
        mac = item.macName,
        agent = item.summary.agent.label,
        project = item.summary.project.name,
        session = item.sessionTitle,
        text = preview,
        ts = nowMs,
    )
}

/** Builds a [PushPlain] payload from a live [FollowEvent] for local Android notification rendering. */
fun buildNotificationPlainForFollow(
    macName: String,
    event: FollowEvent,
    agentLabel: String = "",
    nowMs: Long = System.currentTimeMillis(),
): PushPlain {
    val wireKind = when (event.kind) {
        "done", "completed" -> "follow.done"
        "waiting" -> "follow.waiting"
        "failed", "error" -> "follow.failed"
        "incomplete" -> "follow.incomplete"
        else -> "follow.${event.kind}"
    }
    return PushPlain(
        k = wireKind,
        rid = null,
        mac = macName,
        agent = agentLabel.ifEmpty { event.agentKey.substringBefore(':').replaceFirstChar { it.uppercase() } },
        project = event.project,
        session = event.title.takeIf { it.isNotBlank() },
        text = PreviewLine.make(event.preview, PreviewLine.MAX_CHARS),
        ts = nowMs,
    )
}

/**
 * Determines whether a system-tray notification should be suppressed because the foreground UI is
 * already visible and covering the same target (mirroring iOS `UNUserNotificationCenterDelegate`).
 */
fun shouldSuppressForegroundNotification(
    uiForeground: Boolean,
    viewingTab: AppTab,
    viewingRequestCompositeId: String?,
    viewingAgentCompositeId: String?,
    hint: NotificationHint,
): Boolean {
    if (!uiForeground) return false
    val reqId = hint.requestId
    if (!reqId.isNullOrEmpty()) {
        return viewingTab == AppTab.INBOX && viewingRequestCompositeId == InboxItem.key(hint.macId, reqId)
    }
    val agentKey = hint.agentKey ?: return false
    return viewingTab == AppTab.AGENTS && viewingAgentCompositeId == AgentItem.key(hint.macId, agentKey)
}
