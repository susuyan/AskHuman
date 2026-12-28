package com.naituw.humaninloop.feature.macssettings

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Quickreply
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.naituw.humaninloop.android.update.AppUpdateErrorKind
import com.naituw.humaninloop.android.update.AppUpdatePolicy
import com.naituw.humaninloop.android.update.AppUpdateState
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.protocol.Wire
import java.util.Locale
import com.naituw.humaninloop.design.R as DesignR

/**
 * Modular settings sections rendered directly on the unified [MacsScreen] tab (matching iOS
 * `MacsScreen.swift`, which places Paired Macs, app settings, traffic, and About in one single
 * tab with no duplicate Settings push route).
 */

@Composable
internal fun BackgroundNotificationsSettingsSection(
    engine: EngineState,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(R.string.ms_background_notifications),
            icon = Icons.Rounded.Notifications,
        )
        AHCard {
            // Background keepalive foreground service (`remoteMessaging`).
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(settings.backgroundServiceEnabled, role = Role.Switch, onValueChange = callbacks.onToggleBackgroundService)
                    .semantics { testTag = "background-service-toggle" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ms_background_service_title),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                        text = stringResource(R.string.ms_background_service_desc),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = settings.backgroundServiceEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                )
            }

            KeepaliveDetails(
                settings = settings,
                paired = engine.macs.isNotEmpty(),
                onRetry = { callbacks.onToggleBackgroundService(true) },
            )
            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(
                        settings.unifiedPushEnabled,
                        enabled = settings.unifiedPushAvailable || settings.unifiedPushEnabled,
                        role = Role.Switch,
                        onValueChange = callbacks.onToggleUnifiedPush,
                    )
                    .semantics { testTag = "unified-push-toggle" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ms_unified_push_title),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                        text = stringResource(
                            if (settings.unifiedPushAvailable) R.string.ms_unified_push_desc
                            else R.string.ms_unified_push_missing,
                        ),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = settings.unifiedPushEnabled,
                    onCheckedChange = null,
                    enabled = settings.unifiedPushAvailable || settings.unifiedPushEnabled,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(10.dp))

            NotificationPermissionBlock(
                permission = settings.notificationPermission,
                requestsEnabled = settings.requestsEnabled,
                importance = settings.alertImportance,
                onOpenChannel = callbacks.onOpenAlertChannel,
                onRequestPermission = callbacks.onRequestNotificationPermission,
                onOpenSettings = callbacks.onOpenNotificationSettings,
            )
        }
    }
}

@Composable
private fun KeepaliveDetails(settings: MacsSettingsState, paired: Boolean, onRetry: () -> Unit) {
    val colors = AskHumanTheme.colors
    val state = settings.keepaliveState
    val delivery = resolveAndroidDeliveryMode(state == KeepaliveState.ACTIVE, settings.backgroundServiceEnabled)
    val canRetry = paired && !settings.demoModeEnabled && delivery == AndroidDeliveryMode.BACKGROUND_PAUSED &&
        state != KeepaliveState.STARTING
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(delivery.labelRes),
            color = when {
                canRetry -> colors.warningInk
                paired && state == KeepaliveState.ACTIVE -> colors.successInk
                else -> colors.secondaryForeground
            },
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (canRetry) {
            TextButton(onClick = onRetry) { Text(stringResource(DesignR.string.try_again)) }
        }
    }
    if (delivery == AndroidDeliveryMode.BACKGROUND_PAUSED && !settings.demoModeEnabled) {
        val reason = when {
            !paired -> R.string.ms_keepalive_status_pair_mac
            state == KeepaliveState.STARTING -> R.string.ms_keepalive_starting
            state == KeepaliveState.RESTRICTED -> R.string.ms_keepalive_restricted
            state == KeepaliveState.NOT_PERMITTED -> R.string.ms_keepalive_not_permitted
            else -> null
        }
        if (reason != null) Text(stringResource(reason), color = colors.secondaryForeground, style = AskHumanTextStyles.footnote)
    }
    val context = LocalContext.current
    var exempt by remember(context) { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(context) {
        exempt = context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName)
        onPauseOrDispose {}
    }
    Text(
        text = stringResource(
            when (exempt) {
                true -> R.string.ms_keepalive_battery_exempt
                false -> R.string.ms_battery_optimized
                null -> R.string.ms_battery_unknown
            },
        ),
        color = colors.secondaryForeground,
        style = AskHumanTextStyles.footnote,
    )
    Text(
        stringResource(R.string.ms_battery_oem_hint),
        color = colors.secondaryForeground,
        style = AskHumanTextStyles.footnote,
    )
    TextButton(
        modifier = Modifier.semantics { testTag = "keepalive-battery-settings" },
        onClick = {
            val packageUri = Uri.fromParts("package", context.packageName, null)
            val launched = if (exempt == false) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri),
                    )
                    true
                }.getOrDefault(false)
            } else {
                false
            }
            if (!launched) {
                try {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))
                }
            }
        },
    ) {
        Text(stringResource(R.string.ms_keepalive_battery_settings))
    }
}

@Composable
internal fun AppearanceSettingsSection(
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(R.string.ms_appearance),
            icon = Icons.Rounded.Palette,
        )
        AHCard {
            Text(
                text = stringResource(R.string.ms_theme),
                color = colors.foreground,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            Spacer(modifier = Modifier.height(8.dp))
            SegmentedPillRow(
                options = listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.ms_theme_system),
                    ThemeMode.LIGHT to stringResource(R.string.ms_theme_light),
                    ThemeMode.DARK to stringResource(R.string.ms_theme_dark),
                ),
                selected = settings.themeMode,
                onSelect = callbacks.onThemeChanged,
                testTagPrefix = "theme",
            )

            Spacer(modifier = Modifier.height(14.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.ms_language),
                color = colors.foreground,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            Spacer(modifier = Modifier.height(8.dp))
            SegmentedPillRow(
                options = listOf(
                    AppLanguageOption.SYSTEM to stringResource(R.string.ms_language_system),
                    AppLanguageOption.ENGLISH to stringResource(R.string.ms_language_en),
                    AppLanguageOption.SIMPLIFIED_CHINESE to stringResource(R.string.ms_language_zh_cn),
                ),
                selected = settings.language,
                onSelect = { if (it != settings.language) callbacks.onLanguageChanged(it) },
                testTagPrefix = "language",
            )
        }
    }
}

@Composable
internal fun GeneralSettingsSection(
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(DesignR.string.general),
            icon = Icons.Rounded.Tune,
        )
        AHCard {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(settings.autoAdvance, role = Role.Switch, onValueChange = callbacks.onAutoAdvanceChanged)
                    .semantics { testTag = "auto-advance-toggle" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.open_the_next_request_automatically),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                        text = stringResource(DesignR.string.opens_it_after_you_send_an_answer_and_a_few_seconds_dce018),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = settings.autoAdvance,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun QuickRepliesSettingsSection(
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    onAddQuickReply: () -> Unit,
    onDeleteQuickReply: (Int) -> Unit,
    onEditQuickReply: (index: Int, currentText: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(DesignR.string.quick_replies),
            icon = Icons.Rounded.Quickreply,
            trailing = {
                AHChip(
                    text = stringResource(
                        R.string.ms_quick_replies_count,
                        settings.quickReplies.size,
                        Wire.QUICK_REPLIES_MAX,
                    ),
                    tint = if (settings.quickReplies.size >= Wire.QUICK_REPLIES_MAX) {
                        colors.warningInk
                    } else {
                        colors.secondaryForeground
                    },
                )
            },
        )
        AHCard {
            if (settings.quickReplies.isEmpty()) {
                Text(
                    text = stringResource(R.string.ms_quick_replies_empty),
                    color = colors.secondaryForeground,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                settings.quickReplies.forEachIndexed { index, reply ->
                    if (index > 0) {
                        AHInsetDivider(startIndent = 0.dp)
                    }
                    QuickReplyItemRow(
                        text = reply,
                        canMoveUp = index > 0,
                        canMoveDown = index < settings.quickReplies.lastIndex,
                        onMoveUp = {
                            callbacks.onQuickRepliesChanged(
                                QuickReplyValidator.move(settings.quickReplies, index, index - 1),
                            )
                        },
                        onMoveDown = {
                            callbacks.onQuickRepliesChanged(
                                QuickReplyValidator.move(settings.quickReplies, index, index + 1),
                            )
                        },
                        onEdit = { onEditQuickReply(index, reply) },
                        onDelete = { onDeleteQuickReply(index) },
                    )
                }
            }

            if (settings.quickReplies.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                AHInsetDivider(startIndent = 0.dp)
            }
            val canAddQuickReply = settings.quickReplies.size < Wire.QUICK_REPLIES_MAX
            val addColor = if (canAddQuickReply) colors.accent else colors.marker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                    .clickable(enabled = canAddQuickReply, role = Role.Button, onClick = onAddQuickReply)
                    .padding(vertical = 8.dp)
                    .semantics { testTag = "quick-reply-add" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(addColor.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = addColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.ms_quick_reply_add),
                    color = addColor,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
        Text(
            text = stringResource(
                R.string.ms_quick_replies_desc,
                Wire.QUICK_REPLIES_MAX,
                Wire.QUICK_REPLY_MAX_CHARS,
            ),
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
internal fun DeviceIdentitySettingsSection(
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    onCopiedFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    var deviceNameDraft by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    val name = deviceNameDraft.trim()
    val limit = MacsSettingsState.DEVICE_NAME_LIMIT
    val dirty = name.length in 1..limit && name != settings.deviceName
    val saveDeviceName: () -> Unit = {
        if (dirty) callbacks.onDeviceNameChanged(name)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(R.string.ms_device_identity),
            icon = Icons.Rounded.PhoneAndroid,
        )
        AHCard {
            Text(
                text = stringResource(DesignR.string.this_devices_name),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = deviceNameDraft,
                    onValueChange = { deviceNameDraft = it },
                    placeholder = { Text(stringResource(DesignR.string.name)) },
                    singleLine = true,
                    isError = name.length > limit,
                    supportingText = { Text(stringResource(R.string.ms_character_count, name.length, limit)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveDeviceName() }),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "device-name-field" },
                )
                TextButton(
                    onClick = saveDeviceName,
                    enabled = dirty,
                    modifier = Modifier.semantics { testTag = "device-name-save" },
                ) {
                    Text(
                        text = stringResource(DesignR.string.save),
                        color = if (dirty) colors.accent else colors.secondaryForeground,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)

            DeviceIconMenuRow(
                title = stringResource(DesignR.string.this_devices_icon),
                selectedOverride = settings.deviceIconOverride,
                defaultIcon = settings.detectedDeviceIcon,
                defaultBadge = stringResource(DesignR.string.detected),
                fallback = settings.detectedDeviceIcon,
                onSelect = callbacks.onDeviceIconChanged,
                modifier = Modifier.semantics { testTag = "this-device-icon-picker" },
            )

            if (settings.phoneId.isNotBlank()) {
                AHInsetDivider(startIndent = 0.dp)
                val copiedMsg = stringResource(R.string.ms_phone_id_copied)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                        .clickable {
                            copyTextToClipboard(context, context.getString(R.string.ms_phone_id), settings.phoneId)
                            onCopiedFeedback(copiedMsg)
                        }
                        .padding(vertical = 8.dp)
                        .semantics { testTag = "phone-id-row" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ms_phone_id),
                            color = colors.foreground,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = settings.phoneId,
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.code,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(DesignR.string.copy),
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Text(
            text = stringResource(DesignR.string.computers_you_pair_with_from_now_on_will_show_this_7da071),
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
internal fun DeveloperSettingsSection(
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(DesignR.string.developer),
            icon = Icons.Rounded.Build,
        )
        AHCard {
            // Demo / Mock Mode toggle
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(settings.demoModeEnabled, role = Role.Switch, onValueChange = callbacks.onToggleDemoMode)
                    .semantics { testTag = "demo-mode-toggle" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Science,
                    contentDescription = null,
                    tint = if (settings.demoModeEnabled) colors.annotationPurple else colors.secondaryForeground,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ms_demo_mode),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                        text = stringResource(R.string.ms_demo_mode_desc),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = settings.demoModeEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.annotationPurple,
                        checkedThumbColor = Color.White,
                    ),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // Developer Mode toggle (floating DeveloperOverlayHost)
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(settings.developerModeEnabled, role = Role.Switch, onValueChange = callbacks.onDeveloperModeChanged)
                    .semantics { testTag = "developer-mode-toggle" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.developer_mode),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                    Text(
                        text = stringResource(DesignR.string.puts_a_button_above_every_screen_press_and_hold_it_66ffab),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = settings.developerModeEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun AboutSettingsSection(
    engine: EngineState,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    diagnostics: AppDiagnostics,
    onRequestForgetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val report = {
        diagnostics.appReport(engine, settings.appVersion, settings.demoModeEnabled, settings.backgroundServiceEnabled, "macs")
    }
    val usesChinese = remember(settings.language) {
        when (settings.language) {
            AppLanguageOption.SIMPLIFIED_CHINESE -> true
            AppLanguageOption.ENGLISH -> false
            AppLanguageOption.SYSTEM -> Locale.getDefault().language.equals("zh", ignoreCase = true)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SectionHeader(
            title = stringResource(DesignR.string.about),
            icon = Icons.Rounded.Info,
        )
        // E2E Encryption Privacy Overview card
        AHCard(tint = colors.accent) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.ms_privacy_e2e_title),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.ms_privacy_e2e_desc),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
            }
        }

        AHCard {
            // Version
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(DesignR.string.version),
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = settings.appVersion,
                    color = colors.secondaryForeground,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            // In-app APK updates
            AHInsetDivider(startIndent = 0.dp)
            AppUpdateAboutBlock(
                state = settings.appUpdateState,
                autoCheckUpdates = settings.autoCheckUpdates,
                callbacks = callbacks,
            )

            // Broker host
            engine.brokerHost?.let { host ->
                AHInsetDivider(startIndent = 0.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(DesignR.string.broker),
                        color = colors.foreground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = host,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.code,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Privacy Policy link
            AHInsetDivider(startIndent = 0.dp)
            SettingsLinkRow(
                title = stringResource(R.string.ms_android_privacy),
                onClick = { callbacks.onOpenLink(AskHumanLinks.privacyPolicyUrl(usesChinese)) },
                testTag = "privacy-policy",
            )

            // Android setup guide
            AHInsetDivider(startIndent = 0.dp)
            SettingsLinkRow(
                title = stringResource(R.string.ms_android_setup),
                onClick = { callbacks.onOpenLink(AskHumanLinks.setupGuideUrl(usesChinese)) },
                testTag = "beta-setup-guide",
            )

            // Copy Diagnostics
            AHInsetDivider(startIndent = 0.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { callbacks.onCopyDiagnostics(report()) }
                    .padding(vertical = 10.dp)
                    .semantics { testTag = "copy-diagnostics" },
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(DesignR.string.copy_diagnostics),
                        color = colors.accent,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.ms_diagnostics_desc),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }

            AHInsetDivider(startIndent = 0.dp)
            SettingsLinkRow(
                title = stringResource(R.string.ms_share_diagnostics),
                onClick = { callbacks.onShareDiagnostics(report()) },
                testTag = "share-diagnostics",
            )
        }

        // Forget All Macs & Data
        if (engine.macs.isNotEmpty() || engine.brokerHost != null) {
            AHCard {
                OutlinedButton(
                    onClick = onRequestForgetAll,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.danger),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                        .semantics { testTag = "forget-all-pairings" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteForever,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = stringResource(R.string.ms_forget_all_title),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppUpdateAboutBlock(
    state: AppUpdateState,
    autoCheckUpdates: Boolean,
    callbacks: MacsSettingsCallbacks,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .semantics { testTag = "app-update-block" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (state) {
            AppUpdateState.Idle -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ms_app_updates),
                        color = colors.foreground,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = callbacks.onCheckForUpdates,
                        modifier = Modifier.semantics { testTag = "check-for-updates" },
                    ) {
                        Text(
                            text = stringResource(R.string.ms_check_for_updates),
                            color = colors.accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            is AppUpdateState.Checking -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent,
                    )
                    Text(
                        text = stringResource(R.string.ms_checking_for_updates),
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            is AppUpdateState.UpToDate -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.ms_up_to_date),
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = callbacks.onCheckForUpdates,
                        modifier = Modifier.semantics { testTag = "check-for-updates" },
                    ) {
                        Text(
                            text = stringResource(R.string.ms_check_again),
                            color = colors.accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            is AppUpdateState.Available -> {
                val manifest = state.manifest
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.ms_update_available_title, manifest.versionName),
                        color = colors.heading,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                    )
                    manifest.sizeBytes?.takeIf { it > 0L }?.let { bytes ->
                        Text(
                            text = TrafficByteFormatter.format(bytes),
                            color = colors.secondaryForeground,
                            style = AskHumanTextStyles.caption2,
                        )
                    }
                }
                if (manifest.notes.isNotBlank()) {
                    Text(
                        text = manifest.notes,
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = callbacks.onDownloadUpdate,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { testTag = "download-update" },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(text = stringResource(R.string.ms_update_download_install))
                    }
                    TextButton(
                        onClick = { callbacks.onSkipUpdateVersion(manifest.versionCode) },
                        modifier = Modifier.semantics { testTag = "skip-update" },
                    ) {
                        Text(
                            text = stringResource(R.string.ms_update_skip),
                            color = colors.secondaryForeground,
                        )
                    }
                }
            }

            is AppUpdateState.Downloading -> {
                val fraction = state.progressFraction
                val totalBytes = state.totalBytes
                val label = if (totalBytes != null && totalBytes > 0L && fraction != null) {
                    stringResource(
                        R.string.ms_update_downloading_progress,
                        TrafficByteFormatter.format(state.downloadedBytes),
                        TrafficByteFormatter.format(totalBytes),
                        (fraction * 100f).toInt().coerceIn(0, 100),
                    )
                } else {
                    stringResource(R.string.ms_update_downloading)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = label,
                        color = colors.foreground,
                        style = AskHumanTextStyles.footnote,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = callbacks.onCancelUpdateDownload,
                        modifier = Modifier.semantics { testTag = "cancel-update-download" },
                    ) {
                        Text(
                            text = stringResource(DesignR.string.cancel),
                            color = colors.secondaryForeground,
                        )
                    }
                }
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent,
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent,
                    )
                }
            }

            is AppUpdateState.Verifying -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.accent,
                    )
                    Text(
                        text = stringResource(R.string.ms_update_verifying),
                        color = colors.secondaryForeground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            is AppUpdateState.ReadyToInstall -> {
                Text(
                    text = stringResource(R.string.ms_update_ready_install, state.manifest.versionName),
                    color = colors.heading,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Button(
                    onClick = callbacks.onInstallUpdate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { testTag = "install-update" },
                ) {
                    Text(text = stringResource(R.string.ms_update_install_now, state.manifest.versionName))
                }
            }

            is AppUpdateState.PermissionRequired -> {
                Text(
                    text = stringResource(R.string.ms_update_permission_needed),
                    color = colors.foreground,
                    style = AskHumanTextStyles.footnote,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = callbacks.onOpenUnknownSourcesSettings,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { testTag = "open-unknown-sources" },
                    ) {
                        Text(text = stringResource(R.string.ms_update_open_settings))
                    }
                    OutlinedButton(
                        onClick = callbacks.onInstallUpdate,
                        modifier = Modifier.semantics { testTag = "retry-install-update" },
                    ) {
                        Text(text = stringResource(R.string.ms_update_retry))
                    }
                }
            }

            is AppUpdateState.Failed -> {
                val errorText = when (state.kind) {
                    AppUpdateErrorKind.NETWORK -> stringResource(R.string.ms_update_error_network)
                    AppUpdateErrorKind.INVALID_MANIFEST -> stringResource(R.string.ms_update_error_manifest)
                    AppUpdateErrorKind.INCOMPATIBLE_SDK -> stringResource(
                        R.string.ms_update_error_sdk,
                        state.requiredMinSdk ?: 26,
                    )
                    AppUpdateErrorKind.DOWNLOAD_FAILED -> stringResource(R.string.ms_update_error_download)
                    AppUpdateErrorKind.CHECKSUM_MISMATCH -> stringResource(R.string.ms_update_error_checksum)
                    AppUpdateErrorKind.SIGNATURE_MISMATCH -> stringResource(R.string.ms_update_error_signature)
                    AppUpdateErrorKind.PACKAGE_MISMATCH -> stringResource(R.string.ms_update_error_package)
                    AppUpdateErrorKind.INSTALL_LAUNCH_FAILED -> stringResource(R.string.ms_update_error_install)
                }
                Text(
                    text = errorText,
                    color = colors.danger,
                    style = AskHumanTextStyles.footnote,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (state.manifest != null &&
                                (state.kind == AppUpdateErrorKind.DOWNLOAD_FAILED ||
                                    state.kind == AppUpdateErrorKind.INSTALL_LAUNCH_FAILED)
                            ) {
                                callbacks.onDownloadUpdate()
                            } else {
                                callbacks.onCheckForUpdates()
                            }
                        },
                        modifier = Modifier.semantics { testTag = "retry-update" },
                    ) {
                        Text(text = stringResource(R.string.ms_update_retry))
                    }
                    TextButton(
                        onClick = { callbacks.onOpenLink(AppUpdatePolicy.DEFAULT_RELEASES_PAGE_URL) },
                        modifier = Modifier.semantics { testTag = "open-releases-page" },
                    ) {
                        Text(
                            text = stringResource(R.string.ms_update_view_release),
                            color = colors.accent,
                        )
                    }
                }
            }
        }

        // Auto-check preference toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = autoCheckUpdates,
                    role = Role.Switch,
                    onValueChange = callbacks.onAutoCheckUpdatesChanged,
                )
                .padding(top = 4.dp)
                .semantics { testTag = "auto-check-updates-toggle" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.ms_update_auto_check),
                    color = colors.foreground,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.ms_update_auto_check_desc),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            }
            Switch(
                checked = autoCheckUpdates,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.accent,
                    checkedThumbColor = Color.White,
                ),
            )
        }
    }
}

@Composable
internal fun QuickReplyEditorDialog(
    editingIndex: Int?,
    draft: String,
    error: QuickReplyValidationError?,
    existingReplies: List<String>,
    onDraftChanged: (String) -> Unit,
    onErrorChanged: (QuickReplyValidationError?) -> Unit,
    onSaved: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val charCount = QuickReplyValidator.characterCount(draft)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (editingIndex == null) {
                    stringResource(R.string.ms_quick_reply_add)
                } else {
                    stringResource(R.string.ms_quick_reply_edit)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { next ->
                        onDraftChanged(next)
                        onErrorChanged(null)
                    },
                    placeholder = { Text(stringResource(R.string.ms_quick_reply_placeholder)) },
                    minLines = 2,
                    maxLines = 4,
                    isError = error != null || charCount > Wire.QUICK_REPLY_MAX_CHARS,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { testTag = "quick-reply-input" },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val errorText = when (error) {
                        QuickReplyValidationError.Empty -> stringResource(R.string.ms_quick_reply_error_empty)
                        is QuickReplyValidationError.TooLong ->
                            stringResource(R.string.ms_quick_reply_error_too_long, error.max, error.count)
                        is QuickReplyValidationError.LimitReached ->
                            stringResource(R.string.ms_quick_reply_error_limit, error.max)
                        QuickReplyValidationError.Duplicate ->
                            stringResource(R.string.ms_quick_reply_error_duplicate)
                        null -> null
                    }
                    Text(
                        text = errorText.orEmpty(),
                        color = colors.danger,
                        style = AskHumanTextStyles.caption2,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "$charCount / ${Wire.QUICK_REPLY_MAX_CHARS}",
                        color = if (charCount > Wire.QUICK_REPLY_MAX_CHARS) {
                            colors.danger
                        } else {
                            colors.secondaryForeground
                        },
                        style = AskHumanTextStyles.caption2,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (val result = QuickReplyValidator.validate(draft, existingReplies, editingIndex)) {
                        is QuickReplyValidationResult.Valid -> {
                            val nextList = if (editingIndex == null) {
                                existingReplies + result.cleaned
                            } else {
                                existingReplies.toMutableList().apply { set(editingIndex, result.cleaned) }
                            }
                            onSaved(nextList)
                        }
                        is QuickReplyValidationResult.Invalid -> {
                            onErrorChanged(result.error)
                        }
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
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(DesignR.string.cancel),
                    color = colors.secondaryForeground,
                )
            }
        },
        containerColor = colors.surface,
    )
}

@Composable
private fun NotificationPermissionBlock(
    permission: NotificationPermissionState,
    requestsEnabled: Boolean,
    importance: Int?,
    onOpenChannel: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    when (permission) {
        NotificationPermissionState.GRANTED -> {
            Row(
                modifier = Modifier.fillMaxWidth().semantics { testTag = "push-status" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusDot(color = colors.success)
                Text(stringResource(R.string.ms_notifications_granted), color = colors.successInk)
            }
        }
        NotificationPermissionState.NOT_DETERMINED, NotificationPermissionState.RETRY -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(DesignR.string.turn_on_notifications_so_a_new_question_reaches_you_7faf82),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget),
                ) {
                    Text(text = stringResource(DesignR.string.turn_on_notifications))
                }
                if (permission == NotificationPermissionState.RETRY) {
                    OutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(DesignR.string.open_settings))
                    }
                }
            }
        }
        NotificationPermissionState.DENIED -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        tint = colors.warning,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(DesignR.string.notifications_are_off_for_askhuman),
                        color = colors.warningInk,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    )
                }
                Text(
                    text = stringResource(DesignR.string.without_them_you_only_see_new_questions_while_the_f7066b),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget),
                ) {
                    Text(text = stringResource(DesignR.string.open_settings))
                }
            }
        }
    }
    val channelLabel = when {
        !requestsEnabled || importance == NotificationManager.IMPORTANCE_NONE -> R.string.ms_channel_blocked
        importance == NotificationManager.IMPORTANCE_MIN -> R.string.ms_channel_min
        importance == NotificationManager.IMPORTANCE_LOW -> R.string.ms_channel_low
        importance == NotificationManager.IMPORTANCE_DEFAULT -> R.string.ms_channel_default
        importance == NotificationManager.IMPORTANCE_HIGH || importance == NotificationManager.IMPORTANCE_MAX ->
            R.string.ms_channel_high
        else -> R.string.ms_channel_unknown
    }
    SettingsLinkRow(
        title = stringResource(channelLabel),
        onClick = onOpenChannel,
        testTag = "open-notification-channels",
    )
}

@Composable
private fun QuickReplyItemRow(
    text: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = text,
            color = colors.foreground,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onEdit,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = stringResource(DesignR.string.edit),
                tint = colors.accent,
                modifier = Modifier.size(16.dp),
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = stringResource(DesignR.string.delete),
                tint = colors.dangerInk,
                modifier = Modifier.size(18.dp),
            )
        }
        if (canMoveUp || canMoveDown) {
            var expanded by remember(text) { mutableStateOf(false) }
            Box {
                IconButton(onClick = { expanded = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(DesignR.string.more))
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    if (canMoveUp) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ms_move_up)) },
                            onClick = {
                                expanded = false
                                onMoveUp()
                            },
                        )
                    }
                    if (canMoveDown) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ms_move_down)) },
                            onClick = {
                                expanded = false
                                onMoveDown()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> SegmentedPillRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    testTagPrefix: String,
) {
    val colors = AskHumanTheme.colors
    val containerShape = RoundedCornerShape(14.dp)
    val containerFill = if (colors.isDark) colors.secondaryBackground else colors.tertiaryFill
    val selectedFill = if (colors.isDark) Color(0xFF3A3A3C) else colors.surface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup()
            .clip(containerShape)
            .background(containerFill, containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for ((option, label) in options) {
            val isSelected = option == selected
            val pillShape = RoundedCornerShape(11.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(pillShape)
                    .background(if (isSelected) selectedFill else Color.Transparent, pillShape)
                    .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .semantics { testTag = "$testTagPrefix-${option.toString().lowercase(Locale.ROOT)}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) colors.heading else colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote.copy(
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SettingsLinkRow(
    title: String,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp)
            .semantics { this.testTag = testTag },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.accent,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(16.dp),
        )
    }
}

internal fun copyTextToClipboard(context: Context, label: String, text: String) {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}
