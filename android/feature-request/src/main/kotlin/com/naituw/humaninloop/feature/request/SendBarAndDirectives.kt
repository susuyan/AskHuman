package com.naituw.humaninloop.feature.request

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHFrostedBottomBar
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanColors
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.EndedRequestBanner
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.SentReceipt
import com.naituw.humaninloop.protocol.TodoItem

/**
 * Pinned banner displayed when a request finishes elsewhere while open (`EndedStateBanner`).
 * Shows `"Stay"` button + `"Next in Ns"` / `"Close in Ns"` progress pill; pauses to Stay while
 * typing or when any sheet/annotator is active.
 */
@Composable
internal fun EndedStateBanner(
    banner: EndedRequestBanner,
    hasNextRequest: Boolean,
    autoAdvance: Boolean,
    onStay: () -> Unit,
    onAdvanceOrClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val tint = when (banner.outcome) {
        HistoryOutcome.ANSWERED, HistoryOutcome.ANSWERED_ELSEWHERE -> colors.successInk
        HistoryOutcome.CANCELLED -> colors.danger
        HistoryOutcome.EXPIRED -> colors.warningInk
    }
    val reasonText = when (banner.outcome) {
        HistoryOutcome.ANSWERED -> stringResource(DesignR.string.answered)
        HistoryOutcome.ANSWERED_ELSEWHERE -> banner.answeredBy?.takeIf { it.isNotBlank() }?.let { ch ->
            stringResource(DesignR.string.answered_on_arg, channelDisplayLabel(ch))
        } ?: stringResource(DesignR.string.it_was_answered_elsewhere)
        HistoryOutcome.CANCELLED -> stringResource(DesignR.string.the_agent_cancelled_it)
        HistoryOutcome.EXPIRED -> stringResource(DesignR.string.expired)
    }
    val progress by animateFloatAsState(
        targetValue = if (banner.staying || !autoAdvance) 0f else ((3 - banner.remainingSecs).coerceIn(0, 3) / 3f),
        animationSpec = tween(durationMillis = 900),
        label = "ended-countdown-progress",
    )

    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 6.dp)
            .border(1.dp, tint.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
            .semantics { testTag = "ended-banner" },
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (banner.outcome == HistoryOutcome.CANCELLED) {
                        Icons.Rounded.Cancel
                    } else {
                        Icons.Rounded.CheckCircle
                    },
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(DesignR.string.no_reply_needed),
                        color = tint,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = reasonText,
                        color = colors.foreground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                if (autoAdvance && !banner.staying && banner.remainingSecs > 0) {
                    TextButton(
                        onClick = onStay,
                        modifier = Modifier.semantics { testTag = "ended-stay" },
                    ) {
                        Text(stringResource(DesignR.string.stay))
                    }
                    Button(
                        onClick = onAdvanceOrClose,
                        colors = ButtonDefaults.buttonColors(containerColor = tint),
                        modifier = Modifier.semantics { testTag = "ended-countdown-action" },
                    ) {
                        Text(
                            text = stringResource(
                                if (hasNextRequest) DesignR.string.next_in_arg_s else DesignR.string.close_in_arg_s,
                                banner.remainingSecs,
                            ),
                        )
                    }
                } else {
                    TextButton(onClick = onAdvanceOrClose) {
                        Text(stringResource(if (hasNextRequest) DesignR.string.next else DesignR.string.close))
                    }
                }
            }
            if (autoAdvance && !banner.staying && banner.remainingSecs > 0) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    color = tint,
                    trackColor = tint.copy(alpha = 0.2f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape),
                )
            }
        }
    }
}

/**
 * Full-page confirmation overlay displayed briefly after submitting a reply, cancelling, or dismissing.
 */
@Composable
internal fun SentReceiptPage(
    receipt: SentReceipt,
    agentKind: String,
    projectName: String,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val iconScale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = 0.55f),
        label = "sent-receipt-bounce",
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.groupedBackground)
            .semantics { testTag = "sent-receipt-page" },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = colors.success,
                modifier = Modifier
                    .size(72.dp)
                    .scale(iconScale),
            )
            Text(
                text = stringResource(DesignR.string.sent),
                color = colors.heading,
                style = MaterialTheme.typography.titleLarge,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AgentBadge(kind = agentKind, size = 26.dp)
                Text(
                    text = listOf(receipt.displayTitle, projectName)
                        .filter { it.isNotBlank() }
                        .joinToString(" \u00b7 "),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Shared high-contrast pill button colors for primary bottom-bar actions (`Send`, `Next`,
 * `Submit`, `Interject`), replacing muddy gray disabled buttons with a clean translucent surface.
 */
@Composable
internal fun requestPrimaryPillButtonColors(
    containerColor: Color,
    colors: AskHumanColors,
): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = containerColor,
    contentColor = Color.White,
    disabledContainerColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color.Black.copy(alpha = 0.07f)
    },
    disabledContentColor = if (colors.isDark) {
        Color.White.copy(alpha = 0.36f)
    } else {
        Color.Black.copy(alpha = 0.34f)
    },
)

/**
 * Smart bottom `SendBar` implementing:
 * - `Next ↓` skipping already-answered questions -> `Send` / `Send and go away` / `Send and stop`
 * - `Answered X/Y` progress pill + purple annotation badge button
 * - `DirectiveMenu` (Quick Replies, Away mode, Stop using AskHuman) + expandable `DirectivePanel`
 * - Contextual hints above bar (offline `Remove for now`, select-only jump, sending/failure Retry + Discard)
 */
@Composable
internal fun SmartSendBar(
    primaryAction: SendBarPrimaryAction,
    answeredCount: Int,
    totalQuestions: Int,
    annotationCount: Int,
    canSubmit: Boolean,
    isSending: Boolean,
    failedReason: String?,
    failedSubmissionId: String?,
    isOffline: Boolean,
    offlineMacName: String,
    isEnded: Boolean,
    selectOnlyMissingIndex: Int?,
    quickReplies: List<String>,
    directive: AnswerDirectiveChoice?,
    supportsAwayDirective: Boolean,
    onPrimaryClick: () -> Unit,
    onQuickReply: (String) -> Unit,
    onSelectDirective: (AnswerDirectiveChoice?) -> Unit,
    onOpenAnnotations: () -> Unit,
    onJumpToQuestion: (Int) -> Unit,
    onRemoveForNow: () -> Unit,
    onRetrySubmission: (String) -> Unit,
    onDiscardSubmission: (String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    var directiveMenuOpen by remember { mutableStateOf(false) }

    AHFrostedBottomBar(modifier = modifier) {
        // Contextual hints & outbox failure banner inside the frosted bottom chrome
        if (isEnded) {
            HintBarRow(
                text = stringResource(DesignR.string.this_request_has_ended),
                tint = colors.secondaryForeground,
            )
            AHInsetDivider(startIndent = 0.dp)
        } else if (failedReason != null && failedSubmissionId != null) {
            val errorShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(errorShape)
                    .background(colors.danger.copy(alpha = 0.12f), errorShape)
                    .border(0.75.dp, colors.danger.copy(alpha = 0.28f), errorShape)
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = colors.dangerInk,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = failedReason,
                    color = colors.dangerInk,
                    style = AskHumanTextStyles.footnote,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 30.dp)
                            .clip(CircleShape)
                            .background(colors.danger.copy(alpha = 0.18f), CircleShape)
                            .clickable(role = Role.Button) { onRetrySubmission(failedSubmissionId) }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = colors.dangerInk,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(DesignR.string.try_again),
                                color = colors.dangerInk,
                                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 30.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onDiscardSubmission(failedSubmissionId) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(DesignR.string.discard),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                        )
                    }
                }
            }
        } else if (isSending) {
            HintBarRow(
                text = stringResource(DesignR.string.waiting_for_your_mac_to_confirm),
                tint = colors.accent,
            )
            AHInsetDivider(startIndent = 0.dp)
        } else if (isOffline) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRemoveForNow)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        DesignR.string.arg_is_offline_its_requests_cannot_be_answered_c32637,
                        offlineMacName,
                    ),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${stringResource(DesignR.string.remove_for_now)} \u203a",
                    color = colors.accent,
                    style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            AHInsetDivider(startIndent = 0.dp)
        } else if (selectOnlyMissingIndex != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onJumpToQuestion(selectOnlyMissingIndex) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${stringResource(DesignR.string.choose_an_option_for_every_question)} \u203a",
                    color = colors.warningInk,
                    style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.Medium),
                )
            }
            AHInsetDivider(startIndent = 0.dp)
        }

        // Armed Away / Mute Directive panel above action buttons
        AnimatedVisibility(
            visible = directive != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            if (directive != null) {
                DirectivePanel(
                    directive = directive,
                    onUpdate = onSelectDirective,
                    onClear = { onSelectDirective(null) },
                    onTypingChanged = onTypingChanged,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = AskHumanSpacing.pageMargin, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Circular glass Directive & Quick Replies menu trigger
            if (!isEnded && (quickReplies.isNotEmpty() || supportsAwayDirective)) {
                val directiveIcon = when (directive?.kind) {
                    AnswerDirectiveChoice.Kind.AWAY -> Icons.Rounded.DarkMode
                    AnswerDirectiveChoice.Kind.MUTE -> Icons.Rounded.NotificationsOff
                    null -> Icons.Rounded.ChatBubbleOutline
                }
                val directiveActiveTint = when (directive?.kind) {
                    AnswerDirectiveChoice.Kind.AWAY -> colors.awayTint
                    AnswerDirectiveChoice.Kind.MUTE -> colors.danger
                    null -> colors.accent
                }
                Box {
                    AHGlassIconButton(
                        icon = directiveIcon,
                        contentDescription = stringResource(DesignR.string.quick_replies),
                        active = directive != null || directiveMenuOpen,
                        activeTint = directiveActiveTint,
                        onClick = { directiveMenuOpen = true },
                        modifier = Modifier.semantics { testTag = "directive-menu-button" },
                    )
                    DropdownMenu(
                        expanded = directiveMenuOpen,
                        onDismissRequest = { directiveMenuOpen = false },
                    ) {
                        if (quickReplies.isNotEmpty()) {
                            quickReplies.forEach { reply ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = reply,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    onClick = {
                                        directiveMenuOpen = false
                                        onQuickReply(reply)
                                    },
                                )
                            }
                            if (supportsAwayDirective) HorizontalDivider()
                        }
                        if (supportsAwayDirective) {
                            DropdownMenuItem(
                                text = { Text(stringResource(DesignR.string.away_mode)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = colors.awayTint)
                                },
                                onClick = {
                                    directiveMenuOpen = false
                                    onSelectDirective(AnswerDirectiveChoice.Away)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(DesignR.string.stop_using_askhuman)) },
                                leadingIcon = {
                                    Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = colors.danger)
                                },
                                onClick = {
                                    directiveMenuOpen = false
                                    onSelectDirective(AnswerDirectiveChoice.Mute)
                                },
                            )
                        }
                    }
                }
            }

            if (totalQuestions > 1) {
                val allAnswered = answeredCount >= totalQuestions
                val progressTint = if (allAnswered) colors.successInk else colors.secondaryForeground
                val progressBg = if (allAnswered) {
                    colors.success.copy(alpha = 0.14f)
                } else if (colors.isDark) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    Color.Black.copy(alpha = 0.05f)
                }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(progressBg, CircleShape)
                        .border(
                            width = 0.5.dp,
                            color = if (allAnswered) colors.success.copy(alpha = 0.30f) else colors.hairline,
                            shape = CircleShape,
                        )
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (allAnswered) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = progressTint,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = stringResource(DesignR.string.answered_arg_arg, answeredCount, totalQuestions),
                        color = progressTint,
                        style = AskHumanTextStyles.caption2.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
            }

            if (annotationCount > 0) {
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(colors.annotationPurple.copy(alpha = 0.14f), CircleShape)
                        .border(0.5.dp, colors.annotationPurple.copy(alpha = 0.32f), CircleShape)
                        .clickable(role = Role.Button, onClick = onOpenAnnotations)
                        .padding(horizontal = 10.dp)
                        .semantics { testTag = "annotation-bar-button" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Notes,
                        contentDescription = null,
                        tint = colors.annotationPurple,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = annotationCount.toString(),
                        color = colors.annotationPurple,
                        style = AskHumanTextStyles.caption2.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Primary Next↓ or Send pill button
            val (buttonLabel, buttonIcon, buttonColor, enabled) = when (primaryAction) {
                is SendBarPrimaryAction.NextQuestion -> Quadruple(
                    stringResource(DesignR.string.next),
                    Icons.Rounded.ArrowDownward,
                    colors.accent,
                    !isSending && !isEnded,
                )
                is SendBarPrimaryAction.Send -> {
                    val label = when (primaryAction.directive?.kind) {
                        AnswerDirectiveChoice.Kind.AWAY -> stringResource(DesignR.string.send_and_go_away)
                        AnswerDirectiveChoice.Kind.MUTE -> stringResource(DesignR.string.send_and_stop)
                        null -> stringResource(DesignR.string.send)
                    }
                    val tint = when (primaryAction.directive?.kind) {
                        AnswerDirectiveChoice.Kind.AWAY -> colors.awayTint
                        AnswerDirectiveChoice.Kind.MUTE -> colors.danger
                        null -> colors.accent
                    }
                    Quadruple(label, Icons.AutoMirrored.Rounded.Send, tint, canSubmit && !isSending && !isEnded)
                }
            }

            Button(
                onClick = onPrimaryClick,
                enabled = enabled,
                shape = CircleShape,
                colors = requestPrimaryPillButtonColors(buttonColor, colors),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = AskHumanSpacing.bottomBarHeight)
                    .semantics { testTag = "send-bar-primary" },
            ) {
                if (isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White,
                    )
                } else {
                    Icon(buttonIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(buttonLabel, maxLines = 1)
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun HintBarRow(text: String, tint: Color) {
    Text(
        text = text,
        color = tint,
        style = AskHumanTextStyles.footnote,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectivePanel(
    directive: AnswerDirectiveChoice,
    onUpdate: (AnswerDirectiveChoice) -> Unit,
    onClear: () -> Unit,
    onTypingChanged: (Boolean) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val tint = if (directive.kind == AnswerDirectiveChoice.Kind.AWAY) colors.awayTint else colors.danger
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(tint.copy(alpha = 0.08f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (directive.kind == AnswerDirectiveChoice.Kind.AWAY) {
                        Icons.Rounded.DarkMode
                    } else {
                        Icons.Rounded.NotificationsOff
                    },
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(
                        if (directive.kind == AnswerDirectiveChoice.Kind.AWAY) {
                            DesignR.string.away_mode
                        } else {
                            DesignR.string.stop_using_askhuman
                        },
                    ),
                    color = tint,
                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(DesignR.string.cancel),
                    tint = colors.secondaryForeground,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (directive.kind == AnswerDirectiveChoice.Kind.AWAY) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !directive.sessionOnly,
                    onClick = { onUpdate(directive.copy(sessionOnly = false)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) { Text(stringResource(DesignR.string.all_agents)) }
                SegmentedButton(
                    selected = directive.sessionOnly,
                    onClick = { onUpdate(directive.copy(sessionOnly = true)) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) { Text(stringResource(DesignR.string.this_session_only)) }
            }
            RequestInsetTextField(
                value = directive.note,
                onValueChange = { if (it.length <= 200) onUpdate(directive.copy(note = it)) },
                placeholder = stringResource(DesignR.string.add_a_note_optional),
                singleLine = true,
                onFocusChanged = onTypingChanged,
            )
        } else {
            Text(
                text = stringResource(DesignR.string.this_session_only),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
            )
        }
    }
}

/**
 * Bottom action bar for notes-only pages: quiet teal `Received` / `All received` when clean,
 * elevated `Interject` / `Wake` when the user drafted a reply or annotations.
 */
@Composable
internal fun NoteActionBar(
    isGroup: Boolean,
    hasReplyOrAnnotations: Boolean,
    willWake: Boolean,
    isSending: Boolean,
    isOffline: Boolean,
    isEnded: Boolean,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val enabled = !isOffline && !isSending && !isEnded
    val label = when {
        hasReplyOrAnnotations && willWake -> stringResource(DesignR.string.wake)
        hasReplyOrAnnotations -> stringResource(DesignR.string.interject)
        isGroup -> stringResource(DesignR.string.all_received)
        else -> stringResource(DesignR.string.note_received)
    }

    AHFrostedBottomBar(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 10.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasReplyOrAnnotations) {
                Button(
                    onClick = onAction,
                    enabled = enabled,
                    shape = CircleShape,
                    colors = requestPrimaryPillButtonColors(colors.accent, colors),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = AskHumanSpacing.bottomBarHeight),
                ) {
                    if (isSending) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(label, maxLines = 1)
                }
            } else {
                val pillFill = if (enabled) {
                    colors.noteTint.copy(alpha = 0.14f)
                } else if (colors.isDark) {
                    Color.White.copy(alpha = 0.08f)
                } else {
                    Color.Black.copy(alpha = 0.06f)
                }
                val pillBorder = if (enabled) colors.noteTint.copy(alpha = 0.32f) else colors.hairline
                val pillInk = if (enabled) {
                    colors.noteInk
                } else if (colors.isDark) {
                    Color.White.copy(alpha = 0.36f)
                } else {
                    Color.Black.copy(alpha = 0.34f)
                }
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = AskHumanSpacing.bottomBarHeight)
                        .clip(CircleShape)
                        .background(pillFill, CircleShape)
                        .border(0.75.dp, pillBorder, CircleShape)
                        .clickable(enabled = enabled, role = Role.Button, onClick = onAction)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = pillInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = label,
                        color = pillInk,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Inline Todo picker card (`TodoPickCard` / `TodoQueueRows`):
 * - Attach/detach project todos to the reply
 * - Swipe right to Complete with 4-second Undo capsule
 * - Inline quick `+ Add todo` editor
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InlineTodoPickCard(
    todos: List<TodoItem>,
    selectedTodoIds: Set<String>,
    inlineExpanded: Boolean,
    singleSelect: Boolean,
    onToggleTodo: (String) -> Unit,
    onCompleteTodo: (TodoItem) -> Unit,
    onDeleteTodo: (TodoItem) -> Unit,
    onAddTodo: (String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember(inlineExpanded) { mutableStateOf(inlineExpanded) }
    var showAll by remember { mutableStateOf(false) }
    var addingTodo by remember { mutableStateOf(false) }
    var newTodoText by remember { mutableStateOf("") }

    AHCard(modifier = modifier, padding = 14.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(DesignR.string.todos),
                color = colors.heading,
                style = MaterialTheme.typography.titleSmall,
            )
            AHChip(text = todos.size.toString())
            if (selectedTodoIds.isNotEmpty()) {
                AHChip(
                    text = stringResource(DesignR.string.arg_selected, selectedTodoIds.size),
                    tint = colors.accent,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = colors.secondaryForeground,
            )
        }

        if (expanded) {
            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(6.dp))
            val visible = if (showAll || todos.size <= 5) todos else todos.take(5)
            Column {
                visible.forEachIndexed { idx, todo ->
                    if (idx > 0) {
                        AHInsetDivider(startIndent = 34.dp)
                    }
                    val checked = todo.id in selectedTodoIds
                    @Suppress("DEPRECATION")
                    val dismissState = rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            when (value) {
                                SwipeToDismissBoxValue.StartToEnd -> {
                                    onCompleteTodo(todo)
                                    true
                                }
                                SwipeToDismissBoxValue.EndToStart -> {
                                    onDeleteTodo(todo)
                                    false
                                }
                                SwipeToDismissBoxValue.Settled -> false
                            }
                        },
                    )
                    SwipeToDismissBox(
                        state = dismissState,
                        backgroundContent = {
                            val dir = dismissState.dismissDirection
                            val bg = when (dir) {
                                SwipeToDismissBoxValue.StartToEnd -> colors.success
                                SwipeToDismissBoxValue.EndToStart -> colors.danger
                                SwipeToDismissBoxValue.Settled -> Color.Transparent
                            }
                            val align = if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                Alignment.CenterStart
                            } else {
                                Alignment.CenterEnd
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .padding(horizontal = 14.dp),
                                contentAlignment = align,
                            ) {
                                Icon(
                                    imageVector = if (dir == SwipeToDismissBoxValue.StartToEnd) {
                                        Icons.Rounded.Check
                                    } else {
                                        Icons.Rounded.Delete
                                    },
                                    contentDescription = null,
                                    tint = Color.White,
                                )
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                .background(colors.secondaryGroupedBackground)
                                .clickable(role = if (singleSelect) Role.RadioButton else Role.Checkbox) {
                                    onToggleTodo(todo.id)
                                }
                                .padding(horizontal = 2.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SelectionGlyph(selected = checked, singleSelect = singleSelect)
                            Text(
                                text = todo.text,
                                color = if (checked) colors.heading else colors.foreground,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
                                ),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (todos.size > 5) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(
                            text = if (showAll) {
                                stringResource(DesignR.string.show_less)
                            } else {
                                stringResource(DesignR.string.show_all_arg_todos, todos.size)
                            },
                        )
                    }
                }

                if (addingTodo) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        RequestInsetTextField(
                            value = newTodoText,
                            onValueChange = { if (it.length <= 4000) newTodoText = it },
                            placeholder = stringResource(DesignR.string.add_todo),
                            minLines = 1,
                            maxLines = 4,
                            onFocusChanged = onTypingChanged,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    addingTodo = false
                                    newTodoText = ""
                                },
                            ) {
                                Text(stringResource(DesignR.string.discard_todo))
                            }
                            Button(
                                enabled = newTodoText.trim().isNotEmpty(),
                                shape = CircleShape,
                                colors = requestPrimaryPillButtonColors(colors.accent, colors),
                                onClick = {
                                    onAddTodo(newTodoText.trim())
                                    newTodoText = ""
                                    addingTodo = false
                                },
                            ) {
                                Text(stringResource(DesignR.string.add_todo))
                            }
                        }
                    }
                } else {
                    TextButton(onClick = { addingTodo = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(DesignR.string.add_todo))
                    }
                }
            }
        }
    }
}
