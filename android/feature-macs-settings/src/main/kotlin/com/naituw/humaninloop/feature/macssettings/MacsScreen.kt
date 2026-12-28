package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AHRootTopHeader
import com.naituw.humaninloop.design.AdaptiveSplitLayout
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconBadge
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.LocalFloatingTabBarInset
import com.naituw.humaninloop.design.LocalIsSidebarOverlay
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.SidebarRowSurface
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.projectRequestPages
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR

/**
 * Detail pane destinations for [MacsScreen] adaptive navigation.
 *
 * Matches iOS `MacsScreen.swift`: app-wide settings live directly on the Macs tab rather than on
 * a duplicate pushed Settings screen, leaving only per-Mac detail and full traffic analytics as
 * secondary destinations.
 */
sealed interface MacsDetailTarget : java.io.Serializable {
    data class Mac(val macId: String) : MacsDetailTarget
    data object Traffic : MacsDetailTarget
}

internal fun pendingPageCounts(engine: EngineState): Map<String, Int> =
    engine.inbox.groupBy { it.macId to it.summary.project.key }.values
        .flatMap { projectRequestPages(it).rows }.groupingBy { it.anchor.macId }.eachCount()

/**
 * Convenience overload accepting [AppStore] directly and collecting its live [EngineState].
 */
@Composable
fun MacsScreen(
    store: AppStore,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
    selectedTarget: MacsDetailTarget? = null,
    onSelectTarget: ((MacsDetailTarget?) -> Unit)? = null,
    onOpenMacDetail: ((String) -> Unit)? = null,
    onOpenTrafficDetail: (() -> Unit)? = null,
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
) {
    val snapshot by store.snapshot.collectAsState()
    MacsScreen(
        engine = snapshot.engine,
        pendingPages = snapshot.unfilteredRows,
        backend = store.backend,
        settings = settings,
        callbacks = callbacks,
        modifier = modifier,
        selectedTarget = selectedTarget,
        onSelectTarget = onSelectTarget,
        onOpenMacDetail = onOpenMacDetail,
        onOpenTrafficDetail = onOpenTrafficDetail,
        diagnostics = diagnostics,
    )
}

/**
 * Unified Macs & Settings tab root screen faithfully matching iOS `MacsScreen.swift`:
 * - Adaptive two-pane split layout on tablets/foldables (`>= 700.dp` Tiled, `600..699.dp`
 *   NarrowOverlay) and single-pane stack on phones.
 * - Single non-duplicated vertical list in canonical iOS section order:
 *   Paired Macs (+ Pair a Mac), Background & Notifications, Appearance (Theme & Language),
 *   General (Auto-advance), Quick Replies, Device Identity, Developer (Demo & Developer Mode),
 *   compact Data Usage summary (drill-down to [TrafficDetailScreen]), and About / Forget All.
 */
@Composable
fun MacsScreen(
    engine: EngineState,
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
    selectedTarget: MacsDetailTarget? = null,
    onSelectTarget: ((MacsDetailTarget?) -> Unit)? = null,
    onOpenMacDetail: ((String) -> Unit)? = null,
    onOpenTrafficDetail: (() -> Unit)? = null,
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
    pendingPages: List<RequestPageRow>? = null,
    bottomInset: Dp = LocalFloatingTabBarInset.current,
    traffic: TrafficRefreshState = remember(backend) { TrafficRefreshState(settings.trafficLedger) },
) {
    val scope = rememberCoroutineScope()
    val pendingCounts = remember(pendingPages, engine.inbox) {
        pendingPages?.groupingBy { it.anchor.macId }?.eachCount() ?: pendingPageCounts(engine)
    }
    var internalTarget by remember { mutableStateOf<MacsDetailTarget?>(null) }
    val activeTarget = if (onSelectTarget != null) selectedTarget else internalTarget
    val setTarget: (MacsDetailTarget?) -> Unit = { next ->
        if (onSelectTarget != null) {
            onSelectTarget(next)
        } else {
            internalTarget = next
        }
    }

    var showOverlayList by remember { mutableStateOf(false) }

    // Clear opened Mac detail if that Mac is unpaired.
    val openedMacId = (activeTarget as? MacsDetailTarget.Mac)?.macId
    LaunchedEffect(openedMacId, engine.macs, engine.pairingsLoaded) {
        if ((engine.pairingsLoaded || engine.macs.isNotEmpty()) && openedMacId != null && engine.macs.none { it.id == openedMacId }) {
            setTarget(null)
        }
    }

    // Ask online traffic-capable Macs for updated monthly records when opening or reconnecting.
    val onlineTrafficMacIds = remember(engine.macs) {
        engine.macs.filter { it.link == MacLink.ONLINE && it.caps.trafficUsage }.map { it.id }
    }
    suspend fun refreshTraffic(manual: Boolean) {
        traffic.refresh(onlineTrafficMacIds, manual) {
            backend.refreshTraffic()
            if (settings.demoModeEnabled && onlineTrafficMacIds.isNotEmpty()) traffic.receivedUsage()
        }
    }

    LaunchedEffect(backend, onlineTrafficMacIds) { refreshTraffic(manual = false) }
    val triggerTrafficRefresh: () -> Unit = { scope.launch { refreshTraffic(manual = true) } }

    val openMac: (String) -> Unit = { macId ->
        if (onOpenMacDetail != null) {
            onOpenMacDetail(macId)
        } else {
            setTarget(MacsDetailTarget.Mac(macId))
            showOverlayList = false
        }
    }

    val openTraffic: () -> Unit = {
        if (onOpenTrafficDetail != null) {
            onOpenTrafficDetail()
        } else {
            setTarget(MacsDetailTarget.Traffic)
            showOverlayList = false
        }
    }

    val listContent: @Composable (Boolean) -> Unit = { isSplitPane ->
        MacsAndSettingsList(
            engine = engine,
            backend = backend,
            settings = settings,
            callbacks = callbacks,
            selectedMacId = if (isSplitPane) openedMacId else null,
            traffic = traffic,
            pendingCounts = pendingCounts,
            bottomInset = bottomInset,
            onRefreshTraffic = triggerTrafficRefresh,
            onSelectMac = openMac,
            onOpenTrafficDetail = openTraffic,
            diagnostics = diagnostics,
        )
    }

    val detailContent: @Composable (Boolean) -> Unit = { showBack ->
        when (val target = activeTarget) {
            is MacsDetailTarget.Mac -> key(target.macId) {
                MacDetailScreen(
                    macId = target.macId,
                    engine = engine,
                    backend = backend,
                    showBackButton = showBack,
                    protocolDetails = settings.protocolDetailsByMacId[target.macId],
                    backgroundServiceEnabled = settings.backgroundServiceEnabled,
                    keepaliveState = settings.keepaliveState,
                    pendingCount = pendingCounts[target.macId] ?: 0,
                    onOpenInbox = { callbacks.onOpenInbox(target.macId, it) },
                    bottomInset = bottomInset,
                    onBack = { setTarget(null) },
                )
            }
            MacsDetailTarget.Traffic -> TrafficDetailScreen(
                backend = backend,
                refreshState = traffic,
                onRefreshTraffic = triggerTrafficRefresh,
                reminderStep = settings.trafficReminderStep,
                onReminderStepChanged = callbacks.onTrafficReminderStepChanged,
                showBackButton = showBack,
                bottomInset = bottomInset,
                onBack = { setTarget(null) },
            )
            null -> EmptyStateView(
                title = stringResource(DesignR.string.select_a_computer),
                description = stringResource(DesignR.string.pick_one_from_the_list_to_see_how_it_is_doing_and_82370c),
                icon = Icons.Rounded.Computer,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    AdaptiveSplitLayout(
        hasList = true,
        hasSelection = activeTarget != null,
        showOverlayList = showOverlayList,
        onDismissOverlayList = { showOverlayList = false },
        modifier = modifier,
        listPane = { listContent(true) },
        detailPane = { detailContent(LocalIsSidebarOverlay.current) },
        compactStack = { if (activeTarget == null) listContent(false) else detailContent(true) },
    )
}

@Composable
private fun MacsAndSettingsList(
    engine: EngineState,
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    selectedMacId: String?,
    traffic: TrafficRefreshState,
    pendingCounts: Map<String, Int>,
    bottomInset: Dp,
    onRefreshTraffic: () -> Unit,
    onSelectMac: (String) -> Unit,
    onOpenTrafficDetail: () -> Unit,
    diagnostics: AppDiagnostics,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isScrolled = rememberIsHeaderScrolled(listState)
    val snackbar = remember { SnackbarHostState() }
    val latestReplies by rememberUpdatedState(settings.quickReplies)
    val removedMessage = stringResource(R.string.ms_reply_deleted)
    val undo = stringResource(DesignR.string.undo)

    // Hoisted above LazyColumn so dialogs and copy feedback never reset while scrolling.
    var editingQuickReplyIndex by remember { mutableStateOf<Int?>(null) }
    var showQuickReplyDialog by remember { mutableStateOf(false) }
    var quickReplyDraft by remember { mutableStateOf("") }
    var quickReplyError by remember { mutableStateOf<QuickReplyValidationError?>(null) }
    var confirmForgetAll by remember { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTag = "macs-screen" },
        containerColor = colors.groupedBackground,
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomInset)) },
        topBar = {
            AHRootTopHeader(
                title = stringResource(DesignR.string.computers),
                isScrolled = isScrolled,
            )
        },
    ) { innerPadding ->
        ReadableWidthContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = AskHumanSpacing.pageMargin,
                    top = 8.dp,
                    end = AskHumanSpacing.pageMargin,
                    bottom = innerPadding.calculateBottomPadding() + bottomInset + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Paired Macs section
                item(key = MacsTabSection.PAIRED_MACS.key) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(
                            title = stringResource(DesignR.string.paired_computers),
                            icon = Icons.Rounded.Computer,
                        )
                        AHCard(padding = 0.dp) {
                            if (engine.macs.isNotEmpty()) {
                                engine.macs.forEachIndexed { idx, mac ->
                                    if (selectedMacId != null) {
                                        SidebarRowSurface(
                                            selected = selectedMacId == mac.id,
                                            showsSeparator = idx < engine.macs.lastIndex,
                                            separatorLeadingOffset = 50.dp,
                                            onClick = { onSelectMac(mac.id) },
                                            modifier = Modifier.semantics { testTag = "mac-row-${mac.id}" },
                                        ) {
                                            MacListRowContent(
                                                mac = mac,
                                                phase = engine.phase,
                                                pendingCount = pendingCounts[mac.id] ?: 0,
                                                showChevron = false,
                                            )
                                        }
                                    } else {
                                        if (idx > 0) {
                                            AHInsetDivider(startIndent = 64.dp)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(role = Role.Button) { onSelectMac(mac.id) }
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                                .semantics { testTag = "mac-row-${mac.id}" },
                                        ) {
                                            MacListRowContent(
                                                mac = mac,
                                                phase = engine.phase,
                                                pendingCount = pendingCounts[mac.id] ?: 0,
                                                showChevron = true,
                                            )
                                        }
                                    }
                                }
                                AHInsetDivider(startIndent = 16.dp)
                            }

                            // Refined iOS-style inset accent action row for "+ Pair a Mac"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                    .clickable(role = Role.Button, onClick = callbacks.onPairNewMac)
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                                    .semantics { testTag = "add-mac" },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(colors.accent.copy(alpha = 0.14f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(DesignR.string.add_a_computer),
                                    color = colors.accent,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        if (engine.macs.isEmpty()) {
                            Text(
                                text = stringResource(DesignR.string.no_computer_is_paired_yet),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }

                // 2. Background & Notifications (matches iOS Notifications section position)
                item(key = MacsTabSection.BACKGROUND_NOTIFICATIONS.key) {
                    BackgroundNotificationsSettingsSection(
                        engine = engine,
                        settings = settings,
                        callbacks = callbacks,
                    )
                }

                // 3. Appearance (Theme & Language)
                item(key = MacsTabSection.APPEARANCE.key) {
                    AppearanceSettingsSection(
                        settings = settings,
                        callbacks = callbacks,
                    )
                }

                // 4. General (Auto-advance)
                item(key = MacsTabSection.GENERAL.key) {
                    GeneralSettingsSection(
                        settings = settings,
                        callbacks = callbacks,
                    )
                }

                // 5. Quick Replies
                item(key = MacsTabSection.QUICK_REPLIES.key) {
                    QuickRepliesSettingsSection(
                        settings = settings,
                        callbacks = callbacks,
                        onDeleteQuickReply = { index ->
                            val removed = settings.quickReplies[index]
                            callbacks.onQuickRepliesChanged(QuickReplyValidator.remove(settings.quickReplies, index))
                            snackbar.currentSnackbarData?.dismiss()
                            scope.launch {
                                val result = snackbar.showSnackbar(removedMessage, undo, duration = SnackbarDuration.Long)
                                if (result == SnackbarResult.ActionPerformed) {
                                    QuickReplyValidator.restore(latestReplies, index, removed)?.let(callbacks.onQuickRepliesChanged)
                                }
                            }
                        },
                        onAddQuickReply = {
                            editingQuickReplyIndex = null
                            quickReplyDraft = ""
                            quickReplyError = null
                            showQuickReplyDialog = true
                        },
                        onEditQuickReply = { index, current ->
                            editingQuickReplyIndex = index
                            quickReplyDraft = current
                            quickReplyError = null
                            showQuickReplyDialog = true
                        },
                    )
                }

                // 6. Device Identity (Display Name, Device Icon, Copyable Phone ID)
                item(key = MacsTabSection.DEVICE_IDENTITY.key) {
                    DeviceIdentitySettingsSection(
                        settings = settings,
                        callbacks = callbacks,
                        onCopiedFeedback = { message -> scope.launch { snackbar.showSnackbar(message) } },
                    )
                }

                // 7. Developer & Demo Mode (matches iOS Developer section position)
                item(key = MacsTabSection.DEVELOPER.key) {
                    DeveloperSettingsSection(
                        settings = settings,
                        callbacks = callbacks,
                    )
                }

                // 8. Compact Data Usage Summary & Reminders (matches iOS TrafficSection position)
                item(key = MacsTabSection.DATA_USAGE.key) {
                    TrafficSection(
                        engine = engine,
                        reminderStep = settings.trafficReminderStep,
                        onReminderStepChanged = callbacks.onTrafficReminderStepChanged,
                        onRefreshTraffic = onRefreshTraffic,
                        refreshState = traffic,
                        onOpenDetail = onOpenTrafficDetail,
                    )
                }

                // 9. About, Privacy, Diagnostics & Forget All (matches iOS About section position)
                item(key = MacsTabSection.ABOUT.key) {
                    AboutSettingsSection(
                        engine = engine,
                        settings = settings,
                        callbacks = callbacks,
                        diagnostics = diagnostics,
                        onRequestForgetAll = { confirmForgetAll = true },
                    )
                }
            }
        }
    }

    if (showQuickReplyDialog) {
        QuickReplyEditorDialog(
            editingIndex = editingQuickReplyIndex,
            draft = quickReplyDraft,
            error = quickReplyError,
            existingReplies = settings.quickReplies,
            onDraftChanged = { quickReplyDraft = it },
            onErrorChanged = { quickReplyError = it },
            onSaved = { nextList ->
                callbacks.onQuickRepliesChanged(nextList)
                showQuickReplyDialog = false
            },
            onDismiss = { showQuickReplyDialog = false },
        )
    }

    if (confirmForgetAll) {
        PairingRemovalDialog(
            title = stringResource(DesignR.string.forget_all_pairings_f5152a),
            message = stringResource(R.string.ms_forget_all_details),
            confirmLabel = stringResource(DesignR.string.forget_all_pairings),
            remove = { backend.forgetAll() },
            onRemoved = {
                confirmForgetAll = false
                callbacks.onForgotAll()
            },
            onDismiss = { confirmForgetAll = false },
        )
    }
}

@Composable
private fun MacListRowContent(
    mac: MacState,
    phase: ConnectionPhase,
    pendingCount: Int,
    showChevron: Boolean,
) {
    val colors = AskHumanTheme.colors
    val statusKind = resolveMacStatusPill(mac, phase)
    val isAway = mac.isGlobalAway

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DeviceIconBadge(deviceIcon = mac.effectiveIcon, size = 38.dp)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = mac.name,
                color = colors.heading,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            FlowChipRow(horizontalSpacing = 6.dp, verticalSpacing = 4.dp) {
                MacStatusPill(kind = statusKind)
                if (isAway) {
                    AHChip(
                        text = stringResource(DesignR.string.away),
                        icon = Icons.Rounded.DarkMode,
                        tint = colors.awayTint,
                    )
                }
            }
            if (mac.link != MacLink.ONLINE && mac.lastSeenAtMs != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.last_seen),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                    )
                    RelativeTimeText(
                        epochMillis = mac.lastSeenAtMs!!,
                        style = AskHumanTextStyles.caption2,
                    )
                }
            }
        }
        if (pendingCount > 0) {
            Box(
                modifier = Modifier
                    .background(colors.accent.copy(alpha = 0.15f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = pendingCount.toString(),
                    color = colors.link,
                    style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.secondaryForeground,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
