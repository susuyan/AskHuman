package com.naituw.humaninloop.feature.inbox

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.AttentionBell
import com.naituw.humaninloop.design.BouncingAttentionDot
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SessionMarkDisplay
import com.naituw.humaninloop.design.SidebarRowSurface
import com.naituw.humaninloop.design.mixedWith
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.RequestPageRow
import com.naituw.humaninloop.engine.RequestState
import kotlinx.coroutines.launch
import com.naituw.humaninloop.design.R as DesignR

/**
 * Single projected Inbox row supporting Session Page Folding (`RequestPageRow`):
 * - `AgentBadge` + optional `SessionMarkChip`
 * - Unread cutout dot / orange human-attention indicator (per invariant D13)
 * - Session title (falling back to Agent label), `MarkLabelPill`, folded report/note counts, relative time
 * - Flattened 100-char `PreviewLine` preview
 * - Folded Notes / Away Reports tags, Confirmation / Question / Choose-only / Files / Draft / Sending / Failure chips
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun InboxRow(
    row: RequestPageRow,
    mark: SessionMarkDisplay?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    isSidebarMode: Boolean = false,
    showsSeparator: Boolean = false,
    onEditMark: ((InboxItem) -> Unit)? = null,
    onClearMark: ((InboxItem) -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val displayed = row.displayed
    val cutoutColor = if (isSidebarMode) {
        if (selected) colors.groupedBackground.mixedWith(colors.accent, 0.22f) else colors.groupedBackground
    } else {
        colors.secondaryGroupedBackground
    }
    var contextMenuOpen by remember { mutableStateOf(false) }
    val hasMarkActions = displayed.view != null && (onEditMark != null || (mark != null && onClearMark != null))

    val innerContent: @Composable () -> Unit = {
        Box {
            InboxRowContent(
                row = row,
                displayed = displayed,
                mark = mark,
                cutoutColor = cutoutColor,
                compact = isSidebarMode,
            )
            if (hasMarkActions) {
                DropdownMenu(
                    expanded = contextMenuOpen,
                    onDismissRequest = { contextMenuOpen = false },
                ) {
                    if (onEditMark != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(DesignR.string.edit_mark_and_title_2e3fe7)) },
                            onClick = {
                                contextMenuOpen = false
                                onEditMark(displayed)
                            },
                        )
                    }
                    if (mark != null && onClearMark != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(DesignR.string.clear_mark),
                                    color = colors.danger,
                                )
                            },
                            onClick = {
                                contextMenuOpen = false
                                onClearMark(displayed)
                            },
                        )
                    }
                }
            }
        }
    }

    val rowTag = "inbox-row-${row.anchor.requestId}"
    if (isSidebarMode) {
        SidebarRowSurface(
            selected = selected,
            showsSeparator = showsSeparator,
            separatorLeadingOffset = 46.dp,
            onClick = onClick,
            modifier = modifier.semantics { testTag = rowTag },
        ) {
            innerContent()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(colors.secondaryGroupedBackground)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = if (hasMarkActions) {
                        { contextMenuOpen = true }
                    } else {
                        null
                    },
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics { testTag = rowTag },
        ) {
            innerContent()
        }
    }
}

/**
 * Wraps [InboxRow] with Material 3 trailing swipe actions:
 * - `"Remove for now"` (neutral slate) when the Mac is offline
 * - `"All received"` (teal note ink) on notes-only rows when the Mac is online
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeableInboxRow(
    row: RequestPageRow,
    mark: SessionMarkDisplay?,
    swipeAction: InboxSwipeAction,
    onClick: () -> Unit,
    onRemoveForNow: (RequestPageRow) -> Unit,
    onMarkAllReceived: (RequestPageRow) -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    isSidebarMode: Boolean = false,
    showsSeparator: Boolean = false,
    onEditMark: ((InboxItem) -> Unit)? = null,
    onClearMark: ((InboxItem) -> Unit)? = null,
) {
    if (swipeAction == InboxSwipeAction.NONE) {
        InboxRow(
            row = row,
            mark = mark,
            onClick = onClick,
            modifier = modifier,
            selected = selected,
            isSidebarMode = isSidebarMode,
            showsSeparator = showsSeparator,
            onEditMark = onEditMark,
            onClearMark = onClearMark,
        )
        return
    }

    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val dismissState = rememberSwipeToDismissBoxState()

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        onDismiss = { direction ->
            if (direction == SwipeToDismissBoxValue.EndToStart) {
                when (swipeAction) {
                    InboxSwipeAction.REMOVE_FOR_NOW -> onRemoveForNow(row)
                    InboxSwipeAction.MARK_ALL_RECEIVED -> onMarkAllReceived(row)
                    InboxSwipeAction.NONE -> Unit
                }
                // Snap back immediately so the row remains anchored until the engine snapshot
                // removes it (and recovers cleanly if a request fails to confirm).
                scope.launch { dismissState.reset() }
            }
        },
        backgroundContent = {
            val active = dismissState.targetValue == SwipeToDismissBoxValue.EndToStart
            val targetBg = when (swipeAction) {
                InboxSwipeAction.REMOVE_FOR_NOW -> if (active) colors.systemGray else colors.systemGray.copy(alpha = 0.78f)
                InboxSwipeAction.MARK_ALL_RECEIVED -> if (active) colors.noteInk else colors.noteTint
                InboxSwipeAction.NONE -> Color.Transparent
            }
            val bgColor by animateColorAsState(targetValue = targetBg, label = "inbox-swipe-bg")
            val (label, icon, tag) = when (swipeAction) {
                InboxSwipeAction.REMOVE_FOR_NOW -> Triple(
                    stringResource(DesignR.string.remove_for_now),
                    Icons.Outlined.RemoveCircleOutline,
                    "swipe-remove-${row.anchor.requestId}",
                )
                InboxSwipeAction.MARK_ALL_RECEIVED -> Triple(
                    stringResource(DesignR.string.all_received),
                    Icons.Outlined.Check,
                    "swipe-receive-${row.anchor.requestId}",
                )
                InboxSwipeAction.NONE -> Triple("", Icons.Outlined.Check, "swipe-none")
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgColor)
                    .padding(horizontal = 20.dp)
                    .semantics { testTag = tag },
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = label,
                        color = Color.White,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        },
    ) {
        InboxRow(
            row = row,
            mark = mark,
            onClick = onClick,
            selected = selected,
            isSidebarMode = isSidebarMode,
            showsSeparator = showsSeparator,
            onEditMark = onEditMark,
            onClearMark = onClearMark,
        )
    }
}

@Composable
private fun InboxRowContent(
    row: RequestPageRow,
    displayed: InboxItem,
    mark: SessionMarkDisplay?,
    cutoutColor: Color,
    compact: Boolean,
) {
    val colors = AskHumanTheme.colors
    val urgentAttention = rowRequiresUrgentAttention(row)
    val escalated = isRowEscalated(row)
    val preview = remember(displayed.id, displayed.summary.preview, displayed.view?.contentHash) {
        formatInboxPreview(displayed)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box {
            AgentBadge(
                kind = displayed.summary.agent.kind,
                label = displayed.summary.agent.label,
                size = 36.dp,
                spoken = displayed.sessionTitle != null,
                mark = mark,
                cutoutColor = cutoutColor,
            )
            if (urgentAttention || row.unread) {
                val dotColor = if (urgentAttention) colors.attentionOrange else colors.accent
                BouncingAttentionDot(
                    color = dotColor,
                    cutoutColor = cutoutColor,
                    bouncing = urgentAttention,
                    dotSize = if (compact) 8.5.dp else 9.5.dp,
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = displayed.displayTitle,
                        color = colors.heading,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (mark != null && mark.label.isNotEmpty()) {
                        MarkLabelPill(mark = mark)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (row.isGroup && row.question != null) {
                        AttachedNoteCounts(row = row)
                    }
                    if (urgentAttention) {
                        AttentionBell(
                            requiresHumanAttention = true,
                            contentDescription = stringResource(R.string.inbox_escalated_attention),
                            size = 14.dp,
                        )
                    }
                    RelativeTimeText(
                        epochMillis = displayed.createdAtMs,
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    )
                }
            }

            if (preview.isNotEmpty()) {
                Text(
                    text = preview,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            InboxRowStatusAndChips(
                row = row,
                displayed = displayed,
                escalated = escalated,
            )
        }
    }
}

@Composable
private fun AttachedNoteCounts(row: RequestPageRow) {
    val colors = AskHumanTheme.colors
    val ordinaryNotes = (row.notes.size - row.reportCount).coerceAtLeast(0)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (row.reportCount > 0) {
            InlineCountBadge(
                count = row.reportCount,
                icon = Icons.Outlined.DarkMode,
                tint = colors.awayReportInk,
            )
        }
        if (ordinaryNotes > 0) {
            InlineCountBadge(
                count = ordinaryNotes,
                icon = Icons.Outlined.MailOutline,
                tint = colors.noteInk,
            )
        }
    }
}

@Composable
private fun InlineCountBadge(
    count: Int,
    icon: ImageVector,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.5.dp),
        )
        Text(
            text = count.toString(),
            color = tint,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun InboxRowStatusAndChips(
    row: RequestPageRow,
    displayed: InboxItem,
    escalated: Boolean,
) {
    val colors = AskHumanTheme.colors
    val flags = buildRowFlags(displayed = displayed, hasDraft = row.hasDraft, escalated = escalated)

    if (row.isGroup) {
        val showChips = row.question == null || flags.isNotEmpty() || row.isSending || row.hasFailure
        if (!showChips) return
        FlowChipRow(modifier = Modifier.padding(top = 1.dp)) {
            if (row.question != null) {
                for (flag in flags) {
                    AHChip(text = flag.label, icon = flag.icon, tint = flag.tint, fill = flag.fill)
                }
            } else {
                FoldedNoteTags(row = row)
                if (escalated) {
                    AHChip(
                        text = stringResource(DesignR.string.escalated_while_away),
                        icon = Icons.Rounded.DarkMode,
                        tint = colors.attentionOrange,
                    )
                }
                if (row.hasDraft) {
                    AHChip(
                        text = stringResource(DesignR.string.draft),
                        icon = Icons.Outlined.Edit,
                        tint = colors.accent,
                    )
                }
            }
            if (row.isSending) {
                SendingInlineIndicator()
            }
            if (row.hasFailure) {
                AHChip(
                    text = stringResource(DesignR.string.not_sent_tap_to_retry),
                    icon = Icons.Rounded.Error,
                    tint = colors.danger,
                )
            }
        }
    } else {
        val effectiveState = if (displayed.noteReplyRejection == null) displayed.state else RequestState.Pending
        when (effectiveState) {
            is RequestState.Sending -> SendingInlineIndicator()
            is RequestState.Failed -> AHChip(
                text = stringResource(DesignR.string.not_sent_tap_to_retry),
                icon = Icons.Rounded.Error,
                tint = colors.danger,
            )
            RequestState.Pending -> if (flags.isNotEmpty()) {
                FlowChipRow(modifier = Modifier.padding(top = 1.dp)) {
                    for (flag in flags) {
                        AHChip(text = flag.label, icon = flag.icon, tint = flag.tint, fill = flag.fill)
                    }
                }
            }
        }
    }
}

@Composable
private fun FoldedNoteTags(row: RequestPageRow) {
    val colors = AskHumanTheme.colors
    val tags = row.reportTags
    if (tags != null) {
        AHChip(
            text = foldedTagText(tags.report),
            icon = Icons.Rounded.DarkMode,
            tint = colors.awayReportInk,
            fill = colors.awayReportTint,
        )
        tags.notes?.let { notesTag ->
            AHChip(
                text = foldedTagText(notesTag),
                icon = Icons.Rounded.MailOutline,
                tint = colors.noteInk,
                fill = colors.noteTint,
            )
        }
    } else {
        AHChip(
            text = stringResource(DesignR.string.notes_arg, row.count),
            icon = Icons.Rounded.MailOutline,
            tint = colors.noteInk,
            fill = colors.noteTint,
        )
    }
}

@Composable
private fun foldedTagText(tag: RequestPageRow.FoldedTag): String = when (tag) {
    RequestPageRow.FoldedTag.Report -> stringResource(DesignR.string.away_report)
    is RequestPageRow.FoldedTag.Reports -> stringResource(DesignR.string.away_reports_arg, tag.count)
    is RequestPageRow.FoldedTag.AddedReports -> pluralStringResource(DesignR.plurals.arg_away_reports, tag.count, tag.count)
    RequestPageRow.FoldedTag.Note -> stringResource(DesignR.string.note)
    is RequestPageRow.FoldedTag.Notes -> stringResource(DesignR.string.notes_arg, tag.count)
    is RequestPageRow.FoldedTag.AddedNotes -> pluralStringResource(DesignR.plurals.arg_notes_9abf1d, tag.count, tag.count)
}

@Composable
private fun SendingInlineIndicator() {
    val colors = AskHumanTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(12.dp),
            strokeWidth = 1.75.dp,
            color = colors.secondaryForeground,
        )
        Text(
            text = stringResource(DesignR.string.sending_e70727),
            color = colors.secondaryForeground,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

private data class RowFlag(
    val label: String,
    val icon: ImageVector,
    val tint: Color,
    val fill: Color? = null,
)

@Composable
private fun buildRowFlags(
    displayed: InboxItem,
    hasDraft: Boolean,
    escalated: Boolean,
): List<RowFlag> {
    val colors = AskHumanTheme.colors
    val result = mutableListOf<RowFlag>()
    val view = displayed.view

    if (view?.confirm != null || displayed.summary.kind == "confirm") {
        result.add(
            RowFlag(
                label = stringResource(DesignR.string.confirmation),
                icon = Icons.Rounded.VerifiedUser,
                tint = colors.attentionOrange,
            ),
        )
    }

    val ask = view?.ask
    if (ask != null) {
        if (ask.isNote) {
            if (ask.awayReport) {
                result.add(
                    RowFlag(
                        label = stringResource(DesignR.string.away_report),
                        icon = Icons.Rounded.DarkMode,
                        tint = colors.awayReportInk,
                        fill = colors.awayReportTint,
                    ),
                )
            } else {
                result.add(
                    RowFlag(
                        label = stringResource(DesignR.string.note),
                        icon = Icons.Rounded.MailOutline,
                        tint = colors.noteInk,
                        fill = colors.noteTint,
                    ),
                )
            }
        } else if (ask.questions.size > 1) {
            result.add(
                RowFlag(
                    label = pluralStringResource(DesignR.plurals.arg_questions, ask.questions.size, ask.questions.size),
                    icon = Icons.Rounded.FormatListNumbered,
                    tint = colors.secondaryForeground,
                ),
            )
        }
        if (ask.selectOnly && !ask.isNote) {
            result.add(
                RowFlag(
                    label = stringResource(DesignR.string.choose_only),
                    icon = Icons.Rounded.Checklist,
                    tint = colors.secondaryForeground,
                ),
            )
        }
        if (ask.message.files.isNotEmpty()) {
            result.add(
                RowFlag(
                    label = pluralStringResource(
                        DesignR.plurals.arg_files,
                        ask.message.files.size,
                        ask.message.files.size,
                    ),
                    icon = Icons.Rounded.AttachFile,
                    tint = colors.secondaryForeground,
                ),
            )
        }
    }

    if (escalated) {
        result.add(
            RowFlag(
                label = stringResource(DesignR.string.escalated_while_away),
                icon = Icons.Rounded.DarkMode,
                tint = colors.attentionOrange,
            ),
        )
    }

    if (hasDraft) {
        result.add(
            RowFlag(
                label = stringResource(DesignR.string.draft),
                icon = Icons.Outlined.Edit,
                tint = colors.accent,
            ),
        )
    }

    return result
}
