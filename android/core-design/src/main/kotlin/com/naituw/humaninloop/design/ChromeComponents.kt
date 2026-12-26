package com.naituw.humaninloop.design

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** High-level sync indicator state for [SyncTitle]. */
enum class SyncState {
    Idle,
    Updating,
    Reconnecting,
    Refused;

    val isBusy: Boolean get() = this == Updating || this == Reconnecting
}

/**
 * Navigation bar title that stays calm during fast refreshes and fades into a small spinner +
 * `"Updating…"` or `"Connecting…"` only after 600ms of continuous busy state (matching iOS `SyncTitle`).
 */
@Composable
fun SyncTitle(
    title: String,
    syncState: SyncState,
    modifier: Modifier = Modifier,
    updatingLabel: String = stringResource(R.string.updating),
    connectingLabel: String = stringResource(R.string.connecting),
    debounceMillis: Long = 600L,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    var showBusy by remember { mutableStateOf(false) }

    LaunchedEffect(syncState.isBusy) {
        if (!syncState.isBusy) {
            showBusy = false
        } else {
            delay(debounceMillis)
            showBusy = true
        }
    }

    val showingStatus = showBusy && syncState.isBusy
    val duration = if (reduceMotion) 0 else 300

    AnimatedContent(
        targetState = showingStatus to syncState,
        transitionSpec = {
            fadeIn(animationSpec = tween(duration)) togetherWith fadeOut(animationSpec = tween(duration))
        },
        modifier = modifier,
        label = "sync-title",
    ) { (busy, state) ->
        if (busy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.semantics { testTag = "sync-status" },
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = colors.secondaryForeground,
                )
                Text(
                    text = if (state == SyncState.Reconnecting) connectingLabel else updatingLabel,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.subheadline,
                    maxLines = 1,
                )
            }
        } else {
            Text(
                text = title,
                color = colors.heading,
                style = titleStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Neutral problem/status banner row matching iOS `NoticeRow` & `ConnectionNotices`.
 * Color belongs solely to the leading icon; an optional close button keeps a 44dp touch target.
 */
@Composable
fun NoticeBanner(
    id: String,
    text: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    val colors = AskHumanTheme.colors
    AHCard(
        modifier = modifier.semantics { testTag = "notice-$id" },
        padding = 12.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = text,
                color = colors.foreground,
                style = AskHumanTextStyles.footnote,
                modifier = Modifier.weight(1f),
            )
            if (onClose != null) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(AskHumanSpacing.minTouchTarget)
                        .semantics { testTag = "notice-$id-close" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = colors.secondaryForeground,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** Alias preserving connection-banner call sites alongside [NoticeBanner]. */
@Composable
fun ConnectionBanner(
    id: String,
    text: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    NoticeBanner(
        id = id,
        text = text,
        icon = icon,
        tint = tint,
        modifier = modifier,
        onClose = onClose,
    )
}

/** Resolved frosted cool-teal glass palette for [AwayStrip]. */
@Immutable
data class AwayStripPalette(
    val fill: Color,
    val sheenTop: Color,
    val borderTop: Color,
    val borderBottom: Color,
    val shadowElevationDp: Float,
    val shadowAmbient: Color,
    val shadowSpot: Color,
    val badgeFill: Color,
    val iconTint: Color,
    val titleColor: Color,
    val detailColor: Color,
    val endButtonFill: Color,
    val endButtonContent: Color,
)

/** Resolves the Light or Dark frosted cool-teal glass palette for [AwayStrip]. */
fun resolveAwayStripPalette(isDark: Boolean): AwayStripPalette = if (isDark) {
    AwayStripPalette(
        fill = Color(0xEB0E2329),
        sheenTop = Color(0xFF5EEAD4).copy(alpha = 0.08f),
        borderTop = Color(0x662DD4BF),
        borderBottom = Color(0x222DD4BF),
        shadowElevationDp = 12f,
        shadowAmbient = Color(0xFF2DD4BF).copy(alpha = 0.18f),
        shadowSpot = Color.Black.copy(alpha = 0.50f),
        badgeFill = Color(0x262DD4BF),
        iconTint = Color(0xFF5EEAD4),
        titleColor = Color(0xFFF0FDFA),
        detailColor = Color(0xFFCCFBF1).copy(alpha = 0.78f),
        endButtonFill = Color(0xFF14B8A6),
        endButtonContent = Color(0xFF042F2E),
    )
} else {
    AwayStripPalette(
        fill = Color(0xF2E6F7FA),
        sheenTop = Color.White.copy(alpha = 0.42f),
        borderTop = Color(0x9906B6D4),
        borderBottom = Color(0x440891B2),
        shadowElevationDp = 10f,
        shadowAmbient = Color(0xFF0891B2).copy(alpha = 0.16f),
        shadowSpot = Color.Black.copy(alpha = 0.14f),
        badgeFill = Color(0x240E7490),
        iconTint = Color(0xFF0E5A6D),
        titleColor = Color(0xFF0E5A6D),
        detailColor = Color(0xFF0E5A6D).copy(alpha = 0.78f),
        endButtonFill = Color(0xFF0E7490),
        endButtonContent = Color.White,
    )
}

/**
 * Floating frosted cool-teal glass capsule anchored above [FloatingPillTabBar] on all 5 root tabs
 * when global Away Mode is active, matching iOS `AwayStrip`.
 */
@Composable
fun AwayStrip(
    visible: Boolean,
    detail: String?,
    ending: Boolean,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.away_mode_is_on),
    endLabel: String = stringResource(R.string.end),
    bottomPadding: Dp = 6.dp,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val haptic = LocalHapticFeedback.current
    val palette = remember(colors.isDark) { resolveAwayStripPalette(colors.isDark) }
    val sheenBrush = remember(palette.sheenTop) {
        Brush.verticalGradient(colors = listOf(palette.sheenTop, Color.Transparent))
    }
    val rimBrush = remember(palette.borderTop, palette.borderBottom) {
        Brush.verticalGradient(colors = listOf(palette.borderTop, palette.borderBottom))
    }
    val endInteraction = remember { MutableInteractionSource() }
    val endPressed by endInteraction.collectIsPressedAsState()
    val endScale by animateFloatAsState(
        targetValue = if (endPressed && !ending && !reduceMotion) 0.94f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "away-strip-end-scale",
    )

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AskHumanSpacing.pageMargin)
                .padding(bottom = bottomPadding),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = FloatingPillTabBarDefaults.MaxCapsuleWidth)
                    .fillMaxWidth()
                    .shadow(
                        elevation = palette.shadowElevationDp.dp,
                        shape = CircleShape,
                        ambientColor = palette.shadowAmbient,
                        spotColor = palette.shadowSpot,
                    )
                    .clip(CircleShape)
                    .background(palette.fill, CircleShape)
                    .background(sheenBrush, CircleShape)
                    .border(width = 0.75.dp, brush = rimBrush, shape = CircleShape)
                    .pointerInput(Unit) {
                        detectTapGestures {}
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .semantics { testTag = "away-strip" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(palette.badgeFill, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DarkMode,
                        contentDescription = null,
                        tint = palette.iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = palette.titleColor,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!detail.isNullOrEmpty()) {
                        Text(
                            text = detail,
                            color = palette.detailColor,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 34.dp)
                        .graphicsLayer {
                            scaleX = endScale
                            scaleY = endScale
                        }
                        .clip(CircleShape)
                        .background(palette.endButtonFill, CircleShape)
                        .clickable(
                            enabled = !ending,
                            role = Role.Button,
                            interactionSource = endInteraction,
                            indication = null,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onEnd()
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .semantics { testTag = "away-end" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (ending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.endButtonContent,
                        )
                    } else {
                        Text(
                            text = endLabel,
                            color = palette.endButtonContent,
                            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** Category of an overlay [InAppBanner]. */
enum class InAppBannerKind {
    Request,
    AgentDone,
    AgentWaiting,
    AgentFailed,
    AgentIncomplete,
    Info,
    Warning,
}

@Immutable
data class InAppBannerData(
    val id: String,
    val kind: InAppBannerKind,
    val title: String,
    val subtitle: String? = null,
)

/**
 * Top floating notification banner (`maxWidth = 520.dp`), supporting tap-to-open and swipe-up to
 * dismiss, matching iOS `InAppBanner`.
 */
@Composable
fun InAppBanner(
    banner: InAppBannerData?,
    onTap: (InAppBannerData) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    AnimatedVisibility(
        visible = banner != null,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (banner != null) {
            val (icon, tint, eventLabel) = when (banner.kind) {
                InAppBannerKind.Request -> Triple(Icons.Rounded.NotificationsActive, colors.accent, null)
                InAppBannerKind.AgentDone -> Triple(
                    Icons.Rounded.CheckCircle,
                    colors.success,
                    stringResource(R.string.agent_finished),
                )
                InAppBannerKind.AgentWaiting -> Triple(
                    Icons.Rounded.QuestionAnswer,
                    colors.attentionOrange,
                    stringResource(R.string.agent_needs_you),
                )
                InAppBannerKind.AgentFailed -> Triple(
                    Icons.Rounded.Error,
                    colors.danger,
                    stringResource(R.string.agent_failed),
                )
                InAppBannerKind.AgentIncomplete -> Triple(
                    Icons.Rounded.Warning,
                    colors.warning,
                    stringResource(R.string.task_incomplete),
                )
                InAppBannerKind.Info -> Triple(Icons.Rounded.Info, colors.accent, null)
                InAppBannerKind.Warning -> Triple(Icons.Rounded.Warning, colors.warning, null)
            }
            val shape = RoundedCornerShape(AskHumanRadii.banner)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Surface(
                    shape = shape,
                    color = colors.surface,
                    tonalElevation = 4.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .widthIn(max = AskHumanColumns.bannerWidth)
                        .fillMaxWidth()
                        .border(width = 0.5.dp, color = colors.hairline, shape = shape)
                        .pointerInput(banner.id) {
                            var dragY = 0f
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragY < -24f) onDismiss()
                                    dragY = 0f
                                },
                                onDragCancel = { dragY = 0f },
                                onVerticalDrag = { _, dragAmount -> dragY += dragAmount },
                            )
                        }
                        .clickable { onTap(banner) }
                        .semantics { testTag = "banner" },
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (eventLabel != null) {
                                Text(
                                    text = eventLabel,
                                    color = tint,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                )
                            }
                            Text(
                                text = banner.title,
                                color = colors.heading,
                                style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!banner.subtitle.isNullOrEmpty()) {
                                Text(
                                    text = banner.subtitle,
                                    color = colors.secondaryForeground,
                                    style = AskHumanTextStyles.footnote,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Floating confirmation pill shown briefly after sending a reply and auto-advancing
 * (`"Sent · N left"`), matching iOS `SentPill`.
 */
@Composable
fun SentPill(
    text: String?,
    modifier: Modifier = Modifier,
) {
    val colors = AskHumanTheme.colors
    AnimatedVisibility(
        visible = text != null,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier,
    ) {
        if (text != null) {
            Surface(
                shape = CircleShape,
                color = colors.surface,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .border(width = 0.5.dp, color = colors.hairline, shape = CircleShape)
                    .semantics { testTag = "sent-pill" },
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
                        text = text,
                        color = colors.heading,
                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Unified in-page search bar matching iOS `FindBar`:
 * - Match Case dropdown menu
 * - Query field with quiet in-place counter (`pos / total`, `total found`, or `No results`)
 * - Clear button, Previous / Next arrows, and Done
 * - Automatically wraps controls onto a second row at accessibility font scales (`>= 1.5f`).
 */
@Composable
fun FindBar(
    query: String,
    onQueryChange: (String) -> Unit,
    caseSensitive: Boolean,
    onCaseSensitiveChange: (Boolean) -> Unit,
    total: Int,
    position: Int?,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequestKey: Int = 0,
) {
    val colors = AskHumanTheme.colors
    val density = LocalDensity.current
    val isAccessibilityScale = density.fontScale >= AskHumanColumns.accessibilityFontScaleThreshold
    val focusRequester = remember { FocusRequester() }
    var menuExpanded by remember { mutableStateOf(false) }

    BackHandler(onBack = onDismiss)
    LaunchedEffect(focusRequestKey) {
        runCatching { focusRequester.requestFocus() }
    }

    val fieldContent: @Composable (Modifier) -> Unit = { fieldMod ->
        Row(
            modifier = fieldMod
                .clip(RoundedCornerShape(10.dp))
                .background(colors.secondaryBackground)
                .border(0.5.dp, colors.hairline, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier
                        .size(28.dp)
                        .semantics { testTag = "find-options" },
                ) {
                    Icon(
                        imageVector = if (caseSensitive) Icons.Rounded.TextFields else Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.find_options),
                        tint = if (caseSensitive) colors.accent else colors.secondaryForeground,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = {
                            val label = stringResource(R.string.match_case)
                            Text(if (caseSensitive) "$label (${stringResource(R.string.on)})" else label)
                        },
                        onClick = {
                            onCaseSensitiveChange(!caseSensitive)
                            menuExpanded = false
                        },
                    )
                }
            }

            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.foreground),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onNext() }),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.find),
                                color = colors.secondaryForeground,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                            )
                        }
                        innerTextField()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                            onDismiss()
                            true
                        } else {
                            false
                        }
                    }
                    .semantics { testTag = "find-field" },
            )

            if (query.isNotEmpty()) {
                val countText = when {
                    total == 0 -> stringResource(R.string.no_results)
                    position != null -> stringResource(R.string.arg_arg_536897, position, total)
                    else -> stringResource(R.string.arg_found, total)
                }
                Text(
                    text = countText,
                    color = colors.secondaryForeground,
                    style = AskHumanTextStyles.footnote.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    modifier = Modifier.semantics { testTag = "find-count" },
                )
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .size(24.dp)
                        .semantics { testTag = "find-clear" },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cancel,
                        contentDescription = stringResource(R.string.clear),
                        tint = colors.marker,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }

    val stepsContent: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(
                onClick = onPrevious,
                enabled = total > 0,
                modifier = Modifier
                    .size(36.dp)
                    .semantics { testTag = "find-previous" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = stringResource(R.string.previous_match),
                    tint = if (total > 0) colors.foreground else colors.marker,
                )
            }
            IconButton(
                onClick = onNext,
                enabled = total > 0,
                modifier = Modifier
                    .size(36.dp)
                    .semantics { testTag = "find-next" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.next_match),
                    tint = if (total > 0) colors.foreground else colors.marker,
                )
            }
        }
    }

    val doneContent: @Composable () -> Unit = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.semantics { testTag = "find-done" },
        ) {
            Text(
                text = stringResource(R.string.done),
                color = colors.accent,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }

    Surface(
        color = colors.surface,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(0.5.dp, colors.separator)
            .semantics { testTag = "find-bar" },
    ) {
        if (isAccessibilityScale) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fieldContent(Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    stepsContent()
                    Spacer(modifier = Modifier.weight(1f))
                    doneContent()
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                fieldContent(Modifier.weight(1f))
                stepsContent()
                doneContent()
            }
        }
    }
}
