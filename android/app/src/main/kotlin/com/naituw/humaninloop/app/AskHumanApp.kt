package com.naituw.humaninloop.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.view.WindowCompat
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.android.ExternalFileOpener
import com.naituw.humaninloop.app.notifications.DeepLinkTarget
import com.naituw.humaninloop.design.AdaptiveLayoutMode
import com.naituw.humaninloop.design.AdaptiveSplitLayout
import com.naituw.humaninloop.design.ArrivalSceneHost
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
import com.naituw.humaninloop.design.computeAdaptiveLayoutMode
import com.naituw.humaninloop.design.formatTabBadgeCount
import com.naituw.humaninloop.design.linkPromptTargetFor
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.InboxFilter
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.feature.agents.AgentCapabilityGating
import com.naituw.humaninloop.feature.agents.AgentDetailScreen
import com.naituw.humaninloop.feature.agents.AgentsScreen
import com.naituw.humaninloop.feature.agents.NewTaskSheet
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
import com.naituw.humaninloop.store.TrafficReminderStep
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR

private data class NewTaskRequest(
    val preferredMacId: String? = null,
    val workspaceId: String? = null,
    val todoId: String? = null,
)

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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val session by container.activeSession.collectAsState()
    val prefs by container.preferences.collectAsState()
    val autoAdvance by container.autoAdvance.collectAsState()
    val deviceName by container.deviceName.collectAsState()
    val deviceIconOverride by container.deviceIconOverride.collectAsState()
    val quickReplies by container.quickReplies.collectAsState()
    val notifPermission by container.notificationPermission.collectAsState()
    val leftoverPairings by container.reinstallLeftoverCount.collectAsState()
    val arrivals by container.arrivals.collectAsState()
    val pendingDeepLink by pendingDeepLinkFlow.collectAsState()
    val overrides by launchOverridesFlow.collectAsState()

    val snapshot by session.appStore.snapshot.collectAsState()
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

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        container.refreshNotificationPermission()
    }

    AskHumanTheme(darkTheme = darkTheme) {
        var currentTab by remember { mutableStateOf(overrides.tab ?: AppTab.INBOX) }

        // Per-tab navigation selections.
        var selectedRequestId by remember { mutableStateOf<String?>(null) }
        var showInboxOverlay by remember { mutableStateOf(false) }

        var selectedAgent by remember { mutableStateOf<Pair<String, String>?>(null) }
        var selectedTaskId by remember { mutableStateOf<String?>(null) }
        var showAgentsOverlay by remember { mutableStateOf(false) }

        var showTodosOverlay by remember { mutableStateOf(false) }
        var isTodosDetailOpen by remember { mutableStateOf(false) }
        var historyRevealTick by remember { mutableIntStateOf(0) }
        var isHistoryDetailOpen by remember { mutableStateOf(false) }
        var macsDetailTarget by remember { mutableStateOf<MacsDetailTarget?>(null) }

        // Global sheets and overlays.
        var showPairingSheet by remember { mutableStateOf(false) }
        var showAwaySheet by remember { mutableStateOf(false) }
        var newTaskRequest by remember { mutableStateOf<NewTaskRequest?>(null) }
        var markModalTarget by remember { mutableStateOf<SessionMarkModalTarget?>(null) }
        var todoRefTarget by remember { mutableStateOf<TodoRefTarget?>(null) }
        var sessionHistoryTarget by remember { mutableStateOf<SessionHistoryModalTarget?>(null) }
        var pendingLinkPrompt by remember { mutableStateOf<LinkPromptTarget?>(null) }
        var activeBanner by remember { mutableStateOf<BannerEvent?>(null) }

        // Apply launch intent tab override when delivered.
        LaunchedEffect(overrides.tab) {
            overrides.tab?.let { tab ->
                currentTab = tab
                selectedRequestId = null
                selectedAgent = null
                selectedTaskId = null
                isTodosDetailOpen = false
                isHistoryDetailOpen = false
                macsDetailTarget = null
            }
        }

        // Clear stale selections if Live <-> Demo switches.
        LaunchedEffect(session) {
            selectedRequestId = null
            selectedAgent = null
            selectedTaskId = null
            isTodosDetailOpen = false
            isHistoryDetailOpen = false
            macsDetailTarget = null
        }

        // Keep AppContainer aware of foreground screen for notification suppression.
        LaunchedEffect(currentTab, selectedRequestId, selectedAgent) {
            val agentComposite = selectedAgent?.let { AgentItem.key(it.first, it.second) }
            container.updateForegroundNavigationContext(
                tab = currentTab,
                viewingRequestCompositeId = selectedRequestId,
                viewingAgentCompositeId = agentComposite,
            )
        }

        // Handle incoming notification taps and askhuman://todo/<id> deep links.
        LaunchedEffect(pendingDeepLink) {
            val target = pendingDeepLink ?: return@LaunchedEffect
            when (target) {
                is DeepLinkTarget.Todo -> {
                    todoRefTarget = TodoRefTarget(todoRef = "askhuman://todo/${target.id}", preferredMacId = null)
                }
                is DeepLinkTarget.Notification -> {
                    val hint = target.hint
                    val reqId = hint.requestId
                    val agentKey = hint.agentKey
                    if (!reqId.isNullOrEmpty()) {
                        currentTab = AppTab.INBOX
                        selectedRequestId = InboxItem.key(hint.macId, reqId)
                    } else if (!agentKey.isNullOrEmpty()) {
                        currentTab = AppTab.AGENTS
                        selectedTaskId = null
                        selectedAgent = hint.macId to agentKey
                    } else {
                        currentTab = AppTab.INBOX
                    }
                }
            }
            onConsumeDeepLink()
        }

        // Collect transient foreground banners and auto-dismiss after 4.5s.
        LaunchedEffect(Unit) {
            container.bannerEvents.collect { event ->
                activeBanner = event
            }
        }
        LaunchedEffect(activeBanner?.data?.id) {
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
        }

        val navigateToRequest: (String) -> Unit = { compositeId ->
            currentTab = AppTab.INBOX
            selectedRequestId = compositeId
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
            when (val action = LinkPolicy.action(rawUrl)) {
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
            overrides.theme,
            overrides.developerOverlay,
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
                themeOverride = overrides.theme,
                devOverlayOverride = overrides.developerOverlay,
            )
        }

        val settingsCallbacks = remember(container, context, onRecreateForLocale) {
            MacsSettingsCallbacks(
                onPairNewMac = { showPairingSheet = true },
                onThemeChanged = { container.setThemeMode(it) },
                onLanguageChanged = { option ->
                    container.setLanguage(option)
                    onRecreateForLocale()
                },
                onAutoAdvanceChanged = { container.setAutoAdvance(it) },
                onToggleBackgroundService = { container.setBackgroundServiceEnabled(it) },
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        container.refreshNotificationPermission()
                    }
                },
                onOpenNotificationSettings = {
                    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        val fallback = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(fallback) }
                    }
                },
                onQuickRepliesChanged = { container.setQuickReplies(it) },
                onDeviceNameChanged = { container.setDeviceName(it) },
                onDeviceIconChanged = { container.setDeviceIcon(it) },
                onTrafficReminderStepChanged = { container.setTrafficReminderStep(it) },
                onToggleDemoMode = { container.toggleDemoMode(it) },
                onDeveloperModeChanged = { container.setDeveloperMode(it) },
                onCopyDiagnostics = { text ->
                    ClipboardHelper.copyText(context, text, label = "AskHuman Diagnostics")
                    activeBanner = BannerEvent(
                        data = InAppBannerData(
                            id = "diag-${System.currentTimeMillis()}",
                            kind = InAppBannerKind.Info,
                            title = context.getString(DesignR.string.diagnostics_copied),
                            subtitle = null,
                        ),
                    )
                },
                onOpenLink = handleLink,
                onForgotAll = {
                    selectedRequestId = null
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
                        selectedRequestId = null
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
        BackHandler(
            enabled = (currentTab == AppTab.INBOX && selectedRequestId != null) ||
                (currentTab == AppTab.AGENTS && (selectedTaskId != null || selectedAgent != null)) ||
                (currentTab == AppTab.MACS && macsDetailTarget != null) ||
                currentTab != AppTab.INBOX,
        ) {
            when {
                currentTab == AppTab.INBOX && selectedRequestId != null -> selectedRequestId = null
                currentTab == AppTab.AGENTS && selectedTaskId != null -> selectedTaskId = null
                currentTab == AppTab.AGENTS && selectedAgent != null -> selectedAgent = null
                currentTab == AppTab.MACS && macsDetailTarget != null -> macsDetailTarget = null
                currentTab != AppTab.INBOX -> currentTab = AppTab.INBOX
            }
        }

        val inboxBadgeCount = snapshot.orderedRows.size
        val colors = AskHumanTheme.colors
        val fontScale = LocalDensity.current.fontScale

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.groupedBackground),
        ) {
            val layoutMode = computeAdaptiveLayoutMode(
                widthDp = maxWidth.value,
                fontScale = fontScale,
            )
            val useRail = layoutMode == AdaptiveLayoutMode.Tiled
            val isCompactDetailOpen = !useRail && (
                (currentTab == AppTab.INBOX && selectedRequestId != null) ||
                    (currentTab == AppTab.AGENTS && (selectedAgent != null || selectedTaskId != null)) ||
                    (currentTab == AppTab.TODOS && isTodosDetailOpen) ||
                    (currentTab == AppTab.HISTORY && isHistoryDetailOpen) ||
                    (currentTab == AppTab.MACS && macsDetailTarget != null)
                )
            val showFloatingTabBar = !useRail && !isCompactDetailOpen
            val floatingBarInset = if (showFloatingTabBar) {
                FloatingPillTabBarDefaults.OverlayClearance
            } else {
                0.dp
            }
            val showRootAwayStrip = !isCompactDetailOpen && engine.awayOverview.isGlobal

            val tabContent: @Composable (Modifier) -> Unit = { contentModifier ->
                Box(modifier = contentModifier.fillMaxSize()) {
                    when (currentTab) {
                        AppTab.INBOX -> {
                            if (engine.macs.isEmpty()) {
                                OnboardingScreen(
                                    onPairMac = { showPairingSheet = true },
                                    onStartDemoMode = { container.enterDemoMode(MockScenario.DEMO) },
                                )
                            } else {
                                InboxTabHost(
                                    session = session,
                                    selectedRequestId = selectedRequestId,
                                    showOverlayList = showInboxOverlay,
                                    onRevealOverlayList = { showInboxOverlay = true },
                                    onDismissOverlayList = { showInboxOverlay = false },
                                    isTiled = layoutMode == AdaptiveLayoutMode.Tiled,
                                    autoAdvance = autoAdvance,
                                    trafficReminderStep = TrafficReminderStep.fromGigabytes(prefs.trafficReminderStepGb),
                                    closedTrafficReminder = ClosedTrafficReminder.parse(prefs.closedTrafficReminder),
                                    onDismissTrafficReminder = { container.dismissTrafficReminder(it) },
                                    reinstallLeftoverCount = leftoverPairings,
                                    onKeepLeftoverPairings = { container.markLeftoverPairingsHandled() },
                                    onRemoveLeftoverPairings = { container.markLeftoverPairingsHandled() },
                                    draftStore = container.localStore.drafts,
                                    onSelectRequest = { rowId ->
                                        selectedRequestId = rowId
                                        showInboxOverlay = false
                                    },
                                    onCloseRequest = { selectedRequestId = null },
                                    onOpenMacs = { currentTab = AppTab.MACS },
                                    onOpenTraffic = {
                                        currentTab = AppTab.MACS
                                        macsDetailTarget = MacsDetailTarget.Traffic
                                    },
                                    onStartDemoMode = { container.enterDemoMode(MockScenario.DEMO) },
                                    onRequestPairMac = { showPairingSheet = true },
                                    onOpenTodoRef = openTodoRef,
                                    onOpenAgent = navigateToAgent,
                                    onOpenSessionMarkEditor = openSessionMarkByKey,
                                    onClearSessionMark = { item ->
                                        val agentKey = item.view?.agentKey ?: return@InboxTabHost
                                        scope.launch {
                                            runCatching { backend.editSessionMark(item.macId, agentKey, null) }
                                        }
                                    },
                                    onOpenLink = handleLink,
                                )
                            }
                        }

                        AppTab.AGENTS -> {
                            AgentsTabHost(
                                session = session,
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
                                onPairMac = { showPairingSheet = true },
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
                                selectedTarget = macsDetailTarget,
                                onSelectTarget = { macsDetailTarget = it },
                            )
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
                                .width(0.5.dp)
                                .fillMaxHeight()
                                .background(colors.separator),
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            tabContent(Modifier.fillMaxSize())
                            if (showRootAwayStrip) {
                                InboxAwayStrip(
                                    away = engine.awayOverview,
                                    backend = backend,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .navigationBarsPadding(),
                                )
                            }
                        }
                    }
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        tabContent(Modifier.fillMaxSize())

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

                        if (showRootAwayStrip) {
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
                                    ),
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
                val remaining = snapshot.orderedRows.size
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
                            }
                        }
                    },
                    onDismiss = { activeBanner = null },
                )
            }

            // Z-order 3: Global modal sheets reachable from any screen.
            if (showPairingSheet || engine.pairing != null) {
                PairingSheet(
                    pairing = engine.pairing,
                    brokerHost = engine.brokerHost,
                    backend = backend,
                    onDismiss = { showPairingSheet = false },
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
            )
        }
    }
}

@Composable
private fun InboxTabHost(
    session: ActiveSession,
    selectedRequestId: String?,
    showOverlayList: Boolean,
    onRevealOverlayList: () -> Unit,
    onDismissOverlayList: () -> Unit,
    isTiled: Boolean,
    autoAdvance: Boolean,
    trafficReminderStep: TrafficReminderStep,
    closedTrafficReminder: ClosedTrafficReminder?,
    onDismissTrafficReminder: (ClosedTrafficReminder) -> Unit,
    reinstallLeftoverCount: Int,
    onKeepLeftoverPairings: () -> Unit,
    onRemoveLeftoverPairings: () -> Unit,
    draftStore: com.naituw.humaninloop.store.DraftStore,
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
            reinstallLeftoverCount = reinstallLeftoverCount,
            onKeepLeftoverPairings = onKeepLeftoverPairings,
            onRemoveLeftoverPairings = onRemoveLeftoverPairings,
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
                    appStore = session.appStore,
                    onBack = onCloseRequest,
                    onSelectNeighbor = onSelectRequest,
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenAgent = onOpenAgent,
                    onOpenSessionMarkEditor = onOpenSessionMarkEditor,
                    onOpenLink = onOpenLink,
                    draftStore = draftStore,
                    showBackButton = !isTiled,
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
                    appStore = session.appStore,
                    onBack = onCloseRequest,
                    onSelectNeighbor = onSelectRequest,
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenAgent = onOpenAgent,
                    onOpenSessionMarkEditor = onOpenSessionMarkEditor,
                    onOpenLink = onOpenLink,
                    draftStore = draftStore,
                    showBackButton = true,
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
                onBack = onClearDetail,
                onOpenAgent = { macId, agentKey -> onSelectAgent(macId, agentKey) },
            )
            selectedAgent != null -> AgentDetailScreen(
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

@Composable
private fun GlobalKeyedSessionMarkEditor(
    target: SessionMarkModalTarget,
    mac: com.naituw.humaninloop.engine.MacState?,
    markBook: com.naituw.humaninloop.protocol.MarkBook,
    backend: com.naituw.humaninloop.engine.RemoteBackend,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val (canEdit, disabledReason) = remember(mac) {
        AgentCapabilityGating.sessionMarkEditAvailability(mac)
    }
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
        editingEnabled = canEdit && !saving,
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
                } catch (err: Throwable) {
                    errorMessage = err.message ?: "Failed to save session mark."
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
                } catch (err: Throwable) {
                    errorMessage = err.message ?: "Failed to rename session."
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
                    containerColor = colors.danger,
                    contentColor = Color.White,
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
    AppTab.MACS -> stringResource(DesignR.string.macs)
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
