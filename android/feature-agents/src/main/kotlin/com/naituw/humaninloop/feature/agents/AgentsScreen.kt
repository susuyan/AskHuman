package com.naituw.humaninloop.feature.agents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHRootTopHeader
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AgentBrandStyles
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
import com.naituw.humaninloop.design.LocalFloatingTabBarInset
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.NoticeBanner
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.ShimmerText
import com.naituw.humaninloop.design.SkeletonRows
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.design.SyncState
import com.naituw.humaninloop.design.computeContentBottomClearanceDp
import com.naituw.humaninloop.design.mixedWith
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.design.resolveCardBorderColor
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AwayMuteResult
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.ListReadiness
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.SyncStatus
import com.naituw.humaninloop.engine.TaskProgress
import com.naituw.humaninloop.protocol.MarkView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Agents root tab showing Starting launches plus Waiting / Working / Idle / Ended sessions with
 * monochrome collaboration hierarchy rails (Architecture Invariant D13).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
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
    val floatingBarInset = LocalFloatingTabBarInset.current
    val scope = rememberCoroutineScope()
    val session = agentsViewModel(backend)
    val selectedMacFilter = session.macFilter
    val retryFailed = stringResource(DesignR.string.could_not_start_the_task)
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
    val mutedMacs = engineState.onlineMutedMacs
    val syncState = when (engineState.syncStatus) {
        SyncStatus.UP_TO_DATE -> SyncState.Idle
        SyncStatus.UPDATING -> SyncState.Updating
        SyncStatus.RECONNECTING -> SyncState.Reconnecting
        SyncStatus.REFUSED -> SyncState.Refused
    }
    val listState = rememberLazyListState()
    val isScrolled = rememberIsHeaderScrolled(listState)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            AHRootTopHeader(
                title = stringResource(DesignR.string.agents),
                isScrolled = isScrolled,
                syncState = syncState,
                actions = {
                    if (engineState.macs.size > 1) {
                        Box {
                            AHGlassIconButton(
                                icon = Icons.Rounded.FilterList,
                                contentDescription = stringResource(R.string.agents_filter_by_mac_cd),
                                onClick = { filterMenuExpanded = true },
                                active = selectedMacFilter != null,
                                modifier = Modifier.semantics { testTag = "agents-mac-filter" },
                            )
                            DropdownMenu(
                                expanded = filterMenuExpanded,
                                onDismissRequest = { filterMenuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = stringResource(R.string.agents_all_macs),
                                            fontWeight = if (selectedMacFilter == null) FontWeight.SemiBold else FontWeight.Normal,
                                        )
                                    },
                                    trailingIcon = if (selectedMacFilter == null) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accent) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        session.macFilter = null
                                        filterMenuExpanded = false
                                    },
                                )
                                engineState.macs.forEach { mac ->
                                    val macSelected = selectedMacFilter == mac.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mac.name,
                                                fontWeight = if (macSelected) FontWeight.SemiBold else FontWeight.Normal,
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                Icons.Rounded.Computer,
                                                contentDescription = null,
                                                tint = if (macSelected) colors.accent else colors.secondaryForeground,
                                            )
                                        },
                                        trailingIcon = if (macSelected) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.accent) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            session.macFilter = mac.id
                                            filterMenuExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    AHGlassIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.agents_refresh_cd),
                        loading = refreshing,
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
                        modifier = Modifier.semantics { testTag = "agents-refresh" },
                    )

                    AHGlassIconButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = stringResource(DesignR.string.new_task),
                        enabled = canStartTask,
                        onClick = { onOpenNewTask(selectedMacFilter) },
                        modifier = Modifier.semantics { testTag = "agents-new-task" },
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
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
                val bottomPad = innerPadding.calculateBottomPadding() + computeContentBottomClearanceDp(
                    floatingBarInsetDp = floatingBarInset.value,
                    awayStripVisible = awayOverview.isGlobal,
                    extraPaddingDp = 20f,
                ).dp
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (mutedMacs.isNotEmpty()) {
                        stickyHeader(key = "mute-strip") {
                            AgentMuteStrip(mutedMacs, backend)
                        }
                    }
                    if (selectedMacFilter != null) {
                        item(key = "mac-filter") {
                            val name = macsById[selectedMacFilter]?.name ?: selectedMacFilter
                            AssistChip(
                                onClick = { session.macFilter = null },
                                label = { Text("$name · ${stringResource(DesignR.string.clear)}") },
                                modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin),
                            )
                        }
                    }
                    if (!canStartTask) {
                        item(key = "task-disabled") {
                            Text(
                                stringResource(R.string.agents_no_mac_ready_desc),
                                style = AskHumanTextStyles.footnote,
                                color = colors.secondaryForeground,
                                modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin, vertical = 6.dp),
                            )
                        }
                    }
                    if (engineState.syncStatus == SyncStatus.REFUSED) {
                        item(key = "notice-refused") {
                            NoticeBanner(
                                id = "agents-refused",
                                text = stringResource(DesignR.string.connection_refused_check_the_connection_settings_on_5ca919),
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
                                    description = stringResource(DesignR.string.agent_sessions_show_up_here_while_a_computer_is_20139d),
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
                                AgentSectionHeader(
                                    kind = section.kind,
                                    count = section.count,
                                    hasHumanAttention = section.rows.any { it.requiresHumanAttention },
                                )
                            }
                            if (section.kind == AgentSectionKind.STARTING) {
                                items(
                                    items = section.startingTasks,
                                    key = { "task-${it.id}" },
                                ) { task ->
                                    StartingTaskRow(
                                        task = task,
                                        created = session.creationComplete(task),
                                        onClick = { onOpenTaskProgress(task.id) },
                                        online = macsById[task.macId]?.link == MacLink.ONLINE,
                                        busy = task.id in session.retrying,
                                        retryError = session.retryErrors[task.id],
                                        onRetry = { session.retry(backend, task, retryFailed) },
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
                                    val isAway = AwayOverview.isAway(row.agent.view.sessionId, mac, row.agent.view.kind)
                                    AgentTreeRowItem(
                                        row = row,
                                        mac = mac,
                                        backend = backend,
                                        watched = engineState.watches[row.agent.id]?.let {
                                            it.closed == null && it.frame != null
                                        } == true,
                                        onSelectParent = { onSelectAgent(it.macId, it.agentKey) },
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
private fun AgentMuteStrip(macs: List<MacState>, backend: RemoteBackend) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val mac = macs.singleOrNull()
    val summary = when {
        mac == null -> stringResource(R.string.agents_mute_macs, macs.size)
        mac.isHostMuted -> stringResource(R.string.agents_mute_host, mac.name)
        else -> stringResource(
            R.string.agents_mute_individual,
            mac.mutedAgents.distinct().joinToString { AgentBrandStyles.label(it) },
            mac.name,
        )
    }
    val targets = remember(macs) { resumeTargets(macs) }
    fun resume(target: ResumeTarget) {
        expanded = false
        busy = true
        scope.launch {
            try {
                val result = if (target.agent == null) {
                    backend.setHostMute(target.mac.id, muted = false, allAgents = target.allAgents)
                } else {
                    backend.setAgentMute(target.mac.id, target.agent, muted = false)
                }
                failed = result != AwayMuteResult.Ok
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    AHCard(
        modifier = Modifier.background(colors.groupedBackground)
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp)
            .semantics { testTag = "agent-mute-strip" },
        padding = 6.dp,
        tint = colors.warning,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = colors.warningInk, modifier = Modifier.size(20.dp))
            Text(
                summary, modifier = Modifier.weight(1f), style = AskHumanTextStyles.footnote,
                color = colors.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Box {
                TextButton(
                    enabled = !busy && targets.isNotEmpty(),
                    onClick = {
                        if (targets.size == 1 && mac != null) resume(targets.single()) else expanded = true
                    },
                ) {
                    if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(stringResource(R.string.agents_resume))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    for (target in targets) {
                        DropdownMenuItem(
                            text = {
                                val name = target.mac.name
                                val label = when {
                                    target.agent != null -> stringResource(
                                        R.string.agents_resume_agent, AgentBrandStyles.label(target.agent), name,
                                    )
                                    target.allAgents -> stringResource(R.string.agents_resume_all, name)
                                    target.mac.mutedAgents.isNotEmpty() -> stringResource(R.string.agents_resume_host_only, name)
                                    else -> stringResource(R.string.agents_resume_host, name)
                                }
                                Text(label)
                            },
                            onClick = { resume(target) },
                        )
                    }
                }
            }
        }
    }
    if (failed) {
        AlertDialog(
            onDismissRequest = { failed = false },
            text = { Text(stringResource(R.string.agents_resume_failed)) },
            confirmButton = { TextButton(onClick = { failed = false }) { Text(stringResource(DesignR.string.ok)) } },
        )
    }
}

internal data class ResumeTarget(val mac: MacState, val agent: String? = null, val allAgents: Boolean = false)

internal fun resumeTargets(macs: List<MacState>): List<ResumeTarget> = buildList {
    for (mac in macs) {
        if (!mac.caps.agentMute || mac.link != MacLink.ONLINE) continue
        val agents = mac.mutedAgents.distinct()
        if (mac.isHostMuted) {
            add(ResumeTarget(mac))
        } else {
            agents.forEach { add(ResumeTarget(mac, agent = it)) }
        }
        if (agents.size > 1 || (mac.isHostMuted && agents.isNotEmpty())) {
            add(ResumeTarget(mac, allAgents = true))
        }
    }
}

@Composable
private fun AgentSectionHeader(
    kind: AgentSectionKind,
    count: Int,
    hasHumanAttention: Boolean,
) {
    val colors = AskHumanTheme.colors
    val title = when (kind) {
        AgentSectionKind.STARTING -> stringResource(DesignR.string.starting)
        AgentSectionKind.WAITING -> stringResource(DesignR.string.waiting_for_you)
        AgentSectionKind.WORKING -> stringResource(DesignR.string.working)
        AgentSectionKind.IDLE -> stringResource(DesignR.string.idle)
        AgentSectionKind.ENDED -> stringResource(DesignR.string.ended)
    }
    val titleTint = when {
        kind == AgentSectionKind.WAITING && hasHumanAttention -> colors.attentionOrange
        else -> colors.secondaryForeground
    }
    val dotColor = when {
        kind == AgentSectionKind.WAITING && hasHumanAttention -> colors.attentionOrange
        kind == AgentSectionKind.WORKING || kind == AgentSectionKind.STARTING -> colors.accent
        else -> colors.systemGray
    }
    SectionHeader(
        title = title,
        tint = titleTint,
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                StatusDot(color = dotColor, size = 6.dp)
                Text(
                    text = count.toString(),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.caption2.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        },
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun StartingTaskRow(
    task: TaskProgress,
    onClick: () -> Unit,
    created: Boolean,
    online: Boolean,
    busy: Boolean,
    retryError: String?,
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
                    "launched" -> stringResource(R.string.agents_waiting_for_agent)
                    "unmatched" -> stringResource(R.string.agents_check_mac)
                    "failed", "lost" -> when {
                        task.isConfirmedRejection -> taskFailureReasonRes(task.reason)?.let { stringResource(it) }
                            ?: task.reason?.takeIf { it.isNotBlank() }
                            ?: stringResource(DesignR.string.the_task_was_not_started)
                        !task.canRetry -> stringResource(R.string.agents_check_mac)
                        !online -> stringResource(DesignR.string.computer_offline)
                        retryError != null -> retryError
                        created -> stringResource(R.string.agents_waiting_for_agent)
                        else -> stringResource(R.string.agents_task_unconfirmed)
                    }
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
                        color = if (task.canRetry && !created) colors.warningInk else colors.accent,
                        style = AskHumanTextStyles.caption2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (task.canRetry) {
                TextButton(onClick = onRetry, enabled = online && !busy) { Text(stringResource(DesignR.string.try_again)) }
                TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(DesignR.string.dismiss)) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AgentTreeRowItem(
    row: AgentTreeRow,
    mac: MacState?,
    backend: RemoteBackend,
    watched: Boolean,
    onSelectParent: (AgentItem) -> Unit,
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
    val showActivity = !row.agent.isWorking || watched
    var quickActions by remember(row.agent.id) { mutableStateOf(false) }
    val markAction = Modifier.clickable(onClickLabel = stringResource(DesignR.string.edit_mark_and_title)) {
        quickActions = true
    }
    val rowSurface = if (selected) {
        colors.secondaryGroupedBackground.mixedWith(colors.accent, 0.12f)
    } else {
        colors.secondaryGroupedBackground
    }
    val cardShape = RoundedCornerShape(AskHumanRadii.card)
    val borderColor = resolveCardBorderColor(
        colors = colors,
        tint = if (selected) colors.accent else null,
    )
    val borderMod = if (borderColor != null) {
        Modifier.border(
            width = if (selected) 1.dp else 0.5.dp,
            color = borderColor,
            shape = cardShape,
        )
    } else {
        Modifier
    }

    val rowContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (row.depth > 0) 8.dp else AskHumanSpacing.pageMargin, vertical = 3.dp)
                .clip(cardShape)
                .background(rowSurface, cardShape)
                .then(borderMod)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuOpen = true },
                )
                .semantics { testTag = "agent-row-${row.agent.id}" },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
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
                            modifier = markAction,
                            spoken = true,
                        )
                        MarkQuickActions(
                            expanded = quickActions,
                            agent = row.agent,
                            hasMark = mark != null,
                            disabledReason = editDisabledReason,
                            backend = backend,
                            onEdit = onEditMarkAndTitle,
                            onDismiss = { quickActions = false },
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
                                MarkLabelPill(mark = markDisplay, modifier = markAction)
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
                        if (showActivity) {
                            RelativeTimeText(
                                epochMillis = row.agent.view.lastActivityAt,
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            )
                        }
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
                        row.agent.isWorking && (!watched || row.agent.view.currentTool.isNullOrBlank()) ->
                            stringResource(DesignR.string.working)
                        row.agent.isWorking ->
                            row.agent.view.currentTool!!
                        row.agent.showsLastResult && row.agent.lastTurnFellShort ->
                            row.agent.view.lastTurnResult?.summary
                                ?: row.agent.view.lastTurnResult?.reason
                                ?: stringResource(DesignR.string.agent_failed)
                        else -> null
                    }
                    if (statusLine != null) {
                        if (row.agent.isWorking && watched && !row.agent.view.currentTool.isNullOrBlank()) {
                            ShimmerText(
                                text = statusLine,
                                style = AskHumanTextStyles.footnote,
                            )
                        } else {
                            Text(
                                text = statusLine,
                                style = AskHumanTextStyles.footnote,
                                color = if (row.agent.showsLastResult && row.agent.lastTurnFellShort) colors.dangerInk else colors.foreground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val hasChips = row.isSilent || row.isSupervised || row.isWaitingForParent ||
                        row.isDetachedProvenance || row.isSubAgent || row.spawnLabel != null || row.lineageParent != null || isAway ||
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
                            } else if (row.isSubAgent || row.spawnLabel != null) {
                                CollaborationChip(CollaborationBadgeKind.SubAgent(row.spawnLabel))
                            }
                            row.lineageParent?.let { parent ->
                                AHChip(
                                    text = stringResource(R.string.agents_parent, parent.view.title.ifBlank { parent.view.kindLabel }),
                                    modifier = Modifier.clickable { onSelectParent(parent) },
                                )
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
                        if (reqId != null && row.requiresHumanAttention) {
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
                ancestorRails = row.ancestorRails,
            ) {
                rowContent()
            }
        }
    } else {
        rowContent()
    }
}
