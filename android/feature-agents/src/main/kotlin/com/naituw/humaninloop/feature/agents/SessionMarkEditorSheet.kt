package com.naituw.humaninloop.feature.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.MarkIconRegistry
import com.naituw.humaninloop.design.MarkLabelPill
import com.naituw.humaninloop.design.MarkTile
import com.naituw.humaninloop.design.R as DesignR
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
    val initialMark = remember(agent.id, markBook) { markBook.mark(agent.macId, agent.agentKey) }
    val blockReason = remember(mac) { AgentCapabilityGating.sessionMarkEditBlockReason(mac) }
    val canEdit = blockReason == null
    val disabledReason = localizedMarkEditBlockReason(blockReason, mac?.name)
    val saveFailedMsg = stringResource(DesignR.string.could_not_save)
    var saving by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var titleReport by remember { mutableStateOf<SessionTitleView?>(null) }

    SessionMarkEditorSheet(
        macId = agent.macId,
        macName = agent.macName,
        agentKind = agent.view.kind,
        agentLabel = agent.view.kindLabel,
        initialMark = initialMark,
        initialTitle = agent.view.title,
        markBook = markBook,
        titleEditable = true,
        editingEnabled = canEdit && !saving,
        disabledReason = disabledReason,
        saving = saving,
        errorMessage = errorText,
        titleSyncReport = titleReport,
        onSaveMark = { nextMark ->
            scope.launch {
                saving = true
                errorText = null
                try {
                    backend.editSessionMark(agent.macId, agent.agentKey, nextMark)
                    onDismiss()
                } catch (err: Throwable) {
                    errorText = err.message ?: saveFailedMsg
                } finally {
                    saving = false
                }
            }
        },
        onSaveTitle = { nextTitle ->
            scope.launch {
                saving = true
                errorText = null
                try {
                    titleReport = backend.editSessionTitle(agent.macId, agent.agentKey, nextTitle)
                } catch (err: Throwable) {
                    errorText = err.message ?: saveFailedMsg
                } finally {
                    saving = false
                }
            }
        },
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
) {
    val colors = AskHumanTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val suggestedColor = remember(macId, markBook) { markBook.nextFreeColor(macId) }
    var draft by remember(initialMark, suggestedColor) {
        mutableStateOf(MarkDraft.of(initialMark, suggestedColor))
    }
    var customGlyphText by remember(initialMark) {
        mutableStateOf(
            if (initialMark != null && !SessionMarkRules.isIcon(initialMark.glyph)) initialMark.glyph else "",
        )
    }
    var titleInput by remember(initialTitle) { mutableStateOf(initialTitle) }

    val commonMarks = remember(macId, markBook, initialMark) {
        markBook.commonMarks(macId = macId, skip = initialMark, limit = 6)
    }

    val previewMark = draft.mark
    val previewDisplay = previewMark?.toMarkDisplay()
    val labelCount = draft.label.codePointCount(0, draft.label.length)
    val labelValid = draft.labelIsValid
    val glyphValid = draft.glyphIsValid

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.groupedBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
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
                IconButton(onClick = onDismiss) {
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
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.secondaryBackground)
                                    .clickable(enabled = editingEnabled) {
                                        draft = MarkDraft.of(preset, suggestedColor)
                                        customGlyphText = if (!SessionMarkRules.isIcon(preset.glyph)) preset.glyph else ""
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
                                .semantics { testTag = "mark-color-$colorId" },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = colorId,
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
                                        .semantics { testTag = "mark-icon-$iconName" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(drawableRes),
                                        contentDescription = iconName,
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (initialMark != null) {
                    OutlinedButton(
                        onClick = { onSaveMark(null) },
                        enabled = editingEnabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(DesignR.string.clear_mark))
                    }
                }
                Button(
                    onClick = { onSaveMark(draft.mark) },
                    enabled = editingEnabled && labelValid && glyphValid && draft.mark != null,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "mark-save-button" },
                ) {
                    if (saving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text(stringResource(DesignR.string.save))
                    }
                }
            }

            // Pinned Title editor + per-layer Title Sync Report
            if (titleEditable && onSaveTitle != null) {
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
                        placeholder = { Text(stringResource(R.string.agents_pinned_title_placeholder)) },
                        singleLine = true,
                        enabled = editingEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "session-title-input" },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = { onSaveTitle("") },
                            enabled = editingEnabled && titleInput.isNotEmpty(),
                        ) {
                            Text(stringResource(R.string.agents_clear_title))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = { onSaveTitle(titleInput.trim()) },
                            enabled = editingEnabled && titleInput.trim() != initialTitle.trim(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier.semantics { testTag = "session-title-save" },
                        ) {
                            Text(stringResource(R.string.agents_save_title))
                        }
                    }

                    if (titleSyncReport != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TitleSyncReportCard(report = titleSyncReport)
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
internal fun localizedMarkEditBlockReason(
    reason: SessionMarkEditBlockReason?,
    macName: String?,
): String? = when (reason) {
    null -> null
    SessionMarkEditBlockReason.MAC_UNAVAILABLE -> stringResource(R.string.agents_mac_not_available)
    SessionMarkEditBlockReason.MAC_OFFLINE -> stringResource(
        R.string.agents_mark_edit_offline,
        macName?.takeIf { it.isNotBlank() } ?: stringResource(DesignR.string.this_mac),
    )
    SessionMarkEditBlockReason.UNSUPPORTED_MAC -> stringResource(
        R.string.agents_mark_edit_unsupported,
        macName?.takeIf { it.isNotBlank() } ?: stringResource(DesignR.string.this_mac),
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
            text = stringResource(DesignR.string.title_synced),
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
    val (icon, tint) = when (layer.state.lowercase()) {
        "written", "ok", "synced" -> Icons.Rounded.CheckCircle to colors.success
        "queued", "pending" -> Icons.Rounded.Schedule to colors.accent
        "failed", "error" -> Icons.Rounded.ErrorOutline to colors.danger
        else -> Icons.Rounded.RemoveCircleOutline to colors.secondaryForeground
    }
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = layer.state,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(15.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${layer.id} · ${layer.state}",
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
