package com.naituw.humaninloop.feature.request

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.ShimmerText
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.SessionTitleTimeline
import com.naituw.humaninloop.markdown.PreviewLine
import com.naituw.humaninloop.protocol.AssetRef
import com.naituw.humaninloop.protocol.SessionExchange
import com.naituw.humaninloop.protocol.SessionNoteReplyDelivery
import com.naituw.humaninloop.protocol.TaskSpeed
import java.text.DateFormat
import java.util.Date

/** Upward pagination state for `SessionThreadView` (`backend.sessionHistory`, 8 exchanges/page). */
data class SessionHistoryUiState(
    val exchanges: List<SessionExchange> = emptyList(),
    val loading: Boolean = false,
    val loadedOnce: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionThreadView(
    enabled: Boolean,
    history: SessionHistoryUiState,
    onLoadMore: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (enabled && history.hasMore) {
        PullToRefreshBox(isRefreshing = history.loading, onRefresh = onLoadMore) { content() }
    } else {
        content()
    }
}

/**
 * Top pull/tap header for loading earlier exchanges of this Agent session above the current request.
 */
@Composable
internal fun SessionHistoryPullRow(
    state: SessionHistoryUiState,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            state.loading -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = colors.secondaryForeground,
                        modifier = Modifier.size(16.dp),
                    )
                    ShimmerText(
                        text = stringResource(DesignR.string.loading_history),
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }
            state.error != null -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.cant_reach_the_computer),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                    TextButton(onClick = onLoadMore) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(stringResource(DesignR.string.try_again))
                    }
                }
            }
            state.loadedOnce && !state.hasMore -> {
                Text(
                    text = stringResource(DesignR.string.no_earlier_records),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }
            else -> {
                TextButton(onClick = onLoadMore) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = colors.secondaryForeground,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = stringResource(
                            if (state.loadedOnce) {
                                DesignR.string.pull_down_to_load_earlier_records
                            } else {
                                DesignR.string.pull_down_to_see_this_sessions_history
                            },
                        ),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }
        }
    }
}

/**
 * Collapsible historical exchange card matching iOS `SessionExchangeCard`.
 * Automatic replies (Away / Mute) are dimmed to 0.6f alpha.
 */
@Composable
internal fun SessionExchangeCard(
    exchange: SessionExchange,
    onOpenPicture: (AssetRef) -> Unit,
    onOpenTodoRef: (String) -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember(exchange.id) { mutableStateOf(false) }
    val isAutomatic = exchange.channel == "away" || exchange.channel == "mute"
    val channelLabel = channelDisplayLabel(exchange.channel)

    AHCard(
        modifier = modifier
            .alpha(if (isAutomatic) 0.6f else 1f)
            .clickable { expanded = !expanded },
        padding = 12.dp,
        tint = when {
            exchange.awayReport -> colors.awayReportTint
            exchange.isNote -> colors.noteTint
            else -> null
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RelativeTimeText(
                epochMillis = exchange.at,
                style = AskHumanTextStyles.caption2,
            )
            AHChip(
                text = channelLabel,
                tint = if (isAutomatic) colors.awayTint else colors.secondaryForeground,
            )
            if (exchange.awayReport) {
                AHChip(text = stringResource(DesignR.string.away_report), tint = colors.awayReportInk)
            } else if (exchange.isNote) {
                AHChip(text = stringResource(DesignR.string.note), tint = colors.noteInk)
            }
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.secondaryForeground,
                modifier = Modifier.size(18.dp),
            )
        }

        if (exchange.message.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            if (expanded) {
                NativeMarkdownView(
                    markdown = exchange.message,
                    baseStyle = AskHumanTextStyles.subheadline,
                    onTodoClick = onOpenTodoRef,
                    onLinkClick = onOpenLink,
                )
            } else {
                Text(
                    text = PreviewLine.make(exchange.message, max = 220),
                    color = colors.foreground,
                    style = AskHumanTextStyles.subheadline,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (exchange.pictures.isNotEmpty()) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowChipRow {
                exchange.pictures.take(if (expanded) exchange.pictures.size else 4).forEach { pic ->
                    AHChip(
                        text = pic.name,
                        icon = Icons.Rounded.AttachFile,
                        tint = colors.accent,
                        modifier = Modifier.clickable { onOpenPicture(pic) },
                    )
                }
            }
        }

        val shownQuestions = if (expanded) exchange.qs else exchange.qs.take(2)
        if (shownQuestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shownQuestions.forEach { q ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.secondaryBackground)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (q.text.isNotBlank()) {
                            Text(
                                text = q.text,
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote,
                                maxLines = if (expanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (q.selected.isNotEmpty()) {
                            FlowChipRow {
                                q.selected.forEach { sel ->
                                    AHChip(text = sel, tint = colors.accent)
                                }
                            }
                        }
                        if (!q.input.isNullOrBlank()) {
                            Text(
                                text = q.input!!,
                                color = colors.foreground,
                                style = AskHumanTextStyles.subheadline,
                                maxLines = if (expanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (!expanded && exchange.qs.size > 2) {
                    Text(
                        text = pluralStringResource(
                            DesignR.plurals.arg_more_questions,
                            exchange.qs.size - 2,
                            exchange.qs.size - 2,
                        ),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.caption2,
                    )
                }
            }
        }

        exchange.noteReply?.let { reply ->
            Spacer(modifier = Modifier.height(6.dp))
            val deliveryLabel = when (reply.delivery) {
                SessionNoteReplyDelivery.Interject -> stringResource(DesignR.string.interjected)
                SessionNoteReplyDelivery.Wake -> stringResource(DesignR.string.woke_the_agent)
                is SessionNoteReplyDelivery.Unknown -> stringResource(DesignR.string.received)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AHChip(text = deliveryLabel, tint = colors.noteInk)
                if (reply.text.isNotBlank()) {
                    Text(
                        text = reply.text,
                        color = colors.foreground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val totalAnnotations = exchange.notes.toInt() + exchange.attachmentAnnotations.sumOf {
            it.entries.size + it.marks.size + it.htmlEntries.size
        }
        if (exchange.attachments > 0 || totalAnnotations > 0) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowChipRow {
                if (exchange.attachments > 0) {
                    AHChip(
                        text = pluralStringResource(
                            DesignR.plurals.arg_attachments,
                            exchange.attachments.toInt(),
                            exchange.attachments.toInt(),
                        ),
                        icon = Icons.Rounded.AttachFile,
                    )
                }
                if (totalAnnotations > 0) {
                    AHChip(
                        text = pluralStringResource(
                            DesignR.plurals.arg_annotations,
                            totalAnnotations,
                            totalAnnotations,
                        ),
                        icon = Icons.AutoMirrored.Rounded.Notes,
                        tint = colors.annotationPurple,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CurrentRequestDivider(modifier: Modifier = Modifier) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = colors.separator)
        Text(
            text = stringResource(DesignR.string.current_request),
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
        )
        HorizontalDivider(modifier = Modifier.weight(1f), color = colors.separator)
    }
}

@Composable
internal fun SessionReturnCapsule(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = colors.surface,
        shadowElevation = 6.dp,
        modifier = modifier.border(0.5.dp, colors.hairline, CircleShape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(DesignR.string.back_to_current_request),
                color = colors.accent,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

/**
 * Modal bottom sheet presenting full session metadata: model, reasoning effort, speed, context
 * `% left`, copyable workspace path & session ID, expandable Title History timeline, and actions
 * to open Live Agent or edit Session Mark & Title.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SessionInfoSheet(
    item: InboxItem,
    mark: SessionMarkDisplay?,
    timeline: SessionTitleTimeline?,
    canEditMark: Boolean,
    onDismiss: () -> Unit,
    onOpenLiveAgent: ((macId: String, agentKey: String) -> Unit)?,
    onEditMarkAndTitle: ((macId: String, agentKey: String) -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val view = item.view
    val info = view?.sessionInfo
    val agentKey = view?.agentKey
    val sessionId = agentKey?.substringAfter(':', "")?.takeIf { it.isNotBlank() }
    var expandTitles by remember { mutableStateOf(false) }
    var copiedField by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AskHumanSpacing.pageMargin)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header card
            AHCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AgentBadge(
                        kind = item.summary.agent.kind,
                        label = item.summary.agent.label,
                        size = 44.dp,
                        spoken = true,
                        mark = mark,
                        cutoutColor = colors.secondaryGroupedBackground,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = item.displayTitle,
                                color = colors.heading,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (mark != null) MarkLabelPill(mark)
                        }
                        val origin = listOf(
                            item.summary.agent.label,
                            item.summary.project.name,
                            item.macName,
                        ).filter { it.isNotBlank() }.joinToString(" \u00b7 ")
                        Text(
                            text = origin,
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                        )
                    }
                }
            }

            // Runtime details card
            if (info != null || sessionId != null) {
                AHCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        info?.model?.takeIf { it.isNotBlank() }?.let { model ->
                            InfoDetailRow(label = stringResource(DesignR.string.model)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = model,
                                        color = colors.foreground,
                                        style = AskHumanTextStyles.subheadline,
                                    )
                                    if (info.maxMode == true) {
                                        AHChip(
                                            text = stringResource(DesignR.string.max),
                                            tint = colors.danger,
                                        )
                                    }
                                }
                            }
                        }
                        info?.reasoning?.takeIf { it.isNotBlank() }?.let { reasoning ->
                            InfoDetailRow(label = stringResource(DesignR.string.reasoning)) {
                                Text(
                                    text = reasoning,
                                    color = colors.foreground,
                                    style = AskHumanTextStyles.subheadline,
                                )
                            }
                        }
                        info?.speed?.let { speed ->
                            val speedLabel = when (speed) {
                                TaskSpeed.FAST -> stringResource(DesignR.string.fast)
                                TaskSpeed.STANDARD -> stringResource(DesignR.string.standard)
                            }
                            InfoDetailRow(label = stringResource(DesignR.string.speed)) {
                                Text(
                                    text = speedLabel,
                                    color = colors.foreground,
                                    style = AskHumanTextStyles.subheadline,
                                )
                            }
                        }
                        info?.context?.let { ctx ->
                            val lowContext = ctx.remainingPercent <= 15
                            InfoDetailRow(label = stringResource(DesignR.string.context)) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = stringResource(DesignR.string.arg_pct_pct_left, ctx.remainingPercent),
                                            color = if (lowContext) colors.warningInk else colors.foreground,
                                            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                        if (ctx.estimated) {
                                            AHChip(text = stringResource(DesignR.string.estimated))
                                        }
                                    }
                                    Text(
                                        text = "${formatCompactTokens(ctx.usedTokens)} / ${formatCompactTokens(ctx.windowTokens)}",
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.caption2,
                                    )
                                }
                            }
                        }
                        info?.workspace?.takeIf { it.isNotBlank() }?.let { workspace ->
                            HorizontalDivider(color = colors.hairline)
                            CopyableMonoRow(
                                label = stringResource(DesignR.string.workspace),
                                value = workspace,
                                copied = copiedField == "workspace",
                                onCopy = {
                                    ClipboardHelper.copyText(context, workspace, "Workspace")
                                    copiedField = "workspace"
                                },
                            )
                        }
                        sessionId?.let { sid ->
                            HorizontalDivider(color = colors.hairline)
                            CopyableMonoRow(
                                label = stringResource(DesignR.string.session_id),
                                value = sid,
                                copied = copiedField == "sessionId",
                                onCopy = {
                                    ClipboardHelper.copyText(context, sid, "Session ID")
                                    copiedField = "sessionId"
                                },
                            )
                        }
                    }
                }
            }

            // Title History timeline
            val titleRows = timeline?.rows.orEmpty()
            if (titleRows.isNotEmpty()) {
                AHCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(DesignR.string.title_history),
                            color = colors.heading,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        val visibleRows = if (expandTitles) titleRows else titleRows.take(6)
                        visibleRows.forEachIndexed { idx, row ->
                            if (idx > 0) HorizontalDivider(color = colors.hairline)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = row.title,
                                        color = colors.foreground,
                                        style = AskHumanTextStyles.subheadline.copy(
                                            fontWeight = if (row.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (row.isCurrent) {
                                        AHChip(text = stringResource(DesignR.string.now), tint = colors.accent)
                                    }
                                }
                                val sourceText = when (row.source) {
                                    SessionTitleTimeline.Source.AGENT -> stringResource(DesignR.string.set_by_the_agent)
                                    SessionTitleTimeline.Source.MANUAL -> stringResource(DesignR.string.renamed_by_you)
                                    SessionTitleTimeline.Source.AUTO -> stringResource(DesignR.string.automatic_title)
                                    null -> null
                                }
                                val timeText = remember(row.startedMs) {
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                        .format(Date(row.startedMs))
                                }
                                Text(
                                    text = listOfNotNull(timeText, sourceText).joinToString(" \u00b7 "),
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.caption2,
                                )
                            }
                        }
                        if (!expandTitles && titleRows.size > 6) {
                            TextButton(onClick = { expandTitles = true }) {
                                Text(stringResource(DesignR.string.show_all_arg_titles, titleRows.size))
                            }
                        }
                    }
                }
            }

            // Action buttons
            if (agentKey != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (onOpenLiveAgent != null) {
                        Button(
                            onClick = {
                                onDismiss()
                                onOpenLiveAgent(item.macId, agentKey)
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(DesignR.string.view_live_agent))
                        }
                    }
                    if (onEditMarkAndTitle != null) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onEditMarkAndTitle(item.macId, agentKey)
                            },
                            enabled = canEditMark,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = stringResource(DesignR.string.edit_mark_and_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoDetailRow(
    label: String,
    value: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = AskHumanTheme.colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
        )
        value()
    }
}

@Composable
private fun CopyableMonoRow(
    label: String,
    value: String,
    copied: Boolean,
    onCopy: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onCopy),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2,
            )
            Text(
                text = value,
                color = colors.foreground,
                style = AskHumanTextStyles.code,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = stringResource(if (copied) DesignR.string.copied else DesignR.string.copy),
                tint = if (copied) colors.success else colors.secondaryForeground,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun channelDisplayLabel(channel: String): String = when (channel.lowercase()) {
    "popup", "mac" -> stringResource(DesignR.string.desktop_popup)
    "dingtalk" -> stringResource(DesignR.string.dingtalk)
    "feishu", "lark" -> stringResource(DesignR.string.feishu)
    "telegram" -> "Telegram"
    "slack" -> "Slack"
    "away" -> stringResource(DesignR.string.away_mode)
    "mute" -> stringResource(DesignR.string.mute_mode)
    "ios", "android", "phone" -> "Mobile"
    else -> channel.ifBlank { stringResource(DesignR.string.desktop_popup) }
}
