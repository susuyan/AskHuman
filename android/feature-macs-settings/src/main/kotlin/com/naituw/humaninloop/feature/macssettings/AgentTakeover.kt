package com.naituw.humaninloop.feature.macssettings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AgentBadge
import com.naituw.humaninloop.design.AgentBrandStyles
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.engine.AwayMuteResult
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.InboxItem
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.MacState
import com.naituw.humaninloop.design.R as DesignR

internal data class MuteControl(
    val agent: String?,
    val muted: Boolean,
    val pendingCount: Int,
    val firstRequestId: String?,
)

internal fun muteControls(mac: MacState, engine: EngineState): List<MuteControl> {
    if (!mac.caps.agentMute) return emptyList()
    val blockers = engine.muteBlockers(mac.id)
    val byAgent = blockers.groupBy { it.summary.agent.kind }
    fun row(agent: String?, muted: Boolean, requests: List<InboxItem>) =
        MuteControl(agent, muted, requests.size, requests.firstOrNull()?.requestId)

    return buildList {
        add(row(null, mac.isHostMuted, blockers))
        for (agent in (mac.configuredAgents + mac.mutedAgents).distinct()) {
            add(row(agent, agent in mac.mutedAgents, byAgent[agent].orEmpty()))
        }
    }
}

@Composable
internal fun AgentTakeoverCard(
    mac: MacState,
    controls: List<MuteControl>,
    pending: MuteControl?,
    onOpenInbox: (String?) -> Unit,
    onToggle: (MuteControl, Boolean) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val online = mac.link == MacLink.ONLINE
    val enabled = online && pending == null
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeader(
            title = stringResource(R.string.ms_agent_takeover),
            icon = Icons.Rounded.NotificationsOff,
            tint = if (mac.hasAnyMute) colors.warningInk else colors.secondaryForeground,
        )
        AHCard {
            if (!mac.caps.agentMute) {
                Text(stringResource(R.string.ms_mute_unsupported), color = colors.secondaryForeground, style = AskHumanTextStyles.footnote)
                return@AHCard
            }
            for (control in controls) {
                val agent = control.agent
                if (agent != null) AHInsetDivider(startIndent = 0.dp)
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                        .toggleable(value = control.muted, enabled = enabled, role = Role.Switch) { onToggle(control, it) }
                        .semantics { testTag = if (agent == null) "mac-mute-all" else "mac-mute-$agent" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (agent != null) AgentBadge(kind = agent, size = 24.dp)
                    Text(
                        text = if (agent == null) stringResource(R.string.ms_mute_host)
                        else stringResource(R.string.ms_mute_agent, AgentBrandStyles.label(agent)),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.heading,
                    )
                    if (pending != null && pending.agent == agent) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Switch(checked = control.muted, enabled = enabled, onCheckedChange = null)
                    }
                }
                if (online && !control.muted && control.pendingCount > 0) {
                    Text(
                        text = pluralStringResource(R.plurals.ms_mute_pending, control.pendingCount, control.pendingCount),
                        color = colors.accent,
                        style = AskHumanTextStyles.footnote,
                        modifier = Modifier.fillMaxWidth()
                            .clickable(role = Role.Button) { onOpenInbox(control.firstRequestId) }
                            .padding(bottom = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MuteResultDialog(result: AwayMuteResult, onOpenInbox: (String?) -> Unit, onDismiss: () -> Unit) {
    val reason = when (result) {
        AwayMuteResult.Ok -> return
        AwayMuteResult.InvalidAgent -> stringResource(R.string.ms_mute_invalid_agent)
        AwayMuteResult.Restoring -> stringResource(R.string.ms_mute_restoring)
        is AwayMuteResult.BlockedByPending -> {
            val count = result.count
            val message = if (count == null) stringResource(R.string.ms_mute_blocked)
            else pluralStringResource(R.plurals.ms_mute_pending, count, count)
            val agents = result.agents.joinToString { AgentBrandStyles.label(it) }
            if (agents.isEmpty()) message else "$message\n\n$agents"
        }
    }
    val showInbox = result != AwayMuteResult.InvalidAgent
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ms_mute_failed)) },
        text = { Text(reason) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                if (showInbox) onOpenInbox((result as? AwayMuteResult.BlockedByPending)?.firstRequestId)
            }) {
                Text(stringResource(if (showInbox) R.string.ms_go_to_inbox else DesignR.string.ok))
            }
        },
        dismissButton = {
            if (showInbox) TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.cancel)) }
        },
        containerColor = AskHumanTheme.colors.surface,
    )
}
