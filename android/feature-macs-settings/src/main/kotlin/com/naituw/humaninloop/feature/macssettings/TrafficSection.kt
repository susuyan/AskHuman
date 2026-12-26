package com.naituw.humaninloop.feature.macssettings

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DeviceIconRegistry
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.TrafficRecord
import com.naituw.humaninloop.store.RollingTrafficSummary
import com.naituw.humaninloop.store.TrafficLedger
import com.naituw.humaninloop.store.TrafficReminder
import com.naituw.humaninloop.store.TrafficReminderStep
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import com.naituw.humaninloop.design.R as DesignR

/**
 * Inline traffic section rendered inside [MacsScreen] and [SettingsScreen]:
 * - Monthly Data Use Reminder step picker (`Off` / `1 GB` / `2 GB` / `5 GB` / `10 GB`, 80% & 100%)
 * - Monthly multi-device broker traffic total + Refresh button (`backend.refreshTraffic`)
 * - Rolling 30-day broker + asset TX/RX breakdown (from [TrafficLedger])
 * - Expandable per-device usage and local phone usage breakdowns
 * - Optional navigation link to full [TrafficDetailScreen]
 */
@Composable
fun TrafficSection(
    engine: EngineState,
    reminderStep: TrafficReminderStep,
    onReminderStepChanged: (TrafficReminderStep) -> Unit,
    onRefreshTraffic: () -> Unit,
    modifier: Modifier = Modifier,
    trafficLedger: TrafficLedger? = null,
    refreshing: Boolean = false,
    onOpenDetail: (() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    var devicesExpanded by remember { mutableStateOf(false) }
    var phoneExpanded by remember { mutableStateOf(false) }

    val brokerTraffic = engine.brokerTraffic
    val brokerId = engine.brokerHost?.let(TrafficRecord::brokerId) ?: brokerTraffic?.broker
    val rolling = remember(trafficLedger, brokerId) {
        if (trafficLedger != null && brokerId != null) {
            trafficLedger.rollingSummary(broker = brokerId, days = 30)
        } else {
            null
        }
    }
    val hasCompleteHistory = remember(brokerTraffic) {
        hasCompleteMonthlyHistory(brokerTraffic?.month, brokerTraffic?.records.orEmpty())
    }
    val reminderDue = remember(brokerTraffic?.totalBytes, reminderStep) {
        val total = brokerTraffic?.totalBytes ?: 0L
        TrafficReminder.due(total, reminderStep)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Traffic reminder step picker card.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionHeader(
                title = stringResource(DesignR.string.data_use_reminders),
                icon = Icons.Rounded.DataUsage,
            )
            AHCard {
                TrafficReminderStepRow(
                    selected = reminderStep,
                    onSelect = onReminderStepChanged,
                )
                if (reminderStep != TrafficReminderStep.OFF) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TrafficThresholdProgress(
                        usedBytes = brokerTraffic?.totalBytes ?: engine.traffic?.totalBytes ?: 0L,
                        step = reminderStep,
                        due = reminderDue,
                    )
                }
            }
            Text(
                text = stringResource(DesignR.string.the_inbox_says_so_when_this_months_use_gets_close_b80f4f),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
                modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin),
            )
        }

        // 2. This month + Rolling 30-day + Per-device summary card.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionHeader(
                title = stringResource(DesignR.string.this_month),
                trailing = {
                    TrafficRefreshButton(
                        refreshing = refreshing,
                        onClick = onRefreshTraffic,
                    )
                },
            )
            AHCard {
                if (brokerTraffic != null) {
                    TrafficKeyValueRow(
                        label = stringResource(DesignR.string.recorded_devices),
                        value = brokerTraffic.records.size.toString(),
                    )
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    TrafficKeyValueRow(
                        label = stringResource(DesignR.string.recorded_message_traffic),
                        value = TrafficByteFormatter.format(brokerTraffic.totalBytes),
                        emphasize = true,
                    )
                    if (!hasCompleteHistory) {
                        Text(
                            text = stringResource(DesignR.string.this_months_record_is_incomplete),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }

                    // Expandable per-device breakdown.
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    ExpandableHeaderRow(
                        title = stringResource(DesignR.string.usage_by_device),
                        expanded = devicesExpanded,
                        onToggle = { devicesExpanded = !devicesExpanded },
                    )
                    AnimatedVisibility(visible = devicesExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val syncedAt = trafficLedger?.syncedAt.orEmpty()
                            for (record in brokerTraffic.records) {
                                DeviceTrafficRecordRow(
                                    record = record,
                                    macs = engine.macs,
                                    syncedAtMs = syncedAt[record.key],
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(DesignR.string.waiting_for_mac_usage),
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }

                // Older Macs without trafficUsage capability.
                val legacyMacs = engine.macs.filter { !it.caps.trafficUsage }
                for (mac in legacyMacs) {
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    Text(
                        text = stringResource(DesignR.string.update_arg_to_include_its_usage, mac.name),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        modifier = Modifier.padding(vertical = 6.dp),
                    )
                }

                // Rolling 30-day compact summary when TrafficLedger is available.
                if (rolling != null && (rolling.totalWireBytes > 0L || rolling.totalAssetBytes > 0L)) {
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    TrafficKeyValueRow(
                        label = stringResource(R.string.ms_traffic_rolling_30d),
                        value = TrafficByteFormatter.format(rolling.totalWireBytes),
                    )
                }

                // Expandable "This phone" local traffic counters.
                engine.traffic?.let { phoneStats ->
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    ExpandableHeaderRow(
                        title = stringResource(DesignR.string.this_phone),
                        expanded = phoneExpanded,
                        onToggle = { phoneExpanded = !phoneExpanded },
                    )
                    AnimatedVisibility(visible = phoneExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            TrafficKeyValueRow(
                                label = stringResource(DesignR.string.sent),
                                value = TrafficByteFormatter.format(phoneStats.bytesOut),
                            )
                            TrafficKeyValueRow(
                                label = stringResource(DesignR.string.received),
                                value = TrafficByteFormatter.format(phoneStats.bytesIn),
                            )
                            TrafficKeyValueRow(
                                label = stringResource(DesignR.string.messages),
                                value = phoneStats.totalMsgs.toString(),
                            )
                        }
                    }
                }

                if (engine.trafficStorageIssue) {
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = colors.warning,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(DesignR.string.traffic_could_not_be_saved_the_estimate_may_be_013eb9),
                            color = colors.warningInk,
                            style = AskHumanTextStyles.footnote,
                        )
                    }
                }

                if (onOpenDetail != null) {
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                            .clickable(onClick = onOpenDetail)
                            .padding(vertical = 6.dp)
                            .semantics { testTag = "traffic-open-detail" },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.ms_traffic_view_details),
                            color = colors.accent,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.secondaryForeground,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Text(
                text = stringResource(DesignR.string.adds_each_devices_own_sent_and_received_messages_c919bf),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote,
                modifier = Modifier.padding(horizontal = AskHumanSpacing.pageMargin),
            )
        }
    }
}

/**
 * Full-screen data usage detail view with rolling 30-day broker + asset TX/RX breakdown,
 * monthly multi-device breakdown, refresh control (`backend.refreshTraffic`), and reminder step
 * configuration (`Off` / `1 GB` / `2 GB` / `5 GB` / `10 GB`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficDetailScreen(
    engine: EngineState,
    backend: RemoteBackend,
    reminderStep: TrafficReminderStep,
    onReminderStepChanged: (TrafficReminderStep) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trafficLedger: TrafficLedger? = null,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }

    val brokerTraffic = engine.brokerTraffic
    val brokerId = engine.brokerHost?.let(TrafficRecord::brokerId) ?: brokerTraffic?.broker
    val rolling = remember(trafficLedger, brokerId) {
        if (trafficLedger != null && brokerId != null) {
            trafficLedger.rollingSummary(broker = brokerId, days = 30)
        } else {
            null
        }
    }
    val due = remember(brokerTraffic?.totalBytes, reminderStep) {
        TrafficReminder.due(brokerTraffic?.totalBytes ?: 0L, reminderStep)
    }

    val triggerRefresh: () -> Unit = {
        if (!refreshing) {
            scope.launch {
                refreshing = true
                runCatching { backend.refreshTraffic() }
                refreshing = false
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.ms_traffic_details),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.ms_dev_back),
                            tint = colors.accent,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = triggerRefresh,
                        enabled = !refreshing,
                        modifier = Modifier.semantics { testTag = "traffic-detail-refresh" },
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.ms_traffic_refresh),
                                tint = colors.accent,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.groupedBackground),
            )
        },
    ) { innerPadding ->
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
                // Reminder Step Card
                item(key = "reminder") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(title = stringResource(DesignR.string.data_use_reminders))
                        AHCard {
                            TrafficReminderStepRow(
                                selected = reminderStep,
                                onSelect = onReminderStepChanged,
                            )
                            if (reminderStep != TrafficReminderStep.OFF) {
                                Spacer(modifier = Modifier.height(10.dp))
                                TrafficThresholdProgress(
                                    usedBytes = brokerTraffic?.totalBytes ?: engine.traffic?.totalBytes ?: 0L,
                                    step = reminderStep,
                                    due = due,
                                )
                            }
                        }
                        Text(
                            text = stringResource(DesignR.string.the_inbox_says_so_when_this_months_use_gets_close_b80f4f),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.footnote,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                // Rolling 30-day breakdown (Broker vs Asset, TX vs RX)
                item(key = "rolling-30d") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(title = stringResource(R.string.ms_traffic_rolling_30d))
                        AHCard {
                            RollingTrafficCardBody(rolling = rolling, fallbackPhoneStats = engine.traffic)
                        }
                    }
                }

                // Monthly multi-device breakdown
                item(key = "devices") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionHeader(title = stringResource(DesignR.string.usage_by_device))
                        AHCard {
                            if (brokerTraffic == null || brokerTraffic.records.isEmpty()) {
                                Text(
                                    text = stringResource(DesignR.string.waiting_for_mac_usage),
                                    color = colors.secondaryForeground,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(vertical = 6.dp),
                                )
                            } else {
                                val syncedAt = trafficLedger?.syncedAt.orEmpty()
                                brokerTraffic.records.forEachIndexed { idx, record ->
                                    if (idx > 0) {
                                        HorizontalDivider(
                                            color = colors.separator,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(vertical = 8.dp),
                                        )
                                    }
                                    DeviceTrafficRecordRow(
                                        record = record,
                                        macs = engine.macs,
                                        syncedAtMs = syncedAt[record.key],
                                        showTxRxBreakdown = true,
                                    )
                                }
                            }
                        }
                    }
                }

                // Caveat footer
                item(key = "caveat") {
                    Text(
                        text = stringResource(DesignR.string.adds_each_devices_own_sent_and_received_messages_c919bf),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RollingTrafficCardBody(
    rolling: RollingTrafficSummary?,
    fallbackPhoneStats: com.naituw.humaninloop.engine.TrafficStats?,
) {
    val colors = AskHumanTheme.colors
    if (rolling == null && fallbackPhoneStats == null) {
        Text(
            text = stringResource(R.string.ms_traffic_no_rolling_data),
            color = colors.secondaryForeground,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        return
    }
    if (rolling != null) {
        val brokerTx = (rolling.payloadBytesOut - rolling.assetBytesOut).coerceAtLeast(0L)
        val brokerRx = (rolling.payloadBytesIn - rolling.assetBytesIn).coerceAtLeast(0L)
        TrafficKeyValueRow(
            label = stringResource(R.string.ms_traffic_wire_total),
            value = TrafficByteFormatter.format(rolling.totalWireBytes),
            emphasize = true,
        )
        HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
        TrafficKeyValueRow(
            label = "${stringResource(R.string.ms_traffic_broker_frames)} (${stringResource(R.string.ms_traffic_tx)} / ${stringResource(R.string.ms_traffic_rx)})",
            value = "${TrafficByteFormatter.format(brokerTx)} / ${TrafficByteFormatter.format(brokerRx)}",
        )
        HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
        TrafficKeyValueRow(
            label = "${stringResource(R.string.ms_traffic_assets)} (${stringResource(R.string.ms_traffic_tx)} / ${stringResource(R.string.ms_traffic_rx)})",
            value = "${TrafficByteFormatter.format(rolling.assetBytesOut)} / ${TrafficByteFormatter.format(rolling.assetBytesIn)}",
        )
        HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
        TrafficKeyValueRow(
            label = stringResource(DesignR.string.messages),
            value = (rolling.msgsIn + rolling.msgsOut).toString(),
        )
    } else if (fallbackPhoneStats != null) {
        TrafficKeyValueRow(
            label = stringResource(R.string.ms_traffic_tx),
            value = TrafficByteFormatter.format(fallbackPhoneStats.bytesOut),
        )
        HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
        TrafficKeyValueRow(
            label = stringResource(R.string.ms_traffic_rx),
            value = TrafficByteFormatter.format(fallbackPhoneStats.bytesIn),
        )
        HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
        TrafficKeyValueRow(
            label = stringResource(DesignR.string.messages),
            value = fallbackPhoneStats.totalMsgs.toString(),
        )
    }
}

@Composable
private fun TrafficReminderStepRow(
    selected: TrafficReminderStep,
    onSelect: (TrafficReminderStep) -> Unit,
) {
    val colors = AskHumanTheme.colors
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clickable { expanded = true }
            .semantics { testTag = "traffic-reminder-step" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(DesignR.string.data_use_reminders),
            color = colors.foreground,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Box {
            Text(
                text = reminderStepLabel(selected),
                color = colors.accent,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                for (step in TrafficReminderStep.entries) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = reminderStepLabel(step),
                                color = if (step == selected) colors.accent else colors.foreground,
                                fontWeight = if (step == selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            expanded = false
                            onSelect(step)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrafficThresholdProgress(
    usedBytes: Long,
    step: TrafficReminderStep,
    due: TrafficReminder?,
) {
    val colors = AskHumanTheme.colors
    val unitBytes = (step.gigabytes.toLong() * TrafficReminder.GIGABYTE).coerceAtLeast(1L)
    val cycleBytes = usedBytes.coerceAtLeast(0L) % unitBytes
    val fraction = if (due?.reached == true) 1f else (cycleBytes.toFloat() / unitBytes.toFloat()).coerceIn(0f, 1f)
    val barColor = when {
        due?.reached == true -> colors.danger
        due != null -> colors.warning
        else -> colors.accent
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = barColor,
            trackColor = colors.tertiaryFill,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.ms_traffic_threshold_status),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2,
            )
            if (due != null) {
                AHChip(
                    text = if (due.reached) {
                        stringResource(R.string.ms_traffic_over_threshold, due.gigabytes)
                    } else {
                        stringResource(R.string.ms_traffic_near_threshold, due.gigabytes)
                    },
                    tint = barColor,
                )
            }
        }
    }
}

@Composable
private fun DeviceTrafficRecordRow(
    record: TrafficRecord,
    macs: List<MacState>,
    syncedAtMs: Long?,
    showTxRxBreakdown: Boolean = false,
) {
    val colors = AskHumanTheme.colors
    val matchedMac = remember(record.macId, macs) { macs.firstOrNull { it.id == record.macId } }
    val displayName = when {
        record.kind == "phone" -> record.macName ?: stringResource(DesignR.string.mobile_device)
        matchedMac != null -> matchedMac.name
        !record.macName.isNullOrBlank() -> record.macName!!
        else -> record.macId.take(8)
    }
    val total = com.naituw.humaninloop.store.BrokerTraffic.saturatingAdd(record.bytesIn, record.bytesOut)
    val updatedText = remember(record.updatedAt) { formatShortDateTime(record.updatedAt) }
    val syncedText = remember(syncedAtMs) { syncedAtMs?.let(::formatShortDateTime) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (record.kind == "phone") {
                    Icons.Rounded.PhoneAndroid
                } else {
                    DeviceIconRegistry.iconFor(matchedMac?.effectiveIcon ?: com.naituw.humaninloop.protocol.DeviceIcon.IMAC)
                },
                contentDescription = null,
                tint = colors.secondaryForeground,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = displayName,
                color = colors.foreground,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = TrafficByteFormatter.format(total),
                color = colors.heading,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        if (showTxRxBreakdown) {
            Text(
                text = "${stringResource(R.string.ms_traffic_tx)} ${TrafficByteFormatter.format(record.bytesOut)} · " +
                    "${stringResource(R.string.ms_traffic_rx)} ${TrafficByteFormatter.format(record.bytesIn)} · " +
                    "${record.msgsIn + record.msgsOut} ${stringResource(DesignR.string.messages)}",
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2,
            )
        }
        Text(
            text = stringResource(DesignR.string.updated_arg, updatedText),
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.caption2,
        )
        if (syncedText != null) {
            Text(
                text = stringResource(DesignR.string.synced_arg, syncedText),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.caption2,
            )
        }
    }
}

@Composable
private fun TrafficRefreshButton(
    refreshing: Boolean,
    onClick: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(AskHumanRadii.markPill))
            .clickable(enabled = !refreshing, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .semantics { testTag = "traffic-refresh" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (refreshing) {
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 1.8.dp,
                color = colors.accent,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = stringResource(R.string.ms_traffic_refresh),
                tint = colors.accent,
                modifier = Modifier.size(14.dp),
            )
        }
        Text(
            text = stringResource(DesignR.string.refresh),
            color = colors.accent,
            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun ExpandableHeaderRow(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.foreground,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TrafficKeyValueRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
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
            color = if (emphasize) colors.heading else colors.secondaryForeground,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (emphasize) FontWeight.SemiBold else FontWeight.Normal,
            ),
        )
    }
}

@Composable
internal fun reminderStepLabel(step: TrafficReminderStep): String =
    if (step == TrafficReminderStep.OFF) {
        stringResource(DesignR.string.off)
    } else {
        stringResource(DesignR.string.every_arg_gb, step.gigabytes)
    }

private fun hasCompleteMonthlyHistory(month: String?, records: List<TrafficRecord>): Boolean {
    if (month == null) return false
    val start = TrafficRecord.monthStart(month) ?: return false
    if (records.none { it.kind == "phone" }) return false
    return records.all { !it.uncertain && it.recordedFrom != null && it.recordedFrom!! <= start }
}

private fun formatShortDateTime(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))
