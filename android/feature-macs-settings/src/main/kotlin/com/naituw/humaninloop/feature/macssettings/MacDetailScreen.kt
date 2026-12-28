package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHDetailTopHeader
import com.naituw.humaninloop.design.AHInsetDivider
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
import com.naituw.humaninloop.design.rememberIsHeaderScrolled
import com.naituw.humaninloop.engine.AwayMuteResult
import com.naituw.humaninloop.engine.AwayNote
import com.naituw.humaninloop.engine.BackendException
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.Caps
import com.naituw.humaninloop.protocol.DeviceIcon
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import com.naituw.humaninloop.design.R as DesignR

/**
 * Detailed management screen for one paired Mac:
 * - Rename / local alias editor (`backend.renameMac`)
 * - 12-icon [DeviceIconPicker] grid (`backend.setMacIcon`)
 * - Per-Mac Away Mode toggle + optional note (`backend.setAway`)
 * - Host and per-Agent mute controls with links to pending requests
 * - Active channel Slot Takeover button (`backend.takeSlot`)
 * - Connection & protocol details (transport TLS/WSS, caps, last seen, paired date, epoch/rev, delivery mode)
 * - Unpair Mac with [DestructiveConfirmDialog] (`backend.unpair`)
 */
@Composable
fun MacDetailScreen(
    macId: String,
    engine: EngineState,
    backend: RemoteBackend,
    onBack: () -> Unit,
    onOpenInbox: (String?) -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    protocolDetails: MacProtocolDetails? = null,
    backgroundServiceEnabled: Boolean = engine.serviceActive,
    onUnpaired: () -> Unit = onBack,
    keepaliveState: KeepaliveState = if (engine.serviceActive) KeepaliveState.ACTIVE else KeepaliveState.PAUSED,
    pendingCount: Int = pendingPageCounts(engine)[macId] ?: 0,
    bottomInset: Dp = 0.dp,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val isScrolled = rememberIsHeaderScrolled(listState)
    val mac = remember(engine.macs, macId) { engine.macs.firstOrNull { it.id == macId } }

    var showRenameDialog by remember { mutableStateOf(false) }
    var aliasDraft by remember { mutableStateOf("") }
    var showAwayNoteDialog by remember { mutableStateOf(false) }
    var awayNoteDraft by remember { mutableStateOf("") }
    var awayBusy by remember { mutableStateOf(false) }
    var pendingMute by remember(macId) { mutableStateOf<MuteControl?>(null) }
    var muteResult by remember(macId) { mutableStateOf<AwayMuteResult>(AwayMuteResult.Ok) }
    var confirmUnpair by remember { mutableStateOf(false) }
    var takingSlot by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<MacActionFailure?>(null) }

    suspend fun performAction(title: Int, action: suspend () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure = MacActionFailure(title, macFailureLabel(error))
        }
    }

    fun toggleMute(control: MuteControl, muted: Boolean) {
        if (pendingMute != null) return
        pendingMute = control
        scope.launch {
            try {
                performAction(R.string.ms_mute_failed) {
                    muteResult = if (control.agent == null) {
                        backend.setHostMute(macId, muted)
                    } else {
                        backend.setAgentMute(macId, control.agent, muted)
                    }
                }
            } finally {
                pendingMute = null
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .semantics { testTag = "mac-detail" },
        containerColor = colors.groupedBackground,
        topBar = {
            AHDetailTopHeader(
                title = mac?.name ?: stringResource(DesignR.string.computer),
                isScrolled = isScrolled,
                onBack = if (showBackButton) onBack else null,
                backContentDescription = stringResource(R.string.ms_dev_back),
            )
        },
    ) { innerPadding ->
        if (mac == null) {
            EmptyStateView(
                title = stringResource(DesignR.string.this_computer_is_no_longer_paired),
                icon = Icons.Rounded.DesktopAccessDisabled,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            )
            return@Scaffold
        }

        val statusKind = resolveMacStatusPill(mac, engine.phase)
        val isAway = mac.isGlobalAway
        val awayUnavailable = when {
            !mac.caps.away -> R.string.ms_away_mode_unsupported
            mac.link != MacLink.ONLINE -> R.string.ms_away_mode_offline
            mac.isHostMuted -> R.string.ms_away_mode_host_muted
            else -> null
        }
        val canToggleAway = awayUnavailable == null && !awayBusy
        val awayReplies = mac.away?.global?.replies ?: 0
        val transportLabel = if (mac.isDirect) {
            stringResource(if (mac.directConnected) R.string.ms_transport_direct else R.string.ms_transport_direct_offline)
        } else {
            resolveTransportLabel(engine.phase, protocolDetails?.transport)
        }

        ReadableWidthContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = AskHumanSpacing.pageMargin,
                    end = AskHumanSpacing.pageMargin,
                    top = 12.dp,
                    bottom = 12.dp + bottomInset,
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
                            AHInsetDivider(startIndent = 0.dp)

                            // Rename / Alias row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                                    .clickable(role = Role.Button) {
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
                                    contentDescription = stringResource(DesignR.string.rename_computer),
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            if (mac.alias != null) {
                                AHInsetDivider(startIndent = 0.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_computers_own_name),
                                    value = mac.macName,
                                )
                            }

                            AHInsetDivider(startIndent = 0.dp)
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
                                        performAction(DesignR.string.could_not_save) { backend.setMacIcon(mac.id, chosen?.wireValue) }
                                    }
                                },
                            )
                        }
                        Text(
                            text = stringResource(DesignR.string.the_name_and_icon_are_only_changed_on_this_device),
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
                            tint = if (isAway) colors.awayInk else colors.secondaryForeground,
                        )
                        AHCard(tint = if (isAway) colors.awayTint else null) {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .toggleable(value = isAway, enabled = canToggleAway, role = Role.Switch) { wantOn ->
                                        if (wantOn) {
                                            awayNoteDraft = mac.away?.global?.note.orEmpty()
                                            showAwayNoteDialog = true
                                        } else {
                                            scope.launch {
                                                awayBusy = true
                                                performAction(DesignR.string.could_not_end_away_mode) {
                                                    backend.setAway(mac.id, on = false, note = null)
                                                }
                                                awayBusy = false
                                            }
                                        }
                                    }
                                    .semantics { testTag = "mac-away-toggle" },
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
                                    Text(
                                        text = stringResource(awayUnavailable ?: R.string.ms_away_mode_mac_desc),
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
                                        onCheckedChange = null,
                                        colors = SwitchDefaults.colors(
                                            checkedTrackColor = colors.awayTint,
                                            checkedThumbColor = Color.White,
                                        ),
                                    )
                                }
                            }
                            if (isAway) {
                                Spacer(modifier = Modifier.height(8.dp))
                                AHInsetDivider(startIndent = 0.dp)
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

                if (mac.caps.agentMute || mac.link == MacLink.ONLINE) {
                    item(key = "agent-takeover") {
                        AgentTakeoverCard(
                            mac = mac,
                            controls = remember(mac, engine.inbox) { muteControls(mac, engine) },
                            pending = pendingMute,
                            onOpenInbox = onOpenInbox,
                            onToggle = ::toggleMute,
                        )
                    }
                }

                // 3. Questions & Slot Takeover
                item(key = "questions-slot") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(title = stringResource(DesignR.string.questions))
                        AHCard {
                            DetailKeyValueRow(
                                label = stringResource(DesignR.string.waiting_for_you),
                                value = pendingCount.toString(),
                            )
                            mac.slot?.let { slot ->
                                AHInsetDivider(startIndent = 0.dp)
                                if (slot.autoActivation) {
                                    DetailKeyValueRow(
                                        label = stringResource(DesignR.string.questions_go_to),
                                        value = if (slot.active) {
                                            stringResource(DesignR.string.this_device)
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
                                                    performAction(DesignR.string.could_not_switch) { backend.takeSlot(mac.id) }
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
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.SwapHoriz,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            Spacer(modifier = Modifier.size(8.dp))
                                            Text(text = stringResource(DesignR.string.send_questions_to_this_device))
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
                                            text = stringResource(DesignR.string.every_question_is_sent_to_this_device),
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
                                AHInsetDivider(startIndent = 0.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_transport),
                                    value = transportLabel,
                                    monospaced = true,
                                )
                            }
                            mac.lastSeenAtMs?.let { seenMs ->
                                AHInsetDivider(startIndent = 0.dp)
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
                            AHInsetDivider(startIndent = 0.dp)
                            val pairedDate = remember(mac.pairedAtMs) {
                                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(mac.pairedAtMs))
                            }
                            DetailKeyValueRow(
                                label = stringResource(DesignR.string.paired),
                                value = pairedDate,
                            )
                            AHInsetDivider(startIndent = 0.dp)
                            DetailKeyValueRow(
                                label = stringResource(R.string.ms_protocol_version),
                                value = "v${protocolDetails?.protocolVersion ?: Wire.PROTO}",
                                monospaced = true,
                            )
                            protocolDetails?.lastEpoch?.takeIf { it.isNotBlank() }?.let { epoch ->
                                AHInsetDivider(startIndent = 0.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_epoch),
                                    value = epoch.take(12),
                                    monospaced = true,
                                )
                            }
                            protocolDetails?.lastRev?.let { rev ->
                                AHInsetDivider(startIndent = 0.dp)
                                DetailKeyValueRow(
                                    label = stringResource(R.string.ms_revision),
                                    value = rev.toString(),
                                    monospaced = true,
                                )
                            }
                            AHInsetDivider(startIndent = 0.dp)
                            val deliveryMode = resolveAndroidDeliveryMode(
                                serviceActive = keepaliveState == KeepaliveState.ACTIVE,
                                backgroundServiceEnabled = backgroundServiceEnabled,
                            )
                            DetailKeyValueRow(
                                label = stringResource(R.string.ms_delivery_mode),
                                value = stringResource(deliveryMode.labelRes),
                                valueColor = when (deliveryMode) {
                                    AndroidDeliveryMode.LIVE_MQTT_KEEPALIVE -> colors.successInk
                                    AndroidDeliveryMode.BACKGROUND_PAUSED -> colors.warningInk
                                    AndroidDeliveryMode.FOREGROUND_ONLY -> colors.secondaryForeground
                                },
                            )

                            // Capability chips
                            AHInsetDivider(startIndent = 0.dp)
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
                                    text = stringResource(DesignR.string.unpair_this_computer),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Text(
                            text = stringResource(R.string.ms_offline_unpair),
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
                title = { Text(stringResource(DesignR.string.rename_computer)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(DesignR.string.leave_it_empty_to_use_the_computers_own_name),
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
                                performAction(DesignR.string.could_not_save) { backend.renameMac(mac.id, next) }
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
            val length = awayNoteDraft.trim().length
            val valid = length <= AwayNote.MAX_CHARS
            AlertDialog(
                onDismissRequest = { showAwayNoteDialog = false },
                title = { Text(stringResource(DesignR.string.turn_on_away_mode)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(awayUnavailable ?: DesignR.string.every_automatic_reply_carries_this_sentence_while_d9e564),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                        )
                        OutlinedTextField(
                            value = awayNoteDraft,
                            onValueChange = { awayNoteDraft = it },
                            placeholder = { Text(stringResource(DesignR.string.note_for_the_agents_optional)) },
                            isError = !valid,
                            supportingText = { Text(stringResource(R.string.ms_character_count, length, AwayNote.MAX_CHARS)) },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = valid && canToggleAway,
                        onClick = {
                            val cleaned = awayNoteDraft.trim().ifEmpty { null }
                            showAwayNoteDialog = false
                            scope.launch {
                                awayBusy = true
                                performAction(R.string.ms_away_failed) { backend.setAway(mac.id, on = true, note = cleaned) }
                                awayBusy = false
                            }
                        },
                    ) {
                        Text(
                            text = stringResource(DesignR.string.turn_on_away_mode),
                            color = colors.awayInk,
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

        MuteResultDialog(
            result = muteResult,
            onOpenInbox = onOpenInbox,
            onDismiss = { muteResult = AwayMuteResult.Ok },
        )

        failure?.let { error ->
            AlertDialog(
                onDismissRequest = { failure = null },
                title = { Text(stringResource(error.title)) },
                text = { Text(stringResource(error.message)) },
                confirmButton = {
                    TextButton(onClick = { failure = null }) { Text(stringResource(DesignR.string.ok)) }
                },
                containerColor = colors.surface,
            )
        }

        if (confirmUnpair) {
            PairingRemovalDialog(
                title = stringResource(DesignR.string.unpair_arg, mac.name),
                message = stringResource(R.string.ms_unpair_details),
                confirmLabel = stringResource(DesignR.string.unpair),
                remove = { backend.unpair(mac.id) },
                onRemoved = onUnpaired,
                onDismiss = { confirmUnpair = false },
            )
        }
    }
}

private data class MacActionFailure(val title: Int, val message: Int)

private fun macFailureLabel(error: Exception): Int = when (error) {
    is BackendException.MacOffline -> DesignR.string.the_computer_is_offline_try_again_when_it_is_back
    is BackendException.UnknownMac -> DesignR.string.this_computer_is_no_longer_paired
    is BackendException.TimedOut -> DesignR.string.the_computer_did_not_answer_in_time_check_that_it_2c3cfb
    is BackendException.Cancelled -> DesignR.string.cancelled
    is BackendException.Rejected -> R.string.ms_action_rejected
    is BackendException.Unavailable -> R.string.ms_action_unavailable
    is java.io.IOException -> R.string.ms_storage_failed
    else -> R.string.ms_action_failed
}

@Composable
internal fun PairingRemovalDialog(
    title: String,
    message: String,
    confirmLabel: String,
    remove: suspend () -> Unit,
    onRemoved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    DestructiveConfirmDialog(
        visible = true,
        title = title,
        message = failure?.let { stringResource(it) + "\n\n" }.orEmpty() + message,
        details = listOf(stringResource(R.string.ms_usage_kept), stringResource(R.string.ms_offline_unpair)),
        confirmLabel = if (busy) stringResource(R.string.ms_removing) else confirmLabel,
        onConfirm = {
            if (!busy) {
                busy = true
                failure = null
                scope.launch {
                    try {
                        remove()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        failure = macFailureLabel(error)
                        return@launch
                    } finally {
                        busy = false
                    }
                    onRemoved()
                }
            }
        },
        onDismiss = { if (!busy) onDismiss() },
    )
}

/** Shared status pill rendering live connection / slot / broker state with color-coded dot. */
@Composable
fun MacStatusPill(
    kind: MacStatusPillKind,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val (label, tint) = when (kind) {
        MacStatusPillKind.CONNECTED -> stringResource(DesignR.string.connected) to colors.success
        MacStatusPillKind.CONNECTING -> stringResource(DesignR.string.connecting) to colors.warningInk
        MacStatusPillKind.UPDATING -> stringResource(DesignR.string.updating) to colors.secondaryForeground
        MacStatusPillKind.UPDATE_PENDING -> stringResource(DesignR.string.update_pending) to colors.warningInk
        MacStatusPillKind.SLOT_TAKEN -> stringResource(R.string.ms_slot_taken) to colors.warningInk
        MacStatusPillKind.OFFLINE -> stringResource(DesignR.string.computer_offline) to colors.foreground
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
        stringResource(R.string.ms_agent_takeover) to caps.agentMute,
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
            modifier = Modifier.weight(1.5f),
            textAlign = TextAlign.End,
            style = if (monospaced) {
                AskHumanTextStyles.code
            } else {
                MaterialTheme.typography.bodyMedium
            },
            maxLines = if (monospaced) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
