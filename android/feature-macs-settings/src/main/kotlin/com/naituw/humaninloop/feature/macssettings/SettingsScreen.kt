package com.naituw.humaninloop.feature.macssettings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.runtime.LaunchedEffect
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
import com.naituw.humaninloop.design.AskHumanRadii
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.DestructiveConfirmDialog
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.SectionHeader
import com.naituw.humaninloop.design.StatusDot
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.Wire
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import com.naituw.humaninloop.design.R as DesignR

/**
 * Full-screen Settings destination exporting all Android & iOS parity settings sections:
 * Appearance (Theme & Language), General (Auto-advance), Background & Notifications,
 * Quick Replies, Device Identity, About, Privacy & Diagnostics, Demo Mode, Developer Mode,
 * and Forget All Macs & Data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    engine: EngineState,
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
) {
    val colors = AskHumanTheme.colors

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .semantics { testTag = "settings-screen" },
        containerColor = colors.groupedBackground,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.ms_settings),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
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
        ReadableWidthContainer(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val hasActiveAway = engine.awayOverview.isGlobal || engine.awayOverview.sessionAway > 0
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = AskHumanSpacing.pageMargin,
                    top = 12.dp,
                    end = AskHumanSpacing.pageMargin,
                    bottom = if (hasActiveAway) 112.dp else 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "settings-sections") {
                    SettingsSections(
                        engine = engine,
                        backend = backend,
                        settings = settings,
                        callbacks = callbacks,
                        diagnostics = diagnostics,
                    )
                }
            }
        }
    }
}

/**
 * Reusable vertical stack of all Settings sections, embedded inside both [SettingsScreen] and
 * [MacsScreen] (matching iOS `MacsScreen` combined Macs + Settings layout).
 */
@Composable
fun SettingsSections(
    engine: EngineState,
    backend: RemoteBackend,
    settings: MacsSettingsState,
    callbacks: MacsSettingsCallbacks,
    modifier: Modifier = Modifier,
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var deviceNameDraft by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }
    var editingQuickReplyIndex by remember { mutableStateOf<Int?>(null) }
    var showQuickReplyDialog by remember { mutableStateOf(false) }
    var quickReplyDraft by remember { mutableStateOf("") }
    var quickReplyError by remember { mutableStateOf<QuickReplyValidationError?>(null) }
    var confirmForgetAll by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback != null) {
            delay(1_800L)
            copiedFeedback = null
        }
    }

    val saveDeviceName: () -> Unit = {
        val cleaned = deviceNameDraft.trim().ifEmpty { settings.deviceName }
        deviceNameDraft = cleaned
        if (cleaned != settings.deviceName) {
            callbacks.onDeviceNameChanged(cleaned)
            scope.launch { runCatching { backend.setDeviceName(cleaned) } }
        }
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
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Appearance (Theme + Language)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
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

        // 2. Background & Notifications
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionHeader(
                title = stringResource(R.string.ms_background_notifications),
                icon = Icons.Rounded.Notifications,
            )
            AHCard {
                // Background Keepalive Service (`remoteMessaging` Foreground Service)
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
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                Spacer(modifier = Modifier.height(10.dp))

                // Notification Permission Status & Channel Settings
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

        // 3. General (Auto-advance)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

        // 4. Quick Replies (view / add / edit / delete / reorder, max 10, max 200 chars)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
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
                            onEdit = {
                                editingQuickReplyIndex = index
                                quickReplyDraft = reply
                                quickReplyError = null
                                showQuickReplyDialog = true
                            },
                            onDelete = {
                                callbacks.onQuickRepliesChanged(
                                    QuickReplyValidator.remove(settings.quickReplies, index),
                                )
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        editingQuickReplyIndex = null
                        quickReplyDraft = ""
                        quickReplyError = null
                        showQuickReplyDialog = true
                    },
                    enabled = settings.quickReplies.size < Wire.QUICK_REPLIES_MAX,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                        .semantics { testTag = "quick-reply-add" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = stringResource(R.string.ms_quick_reply_add))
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

        // 5. Device Identity (Display name, Device icon, Copyable Phone ID)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)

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
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                    val copiedMsg = stringResource(R.string.ms_phone_id_copied)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                            .clickable {
                                copyTextToClipboard(context, "Phone ID", settings.phoneId)
                                copiedFeedback = copiedMsg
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

        // 6. Developer & Demo Mode
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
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

        // 7. About, Privacy & Diagnostics
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                    HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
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
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                SettingsLinkRow(
                    title = stringResource(DesignR.string.privacy_policy),
                    onClick = { callbacks.onOpenLink(AskHumanLinks.privacyPolicyUrl(usesChinese)) },
                    testTag = "privacy-policy",
                )

                // Beta setup guide link
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
                SettingsLinkRow(
                    title = stringResource(DesignR.string.beta_setup_guide),
                    onClick = { callbacks.onOpenLink(AskHumanLinks.betaSetupGuideUrl(usesChinese)) },
                    testTag = "beta-setup-guide",
                )

                // Copy Diagnostics
                HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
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
                                activeRoute = "settings",
                            )
                            val report = diagnostics.report(
                                extraSections = listOf("App state" to summary),
                            )
                            diagnostics.note("settings", "diagnostics copied (${report.length} characters)")
                            copyTextToClipboard(context, "AskHuman Diagnostics", report)
                            callbacks.onCopyDiagnostics(report)
                            copiedFeedback = diagCopiedLabel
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
                        text = copiedFeedback!!,
                        tint = colors.successInk,
                    )
                }
            }

            // Forget All Macs & Data
            if (engine.macs.isNotEmpty() || engine.brokerHost != null) {
                AHCard {
                    OutlinedButton(
                        onClick = { confirmForgetAll = true },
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

    // Add / Edit Quick Reply Dialog
    if (showQuickReplyDialog) {
        val charCount = QuickReplyValidator.characterCount(quickReplyDraft)
        AlertDialog(
            onDismissRequest = { showQuickReplyDialog = false },
            title = {
                Text(
                    text = if (editingQuickReplyIndex == null) {
                        stringResource(R.string.ms_quick_reply_add)
                    } else {
                        stringResource(R.string.ms_quick_reply_edit)
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quickReplyDraft,
                        onValueChange = { next ->
                            quickReplyDraft = next
                            quickReplyError = null
                        },
                        placeholder = { Text(stringResource(R.string.ms_quick_reply_placeholder)) },
                        minLines = 2,
                        maxLines = 4,
                        isError = quickReplyError != null || charCount > Wire.QUICK_REPLY_MAX_CHARS,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "quick-reply-input" },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val errorText = when (val err = quickReplyError) {
                            QuickReplyValidationError.Empty -> stringResource(R.string.ms_quick_reply_error_empty)
                            is QuickReplyValidationError.TooLong ->
                                stringResource(R.string.ms_quick_reply_error_too_long, err.max, err.count)
                            is QuickReplyValidationError.LimitReached ->
                                stringResource(R.string.ms_quick_reply_error_limit, err.max)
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
                        val idx = editingQuickReplyIndex
                        when (val result = QuickReplyValidator.validate(quickReplyDraft, settings.quickReplies, idx)) {
                            is QuickReplyValidationResult.Valid -> {
                                val nextList = if (idx == null) {
                                    settings.quickReplies + result.cleaned
                                } else {
                                    settings.quickReplies.toMutableList().apply { set(idx, result.cleaned) }
                                }
                                callbacks.onQuickRepliesChanged(nextList)
                                showQuickReplyDialog = false
                            }
                            is QuickReplyValidationResult.Invalid -> {
                                quickReplyError = result.error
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
                TextButton(onClick = { showQuickReplyDialog = false }) {
                    Text(
                        text = stringResource(DesignR.string.cancel),
                        color = colors.secondaryForeground,
                    )
                }
            },
            containerColor = colors.surface,
        )
    }

    // Forget All Pairings destructive confirmation dialog
    DestructiveConfirmDialog(
        visible = confirmForgetAll,
        title = stringResource(DesignR.string.forget_all_pairings_f5152a),
        message = stringResource(DesignR.string.this_removes_every_mac_and_the_broker_account_from_e4c87c),
        confirmLabel = stringResource(DesignR.string.forget_all_pairings),
        onConfirm = {
            confirmForgetAll = false
            scope.launch {
                runCatching { backend.forgetAll() }
                callbacks.onForgotAll()
            }
        },
        onDismiss = { confirmForgetAll = false },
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
    val containerShape = RoundedCornerShape(AskHumanRadii.option)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(colors.secondaryBackground, containerShape)
            .border(0.5.dp, colors.hairline, containerShape)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for ((option, label) in options) {
            val isSelected = option == selected
            val pillShape = RoundedCornerShape(AskHumanRadii.option - 2.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(pillShape)
                    .background(if (isSelected) colors.surface else Color.Transparent, pillShape)
                    .then(
                        if (isSelected) {
                            Modifier.border(0.75.dp, colors.accent.copy(alpha = 0.45f), pillShape)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .semantics { testTag = "$testTagPrefix-${option.toString().lowercase(Locale.ROOT)}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) colors.accent else colors.foreground,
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
