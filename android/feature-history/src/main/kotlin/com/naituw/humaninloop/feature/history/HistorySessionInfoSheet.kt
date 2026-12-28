package com.naituw.humaninloop.feature.history

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.engine.AppUiSnapshot
import com.naituw.humaninloop.engine.AppStore
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.engine.HistoryEntry
import com.naituw.humaninloop.engine.SessionTitleTimeline
import com.naituw.humaninloop.protocol.RequestSessionInfo
import com.naituw.humaninloop.protocol.SessionTitle
import com.naituw.humaninloop.protocol.TaskSpeed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR

private const val INITIAL_TITLE_HISTORY_ROWS = 6

/**
 * Half/full bottom sheet displaying full session metadata for a [HistoryEntry] (model, Max mode,
 * reasoning effort, speed, context usage, copyable workspace & session ID, expandable Title
 * History, and navigation actions to the live Agent or full Session History).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistorySessionInfoSheet(
    entry: HistoryEntry,
    snapshot: AppUiSnapshot,
    onDismiss: () -> Unit,
    onOpenAgent: (macId: String, agentKey: String) -> Unit,
    onOpenSessionHistory: (() -> Unit)? = null,
    backend: RemoteBackend? = null,
    store: AppStore? = null,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    var copiedField by remember { mutableStateOf<String?>(null) }
    var showsAllTitles by remember { mutableStateOf(false) }

    val agentKey = entry.request.agentKey
    val sessionId = remember(agentKey) { HistoryListLogic.extractSessionId(agentKey) }
    val info = entry.request.sessionInfo
    val mark = remember(snapshot.engine.marks, entry.macId, agentKey) {
        snapshot.engine.marks.mark(entry.macId, agentKey)?.let {
            SessionMarkDisplay(glyph = it.glyph, color = it.color, label = it.label)
        }
    }
    var freshTimeline by remember(entry.macId, agentKey) { mutableStateOf<SessionTitleTimeline?>(null) }
    var timelineFailed by remember(entry.macId, agentKey) { mutableStateOf(false) }
    LaunchedEffect(entry.macId, agentKey, backend) {
        if (backend == null || agentKey.isNullOrBlank() ||
            snapshot.engine.macs.none { it.id == entry.macId && it.caps.sessionHistory }
        ) return@LaunchedEffect
        try {
            val page = backend.sessionHistory(entry.macId, agentKey, beforeMs = 1, limit = 1)
            freshTimeline = SessionTitleTimeline.cleaned(page.titleHistory).takeIf { it.hasHistory }
            if (freshTimeline != null) store?.reloadHistoryAndTimelines()
        } catch (error: BackendException) {
            timelineFailed = true
        }
    }
    val timeline: SessionTitleTimeline? = freshTimeline ?: remember(snapshot.titleTimelines, entry.macId, agentKey) {
        if (agentKey.isNullOrBlank()) null else snapshot.titleTimelines["${entry.macId}|$agentKey"]
    }
    val liveAgentKey = remember(snapshot.engine.agents, entry.macId, agentKey) {
        if (agentKey != null && snapshot.engine.agent(entry.macId, agentKey) != null) agentKey else null
    }
    val sessionTitle = remember(entry.request.sessionTitle) {
        SessionTitle.clean(entry.request.sessionTitle)
    }
    val originLine = remember(entry) {
        listOf(entry.request.agent.label, entry.request.project.name, entry.macName)
            .filter { it.isNotBlank() }
            .joinToString(" \u00b7 ")
    }

    LaunchedEffect(copiedField) {
        if (copiedField != null) {
            delay(1_500L)
            copiedField = null
        }
    }

    fun copyValue(field: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(field, value))
        copiedField = field
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AskHumanSpacing.pageMargin)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Sheet title bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(DesignR.string.session_info),
                    color = colors.heading,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(DesignR.string.close),
                        tint = colors.secondaryForeground,
                    )
                }
            }

            // Header card
            AHCard {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    AgentBadge(
                        kind = entry.request.agent.kind,
                        label = entry.request.agent.label,
                        size = 40.dp,
                        mark = mark,
                        cutoutColor = colors.secondaryGroupedBackground,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = sessionTitle ?: entry.request.agent.label,
                                    color = colors.heading,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (mark != null) {
                                MarkLabelPill(mark = mark)
                            }
                        }
                        if (originLine.isNotEmpty()) {
                            Text(
                                text = originLine,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                            )
                        }
                    }
                }
            }

            // Model / Runtime specs card
            if (info != null && hasModelInfo(info)) {
                AHCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!info.model.isNullOrBlank()) {
                            LabeledInfoRow(label = stringResource(DesignR.string.model)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = info.model!!,
                                        color = colors.foreground,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (info.maxMode == true) {
                                        MaxModeCapsule()
                                    }
                                }
                            }
                        } else if (info.maxMode == true) {
                            LabeledInfoRow(label = stringResource(DesignR.string.max_mode)) {
                                MaxModeCapsule()
                            }
                        }

                        if (!info.reasoning.isNullOrBlank()) {
                            LabeledInfoRow(label = stringResource(DesignR.string.reasoning)) {
                                Text(
                                    text = formatEffortLabel(info.reasoning!!),
                                    color = colors.secondaryForeground,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }

                        if (info.speed != null) {
                            LabeledInfoRow(label = stringResource(DesignR.string.speed)) {
                                Text(
                                    text = stringResource(
                                        if (info.speed == TaskSpeed.FAST) DesignR.string.fast else DesignR.string.standard,
                                    ),
                                    color = colors.secondaryForeground,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }

                        val ctx = info.context
                        if (ctx != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LabeledInfoRow(label = stringResource(DesignR.string.context)) {
                                    Text(
                                        text = stringResource(DesignR.string.arg_pct_pct_left, ctx.remainingPercent),
                                        color = if (ctx.remainingPercent <= 15) {
                                            colors.attentionOrange
                                        } else {
                                            colors.secondaryForeground
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    )
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${HistoryListLogic.formatTokenCount(ctx.usedTokens)} / ${
                                            HistoryListLogic.formatTokenCount(ctx.windowTokens)
                                        }",
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.caption2.copy(fontFeatureSettings = "tnum"),
                                    )
                                    if (ctx.estimated) {
                                        Text(
                                            text = stringResource(DesignR.string.estimated),
                                            color = colors.marker,
                                            style = AskHumanTextStyles.caption2,
                                        )
                                    }
                                }
                            }
                        }

                        val reportedMs = info.reportedAt
                        if (reportedMs != null && reportedMs > 0L) {
                            AHInsetDivider(startIndent = 0.dp)
                            Text(
                                text = stringResource(
                                    DesignR.string.reported_arg,
                                    HistoryListLogic.formatDetailDateTime(reportedMs),
                                ),
                                color = colors.marker,
                                style = AskHumanTextStyles.caption2,
                            )
                        }
                    }
                }
            }

            // Copyable Workspace & Session ID card
            val workspace = info?.workspace?.takeIf { it.isNotBlank() }
            if (workspace != null || sessionId != null) {
                AHCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (workspace != null) {
                            CopyableSessionField(
                                label = stringResource(DesignR.string.workspace),
                                value = workspace,
                                copied = copiedField == "workspace",
                                onCopy = { copyValue("workspace", workspace) },
                            )
                        }
                        if (workspace != null && sessionId != null) {
                            AHInsetDivider(startIndent = 0.dp)
                        }
                        if (sessionId != null) {
                            CopyableSessionField(
                                label = stringResource(DesignR.string.session_id),
                                value = sessionId,
                                copied = copiedField == "sessionId",
                                onCopy = { copyValue("sessionId", sessionId) },
                            )
                        }
                    }
                }
            }

            // Expandable Title History card
            if (timelineFailed) {
                Text(stringResource(DesignR.string.cant_reach_the_computer), color = colors.secondaryForeground)
            }
            if (timeline != null && timeline.hasHistory) {
                val allRows = timeline.rows
                val visibleRows = if (showsAllTitles) allRows else allRows.take(INITIAL_TITLE_HISTORY_ROWS)
                AHCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(DesignR.string.title_history),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        )
                        visibleRows.forEachIndexed { idx, row ->
                            if (idx > 0) {
                                AHInsetDivider(startIndent = 0.dp)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SelectionContainer(modifier = Modifier.weight(1f, fill = false)) {
                                        Text(
                                            text = row.title,
                                            color = colors.foreground,
                                            style = AskHumanTextStyles.subheadline,
                                        )
                                    }
                                    if (row.isCurrent) {
                                        Text(
                                            text = stringResource(DesignR.string.now),
                                            color = colors.accent,
                                            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                            modifier = Modifier
                                                .background(colors.accent.copy(alpha = 0.14f), CircleShape)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                val sourceText = when (row.source) {
                                    SessionTitleTimeline.Source.AGENT -> stringResource(DesignR.string.set_by_the_agent)
                                    SessionTitleTimeline.Source.MANUAL -> stringResource(DesignR.string.renamed_by_you)
                                    SessionTitleTimeline.Source.AUTO -> stringResource(DesignR.string.automatic_title)
                                    null -> null
                                }
                                val caption = listOfNotNull(
                                    HistoryListLogic.formatDetailDateTime(row.startedMs),
                                    sourceText,
                                ).joinToString(" \u00b7 ")
                                Text(
                                    text = caption,
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.caption2,
                                )
                            }
                        }
                        if (allRows.size > INITIAL_TITLE_HISTORY_ROWS) {
                            TextButton(
                                onClick = { showsAllTitles = !showsAllTitles },
                            ) {
                                Text(
                                    text = if (showsAllTitles) {
                                        stringResource(DesignR.string.show_less)
                                    } else {
                                        stringResource(DesignR.string.show_all_arg_titles, allRows.size)
                                    },
                                    color = colors.accent,
                                )
                            }
                        }
                    }
                }
            }

            // Navigation actions (View Live Agent & Session History)
            if (liveAgentKey != null || onOpenSessionHistory != null) {
                AHCard(padding = 4.dp) {
                    if (liveAgentKey != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                                        onDismiss()
                                        onOpenAgent(entry.macId, liveAgentKey)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MonitorHeart,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(DesignR.string.view_live_agent),
                                color = colors.accent,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            )
                        }
                    }
                    if (liveAgentKey != null && onOpenSessionHistory != null) {
                        AHInsetDivider(startIndent = 12.dp)
                    }
                    if (onOpenSessionHistory != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    scope.launch { sheetState.hide() }.invokeOnCompletion {
                                        onDismiss()
                                        onOpenSessionHistory()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(DesignR.string.session_history),
                                color = colors.accent,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
internal fun MaxModeCapsule(modifier: Modifier = Modifier) {
    val colors = AskHumanTheme.colors
    Text(
        text = stringResource(DesignR.string.max),
        color = colors.danger,
        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.Bold),
        modifier = modifier
            .background(colors.danger.copy(alpha = 0.14f), CircleShape)
            .padding(horizontal = 6.dp, vertical = 1.5.dp),
    )
}

@Composable
private fun LabeledInfoRow(
    label: String,
    value: @Composable () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.secondaryForeground,
            style = MaterialTheme.typography.bodyMedium,
        )
        Box(modifier = Modifier.padding(start = 12.dp)) {
            value()
        }
    }
}

@Composable
private fun CopyableSessionField(
    label: String,
    value: String,
    copied: Boolean,
    onCopy: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onCopy) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = if (copied) colors.success else colors.accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = stringResource(if (copied) DesignR.string.copied else DesignR.string.copy),
                    color = if (copied) colors.success else colors.accent,
                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        SelectionContainer {
            Text(
                text = value,
                color = colors.foreground,
                style = AskHumanTextStyles.footnote.copy(fontFamily = FontFamily.Monospace),
            )
        }
    }
}

private fun hasModelInfo(info: RequestSessionInfo): Boolean =
    !info.model.isNullOrBlank() ||
        !info.reasoning.isNullOrBlank() ||
        info.speed != null ||
        info.maxMode == true ||
        info.context != null

@Composable
private fun formatEffortLabel(raw: String): String = when (raw.lowercase()) {
    "none" -> stringResource(DesignR.string.none)
    "minimal" -> stringResource(DesignR.string.minimal)
    "low" -> stringResource(DesignR.string.low)
    "medium" -> stringResource(DesignR.string.medium)
    "high" -> stringResource(DesignR.string.high)
    "xhigh" -> stringResource(DesignR.string.extra_high)
    "max" -> stringResource(DesignR.string.max)
    else -> raw
}
