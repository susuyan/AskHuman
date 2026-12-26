package com.naituw.humaninloop.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.naituw.humaninloop.android.AndroidConnectivityMonitor
import com.naituw.humaninloop.android.AndroidKeystoreSecretStore
import com.naituw.humaninloop.app.locale.AppLocaleController
import com.naituw.humaninloop.app.locale.AppLocaleOption
import com.naituw.humaninloop.app.notifications.AskHumanNotificationManager
import com.naituw.humaninloop.app.notifications.NotificationHint
import com.naituw.humaninloop.app.service.AskHumanConnectionService
import com.naituw.humaninloop.app.service.ConnectionServiceBridge
import com.naituw.humaninloop.app.service.ConnectionServiceDelegate
import com.naituw.humaninloop.app.service.ConnectionServiceStatus
import com.naituw.humaninloop.design.ArrivalItem
import com.naituw.humaninloop.design.InAppBannerData
import com.naituw.humaninloop.design.InAppBannerKind
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.EngineConfig
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.PhoneEngine
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.TodosStore
import com.naituw.humaninloop.feature.macssettings.AppLanguageOption
import com.naituw.humaninloop.feature.macssettings.MacProtocolDetails
import com.naituw.humaninloop.feature.macssettings.MacsSettingsState
import com.naituw.humaninloop.feature.macssettings.NotificationPermissionState
import com.naituw.humaninloop.feature.macssettings.QuickReplyValidator
import com.naituw.humaninloop.feature.macssettings.ThemeMode
import com.naituw.humaninloop.mock.MockBackend
import com.naituw.humaninloop.mock.MockScenario
import com.naituw.humaninloop.protocol.AhJson
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.store.AppPreferences
import com.naituw.humaninloop.store.ClosedTrafficReminder
import com.naituw.humaninloop.store.LocalStore
import com.naituw.humaninloop.store.TrafficReminderStep
import com.naituw.humaninloop.store.Vault
import com.naituw.humaninloop.transport.HiveMqBrokerClient
import com.naituw.humaninloop.transport.TrafficObserver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** Whether the active backend is the live MQTT [PhoneEngine] or an in-memory [MockBackend]. */
sealed interface BackendMode {
    data object Live : BackendMode
    data class Demo(val scenario: MockScenario) : BackendMode

    val isDemo: Boolean get() = this is Demo
}

/** Active backend + store bundle replaced atomically whenever switching Live <-> Demo mode. */
data class ActiveSession(
    val mode: BackendMode,
    val backend: RemoteBackend,
    val appStore: AppStore,
    val todosStore: TodosStore,
    val scope: CoroutineScope,
    val liveEngine: PhoneEngine? = null,
    val mockBackend: MockBackend? = null,
)

/** Actionable foreground banner emitted by [AppContainer] for [InAppBanner]. */
data class BannerEvent(
    val data: InAppBannerData,
    val targetRequestCompositeId: String? = null,
    val targetAgentMacId: String? = null,
    val targetAgentKey: String? = null,
)

/**
 * Clean manual DI container owned by [AskHumanApplication]:
 * - Instantiates secure Keystore storage, Vault, LocalStore, HiveMQ MQTT client, connectivity monitor,
 *   notification manager, and locale controller.
 * - Manages Live ([PhoneEngine]) <-> Demo ([MockBackend]) switching cleanly at runtime.
 * - Bridges [ProcessLifecycleOwner] and [AskHumanConnectionService] (`ConnectionServiceDelegate`).
 */
class AppContainer(
    private val appContext: Context,
) : ConnectionServiceDelegate {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val uiPrefs = appContext.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)

    val secretStore: AndroidKeystoreSecretStore = AndroidKeystoreSecretStore(appContext)
    val vault: Vault = Vault(secretStore)
    val localStore: LocalStore = LocalStore(File(appContext.filesDir, "askhuman-store"))
    val notificationManager: AskHumanNotificationManager = AskHumanNotificationManager(appContext)
    val connectivityMonitor: AndroidConnectivityMonitor = AndroidConnectivityMonitor(appContext)

    val appVersion: String = runCatching {
        val pkg = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        pkg.versionName ?: "0.1.0"
    }.getOrDefault("0.1.0")

    val detectedDeviceIcon: DeviceIcon =
        if (appContext.resources.configuration.smallestScreenWidthDp >= 600) {
            DeviceIcon.ANDROID_TABLET
        } else {
            DeviceIcon.ANDROID
        }

    private val defaultDeviceName: String =
        vault.deviceName
            ?: listOfNotNull(
                Build.MANUFACTURER?.takeIf { it.isNotBlank() },
                Build.MODEL?.takeIf { it.isNotBlank() },
            ).joinToString(" ").trim().ifEmpty { "Android" }

    private val _preferences = MutableStateFlow(localStore.preferences())
    val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private val _autoAdvance = MutableStateFlow(uiPrefs.getBoolean(KEY_AUTO_ADVANCE, true))
    val autoAdvance: StateFlow<Boolean> = _autoAdvance.asStateFlow()

    private val _deviceName = MutableStateFlow(defaultDeviceName)
    val deviceName: StateFlow<String> = _deviceName.asStateFlow()

    private val _deviceIconOverride = MutableStateFlow(
        DeviceIcon.fromWireValue(uiPrefs.getString(KEY_DEVICE_ICON_OVERRIDE, null)),
    )
    val deviceIconOverride: StateFlow<DeviceIcon?> = _deviceIconOverride.asStateFlow()

    private val _quickReplies = MutableStateFlow(loadQuickReplies())
    val quickReplies: StateFlow<List<String>> = _quickReplies.asStateFlow()

    private val _notificationPermission = MutableStateFlow(readNotificationPermissionState())
    val notificationPermission: StateFlow<NotificationPermissionState> = _notificationPermission.asStateFlow()

    private val _reinstallLeftoverCount = MutableStateFlow(0)
    val reinstallLeftoverCount: StateFlow<Int> = _reinstallLeftoverCount.asStateFlow()

    private val _serviceStatus = MutableStateFlow(ConnectionServiceStatus())
    override val status: StateFlow<ConnectionServiceStatus> = _serviceStatus.asStateFlow()

    private val _bannerEvents = MutableSharedFlow<BannerEvent>(
        replay = 0,
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val bannerEvents: SharedFlow<BannerEvent> = _bannerEvents.asSharedFlow()

    private val _arrivals = MutableStateFlow<List<ArrivalItem>>(emptyList())
    val arrivals: StateFlow<List<ArrivalItem>> = _arrivals.asStateFlow()

    @Volatile
    private var uiForeground: Boolean = false

    @Volatile
    private var serviceActive: Boolean = false

    @Volatile
    private var activeTab: AppTab = AppTab.INBOX

    @Volatile
    private var activeRequestCompositeId: String? = null

    @Volatile
    private var activeAgentCompositeId: String? = null

    private val sessionLock = Any()
    private var sessionObserverJob: Job? = null
    private var sessionEventJob: Job? = null
    private var initialized: Boolean = false

    private val _activeSession = MutableStateFlow(createLiveSession())
    val activeSession: StateFlow<ActiveSession> = _activeSession.asStateFlow()

    private val processLifecycleObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) {
            setUiForeground(true)
        }

        override fun onStop(owner: LifecycleOwner) {
            setUiForeground(false)
        }
    }

    /** Initializes notifications, connectivity, lifecycle observers, and starts the active backend. */
    fun initialize() {
        if (initialized) return
        initialized = true

        notificationManager.ensureChannels()
        notificationManager.foregroundSuppressionHook = { hint: NotificationHint ->
            shouldSuppressForegroundNotification(
                uiForeground = uiForeground,
                viewingTab = activeTab,
                viewingRequestCompositeId = activeRequestCompositeId,
                viewingAgentCompositeId = activeAgentCompositeId,
                hint = hint,
            )
        }

        // Check for leftover pairings after reinstall (matching iOS `ah.hasLaunched`).
        val currentPrefs = localStore.preferences()
        if (!currentPrefs.hasLaunched) {
            val existingPairings = vault.pairings().size
            if (existingPairings > 0) {
                _reinstallLeftoverCount.value = existingPairings
            }
            updateLocalPreferences { it.copy(hasLaunched = true) }
        }

        // Sync stored language preference for API 26-32 synchronous Activity wrapping.
        uiPrefs.edit().putString(KEY_LANGUAGE, _preferences.value.language).apply()

        ConnectionServiceBridge.delegate = this
        connectivityMonitor.start()

        appScope.launch {
            connectivityMonitor.availability.collect { availability ->
                if (availability.generation > 0L) {
                    runCatching {
                        _activeSession.value.backend.handleNetworkPathChanged(
                            satisfied = availability.isConnected,
                            interfaceFingerprint = availability.interfaceFingerprint,
                        )
                    }
                }
            }
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(processLifecycleObserver)
        attachAndStartSession(_activeSession.value)
    }

    fun updateForegroundNavigationContext(
        tab: AppTab,
        viewingRequestCompositeId: String?,
        viewingAgentCompositeId: String?,
    ) {
        activeTab = tab
        activeRequestCompositeId = viewingRequestCompositeId
        activeAgentCompositeId = viewingAgentCompositeId
        _activeSession.value.appStore.setViewingRequest(viewingRequestCompositeId)
        if (viewingRequestCompositeId != null) {
            val sep = viewingRequestCompositeId.indexOf('|')
            if (sep > 0) {
                val macId = viewingRequestCompositeId.substring(0, sep)
                val reqId = viewingRequestCompositeId.substring(sep + 1)
                notificationManager.cancelForRequest(macId, reqId)
            }
        }
    }

    fun onActivityPaused() {
        appScope.launch {
            runCatching { _activeSession.value.backend.setInactive() }
        }
    }

    fun refreshNotificationPermission() {
        _notificationPermission.value = readNotificationPermissionState()
    }

    fun markLeftoverPairingsHandled() {
        _reinstallLeftoverCount.value = 0
    }

    fun dismissArrival(id: String) {
        _arrivals.value = _arrivals.value.filterNot { it.id == id }
    }

    /** Switches cleanly into Demo/Mock Mode for the requested [MockScenario]. */
    fun enterDemoMode(scenario: MockScenario = MockScenario.DEMO) {
        val current = _activeSession.value
        val existingMock = current.mockBackend
        if (current.mode is BackendMode.Demo && existingMock != null) {
            if (current.mode.scenario == scenario) return
            appScope.launch {
                runCatching { existingMock.reset(scenario) }
                _activeSession.value = current.copy(mode = BackendMode.Demo(scenario))
                runCatching { current.todosStore.refresh() }
            }
            return
        }
        val next = createDemoSession(scenario)
        switchSession(next)
    }

    /** Exits Demo Mode and returns cleanly to the live MQTT [PhoneEngine]. */
    fun exitDemoMode() {
        if (!_activeSession.value.mode.isDemo) return
        val next = createLiveSession()
        switchSession(next)
    }

    fun toggleDemoMode(enabled: Boolean) {
        if (enabled) enterDemoMode(MockScenario.DEMO) else exitDemoMode()
    }

    // ---- Preferences & Settings mutations ----

    fun setThemeMode(mode: ThemeMode) {
        updateLocalPreferences { it.copy(themeMode = mode.prefValue) }
    }

    fun setLanguage(option: AppLanguageOption) {
        val localeOpt = option.toAppLocaleOption()
        uiPrefs.edit().putString(KEY_LANGUAGE, localeOpt.prefValue).apply()
        updateLocalPreferences { it.copy(language = localeOpt.prefValue) }
        AppLocaleController.apply(appContext, localeOpt)
    }

    fun setAutoAdvance(enabled: Boolean) {
        _autoAdvance.value = enabled
        uiPrefs.edit().putBoolean(KEY_AUTO_ADVANCE, enabled).apply()
    }

    fun setBackgroundServiceEnabled(enabled: Boolean) {
        updateLocalPreferences { it.copy(backgroundServiceEnabled = enabled) }
        if (enabled) {
            reconcileBackgroundService()
        } else {
            AskHumanConnectionService.stop(appContext)
            onServiceStopped()
        }
    }

    fun setTrafficReminderStep(step: TrafficReminderStep) {
        updateLocalPreferences { it.copy(trafficReminderStepGb = step.gigabytes) }
    }

    fun dismissTrafficReminder(closed: ClosedTrafficReminder) {
        updateLocalPreferences { it.copy(closedTrafficReminder = closed.stored) }
    }

    fun setDeveloperMode(enabled: Boolean) {
        updateLocalPreferences { it.copy(developerMode = enabled) }
    }

    fun setQuickReplies(replies: List<String>) {
        val cleaned = QuickReplyValidator.sanitize(replies)
        _quickReplies.value = cleaned
        val encoded = AhJson.encodeToString(ListSerializer(String.serializer()), cleaned)
        uiPrefs.edit().putString(KEY_QUICK_REPLIES, encoded).apply()
    }

    fun setDeviceName(name: String) {
        val cleaned = name.trim().ifEmpty { defaultDeviceName }
        _deviceName.value = cleaned
        vault.deviceName = cleaned
        appScope.launch {
            runCatching { _activeSession.value.backend.setDeviceName(cleaned) }
        }
    }

    fun setDeviceIcon(icon: DeviceIcon?) {
        _deviceIconOverride.value = icon
        uiPrefs.edit().putString(KEY_DEVICE_ICON_OVERRIDE, icon?.wireValue).apply()
        val effectiveWire = (icon ?: detectedDeviceIcon).wireValue
        appScope.launch {
            runCatching { _activeSession.value.backend.setDeviceIcon(effectiveWire) }
        }
    }

    /** Builds the immutable [MacsSettingsState] consumed by `:feature-macs-settings`. */
    fun buildMacsSettingsState(
        session: ActiveSession,
        prefs: AppPreferences,
        autoAdvanceValue: Boolean,
        deviceNameValue: String,
        deviceIconValue: DeviceIcon?,
        quickRepliesValue: List<String>,
        notifPerm: NotificationPermissionState,
        themeOverride: ThemeMode? = null,
        devOverlayOverride: Boolean? = null,
    ): MacsSettingsState {
        val protocolDetails = if (session.mode is BackendMode.Live) {
            vault.pairings().associate { rec ->
                val meta = localStore.meta(rec.macId)
                rec.macId to MacProtocolDetails(
                    transport = vault.broker?.lastTransport,
                    lastEpoch = meta.lastEpoch ?: rec.lastEpoch,
                    lastRev = meta.lastRev ?: rec.lastRev,
                    lastMarksRev = rec.lastMarksRev,
                )
            }
        } else {
            emptyMap()
        }
        return MacsSettingsState(
            themeMode = themeOverride ?: ThemeMode.fromPreference(prefs.themeMode),
            language = AppLanguageOption.fromPreference(prefs.language),
            autoAdvance = autoAdvanceValue,
            backgroundServiceEnabled = prefs.backgroundServiceEnabled,
            notificationPermission = notifPerm,
            deviceName = deviceNameValue,
            deviceIconOverride = deviceIconValue,
            detectedDeviceIcon = detectedDeviceIcon,
            phoneId = vault.phoneId(),
            quickReplies = quickRepliesValue,
            trafficReminderStep = TrafficReminderStep.fromGigabytes(prefs.trafficReminderStepGb),
            trafficLedger = if (session.mode is BackendMode.Live) localStore.trafficLedger() else null,
            demoModeEnabled = session.mode.isDemo,
            developerModeEnabled = devOverlayOverride ?: prefs.developerMode,
            appVersion = appVersion,
            protocolDetailsByMacId = protocolDetails,
        )
    }

    // ---- ConnectionServiceDelegate ----

    override fun onServiceStarted() {
        serviceActive = true
        appScope.launch {
            runCatching { _activeSession.value.backend.setServiceActive(true) }
        }
    }

    override fun onServiceStopped() {
        serviceActive = false
        appScope.launch {
            runCatching { _activeSession.value.backend.setServiceActive(false) }
        }
    }

    override fun onDisconnectRequested() {
        serviceActive = false
        updateLocalPreferences { it.copy(backgroundServiceEnabled = false) }
        appScope.launch {
            runCatching { _activeSession.value.backend.setServiceActive(false) }
        }
    }

    // ---- Internal lifecycle & session orchestration ----

    private fun setUiForeground(foreground: Boolean) {
        uiForeground = foreground
        val session = _activeSession.value
        appScope.launch {
            runCatching { session.backend.setUiForeground(foreground) }
            if (foreground) {
                refreshNotificationPermission()
                reconcileBackgroundService()
            }
        }
    }

    private fun reconcileBackgroundService() {
        val session = _activeSession.value
        val shouldRun = !session.mode.isDemo &&
            _preferences.value.backgroundServiceEnabled &&
            session.backend.state.value.macs.isNotEmpty()
        if (shouldRun && uiForeground && !serviceActive) {
            AskHumanConnectionService.start(appContext)
        } else if (!shouldRun && serviceActive) {
            AskHumanConnectionService.stop(appContext)
        }
    }

    private fun createLiveSession(): ActiveSession {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val delegatingObserver = DelegatingTrafficObserver()
        val brokerClient = HiveMqBrokerClient(trafficObserver = delegatingObserver)
        val engine = PhoneEngine(
            vault = vault,
            localStore = localStore,
            brokerClient = brokerClient,
            scope = scope,
            initialConfig = EngineConfig(
                deviceName = _deviceName.value,
                deviceIcon = (_deviceIconOverride.value ?: detectedDeviceIcon).wireValue,
                platform = "android",
                appVersion = appVersion,
                bundleId = appContext.packageName,
            ),
        )
        delegatingObserver.target = engine.trafficObserver
        val appStore = AppStore(
            backend = engine,
            scope = scope,
            hasDraft = { item -> localStore.drafts.hasDraft(item.id) },
        )
        val todosStore = TodosStore(backend = engine, scope = scope)
        return ActiveSession(
            mode = BackendMode.Live,
            backend = engine,
            appStore = appStore,
            todosStore = todosStore,
            scope = scope,
            liveEngine = engine,
        )
    }

    private fun createDemoSession(scenario: MockScenario): ActiveSession {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val mockCache = File(appContext.cacheDir, "mock-session-${scenario.name.lowercase()}").apply { mkdirs() }
        val mock = MockBackend(
            initialScenario = scenario,
            scope = scope,
            latencyScale = 0.0,
            autoConfirmPairing = true,
            cacheDir = mockCache,
        )
        val appStore = AppStore(
            backend = mock,
            scope = scope,
            hasDraft = { item -> localStore.drafts.hasDraft(item.id) },
        )
        val todosStore = TodosStore(backend = mock, scope = scope)
        return ActiveSession(
            mode = BackendMode.Demo(scenario),
            backend = mock,
            appStore = appStore,
            todosStore = todosStore,
            scope = scope,
            mockBackend = mock,
        )
    }

    private fun switchSession(next: ActiveSession) {
        val previous: ActiveSession
        synchronized(sessionLock) {
            previous = _activeSession.value
            sessionObserverJob?.cancel()
            sessionEventJob?.cancel()
            _activeSession.value = next
        }
        _arrivals.value = emptyList()
        if (next.mode.isDemo && serviceActive) {
            AskHumanConnectionService.stop(appContext)
        }
        appScope.launch {
            runCatching { previous.liveEngine?.close() }
            runCatching { previous.mockBackend?.close() }
            previous.scope.cancel()
        }
        attachAndStartSession(next)
    }

    private fun attachAndStartSession(session: ActiveSession) {
        synchronized(sessionLock) {
            sessionObserverJob?.cancel()
            sessionEventJob?.cancel()

            sessionObserverJob = appScope.launch {
                session.backend.state.collect { engine ->
                    _serviceStatus.value = buildConnectionServiceStatus(engine)
                    reconcileBackgroundService()
                }
            }

            sessionEventJob = appScope.launch {
                session.backend.events.collect { event ->
                    handleEngineEvent(session, event)
                }
            }
        }

        appScope.launch {
            runCatching { session.backend.start() }
            runCatching { session.backend.setUiForeground(uiForeground) }
            runCatching { session.backend.setServiceActive(!session.mode.isDemo && serviceActive) }
            val net = connectivityMonitor.availability.value
            if (net.generation > 0L) {
                runCatching {
                    session.backend.handleNetworkPathChanged(net.isConnected, net.interfaceFingerprint)
                }
            }
            runCatching { session.todosStore.refresh() }
        }
    }

    private fun handleEngineEvent(session: ActiveSession, event: EngineEvent) {
        val engine = session.backend.state.value
        when (event) {
            is EngineEvent.RequestArrived -> {
                val item = engine.inbox.firstOrNull {
                    it.macId == event.macId && it.requestId == event.requestId
                } ?: return
                val plain = buildNotificationPlainForRequest(item)
                val badge = engine.inbox.count { it.unread }
                // Post local notification when backgrounded (or foregroundSuppressionHook allows).
                if (!uiForeground || event.inBackgroundService) {
                    notificationManager.notifyPlain(
                        macId = event.macId,
                        plain = plain,
                        agentKey = item.view?.agentKey,
                        inboxBadgeCount = badge,
                    )
                } else {
                    // Foreground visual feedback: arrival fly-in + InAppBanner if not already viewing it.
                    if (!event.glowOnly) {
                        val arrival = ArrivalItem(
                            id = item.id,
                            agentKind = item.summary.agent.kind,
                        )
                        _arrivals.value = (_arrivals.value.filterNot { it.id == arrival.id } + arrival).takeLast(4)
                    }
                    if (activeRequestCompositeId != item.id && activeTab != AppTab.INBOX) {
                        _bannerEvents.tryEmit(
                            BannerEvent(
                                data = InAppBannerData(
                                    id = "req-${item.id}",
                                    kind = InAppBannerKind.Request,
                                    title = item.displayTitle,
                                    subtitle = plain.text.ifEmpty { item.summary.project.name },
                                ),
                                targetRequestCompositeId = item.id,
                            ),
                        )
                    }
                }
            }
            is EngineEvent.RequestFinished -> {
                notificationManager.cancelForRequest(event.macId, event.requestId)
            }
            is EngineEvent.MacUnpaired -> {
                notificationManager.cancelForMac(event.macId)
            }
            is EngineEvent.FollowEventReceived -> {
                val macName = engine.macs.firstOrNull { it.id == event.macId }?.name.orEmpty()
                val agent = engine.agent(event.macId, event.event.agentKey)
                val plain = buildNotificationPlainForFollow(
                    macName = macName,
                    event = event.event,
                    agentLabel = agent?.view?.kindLabel.orEmpty(),
                )
                if (!uiForeground || event.inBackgroundService) {
                    notificationManager.notifyPlain(
                        macId = event.macId,
                        plain = plain,
                        agentKey = event.event.agentKey,
                        inboxBadgeCount = engine.inbox.count { it.unread },
                    )
                } else {
                    val compositeAgent = AgentItem.key(event.macId, event.event.agentKey)
                    if (activeAgentCompositeId != compositeAgent) {
                        val bannerKind = when (event.event.kind) {
                            "done", "completed" -> InAppBannerKind.AgentDone
                            "waiting" -> InAppBannerKind.AgentWaiting
                            "failed", "error" -> InAppBannerKind.AgentFailed
                            "incomplete" -> InAppBannerKind.AgentIncomplete
                            else -> InAppBannerKind.Info
                        }
                        _bannerEvents.tryEmit(
                            BannerEvent(
                                data = InAppBannerData(
                                    id = "follow-${event.macId}-${event.event.agentKey}-${System.currentTimeMillis()}",
                                    kind = bannerKind,
                                    title = event.event.title.ifBlank {
                                        agent?.view?.title?.ifBlank { agent.view.kindLabel } ?: event.event.project
                                    },
                                    subtitle = event.event.preview.ifBlank { event.event.project },
                                ),
                                targetAgentMacId = event.macId,
                                targetAgentKey = event.event.agentKey,
                            ),
                        )
                    }
                }
            }
            else -> Unit
        }
    }

    private fun updateLocalPreferences(transform: (AppPreferences) -> AppPreferences) {
        val updated = localStore.updatePreferences(transform)
        _preferences.value = updated
    }

    private fun loadQuickReplies(): List<String> {
        val raw = uiPrefs.getString(KEY_QUICK_REPLIES, null) ?: return emptyList()
        val parsed = runCatching {
            AhJson.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrDefault(emptyList())
        return QuickReplyValidator.sanitize(parsed)
    }

    private fun readNotificationPermissionState(): NotificationPermissionState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return if (notificationManager.canPostNotifications()) {
                NotificationPermissionState.GRANTED
            } else {
                NotificationPermissionState.DENIED
            }
        }
        val granted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        return if (granted) NotificationPermissionState.GRANTED else NotificationPermissionState.NOT_DETERMINED
    }

    companion object {
        const val UI_PREFS_NAME = "askhuman_ui_prefs"
        const val KEY_LANGUAGE = "language"
        private const val KEY_AUTO_ADVANCE = "auto_advance"
        private const val KEY_DEVICE_ICON_OVERRIDE = "device_icon_override"
        private const val KEY_QUICK_REPLIES = "quick_replies"

        /** Synchronous locale lookup used by [MainActivity.attachBaseContext] on API 26-32. */
        fun readStoredLocaleSync(context: Context): AppLocaleOption {
            val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            return AppLocaleOption.fromPreference(prefs.getString(KEY_LANGUAGE, null))
        }
    }
}

private class DelegatingTrafficObserver : TrafficObserver {
    @Volatile
    var target: TrafficObserver = TrafficObserver.NoOp

    override fun onBytesSent(topic: String, payloadBytes: Int, wireBytes: Int, confirmed: Boolean) {
        target.onBytesSent(topic, payloadBytes, wireBytes, confirmed)
    }

    override fun onBytesReceived(topic: String, payloadBytes: Int, wireBytes: Int, retained: Boolean) {
        target.onBytesReceived(topic, payloadBytes, wireBytes, retained)
    }
}
