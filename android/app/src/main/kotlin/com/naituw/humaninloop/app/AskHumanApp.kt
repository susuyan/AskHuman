package com.naituw.humaninloop.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.view.WindowCompat
import com.naituw.humaninloop.design.backPreview
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInbox
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.android.ExternalFileOpener
import com.naituw.humaninloop.app.notifications.DeepLinkTarget
import com.naituw.humaninloop.app.notifications.NotificationChannels
import com.naituw.humaninloop.design.AdaptiveLayoutMode
import com.naituw.humaninloop.design.AdaptiveSplitLayout
import com.naituw.humaninloop.design.ArrivalSceneHost
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FloatingPillTabBar
import com.naituw.humaninloop.design.FloatingPillTabBarDefaults
import com.naituw.humaninloop.design.FloatingPillTabItem
import com.naituw.humaninloop.design.InAppBanner
import com.naituw.humaninloop.design.InAppBannerData
import com.naituw.humaninloop.design.InAppBannerKind
import com.naituw.humaninloop.design.LinkPromptDialog
import com.naituw.humaninloop.design.LinkPromptTarget
import com.naituw.humaninloop.design.LocalFloatingTabBarInset
import com.naituw.humaninloop.design.SentPill
import com.naituw.humaninloop.design.imeAwareNavigationBarsPadding
import com.naituw.humaninloop.design.rememberIsImeVisible
import com.naituw.humaninloop.engine.projectRequestPages
import com.naituw.humaninloop.design.formatTabBadgeCount
import com.naituw.humaninloop.design.linkPromptTargetFor
import com.naituw.humaninloop.app.preview.LocalPreviewDialog
import com.naituw.humaninloop.engine.LocalPreviewTarget
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.InboxFilter
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.feature.agents.AgentCapabilityGating
import com.naituw.humaninloop.feature.agents.AgentDetailScreen
import com.naituw.humaninloop.feature.agents.AgentsScreen
import com.naituw.humaninloop.feature.agents.NewTaskSheet
import com.naituw.humaninloop.feature.agents.SessionMarkEditBlockReason
import com.naituw.humaninloop.feature.agents.SessionMarkEditorSheet
import com.naituw.humaninloop.feature.agents.TaskProgressScreen
import com.naituw.humaninloop.feature.history.HistoryScreen
import com.naituw.humaninloop.feature.history.SessionHistorySheet
import com.naituw.humaninloop.feature.inbox.AwayStartSheet
import com.naituw.humaninloop.feature.inbox.InboxAwayStrip
import com.naituw.humaninloop.feature.inbox.InboxDetailPlaceholder
import com.naituw.humaninloop.feature.inbox.InboxScreen
import com.naituw.humaninloop.feature.inbox.OnboardingScreen
import com.naituw.humaninloop.feature.inbox.PairingSheet
import com.naituw.humaninloop.feature.macssettings.DeveloperOverlayHost
import com.naituw.humaninloop.feature.macssettings.MacsDetailTarget
import com.naituw.humaninloop.feature.macssettings.MacsScreen
import com.naituw.humaninloop.feature.macssettings.MacsSettingsCallbacks
import com.naituw.humaninloop.feature.macssettings.ThemeMode
import com.naituw.humaninloop.feature.request.RequestDetailScreen
import com.naituw.humaninloop.feature.todos.TodoRefPresenterSheet
import com.naituw.humaninloop.feature.todos.TodoRefTarget
import com.naituw.humaninloop.feature.todos.TodosScreen
import com.naituw.humaninloop.markdown.LinkAction
import com.naituw.humaninloop.markdown.LinkPolicy
import com.naituw.humaninloop.mock.MockScenario
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.store.ClosedTrafficReminder
import com.naituw.humaninloop.store.DraftStore
import com.naituw.humaninloop.store.TrafficReminderStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.feature.agents.R as AgentsR

internal val TodoRefTargetSaver = listSaver<TodoRefTarget?, String>(
    save = { target -> listOfNotNull(target?.todoRef, target?.preferredMacId) },
    restore = { TodoRefTarget(todoRef = it.first(), preferredMacId = it.getOrNull(1)) },
)

private data class NewTaskRequest(
    val preferredMacId: String? = null,
    val workspaceId: String? = null,
    val todoId: String? = null,
) : java.io.Serializable

private data class SessionMarkModalTarget(
    val macId: String,
    val agentKey: String,
    val agentKind: String,
    val agentLabel: String,
    val title: String,
    val agentItem: AgentItem? = null,
)

private data class SessionHistoryModalTarget(
    val macId: String,
    val agentKey: String,
    val sessionTitle: String?,
)

/**
 * Root Compose shell wiring all 16 library modules into the 5-tab adaptive navigation shell,
 * persistent floating `AwayStrip`, `SentPill`, `InAppBanner`, `ArrivalSceneHost`,
 * `DeveloperOverlayHost`, and global sheets (`PairingSheet`, `AwayStartSheet`,
 * `SessionMarkEditorSheet`, `TodoRefPresenterSheet`, `NewTaskSheet`, `SessionHistorySheet`,
 * `LinkPromptDialog`).
 */
@Composable
fun AskHumanApp(
    container: AppContainer,
    pendingDeepLinkFlow: StateFlow<DeepLinkTarget?>,
    onConsumeDeepLink: () -> Unit,
    launchOverridesFlow: StateFlow<LaunchOverrides>,
    onRecreateForLocale: () -> Unit,
    onConsumeTab: () -> Unit,
    onClearThemeOverride: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val session by container.activeSession.collectAsState()
    val prefs by container.preferences.collectAsState()
    val autoAdvance by container.autoAdvance.collectAsState()
    val deviceName by container.deviceName.collectAsState()
    val deviceIconOverride by container.deviceIconOverride.collectAsState()
    val quickReplies by container.quickReplies.collectAsState()
    val requestsEnabled by container.requestsEnabled.collectAsState()
    val alertImportance by container.alertImportance.collectAsState()
    val notifPermission by container.notificationPermission.collectAsState()
    val unifiedPushAvailable by container.unifiedPushAvailable.collectAsState()
    val connectionLifecycle by container.connectionLifecycle.collectAsState()
    val appUpdateState by container.appUpdateState.collectAsState()
    val leftoverPairings by container.reinstallLeftoverCount.collectAsState()
    val arrivals by container.arrivals.collectAsState()
    val pendingDeepLink by pendingDeepLinkFlow.collectAsState()
    val overrides by launchOverridesFlow.collectAsState()

    val snapshot by key(session.appStore) { session.appStore.snapshot.collectAsState() }
    val engine = snapshot.engine
    val backend = session.backend

    val effectiveThemeMode = overrides.theme ?: ThemeMode.fromPreference(prefs.themeMode)
    val darkTheme = when (effectiveThemeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // Keep system status/navigation bar icon luminance in sync with the effective in-app theme.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    val onNotificationResult = {
        container.recordPermissionResult(
            Build.VERSION.SDK_INT >= 33 &&
                context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true,
        )
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { onNotificationResult() }

    AskHumanTheme(darkTheme = darkTheme) {
        if (leftoverPairings > 0) {
            RestoredPairingsDialog(leftoverPairings, container)
            return@AskHumanTheme
        }

        var currentTab by rememberSaveable { mutableStateOf(overrides.tab ?: AppTab.INBOX) }
        var selectedRequestId by rememberSaveable(session.mode) { mutableStateOf<String?>(null) }
        var focusMemberId by rememberSaveable(session.mode) { mutableStateOf<String?>(null) }
        var focusEpoch by rememberSaveable { mutableStateOf(0L) }
        var showInboxOverlay by remember(session.mode) { mutableStateOf(false) }
        var selectedAgent by rememberSaveable(session.mode) { mutableStateOf<Pair<String, String>?>(null) }
        var selectedTaskId by rememberSaveable(session.mode) { mutableStateOf<String?>(null) }
        var showAgentsOverlay by remember(session.mode) { mutableStateOf(false) }
        var showTodosOverlay by remember(session.mode) { mutableStateOf(false) }
        var isTodosDetailOpen by rememberSaveable(session.mode) { mutableStateOf(false) }
        var historyRevealTick by remember { mutableIntStateOf(0) }
        var isHistoryDetailOpen by rememberSaveable(session.mode) { mutableStateOf(false) }
        var macsDetailTarget by rememberSaveable(session.mode) { mutableStateOf<MacsDetailTarget?>(null) }
        val tabState = key((session.mode as? BackendMode.Demo)?.scenario?.name) { rememberSaveableStateHolder() }

        // Pairing intent survives the session swap. The scanner is composed only for live sessions.
        var showPairingSheet by rememberSaveable { mutableStateOf(false) }
        val pairMac: () -> Unit = {
            openLivePairing(container.activeSession.value.mode, container::exitDemoMode) {
                showPairingSheet = true
            }
        }
        var showAwaySheet by rememberSaveable(session.mode) { mutableStateOf(false) }
        var newTaskRequest by rememberSaveable(session.mode) { mutableStateOf<NewTaskRequest?>(null) }
        var markModalTarget by remember(session.mode) { mutableStateOf<SessionMarkModalTarget?>(null) }
        var todoRefTarget by rememberSaveable(session.mode, stateSaver = TodoRefTargetSaver) {
            mutableStateOf<TodoRefTarget?>(null)
        }
        var sessionHistoryTarget by remember(session.mode) { mutableStateOf<SessionHistoryModalTarget?>(null) }
        var pendingLinkPrompt by remember(session.mode) { mutableStateOf<LinkPromptTarget?>(null) }
        var pendingLocalPreview by remember(session.mode) { mutableStateOf<LocalPreviewTarget?>(null) }
        var activeBanner by remember(session.mode) { mutableStateOf<BannerEvent?>(null) }

        fun openRequest(id: String?, member: String? = null) {
            showInboxOverlay = false
            selectedRequestId = id
            focusMemberId = member
            if (member != null) focusEpoch++
        }

        LaunchedEffect(overrides.tab) {
            overrides.tab?.let { tab ->
                currentTab = tab
                openRequest(null)
                selectedAgent = null
                selectedTaskId = null
                macsDetailTarget = null
                onConsumeTab()
            }
        }

        // Keep pending intents until the underlying window is available. Never discard an open editor.
        val blocked = showPairingSheet || engine.pairing != null || showAwaySheet ||
            newTaskRequest != null || markModalTarget != null || todoRefTarget != null ||
            sessionHistoryTarget != null || pendingLinkPrompt != null
        val windowFocused = LocalWindowInfo.current.isWindowFocused
        val hint = (pendingDeepLink as? DeepLinkTarget.Notification)?.hint
        val targetMember = hint?.requestId?.let { InboxItem.key(hint.macId, it) }
        val targetRow = remember(targetMember, engine.inbox) {
            targetMember?.let { projectRequestPages(engine.inbox).rowByMemberId[it]?.id }
        }
        val destination = if (hint == null) DestinationState.Open else destinationState(
            demo = session.mode.isDemo,
            loaded = engine.pairingsLoaded,
            link = engine.macs.firstOrNull { it.id == hint.macId }?.link,
            present = targetMember == null || targetRow != null,
        )
        var presentingLink by remember(pendingDeepLink) { mutableStateOf(false) }
        LaunchedEffect(pendingDeepLink, destination, blocked, windowFocused, presentingLink) {
            val target = pendingDeepLink ?: return@LaunchedEffect
            if (blocked || !windowFocused) return@LaunchedEffect
            if (destination != DestinationState.Open) {
                presentingLink = true
                return@LaunchedEffect
            }
            when (target) {
                is DeepLinkTarget.Todo -> {
                    todoRefTarget = TodoRefTarget(todoRef = "askhuman://todo/${target.id}", preferredMacId = null)
                }
                is DeepLinkTarget.Notification -> {
                    val agent = target.hint.agentKey
                    if (targetMember == null && !agent.isNullOrEmpty()) {
                        showAgentsOverlay = false
                        currentTab = AppTab.AGENTS
                        selectedTaskId = null
                        selectedAgent = target.hint.macId to agent
                    } else {
                        currentTab = AppTab.INBOX
                        openRequest(targetRow, targetMember)
                    }
                }
            }
            onConsumeDeepLink()
        }
        if (presentingLink && !blocked && destination != DestinationState.Open) {
            PendingDestinationDialog(destination, container::exitDemoMode, onConsumeDeepLink)
        }

        // Collect transient foreground banners and auto-dismiss after 4.5s.
        LaunchedEffect(session.mode) {
            container.bannerEvents.collect { event ->
                activeBanner = event
            }
        }
        LaunchedEffect(session.mode, activeBanner?.data?.id) {
            if (activeBanner != null) {
                delay(4_500L)
                activeBanner = null
            }
        }

        // Auto-clear SentPill after 2.6s.
        LaunchedEffect(snapshot.sentReceipt?.sentAtMs) {
            if (snapshot.sentReceipt != null) {
                delay(2_600L)
                session.appStore.clearSentReceipt()
            }
        }

        // Shared cross-feature helpers.
        val openTodoRef: (String?, String) -> Unit = { macId, todoId ->
            todoRefTarget = TodoRefTarget(
                todoRef = "askhuman://todo/$todoId",
                preferredMacId = macId,
            )
        }

        val navigateToAgent: (String, String) -> Unit = { macId, agentKey ->
            currentTab = AppTab.AGENTS
            selectedTaskId = null
            selectedAgent = macId to agentKey
            showAgentsOverlay = false
        }

        val navigateToRequest: (String) -> Unit = { compositeId ->
            currentTab = AppTab.INBOX
            val row = projectRequestPages(engine.inbox).rowByMemberId[compositeId]
            openRequest(row?.id ?: compositeId, compositeId)
        }

        fun clearSessionMark(item: InboxItem) {
            val agentKey = item.view?.agentKey ?: return
            scope.launch {
                try {
                    backend.editSessionMark(item.macId, agentKey, null)
                } catch (error: Exception) {
                    val reason = sessionEditFailureRes(error)
                    activeBanner = BannerEvent(
                        data = InAppBannerData(
                            id = "clear-mark-${System.currentTimeMillis()}",
                            kind = InAppBannerKind.Warning,
                            title = context.getString(DesignR.string.the_mark_could_not_be_cleared),
                            subtitle = context.getString(reason),
                        ),
                    )
                }
            }
        }

        val openSessionMarkByKey: (String, String) -> Unit = { macId, agentKey ->
            val agent = engine.agent(macId, agentKey)
            if (agent != null) {
                markModalTarget = SessionMarkModalTarget(
                    macId = agent.macId,
                    agentKey = agent.agentKey,
                    agentKind = agent.view.kind,
                    agentLabel = agent.view.kindLabel,
                    title = agent.view.title,
                    agentItem = agent,
                )
            } else {
                val inboxMatch = engine.inbox.firstOrNull {
                    it.macId == macId && it.view?.agentKey == agentKey
                }
                val kind = inboxMatch?.summary?.agent?.kind ?: agentKey.substringBefore(':')
                val label = inboxMatch?.summary?.agent?.label ?: kind
                markModalTarget = SessionMarkModalTarget(
                    macId = macId,
                    agentKey = agentKey,
                    agentKind = kind,
                    agentLabel = label,
                    title = inboxMatch?.sessionTitle.orEmpty(),
                    agentItem = null,
                )
            }
        }

        val handleLink: (String) -> Unit = { rawUrl ->
            val preview = LocalPreviewTarget.parse(rawUrl)
            if (preview != null) {
                pendingLocalPreview = preview
            } else when (val action = LinkPolicy.action(rawUrl)) {
                is LinkAction.Todo -> openTodoRef(null, action.id)
                LinkAction.System -> {
                    ExternalFileOpener.openExternalUrl(context, rawUrl)
                }
                LinkAction.Browser, LinkAction.App -> {
                    pendingLinkPrompt = linkPromptTargetFor(rawUrl)
                }
                LinkAction.Ignore -> Unit
            }
        }

        val settingsState = remember(
            session,
            prefs,
            autoAdvance,
            deviceName,
            deviceIconOverride,
            quickReplies,
            notifPermission,
            unifiedPushAvailable,
            requestsEnabled,
            alertImportance,
            overrides.theme,
            overrides.developerOverlay,
            connectionLifecycle.service,
            appUpdateState,
            engine.macs,
        ) {
            container.buildMacsSettingsState(
                session = session,
                prefs = prefs,
                autoAdvanceValue = autoAdvance,
                deviceNameValue = deviceName,
                deviceIconValue = deviceIconOverride,
                quickRepliesValue = quickReplies,
                notifPerm = notifPermission,
                unifiedPushAvail = unifiedPushAvailable,
                appUpdateStateValue = appUpdateState,
                themeOverride = overrides.theme,
                devOverlayOverride = overrides.developerOverlay,
            )
        }

        val settingsCallbacks = remember(container, context, onRecreateForLocale, settingsState.language, notifPermission, session.mode) {
            MacsSettingsCallbacks(
                onPairNewMac = pairMac,
                onOpenInbox = { macId, requestId ->
                    currentTab = AppTab.INBOX
                    session.appStore.setFilter(InboxFilter(macId = macId))
                    val member = requestId?.let { InboxItem.key(macId, it) }
                    val row = member?.let { session.appStore.snapshot.value.rowForMember(it) }
                    openRequest(row?.id, member?.takeIf { row != null })
                    showInboxOverlay = row == null
                },
                onThemeChanged = {
                    container.setThemeMode(it)
                    onClearThemeOverride()
                },
                onLanguageChanged = { option ->
                    if (option != settingsState.language) {
                        container.setLanguage(option)
                        onRecreateForLocale()
                    }
                },
                onAutoAdvanceChanged = { container.setAutoAdvance(it) },
                onToggleBackgroundService = { container.setBackgroundServiceEnabled(it) },
                onToggleUnifiedPush = { container.setUnifiedPushEnabled(it) },
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        container.refreshNotificationPermission()
                    }
                },
                onOpenNotificationSettings = { context.openNotificationSettings() },
                onOpenAlertChannel = { context.openNotificationSettings(NotificationChannels.CHANNEL_ALERTS) },
                onQuickRepliesChanged = { container.setQuickReplies(it) },
                onDeviceNameChanged = { container.setDeviceName(it) },
                onDeviceIconChanged = { container.setDeviceIcon(it) },
                onTrafficReminderStepChanged = { container.setTrafficReminderStep(it) },
                onToggleDemoMode = { container.toggleDemoMode(it) },
                onDeveloperModeChanged = { container.setDeveloperMode(it) },
                onCopyDiagnostics = { text ->
                    val copied = ClipboardHelper.copyText(context, text, label = context.getString(R.string.diagnostics_label))
                    // Android 13 and later show a system clipboard confirmation.
                    if (!copied || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        activeBanner = BannerEvent(
                            data = InAppBannerData(
                                id = "diag-${System.currentTimeMillis()}",
                                kind = if (copied) InAppBannerKind.Info else InAppBannerKind.Warning,
                                title = context.getString(
                                    if (copied) DesignR.string.diagnostics_copied else R.string.diagnostics_copy_failed,
                                ),
                                subtitle = null,
                            ),
                        )
                    }
                },
                onShareDiagnostics = { text ->
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(send, context.getString(R.string.diagnostics_label)))
                },
                onOpenLink = handleLink,
                onCheckForUpdates = { container.checkForUpdates() },
                onDownloadUpdate = { container.downloadUpdate() },
                onCancelUpdateDownload = { container.cancelUpdateDownload() },
                onInstallUpdate = { container.installReadyUpdate() },
                onOpenUnknownSourcesSettings = { container.openUnknownSourcesSettings() },
                onSkipUpdateVersion = { container.skipUpdateVersion(it) },
                onAutoCheckUpdatesChanged = { container.setAutoCheckUpdates(it) },
                onForgotAll = {
                    openRequest(null)
                    selectedAgent = null
                    selectedTaskId = null
                    macsDetailTarget = null
                },
            )
        }

        val onTabSelected: (AppTab) -> Unit = { tab ->
            if (tab == currentTab) {
                when (tab) {
                    AppTab.INBOX -> {
                        openRequest(null)
                        showInboxOverlay = true
                    }
                    AppTab.AGENTS -> {
                        selectedAgent = null
                        selectedTaskId = null
                        showAgentsOverlay = true
                    }
                    AppTab.TODOS -> showTodosOverlay = true
                    AppTab.HISTORY -> historyRevealTick += 1
                    AppTab.MACS -> macsDetailTarget = null
                }
            } else {
                currentTab = tab
            }
        }

        // Android system Back gesture pops detail views before exiting the app.
        val navigationPreview = backPreview(
            enabled = (currentTab == AppTab.INBOX && selectedRequestId != null) ||
                (currentTab == AppTab.AGENTS && (selectedTaskId != null || selectedAgent != null)) ||
                (currentTab == AppTab.MACS && macsDetailTarget != null) ||
                currentTab != AppTab.INBOX,
        ) {
            when {
                currentTab == AppTab.INBOX && selectedRequestId != null -> openRequest(null)
                currentTab == AppTab.AGENTS && selectedTaskId != null -> selectedTaskId = null
                currentTab == AppTab.AGENTS && selectedAgent != null -> selectedAgent = null
                currentTab == AppTab.MACS && macsDetailTarget != null -> macsDetailTarget = null
                currentTab != AppTab.INBOX -> currentTab = AppTab.INBOX
            }
        }

        val inboxBadgeCount = snapshot.totalPendingPageCount
        val colors = AskHumanTheme.colors
        val fontScale = LocalDensity.current.fontScale

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                // Keep the backdrop full size as predictive back scales the content.
                .background(colors.groupedBackground)
                .then(navigationPreview),
        ) {
            val layout = shellLayout(maxWidth.value, fontScale)
            val layoutMode = layout.mode
            val useRail = layout.rail
            val narrow = layoutMode == AdaptiveLayoutMode.NarrowOverlay
            val exposed = windowFocused && !blocked && pendingDeepLink == null
            val visibleRequest = (focusMemberId ?: selectedRequestId)?.takeIf { id ->
                currentTab == AppTab.INBOX && exposed && !(narrow && showInboxOverlay) &&
                    engine.inbox.any { it.id == id }
            }
            val visibleAgent = selectedAgent?.takeIf {
                currentTab == AppTab.AGENTS && selectedTaskId == null && exposed && !(narrow && showAgentsOverlay)
            }?.let { AgentItem.key(it.first, it.second) }
            LaunchedEffect(session, currentTab, visibleRequest, visibleAgent) {
                container.updateForegroundNavigationContext(currentTab, visibleRequest, visibleAgent)
            }
            val isCompactDetailOpen = layoutMode != AdaptiveLayoutMode.Tiled && (
                (currentTab == AppTab.INBOX && selectedRequestId != null) ||
                    (currentTab == AppTab.AGENTS && (selectedAgent != null || selectedTaskId != null)) ||
                    (currentTab == AppTab.TODOS && isTodosDetailOpen) ||
                    (currentTab == AppTab.HISTORY && isHistoryDetailOpen) ||
                    (currentTab == AppTab.MACS && macsDetailTarget != null)
                )
            val imeVisible by rememberIsImeVisible()
            val showFloatingTabBar = !useRail && !isCompactDetailOpen && !imeVisible
            val floatingBarInset = if (showFloatingTabBar) {
                FloatingPillTabBarDefaults.OverlayClearance
            } else {
                0.dp
            }
            val showRootAwayStrip = !isCompactDetailOpen && !imeVisible && engine.awayOverview.isGlobal

            // Tiled layouts measure the strip as a sibling of both panes. Only compact
            // layouts overlay content and need the measured height added to scroll padding.
            val overlayAway = showRootAwayStrip && layoutMode != AdaptiveLayoutMode.Tiled
            var stripHeightPx by remember(overlayAway) { mutableIntStateOf(0) }
            val macsBottomInset = when {
                layoutMode == AdaptiveLayoutMode.Tiled -> 0.dp
                overlayAway -> FloatingPillTabBarDefaults.AwayStripBottomOffset +
                    with(LocalDensity.current) { stripHeightPx.toDp() }
                else -> floatingBarInset
            }

            val tabContent: @Composable (Modifier) -> Unit = { contentModifier ->
                tabState.SaveableStateProvider(currentTab.routeKey) {
                    TabSurface(contentModifier, session.mode.isDemo, container::exitDemoMode) {
                        when (currentTab) {
                            AppTab.INBOX -> {
                                if (engine.macs.isEmpty()) {
                                    OnboardingScreen(
                                        onPairMac = pairMac,
                                        onStartDemoMode = { container.enterDemoMode(MockScenario.DEMO) },
                                    )
                                } else {
                                    InboxTabHost(
                                        session = session,
                                        selectedRequestId = selectedRequestId,
                                        focusMemberId = focusMemberId,
                                        focusEpoch = focusEpoch,
                                        isExposed = exposed && !(narrow && showInboxOverlay),
                                        showOverlayList = showInboxOverlay,
                                        onRevealOverlayList = { showInboxOverlay = true },
                                        onDismissOverlayList = { showInboxOverlay = false },
                                        isTiled = layoutMode == AdaptiveLayoutMode.Tiled,
                                        autoAdvance = autoAdvance,
                                        quickReplies = quickReplies,
                                        trafficReminderStep = TrafficReminderStep.fromGigabytes(prefs.trafficReminderStepGb),
                                        closedTrafficReminder = ClosedTrafficReminder.parse(prefs.closedTrafficReminder),
                                        onDismissTrafficReminder = { container.dismissTrafficReminder(it) },
                                        draftStore = session.drafts,
                                        onSelectRequest = { rowId -> openRequest(rowId) },
                                        onCloseRequest = { openRequest(null) },
                                        onOpenMacs = { currentTab = AppTab.MACS },
                                        onOpenTraffic = {
                                            currentTab = AppTab.MACS
                                            macsDetailTarget = MacsDetailTarget.Traffic
                                        },
                                        onStartDemoMode = { container.enterDemoMode(MockScenario.DEMO) },
                                        onRequestPairMac = pairMac,
                                        onOpenTodoRef = openTodoRef,
                                        onOpenAgent = navigateToAgent,
                                        onOpenSessionMarkEditor = openSessionMarkByKey,
                                        onClearSessionMark = ::clearSessionMark,
                                        onOpenLink = handleLink,
                                    )
                                }
                            }

                            AppTab.AGENTS -> {
                                AgentsTabHost(
                                    session = session,
                                    draftStore = container.localStore.drafts,
                                    lastWorkspaceByMac = if (session.mode.isDemo) emptyMap() else prefs.lastTaskWorkspaces,
                                    onRememberWorkspace = container::setLastTaskWorkspace,
                                    selectedAgent = selectedAgent,
                                    selectedTaskId = selectedTaskId,
                                    showOverlayList = showAgentsOverlay,
                                    onDismissOverlayList = { showAgentsOverlay = false },
                                    isTiled = layoutMode == AdaptiveLayoutMode.Tiled,
                                    onSelectAgent = { macId, agentKey ->
                                        selectedTaskId = null
                                        selectedAgent = macId to agentKey
                                        showAgentsOverlay = false
                                    },
                                    onClearDetail = {
                                        selectedAgent = null
                                        selectedTaskId = null
                                    },
                                    onOpenPendingRequest = { macId, reqId ->
                                        navigateToRequest(InboxItem.key(macId, reqId))
                                    },
                                    onOpenTaskProgress = { taskId ->
                                        selectedTaskId = taskId
                                        showAgentsOverlay = false
                                    },
                                    onOpenNewTask = { macId ->
                                        newTaskRequest = NewTaskRequest(preferredMacId = macId)
                                    },
                                    onOpenSessionHistory = { macId, agentKey ->
                                        val agent = engine.agent(macId, agentKey)
                                        sessionHistoryTarget = SessionHistoryModalTarget(
                                            macId = macId,
                                            agentKey = agentKey,
                                            sessionTitle = agent?.view?.title?.ifBlank { agent.view.kindLabel },
                                        )
                                    },
                                    onEditMarkAndTitle = { agent ->
                                        markModalTarget = SessionMarkModalTarget(
                                            macId = agent.macId,
                                            agentKey = agent.agentKey,
                                            agentKind = agent.view.kind,
                                            agentLabel = agent.view.kindLabel,
                                            title = agent.view.title,
                                            agentItem = agent,
                                        )
                                    },
                                    onOpenTodoRef = { macId, todoId -> openTodoRef(macId, todoId) },
                                    onOpenLink = handleLink,
                                )
                            }

                            AppTab.TODOS -> {
                                TodosScreen(
                                    todosStore = session.todosStore,
                                    backend = backend,
                                    onStartTaskFromTodo = { macId, projectId, todoId ->
                                        newTaskRequest = NewTaskRequest(
                                            preferredMacId = macId,
                                            workspaceId = projectId,
                                            todoId = todoId,
                                        )
                                    },
                                    onOpenAgent = navigateToAgent,
                                    onOpenLink = handleLink,
                                    onOpenTodoRef = openTodoRef,
                                    onPairMac = pairMac,
                                    onOpenRequest = { macId, requestId ->
                                        navigateToRequest(InboxItem.key(macId, requestId))
                                    },
                                    showSidebarOverlay = showTodosOverlay,
                                    onDismissSidebarOverlay = { showTodosOverlay = false },
                                    onProjectOpenChanged = { isTodosDetailOpen = it },
                                )
                            }

                            AppTab.HISTORY -> {
                                HistoryScreen(
                                    store = session.appStore,
                                    revealSidebarRequestKey = historyRevealTick,
                                    onOpenTodoRef = openTodoRef,
                                    onOpenAgent = navigateToAgent,
                                    onOpenLink = handleLink,
                                    onSelectionChanged = { isHistoryDetailOpen = it != null },
                                )
                            }

                            AppTab.MACS -> {
                                MacsScreen(
                                    engine = engine,
                                    backend = backend,
                                    settings = settingsState,
                                    callbacks = settingsCallbacks,
                                    pendingPages = snapshot.unfilteredRows,
                                    traffic = session.traffic,
                                    bottomInset = macsBottomInset,
                                    selectedTarget = macsDetailTarget,
                                    onSelectTarget = { macsDetailTarget = it },
                                )
                            }
                        }
                    }
                }
            }

            val navRailColors = NavigationRailItemDefaults.colors(
                selectedIconColor = colors.accent,
                selectedTextColor = colors.accent,
                indicatorColor = if (colors.isDark) {
                    Color.White.copy(alpha = 0.13f)
                } else {
                    colors.accent.copy(alpha = 0.13f)
                },
                unselectedIconColor = colors.secondaryForeground,
                unselectedTextColor = colors.secondaryForeground,
            )

            CompositionLocalProvider(LocalFloatingTabBarInset provides floatingBarInset) {
                if (useRail) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        NavigationRail(
                            containerColor = colors.surface,
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(RAIL_WIDTH_DP.dp)
                                .semantics { testTag = "app-nav-rail" },
                        ) {
                            Spacer(modifier = Modifier.weight(0.1f))
                            for (tab in AppTab.entries) {
                                val title = tabLabel(tab)
                                val icon = tabIcon(tab)
                                NavigationRailItem(
                                    selected = currentTab == tab,
                                    onClick = { onTabSelected(tab) },
                                    colors = navRailColors,
                                    icon = {
                                        TabIconWithOptionalBadge(
                                            icon = icon,
                                            badgeCount = if (tab == AppTab.INBOX) inboxBadgeCount else 0,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier.semantics { testTag = "tab-${tab.routeKey}" },
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        Box(
                            modifier = Modifier
                                .width(DIVIDER_WIDTH_DP.dp)
                                .fillMaxHeight()
                                .background(colors.separator),
                        )
                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            tabContent(Modifier.weight(1f).fillMaxWidth())
                            if (showRootAwayStrip) {
                                InboxAwayStrip(
                                    away = engine.awayOverview,
                                    backend = backend,
                                    modifier = Modifier.navigationBarsPadding(),
                                )
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (layoutMode == AdaptiveLayoutMode.Tiled) {
                            Column(Modifier.fillMaxSize().imeAwareNavigationBarsPadding().padding(bottom = floatingBarInset)) {
                                tabContent(Modifier.weight(1f).fillMaxWidth())
                                if (showRootAwayStrip) {
                                    InboxAwayStrip(away = engine.awayOverview, backend = backend)
                                }
                            }
                        } else {
                            tabContent(Modifier.fillMaxSize())
                        }

                        if (showFloatingTabBar) {
                            val tabItems = AppTab.entries.map { tab ->
                                FloatingPillTabItem(
                                    id = tab.routeKey,
                                    label = tabLabel(tab),
                                    icon = tabIcon(tab),
                                    badgeCount = if (tab == AppTab.INBOX) inboxBadgeCount else 0,
                                    testTag = "tab-${tab.routeKey}",
                                )
                            }
                            FloatingPillTabBar(
                                items = tabItems,
                                selectedIndex = AppTab.entries.indexOf(currentTab).coerceAtLeast(0),
                                onSelect = { index -> onTabSelected(AppTab.entries[index]) },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .semantics { testTag = "app-nav-bar" },
                            )
                        }

                        if (overlayAway) {
                            InboxAwayStrip(
                                away = engine.awayOverview,
                                backend = backend,
                                bottomPadding = if (showFloatingTabBar) 0.dp else 6.dp,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(
                                        bottom = if (showFloatingTabBar) {
                                            FloatingPillTabBarDefaults.AwayStripBottomOffset
                                        } else {
                                            0.dp
                                        },
                                    )
                                    .onSizeChanged { stripHeightPx = it.height },
                            )
                        }
                    }
                }
            }

            // Z-order 2: Top SentPill & InAppBanner.
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val receipt = snapshot.sentReceipt
                val remaining = snapshot.totalPendingPageCount
                val sentText = receipt?.let {
                    if (remaining > 0) {
                        stringResource(DesignR.string.sent_arg_left, remaining)
                    } else {
                        stringResource(DesignR.string.sent)
                    }
                }
                SentPill(text = sentText)

                InAppBanner(
                    banner = activeBanner?.data,
                    onTap = {
                        val tapped = activeBanner
                        activeBanner = null
                        if (tapped != null) {
                            when {
                                tapped.targetRequestCompositeId != null ->
                                    navigateToRequest(tapped.targetRequestCompositeId)
                                tapped.targetAgentMacId != null && tapped.targetAgentKey != null ->
                                    navigateToAgent(tapped.targetAgentMacId, tapped.targetAgentKey)
                                tapped.targetTab != null -> {
                                    currentTab = tapped.targetTab
                                    if (tapped.targetTab == AppTab.MACS) {
                                        macsDetailTarget = null
                                    }
                                }
                            }
                        }
                    },
                    onDismiss = { activeBanner = null },
                )
            }

            // Z-order 3: Global modal sheets reachable from any screen.
            if (!session.mode.isDemo && (showPairingSheet || engine.pairing != null)) {
                PairingSheet(
                    pairing = engine.pairing,
                    brokerHost = engine.brokerHost,
                    backend = backend,
                    onDismiss = { showPairingSheet = false },
                    onNotificationResult = onNotificationResult,
                    onNotificationPermissionChanged = { container.refreshNotificationPermission() },
                    onOpenInbox = {
                        showPairingSheet = false
                        currentTab = AppTab.INBOX
                    },
                    onOpenMacs = {
                        showPairingSheet = false
                        currentTab = AppTab.MACS
                    },
                )
            }

            if (showAwaySheet) {
                AwayStartSheet(
                    away = engine.awayOverview,
                    backend = backend,
                    onDismiss = { showAwaySheet = false },
                )
            }

            newTaskRequest?.let { req ->
                NewTaskSheet(
                    draftStore = session.drafts,
                    engineState = engine,
                    backend = backend,
                    onDismiss = { newTaskRequest = null },
                    onTaskCreated = { taskId ->
                        newTaskRequest = null
                        currentTab = AppTab.AGENTS
                        selectedAgent = null
                        selectedTaskId = taskId
                    },
                    preferredMacId = req.preferredMacId,
                    initialWorkspaceId = req.workspaceId,
                    initialTodoId = req.todoId,
                    lastWorkspaceByMac = if (session.mode.isDemo) emptyMap() else prefs.lastTaskWorkspaces,
                    onRememberWorkspace = container::setLastTaskWorkspace,
                )
            }

            markModalTarget?.let { target ->
                val liveAgent = target.agentItem ?: engine.agent(target.macId, target.agentKey)
                val mac = engine.macs.firstOrNull { it.id == target.macId }
                if (liveAgent != null) {
                    SessionMarkEditorSheet(
                        agent = liveAgent,
                        mac = mac,
                        markBook = engine.marks,
                        backend = backend,
                        onDismiss = { markModalTarget = null },
                    )
                } else {
                    GlobalKeyedSessionMarkEditor(
                        target = target,
                        mac = mac,
                        markBook = engine.marks,
                        backend = backend,
                        onDismiss = { markModalTarget = null },
                    )
                }
            }

            sessionHistoryTarget?.let { hist ->
                SessionHistorySheet(
                    macId = hist.macId,
                    agentKey = hist.agentKey,
                    sessionTitle = hist.sessionTitle,
                    backend = backend,
                    store = session.appStore,
                    onDismiss = { sessionHistoryTarget = null },
                    onOpenTodoRef = openTodoRef,
                    onOpenLink = handleLink,
                )
            }

            TodoRefPresenterSheet(
                target = todoRefTarget,
                backend = backend,
                todosStore = session.todosStore,
                onDismiss = { todoRefTarget = null },
                onStartTaskFromTodo = { macId, projectId, todoId ->
                    todoRefTarget = null
                    newTaskRequest = NewTaskRequest(
                        preferredMacId = macId,
                        workspaceId = projectId,
                        todoId = todoId,
                    )
                },
                onOpenRequest = { macId, requestId ->
                    todoRefTarget = null
                    navigateToRequest(InboxItem.key(macId, requestId))
                },
                onOpenAgent = { macId, agentKey ->
                    todoRefTarget = null
                    navigateToAgent(macId, agentKey)
                },
                onOpenLink = handleLink,
                onOpenTodoRef = openTodoRef,
            )

            LinkPromptDialog(
                target = pendingLinkPrompt,
                onConfirm = { target ->
                    pendingLinkPrompt = null
                    ExternalFileOpener.openExternalUrl(context, target.url)
                },
                onDismiss = { pendingLinkPrompt = null },
            )

            pendingLocalPreview?.let { target ->
                val mac = engine.macs.firstOrNull { it.link == com.naituw.humaninloop.engine.MacLink.ONLINE && it.caps.localTransfer }
                    ?: engine.macs.firstOrNull { it.caps.localTransfer }
                    ?: engine.macs.firstOrNull()
                if (mac != null) {
                    LocalPreviewDialog(
                        target = target,
                        mac = mac,
                        backend = session.backend,
                        onDismiss = { pendingLocalPreview = null },
                    )
                } else {
                    pendingLocalPreview = null
                    pendingLinkPrompt = linkPromptTargetFor(target.url)
                }
            }

            // Z-order 4: Non-interactive incoming request arrival motion overlay.
            ArrivalSceneHost(
                arrivals = arrivals,
                onFinished = { id -> container.dismissArrival(id) },
            )

            // Z-order 5: Draggable Developer Mode overlay (never steals IME focus).
            val activeRouteLabel = buildString {
                append(currentTab.routeKey)
                when {
                    currentTab == AppTab.INBOX && selectedRequestId != null -> append("/request")
                    currentTab == AppTab.AGENTS && selectedTaskId != null -> append("/task")
                    currentTab == AppTab.AGENTS && selectedAgent != null -> append("/agent")
                    currentTab == AppTab.MACS && macsDetailTarget is MacsDetailTarget.Mac -> append("/mac")
                    currentTab == AppTab.MACS && macsDetailTarget is MacsDetailTarget.Traffic -> append("/traffic")
                }
            }
            DeveloperOverlayHost(
                enabled = settingsState.developerModeEnabled,
                engine = engine,
                backend = backend,
                appVersion = settingsState.appVersion,
                demoMode = settingsState.demoModeEnabled,
                backgroundServiceEnabled = settingsState.backgroundServiceEnabled,
                activeRoute = activeRouteLabel,
                onCopyDiagnostics = settingsCallbacks.onCopyDiagnostics,
                onShareDiagnostics = settingsCallbacks.onShareDiagnostics,
            )
        }
    }
}

@Composable
private fun TabSurface(
    modifier: Modifier,
    demo: Boolean,
    onExitDemo: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxSize().imePadding().then(if (demo) Modifier.statusBarsPadding() else Modifier)) {
        if (demo) {
            val colors = AskHumanTheme.colors
            Row(
                modifier = Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.demo_paused),
                    color = colors.foreground,
                    style = AskHumanTextStyles.footnote,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onExitDemo) {
                    Text(stringResource(R.string.route_exit_demo))
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

private fun Context.openNotificationSettings(channel: String? = null) {
    val action = if (channel == null) Settings.ACTION_APP_NOTIFICATION_SETTINGS else Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
    val intent = Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    if (channel != null) intent.putExtra(Settings.EXTRA_CHANNEL_ID, channel)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
}

@Composable
private fun RestoredPairingsDialog(count: Int, container: AppContainer) {
    val removal by container.leftoverRemoval.collectAsState()
    val removing = removal == LeftoverRemoval.REMOVING
    AlertDialog(
        // Back and outside taps must never authorize a connection.
        onDismissRequest = {},
        title = { Text(stringResource(DesignR.string.pairings_from_a_previous_install)) },
        text = {
            Column {
                Text(pluralStringResource(DesignR.plurals.this_device_still_holds_arg_pairing_s_from_before_e78705, count, count))
                if (removal == LeftoverRemoval.FAILED) {
                    Text(stringResource(R.string.remove_restored_failed), color = AskHumanTheme.colors.dangerInk)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = container::markLeftoverPairingsHandled,
                enabled = !removing,
                modifier = Modifier.semantics { testTag = "leftover-keep" },
            ) { Text(stringResource(DesignR.string.keep_them)) }
        },
        dismissButton = {
            TextButton(
                enabled = !removing,
                modifier = Modifier.semantics { testTag = "leftover-remove" },
                onClick = container::removeLeftoverPairings,
            ) { Text(stringResource(DesignR.string.remove_them), color = AskHumanTheme.colors.dangerInk) }
        },
    )
}

@Composable
private fun PendingDestinationDialog(state: DestinationState, exitDemo: () -> Unit, dismiss: () -> Unit) {
    val message = when (state) {
        DestinationState.ExitDemo -> R.string.route_demo_body
        DestinationState.Waiting -> R.string.route_waiting
        DestinationState.Offline -> R.string.route_offline
        DestinationState.Unpaired -> R.string.route_unpaired
        DestinationState.Ended -> R.string.route_ended
        DestinationState.Open -> return
    }
    AlertDialog(
        onDismissRequest = dismiss,
        text = { Text(stringResource(message)) },
        confirmButton = {
            if (state == DestinationState.ExitDemo) {
                TextButton(onClick = exitDemo) { Text(stringResource(R.string.route_exit_demo)) }
            } else {
                TextButton(onClick = dismiss) { Text(stringResource(DesignR.string.ok)) }
            }
        },
        dismissButton = {
            if (state == DestinationState.ExitDemo) {
                TextButton(onClick = dismiss) { Text(stringResource(DesignR.string.cancel)) }
            }
        },
    )
}

@Composable
private fun InboxTabHost(
    session: ActiveSession,
    selectedRequestId: String?,
    focusMemberId: String?,
    focusEpoch: Long,
    isExposed: Boolean,
    showOverlayList: Boolean,
    onRevealOverlayList: () -> Unit,
    onDismissOverlayList: () -> Unit,
    isTiled: Boolean,
    autoAdvance: Boolean,
    trafficReminderStep: TrafficReminderStep,
    closedTrafficReminder: ClosedTrafficReminder?,
    onDismissTrafficReminder: (ClosedTrafficReminder) -> Unit,
    quickReplies: List<String>,
    draftStore: DraftStore,
    onSelectRequest: (String) -> Unit,
    onCloseRequest: () -> Unit,
    onOpenMacs: () -> Unit,
    onOpenTraffic: () -> Unit,
    onStartDemoMode: () -> Unit,
    onRequestPairMac: () -> Unit,
    onOpenTodoRef: (String, String) -> Unit,
    onOpenAgent: (String, String) -> Unit,
    onOpenSessionMarkEditor: (String, String) -> Unit,
    onClearSessionMark: (InboxItem) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val snapshot by session.appStore.snapshot.collectAsState()

    val listComposable: @Composable (Boolean) -> Unit = { sidebarMode ->
        InboxScreen(
            store = session.appStore,
            onSelectRequest = onSelectRequest,
            onOpenMacs = onOpenMacs,
            onOpenTraffic = onOpenTraffic,
            onStartDemoMode = onStartDemoMode,
            selectedRowId = selectedRequestId,
            isSidebarMode = sidebarMode,
            trafficReminderStep = trafficReminderStep,
            closedTrafficReminder = closedTrafficReminder,
            onDismissTrafficReminder = onDismissTrafficReminder,
            onEditSessionMark = { item ->
                val agentKey = item.view?.agentKey ?: return@InboxScreen
                onOpenSessionMarkEditor(item.macId, agentKey)
            },
            onClearSessionMark = onClearSessionMark,
            onRequestPairMac = onRequestPairMac,
            showAwayStrip = false,
        )
    }

    AdaptiveSplitLayout(
        hasList = true,
        hasSelection = selectedRequestId != null,
        showOverlayList = showOverlayList,
        onDismissOverlayList = onDismissOverlayList,
        listPane = { listComposable(true) },
        detailPane = {
            if (selectedRequestId != null) {
                RequestDetailScreen(
                    rowId = selectedRequestId,
                    focusMemberId = focusMemberId,
                    focusEpoch = focusEpoch,
                    isExposed = isExposed,
                    appStore = session.appStore,
                    onBack = onCloseRequest,
                    onSelectNeighbor = onSelectRequest,
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenAgent = onOpenAgent,
                    onOpenSessionMarkEditor = onOpenSessionMarkEditor,
                    onOpenLink = onOpenLink,
                    draftStore = draftStore,
                    showBackButton = !isTiled,
                    localQuickReplies = quickReplies,
                    autoAdvance = autoAdvance,
                )
            } else {
                InboxDetailPlaceholder(
                    snapshot = snapshot,
                    onSelectRequest = onSelectRequest,
                    onClearFilter = { session.appStore.setFilter(InboxFilter()) },
                    onRevealList = onRevealOverlayList,
                )
            }
        },
        compactStack = {
            if (selectedRequestId != null) {
                RequestDetailScreen(
                    rowId = selectedRequestId,
                    focusMemberId = focusMemberId,
                    focusEpoch = focusEpoch,
                    isExposed = isExposed,
                    appStore = session.appStore,
                    onBack = onCloseRequest,
                    onSelectNeighbor = onSelectRequest,
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenAgent = onOpenAgent,
                    onOpenSessionMarkEditor = onOpenSessionMarkEditor,
                    onOpenLink = onOpenLink,
                    draftStore = draftStore,
                    showBackButton = true,
                    localQuickReplies = quickReplies,
                    autoAdvance = autoAdvance,
                )
            } else {
                listComposable(false)
            }
        },
    )
}

@Composable
private fun AgentsTabHost(
    session: ActiveSession,
    draftStore: DraftStore,
    lastWorkspaceByMac: Map<String, String>,
    onRememberWorkspace: (macId: String, workspaceId: String) -> Unit,
    selectedAgent: Pair<String, String>?,
    selectedTaskId: String?,
    showOverlayList: Boolean,
    onDismissOverlayList: () -> Unit,
    isTiled: Boolean,
    onSelectAgent: (String, String) -> Unit,
    onClearDetail: () -> Unit,
    onOpenPendingRequest: (String, String) -> Unit,
    onOpenTaskProgress: (String) -> Unit,
    onOpenNewTask: (String?) -> Unit,
    onOpenSessionHistory: (String, String) -> Unit,
    onEditMarkAndTitle: (AgentItem) -> Unit,
    onOpenTodoRef: (String, String) -> Unit,
    onOpenLink: (String) -> Unit,
) {
    val snapshot by session.appStore.snapshot.collectAsState()
    val engine = snapshot.engine
    val hasDetail = selectedAgent != null || selectedTaskId != null

    val listPane: @Composable () -> Unit = {
        AgentsScreen(
            engineState = engine,
            backend = session.backend,
            onSelectAgent = onSelectAgent,
            onOpenPendingRequest = onOpenPendingRequest,
            onOpenTaskProgress = onOpenTaskProgress,
            onOpenNewTask = onOpenNewTask,
            onEditMarkAndTitle = onEditMarkAndTitle,
            selectedAgentId = selectedAgent?.let { AgentItem.key(it.first, it.second) },
            showAwayStrip = false,
        )
    }

    val detailPane: @Composable (Boolean) -> Unit = { showBack ->
        when {
            selectedTaskId != null -> TaskProgressScreen(
                task = engine.tasks.firstOrNull { it.id == selectedTaskId },
                backend = session.backend,
                draftStore = draftStore,
                lastWorkspaceByMac = lastWorkspaceByMac,
                onRememberWorkspace = onRememberWorkspace,
                onBack = onClearDetail,
                onOpenAgent = { macId, agentKey -> onSelectAgent(macId, agentKey) },
            )
            selectedAgent != null -> AgentDetailScreen(
                draftStore = session.drafts,
                macId = selectedAgent.first,
                agentKey = selectedAgent.second,
                engineState = engine,
                backend = session.backend,
                onBack = if (showBack) onClearDetail else null,
                onOpenPendingRequest = onOpenPendingRequest,
                onOpenSessionHistory = onOpenSessionHistory,
                onEditMarkAndTitle = onEditMarkAndTitle,
                onOpenTodoRef = { todoId -> onOpenTodoRef(selectedAgent.first, todoId) },
                onOpenLink = onOpenLink,
            )
            else -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AskHumanTheme.colors.groupedBackground),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateView(
                    title = stringResource(DesignR.string.agents),
                    description = stringResource(DesignR.string.pick_one_from_the_list_to_follow_it_and_talk_to_it),
                    icon = Icons.Rounded.SmartToy,
                )
            }
        }
    }

    AdaptiveSplitLayout(
        hasList = true,
        hasSelection = hasDetail,
        showOverlayList = showOverlayList,
        onDismissOverlayList = onDismissOverlayList,
        listPane = listPane,
        detailPane = { detailPane(!isTiled) },
        compactStack = {
            if (hasDetail) detailPane(true) else listPane()
        },
    )
}

internal fun sessionEditFailureRes(error: Exception): Int = when (error) {
    is CancellationException -> throw error
    is BackendException.MacOffline -> DesignR.string.the_computer_is_offline_try_again_when_it_is_back
    is BackendException.UnknownMac -> DesignR.string.this_computer_is_no_longer_paired
    is BackendException.TimedOut -> DesignR.string.the_computer_did_not_answer_in_time
    is BackendException.Cancelled -> DesignR.string.cancelled
    is BackendException.Rejected -> if (error.reason == "unsupported") {
        DesignR.string.update_askhuman_on_the_computer_to_edit_marks_and_e19a8e
    } else {
        DesignR.string.the_computer_could_not_save_that
    }
    else -> DesignR.string.could_not_save
}

@Composable
private fun GlobalKeyedSessionMarkEditor(
    target: SessionMarkModalTarget,
    mac: com.naituw.humaninloop.engine.MacState?,
    markBook: com.naituw.humaninloop.protocol.MarkBook,
    backend: com.naituw.humaninloop.engine.RemoteBackend,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val macName = mac?.name?.takeIf { it.isNotBlank() } ?: stringResource(DesignR.string.computer)
    val disabledReason = when (AgentCapabilityGating.sessionMarkEditBlockReason(mac)) {
        null -> null
        SessionMarkEditBlockReason.MAC_UNAVAILABLE -> stringResource(AgentsR.string.agents_mac_not_available)
        SessionMarkEditBlockReason.MAC_OFFLINE -> stringResource(AgentsR.string.agents_mark_edit_offline, macName)
        SessionMarkEditBlockReason.UNSUPPORTED_MAC -> stringResource(AgentsR.string.agents_mark_edit_unsupported, macName)
    }
    val markLabel = stringResource(AgentsR.string.agents_session_mark)
    val titleLabel = stringResource(DesignR.string.title)
    var saving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var titleReport by remember { mutableStateOf<com.naituw.humaninloop.protocol.SessionTitleView?>(null) }

    SessionMarkEditorSheet(
        macId = target.macId,
        macName = mac?.name.orEmpty(),
        agentKind = target.agentKind,
        agentLabel = target.agentLabel,
        initialMark = markBook.mark(target.macId, target.agentKey),
        initialTitle = target.title,
        markBook = markBook,
        titleEditable = true,
        editingEnabled = disabledReason == null && !saving,
        disabledReason = disabledReason,
        saving = saving,
        errorMessage = errorMessage,
        titleSyncReport = titleReport,
        onSaveMark = { nextMark: MarkView? ->
            scope.launch {
                saving = true
                errorMessage = null
                try {
                    backend.editSessionMark(target.macId, target.agentKey, nextMark)
                    onDismiss()
                } catch (error: Exception) {
                    errorMessage = "$markLabel · ${context.getString(sessionEditFailureRes(error))}"
                } finally {
                    saving = false
                }
            }
        },
        onSaveTitle = { nextTitle ->
            scope.launch {
                saving = true
                errorMessage = null
                try {
                    titleReport = backend.editSessionTitle(target.macId, target.agentKey, nextTitle)
                } catch (error: Exception) {
                    errorMessage = "$titleLabel · ${context.getString(sessionEditFailureRes(error))}"
                } finally {
                    saving = false
                }
            }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun TabIconWithOptionalBadge(
    icon: ImageVector,
    badgeCount: Int,
) {
    val colors = AskHumanTheme.colors
    val badgeText = formatTabBadgeCount(badgeCount)
    if (badgeText != null) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = colors.badgeFill,
                    contentColor = colors.badgeInk,
                ) {
                    Text(badgeText)
                }
            },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(FloatingPillTabBarDefaults.IconSize),
            )
        }
    } else {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(FloatingPillTabBarDefaults.IconSize),
        )
    }
}

@Composable
private fun tabLabel(tab: AppTab): String = when (tab) {
    AppTab.INBOX -> stringResource(DesignR.string.inbox)
    AppTab.AGENTS -> stringResource(DesignR.string.agents)
    AppTab.TODOS -> stringResource(DesignR.string.todos)
    AppTab.HISTORY -> stringResource(DesignR.string.history)
    AppTab.MACS -> stringResource(DesignR.string.computers)
}

private fun tabIcon(tab: AppTab): ImageVector = when (tab) {
    AppTab.INBOX -> Icons.Rounded.AllInbox
    AppTab.AGENTS -> Icons.Rounded.Groups
    AppTab.TODOS -> Icons.Rounded.Checklist
    AppTab.HISTORY -> Icons.Rounded.History
    AppTab.MACS -> Icons.Rounded.Computer
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
