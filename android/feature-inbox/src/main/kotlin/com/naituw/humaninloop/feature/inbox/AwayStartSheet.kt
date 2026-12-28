package com.naituw.humaninloop.feature.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHGlassIconButton
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.AwayStrip
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.dismissKeyboardOnUserDrag
import com.naituw.humaninloop.design.imeAwareNavigationBarsPadding
import com.naituw.humaninloop.engine.AwayOverview
import com.naituw.humaninloop.engine.EndAwayResult
import com.naituw.humaninloop.engine.RemoteBackend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Top-bar moon button controlling Away Mode:
 * - Hollow outline when Away Mode is off -> calls [onOpenStartSheet]
 * - Filled teal circle when Away Mode is on -> ends Away Mode on all active Macs via [backend]
 */
@Composable
fun AwayToolbarButton(
    away: AwayOverview,
    backend: RemoteBackend,
    onOpenStartSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var endFailures by remember { mutableStateOf(emptyList<Pair<String, EndAwayResult>>()) }

    val isOn = away.isGlobal
    val label = stringResource(if (isOn) DesignR.string.end_away_mode else DesignR.string.away_mode)

    AHGlassIconButton(
        icon = if (isOn) Icons.Rounded.DarkMode else Icons.Outlined.DarkMode,
        contentDescription = label,
        onClick = {
            if (isOn) {
                ending = true
                scope.launch {
                    endFailures = endAway(backend, away)
                    ending = false
                }
            } else {
                onOpenStartSheet()
            }
        },
        enabled = !ending,
        active = isOn,
        activeTint = colors.awayTint,
        loading = ending,
        modifier = modifier.semantics { testTag = "away-moon" },
    )

    if (endFailures.isNotEmpty()) {
        AwayEndErrorDialog(endFailures, onDismiss = { endFailures = emptyList() })
    }
}

/**
 * Floating Away Mode strip anchored at the bottom of the Inbox while global Away Mode is active,
 * refreshing its elapsed timer every 30 seconds.
 */
@Composable
fun InboxAwayStrip(
    away: AwayOverview,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 6.dp,
) {
    val scope = rememberCoroutineScope()
    var ending by remember { mutableStateOf(false) }
    var endFailures by remember { mutableStateOf(emptyList<Pair<String, EndAwayResult>>()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(away.isGlobal) {
        if (!away.isGlobal) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    val detail = buildAwayStripDetail(away = away, nowMs = nowMs)
    AwayStrip(
        visible = away.isGlobal,
        detail = detail.ifEmpty { null },
        ending = ending,
        onEnd = {
            ending = true
            scope.launch {
                endFailures = endAway(backend, away)
                ending = false
            }
        },
        modifier = modifier,
        bottomPadding = bottomPadding,
    )

    if (endFailures.isNotEmpty()) {
        AwayEndErrorDialog(endFailures, onDismiss = { endFailures = emptyList() })
    }
}

/**
 * Inline quick Away Mode controls card supporting both one-tap `"End away mode"` across all active
 * Macs (`backend.endAllAwayResults()`) and single-Mac cancellation (`backend.setAway(macId, on = false)`).
 */
@Composable
fun AwayControls(
    away: AwayOverview,
    backend: RemoteBackend,
    onOpenStartSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var busyMacId by remember { mutableStateOf<String?>(null) }
    var endingAll by remember { mutableStateOf(false) }
    var endFailures by remember { mutableStateOf(emptyList<Pair<String, EndAwayResult>>()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(away.isGlobal) {
        if (!away.isGlobal) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    if (!away.isGlobal) {
        AHCard(modifier = modifier, tint = colors.awayTint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DarkMode,
                    contentDescription = null,
                    tint = colors.awayTint,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(DesignR.string.away_mode),
                        color = colors.heading,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                        text = stringResource(DesignR.string.every_automatic_reply_carries_this_sentence_while_d9e564),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = onOpenStartSheet,
                    enabled = away.startable.isNotEmpty(),
                ) {
                    Text(
                        text = stringResource(DesignR.string.on),
                        color = colors.awayTint,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        return
    }

    val detail = buildAwayStripDetail(away = away, nowMs = nowMs)
    AHCard(modifier = modifier.semantics { testTag = "away-controls" }, tint = colors.awayTint) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(colors.awayTint, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(DesignR.string.away_mode_is_on),
                        color = colors.heading,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    )
                    if (detail.isNotEmpty()) {
                        Text(
                            text = detail,
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Button(
                    onClick = {
                        endingAll = true
                        scope.launch {
                            endFailures = endAway(backend, away)
                            endingAll = false
                        }
                    },
                    enabled = !endingAll && busyMacId == null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.awayTint,
                        contentColor = Color.White,
                    ),
                    shape = CircleShape,
                    modifier = Modifier.semantics { testTag = "away-controls-end-all" },
                ) {
                    if (endingAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Text(text = stringResource(DesignR.string.end_away_mode))
                    }
                }
            }

            if (away.globalMacs.size > 1) {
                FlowChipRow {
                    for (mac in away.globalMacs) {
                        val isBusy = busyMacId == mac.id
                        FilterChip(
                            selected = true,
                            onClick = {
                                if (busyMacId != null || endingAll) return@FilterChip
                                busyMacId = mac.id
                                scope.launch {
                                    try {
                                        backend.setAway(macId = mac.id, on = false, note = null)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        val reason = if (mac.online) EndAwayResult.FAILED else EndAwayResult.OFFLINE
                                        endFailures = listOf(mac.name to reason)
                                    } finally {
                                        busyMacId = null
                                    }
                                }
                            },
                            enabled = !endingAll && (busyMacId == null || isBusy),
                            label = {
                                Text(
                                    text = stringResource(R.string.inbox_away_end_mac, mac.name),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 1.75.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = colors.awayTint.copy(alpha = 0.16f),
                                selectedLabelColor = colors.awayOnWhite,
                                selectedTrailingIconColor = colors.awayOnWhite,
                            ),
                            modifier = Modifier.semantics { testTag = "away-end-mac-${mac.id}" },
                        )
                    }
                }
            }
        }
    }

    if (endFailures.isNotEmpty()) {
        AwayEndErrorDialog(endFailures, onDismiss = { endFailures = emptyList() })
    }
}

/**
 * Modal sheet to start Away Mode on one or all available Macs, with optional away note (500-char cap),
 * quick preset messages, and duration / until-ended option.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AwayStartSheet(
    away: AwayOverview,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var uiState by remember { mutableStateOf(AwaySheetState()) }

    LaunchedEffect(away) {
        uiState = uiState.seedIfNeeded(away)
    }

    val presetJudgement = stringResource(R.string.inbox_away_preset_judgement)
    val presetMeeting = stringResource(R.string.inbox_away_preset_meeting)
    val presetSteppingOut = stringResource(R.string.inbox_away_preset_stepping_out)
    val durationNote30m = stringResource(R.string.inbox_away_duration_note_30m)
    val durationNote1h = stringResource(R.string.inbox_away_duration_note_1h)
    val durationNote2h = stringResource(R.string.inbox_away_duration_note_2h)

    val durationSuffix = when (uiState.duration) {
        AwayDurationOption.UNTIL_ENDED -> null
        AwayDurationOption.MINUTES_30 -> durationNote30m
        AwayDurationOption.HOURS_1 -> durationNote1h
        AwayDurationOption.HOURS_2 -> durationNote2h
    }

    val noteLimit = awayNoteLimit(durationSuffix)
    val selectedIds = uiState.selectedOrderedIds(away)
    val allOnlineSelected = away.startable.isNotEmpty() &&
        away.startable.all { it.id in uiState.selectedMacIds }

    val problemText = when {
        uiState.errorMacIds.isEmpty() -> null
        uiState.allFailed -> stringResource(DesignR.string.the_computer_did_not_answer_try_again_when_it_is_913039)
        else -> {
            val names = away.macs
                .filter { it.id in uiState.errorMacIds }
                .joinToString(", ") { it.name }
            stringResource(DesignR.string.not_turned_on_for_arg_it_did_not_answer, names)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
        modifier = modifier,
    ) {
        ReadableWidthContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .imeAwareNavigationBarsPadding()
                    .dismissKeyboardOnUserDrag(),
            ) {
                // Sheet header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.semantics { testTag = "away-close" },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(DesignR.string.close),
                            tint = colors.foreground,
                        )
                    }
                    Text(
                        text = stringResource(DesignR.string.away_mode),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.away_mode_automatically_tells_the_agent_youre_away_d01163),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.subheadline,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )

                    if (away.macs.size > 1) {
                        AHCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(DesignR.string.applies_to_these_computers),
                                    color = colors.heading,
                                    style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.weight(1f),
                                )
                                if (away.startable.isNotEmpty()) {
                                    TextButton(
                                        onClick = { uiState = uiState.selectAllOnline(away) },
                                        modifier = Modifier.semantics { testTag = "away-select-all" },
                                    ) {
                                        Text(
                                            text = if (allOnlineSelected) {
                                                stringResource(DesignR.string.clear)
                                            } else {
                                                stringResource(R.string.inbox_away_all_online)
                                            },
                                            color = colors.awayTint,
                                            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                        )
                                    }
                                }
                            }

                            away.macs.forEachIndexed { index, mac ->
                                if (index > 0) {
                                    AHInsetDivider(startIndent = 34.dp)
                                }
                                AwayMacPickerRow(
                                    mac = mac,
                                    selected = mac.id in selectedIds,
                                    onToggle = { uiState = uiState.toggleMac(mac.id, away) },
                                )
                            }
                        }
                    }

                    if (away.startable.isEmpty()) {
                        val muted = away.macs.any { awayMacUnavailableReason(it) == AwayMacUnavailableReason.HOST_MUTED }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .semantics { testTag = "away-none" },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DesktopAccessDisabled,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (muted) R.string.inbox_away_host_muted
                                    else DesignR.string.no_computer_is_online_with_away_mode_right_now,
                                ),
                                color = colors.warningInk,
                                style = AskHumanTextStyles.footnote,
                            )
                        }
                    }

                    // Duration / until-ended selector
                    AHCard {
                        Text(
                            text = stringResource(R.string.inbox_away_duration_label),
                            color = colors.heading,
                            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowChipRow {
                            val options = listOf(
                                AwayDurationOption.UNTIL_ENDED to stringResource(R.string.inbox_away_duration_until_ended),
                                AwayDurationOption.MINUTES_30 to stringResource(R.string.inbox_away_duration_30m),
                                AwayDurationOption.HOURS_1 to stringResource(R.string.inbox_away_duration_1h),
                                AwayDurationOption.HOURS_2 to stringResource(R.string.inbox_away_duration_2h),
                            )
                            for ((option, label) in options) {
                                FilterChip(
                                    selected = uiState.duration == option,
                                    onClick = { uiState = uiState.selectDuration(option) },
                                    label = { Text(label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.awayTint.copy(alpha = 0.18f),
                                        selectedLabelColor = colors.awayOnWhite,
                                    ),
                                    modifier = Modifier.semantics { testTag = "away-duration-${option.name.lowercase()}" },
                                )
                            }
                        }
                        if (uiState.duration != AwayDurationOption.UNTIL_ENDED) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.inbox_away_duration_hint),
                                color = colors.secondaryForeground,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    // Optional away note + quick presets
                    AHCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(DesignR.string.note_optional),
                                color = colors.heading,
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.inbox_away_char_count, uiState.note.length, noteLimit),
                                color = if (uiState.note.length >= noteLimit) colors.warningInk else colors.secondaryForeground,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = uiState.note,
                            onValueChange = {
                                if (it.length <= noteLimit || it.length < uiState.note.length) uiState = uiState.updateNote(it)
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(DesignR.string.go_with_your_best_judgement_ask_again_if_you_are_5feb84),
                                    color = colors.secondaryForeground,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            minLines = 2,
                            maxLines = 5,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.awayTint,
                                cursorColor = colors.awayTint,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { testTag = "away-note" },
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.inbox_away_presets_label),
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowChipRow {
                            val presets = listOf(
                                AwayPresetKey.BEST_JUDGEMENT to presetJudgement,
                                AwayPresetKey.IN_MEETING to presetMeeting,
                                AwayPresetKey.STEPPING_OUT to presetSteppingOut,
                            )
                            for ((key, text) in presets) {
                                val selected = uiState.note.trim() == text
                                FilterChip(
                                    selected = selected,
                                    onClick = { uiState = uiState.applyPreset(text) },
                                    label = {
                                        Text(
                                            text = text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.awayTint.copy(alpha = 0.18f),
                                        selectedLabelColor = colors.awayOnWhite,
                                    ),
                                    modifier = Modifier.semantics { testTag = "away-preset-${key.name.lowercase()}" },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(DesignR.string.every_automatic_reply_carries_this_sentence_while_d9e564),
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    if (problemText != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .semantics { testTag = "away-problem" },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = colors.warning,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = problemText,
                                color = colors.warningInk,
                                style = AskHumanTextStyles.footnote,
                            )
                        }
                    }
                }

                // Pinned primary CTA
                Surface(
                    color = colors.groupedBackground,
                    tonalElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = {
                            if (selectedIds.isEmpty() || uiState.sending) return@Button
                            uiState = uiState.copy(sending = true, errorMacIds = emptyList(), allFailed = false)
                            val wireNote = uiState.composeWireNote(durationSuffix)
                            scope.launch {
                                val failed = mutableListOf<String>()
                                for (macId in selectedIds) {
                                    try {
                                        backend.setAway(macId = macId, on = true, note = wireNote)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        failed.add(macId)
                                    }
                                }
                                uiState = uiState.withFailureResult(selectedIds, failed)
                                if (failed.isEmpty()) {
                                    onDismiss()
                                }
                            }
                        },
                        enabled = selectedIds.isNotEmpty() && !uiState.sending && uiState.note.length <= noteLimit,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.awayTint,
                            contentColor = Color.White,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp)
                            .height(50.dp)
                            .semantics { testTag = "away-start" },
                    ) {
                        if (uiState.sending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color.White,
                            )
                        } else {
                            Text(
                                text = stringResource(DesignR.string.turn_on_away_mode),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AwayMacPickerRow(
    mac: AwayOverview.Entry,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val unavailable = awayMacUnavailableReason(mac)
    val subtitle = when (unavailable) {
        AwayMacUnavailableReason.UPDATE_REQUIRED -> stringResource(DesignR.string.update_askhuman_on_this_computer_first)
        AwayMacUnavailableReason.OFFLINE -> stringResource(DesignR.string.offline_cannot_be_set_now)
        AwayMacUnavailableReason.HOST_MUTED -> stringResource(R.string.inbox_away_host_muted)
        null -> stringResource(DesignR.string.online)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = unavailable == null, role = Role.Checkbox, onClick = onToggle)
            .padding(vertical = 8.dp)
            .semantics { testTag = "away-mac-${mac.id}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (selected) colors.awayTint else colors.secondaryForeground.copy(alpha = 0.55f),
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = mac.name,
                color = if (unavailable == null) colors.heading else colors.secondaryForeground,
                style = AskHumanTextStyles.subheadline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = colors.secondaryForeground,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun buildAwayStripDetail(away: AwayOverview, nowMs: Long): String {
    val parts = mutableListOf<String>()
    val lessThanMinute = stringResource(DesignR.string.less_than_a_minute)
    away.sinceMs?.let { since ->
        val duration = formatAwayDuration(sinceMs = since, nowMs = nowMs, lessThanMinuteLabel = lessThanMinute)
        parts.add(stringResource(DesignR.string.for_arg, duration))
    }
    if (away.replies > 0) {
        parts.add(pluralStringResource(DesignR.plurals.arg_automatic_replies, away.replies, away.replies))
    }
    if (away.globalMacs.size > 1) {
        parts.add(pluralStringResource(DesignR.plurals.arg_computers, away.globalMacs.size, away.globalMacs.size))
    }
    return parts.joinToString(" · ")
}

private suspend fun endAway(backend: RemoteBackend, away: AwayOverview): List<Pair<String, EndAwayResult>> =
    try {
        endAwayFailures(away, backend.endAllAwayResults())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        away.globalMacs.map { it.name to EndAwayResult.FAILED }
    }

@Composable
private fun AwayEndErrorDialog(failures: List<Pair<String, EndAwayResult>>, onDismiss: () -> Unit) {
    val offline = stringResource(DesignR.string.offline)
    val unsupported = stringResource(R.string.inbox_away_unsupported)
    val failed = stringResource(DesignR.string.failed)
    val colors = AskHumanTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(DesignR.string.could_not_end_away_mode),
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                text = failures.joinToString("\n") { (name, result) ->
                    val reason = when (result) {
                        EndAwayResult.OFFLINE -> offline
                        EndAwayResult.UNSUPPORTED -> unsupported
                        else -> failed
                    }
                    "$name · $reason"
                },
                color = colors.foreground,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(DesignR.string.ok),
                    color = colors.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        containerColor = colors.surface,
    )
}
