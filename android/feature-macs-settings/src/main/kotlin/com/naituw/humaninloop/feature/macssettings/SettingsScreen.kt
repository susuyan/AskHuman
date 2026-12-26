package com.naituw.humaninloop.feature.macssettings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Quickreply
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AHInsetDivider
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.launch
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.ms_background_service_title),
                            color = colors.heading,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        )
                        AHChip(
                            text = if (engine.serviceActive) {
                                stringResource(R.string.ms_background_service_active)
                            } else {
                                stringResource(R.string.ms_background_service_paused)
                            },
                            tint = if (engine.serviceActive) colors.successInk else colors.secondaryForeground,
                        )
                    }
                    Text(
                        text = stringResource(R.string.ms_background_service_desc),
                        color = colors.secondaryForeground,
                        style = AskHumanTextStyles.footnote,
                    )
                }
                Switch(
                    checked = settings.backgroundServiceEnabled,
                    onCheckedChange = callbacks.onToggleBackgroundService,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                    modifier = Modifier.semantics { testTag = "background-service-toggle" },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(10.dp))

            NotificationPermissionBlock(
                permission = settings.notificationPermission,
                serviceActive = engine.serviceActive,
                backgroundServiceEnabled = settings.backgroundServiceEnabled,
                hasPairedMacs = engine.macs.isNotEmpty(),
                onRequestPermission = callbacks.onRequestNotificationPermission,
                onOpenSettings = callbacks.onOpenNotificationSettings,
            )
        }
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
                onSelect = callbacks.onLanguageChanged,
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
                modifier = Modifier.fillMaxWidth(),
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
                    onCheckedChange = callbacks.onAutoAdvanceChanged,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                    modifier = Modifier.semantics { testTag = "auto-advance-toggle" },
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
                        onDelete = {
                            callbacks.onQuickRepliesChanged(
                                QuickReplyValidator.remove(settings.quickReplies, index),
                            )
                        },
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
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    onCopiedFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deviceNameDraft by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }

    val saveDeviceName: () -> Unit = {
        val cleaned = deviceNameDraft.trim().ifEmpty { settings.deviceName }
        deviceNameDraft = cleaned
        if (cleaned != settings.deviceName) {
            callbacks.onDeviceNameChanged(cleaned)
            scope.launch { runCatching { backend.setDeviceName(cleaned) } }
        }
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
                text = stringResource(DesignR.string.this_phone_is_called),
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveDeviceName() }),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { testTag = "device-name-field" },
                )
                val dirty = deviceNameDraft.trim().isNotEmpty() && deviceNameDraft.trim() != settings.deviceName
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
                onSelect = { chosen ->
                    callbacks.onDeviceIconChanged(chosen)
                    val effectiveWire = (chosen ?: settings.detectedDeviceIcon).wireValue
                    scope.launch { runCatching { backend.setDeviceIcon(effectiveWire) } }
                },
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
                            copyTextToClipboard(context, "Phone ID", settings.phoneId)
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
            text = stringResource(DesignR.string.the_name_your_macs_show_for_this_phone_it_applies_1f9581),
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
                modifier = Modifier.fillMaxWidth(),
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
                    onCheckedChange = callbacks.onToggleDemoMode,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.annotationPurple,
                        checkedThumbColor = Color.White,
                    ),
                    modifier = Modifier.semantics { testTag = "demo-mode-toggle" },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            AHInsetDivider(startIndent = 0.dp)
            Spacer(modifier = Modifier.height(10.dp))

            // Developer Mode toggle (floating DeveloperOverlayHost)
            Row(
                modifier = Modifier.fillMaxWidth(),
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
                    onCheckedChange = callbacks.onDeveloperModeChanged,
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = colors.accent,
                        checkedThumbColor = Color.White,
                    ),
                    modifier = Modifier.semantics { testTag = "developer-mode-toggle" },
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
    copiedFeedback: String?,
    onCopiedFeedback: (String) -> Unit,
    onRequestForgetAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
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
                title = stringResource(DesignR.string.privacy_policy),
                onClick = { callbacks.onOpenLink(AskHumanLinks.privacyPolicyUrl(usesChinese)) },
                testTag = "privacy-policy",
            )

            // Beta setup guide link
            AHInsetDivider(startIndent = 0.dp)
            SettingsLinkRow(
                title = stringResource(DesignR.string.beta_setup_guide),
                onClick = { callbacks.onOpenLink(AskHumanLinks.betaSetupGuideUrl(usesChinese)) },
                testTag = "beta-setup-guide",
            )

            // Copy Diagnostics
            AHInsetDivider(startIndent = 0.dp)
            val diagCopiedLabel = stringResource(DesignR.string.diagnostics_copied)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val summary = AppDiagnostics.formatEngineSummary(
                            engine = engine,
                            appVersion = settings.appVersion,
                            demoMode = settings.demoModeEnabled,
                            backgroundServiceEnabled = settings.backgroundServiceEnabled,
                            activeRoute = "macs",
                        )
                        val report = diagnostics.report(
                            extraSections = listOf("App state" to summary),
                        )
                        diagnostics.note("macs", "diagnostics copied (${report.length} characters)")
                        copyTextToClipboard(context, "AskHuman Diagnostics", report)
                        callbacks.onCopyDiagnostics(report)
                        onCopiedFeedback(diagCopiedLabel)
                    }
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

            // Inline copied feedback pill
            if (copiedFeedback != null) {
                Spacer(modifier = Modifier.height(6.dp))
                AHChip(
                    text = copiedFeedback,
                    tint = colors.successInk,
                )
            }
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
    serviceActive: Boolean,
    backgroundServiceEnabled: Boolean,
    hasPairedMacs: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    when (permission) {
        NotificationPermissionState.GRANTED -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val (statusLabel, statusColor) = when (
                    resolveBackgroundKeepaliveStatus(
                        serviceActive = serviceActive,
                        backgroundServiceEnabled = backgroundServiceEnabled,
                        hasPairedMacs = hasPairedMacs,
                    )
                ) {
                    BackgroundKeepaliveStatus.ACTIVE ->
                        stringResource(R.string.ms_keepalive_status_active) to colors.success
                    BackgroundKeepaliveStatus.PAUSED ->
                        stringResource(R.string.ms_keepalive_status_paused) to colors.secondaryForeground
                    BackgroundKeepaliveStatus.PAIR_MAC_TO_ENABLE ->
                        stringResource(R.string.ms_keepalive_status_pair_mac) to colors.secondaryForeground
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { testTag = "push-status" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(DesignR.string.notifications),
                        color = colors.foreground,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusDot(color = statusColor)
                        Text(
                            text = statusLabel,
                            color = colors.secondaryForeground,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                        .semantics { testTag = "open-notification-channels" },
                ) {
                    Text(text = stringResource(R.string.ms_notification_channels))
                }
            }
        }
        NotificationPermissionState.NOT_DETERMINED -> {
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
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onEdit)
                .padding(vertical = 4.dp),
        )
        IconButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = stringResource(R.string.ms_move_up),
                tint = if (canMoveUp) colors.secondaryForeground else colors.hairline,
                modifier = Modifier.size(16.dp),
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = stringResource(R.string.ms_move_down),
                tint = if (canMoveDown) colors.secondaryForeground else colors.hairline,
                modifier = Modifier.size(16.dp),
            )
        }
        IconButton(
            onClick = onEdit,
            modifier = Modifier.size(34.dp),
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
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = stringResource(DesignR.string.delete),
                tint = colors.danger,
                modifier = Modifier.size(16.dp),
            )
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
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(pillShape)
                    .background(if (isSelected) selectedFill else Color.Transparent, pillShape)
                    .clickable(role = Role.RadioButton) { onSelect(option) }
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
            .clickable(onClick = onClick)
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
