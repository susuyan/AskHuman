package com.naituw.humaninloop.feature.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.dismissKeyboardOnUserDrag
import com.naituw.humaninloop.design.imeAwareNavigationBarsPadding
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkIconRegistry
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.MarkTile
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.markIconName
import com.naituw.humaninloop.engine.AgentItem
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.MarkBook
import com.naituw.humaninloop.protocol.MarkDraft
import com.naituw.humaninloop.protocol.MarkView
import com.naituw.humaninloop.protocol.SessionMarkRules
import com.naituw.humaninloop.protocol.SessionTitle
import com.naituw.humaninloop.protocol.SessionTitleLayer
import com.naituw.humaninloop.protocol.SessionTitleView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Exported modal sheet for editing an Agent session's Mark (24 vector icons, 10 equal-luminance
 * colors, 8-char no-emoji label) and Pinned Title, displaying the Mac's per-layer Title Sync Report.
 *
 * Also usable by `:feature-request` and `:app` directly for any Agent session, or in preset mode
 * (`titleEditable = false`) for New Task mark presets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionMarkEditorSheet(
    agent: AgentItem,
    mac: MacState?,
    markBook: MarkBook,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var savedMark by remember(agent.id) { mutableStateOf(markBook.mark(agent.macId, agent.agentKey)) }
    val originalTitle = remember(agent.id) { agent.view.title }
    val blockReason = remember(mac) { AgentCapabilityGating.sessionMarkEditBlockReason(mac) }
    val canEdit = blockReason == null
    val disabledReason = localizedMarkEditBlockReason(blockReason, mac?.name)
    val saveFailedMsg = stringResource(DesignR.string.could_not_save)
    val markLabel = stringResource(R.string.agents_session_mark)
    val titleLabel = stringResource(DesignR.string.title)
    var saving by remember(agent.id) { mutableStateOf(false) }
    var errorText by remember(agent.id) { mutableStateOf<String?>(null) }
    var titleReport by remember(agent.id) { mutableStateOf<SessionTitleView?>(null) }

    fun save(markChanged: Boolean, nextMark: MarkView?, nextTitle: String?) {
        if (saving) return
        saving = true
        errorText = null
        scope.launch {
            val errors = mutableListOf<String>()
            suspend fun write(label: String, apply: suspend () -> Unit) {
                try {
                    apply()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    errors += "$label · ${error.message ?: saveFailedMsg}"
                }
            }
            try {
                // These are independent Mac operations. Only an acknowledged field moves its baseline.
                if (markChanged) write(markLabel) {
                    savedMark = backend.editSessionMark(agent.macId, agent.agentKey, nextMark)
                }
                if (nextTitle != null) write(titleLabel) {
                    titleReport = backend.editSessionTitle(agent.macId, agent.agentKey, nextTitle)
                }
                if (errors.isNotEmpty()) errorText = errors.joinToString("\n")
                else if (titleReport == null) onDismiss()
            } finally {
                saving = false
            }
        }
    }

    SessionMarkEditorSheet(
        macId = agent.macId,
        macName = agent.macName,
        agentKind = agent.view.kind,
        agentLabel = agent.view.kindLabel,
        initialMark = savedMark,
        initialTitle = originalTitle,
        markBook = markBook,
        titleEditable = true,
        editingEnabled = canEdit && !saving,
        disabledReason = disabledReason,
        saving = saving,
        errorMessage = errorText,
        titleSyncReport = titleReport,
        onSaveMark = { save(true, it, null) },
        onSaveChanges = ::save,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionMarkEditorSheet(
    macId: String,
    macName: String,
    agentKind: String,
    agentLabel: String,
    initialMark: MarkView?,
    initialTitle: String,
    markBook: MarkBook,
    titleEditable: Boolean,
    onSaveMark: (MarkView?) -> Unit,
    onDismiss: () -> Unit,
    editingEnabled: Boolean = true,
    disabledReason: String? = null,
    saving: Boolean = false,
    errorMessage: String? = null,
    titleSyncReport: SessionTitleView? = null,
    onSaveTitle: ((String) -> Unit)? = null,
    onSaveChanges: ((markChanged: Boolean, mark: MarkView?, title: String?) -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val busy by rememberUpdatedState(saving)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !busy })

    val suggestedColor = remember(macId) { markBook.nextFreeColor(macId) }
    var draft by remember(initialMark, suggestedColor) {
        mutableStateOf(MarkDraft.of(initialMark, suggestedColor))
    }
    var customGlyphText by remember(initialMark) {
        mutableStateOf(
            if (initialMark != null && !SessionMarkRules.isIcon(initialMark.glyph)) initialMark.glyph else "",
        )
    }
    val baselineTitle = titleSyncReport?.title ?: initialTitle
    var titleInput by remember(macId, baselineTitle, titleSyncReport) { mutableStateOf(baselineTitle) }
    val editTitle = titleEditable && (onSaveChanges != null || onSaveTitle != null)
    val titleDirty = editTitle && titleInput.trim() != baselineTitle.trim()
    val titleValid = !titleDirty || SessionTitle.clean(titleInput) != null
    val markDirty = draft.mark != initialMark
    // Legacy hosts dismiss on mark save. Wait for their title acknowledgement first.
    var pendingMarkSave by remember { mutableStateOf(false) }
    LaunchedEffect(titleSyncReport, errorMessage, saving) {
        if (pendingMarkSave && !saving) {
            pendingMarkSave = false
            if (errorMessage == null && titleSyncReport != null) onSaveMark(draft.mark)
        }
    }

    val commonMarks = remember(macId, markBook, initialMark) {
        markBook.commonMarks(macId = macId, skip = initialMark, limit = 6)
    }

    val previewMark = draft.mark
    val previewDisplay = previewMark?.toMarkDisplay()
    val labelCount = draft.label.codePointCount(0, draft.label.length)
    val labelValid = draft.labelIsValid
    val glyphValid = draft.glyphIsValid

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .imeAwareNavigationBarsPadding()
                .dismissKeyboardOnUserDrag()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (titleEditable) {
                        stringResource(DesignR.string.edit_mark_and_title)
                    } else {
                        stringResource(R.string.agents_session_mark_preset)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.heading,
                )
                IconButton(onClick = onDismiss, enabled = !saving) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(DesignR.string.cancel))
                }
            }

            if (!editingEnabled && disabledReason != null) {
                AHCard(tint = colors.warning, padding = 12.dp) {
                    Text(disabledReason, style = AskHumanTextStyles.footnote, color = colors.warningInk)
                }
            }

            // Live preview card
            AHCard(padding = 14.dp) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    AgentBadge(
                        kind = agentKind,
                        label = agentLabel,
                        size = 44.dp,
                        mark = previewDisplay,
                        cutoutColor = colors.secondaryGroupedBackground,
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = SessionTitle.clean(titleInput) ?: agentLabel,
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.heading,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (previewDisplay != null) {
                                MarkLabelPill(mark = previewDisplay)
                            }
                        }
                        Text(
                            text = macName.ifBlank { agentLabel },
                            style = AskHumanTextStyles.caption2,
                            color = colors.secondaryForeground,
                        )
                    }
                }
            }

            // Common / recently used marks
            if (commonMarks.isNotEmpty()) {
                AHCard(padding = 12.dp) {
                    Text(
                        text = stringResource(DesignR.string.common_marks),
                        style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.secondaryForeground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowChipRow(horizontalSpacing = 8.dp, verticalSpacing = 8.dp) {
                        commonMarks.forEach { preset ->
                            val display = preset.toMarkDisplay()
                            val iconName = if (preset.label.isEmpty() && SessionMarkRules.isIcon(preset.glyph)) {
                                markIconName(SessionMarkRules.iconName(preset.glyph))
                            } else null
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.secondaryBackground)
                                    .clickable(enabled = editingEnabled) {
                                        draft = MarkDraft.of(preset, suggestedColor)
                                        customGlyphText = if (!SessionMarkRules.isIcon(preset.glyph)) preset.glyph else ""
                                    }
                                    .semantics {
                                        selected = preset == previewMark
                                        if (iconName != null) contentDescription = iconName
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MarkTile(mark = display, side = 22.dp)
                                if (preset.label.isNotEmpty()) {
                                    Text(
                                        text = preset.label,
                                        style = AskHumanTextStyles.caption2,
                                        color = colors.foreground,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 10 Equal-luminance color swatches
            AHCard(padding = 12.dp) {
                Text(
                    text = stringResource(DesignR.string.colour),
                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.secondaryForeground,
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowChipRow(horizontalSpacing = 10.dp, verticalSpacing = 10.dp) {
                    MarkIconRegistry.allColors.forEach { (colorId, swatch) ->
                        val selected = draft.color == colorId
                        val colorName = stringResource(
                            when (colorId) {
                                "red" -> DesignR.string.red
                                "orange" -> DesignR.string.orange
                                "gold" -> DesignR.string.gold
                                "green" -> DesignR.string.green
                                "teal" -> DesignR.string.teal
                                "blue" -> DesignR.string.blue
                                "indigo" -> DesignR.string.indigo
                                "violet" -> DesignR.string.violet
                                "pink" -> DesignR.string.pink
                                else -> DesignR.string.slate
                            },
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(swatch, CircleShape)
                                .then(
                                    if (selected) {
                                        Modifier.border(2.5.dp, colors.heading, CircleShape)
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable(enabled = editingEnabled) {
                                    draft = draft.copy(color = colorId, colorTouched = true)
                                }
                                .semantics {
                                    testTag = "mark-color-$colorId"
                                    contentDescription = colorName
                                    this.selected = selected
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 24 Vector Icons grid (6 columns x 4 rows) + single-char custom glyph
            AHCard(padding = 12.dp) {
                Text(
                    text = stringResource(DesignR.string.icon),
                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.secondaryForeground,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val iconRows = remember { MarkIconRegistry.allIcons.chunked(6) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    iconRows.forEach { rowIcons ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            rowIcons.forEach { (iconName, drawableRes) ->
                                val protocolGlyph = SessionMarkRules.iconGlyph(iconName)
                                val selected = draft.glyph == protocolGlyph
                                val iconLabel = markIconName(iconName)
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) {
                                                MarkIconRegistry.colorOf(draft.color)
                                            } else {
                                                colors.secondaryBackground
                                            },
                                        )
                                        .clickable(enabled = editingEnabled) {
                                            customGlyphText = ""
                                            draft = draft.copy(glyph = protocolGlyph, colorTouched = true)
                                        }
                                        .semantics {
                                            testTag = "mark-icon-$iconName"
                                            contentDescription = iconLabel
                                            this.selected = selected
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(drawableRes),
                                        contentDescription = null,
                                        tint = if (selected) Color.White else colors.foreground,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = customGlyphText,
                    onValueChange = { input ->
                        customGlyphText = input
                        draft = draft.copy(glyph = input.trim(), colorTouched = true)
                    },
                    label = { Text(stringResource(R.string.agents_single_char_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        keyboard?.hide()
                        focusManager.clearFocus()
                    }),
                    isError = !glyphValid,
                    supportingText = if (!glyphValid) {
                        { Text(stringResource(DesignR.string.the_symbol_must_be_one_letter_digit_character_or_f96633)) }
                    } else {
                        null
                    },
                    enabled = editingEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Label input (max 8 chars, no emoji)
            AHCard(padding = 12.dp) {
                OutlinedTextField(
                    value = draft.label,
                    onValueChange = { next ->
                        draft = draft.copy(label = next)
                    },
                    label = { Text(stringResource(DesignR.string.label_e_g_frontend_ios_release)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        keyboard?.hide()
                        focusManager.clearFocus()
                    }),
                    isError = !labelValid,
                    supportingText = {
                        Text(
                            text = if (!labelValid) {
                                stringResource(
                                    DesignR.string.the_label_can_have_up_to_arg_characters_and_no_emoji,
                                    SessionMarkRules.MAX_LABEL_CHARS,
                                )
                            } else {
                                stringResource(
                                    R.string.agents_label_counter,
                                    labelCount,
                                    SessionMarkRules.MAX_LABEL_CHARS,
                                )
                            },
                        )
                    },
                    enabled = editingEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { testTag = "mark-label-input" },
                )
            }

            if (editTitle) {
                AHCard(padding = 12.dp) {
                    Text(
                        text = stringResource(DesignR.string.title),
                        style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.secondaryForeground,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        isError = !titleValid,
                        placeholder = { Text(stringResource(R.string.agents_pinned_title_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            keyboard?.hide()
                            focusManager.clearFocus()
                        }),
                        enabled = editingEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "session-title-input" },
                    )
                    if (!titleValid) {
                        Text(stringResource(R.string.agents_title_required), color = colors.dangerInk)
                    }

                    if (titleSyncReport != null && !titleDirty) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TitleSyncReportCard(report = titleSyncReport)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (initialMark != null && draft.mark != null) {
                    OutlinedButton(
                        onClick = {
                            draft = MarkDraft.of(null, suggestedColor)
                            customGlyphText = ""
                        },
                        enabled = editingEnabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(DesignR.string.clear_mark))
                    }
                }
                Button(
                    onClick = {
                        val title = titleInput.trim().takeIf { titleDirty && it.isNotEmpty() }
                        when {
                            onSaveChanges != null -> onSaveChanges(markDirty, draft.mark, title)
                            title != null -> {
                                pendingMarkSave = markDirty
                                onSaveTitle?.invoke(title)
                            }
                            markDirty -> onSaveMark(draft.mark)
                        }
                    },
                    enabled = editingEnabled && labelValid && glyphValid && titleValid && (markDirty || titleDirty),
                    modifier = Modifier.weight(1f).semantics { testTag = "mark-save-button" },
                ) {
                    if (saving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text(stringResource(DesignR.string.save))
                    }
                }
            }

            errorMessage?.let { err ->
                Text(err, style = AskHumanTextStyles.footnote, color = colors.dangerInk)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun localizedMarkEditBlockReason(
    reason: SessionMarkEditBlockReason?,
    macName: String?,
): String? = when (reason) {
    null -> null
    SessionMarkEditBlockReason.MAC_UNAVAILABLE -> stringResource(reason.messageRes)
    else -> stringResource(
        reason.messageRes,
        macName?.takeIf { it.isNotBlank() } ?: stringResource(DesignR.string.computer),
    )
}

@Composable
private fun TitleSyncReportCard(report: SessionTitleView) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.secondaryBackground)
            .padding(10.dp)
            .semantics { testTag = "title-sync-report" },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(
                when (titleSyncSummary(report.layers.map { it.state })) {
                    TitleSyncSummary.SYNCED -> DesignR.string.title_synced
                    TitleSyncSummary.FAILED -> R.string.agents_title_sync_failed
                    TitleSyncSummary.PARTIAL -> R.string.agents_title_sync_partial
                    TitleSyncSummary.SAVED -> R.string.agents_title_saved
                },
            ),
            style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
            color = colors.heading,
        )
        report.layers.forEach { layer ->
            TitleLayerRow(layer)
        }
    }
}

@Composable
private fun TitleLayerRow(layer: SessionTitleLayer) {
    val colors = AskHumanTheme.colors
    val state = titleSyncState(layer.state)
    val (icon, tint) = when (state) {
        TitleSyncState.DONE -> Icons.Rounded.CheckCircle to colors.success
        TitleSyncState.QUEUED -> Icons.Rounded.Schedule to colors.accent
        TitleSyncState.FAILED -> Icons.Rounded.ErrorOutline to colors.danger
        else -> Icons.Rounded.RemoveCircleOutline to colors.secondaryForeground
    }
    val status = stringResource(
        when (state) {
            TitleSyncState.DONE -> DesignR.string.done
            TitleSyncState.FAILED -> DesignR.string.failed
            TitleSyncState.SKIPPED -> if (layer.level == "none") R.string.agents_unsupported else R.string.agents_skipped
            TitleSyncState.UNSUPPORTED -> R.string.agents_unsupported
            TitleSyncState.QUEUED -> R.string.agents_sync_queued
            TitleSyncState.UNKNOWN -> DesignR.string.unknown
        },
    )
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
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${layer.id} · $status",
                style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.Medium),
                color = colors.heading,
            )
            if (layer.detail.isNotBlank()) {
                Text(
                    text = layer.detail,
                    style = AskHumanTextStyles.caption2,
                    color = colors.secondaryForeground,
                )
            }
        }
    }
}

@Composable
internal fun MarkQuickActions(
    expanded: Boolean,
    agent: AgentItem,
    hasMark: Boolean,
    disabledReason: String?,
    backend: RemoteBackend,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val fallback = stringResource(DesignR.string.could_not_save)
    var clearing by remember(agent.id) { mutableStateOf(false) }
    var error by remember(agent.id, expanded) { mutableStateOf<String?>(null) }
    DropdownMenu(expanded = expanded, onDismissRequest = { if (!clearing) onDismiss() }) {
        DropdownMenuItem(
            text = { Text(stringResource(DesignR.string.edit_mark_and_title)) },
            enabled = disabledReason == null && !clearing,
            onClick = {
                onDismiss()
                onEdit()
            },
        )
        if (hasMark) {
            DropdownMenuItem(
                text = { Text(stringResource(DesignR.string.clear_mark)) },
                enabled = disabledReason == null && !clearing,
                onClick = {
                    clearing = true
                    scope.launch {
                        try {
                            backend.editSessionMark(agent.macId, agent.agentKey, null)
                            onDismiss()
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            error = exception.message ?: fallback
                        } finally {
                            clearing = false
                        }
                    }
                },
            )
        }
        (disabledReason ?: error)?.let {
            Text(it, style = AskHumanTextStyles.footnote, modifier = Modifier.padding(12.dp))
        }
    }
}
