package com.naituw.humaninloop.feature.macssettings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.naituw.humaninloop.design.AHCard
import com.naituw.humaninloop.design.AHChip
import com.naituw.humaninloop.design.AskHumanSpacing
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.LocalReduceMotion
import com.naituw.humaninloop.engine.ConnectionPhase
import com.naituw.humaninloop.engine.EngineState
import com.naituw.humaninloop.engine.MacLink
import com.naituw.humaninloop.engine.RemoteBackend
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import com.naituw.humaninloop.design.R as DesignR

private enum class DeveloperSheetMode {
    DIAGNOSTICS,
    QUICK_TODO,
}

/**
 * Root-level floating Developer Mode overlay exported for `:app`.
 *
 * Renders an edge-snapping draggable `44.dp` circular hammer button above all screens without
 * stealing focus from IME/sheets (`focusProperties { canFocus = false }`), riding cleanly above
 * the soft keyboard, dimming to `0.5f` alpha when idle, and opening a compact Developer Tools
 * overlay sheet with live connection/broker/rev inspection, sanitized `Copy diagnostics`, and
 * [QuickTodoView].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeveloperOverlayHost(
    enabled: Boolean,
    engine: EngineState,
    backend: RemoteBackend,
    modifier: Modifier = Modifier,
    appVersion: String = "1.0.0",
    demoMode: Boolean = false,
    backgroundServiceEnabled: Boolean = true,
    activeRoute: String? = null,
    onCopyDiagnostics: (String) -> Unit = {},
    diagnostics: AppDiagnostics = AppDiagnostics.shared,
) {
    if (!enabled) return

    val colors = AskHumanTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val reduceMotion = LocalReduceMotion.current

    var placement by remember { mutableStateOf(DeveloperPlacement.STANDARD) }
    var dragging by remember { mutableStateOf(false) }
    var dragCenter by remember { mutableStateOf<DeveloperPoint?>(null) }
    var idleTick by remember { mutableIntStateOf(0) }
    var isIdle by remember { mutableStateOf(false) }

    var sheetVisible by remember { mutableStateOf(false) }
    var sheetMode by remember { mutableStateOf(DeveloperSheetMode.DIAGNOSTICS) }
    var rememberedTodoTarget by remember { mutableStateOf<QuickTodoTarget?>(null) }
    var quickTodoSending by remember { mutableStateOf(false) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastSeq by remember { mutableIntStateOf(0) }

    LaunchedEffect(idleTick, dragging, sheetVisible) {
        if (dragging || sheetVisible) {
            isIdle = false
            return@LaunchedEffect
        }
        isIdle = false
        delay(DeveloperMetrics.IDLE_DELAY_MS)
        isIdle = true
    }

    LaunchedEffect(toastSeq) {
        if (toastText != null) {
            delay(DeveloperMetrics.TOAST_DURATION_MS)
            toastText = null
        }
    }

    val showToast: (String) -> Unit = { message ->
        toastText = message
        toastSeq += 1
    }

    val buttonSizePx = with(density) { DeveloperMetrics.BUTTON_SIZE_DP.dp.toPx() }
    val buttonRadiusPx = buttonSizePx / 2f
    val edgeMarginPx = with(density) { DeveloperMetrics.EDGE_MARGIN_DP.dp.toPx() }
    val verticalMarginPx = with(density) { DeveloperMetrics.VERTICAL_MARGIN_DP.dp.toPx() }

    val safeTopPx = WindowInsets.safeDrawing.getTop(density).toFloat()
    val safeBottomPx = WindowInsets.safeDrawing.getBottom(density).toFloat()
    val safeLeftPx = WindowInsets.safeDrawing.getLeft(density, layoutDirection).toFloat()
    val safeRightPx = WindowInsets.safeDrawing.getRight(density, layoutDirection).toFloat()
    val imeBottomPx = WindowInsets.ime.getBottom(density).toFloat()

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .focusProperties { canFocus = false },
    ) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val keyboardTopPx = if (imeBottomPx > 1f) (heightPx - imeBottomPx) else null

        val layout = DeveloperLayout(
            width = widthPx,
            height = heightPx,
            safeArea = DeveloperInsets(
                top = safeTopPx,
                left = safeLeftPx,
                bottom = safeBottomPx,
                right = safeRightPx,
            ),
            keyboardTop = keyboardTopPx,
            buttonSize = buttonSizePx,
            edgeMargin = edgeMarginPx,
            verticalMargin = verticalMarginPx,
        )

        val targetCenter = if (dragging && dragCenter != null) {
            dragCenter!!
        } else {
            placement.displayedCenter(layout)
        }

        val animatedX by animateFloatAsState(
            targetValue = targetCenter.x,
            animationSpec = if (dragging || reduceMotion) {
                tween(durationMillis = 0)
            } else {
                spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
            },
            label = "dev-btn-x",
        )
        val animatedY by animateFloatAsState(
            targetValue = targetCenter.y,
            animationSpec = if (dragging || reduceMotion) {
                tween(durationMillis = 0)
            } else {
                spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
            },
            label = "dev-btn-y",
        )
        val animatedScale by animateFloatAsState(
            targetValue = if (dragging) DeveloperMetrics.LIFTED_SCALE else 1f,
            animationSpec = if (reduceMotion) tween(0) else spring(dampingRatio = 0.7f),
            label = "dev-btn-scale",
        )
        val animatedAlpha by animateFloatAsState(
            targetValue = if (isIdle) DeveloperMetrics.IDLE_ALPHA else 1f,
            animationSpec = tween(durationMillis = if (isIdle) 400 else 150),
            label = "dev-btn-alpha",
        )

        // Top floating confirmation toast rendered in a non-focusable Popup above bottom sheets.
        val activeToast = toastText
        if (activeToast != null) {
            Popup(
                alignment = Alignment.TopCenter,
                offset = IntOffset(0, safeTopPx.roundToInt() + with(density) { 10.dp.roundToPx() }),
                properties = PopupProperties(focusable = false, clippingEnabled = false),
            ) {
                AnimatedVisibility(
                    visible = true,
                    enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                    modifier = Modifier.focusProperties { canFocus = false },
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surface,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .border(0.5.dp, colors.hairline, CircleShape)
                            .semantics { testTag = "dev-toast" },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colors.success,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = activeToast,
                                color = colors.heading,
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Draggable 44.dp circular floating hammer button hosted in a non-focusable Popup so M3
        // ModalBottomSheet dialog windows never cover it and IME focus stays undisturbed.
        val buttonCd = stringResource(DesignR.string.developer_tools)
        val shadowPadPx = with(density) { 14.dp.roundToPx() }
        Popup(
            alignment = Alignment.TopStart,
            offset = IntOffset(
                x = (animatedX - buttonRadiusPx).roundToInt() - shadowPadPx,
                y = (animatedY - buttonRadiusPx).roundToInt() - shadowPadPx,
            ),
            properties = PopupProperties(focusable = false, clippingEnabled = false),
        ) {
            val popupView = LocalView.current
            Box(
                modifier = Modifier
                    .padding(14.dp)
                    .size(DeveloperMetrics.BUTTON_SIZE_DP.dp)
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                    }
                    .alpha(animatedAlpha)
                    .shadow(
                        elevation = if (dragging) 12.dp else 6.dp,
                        shape = CircleShape,
                    )
                    .background(colors.surface.copy(alpha = 0.94f), CircleShape)
                    .border(0.75.dp, colors.separator, CircleShape)
                    .focusProperties { canFocus = false }
                    .pointerInput(layout) {
                        detectTapGestures(
                            onPress = {
                                idleTick += 1
                                tryAwaitRelease()
                            },
                            onTap = {
                                idleTick += 1
                                sheetMode = DeveloperSheetMode.DIAGNOSTICS
                                sheetVisible = true
                            },
                        )
                    }
                    .pointerInput(layout) {
                        val loc = IntArray(2)
                        var lastScreenX = 0f
                        var lastScreenY = 0f
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                dragging = true
                                idleTick += 1
                                popupView.getLocationOnScreen(loc)
                                lastScreenX = loc[0] + startOffset.x
                                lastScreenY = loc[1] + startOffset.y
                                dragCenter = placement.displayedCenter(layout)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                popupView.getLocationOnScreen(loc)
                                val screenX = loc[0] + change.position.x
                                val screenY = loc[1] + change.position.y
                                val dx = screenX - lastScreenX
                                val dy = screenY - lastScreenY
                                lastScreenX = screenX
                                lastScreenY = screenY
                                val current = dragCenter ?: placement.displayedCenter(layout)
                                dragCenter = DeveloperPlacement.clampedDragCenter(
                                    DeveloperPoint(
                                        x = current.x + dx,
                                        y = current.y + dy,
                                    ),
                                    layout,
                                )
                            },
                            onDragEnd = {
                                val dropped = dragCenter ?: placement.displayedCenter(layout)
                                placement = DeveloperPlacement.snapped(dropped, layout)
                                dragging = false
                                dragCenter = null
                                idleTick += 1
                            },
                            onDragCancel = {
                                dragging = false
                                dragCenter = null
                                idleTick += 1
                            },
                        )
                    }
                    .semantics {
                        contentDescription = buttonCd
                        testTag = "dev-button"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Build,
                    contentDescription = null,
                    tint = colors.heading,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }

    // Compact Diagnostics & Quick Todo overlay sheet
    if (sheetVisible) {
        val sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { !quickTodoSending },
        )
        val diagCopiedToast = stringResource(DesignR.string.diagnostics_copied)
        val addedPrefix = stringResource(DesignR.string.added_to_arg, "%s")

        ModalBottomSheet(
            onDismissRequest = { if (!quickTodoSending) sheetVisible = false },
            sheetState = sheetState,
            containerColor = colors.groupedBackground,
        ) {
            when (sheetMode) {
                DeveloperSheetMode.DIAGNOSTICS -> {
                    DeveloperDiagnosticsSheetContent(
                        engine = engine,
                        appVersion = appVersion,
                        demoMode = demoMode,
                        backgroundServiceEnabled = backgroundServiceEnabled,
                        activeRoute = activeRoute,
                        diagnostics = diagnostics,
                        onCopyDiagnostics = {
                            val summary = AppDiagnostics.formatEngineSummary(
                                engine = engine,
                                appVersion = appVersion,
                                demoMode = demoMode,
                                backgroundServiceEnabled = backgroundServiceEnabled,
                                activeRoute = activeRoute,
                            )
                            val report = diagnostics.report(
                                extraSections = listOf("App state" to summary),
                            )
                            diagnostics.note("dev", "diagnostics copied (${report.length} characters)")
                            copyTextToClipboard(context, "AskHuman Diagnostics", report)
                            onCopyDiagnostics(report)
                            sheetVisible = false
                            showToast(diagCopiedToast)
                        },
                        onOpenQuickTodo = {
                            sheetMode = DeveloperSheetMode.QUICK_TODO
                        },
                    )
                }
                DeveloperSheetMode.QUICK_TODO -> {
                    QuickTodoView(
                        engine = engine,
                        backend = backend,
                        initialTarget = rememberedTodoTarget,
                        onTargetChanged = { rememberedTodoTarget = it },
                        onSendingChanged = { quickTodoSending = it },
                        onCancel = {
                            if (!quickTodoSending) {
                                sheetMode = DeveloperSheetMode.DIAGNOSTICS
                            }
                        },
                        onTodoAdded = { projectName ->
                            sheetVisible = false
                            sheetMode = DeveloperSheetMode.DIAGNOSTICS
                            showToast(addedPrefix.replace("%s", projectName))
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DeveloperDiagnosticsSheetContent(
    engine: EngineState,
    appVersion: String,
    demoMode: Boolean,
    backgroundServiceEnabled: Boolean,
    activeRoute: String?,
    diagnostics: AppDiagnostics,
    onCopyDiagnostics: () -> Unit,
    onOpenQuickTodo: () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val recentEvents = remember(engine.historyRevision, engine.phase) {
        diagnostics.entries().takeLast(6).reversed()
    }
    val phaseText = when (val p = engine.phase) {
        ConnectionPhase.Idle -> "Idle"
        is ConnectionPhase.Connecting -> "Connecting (${p.via.uppercase()})"
        is ConnectionPhase.Connected -> "Connected (${p.via.uppercase()})"
        is ConnectionPhase.Backoff -> "Backoff"
        is ConnectionPhase.Refused -> "Refused"
    }
    val onlineMacs = engine.macs.count { it.link == MacLink.ONLINE }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AskHumanSpacing.pageMargin)
            .padding(bottom = 24.dp)
            .semantics { testTag = "dev-diagnostics-sheet" },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Sheet header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Build,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.ms_dev_sheet_title),
                color = colors.heading,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            AHChip(
                text = if (demoMode) {
                    stringResource(R.string.ms_dev_mode_badge_demo)
                } else {
                    stringResource(R.string.ms_dev_mode_badge_live)
                },
                tint = if (demoMode) colors.annotationPurple else colors.successInk,
            )
        }

        // Primary quick actions: Copy Diagnostics + Quick Todo
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onCopyDiagnostics,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                    .semantics { testTag = "dev-copy-diagnostics" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(DesignR.string.copy_diagnostics),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onOpenQuickTodo,
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = AskHumanSpacing.minTouchTarget)
                    .semantics { testTag = "dev-quick-todo" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddTask,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = stringResource(DesignR.string.quick_todo),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Connection / Broker / Rev inspector card
        AHCard {
            Text(
                text = stringResource(R.string.ms_dev_inspector),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(modifier = Modifier.height(6.dp))
            InspectorRow(
                label = stringResource(R.string.ms_dev_phase),
                value = phaseText,
            )
            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
            InspectorRow(
                label = stringResource(DesignR.string.broker),
                value = engine.brokerHost ?: "—",
            )
            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
            InspectorRow(
                label = stringResource(R.string.ms_dev_foreground),
                value = "ui=${engine.uiForeground} · svc=${engine.serviceActive} (pref=$backgroundServiceEnabled)",
            )
            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
            InspectorRow(
                label = stringResource(R.string.ms_dev_macs_summary),
                value = "$onlineMacs / ${engine.macs.size} online",
            )
            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
            InspectorRow(
                label = stringResource(R.string.ms_dev_inbox_agents),
                value = "${engine.inbox.size} / ${engine.agents.size} / ${engine.watches.size}",
            )
            HorizontalDivider(color = colors.separator, thickness = 0.5.dp)
            InspectorRow(
                label = stringResource(R.string.ms_dev_history_rev),
                value = "v${engine.historyRevision} · $appVersion${activeRoute?.let { " · $it" }.orEmpty()}",
            )
        }

        // Recent diagnostic events preview
        AHCard {
            Text(
                text = stringResource(R.string.ms_dev_recent_events),
                color = colors.secondaryForeground,
                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (recentEvents.isEmpty()) {
                Text(
                    text = stringResource(R.string.ms_dev_no_events),
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (entry in recentEvents) {
                        Text(
                            text = "[${entry.category}] ${entry.text}",
                            color = colors.foreground,
                            style = AskHumanTextStyles.code,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InspectorRow(
    label: String,
    value: String,
) {
    val colors = AskHumanTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            color = colors.foreground,
            style = AskHumanTextStyles.footnote,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.code,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
