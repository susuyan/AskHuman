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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHAnchoredComposerMenu
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHComposerCard
import com.naituw.humaninloop.design.AHComposerDock
import com.naituw.humaninloop.design.AHComposerMenuItem
import com.naituw.humaninloop.design.AHComposerPlusButton
import com.naituw.humaninloop.design.AHComposerSendButton
import com.naituw.humaninloop.design.AHComposerTextField
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanColors
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.engine.AnswerDirectiveChoice
import com.naituw.humaninloop.engine.AwayNote
import com.naituw.humaninloop.engine.EndedRequestBanner
import com.naituw.humaninloop.engine.HistoryOutcome
import com.naituw.humaninloop.engine.SentReceipt
import com.naituw.humaninloop.protocol.TodoItem
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.launch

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
    onClose: () -> Unit,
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
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasNextRequest) {
                    TextButton(onClick = onClose) { Text(stringResource(DesignR.string.close)) }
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
 * - Contextual hints above bar (offline `Remove for now`, select-only jump, submission status)
 */
/**
 * Docked Grok Build–style morphing composer for single-question freeform Ask requests:
 * - Collapsed: sleek `56dp` floating capsule pill (`[+]  Answer…  [↑]`) — tapping an option above
 *   lights up `[↑]` for one-tap send without opening the keyboard; tapping the pill smoothly morphs
 *   into the `28dp` floating writing card with live drag-to-expand grabber.
 * - Single unified `[+]` button opens a sectioned Grok Build–style menu grouping Quick Replies,
 *   Away/Mute directives, and Attachments (Photos / Camera / Files) under clear headers.
 */
@Composable
internal fun DockedRequestComposer(
    item: QuestionComposerItem,
    actions: ReplyAttachmentActions,
    onTextChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    focusRequester: FocusRequester,
    uploadProgress: Float?,
    annotationCount: Int,
    canSubmit: Boolean,
    isSending: Boolean,
    canUseMenu: Boolean,
    onMenuChanged: (Boolean) -> Unit,
    isOffline: Boolean,
    offlineMacName: String,
    isEnded: Boolean,
    quickReplies: List<String>,
    directive: AnswerDirectiveChoice?,
    supportsAwayDirective: Boolean,
    onSend: () -> Unit,
    onQuickReply: (String) -> Unit,
    onSelectDirective: (AnswerDirectiveChoice?) -> Unit,
    onOpenAnnotations: () -> Unit,
    onRemoveForNow: () -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var inputFocused by remember { mutableStateOf(false) }
    var plusMenuOpen by remember { mutableStateOf(false) }
    fun setMenu(open: Boolean) {
        plusMenuOpen = open
        onMenuChanged(open)
    }

    val expanded = inputFocused || item.text.isNotEmpty() || item.attachments.isNotEmpty() || directive != null
    val sendTint = when (directive?.kind) {
        AnswerDirectiveChoice.Kind.AWAY -> colors.awayTint
        AnswerDirectiveChoice.Kind.MUTE -> colors.danger
        null -> colors.accent
    }
    val sendLabel = when (directive?.kind) {
        AnswerDirectiveChoice.Kind.AWAY -> stringResource(DesignR.string.send_and_go_away)
        AnswerDirectiveChoice.Kind.MUTE -> stringResource(DesignR.string.send_and_stop)
        null -> stringResource(DesignR.string.send)
    }

    val latestActions by rememberUpdatedState(actions)
    val latestOnQuickReply by rememberUpdatedState(onQuickReply)
    val latestOnSelectDirective by rememberUpdatedState(onSelectDirective)
    val latestDirective by rememberUpdatedState(directive)

    val quickRepliesHeader = stringResource(DesignR.string.quick_replies)
    val addHeader = stringResource(DesignR.string.add)
    val awayModeLabel = stringResource(DesignR.string.away_mode)
    val stopLabel = stringResource(DesignR.string.stop_using_askhuman)
    val photosLabel = stringResource(DesignR.string.photo_library)
    val cameraLabel = stringResource(DesignR.string.take_photo)
    val filesLabel = stringResource(DesignR.string.choose_file)

    val attachmentsEnabled = actions.enabled && actions.canAdd
    val showQuickReplies = !isEnded && quickReplies.isNotEmpty()
    val showDirectives = !isEnded && supportsAwayDirective
    val directiveKind = directive?.kind
    val unifiedMenuItems = remember(
        quickReplies,
        showQuickReplies,
        showDirectives,
        canUseMenu,
        directiveKind,
        attachmentsEnabled,
        quickRepliesHeader,
        addHeader,
        awayModeLabel,
        stopLabel,
        photosLabel,
        cameraLabel,
        filesLabel,
        colors,
    ) {
        buildList {
            if (showQuickReplies) {
                quickReplies.forEachIndexed { idx, reply ->
                    add(
                        AHComposerMenuItem(
                            label = reply,
                            icon = Icons.Rounded.ChatBubbleOutline,
                            iconTint = colors.secondaryForeground,
                            sectionHeader = if (idx == 0) quickRepliesHeader else null,
                            enabled = canUseMenu,
                            onClick = { latestOnQuickReply(reply) },
                        ),
                    )
                }
            }
            if (showDirectives) {
                val awaySelected = directiveKind == AnswerDirectiveChoice.Kind.AWAY
                val muteSelected = directiveKind == AnswerDirectiveChoice.Kind.MUTE
                add(
                    AHComposerMenuItem(
                        label = awayModeLabel,
                        icon = Icons.Rounded.DarkMode,
                        iconTint = colors.awayTint,
                        labelColor = if (awaySelected) colors.awayTint else null,
                        selected = awaySelected,
                        dividerBefore = isNotEmpty(),
                        onClick = {
                            val next = if (latestDirective?.kind == AnswerDirectiveChoice.Kind.AWAY) {
                                null
                            } else {
                                AnswerDirectiveChoice.Away
                            }
                            latestOnSelectDirective(next)
                        },
                    ),
                )
                add(
                    AHComposerMenuItem(
                        label = stopLabel,
                        icon = Icons.Rounded.NotificationsOff,
                        iconTint = colors.danger,
                        labelColor = if (muteSelected) colors.danger else null,
                        selected = muteSelected,
                        onClick = {
                            val next = if (latestDirective?.kind == AnswerDirectiveChoice.Kind.MUTE) {
                                null
                            } else {
                                AnswerDirectiveChoice.Mute
                            }
                            latestOnSelectDirective(next)
                        },
                    ),
                )
            }
            val addSectionHeader = if (isNotEmpty()) addHeader else null
            add(
                AHComposerMenuItem(
                    label = photosLabel,
                    icon = Icons.Rounded.PhotoLibrary,
                    sectionHeader = addSectionHeader,
                    enabled = attachmentsEnabled,
                    onClick = { latestActions.onPhotos() },
                ),
            )
            add(
                AHComposerMenuItem(
                    label = cameraLabel,
                    icon = Icons.Rounded.PhotoCamera,
                    enabled = attachmentsEnabled,
                    onClick = { latestActions.onCamera() },
                ),
            )
            add(
                AHComposerMenuItem(
                    label = filesLabel,
                    icon = Icons.Rounded.AttachFile,
                    enabled = attachmentsEnabled,
                    onClick = { latestActions.onFiles() },
                ),
            )
        }
    }
    val plusEnabled = !isSending && !isEnded && (attachmentsEnabled || showQuickReplies || showDirectives)
    val plusActiveTint = when (directive?.kind) {
        AnswerDirectiveChoice.Kind.AWAY -> colors.awayTint
        AnswerDirectiveChoice.Kind.MUTE -> colors.danger
        null -> colors.accent
    }

    AHComposerDock(modifier = modifier) {
        RequestStatusBanners(
            isEnded = isEnded,
            isSending = isSending,
            isOffline = isOffline,
            offlineMacName = offlineMacName,
            selectOnlyMissingIndex = null,
            uploadProgress = uploadProgress,
            onJumpToQuestion = {},
            onRemoveForNow = onRemoveForNow,
        )

        AHComposerCard(
            focused = inputFocused,
            expanded = expanded,
            showHandle = true,
            header = if (directive != null) {
                {
                    DirectivePanel(
                        directive = directive,
                        onUpdate = onSelectDirective,
                        onClear = { onSelectDirective(null) },
                        onTypingChanged = onTypingChanged,
                    )
                }
            } else {
                null
            },
            topContent = if (item.attachments.isNotEmpty()) {
                { StagedReplyAttachmentsRow(item, actions) }
            } else {
                null
            },
            leadingAction = {
                AHAnchoredComposerMenu(
                    expanded = plusMenuOpen && plusEnabled,
                    onDismiss = { setMenu(false) },
                    items = unifiedMenuItems,
                ) {
                    AHComposerPlusButton(
                        onClick = { setMenu(!plusMenuOpen) },
                        contentDescription = stringResource(DesignR.string.attachments),
                        enabled = plusEnabled,
                        active = plusMenuOpen || directive != null,
                        activeTint = plusActiveTint,
                        badgeCount = item.attachments.size,
                        modifier = Modifier.semantics { testTag = "directive-menu-button" },
                    )
                }
            },
            middleActions = if (annotationCount > 0) {
                {
                    AnnotationCountPill(
                        count = annotationCount,
                        onClick = onOpenAnnotations,
                    )
                }
            } else {
                null
            },
            trailingAction = {
                AHComposerSendButton(
                    onClick = {
                        keyboard?.hide()
                        focusManager.clearFocus()
                        onSend()
                    },
                    contentDescription = sendLabel,
                    enabled = canSubmit && !isSending && !isEnded,
                    sending = isSending,
                    tint = sendTint,
                    modifier = Modifier.semantics { testTag = "send-bar-primary" },
                )
            },
        ) {
            AHComposerTextField(
                value = item.text,
                onValueChange = onTextChange,
                placeholder = stringResource(DesignR.string.answer),
                fieldKey = "question-0",
                enabled = actions.enabled && !isSending && !isEnded,
                minLines = if (expanded) 3 else 1,
                maxLines = if (expanded) 8 else 1,
                maxLength = Wire.MAX_ANSWER_TEXT_CHARS,
                textStyle = MaterialTheme.typography.bodyLarge,
                contentPadding = if (expanded) {
                    PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = if (item.attachments.isNotEmpty() || directive != null) 6.dp else 8.dp,
                        bottom = 8.dp,
                    )
                } else {
                    PaddingValues(horizontal = 4.dp, vertical = 14.dp)
                },
                focusRequester = focusRequester,
                onFocusChanged = { focused ->
                    inputFocused = focused
                    onFocusChange(focused)
                },
                revealCaretOnEdit = false,
                modifier = Modifier.semantics { testTag = "reply-input-0" },
            )
        }
    }
}

/**
 * Docked Grok Build–style morphing composer for standalone single replyable Note requests:
 * - Collapsed & clean: sleek `56dp` floating capsule (`[+]  Reply to this note…  [✓ Received]`).
 * - Once focused or drafted: morphs into the `28dp` floating writing card and swaps the trailing
 *   action to a crisp circular `↑` Interject / Wake send button.
 */
@Composable
internal fun DockedSingleNoteComposer(
    noteId: String,
    noteRequestId: String,
    item: QuestionComposerItem,
    actions: ReplyAttachmentActions,
    onTextChange: (String) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    hasReplyOrAnnotations: Boolean,
    willWake: Boolean,
    isSending: Boolean,
    isOffline: Boolean,
    isEnded: Boolean,
    canSend: Boolean,
    annotationCount: Int,
    onAnnotations: () -> Unit,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var inputFocused by remember { mutableStateOf(false) }
    val expanded = inputFocused || item.text.isNotEmpty() || item.attachments.isNotEmpty()
    val enabled = canSend && !isOffline && !isSending && !isEnded
    val sendLabel = when {
        hasReplyOrAnnotations && willWake -> stringResource(DesignR.string.wake)
        hasReplyOrAnnotations -> stringResource(DesignR.string.interject)
        else -> stringResource(DesignR.string.note_received)
    }

    AHComposerDock(modifier = modifier) {
        AHComposerCard(
            focused = inputFocused,
            expanded = expanded,
            showHandle = true,
            topContent = if (item.attachments.isNotEmpty()) {
                { StagedReplyAttachmentsRow(item, actions) }
            } else {
                null
            },
            leadingAction = {
                CompactAttachmentMenuButton(
                    enabled = actions.enabled && actions.canAdd,
                    attachmentCount = item.attachments.size,
                    onTakePhoto = actions.onCamera,
                    onPickPhotos = actions.onPhotos,
                    onPickFiles = actions.onFiles,
                )
            },
            middleActions = if (annotationCount > 0) {
                {
                    AnnotationCountPill(
                        count = annotationCount,
                        onClick = onAnnotations,
                    )
                }
            } else {
                null
            },
            trailingAction = {
                if (hasReplyOrAnnotations || expanded) {
                    AHComposerSendButton(
                        onClick = {
                            keyboard?.hide()
                            focusManager.clearFocus()
                            onAction()
                        },
                        contentDescription = sendLabel,
                        enabled = enabled,
                        sending = isSending,
                        tint = if (hasReplyOrAnnotations) colors.accent else colors.noteTint,
                    )
                } else {
                    NoteReceivedPill(
                        label = sendLabel,
                        enabled = enabled,
                        isSending = isSending,
                        onClick = onAction,
                    )
                }
            },
        ) {
            AHComposerTextField(
                value = item.text,
                onValueChange = onTextChange,
                placeholder = stringResource(DesignR.string.reply_to_this_note),
                fieldKey = "note-$noteId",
                enabled = actions.enabled && !isSending && !isEnded,
                minLines = if (expanded) 3 else 1,
                maxLines = if (expanded) 6 else 1,
                maxLength = Wire.MAX_ANSWER_TEXT_CHARS,
                textStyle = MaterialTheme.typography.bodyLarge,
                contentPadding = if (expanded) {
                    PaddingValues(
                        start = 18.dp,
                        end = 18.dp,
                        top = if (item.attachments.isNotEmpty()) 6.dp else 8.dp,
                        bottom = 8.dp,
                    )
                } else {
                    PaddingValues(horizontal = 4.dp, vertical = 14.dp)
                },
                onFocusChanged = { focused ->
                    inputFocused = focused
                    onTypingChanged(focused)
                },
                revealCaretOnEdit = false,
                modifier = Modifier.semantics { testTag = "note-input-$noteRequestId" },
            )
        }
    }
}

/**
 * Floating Grok Build–style bottom action capsule for multi-question and `selectOnly` Ask pages:
 * - Left: unified `38dp` Directive/Quick-Reply button + `answered/total` progress pill + annotation pill
 * - Top (when armed): inline Away / Mute `DirectivePanel` seamlessly inside the same `28dp` card
 * - Right: `Next ↓` pill while unanswered questions remain, or semantic `Send` pill when ready
 */
@Composable
internal fun SmartSendBar(
    primaryAction: SendBarPrimaryAction,
    answeredCount: Int,
    totalQuestions: Int,
    annotationCount: Int,
    canSubmit: Boolean,
    isSending: Boolean,
    canUseMenu: Boolean,
    onMenuChanged: (Boolean) -> Unit,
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
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    var directiveMenuOpen by remember { mutableStateOf(false) }
    fun setMenu(open: Boolean) {
        directiveMenuOpen = open
        onMenuChanged(open)
    }

    val shape = RoundedCornerShape(28.dp)
    val surfaceColor = if (colors.isDark) Color(0xFF222225) else colors.surface
    val borderColor = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)

    AHComposerDock(modifier = modifier) {
        RequestStatusBanners(
            isEnded = isEnded,
            isSending = isSending,
            isOffline = isOffline,
            offlineMacName = offlineMacName,
            selectOnlyMissingIndex = selectOnlyMissingIndex,
            uploadProgress = null,
            onJumpToQuestion = onJumpToQuestion,
            onRemoveForNow = onRemoveForNow,
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (colors.isDark) 10.dp else 6.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.46f else 0.08f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.12f),
                )
                .clip(shape)
                .background(surfaceColor, shape)
                .border(0.75.dp, borderColor, shape),
        ) {
            // Armed Away / Mute Directive panel seamlessly integrated inside the floating card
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
                        modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .padding(horizontal = 9.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!isEnded && (quickReplies.isNotEmpty() || supportsAwayDirective)) {
                    DirectiveMenuButton(
                        expanded = directiveMenuOpen && (canUseMenu || supportsAwayDirective),
                        enabled = !isSending && !isEnded && (canUseMenu || supportsAwayDirective),
                        canSendQuickReply = canUseMenu,
                        quickReplies = quickReplies,
                        directive = directive,
                        supportsAwayDirective = supportsAwayDirective,
                        onToggle = { setMenu(!directiveMenuOpen) },
                        onDismiss = { setMenu(false) },
                        onQuickReply = onQuickReply,
                        onSelectDirective = onSelectDirective,
                    )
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
                            .height(34.dp)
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
                    AnnotationCountPill(
                        count = annotationCount,
                        onClick = onOpenAnnotations,
                    )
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
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(38.dp)
                        .semantics { testTag = "send-bar-primary" },
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(buttonIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(buttonLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DirectiveMenuButton(
    expanded: Boolean,
    enabled: Boolean,
    canSendQuickReply: Boolean,
    quickReplies: List<String>,
    directive: AnswerDirectiveChoice?,
    supportsAwayDirective: Boolean,
    onToggle: () -> Unit,
    onDismiss: () -> Unit,
    onQuickReply: (String) -> Unit,
    onSelectDirective: (AnswerDirectiveChoice?) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val latestOnQuickReply by rememberUpdatedState(onQuickReply)
    val latestOnSelectDirective by rememberUpdatedState(onSelectDirective)
    val latestDirective by rememberUpdatedState(directive)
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
    val quickRepliesHeader = stringResource(DesignR.string.quick_replies)
    val awayModeLabel = stringResource(DesignR.string.away_mode)
    val stopLabel = stringResource(DesignR.string.stop_using_askhuman)
    val directiveKind = directive?.kind
    val directiveMenuItems = remember(
        quickReplies,
        canSendQuickReply,
        supportsAwayDirective,
        directiveKind,
        quickRepliesHeader,
        awayModeLabel,
        stopLabel,
        colors,
    ) {
        buildList {
            quickReplies.forEachIndexed { idx, reply ->
                add(
                    AHComposerMenuItem(
                        label = reply,
                        icon = Icons.Rounded.ChatBubbleOutline,
                        iconTint = colors.secondaryForeground,
                        sectionHeader = if (idx == 0 && supportsAwayDirective) quickRepliesHeader else null,
                        enabled = canSendQuickReply,
                        onClick = { latestOnQuickReply(reply) },
                    ),
                )
            }
            if (supportsAwayDirective) {
                val awaySelected = directiveKind == AnswerDirectiveChoice.Kind.AWAY
                val muteSelected = directiveKind == AnswerDirectiveChoice.Kind.MUTE
                add(
                    AHComposerMenuItem(
                        label = awayModeLabel,
                        icon = Icons.Rounded.DarkMode,
                        iconTint = colors.awayTint,
                        labelColor = if (awaySelected) colors.awayTint else null,
                        selected = awaySelected,
                        dividerBefore = quickReplies.isNotEmpty(),
                        onClick = {
                            val next = if (latestDirective?.kind == AnswerDirectiveChoice.Kind.AWAY) {
                                null
                            } else {
                                AnswerDirectiveChoice.Away
                            }
                            latestOnSelectDirective(next)
                        },
                    ),
                )
                add(
                    AHComposerMenuItem(
                        label = stopLabel,
                        icon = Icons.Rounded.NotificationsOff,
                        iconTint = colors.danger,
                        labelColor = if (muteSelected) colors.danger else null,
                        selected = muteSelected,
                        onClick = {
                            val next = if (latestDirective?.kind == AnswerDirectiveChoice.Kind.MUTE) {
                                null
                            } else {
                                AnswerDirectiveChoice.Mute
                            }
                            latestOnSelectDirective(next)
                        },
                    ),
                )
            }
        }
    }

    AHAnchoredComposerMenu(
        expanded = expanded,
        onDismiss = onDismiss,
        items = directiveMenuItems,
    ) {
        AHComposerPlusButton(
            onClick = onToggle,
            contentDescription = stringResource(DesignR.string.quick_replies),
            enabled = enabled,
            active = directive != null || expanded,
            activeTint = directiveActiveTint,
            icon = directiveIcon,
            modifier = Modifier.semantics { testTag = "directive-menu-button" },
        )
    }
}

@Composable
private fun AnnotationCountPill(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(colors.annotationPurple.copy(alpha = 0.14f), CircleShape)
            .border(0.5.dp, colors.annotationPurple.copy(alpha = 0.32f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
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
            text = count.toString(),
            color = colors.annotationPurple,
            style = AskHumanTextStyles.caption2.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun RequestStatusBanners(
    isEnded: Boolean,
    isSending: Boolean,
    isOffline: Boolean,
    offlineMacName: String,
    selectOnlyMissingIndex: Int?,
    uploadProgress: Float?,
    onJumpToQuestion: (Int) -> Unit,
    onRemoveForNow: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    if (uploadProgress != null) {
        LinearProgressIndicator(
            progress = { uploadProgress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
        )
    }
    if (isEnded) {
        FloatingStatusPill(
            text = stringResource(DesignR.string.this_request_has_ended),
            tint = colors.secondaryForeground,
        )
    } else if (isSending) {
        FloatingStatusPill(
            text = stringResource(DesignR.string.waiting_for_your_computer_to_confirm),
            tint = colors.accent,
        )
    } else if (isOffline) {
        val pillShape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(pillShape)
                .background(if (colors.isDark) Color(0xFF1D1D20) else colors.surface, pillShape)
                .border(0.75.dp, if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f), pillShape)
                .clickable(onClick = onRemoveForNow)
                .padding(horizontal = 14.dp, vertical = 9.dp),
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
    } else if (selectOnlyMissingIndex != null) {
        val pillShape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(pillShape)
                .background(if (colors.isDark) Color(0xFF1D1D20) else colors.surface, pillShape)
                .border(0.75.dp, colors.warning.copy(alpha = 0.40f), pillShape)
                .clickable { onJumpToQuestion(selectOnlyMissingIndex) }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${stringResource(DesignR.string.choose_an_option_for_every_question)} \u203a",
                color = colors.warningInk,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.Medium),
            )
        }
    }
}

@Composable
private fun FloatingStatusPill(text: String, tint: Color) {
    val colors = AskHumanTheme.colors
    val pillShape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(if (colors.isDark) Color(0xFF1D1D20) else colors.surface, pillShape)
            .border(0.75.dp, if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f), pillShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = tint,
            style = AskHumanTextStyles.footnote,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun NoteReceivedPill(
    label: String,
    enabled: Boolean,
    isSending: Boolean,
    onClick: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val pillFill = if (enabled) {
        colors.noteTint.copy(alpha = 0.16f)
    } else if (colors.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.Black.copy(alpha = 0.06f)
    }
    val pillBorder = if (enabled) colors.noteTint.copy(alpha = 0.34f) else colors.hairline
    val pillInk = if (enabled) {
        colors.noteInk
    } else if (colors.isDark) {
        Color.White.copy(alpha = 0.36f)
    } else {
        Color.Black.copy(alpha = 0.34f)
    }
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(pillFill, CircleShape)
            .border(0.75.dp, pillBorder, CircleShape)
            .clickable(enabled = enabled && !isSending, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (isSending) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = pillInk)
        } else {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = pillInk,
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            color = pillInk,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectivePanel(
    directive: AnswerDirectiveChoice,
    onUpdate: (AnswerDirectiveChoice) -> Unit,
    onClear: () -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val tint = if (directive.kind == AnswerDirectiveChoice.Kind.AWAY) colors.awayTint else colors.danger
    val panelShape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(panelShape)
            .background(tint.copy(alpha = 0.10f), panelShape)
            .border(0.75.dp, tint.copy(alpha = 0.24f), panelShape)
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
                onValueChange = { if (it.length <= AwayNote.MAX_CHARS) onUpdate(directive.copy(note = it)) },
                fieldKey = "directive-away-note",
                maxLength = AwayNote.MAX_CHARS,
                placeholder = stringResource(DesignR.string.add_a_note_optional),
                singleLine = true,
                extraBottomReveal = 12.dp,
                onFocusChanged = onTypingChanged,
            )
            Text(
                stringResource(R.string.req_count, directive.note.length, AwayNote.MAX_CHARS),
                style = AskHumanTextStyles.caption2,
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
    canSend: Boolean,
    annotationCount: Int,
    onAnnotations: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val enabled = canSend && !isOffline && !isSending && !isEnded
    val label = when {
        hasReplyOrAnnotations && willWake -> stringResource(DesignR.string.wake)
        hasReplyOrAnnotations -> stringResource(DesignR.string.interject)
        isGroup -> stringResource(DesignR.string.all_received)
        else -> stringResource(DesignR.string.note_received)
    }

    AHComposerDock(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        ) {
            if (annotationCount > 0) {
                AnnotationCountPill(
                    count = annotationCount,
                    onClick = onAnnotations,
                )
            }
            if (hasReplyOrAnnotations) {
                Button(
                    onClick = onAction,
                    enabled = enabled,
                    shape = CircleShape,
                    colors = requestPrimaryPillButtonColors(colors.accent, colors),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .shadow(
                            elevation = if (colors.isDark) 10.dp else 6.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.46f else 0.10f),
                            spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.14f),
                        ),
                ) {
                    if (isSending) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            } else {
                Box(
                    modifier = Modifier.shadow(
                        elevation = if (colors.isDark) 10.dp else 6.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.46f else 0.08f),
                        spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.12f),
                    ),
                ) {
                    NoteReceivedPill(
                        label = label,
                        enabled = enabled,
                        isSending = isSending,
                        onClick = onAction,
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
    onAddTodo: (String, (Boolean) -> Unit) -> Unit,
    enabled: Boolean,
    onTypingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var expanded by remember(inlineExpanded) { mutableStateOf(inlineExpanded) }
    var showAll by remember { mutableStateOf(false) }
    var addingTodo by rememberSaveable { mutableStateOf(false) }
    var newTodoText by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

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
                    key(todo.id) {
                        if (idx > 0) {
                            AHInsetDivider(startIndent = 34.dp)
                        }
                        val checked = todo.id in selectedTodoIds
                        val dismissState = rememberSwipeToDismissBoxState()
                        SwipeToDismissBox(
                            state = dismissState,
                            gesturesEnabled = enabled,
                            onDismiss = { direction ->
                                when (direction) {
                                    SwipeToDismissBoxValue.StartToEnd -> onCompleteTodo(todo)
                                    SwipeToDismissBoxValue.EndToStart -> onDeleteTodo(todo)
                                    SwipeToDismissBoxValue.Settled -> Unit
                                }
                                scope.launch { dismissState.reset() }
                            },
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
                                    .choice(checked, singleSelect, enabled) { onToggleTodo(todo.id) }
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
                            fieldKey = "inline-todo-add",
                            maxLength = 4000,
                            placeholder = stringResource(DesignR.string.add_todo),
                            minLines = 1,
                            maxLines = 4,
                            extraBottomReveal = 56.dp,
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
                                enabled = !saving && enabled && newTodoText.isNotBlank(),
                                shape = CircleShape,
                                colors = requestPrimaryPillButtonColors(colors.accent, colors),
                                onClick = {
                                    val submitted = newTodoText
                                    saving = true
                                    onAddTodo(submitted.trim()) { accepted ->
                                        saving = false
                                        if (accepted && newTodoText == submitted) {
                                            newTodoText = ""
                                            addingTodo = false
                                        }
                                    }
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

internal fun Modifier.choice(selected: Boolean, single: Boolean, enabled: Boolean, onClick: () -> Unit): Modifier =
    if (single) selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    else toggleable(selected, enabled = enabled, role = Role.Checkbox) { onClick() }

@Composable
internal fun SubmissionRecovery(
    reason: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onStop: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = AskHumanSpacing.pageMargin)) {
        Text(reason, color = AskHumanTheme.colors.danger, style = AskHumanTextStyles.footnote)
        Text(stringResource(R.string.req_retry_hint), style = AskHumanTextStyles.caption2)
        Row {
            TextButton(onClick = onRetry, enabled = canRetry, modifier = Modifier.semantics { testTag = "retry-submission" }) {
                Text(stringResource(DesignR.string.try_again))
            }
            TextButton(onClick = onStop, modifier = Modifier.semantics { testTag = "stop-retrying" }) {
                Text(stringResource(R.string.req_stop_retry))
            }
        }
    }
}
