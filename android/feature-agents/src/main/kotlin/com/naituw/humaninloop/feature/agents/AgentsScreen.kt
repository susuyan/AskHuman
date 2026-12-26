package com.naituw.humaninloop.feature.agents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.AttentionBell
import com.naituw.humaninloop.design.AwayStrip
import com.naituw.humaninloop.design.BouncingAttentionContainer
import com.naituw.humaninloop.design.BouncingAttentionDot
import com.naituw.humaninloop.design.CollaborationBadgeKind
import com.naituw.humaninloop.design.CollaborationChip
import com.naituw.humaninloop.design.CollaborationRail
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.NoticeBanner
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.ShimmerText
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.design.SyncState
import com.naituw.humaninloop.design.SyncTitle
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.ListReadiness
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.SyncStatus
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.protocol.MarkView
import kotlinx.coroutines.launch

/**
 * Agents root tab showing Starting launches plus Waiting / Working / Idle / Ended sessions with
 * monochrome collaboration hierarchy rails (Architecture Invariant D13).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentsScreen(
    engineState: EngineState,
    backend: RemoteBackend,
    onSelectAgent: (macId: String, agentKey: String) -> Unit,
    onOpenPendingRequest: (macId: String, requestId: String) -> Unit,
    onOpenTaskProgress: (taskId: String) -> Unit,
    onOpenNewTask: (preferredMacId: String?) -> Unit,
    onEditMarkAndTitle: (agent: AgentItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedAgentId: String? = null,
    showAwayStrip: Boolean = true,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var selectedMacFilter by remember { mutableStateOf<String?>(null) }
    var filterMenuExpanded by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var endingAway by remember { mutableStateOf(false) }

    val macsById = remember(engineState.macs) { engineState.macs.associateBy { it.id } }
    val showMacName = engineState.macs.size > 1 && selectedMacFilter == null
    val canStartTask = remember(engineState.macs) {
        AgentCapabilityGating.canCreateTaskOnAnyMac(engineState.macs)
    }

    val sections = remember(engineState.agents, engineState.tasks, selectedMacFilter) {
        AgentTreeBuilder.buildSections(
            agents = engineState.agents,
            tasks = engineState.tasks,
            macFilterId = selectedMacFilter,
        )
    }

    val awayOverview = engineState.awayOverview
    val syncState = when (engineState.syncStatus) {
        SyncStatus.UP_TO_DATE -> SyncState.Idle
        SyncStatus.UPDATING -> SyncState.Updating
        SyncStatus.RECONNECTING -> SyncState.Reconnecting
        SyncStatus.REFUSED -> SyncState.Refused
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.groupedBackground),
                title = {
                    SyncTitle(
                        title = stringResource(DesignR.string.agents),
                        syncState = syncState,
                    )
                },
                actions = {
                    if (engineState.macs.size > 1) {
                        Box {
                            IconButton(
                                onClick = { filterMenuExpanded = true },
                                modifier = Modifier.semantics { testTag = "agents-mac-filter" },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = stringResource(R.string.agents_filter_by_mac_cd),
                                    tint = if (selectedMacFilter != null) colors.accent else colors.foreground,
                                )
                            }
                            DropdownMenu(
                                expanded = filterMenuExpanded,
                                onDismissRequest = { filterMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.agents_all_macs)) },
                                    trailingIcon = if (selectedMacFilter == null) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        selectedMacFilter = null
                                        filterMenuExpanded = false
                                    },
                                )
                                engineState.macs.forEach { mac ->
                                    DropdownMenuItem(
                                        text = { Text(mac.name) },
                                        leadingIcon = { Icon(Icons.Rounded.Computer, contentDescription = null) },
                                        trailingIcon = if (selectedMacFilter == mac.id) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            selectedMacFilter = mac.id
                                            filterMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            scope.launch {
                                refreshing = true
                                try {
                                    backend.refresh()
                                } finally {
                                    refreshing = false
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.agents_refresh_cd),
                            tint = colors.foreground,
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (canStartTask) {
                FloatingActionButton(
                    onClick = { onOpenNewTask(selectedMacFilter) },
                    containerColor = colors.accent,
                    contentColor = Color.White,
                    modifier = Modifier
                        .padding(bottom = if (awayOverview.isGlobal) 84.dp else 0.dp)
                        .semantics { testTag = "agents-new-task-fab" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(DesignR.string.new_task),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        try {
                            backend.refresh()
                        } finally {
                            refreshing = false
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                val hasActiveAway = awayOverview.isGlobal || awayOverview.sessionAway > 0
                val bottomPad = when {
                    hasActiveAway && canStartTask -> 168.dp
                    hasActiveAway || canStartTask -> 112.dp
                    else -> 24.dp
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (engineState.syncStatus == SyncStatus.REFUSED) {
                        item(key = "notice-refused") {
                            NoticeBanner(
                                id = "agents-refused",
                                text = stringResource(DesignR.string.connection_refused_check_the_connection_settings_on_a426c5),
                                icon = Icons.Rounded.WarningAmber,
                                tint = colors.danger,
                                modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                            )
                        }
                    } else if (engineState.troubleNotice) {
                        item(key = "notice-trouble") {
                            NoticeBanner(
                                id = "agents-trouble",
                                text = stringResource(DesignR.string.connection_interrupted_retrying),
                                icon = Icons.Rounded.WarningAmber,
                                tint = colors.warning,
                                modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                            )
                        }
                    }

                    if (sections.isEmpty()) {
                        item(key = "agents-empty-or-loading") {
                            if (engineState.listReadiness == ListReadiness.LOADING && engineState.macs.isNotEmpty()) {
                                SkeletonRows(
                                    count = 3,
                                    modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp),
                                )
                            } else {
                                EmptyStateView(
                                    title = stringResource(DesignR.string.no_agent_sessions),
                                    description = stringResource(DesignR.string.agent_sessions_show_up_here_while_a_mac_is_connected),
                                    icon = Icons.Rounded.SmartToy,
                                    actions = if (canStartTask) {
                                        {
                                            TextButton(onClick = { onOpenNewTask(selectedMacFilter) }) {
                                                Text(stringResource(DesignR.string.new_task))
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    } else {
                        for (section in sections) {
                            item(key = "header-${section.kind.name}") {
                                AgentSectionHeader(kind = section.kind)
                            }
                            if (section.kind == AgentSectionKind.STARTING) {
                                items(
                                    items = section.startingTasks,
                                    key = { "task-${it.id}" },
                                ) { task ->
                                    StartingTaskRow(
                                        task = task,
                                        onClick = { onOpenTaskProgress(task.id) },
                                        onRetry = { scope.launch { backend.retryTask(task.id) } },
                                        onDismiss = { scope.launch { backend.dismissTask(task.id) } },
                                    )
                                }
                            } else {
                                items(
                                    items = section.rows,
                                    key = { "agent-${it.agent.id}" },
                                ) { row ->
                                    val mac = macsById[row.agent.macId]
                                    val mark = engineState.marks.mark(row.agent.macId, row.agent.agentKey)
                                    val isAway = AwayOverview.isAway(row.agent.view.sessionId, mac)
                                    AgentTreeRowItem(
                                        row = row,
                                        mac = mac,
                                        mark = mark,
                                        isAway = isAway,
                                        showMacName = showMacName,
                                        selected = selectedAgentId == row.agent.id,
                                        onClick = { onSelectAgent(row.agent.macId, row.agent.agentKey) },
                                        onOpenPendingRequest = { reqId ->
                                            onOpenPendingRequest(row.agent.macId, reqId)
                                        },
                                        onEditMarkAndTitle = { onEditMarkAndTitle(row.agent) },
                                        onToggleFollow = {
                                            scope.launch {
                                                backend.setFollow(
                                                    macId = row.agent.macId,
                                                    agentKey = row.agent.agentKey,
                                                    on = !row.agent.view.followed,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showAwayStrip && awayOverview.isGlobal) {
                AwayStrip(
                    visible = true,
                    detail = awayOverview.note ?: awayOverview.globalMacs.joinToString(", ") { it.name },
                    ending = endingAway,
                    onEnd = {
                        scope.launch {
                            endingAway = true
                            try {
                                backend.endAllAway()
                            } finally {
                                endingAway = false
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun AgentSectionHeader(kind: AgentSectionKind) {
    val colors = AskHumanTheme.colors
    val title = when (kind) {
        AgentSectionKind.STARTING -> stringResource(DesignR.string.starting)
        AgentSectionKind.WAITING -> stringResource(DesignR.string.waiting_for_you)
        AgentSectionKind.WORKING -> stringResource(DesignR.string.working)
        AgentSectionKind.IDLE -> stringResource(DesignR.string.idle)
        AgentSectionKind.ENDED -> stringResource(DesignR.string.ended)
    }
    val tint = when (kind) {
        AgentSectionKind.WAITING -> colors.attentionOrange
        AgentSectionKind.WORKING -> colors.accent
        else -> colors.secondaryForeground
    }
    SectionHeader(
        title = title,
        tint = tint,
        modifier = Modifier.padding(top = 6.dp),
    )
}

@Composable
private fun StartingTaskRow(
    task: TaskProgress,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    AHCard(
        modifier = Modifier
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp)
            .semantics { testTag = "starting-task-${task.id}" },
        padding = 12.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.RocketLaunch,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${task.agentLabel} · ${task.workspace}",
                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.heading,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = task.text,
                    style = AskHumanTextStyles.footnote,
                    color = colors.secondaryForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val stageText = when (task.stage) {
                    "sending" -> stringResource(DesignR.string.sending_e70727)
                    "launched" -> stringResource(DesignR.string.waiting_for_the_session)
                    "failed", "lost" -> task.reason ?: stringResource(DesignR.string.the_task_was_not_started)
                    else -> stringResource(DesignR.string.starting_4f2eb3)
                }
                if (task.isActive) {
                    ShimmerText(
                        text = stageText,
                        style = AskHumanTextStyles.caption2,
                    )
                } else {
                    Text(
                        text = stageText,
                        color = if (task.canRetry) colors.dangerInk else colors.accent,
                        style = AskHumanTextStyles.caption2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (task.canRetry) {
                TextButton(onClick = onRetry) { Text(stringResource(DesignR.string.try_again)) }
                TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.dismiss)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgentTreeRowItem(
    row: AgentTreeRow,
    mac: MacState?,
    mark: MarkView?,
    isAway: Boolean,
    showMacName: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onOpenPendingRequest: (requestId: String) -> Unit,
    onEditMarkAndTitle: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    var menuOpen by remember { mutableStateOf(false) }
    val markBlockReason = remember(mac) { AgentCapabilityGating.sessionMarkEditBlockReason(mac) }
    val canEditMarks = markBlockReason == null
    val editDisabledReason = localizedMarkEditBlockReason(markBlockReason, mac?.name)
    val markDisplay = remember(mark) { mark?.toMarkDisplay() }
    val rowSurface = if (selected) colors.accent.copy(alpha = 0.14f) else colors.secondaryGroupedBackground

    val pillShape = RoundedCornerShape(AskHumanRadii.sidebarPill)
    val rowContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (row.depth > 0) 8.dp else AskHumanSpacing.pageMargin, vertical = 2.dp)
                .clip(pillShape)
                .background(rowSurface, pillShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                )
                .semantics { testTag = "agent-row-${row.agent.id}" },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BouncingAttentionContainer(active = row.requiresHumanAttention) {
                    Box {
                        AgentBadge(
                            kind = row.agent.view.kind,
                            label = row.agent.view.kindLabel,
                            size = 38.dp,
                            mark = markDisplay,
                            cutoutColor = rowSurface,
                        )
                        if (row.requiresHumanAttention) {
                            BouncingAttentionDot(
                                color = colors.attentionOrange,
                                cutoutColor = rowSurface,
                                bouncing = true,
                                modifier = Modifier.align(Alignment.TopEnd),
                            )
                        } else if (row.agent.isWorking) {
                            StatusDot(
                                color = colors.accent,
                                size = 8.dp,
                                modifier = Modifier.align(Alignment.TopEnd),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = row.agent.view.title.ifBlank { row.agent.view.kindLabel },
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.heading,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (markDisplay != null) {
                                MarkLabelPill(mark = markDisplay)
                            }
                        }
                        if (row.requiresHumanAttention) {
                            AttentionBell(
                                requiresHumanAttention = true,
                                contentDescription = stringResource(DesignR.string.waiting_for_you),
                            )
                        } else if (row.agent.view.followed) {
                            AttentionBell(
                                requiresHumanAttention = false,
                                contentDescription = stringResource(R.string.agents_following),
                            )
                        }
                        RelativeTimeText(epochMillis = row.agent.view.lastActivityAt)
                    }

                    val subtitle = buildString {
                        append(row.agent.view.project.name.ifBlank { row.agent.view.kindLabel })
                        if (showMacName) {
                            append(" · ")
                            append(row.agent.macName)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = AskHumanTextStyles.footnote,
                        color = colors.secondaryForeground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )

                    val statusLine = when {
                        row.agent.isWaiting && !row.agent.view.waitingPreview.isNullOrBlank() ->
                            row.agent.view.waitingPreview!!
                        row.agent.isWorking && !row.agent.view.currentTool.isNullOrBlank() ->
                            row.agent.view.currentTool!!
                        row.agent.lastTurnFellShort ->
                            row.agent.view.lastTurnResult?.summary
                                ?: row.agent.view.lastTurnResult?.reason
                                ?: stringResource(DesignR.string.agent_failed)
                        else -> null
                    }
                    if (statusLine != null) {
                        if (row.agent.isWorking) {
                            ShimmerText(
                                text = statusLine,
                                style = AskHumanTextStyles.footnote,
                            )
                        } else {
                            Text(
                                text = statusLine,
                                style = AskHumanTextStyles.footnote,
                                color = if (row.agent.lastTurnFellShort) colors.dangerInk else colors.foreground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val hasChips = row.isSilent || row.isSupervised || row.isWaitingForParent ||
                        row.isDetachedProvenance || row.isSubAgent || isAway ||
                        row.agent.view.pendingInterject > 0L
                    if (hasChips) {
                        FlowChipRow {
                            if (row.isSilent) {
                                CollaborationChip(CollaborationBadgeKind.Silent)
                            }
                            if (row.isWaitingForParent) {
                                CollaborationChip(CollaborationBadgeKind.WaitingForParent)
                            } else if (row.isSupervised) {
                                CollaborationChip(CollaborationBadgeKind.Supervised)
                            }
                            if (row.isDetachedProvenance) {
                                CollaborationChip(CollaborationBadgeKind.DetachedProvenance(row.spawnLabel))
                            } else if (row.isSubAgent) {
                                CollaborationChip(CollaborationBadgeKind.SubAgent(row.spawnLabel))
                            }
                            if (isAway) {
                                AHChip(
                                    text = stringResource(DesignR.string.away),
                                    icon = Icons.Rounded.DarkMode,
                                    tint = colors.awayTint,
                                )
                            }
                            if (row.agent.view.pendingInterject > 0L) {
                                AHChip(
                                    text = stringResource(
                                        R.string.agents_interject_count,
                                        stringResource(DesignR.string.interject),
                                        row.agent.view.pendingInterject.toInt(),
                                    ),
                                    tint = colors.accent,
                                )
                            }
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.agents_session_actions_cd),
                            tint = colors.secondaryForeground,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        val reqId = row.agent.view.waitingRequestId
                        if (reqId != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(DesignR.string.waiting_for_you)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = if (row.requiresHumanAttention) colors.attentionOrange else colors.secondaryForeground,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onOpenPendingRequest(reqId)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(stringResource(DesignR.string.edit_mark_and_title_2e3fe7))
                                    if (!canEditMarks && editDisabledReason != null) {
                                        Text(
                                            text = editDisabledReason,
                                            style = AskHumanTextStyles.caption2,
                                            color = colors.secondaryForeground,
                                        )
                                    }
                                }
                            },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            enabled = canEditMarks,
                            onClick = {
                                menuOpen = false
                                onEditMarkAndTitle()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (row.agent.view.followed) {
                                            R.string.agents_unfollow_session
                                        } else {
                                            R.string.agents_follow_session
                                        },
                                    ),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (row.agent.view.followed) {
                                        Icons.Rounded.NotificationsOff
                                    } else {
                                        Icons.Rounded.Notifications
                                    },
                                    contentDescription = null,
                                )
                            },
                            enabled = mac?.link == MacLink.ONLINE,
                            onClick = {
                                menuOpen = false
                                onToggleFollow()
                            },
                        )
                    }
                }
            }
        }
    }

    if (row.depth > 0 && row.railKind != null) {
        Box(modifier = Modifier.padding(start = AskHumanSpacing.pageMargin)) {
            CollaborationRail(
                kind = row.railKind,
                depth = row.depth,
                hasMoreSiblings = row.hasMoreSiblings,
            ) {
                rowContent()
            }
        }
    } else {
        rowContent()
    }
}
