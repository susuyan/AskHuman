package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AdaptiveSplitLayout
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconBadge
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.SidebarRowSurface
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR

/** Internal detail pane target for [MacsScreen] adaptive navigation. */
sealed interface MacsDetailTarget {
    data class Mac(val macId: String) : MacsDetailTarget
    data object Traffic : MacsDetailTarget
    data object Settings : MacsDetailTarget
}

/**
 * Convenience overload accepting [AppStore] directly and collecting its live [EngineState].
 */
@Composable
fun MacsScreen(
    store: AppStore,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
    showInlineSettings: Boolean = true,
    onOpenMacDetail: ((String) -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onOpenTrafficDetail: (() -> Unit)? = null,
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
) {
    val snapshot by store.snapshot.collectAsState()
    MacsScreen(
        engine = snapshot.engine,
        backend = store.backend,
        settings = settings,
        callbacks = callbacks,
        modifier = modifier,
        showInlineSettings = showInlineSettings,
        onOpenMacDetail = onOpenMacDetail,
        onOpenSettings = onOpenSettings,
        onOpenTrafficDetail = onOpenTrafficDetail,
        diagnostics = diagnostics,
    )
}

/**
 * Macs & Settings tab root screen matching iOS `MacsScreen.swift`:
 * - Adaptive two-pane split layout on tablets/foldables (`>= 700.dp` Tiled, `600..699.dp`
 *   NarrowOverlay) and single-pane stack on phones.
 * - Paired Macs list with [DeviceIconBadge], display alias, live connection pill
 *   (Connected / Connecting / Offline / Slot Taken / Broker Refused / Updating), Away badge,
 *   pending request badge, and "+ Pair a Mac" CTA.
 * - Inline [TrafficSection] summary (auto-refreshing when traffic-capable Macs come online)
 *   plus drill-down to [TrafficDetailScreen].
 * - Combined inline [SettingsSections] matching the iOS Macs tab AND quick TopAppBar entry to
 *   dedicated [SettingsScreen].
 */
@Composable
fun MacsScreen(
    engine: EngineState,
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
    showInlineSettings: Boolean = true,
    onOpenMacDetail: ((String) -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onOpenTrafficDetail: (() -> Unit)? = null,
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
) {
    val scope = rememberCoroutineScope()
    var selectedTarget by remember { mutableStateOf<MacsDetailTarget?>(null) }
    var showOverlayList by remember { mutableStateOf(false) }
    var refreshingTraffic by remember { mutableStateOf(false) }

    // Clear opened Mac detail if that Mac is unpaired.
    val openedMacId = (selectedTarget as? MacsDetailTarget.Mac)?.macId
    LaunchedEffect(openedMacId, engine.macs) {
        if (openedMacId != null && engine.macs.none { it.id == openedMacId }) {
            selectedTarget = null
        }
    }

    // Ask online traffic-capable Macs for updated monthly records when opening or reconnecting.
    val onlineTrafficMacIds = remember(engine.macs) {
        engine.macs.filter { it.link == MacLink.ONLINE && it.caps.trafficUsage }.map { it.id }
    }
    LaunchedEffect(onlineTrafficMacIds) {
        if (onlineTrafficMacIds.isNotEmpty()) {
            runCatching { backend.refreshTraffic() }
        }
    }

    val triggerTrafficRefresh: () -> Unit = {
        if (!refreshingTraffic) {
            scope.launch {
                refreshingTraffic = true
                runCatching { backend.refreshTraffic() }
                refreshingTraffic = false
            }
        }
    }

    val openMac: (String) -> Unit = { macId ->
        if (onOpenMacDetail != null) {
            onOpenMacDetail(macId)
        } else {
            selectedTarget = MacsDetailTarget.Mac(macId)
            showOverlayList = false
        }
    }

    val openTraffic: () -> Unit = {
        if (onOpenTrafficDetail != null) {
            onOpenTrafficDetail()
        } else {
            selectedTarget = MacsDetailTarget.Traffic
            showOverlayList = false
        }
    }

    val openSettings: () -> Unit = {
        if (onOpenSettings != null) {
            onOpenSettings()
        } else {
            selectedTarget = MacsDetailTarget.Settings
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
            showInlineSettings = showInlineSettings,
            refreshingTraffic = refreshingTraffic,
            onRefreshTraffic = triggerTrafficRefresh,
            onSelectMac = openMac,
            onOpenTrafficDetail = openTraffic,
            onOpenSettings = openSettings,
            diagnostics = diagnostics,
        )
    }

    AdaptiveSplitLayout(
        hasList = true,
        hasSelection = selectedTarget != null,
        showOverlayList = showOverlayList,
        onDismissOverlayList = { showOverlayList = false },
        modifier = modifier,
        listPane = { listContent(true) },
        detailPane = {
            when (val target = selectedTarget) {
                is MacsDetailTarget.Mac -> MacDetailScreen(
                    macId = target.macId,
                    engine = engine,
                    backend = backend,
                    showBackButton = false,
                    protocolDetails = settings.protocolDetailsByMacId[target.macId],
                    backgroundServiceEnabled = settings.backgroundServiceEnabled,
                    onBack = { selectedTarget = null },
                    onUnpaired = { selectedTarget = null },
                )
                MacsDetailTarget.Traffic -> TrafficDetailScreen(
                    engine = engine,
                    backend = backend,
                    reminderStep = settings.trafficReminderStep,
                    onReminderStepChanged = callbacks.onTrafficReminderStepChanged,
                    trafficLedger = settings.trafficLedger,
                    onBack = { selectedTarget = null },
                )
                MacsDetailTarget.Settings -> SettingsScreen(
                    engine = engine,
                    backend = backend,
                    settings = settings,
                    callbacks = callbacks,
                    onBack = { selectedTarget = null },
                    diagnostics = diagnostics,
                )
                null -> EmptyStateView(
                    title = stringResource(DesignR.string.select_a_mac),
                    description = stringResource(DesignR.string.pick_one_from_the_list_to_see_how_it_is_doing_and_82370c),
                    icon = Icons.Rounded.Computer,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        compactStack = {
            when (val target = selectedTarget) {
                is MacsDetailTarget.Mac -> MacDetailScreen(
                    macId = target.macId,
                    engine = engine,
                    backend = backend,
                    showBackButton = true,
                    protocolDetails = settings.protocolDetailsByMacId[target.macId],
                    backgroundServiceEnabled = settings.backgroundServiceEnabled,
                    onBack = { selectedTarget = null },
                    onUnpaired = { selectedTarget = null },
                )
                MacsDetailTarget.Traffic -> TrafficDetailScreen(
                    engine = engine,
                    backend = backend,
                    reminderStep = settings.trafficReminderStep,
                    onReminderStepChanged = callbacks.onTrafficReminderStepChanged,
                    trafficLedger = settings.trafficLedger,
                    onBack = { selectedTarget = null },
                )
                MacsDetailTarget.Settings -> SettingsScreen(
                    engine = engine,
                    backend = backend,
                    settings = settings,
                    callbacks = callbacks,
                    onBack = { selectedTarget = null },
                    diagnostics = diagnostics,
                )
                null -> listContent(false)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MacsAndSettingsList(
    engine: EngineState,
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    selectedMacId: String?,
    showInlineSettings: Boolean,
    refreshingTraffic: Boolean,
    onRefreshTraffic: () -> Unit,
    onSelectMac: (String) -> Unit,
    onOpenTrafficDetail: () -> Unit,
    onOpenSettings: () -> Unit,
    diagnostics: AppDiagnostics,
) {
    val colors = AskHumanTheme.colors
    val hasActiveAway = engine.awayOverview.isGlobal || engine.awayOverview.sessionAway > 0

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .semantics { testTag = "macs-screen" },
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(DesignR.string.macs),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.semantics { testTag = "open-settings-button" },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.ms_settings),
                            tint = colors.accent,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.groupedBackground),
            )
        },
    ) { innerPadding ->
        ReadableWidthContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = AskHumanSpacing.pageMargin,
                    top = 8.dp,
                    end = AskHumanSpacing.pageMargin,
                    bottom = if (hasActiveAway) 112.dp else 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Paired Macs section
                item(key = "paired-macs") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(
                            title = stringResource(DesignR.string.paired_macs),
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
                                                showChevron = false,
                                            )
                                        }
                                    } else {
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                color = colors.separator,
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(start = 64.dp, end = 14.dp),
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectMac(mac.id) }
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                                .semantics { testTag = "mac-row-${mac.id}" },
                                        ) {
                                            MacListRowContent(
                                                mac = mac,
                                                phase = engine.phase,
                                                showChevron = true,
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                            }

                            // "+ Pair a Mac" CTA row
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                            ) {
                                Button(
                                    onClick = callbacks.onPairNewMac,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                        .semantics { testTag = "add-mac" },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddCircle,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text(text = stringResource(DesignR.string.pair_a_mac))
                                }
                            }
                        }

                        if (engine.macs.isEmpty()) {
                            Text(
                                text = stringResource(DesignR.string.no_mac_is_paired_yet),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                    }
                }

                // 2. Traffic summary & reminder step section
                item(key = "traffic") {
                    TrafficSection(
                        engine = engine,
                        reminderStep = settings.trafficReminderStep,
                        onReminderStepChanged = callbacks.onTrafficReminderStepChanged,
                        onRefreshTraffic = onRefreshTraffic,
                        trafficLedger = settings.trafficLedger,
                        refreshing = refreshingTraffic,
                        onOpenDetail = onOpenTrafficDetail,
                    )
                }

                // 3. Inline Settings sections (matches iOS MacsScreen tab layout) OR quick card entry
                if (showInlineSettings) {
                    item(key = "inline-settings") {
                        SettingsSections(
                            engine = engine,
                            backend = backend,
                            settings = settings,
                            callbacks = callbacks,
                            diagnostics = diagnostics,
                        )
                    }
                } else {
                    item(key = "settings-entry-card") {
                        AHCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                    .clickable(onClick = onOpenSettings)
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = stringResource(R.string.ms_settings),
                                    color = colors.heading,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = colors.secondaryForeground,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MacListRowContent(
    mac: MacState,
    phase: ConnectionPhase,
    showChevron: Boolean,
) {
    val colors = AskHumanTheme.colors
    val statusKind = resolveMacStatusPill(mac, phase)
    val isAway = mac.away?.global != null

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
        if (mac.pendingCount > 0) {
            Box(
                modifier = Modifier
                    .background(colors.accent.copy(alpha = 0.15f), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = mac.pendingCount.toString(),
                    color = colors.accent,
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
