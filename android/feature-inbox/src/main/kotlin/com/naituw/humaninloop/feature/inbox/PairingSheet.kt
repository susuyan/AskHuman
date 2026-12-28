package com.naituw.humaninloop.feature.inbox

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.naituw.humaninloop.android.ClipboardHelper
import com.naituw.humaninloop.android.QrCodeDecoder
import com.naituw.humaninloop.android.QrScannerView
import com.naituw.humaninloop.android.hasRearCamera
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.R as DesignR
import com.naituw.humaninloop.design.ReadableWidthContainer
import com.naituw.humaninloop.design.dismissKeyboardOnUserDrag
import com.naituw.humaninloop.design.imeAwareNavigationBarsPadding
import com.naituw.humaninloop.engine.PairingFailure
import com.naituw.humaninloop.engine.PairingStage
import com.naituw.humaninloop.engine.PairingState
import com.naituw.humaninloop.engine.RemoteBackend
import com.naituw.humaninloop.protocol.PairCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PairingInputMode {
    SCAN_QR,
    PASTE_CODE,
}

/**
 * Non-dismissible modal pairing sheet supporting:
 * 1. Live CameraX + ZXing QR scanner (`ahpair1.` auto-detection, pinch-to-zoom, torch, gallery image picker)
 *    plus a manual `"Paste pairing code"` input mode.
 * 2. 6-digit `44sp` monospaced bold SAS verification screen with Mac/host summary, expiry countdown,
 *    Mac-side approval, and a Cancel action.
 * 3. Exhaustive handling of all 8 [PairingFailure] states with localized recovery copy and Retry.
 * 4. Post-pair Android 13+ (`POST_NOTIFICATIONS`) permission prompt card explaining E2E local alerts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingSheet(
    pairing: PairingState?,
    brokerHost: String?,
    backend: RemoteBackend,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMacs: (() -> Unit)? = null,
    onNotificationResult: () -> Unit = {},
    onOpenInbox: (() -> Unit)? = null,
    onNotificationPermissionChanged: (() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val input = remember { PairingInput(context.hasRearCamera()) }
    var operationError by remember { mutableStateOf<String?>(null) }
    fun perform(operation: suspend () -> Unit) {
        operationError = null
        scope.launch {
            try {
                operation()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                operationError = error.message ?: context.getString(R.string.inbox_pairing_unknown_error)
            }
        }
    }
    val active = isPairingActive(pairing?.stage)
    val isDone = pairing?.stage is PairingStage.Done
    val isTerminal = isDone || pairing?.stage is PairingStage.Failed

    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            target != SheetValue.Hidden || !active
        },
    )

    fun close(after: (() -> Unit)? = null) {
        perform {
            if (isTerminal) backend.finishPairing() else if (pairing != null) backend.cancelPairing()
            onDismiss()
            after?.invoke()
        }
    }
    val handleClose: () -> Unit = { close() }

    ModalBottomSheet(
        onDismissRequest = {
            if (!active) handleClose()
        },
        sheetState = sheetState,
        sheetGesturesEnabled = !active,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !active),
        containerColor = colors.groupedBackground,
        contentWindowInsets = { WindowInsets(0) },
        modifier = modifier.semantics { testTag = "pairing-sheet" },
    ) {
        ReadableWidthContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .imeAwareNavigationBarsPadding()
                    .dismissKeyboardOnUserDrag(),
            ) {
                // Sheet header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isDone) {
                        IconButton(
                            onClick = handleClose,
                            modifier = Modifier.semantics { testTag = "pairing-close" },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(DesignR.string.cancel),
                                tint = colors.foreground,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                    Text(
                        text = stringResource(DesignR.string.add_a_computer),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    if (isDone) {
                        TextButton(
                            onClick = handleClose,
                            modifier = Modifier.semantics { testTag = "pairing-close" },
                        ) {
                            Text(
                                text = stringResource(DesignR.string.done),
                                color = colors.accent,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(48.dp))
                    }
                }

                operationError?.let { Text(it, color = colors.dangerInk) }
                if (pairing == null) {
                    PairingInputContent(input) { code ->
                        val normalized = normalizePairingInput(code)
                        if (PairCode.decode(normalized) == null) {
                            input.feedback = context.getString(DesignR.string.that_is_not_a_valid_pairing_code_copy_it_again_from_954c2d)
                        } else {
                            perform { backend.startPairing(normalized) }
                        }
                    }
                } else {
                    PairingProgressContent(
                        pairing = pairing,
                        brokerHost = brokerHost,
                        onCancel = handleClose,
                        onRetry = { perform { backend.finishPairing() } },
                        onDone = handleClose,
                        onNotificationResult = {
                            onNotificationResult()
                            onNotificationPermissionChanged?.invoke()
                        },
                        onOpenInbox = onOpenInbox?.let { open -> { close(open) } },
                        onOpenMacs = onOpenMacs?.let { open -> { close(open) } },
                    )
                }
            }
        }
    }
}

private class PairingInput(val hasCamera: Boolean) {
    val mode = mutableStateOf(if (hasCamera) PairingInputMode.SCAN_QR else PairingInputMode.PASTE_CODE)
    val code = mutableStateOf("")
    var feedback by mutableStateOf<String?>(null)
}

@Composable
private fun PairingInputContent(
    input: PairingInput,
    onSubmitCode: (String) -> Unit,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasCamera = input.hasCamera
    var mode by input.mode
    var code by input.code
    var decodingImage by remember { mutableStateOf(false) }

    val invalidCode = stringResource(DesignR.string.that_is_not_a_valid_pairing_code_copy_it_again_from_954c2d)
    val wrongQrMsg = stringResource(R.string.inbox_pairing_wrong_qr)
    val imageNoQrMsg = stringResource(R.string.inbox_pairing_image_no_qr)
    val imageUnreadableMsg = stringResource(R.string.inbox_pairing_image_unreadable)
    val clipboardEmptyMsg = stringResource(R.string.inbox_pairing_clipboard_empty)

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        decodingImage = true
        input.feedback = null
        scope.launch {
            val decoded = withContext(Dispatchers.Default) {
                decodeQrFromUri(context = context, uri = uri)
            }
            decodingImage = false
            when (decoded) {
                is QrImageDecodeResult.Decoded -> {
                    val normalized = normalizePairingInput(decoded.text)
                    if (isValidPairingCode(normalized)) {
                        onSubmitCode(normalized)
                    } else {
                        input.feedback = wrongQrMsg
                    }
                }
                QrImageDecodeResult.NoQrFound -> input.feedback = imageNoQrMsg
                QrImageDecodeResult.Unreadable -> input.feedback = imageUnreadableMsg
            }
        }
    }

    val launchGalleryPicker: () -> Unit = {
        imagePicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AskHumanSpacing.pageMargin, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(DesignR.string.scan_the_code_from_your_computer),
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(DesignR.string.on_the_computer_open_askhuman_settings_remote_873afd),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.subheadline,
            )
        }

        if (!hasCamera) {
            Text(stringResource(R.string.inbox_pairing_no_camera), style = AskHumanTextStyles.footnote)
        }
        if (hasCamera) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = mode == PairingInputMode.SCAN_QR,
                    onClick = {
                        input.feedback = null
                        mode = PairingInputMode.SCAN_QR
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier.semantics { testTag = "pairing-tab-scan" },
                ) {
                    Text(stringResource(R.string.inbox_pairing_tab_scan))
                }
                SegmentedButton(
                    selected = mode == PairingInputMode.PASTE_CODE,
                    onClick = {
                        input.feedback = null
                        mode = PairingInputMode.PASTE_CODE
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier.semantics { testTag = "pairing-tab-paste" },
                ) {
                    Text(stringResource(R.string.inbox_pairing_tab_paste))
                }
            }
        }

        if (mode == PairingInputMode.SCAN_QR && hasCamera) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black),
            ) {
                QrScannerView(
                    onCodeScanned = { raw ->
                        input.feedback = null
                        onSubmitCode(raw)
                    },
                    acceptPredicate = { raw -> QrCodeDecoder.isPairingPayload(raw) },
                    onNonMatchingCode = {
                        input.feedback = wrongQrMsg
                    },
                    onPickImageRequested = launchGalleryPicker,
                    onCameraUnavailable = {
                        mode = PairingInputMode.PASTE_CODE
                        input.feedback = context.getString(R.string.inbox_pairing_no_camera)
                    },
                    guidanceText = stringResource(R.string.inbox_pairing_camera_guidance),
                    permissionTitle = stringResource(R.string.inbox_pairing_camera_title),
                    permissionBody = stringResource(R.string.inbox_pairing_camera_body),
                    grantButtonLabel = stringResource(R.string.inbox_pairing_camera_allow),
                    settingsButtonLabel = stringResource(DesignR.string.open_settings),
                )
                if (decodingImage) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = Color.White)
                    }
                }
            }
        } else {
            AHCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(
                            if (hasCamera) {
                                DesignR.string.or_paste_the_pairing_code
                            } else {
                                DesignR.string.paste_the_pairing_code
                            },
                        ),
                        color = colors.heading,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = {
                            code = it
                            input.feedback = null
                        },
                        placeholder = {
                            Text(
                                text = stringResource(DesignR.string.ahpair1),
                                style = AskHumanTextStyles.code,
                                color = colors.secondaryForeground,
                            )
                        },
                        textStyle = AskHumanTextStyles.code.copy(color = colors.foreground),
                        minLines = 2,
                        maxLines = 5,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { testTag = "pairing-code" },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val pasted = ClipboardHelper.readPlainText(context)
                                if (pasted.isNullOrBlank()) {
                                    input.feedback = clipboardEmptyMsg
                                } else {
                                    code = normalizePairingInput(pasted)
                                    input.feedback = null
                                }
                            },
                            modifier = Modifier.semantics { testTag = "pairing-paste" },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(stringResource(R.string.inbox_pairing_paste))
                        }

                        OutlinedButton(
                            onClick = launchGalleryPicker,
                            enabled = !decodingImage,
                            modifier = Modifier.semantics { testTag = "pairing-pick-image" },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PhotoLibrary,
                                contentDescription = stringResource(R.string.inbox_pairing_choose_image),
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Spacer(modifier = Modifier.weight(1f))

                        val trimmed = normalizePairingInput(code)
                        Button(
                            onClick = {
                                if (isValidPairingCode(trimmed)) onSubmitCode(trimmed)
                                else input.feedback = invalidCode
                            },
                            enabled = trimmed.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = Color.White,
                            ),
                            modifier = Modifier.semantics { testTag = "pair-button" },
                        ) {
                            Text(stringResource(DesignR.string.pair))
                        }
                    }
                }
            }
        }

        if (input.feedback != null) {
            Text(
                text = input.feedback!!,
                color = colors.dangerInk,
                style = AskHumanTextStyles.footnote,
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .semantics { testTag = "pairing-input-feedback" },
            )
        }

        Text(
            text = stringResource(DesignR.string.the_code_works_once_and_expires_after_five_minutes_30989b),
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun PairingProgressContent(
    pairing: PairingState,
    brokerHost: String?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    onNotificationResult: () -> Unit,
    onOpenInbox: (() -> Unit)?,
    onOpenMacs: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        when (val stage = pairing.stage) {
            PairingStage.Connecting,
            PairingStage.WaitingForMac,
            PairingStage.MacConfirming,
            PairingStage.Finishing,
            -> PairingActiveStage(
                pairing = pairing,
                brokerHost = brokerHost,
                onCancel = onCancel,
            )
            is PairingStage.Done -> PairingDoneStage(
                macName = pairing.macName,
                onDone = onDone,
                onNotificationResult = onNotificationResult,
                onOpenInbox = onOpenInbox,
            )
            is PairingStage.Failed -> PairingFailedStage(
                failure = stage.failure,
                onRetry = onRetry,
                onOpenMacs = onOpenMacs,
            )
        }
    }
}

@Composable
private fun PairingActiveStage(
    pairing: PairingState,
    brokerHost: String?,
    onCancel: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val sas = pairing.sas?.takeIf { showsPairingSas(pairing.stage) }
    var nowMs by remember(pairing.expiresAtMs) { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(pairing.expiresAtMs, sas) {
        if (sas == null || pairing.expiresAtMs <= 0L) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            if (nowMs >= pairing.expiresAtMs) break
            delay(1_000L)
        }
    }

    Icon(
        imageVector = Icons.Rounded.Devices,
        contentDescription = null,
        tint = colors.accent,
        modifier = Modifier
            .padding(top = 8.dp)
            .size(56.dp),
    )

    if (!sas.isNullOrBlank()) {
        AHCard {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(DesignR.string.check_this_number),
                    color = colors.heading,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = formatSasCode(sas),
                    color = colors.heading,
                    style = AskHumanTextStyles.sasCode,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { testTag = "pairing-sas" },
                )
                Text(
                    text = stringResource(DesignR.string.your_computer_shows_the_same_number_click_allow_on_73b08a),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                    textAlign = TextAlign.Center,
                )

                if (pairing.macName.isNotBlank() || !brokerHost.isNullOrBlank()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (pairing.macName.isNotBlank()) {
                            Text(
                                text = pairing.macName,
                                color = colors.foreground,
                                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                        if (!brokerHost.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.inbox_pairing_broker_label, brokerHost),
                                color = colors.secondaryForeground,
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }

                if (pairing.expiresAtMs > 0L) {
                    val remaining = (pairing.expiresAtMs - nowMs).coerceAtLeast(0L)
                    Text(
                        text = stringResource(R.string.inbox_pairing_expires_in, formatCountdown(remaining)),
                        color = if (remaining < 30_000L) colors.warningInk else colors.secondaryForeground,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.semantics { testTag = "pairing-sas-cancel" },
                ) {
                    Text(stringResource(DesignR.string.cancel))
                }
            }
        }
    } else {
        Text(
            text = stringResource(
                if (pairing.stage == PairingStage.Finishing) {
                    R.string.inbox_pairing_sync
                } else if (pairing.stage == PairingStage.Connecting) {
                    DesignR.string.connecting
                } else {
                    DesignR.string.asking_your_computer
                },
            ),
            color = colors.heading,
            style = MaterialTheme.typography.titleMedium,
        )
    }

    val statusText = when (pairing.stage) {
        PairingStage.Connecting -> stringResource(DesignR.string.connecting)
        PairingStage.WaitingForMac -> stringResource(DesignR.string.waiting_for_your_computer)
        PairingStage.MacConfirming -> stringResource(DesignR.string.waiting_for_you_to_allow_it_on_the_computer)
        PairingStage.Finishing -> stringResource(DesignR.string.finishing)
        is PairingStage.Done, is PairingStage.Failed -> ""
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = colors.accent,
        )
        Text(
            text = statusText,
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.subheadline,
        )
    }

    if (sas.isNullOrBlank() && pairing.macName.isNotBlank()) {
        Text(
            text = pairing.macName,
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
        )
    }
}

@Composable
private fun PairingDoneStage(
    macName: String,
    onDone: () -> Unit,
    onNotificationResult: () -> Unit,
    onOpenInbox: (() -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val needsRuntimeNotifPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    var notificationGranted by remember(context) {
        mutableStateOf(
            !needsRuntimeNotifPermission ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val activity = LocalActivity.current
    var notificationPromptDismissed by remember { mutableStateOf(false) }
    var openSettings by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (openSettings && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationGranted = true
            openSettings = false
            onNotificationResult()
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onNotificationResult()
        notificationGranted = granted
        openSettings = !granted && (activity == null ||
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS))
    }

    Icon(
        imageVector = Icons.Rounded.CheckCircle,
        contentDescription = null,
        tint = colors.success,
        modifier = Modifier
            .padding(top = 8.dp)
            .size(64.dp),
    )
    Text(
        text = stringResource(DesignR.string.paired_with_arg, macName),
        color = colors.heading,
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    Text(
        text = stringResource(DesignR.string.questions_and_confirmations_from_this_computer_now_05ec67),
        color = colors.secondaryForeground,
        style = AskHumanTextStyles.subheadline,
        textAlign = TextAlign.Center,
    )

    if (!notificationGranted && !notificationPromptDismissed) {
        AHCard(modifier = Modifier.semantics { testTag = "pairing-notification-card" }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(DesignR.string.get_notified),
                        color = colors.heading,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Text(
                    text = stringResource(DesignR.string.allow_notifications_so_a_new_question_reaches_you_54b289),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
                Button(
                    onClick = {
                        if (openSettings) {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            })
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { testTag = "pairing-enable-notifications" },
                ) {
                    Text(stringResource(if (openSettings) DesignR.string.open_settings else DesignR.string.turn_on_notifications))
                }
                TextButton(
                    onClick = {
                        notificationPromptDismissed = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { testTag = "pairing-notifications-not-now" },
                ) {
                    Text(
                        text = stringResource(R.string.inbox_pairing_later),
                        color = colors.secondaryForeground,
                    )
                }
            }
        }
    }
    if (onOpenInbox != null) {
        OutlinedButton(onClick = onOpenInbox, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.inbox_pairing_open_inbox))
        }
    }
    Button(
        onClick = onDone,
        modifier = Modifier.fillMaxWidth().height(48.dp).semantics { testTag = "pairing-done" },
    ) {
        Text(stringResource(DesignR.string.done))
    }
}

@Composable
private fun PairingFailedStage(
    failure: PairingFailure,
    onRetry: () -> Unit,
    onOpenMacs: (() -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val kind = classifyPairingFailure(failure)
    val message = when (kind) {
        PairingFailureKind.INVALID_CODE ->
            stringResource(DesignR.string.that_is_not_a_valid_pairing_code_copy_it_again_from_954c2d)
        PairingFailureKind.EXPIRED ->
            stringResource(DesignR.string.the_pairing_code_has_expired_create_a_new_one_on_a02c9b)
        PairingFailureKind.DIFFERENT_BROKER ->
            stringResource(R.string.inbox_pairing_broker_import)
        PairingFailureKind.BROKER_UNREACHABLE ->
            stringResource(DesignR.string.the_broker_could_not_be_reached_check_your_network_9f2b40)
        PairingFailureKind.AUTH_FAILED ->
            stringResource(DesignR.string.the_broker_refused_the_credentials_in_the_code)
        PairingFailureKind.REJECTED_CANCELLED ->
            stringResource(DesignR.string.the_pairing_was_cancelled_on_the_computer)
        PairingFailureKind.REJECTED_REFUSED ->
            stringResource(DesignR.string.the_computer_refused_the_pairing)
        PairingFailureKind.TIMEOUT ->
            stringResource(DesignR.string.the_computer_did_not_answer_in_time_make_sure_542166)
        PairingFailureKind.GENERIC_FAILED -> {
            val raw = (failure as? PairingFailure.Failed)?.message?.trim().orEmpty()
            raw.ifEmpty { stringResource(R.string.inbox_pairing_unknown_error) }
        }
    }

    Icon(
        imageVector = Icons.Rounded.Error,
        contentDescription = null,
        tint = colors.danger,
        modifier = Modifier
            .padding(top = 8.dp)
            .size(56.dp),
    )
    Text(
        text = stringResource(DesignR.string.pairing_did_not_work),
        color = colors.heading,
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    Text(
        text = message,
        color = colors.secondaryForeground,
        style = AskHumanTextStyles.subheadline,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { testTag = "pairing-error-message" },
    )

    if (kind == PairingFailureKind.DIFFERENT_BROKER && onOpenMacs != null) {
        OutlinedButton(
            onClick = onOpenMacs,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { testTag = "pairing-open-macs" },
        ) {
            Text(stringResource(R.string.inbox_pairing_open_macs))
        }
    }

    Button(
        onClick = onRetry,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = Color.White,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics { testTag = "pairing-retry" },
    ) {
        Text(stringResource(DesignR.string.try_again))
    }
}

private sealed interface QrImageDecodeResult {
    data class Decoded(val text: String) : QrImageDecodeResult
    data object NoQrFound : QrImageDecodeResult
    data object Unreadable : QrImageDecodeResult
}

private fun decodeQrFromUri(
    context: android.content.Context,
    uri: Uri,
): QrImageDecodeResult {
    val bytes = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull() ?: return QrImageDecodeResult.Unreadable
    if (bytes.isEmpty()) return QrImageDecodeResult.Unreadable

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return QrImageDecodeResult.Unreadable

    var sample = 1
    var longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / 2 >= 1600) {
        sample *= 2
        longest /= 2
    }
    val bitmap = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample },
    ) ?: return QrImageDecodeResult.Unreadable

    return try {
        val text = QrCodeDecoder.decodeBitmap(bitmap)
        if (text.isNullOrBlank()) QrImageDecodeResult.NoQrFound else QrImageDecodeResult.Decoded(text)
    } finally {
        bitmap.recycle()
    }
}
