package com.naituw.humaninloop.feature.todos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DesktopMac
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.design.RelativeTimeText
import com.naituw.humaninloop.engine.TodoFailure
import com.naituw.humaninloop.engine.TodoNotice
import com.naituw.humaninloop.engine.TodoSection
import com.naituw.humaninloop.engine.TodoSource
import com.naituw.humaninloop.engine.TodoSourceChoice
import com.naituw.humaninloop.engine.TodoSyncLine

/**
 * Localized strings, icons, and small shared chips for `:feature-todos`, mirroring
 * `ios/AskHuman/Design/TodoTexts.swift` using `com.naituw.humaninloop.design.R.string.*`.
 */

@Composable
fun todoNoticeMessage(notice: TodoNotice): String = when (notice) {
    TodoNotice.ChangedElsewhere ->
        stringResource(R.string.that_todo_was_already_handled_elsewhere_the_list_is_ea95bc)
    is TodoNotice.Refused -> when (notice.reason) {
        "empty" -> stringResource(R.string.there_is_nothing_to_add)
        "tooLong" -> stringResource(R.string.that_todo_is_too_long)
        "unknownProject", "notFound" -> stringResource(R.string.this_project_is_no_longer_there)
        else -> stringResource(R.string.the_computer_refused_it_arg, notice.reason)
    }
    TodoNotice.NotSaved -> stringResource(R.string.the_computer_could_not_save_that)
    TodoNotice.Offline -> stringResource(R.string.the_computer_is_offline_try_again_when_it_is_back)
    TodoNotice.Unconfirmed ->
        stringResource(R.string.the_computer_did_not_confirm_that_the_list_shows_156b12)
}

fun todoSyncLineIcon(line: TodoSyncLine): ImageVector = when (line) {
    is TodoSyncLine.Synced -> Icons.Rounded.CloudDone
    TodoSyncLine.Syncing, TodoSyncLine.NotYet -> Icons.Rounded.CloudSync
    is TodoSyncLine.Waiting -> Icons.Rounded.CloudOff
    else -> Icons.Rounded.WarningAmber
}

@Composable
fun TodoSyncLineLabel(
    line: TodoSyncLine,
    color: Color,
    style: TextStyle = AskHumanTextStyles.subheadline,
) {
    when (line) {
        TodoSyncLine.NotYet ->
            Text(text = stringResource(R.string.waiting_for_the_first_sync), color = color, style = style)
        is TodoSyncLine.Synced -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(text = stringResource(R.string.synced), color = color, style = style)
                RelativeTimeText(epochMillis = line.atMs, color = color, style = style)
            }
        }
        TodoSyncLine.Syncing ->
            Text(text = stringResource(R.string.syncing), color = color, style = style)
        is TodoSyncLine.Waiting ->
            Text(
                text = stringResource(R.string.offline_arg_waiting_to_upload, line.unsynced),
                color = color,
                style = style,
            )
        TodoSyncLine.NotSignedIn ->
            Text(text = stringResource(R.string.not_signed_in_to_icloud), color = color, style = style)
        TodoSyncLine.AccountChanged ->
            Text(text = stringResource(R.string.apple_id_changed), color = color, style = style)
        TodoSyncLine.ZoneMissing ->
            Text(text = stringResource(R.string.icloud_data_was_cleared), color = color, style = style)
        TodoSyncLine.Quota ->
            Text(text = stringResource(R.string.icloud_storage_is_full), color = color, style = style)
        TodoSyncLine.HelperNotRunning ->
            Text(text = stringResource(R.string.sync_helper_is_not_running), color = color, style = style)
        TodoSyncLine.HelperIncompatible ->
            Text(text = stringResource(R.string.sync_helper_cannot_use_icloud), color = color, style = style)
        TodoSyncLine.HelperUnsupported ->
            Text(text = stringResource(R.string.sync_helper_not_installed), color = color, style = style)
    }
}

@Composable
fun todoSourceTitle(choice: TodoSourceChoice): String = when (choice.source) {
    TodoSource.ICloud -> stringResource(R.string.icloud)
    is TodoSource.Mac -> choice.title.orEmpty()
}

@Composable
fun todoSourceSubtitle(choice: TodoSourceChoice): String? = when (choice.source) {
    TodoSource.ICloud -> when (choice.availability) {
        TodoSourceChoice.Availability.NO_SYNC -> stringResource(R.string.no_mac_has_icloud_sync_on)
        else -> {
            if (choice.members.isEmpty()) {
                stringResource(R.string.all_your_synced_todos)
            } else {
                choice.members.map { member ->
                    if (member.online) member.name else stringResource(R.string.arg_offline, member.name)
                }.joinToString(" · ")
            }
        }
    }
    is TodoSource.Mac -> when (choice.availability) {
        TodoSourceChoice.Availability.OFFLINE -> stringResource(R.string.offline)
        TodoSourceChoice.Availability.NEEDS_UPDATE -> stringResource(R.string.needs_an_update)
        TodoSourceChoice.Availability.AVAILABLE -> if (choice.syncs) {
            stringResource(R.string.online_icloud_sync_on)
        } else {
            stringResource(R.string.online)
        }
        TodoSourceChoice.Availability.NO_SYNC -> null
    }
}

fun todoSourceIcon(source: TodoSource): ImageVector = when (source) {
    TodoSource.ICloud -> Icons.Rounded.Cloud
    is TodoSource.Mac -> Icons.Rounded.DesktopMac
}

@Composable
fun todoSectionTitle(section: TodoSection, macName: String?): String = when (section.kind) {
    TodoSection.Kind.WITH_TODOS -> stringResource(R.string.todo_projects)
    TodoSection.Kind.SYNCED -> stringResource(R.string.synced_with_icloud)
    TodoSection.Kind.RECENT -> stringResource(R.string.recent_projects)
    TodoSection.Kind.EMPTY -> stringResource(R.string.no_todos_yet)
    TodoSection.Kind.LOCAL_ONLY -> stringResource(
        R.string.only_on_arg,
        macName ?: stringResource(R.string.this_computer),
    )
}

@Composable
fun todoActivityColor(activity: TodoActivity): Color {
    val colors = AskHumanTheme.colors
    return when (activity) {
        TodoActivity.WAITING -> colors.attentionOrange
        TodoActivity.WORKING -> colors.success
        TodoActivity.IDLE -> colors.systemGray
    }
}

@Composable
fun todoActivityLabel(activity: TodoActivity): String = when (activity) {
    TodoActivity.WAITING -> stringResource(R.string.an_agent_is_waiting_for_you_here)
    TodoActivity.WORKING -> stringResource(R.string.an_agent_is_working_here)
    TodoActivity.IDLE -> stringResource(R.string.an_agent_is_idle_here)
}

data class TodoFailureDisplay(
    val title: String,
    val detail: String,
    val icon: ImageVector,
    val canRetry: Boolean,
)

@Composable
fun todoFailureDisplay(failure: TodoFailure, macName: String?): TodoFailureDisplay {
    val who = macName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.your_computer)
    return when (failure) {
        TodoFailure.NoMacs -> TodoFailureDisplay(
            title = stringResource(R.string.no_computer_paired),
            detail = stringResource(R.string.add_a_computer_to_see_its_todos_here),
            icon = Icons.Rounded.DesktopMac,
            canRetry = false,
        )
        TodoFailure.Offline -> TodoFailureDisplay(
            title = stringResource(R.string.computer_not_reachable),
            detail = stringResource(R.string.arg_is_not_reachable_its_todos_show_up_here_when_it_df69de, who),
            icon = Icons.Rounded.CloudOff,
            canRetry = false,
        )
        TodoFailure.TimedOut -> TodoFailureDisplay(
            title = stringResource(R.string.the_computer_did_not_answer),
            detail = stringResource(R.string.pull_down_to_try_again),
            icon = Icons.Rounded.HourglassEmpty,
            canRetry = true,
        )
        TodoFailure.NeedsUpdate -> TodoFailureDisplay(
            title = stringResource(R.string.this_computer_needs_an_update),
            detail = stringResource(R.string.update_askhuman_on_arg_to_manage_its_todos_from_c80f3a, who),
            icon = Icons.Rounded.SystemUpdateAlt,
            canRetry = false,
        )
        is TodoFailure.NoSyncMac -> TodoFailureDisplay(
            title = if (failure.anyOnline) {
                stringResource(R.string.icloud_sync_is_off)
            } else {
                stringResource(R.string.your_computers_are_not_reachable)
            },
            detail = if (failure.anyOnline) {
                stringResource(R.string.none_of_your_online_macs_sync_their_todos_through_9652fc)
            } else {
                stringResource(R.string.icloud_todos_are_served_by_a_mac_that_has_sync_on_a67e4c)
            },
            icon = Icons.Rounded.CloudOff,
            canRetry = false,
        )
        is TodoFailure.Other -> TodoFailureDisplay(
            title = stringResource(R.string.could_not_load_todos),
            detail = failure.message,
            icon = Icons.Rounded.ErrorOutline,
            canRetry = true,
        )
    }
}

/**
 * Compact Agent claim chip rendered on in-progress todo rows, showing the Agent brand tile when
 * known and spelling out the full Agent name for screen readers.
 */
@Composable
fun TodoClaimChip(
    claimedBy: String,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val label = TodoAgentNames.label(claimedBy)
    val badgeKind = TodoAgentNames.badgeKind(claimedBy)
    val spokenLabel = stringResource(R.string.in_progress_arg, label)
    if (badgeKind != null) {
        AHChip(
            text = stringResource(R.string.in_progress),
            agentKind = badgeKind,
            tint = colors.accent,
            modifier = modifier.clearAndSetSemantics { contentDescription = spokenLabel },
        )
    } else {
        AHChip(
            text = spokenLabel,
            tint = colors.accent,
            modifier = modifier.semantics { contentDescription = spokenLabel },
        )
    }
}
