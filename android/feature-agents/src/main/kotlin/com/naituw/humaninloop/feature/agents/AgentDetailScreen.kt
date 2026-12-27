package com.naituw.humaninloop.feature.agents

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.material.icons.rounded.MoreVert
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHFrostedBottomBar
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.CollaborationBadgeKind
import com.naituw.humaninloop.design.CollaborationChip
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.GlassHeaderDefaults
import com.naituw.humaninloop.design.LocalReduceMotion
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.ShimmerText
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.AwaySessionMode
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineEvent
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InterjectInfo
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.WatchFrameData
import com.naituw.humaninloop.engine.WatchState
import com.naituw.humaninloop.engine.WatchStep
import com.naituw.humaninloop.engine.WatchTextPresentation
import com.naituw.humaninloop.engine.WatchTodo
import com.naituw.humaninloop.protocol.AwaySessionSetting
import com.naituw.humaninloop.store.DraftStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live detail screen for a single Agent session: WatchCard (with a reading pause
 * and "New content" resume pill), SessionAwayRow, Plan checklist, Steps timeline, and InterjectBar.
 */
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
    draftStore: DraftStore? = null,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val current = engineState.agent(macId, agentKey)
    val mac = engineState.macs.firstOrNull { it.id == macId }
    val offline = mac?.link != MacLink.ONLINE
    var lastAgent by remember(macId, agentKey) { mutableStateOf(current) }
    LaunchedEffect(current) { if (current != null) lastAgent = current }
    val agent = current ?: lastAgent.takeIf { offline }
    val watchKey = AgentItem.key(macId, agentKey)
    val watchState = engineState.watches[watchKey]
    val mark = engineState.marks.mark(macId, agentKey)
    val markBlockReason = remember(mac) { AgentCapabilityGating.sessionMarkEditBlockReason(mac) }
    val canEditMarks = markBlockReason == null
    val editDisabledReason = localizedMarkEditBlockReason(markBlockReason, mac?.name)
    val listState = rememberLazyListState()
    val isScrolled = rememberIsHeaderScrolled(listState)
    var overflowOpen by remember { mutableStateOf(false) }

    val queueSize = current?.view?.pendingInterject ?: 0L
    var interjectInfo by remember(watchKey, queueSize, offline) { mutableStateOf<InterjectInfo?>(null) }

    var actionError by remember(watchKey) { mutableStateOf<String?>(null) }
    val fallback = stringResource(R.string.agents_action_failed)
    suspend fun perform(action: suspend () -> Unit) {
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            actionError = error.message ?: fallback
        }
    }

    LaunchedEffect(backend, watchKey) {
        try {
            perform { backend.watch(macId, agentKey, open = true) }
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { perform { backend.watch(macId, agentKey, open = false) } }
        }
    }
    var consumption by remember(watchKey) { mutableStateOf(0) }
    LaunchedEffect(backend, watchKey, offline, queueSize, consumption) {
        if (offline || queueSize == 0L) return@LaunchedEffect
        perform { interjectInfo = backend.queryInterject(macId, agentKey) }
    }
    LaunchedEffect(backend, watchKey) {
        backend.events.collect { event ->
            if (event is EngineEvent.InterjectConsumed && event.macId == macId && event.agentKey == agentKey) {
                interjectInfo = InterjectInfo(0, null)
                consumption++
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            AHDetailTopHeader(
                title = agent?.view?.title?.ifBlank { agent.view.kindLabel }
                    ?: stringResource(DesignR.string.agents),
                subtitle = agent?.let {
                    val project = it.view.project.name.ifBlank { it.view.kindLabel }
                    "$project · ${it.macName}"
                },
                isScrolled = agent != null && isScrolled,
                onBack = onBack,
                backContentDescription = stringResource(R.string.agents_back_cd),
                onTitleClick = if (agent != null && canEditMarks) {
                    { onEditMarkAndTitle(agent) }
                } else {
                    null
                },
                actions = {
                    if (agent != null) {
                        AHGlassIconButton(
                            icon = Icons.Rounded.Edit,
                            contentDescription = stringResource(DesignR.string.edit_mark_and_title),
                            onClick = { onEditMarkAndTitle(agent) },
                            enabled = canEditMarks,
                        )
                        AHGlassIconButton(
                            icon = Icons.Rounded.History,
                            contentDescription = stringResource(DesignR.string.session_history),
                            onClick = { onOpenSessionHistory(macId, agentKey) },
                        )
                        Box {
                            AHGlassIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.agents_session_actions_cd),
                                onClick = { overflowOpen = true },
                                active = agent.view.followed,
                            )
                            DropdownMenu(
                                expanded = overflowOpen,
                                onDismissRequest = { overflowOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (agent.view.followed) {
                                                    R.string.agents_unfollow_session
                                                } else {
                                                    R.string.agents_follow_session
                                                },
                                            ),
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (agent.view.followed) {
                                                Icons.Rounded.NotificationsOff
                                            } else {
                                                Icons.Rounded.Notifications
                                            },
                                            contentDescription = null,
                                            tint = if (agent.view.followed) {
                                                colors.accent
                                            } else {
                                                colors.secondaryForeground
                                            },
                                        )
                                    },
                                    enabled = mac?.link == MacLink.ONLINE,
                                    onClick = {
                                        overflowOpen = false
                                        scope.launch {
                                            perform {
                                                backend.setFollow(macId, agentKey, !agent.view.followed)
                                            }
                                        }
                                    },
                                )
                                val reqId = agent.view.waitingRequestId
                                if (reqId != null && agent.waitsForHuman) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(DesignR.string.waiting_for_your_reply)) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                                contentDescription = null,
                                                tint = colors.attentionOrange,
                                            )
                                        },
                                        onClick = {
                                            overflowOpen = false
                                            onOpenPendingRequest(macId, reqId)
                                        },
                                    )
                                }
                                if (!canEditMarks && editDisabledReason != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(stringResource(DesignR.string.edit_mark_and_title_2e3fe7))
                                                Text(
                                                    text = editDisabledReason,
                                                    style = AskHumanTextStyles.caption2,
                                                    color = colors.secondaryForeground,
                                                )
                                            }
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                        enabled = false,
                                        onClick = {},
                                    )
                                }
                            }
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
                    onReviewHistory = { onOpenSessionHistory(macId, agentKey) },
                    draftStore = draftStore,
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
                    title = stringResource(if (offline) DesignR.string.mac_offline else DesignR.string.ended),
                    description = if (offline) mac?.name.orEmpty() else stringResource(DesignR.string.the_mac_no_longer_lists_this_session),
                )
            }
            return@Scaffold
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = AskHumanSpacing.pageMargin, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            actionError?.let { message ->
                item(key = "action-error") {
                    Text(message, color = colors.dangerInk, modifier = Modifier.clickable { actionError = null })
                }
            }
            item(key = "agent-header") {
                AgentDetailHeaderCard(
                    agent = agent,
                    mark = mark,
                    watchFrame = watchState?.frame,
                    offline = offline,
                    backend = backend,
                    editDisabledReason = editDisabledReason,
                    onEdit = { onEditMarkAndTitle(agent) },
                    pendingPreview = agent.view.waitingPreview?.takeIf { it.isNotBlank() }
                        ?: engineState.inbox.firstOrNull {
                            it.macId == macId && it.requestId == agent.view.waitingRequestId
                        }?.summary?.preview,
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
                                perform {
                                    backend.setSessionAway(macId, agent.view.sessionId, setting)
                                }
                            }
                        },
                    )
                }
            }

            if (!offline) {
                item(key = "watch-card") {
                    WatchCard(
                        agent = agent,
                        watchState = watchState,
                        onOpenTodoRef = onOpenTodoRef,
                        onOpenLink = onOpenLink,
                    )
                }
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
    offline: Boolean,
    backend: RemoteBackend,
    editDisabledReason: String?,
    onEdit: () -> Unit,
    pendingPreview: String?,
    onOpenPendingRequest: (macId: String, requestId: String) -> Unit,
    onOpenSessionHistory: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val markDisplay = remember(mark) { mark?.toMarkDisplay() }
    var quickActions by remember(agent.id) { mutableStateOf(false) }
    val markAction = Modifier.clickable(onClickLabel = stringResource(DesignR.string.edit_mark_and_title)) {
        quickActions = true
    }

    AHCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box {
                AgentBadge(
                    kind = agent.view.kind,
                    label = agent.view.kindLabel,
                    size = 46.dp,
                    mark = markDisplay,
                    cutoutColor = colors.secondaryGroupedBackground,
                    modifier = markAction,
                    spoken = true,
                )
                MarkQuickActions(
                    expanded = quickActions,
                    agent = agent,
                    hasMark = mark != null,
                    disabledReason = editDisabledReason,
                    backend = backend,
                    onEdit = onEdit,
                    onDismiss = { quickActions = false },
                )
            }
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
                        MarkLabelPill(mark = markDisplay, modifier = markAction)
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
                offline -> stringResource(DesignR.string.mac_offline) to colors.warningInk
                agent.waitsForHuman ->
                    stringResource(DesignR.string.waiting_for_you) to colors.attentionOrange
                agent.isWorking || agent.isWaiting -> stringResource(DesignR.string.working) to colors.accent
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

            if (agent.view.silent || agent.view.supervisorSessionId != null) {
                agent.view.spawnLabel?.takeIf { it.isNotBlank() }?.let {
                    CollaborationChip(CollaborationBadgeKind.SubAgent(it))
                }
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
        if (agent.waitsForHuman) {
            pendingPreview?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = AskHumanTextStyles.footnote,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        if (waitingReqId != null && agent.waitsForHuman) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = { onOpenPendingRequest(agent.macId, waitingReqId) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.attentionOrange,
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
            RelativeTimeText(
                epochMillis = agent.view.lastActivityAt,
                style = AskHumanTextStyles.footnote.copy(fontFeatureSettings = "tnum"),
            )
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
                tint = if (AwayOverview.isAway(agent.view.sessionId, mac, agent.view.kind)) colors.awayTint else colors.secondaryForeground,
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
 * - Touch and scrolling pause replacement through the end of the reading lease.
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

    val latest = frame?.readingText()
    LaunchedEffect(agent.id, latest) {
        presentation = presentation.receive(latest, System.currentTimeMillis())
    }

    var fingerDown by remember(agent.id) { mutableStateOf(false) }
    var scrolling by remember(agent.id) { mutableStateOf(false) }
    LaunchedEffect(agent.id, previewScroll) {
        snapshotFlow { previewScroll.isScrollInProgress }.collect { moving ->
            scrolling = moving
            if (moving) presentation = presentation.touchBegan()
            else if (!fingerDown) presentation = presentation.touchEnded(System.currentTimeMillis())
        }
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
                color = if (frame != null && watchState.closed == null && agent.isWorking) colors.success else colors.secondaryForeground,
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

        val markdownText = presentation.displayed?.text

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
                    .pointerInput(agent.id) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            fingerDown = true
                            presentation = presentation.touchBegan()
                            try {
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                } while (event.changes.any { it.pressed })
                            } finally {
                                fingerDown = false
                                if (!scrolling) {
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
            AHInsetDivider(startIndent = 0.dp)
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
                        todos.count { it.state == "completed" || it.state == "done" },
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
            AHInsetDivider(startIndent = 0.dp)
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
        "inProgress", "in_progress", "active" -> Icons.Rounded.Schedule to colors.accent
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
    val running = step.state == "running" || step.state == "active" || step.state == "inProgress"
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
        val operation = if (step.kind == "other") step.name ?: step.kind else step.kind
        val verb = when (operation.lowercase()) {
            "read" -> stringResource(DesignR.string.read)
            "write" -> stringResource(R.string.agents_op_write)
            "edit" -> stringResource(DesignR.string.edited)
            "run", "bash", "shell" -> stringResource(DesignR.string.ran)
            "search", "grep", "glob" -> stringResource(R.string.agents_op_search)
            else -> step.name?.takeIf { it.isNotBlank() } ?: step.kind
        }
        val target = step.objectLabel?.takeIf { it.isNotBlank() }
            ?: step.name?.takeIf { it.isNotBlank() && !it.equals(operation, ignoreCase = true) }
        val label = listOfNotNull(verb, target).joinToString(" ")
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
    draftStore: DraftStore? = null,
    onReviewHistory: (() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reduceMotion = LocalReduceMotion.current

    val session = agentsViewModel(backend)
    val pending = session.pendingMessages[agent.id]
    val editor = remember(draftStore, agent.id) {
        AgentDraftSession(draftStore, agent.macId, agentKey = agent.agentKey)
    }
    LaunchedEffect(editor) {
        editor.restore()
        if (pending != null) {
            editor.attachments.clear()
            editor.attachments.addAll(pending.files)
        }
    }
    if (!editor.ready) return
    var draftText by remember(editor) { mutableStateOf(pending?.text ?: editor.restoredText.orEmpty()) }
    val attachments = editor.attachments
    LaunchedEffect(editor) { editor.observe({ draftText }) }
    var sending by remember(agent.id) { mutableStateOf(false) }
    var withdrawing by remember(agent.id) { mutableStateOf(false) }
    var errorMessage by remember(agent.id) { mutableStateOf<String?>(null) }
    var uncertaintyReason by remember(agent.id) { mutableStateOf<String?>(null) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var inputFocused by remember { mutableStateOf(false) }

    val timedOutMsg = stringResource(R.string.agents_delivery_timed_out)
    val failedSendMsg = stringResource(DesignR.string.could_not_send)
    val reviewMessage = stringResource(DesignR.string.the_message_may_have_been_sent_check_the_original_e2d284)
    val locked = sending || withdrawing || pending != null
    val picker = rememberAgentAttachmentPicker(editor, locked) { errorMessage = it }
    val queue = pendingQueue(agent.view.pendingInterject, interjectInfo)
    val pendingCount = queue.pending
    val canInterject = mac?.link == MacLink.ONLINE && mac.caps.interject && agent.view.canInterject.ok

    fun accepted() {
        session.pendingMessages.remove(agent.id)
        uncertaintyReason = null
        draftText = ""
        attachments.clear()
    }

    fun send(attempt: InterjectAttempt) {
        if (sending || withdrawing || picker.preparing || !canInterject) return
        sending = true
        errorMessage = null
        uncertaintyReason = null
        // Pin before the first suspend point. Navigation can cancel an in-flight acknowledgement.
        session.pendingMessages[agent.id] = attempt
        scope.launch {
            try {
                val outcome = backend.sendInterject(
                    macId = agent.macId,
                    agentKey = agent.agentKey,
                    text = attempt.text,
                    files = attempt.files,
                    clientMsgId = attempt.clientMsgId,
                )
                if (needsDeliveryReview(outcome.status)) {
                    uncertaintyReason = context.getString(R.string.agents_delivery_uncertain_status, outcome.status)
                } else {
                    accepted()
                    onInterjectUpdated(InterjectInfo(outcome.pending, null))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: BackendException.Rejected) {
                if (needsDeliveryReview(error.reason)) {
                    uncertaintyReason = context.getString(R.string.agents_delivery_uncertain_status, error.reason)
                } else {
                    session.pendingMessages.remove(agent.id)
                    editor.rotateUploadIds()
                    errorMessage = error.reason
                }
            } catch (error: BackendException.TimedOut) {
                uncertaintyReason = timedOutMsg
            } catch (error: Exception) {
                uncertaintyReason = error.message ?: failedSendMsg
            } finally {
                sending = false
            }
        }
    }

    fun changeQueue(recall: Boolean) {
        if (withdrawing || sending || pending != null) return
        withdrawing = true
        errorMessage = null
        scope.launch {
            try {
                if (recall) {
                    val result = backend.recallInterject(agent.macId, agent.agentKey)
                    draftText = mergeRecall(result.text, draftText)
                    onInterjectUpdated(result.copy(text = null))
                    if (result.recalled == 0L) errorMessage = context.getString(R.string.agents_no_editable_messages)
                } else {
                    val remaining = backend.clearInterject(agent.macId, agent.agentKey)
                    onInterjectUpdated(InterjectInfo(remaining, null))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.message ?: failedSendMsg
            } finally {
                withdrawing = false
            }
        }
    }

    if (uncertaintyReason != null && pending != null) {
        AlertDialog(
            onDismissRequest = { uncertaintyReason = null },
            title = { Text(stringResource(R.string.agents_delivery_uncertain_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uncertaintyReason ?: reviewMessage)
                    Text(pending.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    pending.files.forEach { Text(it.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    if (onReviewHistory != null) {
                        TextButton(onClick = {
                            uncertaintyReason = null
                            onReviewHistory()
                        }) {
                            Text(stringResource(DesignR.string.session_history))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = canInterject && !sending, onClick = { send(pending) }) {
                    Text(stringResource(R.string.agents_retry_message))
                }
            },
            dismissButton = {
                TextButton(onClick = { accepted() }) {
                    Text(stringResource(R.string.agents_already_delivered))
                }
            },
        )
    }

    AHFrostedBottomBar(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (pending != null && !sending) {
                TextButton(onClick = { uncertaintyReason = reviewMessage }) {
                    Text(stringResource(R.string.agents_review_delivery))
                }
            }
            if (picker.preparing) Text(stringResource(R.string.agents_preparing_attachment))
            DraftSaveWarning(editor)
            if (editor.missingFiles) Text(stringResource(R.string.agents_attachment_unreadable), color = colors.dangerInk)
            if (pendingCount > 0) {
                val queuedShape = RoundedCornerShape(14.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(queuedShape)
                        .background(colors.accent.copy(alpha = 0.10f), queuedShape)
                        .border(0.5.dp, colors.accent.copy(alpha = 0.22f), queuedShape),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    R.string.agents_interject_count,
                                    stringResource(DesignR.string.queued_the_agent_reads_it_at_its_next_step),
                                    pendingCount,
                                ),
                                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.accent,
                            )
                            queue.text?.takeIf { it.isNotBlank() }?.let { queued ->
                                Text(
                                    text = queued,
                                    style = AskHumanTextStyles.footnote,
                                    color = colors.foreground,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (queue.editable != 0L) {
                                TextButton(
                                    onClick = { changeQueue(recall = true) },
                                    enabled = !locked && mac?.link == MacLink.ONLINE,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.semantics { testTag = "interject-edit-recall" },
                                ) {
                                    Text(stringResource(DesignR.string.edit), style = AskHumanTextStyles.caption2)
                                }
                            }
                            OutlinedButton(
                                onClick = { changeQueue(recall = false) },
                                enabled = !locked && mac?.link == MacLink.ONLINE,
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
                FlowChipRow(modifier = Modifier.padding(horizontal = 4.dp)) {
                    attachments.forEachIndexed { idx, file ->
                        FilterChip(
                            selected = true,
                            onClick = { attachments.removeAt(idx) },
                            enabled = !locked,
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
                    modifier = Modifier.padding(horizontal = 4.dp),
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
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                )
            }
            if (canInterject || draftText.isNotEmpty() || attachments.isNotEmpty()) {
                val inputShape = RoundedCornerShape(14.dp)
                val inputBorderColor = when {
                    inputFocused -> colors.accent.copy(alpha = 0.72f)
                    colors.isDark -> Color.White.copy(alpha = 0.10f)
                    else -> Color.Black.copy(alpha = 0.08f)
                }
                val canSend = canInterject && !locked && !picker.preparing && (draftText.isNotBlank() || attachments.isNotEmpty())
                val sendInteraction = remember { MutableInteractionSource() }
                val sendPressed by sendInteraction.collectIsPressedAsState()
                val sendScale by animateFloatAsState(
                    targetValue = if (sendPressed && canSend && !reduceMotion) {
                        GlassHeaderDefaults.PressScale
                    } else {
                        1f
                    },
                    animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
                    label = "interject-send-scale",
                )
                val sendFill = when {
                    sending || canSend -> colors.accent
                    colors.isDark -> Color.White.copy(alpha = 0.08f)
                    else -> colors.tertiaryFill
                }
                val sendLabel = stringResource(DesignR.string.send)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box {
                        AHGlassIconButton(
                            icon = Icons.Rounded.AttachFile,
                            contentDescription = stringResource(DesignR.string.attachments),
                            onClick = { attachMenuOpen = true },
                            enabled = canInterject && picker.enabled,
                            badgeCount = attachments.size,
                        )
                        DropdownMenu(expanded = attachMenuOpen, onDismissRequest = { attachMenuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.agents_photo)) },
                                leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                onClick = {
                                    attachMenuOpen = false
                                    picker.photo()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.agents_file)) },
                                leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                                onClick = {
                                    attachMenuOpen = false
                                    picker.file()
                                },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 2.dp)
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(inputShape)
                            .background(colors.secondaryBackground, inputShape)
                            .border(
                                width = if (inputFocused) 1.dp else 0.75.dp,
                                color = inputBorderColor,
                                shape = inputShape,
                            )
                            .padding(horizontal = 13.dp, vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = draftText,
                            onValueChange = { draftText = it },
                            enabled = !locked,
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
                            cursorBrush = SolidColor(colors.accent),
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (draftText.isEmpty()) {
                                        Text(
                                            text = stringResource(DesignR.string.send_message),
                                            color = colors.secondaryForeground,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { inputFocused = it.isFocused }
                                .semantics { testTag = "interject-input" },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = AskHumanSpacing.minTouchTarget,
                                minHeight = AskHumanSpacing.minTouchTarget,
                            )
                            .clickable(
                                enabled = canSend,
                                role = Role.Button,
                                interactionSource = sendInteraction,
                                indication = null,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    send(editor.interjection(draftText))
                                },
                            )
                            .semantics {
                                testTag = "interject-send"
                                contentDescription = sendLabel
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(GlassHeaderDefaults.IconButtonVisualSize)
                                .graphicsLayer {
                                    scaleX = sendScale
                                    scaleY = sendScale
                                }
                                .then(
                                    if (canSend || sending) {
                                        Modifier.shadow(
                                            elevation = 4.dp,
                                            shape = CircleShape,
                                            ambientColor = colors.accent.copy(alpha = 0.25f),
                                            spotColor = colors.accent.copy(alpha = 0.35f),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clip(CircleShape)
                                .background(sendFill, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (sending) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = if (canSend) {
                                        Color.White
                                    } else {
                                        colors.secondaryForeground.copy(alpha = 0.55f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
