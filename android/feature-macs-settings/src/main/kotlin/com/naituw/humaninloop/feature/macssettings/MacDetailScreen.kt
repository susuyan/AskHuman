package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.DeviceIconBadge
import com.naituw.humaninloop.design.EmptyStateView
import com.naituw.humaninloop.design.FlowChipRow
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import com.naituw.humaninloop.design.R as DesignR

/**
 * Detailed management screen for one paired Mac:
 * - Rename / local alias editor (`backend.renameMac`)
 * - 12-icon [DeviceIconPicker] grid (`backend.setMacIcon`)
 * - Per-Mac Away Mode toggle + optional note (`backend.setAway`)
 * - Active channel Slot Takeover button (`backend.takeSlot`)
 * - Connection & protocol details (transport TLS/WSS, caps, last seen, paired date, epoch/rev, delivery mode)
 * - Unpair Mac with [DestructiveConfirmDialog] (`backend.unpair`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MacDetailScreen(
    macId: String,
    engine: EngineState,
    backend: RemoteBackend,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    protocolDetails: MacProtocolDetails? = null,
    backgroundServiceEnabled: Boolean = engine.serviceActive,
    onUnpaired: () -> Unit = onBack,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val mac = remember(engine.macs, macId) { engine.macs.firstOrNull { it.id == macId } }

    var showRenameDialog by remember { mutableStateOf(false) }
    var aliasDraft by remember { mutableStateOf("") }
    var showAwayNoteDialog by remember { mutableStateOf(false) }
    var awayNoteDraft by remember { mutableStateOf("") }
    var awayBusy by remember { mutableStateOf(false) }
    var confirmUnpair by remember { mutableStateOf(false) }
    var takingSlot by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .semantics { testTag = "mac-detail" },
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = mac?.name ?: stringResource(DesignR.string.mac),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.ms_dev_back),
                                tint = colors.accent,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.groupedBackground),
            )
        },
    ) { innerPadding ->
        if (mac == null) {
            EmptyStateView(
                title = stringResource(DesignR.string.this_mac_is_no_longer_paired),
                icon = Icons.Rounded.DesktopAccessDisabled,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            return@Scaffold
        }

        val statusKind = resolveMacStatusPill(mac, engine.phase)
        val isAway = mac.away?.global != null
        val awayReplies = mac.away?.global?.replies ?: 0
        val transportLabel = resolveTransportLabel(engine.phase, protocolDetails?.transport)

        ReadableWidthContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    horizontal = AskHumanSpacing.pageMargin,
                    vertical = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 1. Identity & Device Icon Picker
                item(key = "identity") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AHCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                DeviceIconBadge(deviceIcon = mac.effectiveIcon, size = 48.dp)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = mac.name,
                                        color = colors.heading,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    FlowChipRow {
                                        MacStatusPill(kind = statusKind)
                                        if (isAway) {
                                            AHChip(
                                                text = stringResource(DesignR.string.away),
                                                icon = Icons.Rounded.DarkMode,
                                                tint = colors.awayTint,
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)

                            // Rename / Alias row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                    .clickable {
                                        aliasDraft = mac.alias.orEmpty()
                                        showRenameDialog = true
                                    }
                                    .padding(vertical = 8.dp)
                                    .semantics { testTag = "mac-rename-row" },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(DesignR.string.name),
                                    color = colors.foreground,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = mac.name,
                                    color = colors.accent,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(DesignR.string.rename_mac),
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            if (mac.alias != null) {
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                DetailKeyValueRow(
                                    label = stringResource(DesignR.string.macs_own_name),
                                    value = mac.macName,
                                )
                            }

                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(DesignR.string.icon),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            DeviceIconPicker(
                                selectedOverride = DeviceIcon.fromWireValue(mac.iconOverride),
                                defaultIcon = DeviceIcon.fromWireValue(mac.macIcon),
                                defaultBadge = stringResource(DesignR.string.str_default),
                                fallback = DeviceIcon.IMAC,
                                onSelect = { chosen ->
                                    scope.launch {
                                        runCatching { backend.setMacIcon(mac.id, chosen?.wireValue) }
                                    }
                                },
                            )
                        }
                        Text(
                            text = stringResource(DesignR.string.the_name_and_icon_are_only_changed_on_this_phone),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                // 2. Away Mode for this Mac
                item(key = "away") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(
                            title = stringResource(DesignR.string.away_mode),
                            icon = Icons.Rounded.DarkMode,
                            tint = if (isAway) colors.awayTint else colors.secondaryForeground,
                        )
                        AHCard(tint = if (isAway) colors.awayTint else null) {
                            val canToggleAway = mac.caps.away && mac.link == MacLink.ONLINE && !awayBusy
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = stringResource(DesignR.string.away_mode),
                                        color = colors.heading,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    )
                                    val desc = when {
                                        !mac.caps.away -> stringResource(R.string.ms_away_mode_unsupported)
                                        mac.link != MacLink.ONLINE -> stringResource(R.string.ms_away_mode_offline)
                                        else -> stringResource(R.string.ms_away_mode_mac_desc)
                                    }
                                    Text(
                                        text = desc,
                                        color = colors.secondaryForeground,
                                        style = AskHumanTextStyles.footnote,
                                    )
                                }
                                if (awayBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.awayTint,
                                    )
                                } else {
                                    Switch(
                                        checked = isAway,
                                        enabled = canToggleAway,
                                        onCheckedChange = { wantOn ->
                                            if (wantOn) {
                                                awayNoteDraft = mac.away?.global?.note.orEmpty()
                                                showAwayNoteDialog = true
                                            } else {
                                                scope.launch {
                                                    awayBusy = true
                                                    runCatching { backend.setAway(mac.id, on = false, note = null) }
                                                        .onFailure { errorMessage = it.message ?: it.javaClass.simpleName }
                                                    awayBusy = false
                                                }
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedTrackColor = colors.awayTint,
                                            checkedThumbColor = Color.White,
                                        ),
                                        modifier = Modifier.semantics { testTag = "mac-away-toggle" },
                                    )
                                }
                            }
                            if (isAway) {
                                Spacer(modifier = Modifier.height(8.dp))
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowChipRow {
                                    if (awayReplies > 0) {
                                        AHChip(
                                            text = stringResource(R.string.ms_away_replies_count, awayReplies),
                                            tint = colors.awayTint,
                                        )
                                    }
                                    mac.away?.global?.note?.takeIf { it.isNotBlank() }?.let { note ->
                                        AHChip(
                                            text = note,
                                            tint = colors.foreground,
                                            fill = colors.awayTint,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Questions & Slot Takeover
                item(key = "questions-slot") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(title = stringResource(DesignR.string.questions))
                        AHCard {
                            DetailKeyValueRow(
                                label = stringResource(DesignR.string.waiting_for_you),
                                value = mac.pendingCount.toString(),
                            )
                            mac.slot?.let { slot ->
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                if (slot.autoActivation) {
                                    DetailKeyValueRow(
                                        label = stringResource(DesignR.string.questions_go_to),
                                        value = if (slot.active) {
                                            stringResource(DesignR.string.this_phone)
                                        } else {
                                            stringResource(DesignR.string.another_channel)
                                        },
                                        valueColor = if (slot.active) colors.successInk else colors.warningInk,
                                    )
                                    if (!slot.active) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    takingSlot = true
                                                    runCatching { backend.takeSlot(mac.id) }
                                                        .onFailure { errorMessage = it.message ?: it.javaClass.simpleName }
                                                    takingSlot = false
                                                }
                                            },
                                            enabled = !takingSlot && mac.link == MacLink.ONLINE,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                                .semantics { testTag = "take-slot" },
                                        ) {
                                            if (takingSlot) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                    color = Color.White,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.SwapHoriz,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Spacer(modifier = Modifier.size(8.dp))
                                            Text(text = stringResource(DesignR.string.send_questions_to_this_phone))
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhoneAndroid,
                                            contentDescription = null,
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Text(
                                            text = stringResource(DesignR.string.every_question_is_sent_to_your_phone),
                                            color = colors.secondaryForeground,
                                            style = AskHumanTextStyles.footnote,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Connection & Protocol Details
                item(key = "protocol-details") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(title = stringResource(R.string.ms_connection_protocol))
                        AHCard {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(DesignR.string.status),
                                    color = colors.foreground,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                MacStatusPill(kind = statusKind)
                            }
                            if (transportLabel != null) {
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_transport),
                                    value = transportLabel,
                                    monospaced = true,
                                )
                            }
                            mac.lastSeenAtMs?.let { seenMs ->
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(DesignR.string.last_seen),
                                        color = colors.foreground,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    RelativeTimeText(epochMillis = seenMs)
                                }
                            }
                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                            val pairedDate = remember(mac.pairedAtMs) {
                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(mac.pairedAtMs))
                            }
                            DetailKeyValueRow(
                                label = stringResource(DesignR.string.paired),
                                value = pairedDate,
                            )
                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                            DetailKeyValueRow(
                                label = stringResource(R.string.ms_protocol_version),
                                value = "v${protocolDetails?.protocolVersion ?: Wire.PROTO}",
                                monospaced = true,
                            )
                            protocolDetails?.lastEpoch?.takeIf { it.isNotBlank() }?.let { epoch ->
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_epoch),
                                    value = epoch.take(12),
                                    monospaced = true,
                                )
                            }
                            protocolDetails?.lastRev?.let { rev ->
                                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_revision),
                                    value = rev.toString(),
                                    monospaced = true,
                                )
                            }
                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                            val deliveryMode = resolveAndroidDeliveryMode(
                                serviceActive = engine.serviceActive,
                                backgroundServiceEnabled = backgroundServiceEnabled,
                            )
                            DetailKeyValueRow(
                                label = stringResource(R.string.ms_delivery_mode),
                                value = when (deliveryMode) {
                                    AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE ->
                                        stringResource(R.string.ms_delivery_live_mqtt)
                                    AndroidDeliveryMode.FOREGROUND_ONLY ->
                                        stringResource(R.string.ms_delivery_foreground_only)
                                },
                                valueColor = when (deliveryMode) {
                                    AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE -> colors.successInk
                                    AndroidDeliveryMode.FOREGROUND_ONLY -> colors.secondaryForeground
                                },
                            )

                            // Capability chips
                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.ms_capabilities),
                                color = colors.secondaryForeground,
                                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            CapabilityBadges(caps = mac.caps)
                        }
                    }
                }

                // 5. Destructive Unpair Mac Section
                item(key = "unpair") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AHCard {
                            OutlinedButton(
                                onClick = { confirmUnpair = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                    .semantics { testTag = "unpair-mac" },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = stringResource(DesignR.string.unpair_this_mac),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Text(
                            text = stringResource(DesignR.string.the_mac_is_told_and_its_keys_are_removed_from_this_39e5d5),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }

        // Rename Mac dialog
        if (showRenameDialog) {
            AlertDialog(
                onDismissRequest = { showRenameDialog = false },
                title = { Text(stringResource(DesignR.string.rename_mac)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(DesignR.string.leave_it_empty_to_use_the_name_the_mac_gives_itself),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                        )
                        OutlinedTextField(
                            value = aliasDraft,
                            onValueChange = { aliasDraft = it },
                            placeholder = { Text(mac.macName) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val next = aliasDraft.trim().ifEmpty { null }
                            showRenameDialog = false
                            scope.launch {
                                runCatching { backend.renameMac(mac.id, next) }
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(DesignR.string.save),
                            color = colors.accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameDialog = false }) {
                        Text(
                            text = stringResource(DesignR.string.cancel),
                            color = colors.secondaryForeground,
                        )
                    }
                },
                containerColor = colors.surface,
            )
        }

        // Turn on Away Mode dialog (allows optional away note)
        if (showAwayNoteDialog) {
            AlertDialog(
                onDismissRequest = { showAwayNoteDialog = false },
                title = { Text(stringResource(DesignR.string.turn_on_away_mode)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(DesignR.string.every_automatic_reply_carries_this_sentence_while_d9e564),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                        )
                        OutlinedTextField(
                            value = awayNoteDraft,
                            onValueChange = { awayNoteDraft = it },
                            placeholder = { Text(stringResource(DesignR.string.note_for_the_agents_optional)) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val cleaned = awayNoteDraft.trim().ifEmpty { null }
                            showAwayNoteDialog = false
                            scope.launch {
                                awayBusy = true
                                runCatching { backend.setAway(mac.id, on = true, note = cleaned) }
                                    .onFailure { errorMessage = it.message ?: it.javaClass.simpleName }
                                awayBusy = false
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(DesignR.string.turn_on_away_mode),
                            color = colors.awayTint,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAwayNoteDialog = false }) {
                        Text(
                            text = stringResource(DesignR.string.cancel),
                            color = colors.secondaryForeground,
                        )
                    }
                },
                containerColor = colors.surface,
            )
        }

        // Slot / Away failure alert
        if (errorMessage != null) {
            AlertDialog(
                onDismissRequest = { errorMessage = null },
                title = { Text(stringResource(DesignR.string.could_not_switch)) },
                text = { Text(errorMessage.orEmpty()) },
                confirmButton = {
                    TextButton(onClick = { errorMessage = null }) {
                        Text(stringResource(DesignR.string.ok))
                    }
                },
                containerColor = colors.surface,
            )
        }

        // Unpair destructive confirmation
        DestructiveConfirmDialog(
            visible = confirmUnpair,
            title = stringResource(DesignR.string.unpair_arg, mac.name),
            message = stringResource(DesignR.string.usage_already_recorded_this_month_is_kept_in_the_c0720c),
            confirmLabel = stringResource(DesignR.string.unpair),
            onConfirm = {
                confirmUnpair = false
                scope.launch {
                    runCatching { backend.unpair(mac.id) }
                    onUnpaired()
                }
            },
            onDismiss = { confirmUnpair = false },
        )
    }
}

/** Shared status pill rendering live connection / slot / broker state with color-coded dot. */
@Composable
fun MacStatusPill(
    kind: MacStatusPillKind,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val (label, tint) = when (kind) {
        MacStatusPillKind.CONNECTED -> stringResource(DesignR.string.connected) to colors.successInk
        MacStatusPillKind.CONNECTING -> stringResource(DesignR.string.connecting) to colors.warningInk
        MacStatusPillKind.UPDATING -> stringResource(DesignR.string.updating) to colors.secondaryForeground
        MacStatusPillKind.UPDATE_PENDING -> stringResource(DesignR.string.update_pending) to colors.warningInk
        MacStatusPillKind.SLOT_TAKEN -> stringResource(R.string.ms_slot_taken) to colors.warningInk
        MacStatusPillKind.OFFLINE -> stringResource(DesignR.string.mac_offline) to colors.systemGray
        MacStatusPillKind.BROKER_REFUSED -> stringResource(R.string.ms_broker_refused) to colors.dangerInk
        MacStatusPillKind.BROKER_UNREACHABLE -> stringResource(DesignR.string.broker_unreachable) to colors.dangerInk
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        StatusDot(color = tint, size = 7.dp)
        AHChip(text = label, tint = tint)
    }
}

@Composable
private fun CapabilityBadges(caps: Caps) {
    val colors = AskHumanTheme.colors
    val items = listOf(
        stringResource(R.string.ms_cap_away) to caps.away,
        stringResource(R.string.ms_cap_todos) to caps.todos,
        stringResource(R.string.ms_cap_watch) to caps.watch,
        stringResource(R.string.ms_cap_interject) to caps.interject,
        stringResource(R.string.ms_cap_new_task) to caps.newTask,
        stringResource(R.string.ms_cap_skills) to caps.taskSkills,
        stringResource(R.string.ms_cap_annotations) to caps.annotations,
        stringResource(R.string.ms_cap_html) to caps.htmlBlocks,
        stringResource(R.string.ms_cap_history) to caps.sessionHistory,
        stringResource(R.string.ms_cap_marks) to caps.sessionMarks,
        stringResource(R.string.ms_cap_notes) to caps.notes,
        stringResource(R.string.ms_cap_traffic) to (caps.trafficUsage || caps.trafficSync),
        stringResource(R.string.ms_cap_binary) to caps.binary,
    )
    FlowChipRow {
        for ((label, supported) in items) {
            if (supported) {
                AHChip(text = label, tint = colors.accent)
            }
        }
    }
}

@Composable
private fun DetailKeyValueRow(
    label: String,
    value: String,
    monospaced: Boolean = false,
    valueColor: Color = AskHumanTheme.colors.secondaryForeground,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = colors.foreground,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            color = valueColor,
            style = if (monospaced) {
                AskHumanTextStyles.code
            } else {
                MaterialTheme.typography.bodyMedium
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
