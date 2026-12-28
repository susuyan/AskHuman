package com.naituw.humaninloop.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AHRootTopHeader
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.LocalFloatingTabBarInset
import com.naituw.humaninloop.design.LocalIsSidebarOverlay
import com.naituw.humaninloop.design.NoticeBanner
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.design.computeContentBottomClearanceDp
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.InboxFilter
import com.naituw.humaninloop.engine.InboxGroup
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.InboxTypeFilter
import com.naituw.humaninloop.engine.ListReadiness
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import com.naituw.humaninloop.engine.SubmissionKey
import com.naituw.humaninloop.engine.SubmissionVerdict
import com.naituw.humaninloop.engine.SyncStatus
import com.naituw.humaninloop.protocol.AnswerItem
import com.naituw.humaninloop.protocol.AnswerSubmit
import com.naituw.humaninloop.store.ClosedTrafficReminder
import com.naituw.humaninloop.store.TrafficReminderStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Primary Inbox screen owning:
 * - Onboarding state when no Mac is paired (with `"Pair a Mac"` + `"Try Demo Mode"`)
 * - Top bar with 0.6s-debounced [SyncTitle], Type/Mac [InboxFilterMenu], [AwayToolbarButton], and Pair button
 * - Stacked contextual [InboxConnectionNotices] (broker refused, 10s trouble, 80%/100% traffic reminder,
 *   clock skew, per-Mac offline) + reinstall leftover-pairings alert dialog
 * - Breathing [SkeletonRows] + 15s slow-Mac waiting state + clean [EmptyStateView]
 * - `(project, mac)` grouped list with Session Page Folding, trailing swipe actions, pull-to-refresh,
 *   and tablet sidebar selection highlight
 * - Modal [PairingSheet] and [AwayStartSheet] + bottom [InboxAwayStrip]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    store: AppStore,
    onSelectRequest: (String) -> Unit,
    onOpenMacs: () -> Unit,
    onOpenTraffic: () -> Unit,
    modifier: Modifier = Modifier,
    onStartDemoMode: (() -> Unit)? = null,
    selectedRowId: String? = null,
    isSidebarMode: Boolean = false,
    trafficReminderStep: TrafficReminderStep = TrafficReminderStep.STANDARD,
    closedTrafficReminder: ClosedTrafficReminder? = null,
    onDismissTrafficReminder: ((ClosedTrafficReminder) -> Unit)? = null,
    reinstallLeftoverCount: Int = 0,
    onKeepLeftoverPairings: (() -> Unit)? = null,
    onRemoveLeftoverPairings: (() -> Unit)? = null,
    onEditSessionMark: ((InboxItem) -> Unit)? = null,
    onClearSessionMark: ((InboxItem) -> Unit)? = null,
    onRequestPairMac: (() -> Unit)? = null,
    showAwayStrip: Boolean = true,
) {
    val snapshot by store.snapshot.collectAsState()
    val engine = snapshot.engine
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()

    var showPairingSheet by remember { mutableStateOf(false) }
    var showAwaySheet by remember { mutableStateOf(false) }
    var localClosedTraffic by remember { mutableStateOf(closedTrafficReminder) }
    val context = LocalContext.current
    var batch by remember { mutableStateOf<RequestPageRow?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf(false) }
    var removalError by remember { mutableStateOf<String?>(null) }
    var leftoverDismissedLocally by remember { mutableStateOf(false) }
    val openPairing: () -> Unit = {
        if (onRequestPairMac != null) {
            onRequestPairMac()
        } else {
            showPairingSheet = true
        }
    }

    LaunchedEffect(closedTrafficReminder) {
        if (closedTrafficReminder != null) {
            localClosedTraffic = closedTrafficReminder
        }
    }

    val effectiveClosedTraffic = closedTrafficReminder ?: localClosedTraffic
    val hasPairedMacs = engine.macs.isNotEmpty()
    val away = engine.awayOverview
    val listState = rememberLazyListState()
    val isListScrolled = rememberIsHeaderScrolled(listState)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            AHRootTopHeader(
                title = stringResource(DesignR.string.inbox),
                isScrolled = hasPairedMacs && isListScrolled,
                syncState = if (hasPairedMacs) mapSyncStatus(engine.syncStatus) else null,
                actions = {
                    if (hasPairedMacs) {
                        InboxFilterMenu(
                            filter = snapshot.filter,
                            macs = engine.macs,
                            onSelectFilter = { store.setFilter(it) },
                        )
                    }
                    if (hasPairedMacs && (away.canStart || away.isGlobal)) {
                        AwayToolbarButton(
                            away = away,
                            backend = store.backend,
                            onOpenStartSheet = { showAwaySheet = true },
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
        ) {
            if (!hasPairedMacs) {
                OnboardingScreen(
                    onPairMac = openPairing,
                    onStartDemoMode = onStartDemoMode,
                )
            } else {
                InboxListContent(
                    snapshot = snapshot,
                    listState = listState,
                    selectedRowId = selectedRowId,
                    isSidebarMode = isSidebarMode,
                    navBarBottomPadding = innerPadding.calculateBottomPadding(),
                    trafficReminderStep = trafficReminderStep,
                    closedTrafficReminder = effectiveClosedTraffic,
                    onRefresh = {
                        try {
                            store.backend.refresh()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            actionError = error.localizedMessage ?: context.getString(DesignR.string.failed)
                        }
                    },
                    onSelectRequest = onSelectRequest,
                    onClearFilter = { store.setFilter(InboxFilter()) },
                    onOpenMacs = onOpenMacs,
                    onOpenTraffic = onOpenTraffic,
                    onDismissTrafficReminder = { closed ->
                        localClosedTraffic = closed
                        onDismissTrafficReminder?.invoke(closed)
                    },
                    onRemoveForNow = { row ->
                        scope.launch {
                            for (member in row.members) {
                                runCatching {
                                    store.backend.removeRequestForNow(member.macId, member.requestId)
                                }.onFailure {
                                    if (it is CancellationException) throw it
                                    actionError = it.message ?: context.getString(DesignR.string.failed)
                                }
                            }
                        }
                    },
                    onMarkAllReceived = { batch = it },
                    onEditSessionMark = onEditSessionMark,
                    onClearSessionMark = onClearSessionMark,
                )

                if (showAwayStrip) {
                    InboxAwayStrip(
                        away = away,
                        backend = store.backend,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    if (onRequestPairMac == null && (showPairingSheet || engine.pairing != null)) {
        PairingSheet(
            pairing = engine.pairing,
            brokerHost = engine.brokerHost,
            backend = store.backend,
            onDismiss = { showPairingSheet = false },
            onOpenMacs = onOpenMacs,
        )
    }

    if (showAwaySheet) {
        AwayStartSheet(
            away = away,
            backend = store.backend,
            onDismiss = { showAwaySheet = false },
        )
    }

    batch?.let { row ->
        AlertDialog(
            onDismissRequest = { batch = null },
            title = { Text(stringResource(R.string.inbox_batch_confirm, row.count)) },
            confirmButton = {
                TextButton(onClick = {
                    batch = null
                    scope.launch {
                        try {
                            receiveBatch(store, row, context.getString(R.string.inbox_batch_changed))
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            actionError = error.message ?: context.getString(DesignR.string.failed)
                        }
                    }
                }) { Text(stringResource(DesignR.string.all_received)) }
            },
            dismissButton = {
                TextButton(onClick = { batch = null }) { Text(stringResource(DesignR.string.cancel)) }
            },
        )
    }
    actionError?.let { message ->
        AlertDialog(
            onDismissRequest = { actionError = null },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { actionError = null }) { Text(stringResource(DesignR.string.ok)) } },
        )
    }

    if (reinstallLeftoverCount > 0 && !leftoverDismissedLocally) {
        LeftoverPairingsDialog(
            pairingCount = reinstallLeftoverCount,
            removing = removing,
            error = removalError,
            onKeep = {
                leftoverDismissedLocally = true
                onKeepLeftoverPairings?.invoke()
            },
            onRemove = {
                removing = true
                removalError = null
                scope.launch {
                    try {
                        store.backend.forgetAll()
                        leftoverDismissedLocally = true
                        onRemoveLeftoverPairings?.invoke()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        removalError = error.message ?: context.getString(DesignR.string.failed)
                    } finally {
                        removing = false
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InboxListContent(
    snapshot: AppUiSnapshot,
    listState: LazyListState,
    selectedRowId: String?,
    isSidebarMode: Boolean,
    navBarBottomPadding: Dp,
    trafficReminderStep: TrafficReminderStep,
    closedTrafficReminder: ClosedTrafficReminder?,
    onRefresh: suspend () -> Unit,
    onSelectRequest: (String) -> Unit,
    onClearFilter: () -> Unit,
    onOpenMacs: () -> Unit,
    onOpenTraffic: () -> Unit,
    onDismissTrafficReminder: (ClosedTrafficReminder) -> Unit,
    onRemoveForNow: (RequestPageRow) -> Unit,
    onMarkAllReceived: (RequestPageRow) -> Unit,
    onEditSessionMark: ((InboxItem) -> Unit)?,
    onClearSessionMark: ((InboxItem) -> Unit)?,
) {
    val engine = snapshot.engine
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var brokerTrouble by remember { mutableStateOf(false) }
    var loadingTooLong by remember { mutableStateOf(false) }

    val isReconnecting = engine.syncStatus == SyncStatus.RECONNECTING
    LaunchedEffect(isReconnecting) {
        if (!isReconnecting) {
            brokerTrouble = false
        } else {
            delay(BROKER_TROUBLE_DELAY_MS)
            brokerTrouble = true
        }
    }

    val readiness = engine.listReadiness
    LaunchedEffect(readiness) {
        if (readiness != ListReadiness.LOADING) {
            loadingTooLong = false
        } else {
            delay(LOADING_TOO_LONG_DELAY_MS)
            loadingTooLong = true
        }
    }

    val notices = remember(engine, brokerTrouble, trafficReminderStep, closedTrafficReminder) {
        buildInboxNotices(
            engine = engine,
            brokerTrouble = brokerTrouble,
            trafficStep = trafficReminderStep,
            closedTrafficReminder = closedTrafficReminder,
        )
    }

    val filter = snapshot.filter
    val filterActive = filter.isActive()
    val groups = snapshot.groups
    val floatingBarInset = LocalFloatingTabBarInset.current
    val bottomInset = navBarBottomPadding + computeContentBottomClearanceDp(
        floatingBarInsetDp = floatingBarInset.value,
        awayStripVisible = engine.awayOverview.isGlobal,
        extraPaddingDp = 20f,
    ).dp

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            if (isRefreshing) return@PullToRefreshBox
            isRefreshing = true
            scope.launch {
                try {
                    onRefresh()
                } finally {
                    isRefreshing = false
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTag = "inbox-list" },
            contentPadding = PaddingValues(top = 6.dp, bottom = bottomInset),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (filterActive) {
                item(key = "filter-note") {
                    InboxFilterNoteBanner(
                        filter = filter,
                        macs = engine.macs,
                        onClear = onClearFilter,
                        modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin),
                    )
                }
            }

            if (notices.isNotEmpty()) {
                item(key = "connection-notices") {
                    InboxConnectionNotices(
                        notices = notices,
                        onOpenMacs = onOpenMacs,
                        onOpenTraffic = onOpenTraffic,
                        onDismissTrafficReminder = onDismissTrafficReminder,
                        modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin),
                    )
                }
            }

            if (groups.isEmpty() && readiness == ListReadiness.LOADING && !loadingTooLong) {
                item(key = "loading-skeleton") {
                    SkeletonRows(
                        count = 3,
                        showHeader = true,
                        modifier = Modifier
                            .padding(horizontal = AskHumanSpacing.pageMargin)
                            .semantics { testTag = "loading-placeholder" },
                    )
                }
            }

            for (group in groups) {
                item(key = "header-${group.id}") {
                    InboxSectionHeader(
                        group = group,
                        showMac = engine.macs.size > 1,
                    )
                }
                if (isSidebarMode) {
                    itemsIndexed(
                        items = group.rows,
                        key = { _, row -> "row-${group.id}-${row.id}" },
                    ) { index, row ->
                        val isSelected = isRowSelected(row, selectedRowId)
                        val nextSelected = index + 1 < group.rows.size &&
                            isRowSelected(group.rows[index + 1], selectedRowId)
                        val showsSeparator = index + 1 < group.rows.size && !isSelected && !nextSelected
                        SwipeableInboxRow(
                            row = row,
                            mark = resolveSessionMark(engine, row.displayed),
                            swipeAction = snapshot.swipeActionFor(row),
                            onClick = { onSelectRequest(row.id) },
                            onRemoveForNow = onRemoveForNow,
                            onMarkAllReceived = onMarkAllReceived,
                            selected = isSelected,
                            isSidebarMode = true,
                            showsSeparator = showsSeparator,
                            onEditMark = onEditSessionMark,
                            onClearMark = onClearSessionMark,
                        )
                    }
                } else {
                    item(key = "group-card-${group.id}") {
                        InboxGroupCard(
                            group = group,
                            snapshot = snapshot,
                            onSelectRequest = onSelectRequest,
                            onRemoveForNow = onRemoveForNow,
                            onMarkAllReceived = onMarkAllReceived,
                            onEditSessionMark = onEditSessionMark,
                            onClearSessionMark = onClearSessionMark,
                        )
                    }
                }
            }

            if (groups.isEmpty() && (readiness != ListReadiness.LOADING || loadingTooLong)) {
                item(key = "inbox-empty") {
                    InboxEmptyState(
                        readiness = readiness,
                        loadingTooLong = loadingTooLong,
                        filterActive = filterActive,
                        totalUnfilteredRows = snapshot.totalPendingPageCount,
                        onClearFilter = onClearFilter,
                        modifier = Modifier.fillParentMaxHeight(0.75f),
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxGroupCard(
    group: InboxGroup,
    snapshot: AppUiSnapshot,
    onSelectRequest: (String) -> Unit,
    onRemoveForNow: (RequestPageRow) -> Unit,
    onMarkAllReceived: (RequestPageRow) -> Unit,
    onEditSessionMark: ((InboxItem) -> Unit)?,
    onClearSessionMark: ((InboxItem) -> Unit)?,
) {
    val engine = snapshot.engine
    AHCard(
        modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin),
        padding = 0.dp,
    ) {
        group.rows.forEachIndexed { index, row ->
            if (index > 0) {
                AHInsetDivider(startIndent = 64.dp)
            }
            SwipeableInboxRow(
                row = row,
                mark = resolveSessionMark(engine, row.displayed),
                swipeAction = snapshot.swipeActionFor(row),
                onClick = { onSelectRequest(row.id) },
                onRemoveForNow = onRemoveForNow,
                onMarkAllReceived = onMarkAllReceived,
                isSidebarMode = false,
                onEditMark = onEditSessionMark,
                onClearMark = onClearSessionMark,
            )
        }
    }
}

@Composable
private fun InboxSectionHeader(
    group: InboxGroup,
    showMac: Boolean,
) {
    val colors = AskHumanTheme.colors
    val projectTitle = group.projectName.ifBlank { stringResource(DesignR.string.no_project) }
    val title = if (showMac && group.macName.isNotBlank()) {
        "$projectTitle · ${group.macName}"
    } else {
        projectTitle
    }
    SectionHeader(
        title = title,
        icon = Icons.Rounded.Folder,
        tint = colors.secondaryForeground,
    )
}

/**
 * Stacked contextual notices displayed above the Inbox list.
 */
@Composable
fun InboxConnectionNotices(
    notices: List<InboxNotice>,
    onOpenMacs: () -> Unit,
    onOpenTraffic: () -> Unit,
    onDismissTrafficReminder: (ClosedTrafficReminder) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (notice in notices) {
            when (notice) {
                InboxNotice.BrokerRefused -> NoticeBanner(
                    id = notice.id,
                    text = stringResource(DesignR.string.the_broker_refused_the_connection_its_settings_may_636610),
                    icon = Icons.Rounded.Error,
                    tint = colors.danger,
                    modifier = Modifier.clickable(onClick = onOpenMacs),
                )
                InboxNotice.BrokerTrouble -> NoticeBanner(
                    id = notice.id,
                    text = stringResource(DesignR.string.cant_reach_the_broker_so_this_may_be_out_of_date_eecd29),
                    icon = Icons.Rounded.WifiOff,
                    tint = colors.secondaryForeground,
                )
                is InboxNotice.MonthlyTrafficReminder -> NoticeBanner(
                    id = notice.id,
                    text = if (notice.reminder.reached) {
                        stringResource(
                            DesignR.string.this_months_data_use_is_over_arg_gb,
                            notice.reminder.gigabytes,
                        )
                    } else {
                        stringResource(
                            DesignR.string.this_months_data_use_is_close_to_arg_gb,
                            notice.reminder.gigabytes,
                        )
                    },
                    icon = Icons.Rounded.Speed,
                    tint = if (notice.reminder.reached) colors.warning else colors.secondaryForeground,
                    onClose = {
                        onDismissTrafficReminder(
                            ClosedTrafficReminder(
                                month = notice.month,
                                gigabytes = notice.reminder.gigabytes,
                            ),
                        )
                    },
                    modifier = Modifier.clickable(onClick = onOpenTraffic),
                )
                InboxNotice.ClockSkew -> NoticeBanner(
                    id = notice.id,
                    text = stringResource(DesignR.string.the_clocks_on_this_device_and_a_paired_computer_835b95),
                    icon = Icons.Rounded.Schedule,
                    tint = colors.warning,
                )
                is InboxNotice.MacOffline -> NoticeBanner(
                    id = notice.id,
                    text = stringResource(
                        DesignR.string.arg_is_offline_its_requests_cannot_be_answered_c32637,
                        notice.macName,
                    ),
                    icon = Icons.Rounded.DesktopAccessDisabled,
                    tint = colors.secondaryForeground,
                    modifier = Modifier.clickable(onClick = onOpenMacs),
                )
            }
        }
    }
}

/**
 * Type and per-Mac filter dropdown menu in the Inbox top bar.
 */
@Composable
fun InboxFilterMenu(
    filter: InboxFilter,
    macs: List<MacState>,
    onSelectFilter: (InboxFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val active = filter.isActive()
    val filterLabel = stringResource(DesignR.string.filter)

    Box(modifier = modifier) {
        AHGlassIconButton(
            icon = if (active) Icons.Rounded.FilterList else Icons.Outlined.FilterList,
            contentDescription = filterLabel,
            onClick = { expanded = true },
            active = active,
            modifier = Modifier.semantics { testTag = "filter-menu" },
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            val typeItems = listOf(
                Triple(InboxTypeFilter.ALL, stringResource(DesignR.string.all), Icons.Rounded.Inbox),
                Triple(InboxTypeFilter.QUESTIONS, stringResource(DesignR.string.questions), Icons.Rounded.QuestionAnswer),
                Triple(InboxTypeFilter.CONFIRMATIONS, stringResource(DesignR.string.confirmations), Icons.Rounded.VerifiedUser),
                Triple(InboxTypeFilter.NOTES, stringResource(R.string.inbox_filter_notes), Icons.Rounded.MailOutline),
            )
            for ((type, label, icon) in typeItems) {
                val selected = filter.type == type
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) colors.accent else colors.secondaryForeground,
                        )
                    },
                    trailingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectFilter(filter.copy(type = type))
                    },
                )
            }

            if (macs.size > 1) {
                HorizontalDivider(color = colors.separator)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(DesignR.string.all),
                            fontWeight = if (filter.macId == null) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = if (filter.macId == null) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.accent,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelectFilter(filter.copy(macId = null))
                    },
                )
                for (mac in macs) {
                    val selected = filter.macId == mac.id
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = mac.name,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = DeviceIconRegistry.iconFor(mac.effectiveIcon),
                                contentDescription = null,
                                tint = if (selected) colors.accent else colors.secondaryForeground,
                            )
                        },
                        trailingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = colors.accent,
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelectFilter(filter.copy(macId = if (selected) null else mac.id))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun InboxFilterNoteBanner(
    filter: InboxFilter,
    macs: List<MacState>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val filterSummary = buildFilterSummary(filter = filter, macs = macs)
    AHCard(modifier = modifier, padding = 10.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.FilterList,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(DesignR.string.filtered_arg, filterSummary),
                color = colors.foreground,
                style = AskHumanTextStyles.subheadline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { testTag = "filter-note" },
            )
            TextButton(
                onClick = onClear,
                modifier = Modifier.semantics { testTag = "filter-clear" },
            ) {
                Text(
                    text = stringResource(DesignR.string.clear),
                    color = colors.accent,
                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun InboxEmptyState(
    readiness: ListReadiness,
    loadingTooLong: Boolean,
    filterActive: Boolean,
    totalUnfilteredRows: Int,
    onClearFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        when {
            readiness == ListReadiness.LOADING && loadingTooLong -> EmptyStateView(
                title = stringResource(DesignR.string.waiting_for_your_computer),
                description = stringResource(DesignR.string.it_has_not_answered_yet_pull_down_to_try_again),
                icon = Icons.Rounded.HourglassEmpty,
                iconTint = colors.secondaryForeground,
            )
            readiness == ListReadiness.UNREACHABLE -> EmptyStateView(
                title = stringResource(DesignR.string.your_computers_are_not_reachable),
                description = stringResource(DesignR.string.requests_show_up_here_as_soon_as_a_computer_is_c0e0a8),
                icon = Icons.Rounded.DesktopAccessDisabled,
                iconTint = colors.secondaryForeground,
            )
            filterActive -> EmptyStateView(
                title = stringResource(DesignR.string.no_matching_requests),
                description = if (totalUnfilteredRows > 0) {
                    pluralStringResource(
                        DesignR.plurals.arg_pending_requests_hidden_by_the_current_filter,
                        totalUnfilteredRows,
                        totalUnfilteredRows,
                    )
                } else {
                    stringResource(DesignR.string.change_the_filter_to_see_the_others)
                },
                icon = Icons.Rounded.FilterList,
                iconTint = colors.accent,
                actions = {
                    Button(
                        onClick = onClearFilter,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(stringResource(DesignR.string.show_all))
                    }
                },
            )
            else -> EmptyStateView(
                title = stringResource(DesignR.string.all_caught_up),
                description = stringResource(DesignR.string.nothing_is_waiting_for_your_answer),
                icon = Icons.Rounded.CheckCircle,
                iconTint = colors.success,
            )
        }
    }
}

/**
 * State-aware right-pane placeholder for tablet `AdaptiveSplitLayout` two-pane mode when no
 * request is selected. Mirrors iOS `InboxDetailPlaceholder`.
 */
@Composable
fun InboxDetailPlaceholder(
    snapshot: AppUiSnapshot,
    onSelectRequest: (String) -> Unit,
    onClearFilter: () -> Unit,
    onRevealList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val isOverlay = LocalIsSidebarOverlay.current
    val rows = snapshot.orderedRows
    val matchingCount = rows.size
    val totalPending = snapshot.totalPendingPageCount
    val readiness = snapshot.engine.listReadiness

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.groupedBackground)
            .semantics { testTag = "detail-placeholder" },
        contentAlignment = Alignment.Center,
    ) {
        val latest = rows.firstOrNull()
        when {
            latest != null -> EmptyStateView(
                title = pluralStringResource(
                    DesignR.plurals.arg_pending_requests,
                    matchingCount,
                    matchingCount,
                ),
                description = stringResource(
                    if (isOverlay) {
                        DesignR.string.show_the_list_or_open_directly
                    } else {
                        DesignR.string.pick_one_from_the_list_to_read_and_answer_it
                    },
                ),
                icon = Icons.Rounded.Inbox,
                iconTint = colors.accent,
                actions = {
                    Button(
                        onClick = { onSelectRequest(latest.id) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.semantics { testTag = "inbox-placeholder-open-latest" },
                    ) {
                        Text(
                            text = stringResource(
                                if (matchingCount == 1) {
                                    DesignR.string.open_request
                                } else {
                                    DesignR.string.open_latest
                                },
                            ),
                        )
                    }
                    if (isOverlay) {
                        OutlinedButton(
                            onClick = onRevealList,
                            modifier = Modifier.semantics { testTag = "inbox-placeholder-show-list" },
                        ) {
                            Text(stringResource(DesignR.string.show_list))
                        }
                    }
                },
            )
            totalPending > 0 -> EmptyStateView(
                title = stringResource(DesignR.string.no_matching_requests),
                description = pluralStringResource(
                    DesignR.plurals.arg_pending_requests_hidden_by_the_current_filter,
                    totalPending,
                    totalPending,
                ),
                icon = Icons.Rounded.FilterList,
                iconTint = colors.accent,
                actions = {
                    Button(
                        onClick = {
                            onClearFilter()
                            if (isOverlay) onRevealList()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier.semantics { testTag = "inbox-placeholder-clear-filter" },
                    ) {
                        Text(stringResource(DesignR.string.show_all))
                    }
                },
            )
            readiness == ListReadiness.READY -> EmptyStateView(
                title = stringResource(DesignR.string.all_caught_up),
                description = stringResource(DesignR.string.nothing_is_waiting_for_your_answer),
                icon = Icons.Rounded.CheckCircle,
                iconTint = colors.success,
            )
            readiness == ListReadiness.UNREACHABLE -> EmptyStateView(
                title = stringResource(DesignR.string.your_computers_are_not_reachable),
                description = stringResource(DesignR.string.requests_show_up_here_as_soon_as_a_computer_is_c0e0a8),
                icon = Icons.Rounded.DesktopAccessDisabled,
                iconTint = colors.secondaryForeground,
            )
            else -> EmptyStateView(
                title = stringResource(DesignR.string.syncing),
                icon = Icons.Rounded.Inbox,
                iconTint = colors.secondaryForeground,
            )
        }
    }
}

/**
 * Reinstall leftover-pairings alert dialog asking whether to keep restored pairings or start fresh.
 */
@Composable
fun LeftoverPairingsDialog(
    pairingCount: Int,
    onKeep: () -> Unit,
    onRemove: () -> Unit,
    removing: Boolean = false,
    error: String? = null,
) {
    val colors = AskHumanTheme.colors
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = {
            Text(
                text = stringResource(DesignR.string.pairings_from_a_previous_install),
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = error ?: pluralStringResource(
                    DesignR.plurals.this_device_still_holds_arg_pairing_s_from_before_e78705,
                    pairingCount,
                    pairingCount,
                ),
                color = colors.foreground,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(
                enabled = !removing,
                onClick = onKeep,
                modifier = Modifier.semantics { testTag = "leftover-keep" },
            ) {
                Text(
                    text = stringResource(DesignR.string.keep_them),
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(
                enabled = !removing,
                onClick = onRemove,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.danger),
                modifier = Modifier.semantics { testTag = "leftover-remove" },
            ) {
                Text(
                    text = stringResource(if (error == null) DesignR.string.remove_them else DesignR.string.try_again),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun buildFilterSummary(filter: InboxFilter, macs: List<MacState>): String {
    val parts = mutableListOf<String>()
    when (filter.type) {
        InboxTypeFilter.ALL -> Unit
        InboxTypeFilter.QUESTIONS -> parts.add(stringResource(DesignR.string.questions))
        InboxTypeFilter.CONFIRMATIONS -> parts.add(stringResource(DesignR.string.confirmations))
        InboxTypeFilter.NOTES -> parts.add(stringResource(R.string.inbox_filter_notes))
    }
    filter.macId?.let { id ->
        val name = macNameForId(macs, id)
        if (name.isNotEmpty()) parts.add(name)
    }
    return parts.joinToString(" · ")
}

private fun isRowSelected(row: RequestPageRow, selectedRowId: String?): Boolean {
    if (selectedRowId == null) return false
    return row.id == selectedRowId || row.members.any { it.id == selectedRowId }
}

private suspend fun receiveBatch(store: AppStore, row: RequestPageRow, changed: String) {
    check(store.snapshot.value.swipeActionFor(row) == InboxSwipeAction.MARK_ALL_RECEIVED) { changed }
    val remaining = row.notes.mapTo(linkedSetOf()) { it.id }
    for (member in row.notes) {
        val live = store.snapshot.value.unfilteredRows.firstOrNull { it.notes.any { n -> n.id == member.id } }
        val engine = store.backend.state.value
        check(live != null && !live.hasDraft && live.question == null &&
            store.snapshot.value.activeRow?.members?.none { it.id in remaining } != false &&
            live.members.map { it.id }.toSet() == remaining &&
            engine.macs.any { it.id == member.macId && it.link == MacLink.ONLINE } &&
            remaining.all { id ->
                engine.inbox.any { it.id == id && it.view?.ask?.isNote == true &&
                    it.state == RequestState.Pending && it.rejection == null }
            }
        ) { changed }
        val hasOption = member.view?.ask?.questions?.firstOrNull()?.options?.isNotEmpty() == true
        val id = store.backend.submitAnswer(
            member.macId, member.requestId, AnswerSubmit.ACTION_SEND,
            if (hasOption) listOf(AnswerItem(q = 0, sel = listOf(0))) else emptyList(),
        )
        val key = SubmissionKey(member.macId, member.requestId, id)
        val settled = store.backend.state.first { it.submissions[key] != SubmissionVerdict.Pending }
        when (val verdict = settled.submissions[key]) {
            SubmissionVerdict.Accepted -> Unit
            is SubmissionVerdict.Rejected -> error(verdict.reason)
            is SubmissionVerdict.Retryable -> error(verdict.reason)
            else -> error(changed)
        }
        store.snapshot.first { snapshot -> snapshot.engine.inbox.none { it.id == member.id } }
        remaining.remove(member.id)
    }
}
