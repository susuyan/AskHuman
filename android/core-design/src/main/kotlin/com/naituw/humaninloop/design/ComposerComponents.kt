package com.naituw.humaninloop.design

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.abs
import kotlin.math.max

/** Test tag for the composer grabber that expands and collapses the writing surface. */
internal const val COMPOSER_GRABBER_TAG = "composer-grabber"

internal const val COMPOSER_EXPANDED_MIN_LINES = 12
internal const val COMPOSER_EXPANDED_MAX_LINES = 18
internal val COMPOSER_EXPAND_DRAG_THRESHOLD = 24.dp
internal val COMPOSER_EXPANDED_INPUT_MIN_HEIGHT = 280.dp

/** True while [AHComposerCard] is dragged or tapped into the tall writing surface. */
internal val LocalComposerExpanded = compositionLocalOf { false }

internal fun composerEffectiveMinLines(minLines: Int, expanded: Boolean): Int =
    if (expanded) max(minLines, COMPOSER_EXPANDED_MIN_LINES) else minLines

internal fun composerEffectiveMaxLines(maxLines: Int, expanded: Boolean): Int =
    if (expanded) max(maxLines, COMPOSER_EXPANDED_MAX_LINES) else maxLines

/**
 * Snap the composer open or closed after a grabber drag.
 * [dragYPx] is Compose's vertical delta: negative is up (expand), positive is down (collapse).
 */
internal fun composerExpandedAfterDrag(
    expanded: Boolean,
    dragYPx: Float,
    thresholdPx: Float,
): Boolean = when {
    !expanded && dragYPx <= -thresholdPx -> true
    expanded && dragYPx >= thresholdPx -> false
    else -> expanded
}

/**
 * Observes whether the software keyboard (IME) is currently visible using real bottom IME insets.
 * Uses [derivedStateOf] so callers only recompose when visibility flips rather than on every IME
 * animation frame.
 */
@Composable
fun rememberIsImeVisible(): State<Boolean> {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    return remember(density, ime) {
        derivedStateOf { ime.getBottom(density) > 0 }
    }
}

/**
 * Bottom navigation-bar padding that automatically collapses to 0 as the IME opens, eliminating
 * the 24–48dp dead gap that plain `.navigationBarsPadding()` leaves above the software keyboard.
 */
fun Modifier.imeAwareNavigationBarsPadding(): Modifier = composed {
    this.windowInsetsPadding(
        WindowInsets.navigationBars
            .exclude(WindowInsets.ime)
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
    )
}

private class DragDismissState(
    var pointerDown: Boolean = false,
    var draggedPx: Float = 0f,
)

/**
 * Dismisses the software keyboard and clears focus once the user drags a scrollable surface
 * vertically beyond [thresholdDp].
 *
 * Compose's `ContentInViewNode` (`BringIntoView`) dispatches programmatic viewport-reveal scrolls
 * with [NestedScrollSource.UserInput], so we also require an active touch pointer observed on
 * [PointerEventPass.Initial] before counting scroll distance toward dismissal.
 */
fun Modifier.dismissKeyboardOnUserDrag(
    enabled: Boolean = true,
    thresholdDp: Dp = 24.dp,
): Modifier = composed {
    if (!enabled) return@composed this
    val density = LocalDensity.current
    val thresholdPx = with(density) { thresholdDp.toPx() }
    val imeVisible by rememberIsImeVisible()
    val latestImeVisible by rememberUpdatedState(imeVisible)
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val latestKeyboard by rememberUpdatedState(keyboard)
    val latestFocusManager by rememberUpdatedState(focusManager)

    val dragState = remember { DragDismissState() }
    LaunchedEffect(imeVisible) {
        if (!imeVisible) dragState.draggedPx = 0f
    }

    val connection = remember(thresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && dragState.pointerDown && latestImeVisible) {
                    dragState.draggedPx += abs(available.y)
                    if (dragState.draggedPx >= thresholdPx) {
                        dragState.draggedPx = 0f
                        latestKeyboard?.hide()
                        latestFocusManager.clearFocus(force = false)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                dragState.draggedPx = 0f
                return Velocity.Zero
            }
        }
    }
    this
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val anyPressed = event.changes.any { it.pressed }
                    dragState.pointerDown = anyPressed
                    if (!anyPressed) {
                        dragState.draggedPx = 0f
                    }
                }
            }
        }
        .nestedScroll(connection)
}

/**
 * Clears focus and hides the software keyboard when tapping blank non-interactive space while
 * the IME is visible. Clickable children and text fields consume their own taps first.
 */
fun Modifier.dismissKeyboardOnTapOutside(enabled: Boolean = true): Modifier = composed {
    if (!enabled) return@composed this
    val imeVisible by rememberIsImeVisible()
    val latestImeVisible by rememberUpdatedState(imeVisible)
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val latestKeyboard by rememberUpdatedState(keyboard)
    val latestFocusManager by rememberUpdatedState(focusManager)

    this.pointerInput(Unit) {
        detectTapGestures(
            onTap = {
                if (latestImeVisible) {
                    latestKeyboard?.hide()
                    latestFocusManager.clearFocus(force = false)
                }
            },
        )
    }
}

/**
 * Modern Compose `TextFieldState`-backed text input with:
 * - Native IME composing stability (prevents candidate interruption with CJK / voice keyboards)
 * - Automatic caret `BringIntoView` with configurable [extraBottomReveal] clearance so inline
 *   editors and adjacent attachment triggers stay visible above the keyboard and bottom bar
 * - Consistent `KeyboardOptions` (sentence capitalization, auto-correct, `ImeAction`)
 */
@Composable
fun AHComposerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    fieldKey: Any? = Unit,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = 6,
    maxLength: Int? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    keyboardOptions: KeyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        autoCorrectEnabled = true,
        imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    ),
    onKeyboardAction: KeyboardActionHandler? = null,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    revealCaretOnEdit: Boolean = true,
    extraBottomReveal: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: ScrollState = rememberScrollState(),
    contentAlignment: Alignment = if (singleLine || minLines == 1) Alignment.CenterStart else Alignment.TopStart,
) {
    val state = key(fieldKey) { rememberTextFieldState(initialText = value) }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    var lastEmitted by remember(fieldKey) { mutableStateOf(value) }

    // Forward user edits outward without fighting IME composition.
    LaunchedEffect(state, fieldKey) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != lastEmitted) {
                lastEmitted = current
                latestOnValueChange(current)
            }
        }
    }

    // Apply external programmatic changes (draft restore, clear after send, recall, preset tap).
    LaunchedEffect(value, state, fieldKey) {
        val current = state.text.toString()
        if (value != current && value != lastEmitted) {
            if (value.isEmpty() || state.composition == null) {
                lastEmitted = value
                state.setTextAndPlaceCursorAtEnd(value)
            }
        }
    }

    AHComposerTextField(
        state = state,
        placeholder = placeholder,
        modifier = modifier,
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        maxLength = maxLength,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        focusRequester = focusRequester,
        onFocusChanged = onFocusChanged,
        revealCaretOnEdit = revealCaretOnEdit,
        extraBottomReveal = extraBottomReveal,
        contentPadding = contentPadding,
        scrollState = scrollState,
        contentAlignment = contentAlignment,
    )
}

/**
 * Direct [TextFieldState] overload for composers that inspect selection / composition or perform
 * in-place range replacements (such as `/skill` inline autocomplete).
 */
@Composable
fun AHComposerTextField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = 6,
    maxLength: Int? = null,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    keyboardOptions: KeyboardOptions = KeyboardOptions(
        capitalization = KeyboardCapitalization.Sentences,
        autoCorrectEnabled = true,
        imeAction = if (singleLine) ImeAction.Done else ImeAction.Default,
    ),
    onKeyboardAction: KeyboardActionHandler? = null,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null,
    revealCaretOnEdit: Boolean = true,
    extraBottomReveal: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    scrollState: ScrollState = rememberScrollState(),
    contentAlignment: Alignment = if (singleLine || minLines == 1) Alignment.CenterStart else Alignment.TopStart,
) {
    val colors = AskHumanTheme.colors
    val density = LocalDensity.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var isFocused by remember { mutableStateOf(false) }

    // Pin the enclosing LazyList item while focused so IME opening and shrinking the LazyColumn
    // viewport can never recycle this BasicTextField and immediately collapse the keyboard.
    val pinnableContainer = LocalPinnableContainer.current
    DisposableEffect(isFocused, pinnableContainer) {
        val handle = if (isFocused) pinnableContainer?.pin() else null
        onDispose { handle?.release() }
    }

    val imeInsets = WindowInsets.ime
    val extraBottomPx = with(density) { extraBottomReveal.toPx() }
    val extraTopPx = with(density) { 12.dp.toPx() }

    // Keep the active caret (plus extra bottom breathing room) visible on focus, IME open, and edits,
    // without cancelling in-flight BringIntoView scrolls during IME animation frames and without
    // snapping back when the user deliberately scrolls away.
    LaunchedEffect(revealCaretOnEdit, isFocused) {
        if (!revealCaretOnEdit || !isFocused) return@LaunchedEffect
        var lastIme = 0
        var lastLength = -1
        var lastSelection = state.selection
        snapshotFlow {
            Triple(state.text.length, state.selection, imeInsets.getBottom(density))
        }.collect { (length, selection, imeBottom) ->
            val imeGrew = imeBottom > lastIme
            val editChanged = length != lastLength || selection != lastSelection
            val initialReveal = lastLength == -1
            lastIme = imeBottom
            lastLength = length
            lastSelection = selection
            if (!initialReveal && !editChanged && !imeGrew) return@collect

            val layout = textLayoutResult ?: return@collect
            val textLen = layout.layoutInput.text.length
            val offset = selection.end.coerceIn(0, textLen)
            val cursor = layout.getCursorRect(offset)
            val scrollY = scrollState.value.toFloat()
            val rect = Rect(
                left = cursor.left,
                top = (cursor.top - scrollY - extraTopPx).coerceAtLeast(0f),
                right = (cursor.right + 1f).coerceAtLeast(cursor.left + 1f),
                bottom = (cursor.bottom - scrollY + extraBottomPx).coerceAtLeast(cursor.bottom - scrollY + 1f),
            )
            bringIntoViewRequester.bringIntoView(rect)
        }
    }

    val composerExpanded = LocalComposerExpanded.current && !singleLine
    val effectiveMinLines = composerEffectiveMinLines(minLines, composerExpanded)
    val effectiveMaxLines = composerEffectiveMaxLines(maxLines, composerExpanded)
    val effectiveAlignment = if (composerExpanded) Alignment.TopStart else contentAlignment
    val lineLimits = if (singleLine) {
        TextFieldLineLimits.SingleLine
    } else {
        TextFieldLineLimits.MultiLine(
            minHeightInLines = effectiveMinLines,
            maxHeightInLines = effectiveMaxLines,
        )
    }
    val inputTransformation = remember(maxLength) {
        maxLength?.let { InputTransformation.maxLength(it) }
    }

    val fieldModifier = Modifier
        .fillMaxWidth()
        .bringIntoViewRequester(bringIntoViewRequester)
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .onFocusChanged { focusState ->
            val nowFocused = focusState.isFocused
            if (isFocused != nowFocused) {
                isFocused = nowFocused
                onFocusChanged?.invoke(nowFocused)
            }
        }
        .then(modifier)

    BasicTextField(
        state = state,
        enabled = enabled,
        lineLimits = lineLimits,
        inputTransformation = inputTransformation,
        textStyle = textStyle.copy(color = if (enabled) colors.foreground else colors.secondaryForeground),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        scrollState = scrollState,
        onTextLayout = { getResult -> textLayoutResult = getResult() },
        modifier = fieldModifier,
        decorator = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                contentAlignment = effectiveAlignment,
            ) {
                if (state.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.secondaryForeground,
                        style = textStyle,
                        maxLines = if (singleLine) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
    )
}

/**
 * Single action item rendered inside [AHAnchoredComposerMenu].
 */
@Immutable
data class AHComposerMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val iconTint: Color? = null,
    val labelColor: Color? = null,
    val subtitle: String? = null,
    val enabled: Boolean = true,
    val dividerBefore: Boolean = false,
    val testTag: String? = null,
    val onClick: () -> Unit,
)

/**
 * Computes popup coordinates for [AHAnchoredComposerMenu] relative to the popup container, preferring
 * placement directly above the anchor (clearing the keyboard) and flipping below only when top room
 * is insufficient.
 */
internal fun computeAnchoredMenuOffset(
    anchorLeft: Int,
    anchorTop: Int,
    anchorBottom: Int,
    containerWidth: Int,
    containerHeight: Int,
    menuWidth: Int,
    menuHeight: Int,
    gapPx: Int,
    edgePx: Int,
    topSafePx: Int,
): IntOffset {
    val maxX = (containerWidth - menuWidth - edgePx).coerceAtLeast(edgePx)
    val x = anchorLeft.coerceIn(edgePx, maxX)

    val aboveY = anchorTop - menuHeight - gapPx
    val maxY = (containerHeight - menuHeight - edgePx).coerceAtLeast(topSafePx)
    val y = if (aboveY >= topSafePx) {
        aboveY
    } else {
        (anchorBottom + gapPx).coerceIn(topSafePx, maxY)
    }
    return IntOffset(x, y)
}

/**
 * Non-focusable floating rounded menu anchored cleanly above the trigger control (matching modern
 * mobile AI composers): opening the menu never steals Window focus and never dismisses or flickers
 * the active software keyboard.
 */
@Composable
fun AHAnchoredComposerMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    items: List<AHComposerMenuItem>,
    modifier: Modifier = Modifier,
    anchor: @Composable () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current

    BackHandler(enabled = expanded, onBack = onDismiss)

    Box(modifier = modifier) {
        anchor()

        if (expanded && items.isNotEmpty()) {
            val menuBg = if (colors.isDark) Color(0xFF232428) else Color(0xFFFFFFFF)
            val menuBorder = if (colors.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
            val menuShape = RoundedCornerShape(18.dp)
            val gapPx = with(density) { 8.dp.roundToPx() }
            val edgePx = with(density) { 12.dp.roundToPx() }
            val topSafePx = with(density) { 48.dp.roundToPx() }

            val positionProvider = remember(gapPx, edgePx, topSafePx) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset = computeAnchoredMenuOffset(
                        anchorLeft = anchorBounds.left,
                        anchorTop = anchorBounds.top,
                        anchorBottom = anchorBounds.bottom,
                        containerWidth = windowSize.width,
                        containerHeight = windowSize.height,
                        menuWidth = popupContentSize.width,
                        menuHeight = popupContentSize.height,
                        gapPx = gapPx,
                        edgePx = edgePx,
                        topSafePx = topSafePx,
                    )
                }
            }

            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = onDismiss,
                properties = PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = true,
                    clippingEnabled = false,
                ),
            ) {
                var appeared by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { appeared = true }

                val animAlpha by animateFloatAsState(
                    targetValue = if (appeared) 1f else 0f,
                    animationSpec = if (reduceMotion) snap() else tween(140),
                    label = "composer-menu-alpha",
                )
                val animScale by animateFloatAsState(
                    targetValue = if (appeared) 1f else 0.92f,
                    animationSpec = if (reduceMotion) snap() else tween(160),
                    label = "composer-menu-scale",
                )

                Surface(
                    shape = menuShape,
                    color = menuBg,
                    shadowElevation = if (colors.isDark) 18.dp else 14.dp,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = animAlpha
                            scaleX = animScale
                            scaleY = animScale
                            transformOrigin = TransformOrigin(0.15f, 1f)
                        }
                        .widthIn(min = 204.dp, max = 276.dp)
                        .border(0.75.dp, menuBorder, menuShape),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        items.forEachIndexed { idx, item ->
                            if (item.dividerBefore && idx > 0) {
                                HorizontalDivider(
                                    color = colors.hairline,
                                    modifier = Modifier.padding(vertical = 4.dp),
                                )
                            }
                            val itemAlpha = if (item.enabled) 1f else 0.42f
                            val itemMod = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 46.dp)
                                .clickable(
                                    enabled = item.enabled,
                                    role = Role.Button,
                                    onClick = {
                                        onDismiss()
                                        item.onClick()
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                                .then(
                                    if (item.testTag != null) {
                                        Modifier.semantics { testTag = item.testTag }
                                    } else Modifier,
                                )
                            Row(
                                modifier = itemMod,
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                if (item.icon != null) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = null,
                                        tint = (item.iconTint ?: colors.foreground).copy(alpha = itemAlpha),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.label,
                                        color = (item.labelColor ?: colors.heading).copy(alpha = itemAlpha),
                                        style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Medium),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!item.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = item.subtitle,
                                            color = colors.secondaryForeground.copy(alpha = itemAlpha),
                                            style = AskHumanTextStyles.caption2,
                                            maxLines = 1,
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
    }
}

/**
 * Flush bottom dock for composer bars: sits cleanly above the gesture/navigation bar when the
 * keyboard is closed, and snaps seamlessly onto the top edge of the keyboard with zero dead gap
 * when the IME opens.
 */
@Composable
fun AHComposerDock(
    modifier: Modifier = Modifier,
    applyImePadding: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AskHumanTheme.colors
    val dockFill = if (colors.isDark) {
        colors.groupedBackground.copy(alpha = 0.96f)
    } else {
        colors.groupedBackground.copy(alpha = 0.96f)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyImePadding) Modifier.imePadding() else Modifier)
            .background(dockFill)
            .imeAwareNavigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * Floating rounded composer card modeled on a mobile AI writing surface: optional grabber
 * that expands or collapses the writing area, quiet context labels, attachment chips, a
 * multi-line field, and a bottom action row (`+`, contextual selectors, circular send)
 * inside one surface.
 */
@Composable
fun AHComposerCard(
    focused: Boolean,
    modifier: Modifier = Modifier,
    showHandle: Boolean = true,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    topContent: (@Composable ColumnScope.() -> Unit)? = null,
    bottomActions: (@Composable RowScope.() -> Unit)? = null,
    inputContent: @Composable () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(28.dp)
    val surfaceColor = if (colors.isDark) Color(0xFF1C1C1E) else colors.surface
    val unfocusedBorder = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val focusedBorder = if (colors.isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.14f)
    val borderColor by animateColorAsState(
        targetValue = if (focused) focusedBorder else unfocusedBorder,
        animationSpec = if (reduceMotion) snap() else tween(150),
        label = "composer-card-border",
    )
    var expanded by remember { mutableStateOf(false) }
    val latestExpanded by rememberUpdatedState(expanded)
    val expandThresholdPx = with(density) { COMPOSER_EXPAND_DRAG_THRESHOLD.toPx() }
    val inputMinHeight by animateDpAsState(
        targetValue = if (expanded) COMPOSER_EXPANDED_INPUT_MIN_HEIGHT else 0.dp,
        animationSpec = if (reduceMotion) snap() else tween(180),
        label = "composer-expand-height",
    )
    val expandLabel = stringResource(R.string.expand)
    val collapseLabel = stringResource(R.string.collapse)
    val expandedLabel = stringResource(R.string.expanded)
    val collapsedLabel = stringResource(R.string.collapsed)

    fun setExpanded(next: Boolean) {
        if (next == latestExpanded) return
        expanded = next
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    CompositionLocalProvider(LocalComposerExpanded provides expanded) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (colors.isDark) 10.dp else 6.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.46f else 0.08f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.12f),
                )
                .clip(shape)
                .background(surfaceColor, shape)
                .border(width = 0.75.dp, color = borderColor, shape = shape),
        ) {
            if (showHandle) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .pointerInput(expandThresholdPx) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var totalDragY = 0f
                                var dragged = false
                                val touchSlop = viewConfiguration.touchSlop
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (change.changedToUp() || !change.pressed) {
                                        if (dragged) {
                                            setExpanded(
                                                composerExpandedAfterDrag(
                                                    expanded = latestExpanded,
                                                    dragYPx = totalDragY,
                                                    thresholdPx = expandThresholdPx,
                                                ),
                                            )
                                        } else {
                                            setExpanded(!latestExpanded)
                                        }
                                        break
                                    }
                                    totalDragY += change.position.y - change.previousPosition.y
                                    if (!dragged && abs(totalDragY) >= touchSlop) {
                                        dragged = true
                                    }
                                    if (dragged) {
                                        change.consume()
                                    }
                                }
                            }
                        }
                        .semantics {
                            testTag = COMPOSER_GRABBER_TAG
                            role = Role.Button
                            contentDescription = if (expanded) collapseLabel else expandLabel
                            stateDescription = if (expanded) expandedLabel else collapsedLabel
                            onClick {
                                setExpanded(!latestExpanded)
                                true
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(
                                if (colors.isDark) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.16f),
                            ),
                    )
                }
            }
            if (header != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = if (showHandle) 6.dp else 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    content = header,
                )
            }
            if (topContent != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = topContent,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = inputMinHeight),
            ) {
                inputContent()
            }
            if (bottomActions != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = bottomActions,
                )
            }
        }
    }
}

/**
 * Compact circular `+` button inside [AHComposerCard] with optional badge count.
 */
@Composable
fun AHComposerPlusButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    badgeCount: Int = 0,
    icon: ImageVector = Icons.Rounded.Add,
) {
    val colors = AskHumanTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceMotion) 0.92f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "composer-plus-scale",
    )
    val fill = when {
        active -> colors.accent.copy(alpha = 0.16f)
        colors.isDark -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    val tint = when {
        !enabled -> colors.secondaryForeground.copy(alpha = 0.40f)
        active -> colors.accent
        else -> colors.heading
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(fill, CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
                    .background(colors.accent, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Circular `↑` primary send button inside [AHComposerCard].
 */
@Composable
fun AHComposerSendButton(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    sending: Boolean = false,
    tint: Color = AskHumanTheme.colors.accent,
) {
    val colors = AskHumanTheme.colors
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduceMotion = LocalReduceMotion.current
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduceMotion) 0.92f else 1f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "composer-send-scale",
    )
    val bg = when {
        sending || enabled -> tint
        colors.isDark -> Color.White.copy(alpha = 0.10f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
    val iconTint = when {
        sending || enabled -> Color.White
        colors.isDark -> Color.White.copy(alpha = 0.36f)
        else -> Color.Black.copy(alpha = 0.32f)
    }

    Box(
        modifier = modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg, CircleShape)
            .clickable(
                enabled = enabled && !sending,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        if (sending) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = Color.White,
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Quiet context label used inside [AHComposerCard] (Mac, Workspace, Model, Permission).
 * Text plus an optional chevron, without a filled capsule, matching a mobile AI composer.
 */
@Composable
fun AHComposerSelectorPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color? = null,
    trailingIcon: ImageVector? = null,
    accent: Boolean = false,
    tint: Color? = null,
    enabled: Boolean = true,
) {
    val colors = AskHumanTheme.colors
    val alpha = if (enabled) 1f else 0.45f
    val fg = (tint ?: if (accent) colors.heading else colors.secondaryForeground).copy(alpha = alpha)

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = (leadingIconTint ?: fg).copy(alpha = alpha),
                modifier = Modifier.size(15.dp),
            )
        }
        Text(
            text = label,
            color = fg,
            style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 168.dp),
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = colors.secondaryForeground.copy(alpha = alpha),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
