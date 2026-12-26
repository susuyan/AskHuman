package com.naituw.humaninloop.feature.agents

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.android.MediaAttachmentHelper
import com.naituw.humaninloop.android.MediaAttachmentLimits
import com.naituw.humaninloop.android.MediaReadResult
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.CollaborationBadgeKind
import com.naituw.humaninloop.design.CollaborationChip
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.ShimmerText
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.AwaySessionMode
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InterjectInfo
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.UploadSource
import com.naituw.humaninloop.engine.WatchFrameData
import com.naituw.humaninloop.engine.WatchState
import com.naituw.humaninloop.engine.WatchStep
import com.naituw.humaninloop.engine.WatchTextPresentation
import com.naituw.humaninloop.engine.WatchTodo
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live detail screen for a single Agent session: WatchCard (with 150ms ReadingTouch passive pause
 * and "New content" resume pill), SessionAwayRow, Plan checklist, Steps timeline, and InterjectBar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentDetailScreen(
    macId: String,
    agentKey: String,
    engineState: EngineState,
    backend: RemoteBackend,
    onBack: (() -> Unit)?,
    onOpenPendingRequest: (macId: String, requestId: String) -> Unit,
    onOpenSessionHistory: (macId: String, agentKey: String) -> Unit,
    onEditMarkAndTitle: (agent: AgentItem) -> Unit,
    onOpenTodoRef: (todoId: String) -> Unit = {},
    onOpenLink: (url: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val agent = engineState.agent(macId, agentKey)
    val mac = engineState.macs.firstOrNull { it.id == macId }
    val watchKey = AgentItem.key(macId, agentKey)
    val watchState = engineState.watches[watchKey]
    val mark = engineState.marks.mark(macId, agentKey)
    val canEditMarks = remember(mac) { AgentCapabilityGating.sessionMarkEditBlockReason(mac) == null }

    var interjectInfo by remember(macId, agentKey) { mutableStateOf<InterjectInfo?>(null) }

    // Open watch stream while visible and cleanly close when disposed/backgrounded.
    DisposableEffect(macId, agentKey) {
        val openJob = scope.launch {
            runCatching { backend.watch(macId, agentKey, open = true) }
            runCatching { interjectInfo = backend.queryInterject(macId, agentKey) }
        }
        onDispose {
            openJob.cancel()
            scope.launch {
                runCatching { backend.watch(macId, agentKey, open = false) }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.groupedBackground),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.agents_back_cd),
                            )
                        }
                    }
                },
                title = {
                    Text(
                        text = agent?.view?.title?.ifBlank { agent.view.kindLabel }
                            ?: stringResource(DesignR.string.agents),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    if (agent != null) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    runCatching {
                                        backend.setFollow(macId, agentKey, !agent.view.followed)
                                    }
                                }
                            },
                            enabled = mac?.link == MacLink.ONLINE,
                        ) {
                            Icon(
                                imageVector = if (agent.view.followed) {
                                    Icons.Rounded.Notifications
                                } else {
                                    Icons.Rounded.NotificationsOff
                                },
                                contentDescription = stringResource(
                                    if (agent.view.followed) R.string.agents_unfollow else R.string.agents_follow,
                                ),
                                tint = if (agent.view.followed) colors.accent else colors.secondaryForeground,
                            )
                        }
                        IconButton(onClick = { onOpenSessionHistory(macId, agentKey) }) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = stringResource(DesignR.string.session_history),
                            )
                        }
                        IconButton(
                            onClick = { onEditMarkAndTitle(agent) },
                            enabled = canEditMarks,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(DesignR.string.edit_mark_and_title),
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (agent != null) {
                InterjectBar(
                    agent = agent,
                    mac = mac,
                    interjectInfo = interjectInfo,
                    backend = backend,
                    onInterjectUpdated = { next -> interjectInfo = next },
                )
            }
        },
    ) { innerPadding ->
        if (agent == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateView(
                    title = stringResource(DesignR.string.ended),
                    description = stringResource(DesignR.string.the_mac_no_longer_lists_this_session),
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "agent-header") {
                AgentDetailHeaderCard(
                    agent = agent,
                    mark = mark,
                    watchFrame = watchState?.frame,
                    onOpenPendingRequest = onOpenPendingRequest,
                    onOpenSessionHistory = { onOpenSessionHistory(macId, agentKey) },
                )
            }

            if (mac != null && mac.caps.away) {
                item(key = "session-away-row") {
                    SessionAwayRow(
                        agent = agent,
                        mac = mac,
                        onSelectSetting = { setting ->
                            scope.launch {
                                runCatching {
                                    backend.setSessionAway(macId, agent.view.sessionId, setting)
                                }
                            }
                        },
                    )
                }
            }

            item(key = "watch-card") {
                WatchCard(
                    agent = agent,
                    watchState = watchState,
                    onOpenTodoRef = onOpenTodoRef,
                    onOpenLink = onOpenLink,
                )
            }

            item(key = "bottom-spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun AgentDetailHeaderCard(
    agent: AgentItem,
    mark: com.naituw.humaninloop.protocol.MarkView?,
    watchFrame: WatchFrameData?,
    onOpenPendingRequest: (macId: String, requestId: String) -> Unit,
    onOpenSessionHistory: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val markDisplay = remember(mark) { mark?.toMarkDisplay() }

    AHCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AgentBadge(
                kind = agent.view.kind,
                label = agent.view.kindLabel,
                size = 46.dp,
                mark = markDisplay,
                cutoutColor = colors.secondaryGroupedBackground,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = agent.view.title.ifBlank { agent.view.kindLabel },
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.heading,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (markDisplay != null) {
                        MarkLabelPill(mark = markDisplay)
                    }
                }
                Text(
                    text = "${agent.view.project.name} · ${agent.macName}",
                    style = AskHumanTextStyles.footnote,
                    color = colors.secondaryForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        FlowChipRow {
            val (stateText, stateColor) = when {
                agent.isWaiting && !agent.view.waitingSupervisor && !agent.view.silent ->
                    stringResource(DesignR.string.waiting_for_you) to colors.attentionOrange
                agent.isWorking -> stringResource(DesignR.string.working) to colors.accent
                agent.isIdle -> stringResource(DesignR.string.idle) to colors.secondaryForeground
                else -> stringResource(DesignR.string.ended) to colors.secondaryForeground
            }
            AHChip(text = stateText, tint = stateColor)

            if (agent.view.silent) {
                CollaborationChip(CollaborationBadgeKind.Silent)
            }
            if (agent.view.waitingSupervisor) {
                CollaborationChip(CollaborationBadgeKind.WaitingForParent)
            } else if (agent.view.supervisorSessionId != null) {
                CollaborationChip(CollaborationBadgeKind.Supervised)
            } else if (agent.view.parentSessionId != null && !agent.view.silent) {
                CollaborationChip(CollaborationBadgeKind.DetachedProvenance(agent.view.spawnLabel))
            }

            watchFrame?.model?.let { model ->
                AHChip(text = model, tint = colors.secondaryForeground)
            }
            watchFrame?.reasoning?.let { effort ->
                AHChip(text = effort, tint = colors.secondaryForeground)
            }
            if (watchFrame?.speed == com.naituw.humaninloop.protocol.TaskSpeed.FAST) {
                AHChip(text = stringResource(DesignR.string.fast), tint = colors.accent)
            }
        }

        val waitingReqId = agent.view.waitingRequestId
        if (waitingReqId != null) {
            val waitingOnHuman = !agent.view.waitingSupervisor && !agent.view.silent
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { onOpenPendingRequest(agent.macId, waitingReqId) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (waitingOnHuman) colors.attentionOrange else colors.accent,
                    contentColor = Color.White,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { testTag = "agent-open-pending-request" },
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(DesignR.string.waiting_for_your_reply))
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            RelativeTimeText(epochMillis = agent.view.lastActivityAt)
            TextButton(onClick = onOpenSessionHistory) {
                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(DesignR.string.session_history))
            }
        }
    }
}

@Composable
private fun SessionAwayRow(
    agent: AgentItem,
    mac: MacState,
    onSelectSetting: (AwaySessionSetting) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val currentMode = AwayOverview.modeOf(agent.view.sessionId, mac)
    var expanded by remember { mutableStateOf(false) }

    AHCard(padding = 12.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = mac.link == MacLink.ONLINE) { expanded = true },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.DarkMode,
                contentDescription = null,
                tint = if (AwayOverview.isAway(agent.view.sessionId, mac)) colors.awayTint else colors.secondaryForeground,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(DesignR.string.away_mode),
                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                    color = colors.heading,
                )
                val label = when (currentMode) {
                    AwaySessionMode.FOLLOW -> stringResource(DesignR.string.follow_away_mode)
                    AwaySessionMode.AWAY -> stringResource(DesignR.string.away)
                    AwaySessionMode.NORMAL -> stringResource(R.string.agents_away_normal_detail)
                    AwaySessionMode.MUTE -> stringResource(R.string.agents_away_muted)
                }
                Text(
                    text = label,
                    style = AskHumanTextStyles.footnote,
                    color = colors.secondaryForeground,
                )
            }
            Box {
                Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = colors.secondaryForeground)
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    val options = listOf(
                        AwaySessionSetting.FOLLOW to stringResource(DesignR.string.follow_away_mode),
                        AwaySessionSetting.AWAY to stringResource(DesignR.string.away),
                        AwaySessionSetting.NORMAL to stringResource(DesignR.string.normal),
                        AwaySessionSetting.MUTE to stringResource(R.string.agents_away_mute),
                    )
                    options.forEach { (setting, text) ->
                        DropdownMenuItem(
                            text = { Text(text) },
                            onClick = {
                                expanded = false
                                onSelectSetting(setting)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Live watch panel featuring:
 * - Tail-anchored Thinking/Assistant preview using [WatchTextPresentation] (10s interval, 3s grace)
 * - Passive `ReadingTouch` (`>= 150ms` touch hold pauses updates and reveals `"New content"` pill)
 * - Expandable Plan checklist (`frame.todos`)
 * - Step timeline (`frame.steps`)
 */
@Composable
fun WatchCard(
    agent: AgentItem,
    watchState: WatchState?,
    onOpenTodoRef: (String) -> Unit = {},
    onOpenLink: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val frame = watchState?.frame
    var presentation by remember(agent.id) { mutableStateOf(WatchTextPresentation()) }
    var planExpanded by remember(agent.id) { mutableStateOf(true) }
    val previewScroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(frame?.latestText) {
        presentation = presentation.receive(frame?.latestText, System.currentTimeMillis())
    }

    // Periodically tick presentation deadlines (10s cadence / 3s post-touch lease).
    LaunchedEffect(presentation.wakeMs) {
        val wake = presentation.wakeMs ?: return@LaunchedEffect
        val waitMs = (wake - System.currentTimeMillis()).coerceAtLeast(16L)
        delay(waitMs)
        presentation = presentation.tick(System.currentTimeMillis())
    }

    // Tail-anchor only Thinking previews; keep Assistant previews top-anchored (matching iOS).
    LaunchedEffect(presentation.displayed?.revision, presentation.displayed?.kind, presentation.expanded) {
        if (!presentation.reading && !presentation.expanded) {
            if (presentation.displayed?.kind == "thinking") {
                previewScroll.scrollTo(previewScroll.maxValue)
            } else {
                previewScroll.scrollTo(0)
            }
        }
    }

    AHCard(modifier = modifier.semantics { testTag = "watch-card" }) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDot(
                color = if (watchState?.closed == null && agent.isWorking) colors.success else colors.secondaryForeground,
            )
            Text(
                text = if (presentation.displayed?.kind == "thinking") {
                    stringResource(DesignR.string.thinking)
                } else {
                    stringResource(R.string.agents_live_activity)
                },
                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                color = colors.heading,
                modifier = Modifier.weight(1f),
            )
            if (presentation.hasNewContent) {
                Surface(
                    shape = CircleShape,
                    color = colors.accent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            val updated = presentation.updateNow(System.currentTimeMillis())
                            presentation = updated
                            scope.launch {
                                if (updated.displayed?.kind == "thinking") {
                                    previewScroll.scrollTo(previewScroll.maxValue)
                                } else {
                                    previewScroll.scrollTo(0)
                                }
                            }
                        }
                        .semantics { testTag = "watch-new-content-pill" },
                ) {
                    Text(
                        text = stringResource(DesignR.string.new_content),
                        color = Color.White,
                        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            if (presentation.displayed != null) {
                TextButton(
                    onClick = { presentation = presentation.toggleExpanded(System.currentTimeMillis()) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        stringResource(
                            if (presentation.expanded) DesignR.string.collapse else DesignR.string.expand,
                        ),
                    )
                }
            }
        }

        if (watchState?.closed != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.agents_live_stream_paused, watchState.closed!!),
                style = AskHumanTextStyles.footnote,
                color = colors.secondaryForeground,
            )
        }

        val displayed = presentation.displayed
        val fallbackText = frame?.text
        val markdownText = displayed?.text ?: fallbackText

        if (!markdownText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (presentation.expanded) {
                            Modifier
                        } else {
                            Modifier
                                .heightIn(min = 64.dp, max = 220.dp)
                                .verticalScroll(previewScroll)
                        },
                    )
                    // Passive ReadingTouch: holding >= 150ms pauses live text replacement until release + 3s lease.
                    .pointerInput(agent.id) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var engaged = false
                            val holdJob = scope.launch {
                                delay(150L)
                                engaged = true
                                presentation = presentation.touchBegan()
                            }
                            try {
                                do {
                                    val event = awaitPointerEvent()
                                } while (event.changes.any { it.pressed })
                            } finally {
                                holdJob.cancel()
                                if (engaged) {
                                    presentation = presentation.touchEnded(System.currentTimeMillis())
                                }
                            }
                        }
                    },
            ) {
                NativeMarkdownView(
                    markdown = markdownText,
                    modifier = Modifier.fillMaxWidth(),
                    onTodoClick = onOpenTodoRef,
                    onLinkClick = onOpenLink,
                )
            }
        } else if (agent.isWorking) {
            Spacer(modifier = Modifier.height(8.dp))
            ShimmerText(
                text = agent.view.currentTool ?: stringResource(DesignR.string.working),
                style = AskHumanTextStyles.footnote,
            )
        }

        val todos = frame?.todos.orEmpty()
        if (todos.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = colors.separator)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { planExpanded = !planExpanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        R.string.agents_plan_progress,
                        stringResource(DesignR.string.plan),
                        todos.count { it.state == "completed" },
                        todos.size,
                    ),
                    style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.heading,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (planExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.secondaryForeground,
                    modifier = Modifier.size(18.dp),
                )
            }
            AnimatedVisibility(visible = planExpanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    todos.forEach { todo ->
                        WatchPlanTodoRow(todo)
                    }
                }
            }
        }

        val steps = frame?.steps.orEmpty()
        if (steps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = colors.separator)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(DesignR.string.recent_steps),
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                color = colors.heading,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                val omitted = frame?.stepsOmitted ?: 0
                if (omitted > 0) {
                    Text(
                        text = pluralStringResource(DesignR.plurals.arg_earlier_steps_not_shown, omitted, omitted),
                        style = AskHumanTextStyles.caption2,
                        color = colors.secondaryForeground,
                    )
                }
                steps.forEach { step ->
                    WatchStepRow(step)
                }
            }
        }
    }
}

@Composable
private fun WatchPlanTodoRow(todo: WatchTodo) {
    val colors = AskHumanTheme.colors
    val (icon, tint) = when (todo.state) {
        "completed", "done" -> Icons.Rounded.CheckCircle to colors.success
        "in_progress", "active" -> Icons.Rounded.Schedule to colors.accent
        else -> Icons.Rounded.RadioButtonUnchecked to colors.secondaryForeground
    }
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(15.dp),
        )
        Text(
            text = todo.content,
            style = AskHumanTextStyles.footnote,
            color = if (todo.state == "completed" || todo.state == "done") {
                colors.secondaryForeground
            } else {
                colors.foreground
            },
        )
    }
}

@Composable
private fun WatchStepRow(step: WatchStep) {
    val colors = AskHumanTheme.colors
    val running = step.state == "running" || step.state == "active"
    val failed = step.state == "failed" || step.state == "error"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Terminal,
            contentDescription = null,
            tint = when {
                failed -> colors.danger
                running -> colors.accent
                else -> colors.secondaryForeground
            },
            modifier = Modifier.size(14.dp),
        )
        val label = listOfNotNull(step.name?.takeIf { it.isNotBlank() }, step.objectLabel?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
            .ifBlank { step.kind }
        Text(
            text = label,
            style = AskHumanTextStyles.footnote,
            color = if (failed) colors.dangerInk else colors.foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Bottom composer for queueing/sending Agent interjections with attachments, queued recall/withdraw,
 * and Delivery Uncertainty confirmation alert.
 */
@Composable
fun InterjectBar(
    agent: AgentItem,
    mac: MacState?,
    interjectInfo: InterjectInfo?,
    backend: RemoteBackend,
    onInterjectUpdated: (InterjectInfo?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var draftText by remember(agent.id) { mutableStateOf("") }
    val attachments = remember(agent.id) { mutableStateListOf<UploadSource>() }
    var sending by remember(agent.id) { mutableStateOf(false) }
    var withdrawing by remember(agent.id) { mutableStateOf(false) }
    var errorMessage by remember(agent.id) { mutableStateOf<String?>(null) }
    var uncertaintyReason by remember(agent.id) { mutableStateOf<String?>(null) }
    var attachMenuOpen by remember { mutableStateOf(false) }

    val tooLargeMsg = stringResource(R.string.agents_attachment_too_large)
    val timedOutMsg = stringResource(R.string.agents_delivery_timed_out)
    val failedSendMsg = stringResource(DesignR.string.could_not_send)

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null || attachments.size >= Wire.MAX_REPLY_ATTACHMENTS) return@rememberLauncherForActivityResult
        scope.launch {
            val prepared = withContext(Dispatchers.IO) {
                MediaAttachmentHelper.prepareImageAttachment(context, uri)
            }
            when (prepared) {
                is MediaReadResult.Success -> {
                    attachments += UploadSource(
                        name = prepared.attachment.name,
                        mime = prepared.attachment.mimeType,
                        data = prepared.attachment.data,
                        isImage = true,
                    )
                }
                is MediaReadResult.TooLarge -> errorMessage = tooLargeMsg
                is MediaReadResult.Unreadable -> errorMessage = prepared.reason
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || attachments.size >= Wire.MAX_REPLY_ATTACHMENTS) return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) {
                MediaAttachmentHelper.readBoundedFile(context, uri, MediaAttachmentLimits.MAX_ASSET_BYTES)
            }
            when (read) {
                is MediaReadResult.Success -> {
                    attachments += UploadSource(
                        name = read.attachment.name,
                        mime = read.attachment.mimeType,
                        data = read.attachment.data,
                        isImage = read.attachment.mimeType.startsWith("image/"),
                    )
                }
                is MediaReadResult.TooLarge -> errorMessage = tooLargeMsg
                is MediaReadResult.Unreadable -> errorMessage = read.reason
            }
        }
    }

    val pendingCount = maxOf(agent.view.pendingInterject.toInt(), interjectInfo?.pending ?: 0)
    val canInterject = mac?.link == MacLink.ONLINE && mac.caps.interject && agent.view.canInterject.ok

    if (uncertaintyReason != null) {
        AlertDialog(
            onDismissRequest = { uncertaintyReason = null },
            title = { Text(stringResource(R.string.agents_delivery_uncertain_title)) },
            text = {
                Text(
                    uncertaintyReason
                        ?: stringResource(DesignR.string.the_message_may_have_been_sent_check_the_original_e2d284),
                )
            },
            confirmButton = {
                TextButton(onClick = { uncertaintyReason = null }) {
                    Text(stringResource(DesignR.string.done))
                }
            },
        )
    }

    Surface(
        color = colors.surface,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (pendingCount > 0) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.accent.copy(alpha = 0.10f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(DesignR.string.queued_the_agent_reads_it_at_its_next_step),
                                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.accent,
                            )
                            interjectInfo?.text?.takeIf { it.isNotBlank() }?.let { queued ->
                                Text(
                                    text = queued,
                                    style = AskHumanTextStyles.footnote,
                                    color = colors.foreground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        val queuedText = interjectInfo?.text?.takeIf { it.isNotBlank() }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (queuedText != null) {
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            withdrawing = true
                                            errorMessage = null
                                            try {
                                                backend.clearInterject(agent.macId, agent.agentKey)
                                                onInterjectUpdated(InterjectInfo(pending = 0, text = null))
                                                draftText = queuedText
                                            } catch (err: Throwable) {
                                                errorMessage = err.message ?: failedSendMsg
                                            } finally {
                                                withdrawing = false
                                            }
                                        }
                                    },
                                    enabled = !withdrawing && mac?.link == MacLink.ONLINE,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.semantics { testTag = "interject-edit-recall" },
                                ) {
                                    Text(stringResource(DesignR.string.edit), style = AskHumanTextStyles.caption2)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        withdrawing = true
                                        errorMessage = null
                                        try {
                                            backend.clearInterject(agent.macId, agent.agentKey)
                                            onInterjectUpdated(InterjectInfo(pending = 0, text = null))
                                        } catch (err: Throwable) {
                                            errorMessage = err.message ?: failedSendMsg
                                        } finally {
                                            withdrawing = false
                                        }
                                    }
                                },
                                enabled = !withdrawing && mac?.link == MacLink.ONLINE,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.semantics { testTag = "interject-withdraw" },
                            ) {
                                Text(stringResource(DesignR.string.withdraw), style = AskHumanTextStyles.caption2)
                            }
                        }
                    }
                }
            }

            if (attachments.isNotEmpty()) {
                FlowChipRow {
                    attachments.forEachIndexed { idx, file ->
                        FilterChip(
                            selected = true,
                            onClick = { attachments.removeAt(idx) },
                            label = {
                                Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingIcon = {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.agents_remove_cd),
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                        )
                    }
                }
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = AskHumanTextStyles.caption2,
                    color = colors.dangerInk,
                )
            }

            if (!canInterject) {
                val reason = when {
                    mac?.link != MacLink.ONLINE -> stringResource(DesignR.string.mac_offline)
                    !mac.caps.interject -> stringResource(R.string.agents_interject_unsupported)
                    !agent.view.canInterject.reason.isNullOrBlank() -> agent.view.canInterject.reason!!
                    else -> stringResource(DesignR.string.this_agent_cannot_receive_messages_from_the_phone)
                }
                Text(
                    text = reason,
                    style = AskHumanTextStyles.footnote,
                    color = colors.secondaryForeground,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box {
                        IconButton(
                            onClick = { attachMenuOpen = true },
                            enabled = !sending && attachments.size < Wire.MAX_REPLY_ATTACHMENTS,
                        ) {
                            Icon(Icons.Rounded.AttachFile, contentDescription = stringResource(DesignR.string.attachments))
                        }
                        DropdownMenu(expanded = attachMenuOpen, onDismissRequest = { attachMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.agents_photo)) },
                                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                onClick = {
                                    attachMenuOpen = false
                                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.agents_file)) },
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                                onClick = {
                                    attachMenuOpen = false
                                    filePicker.launch(arrayOf("*/*"))
                                },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = draftText,
                        onValueChange = { draftText = it },
                        placeholder = { Text(stringResource(DesignR.string.send_message)) },
                        maxLines = 4,
                        enabled = !sending,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { testTag = "interject-input" },
                    )

                    val canSend = !sending && (draftText.isNotBlank() || attachments.isNotEmpty())
                    IconButton(
                        onClick = {
                            val textToSend = draftText.trim()
                            val filesToSend = attachments.toList()
                            scope.launch {
                                sending = true
                                errorMessage = null
                                try {
                                    val outcome = backend.sendInterject(
                                        macId = agent.macId,
                                        agentKey = agent.agentKey,
                                        text = textToSend,
                                        files = filesToSend,
                                    )
                                    draftText = ""
                                    attachments.clear()
                                    if (outcome.status == "unknown" || outcome.status == "uncertain" || outcome.status == "left") {
                                        uncertaintyReason = context.getString(
                                            R.string.agents_delivery_uncertain_status,
                                            outcome.status,
                                        )
                                    } else {
                                        onInterjectUpdated(
                                            InterjectInfo(
                                                pending = outcome.pending,
                                                text = if (outcome.pending > 0) textToSend else null,
                                            ),
                                        )
                                    }
                                } catch (err: BackendException.TimedOut) {
                                    uncertaintyReason = timedOutMsg
                                } catch (err: Throwable) {
                                    errorMessage = err.message ?: failedSendMsg
                                } finally {
                                    sending = false
                                }
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                if (canSend) colors.accent else colors.tertiaryFill,
                                CircleShape,
                            )
                            .semantics { testTag = "interject-send" },
                    ) {
                        if (sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(DesignR.string.send),
                                tint = if (canSend) Color.White else colors.secondaryForeground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
