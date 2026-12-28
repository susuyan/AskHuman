package com.naituw.humaninloop.design

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Test tag for the composer grabber that expands and collapses the writing surface. */
internal const val COMPOSER_GRABBER_TAG = "composer-grabber"

/** Test tag for the progressive dim backdrop behind an active or expanded composer. */
internal const val COMPOSER_SCRIM_TAG = "composer-backdrop-scrim"

internal const val COMPOSER_EXPANDED_MIN_LINES = 12
internal const val COMPOSER_EXPANDED_MAX_LINES = 18
internal val COMPOSER_EXPAND_DRAG_THRESHOLD = 24.dp
internal val COMPOSER_DISMISS_DRAG_THRESHOLD = 44.dp
internal val COMPOSER_PULL_THROUGH_DISMISS_THRESHOLD = 56.dp
internal val COMPOSER_FLING_VELOCITY_THRESHOLD = 420.dp
internal val COMPOSER_EXPANDED_INPUT_MIN_HEIGHT = 280.dp
internal val COMPOSER_EXPANDED_TOP_CLEARANCE = 52.dp
internal val COMPOSER_EXPANDED_BOTTOM_CLEARANCE = 16.dp
internal val COMPOSER_EXPANDED_MIN_CARD_HEIGHT = 360.dp
internal val COMPOSER_OVERSCROLL_MAX = 28.dp
internal val COMPOSER_DISMISS_OFFSET_MAX = 48.dp

/** True while [AHComposerCard] is dragged or tapped into the tall writing surface. */
internal val LocalComposerExpanded = compositionLocalOf { false }

/**
 * True while [AHComposerCard] is actively driving the input slot's height (during live grabber drag
 * or while snapped to full height) so [AHComposerTextField] fills the full writing box smoothly
 * without line-count jumps.
 */
internal val LocalComposerFillHeight = compositionLocalOf { false }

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
 * Computes the snapped expanded state after a continuous finger-tracking grabber drag using final
 * progress, total displacement ([dragYPx], negative = up), and release velocity ([velocityYPx]).
 */
internal fun composerExpandedAfterInteractiveDrag(
    startExpanded: Boolean,
    progress: Float,
    dragYPx: Float,
    velocityYPx: Float,
    thresholdPx: Float,
    flingVelocityPx: Float,
): Boolean = when {
    velocityYPx <= -flingVelocityPx -> true
    velocityYPx >= flingVelocityPx -> false
    !startExpanded -> progress >= 0.30f || dragYPx <= -thresholdPx
    else -> !(progress <= 0.72f || dragYPx >= thresholdPx)
}

/**
 * Returns true when a downward grabber drag should dismiss the keyboard and collapse the composer
 * back to its resting pill (or close a modal sheet):
 * - From the normal card: dragging down past [dismissThresholdPx] or flicking down fast.
 * - From the full-expanded card ("pull-through"): dragging continuously all the way past the normal
 *   height by [pullThroughDismissThresholdPx] (or flicking down past normal).
 */
internal fun shouldDismissComposerAfterDrag(
    startExpanded: Boolean,
    nextExpanded: Boolean,
    dragYPx: Float,
    velocityYPx: Float,
    dismissThresholdPx: Float,
    flingVelocityPx: Float,
    downExcessPx: Float = 0f,
    pullThroughDismissThresholdPx: Float = dismissThresholdPx,
): Boolean {
    if (nextExpanded) return false
    return if (!startExpanded) {
        dragYPx >= dismissThresholdPx || (dragYPx >= dismissThresholdPx * 0.35f && velocityYPx >= flingVelocityPx)
    } else {
        downExcessPx >= pullThroughDismissThresholdPx ||
            (downExcessPx >= pullThroughDismissThresholdPx * 0.40f && velocityYPx >= flingVelocityPx)
    }
}

/**
 * Computes progressive backdrop dim alpha behind an active [AHComposerCard]:
 * - Quiet focus veil when normal card is focused (`0.28f` dark / `0.14f` light)
 * - Smoothly deepens 1:1 with live grabber expansion (`0.58f` dark / `0.36f` light at full height)
 * - Lightens smoothly as the user pulls downward into the dismiss zone
 */
internal fun computeComposerScrimAlpha(
    focused: Boolean,
    expandProgress: Float,
    dismissFraction: Float,
    isDark: Boolean,
): Float {
    val p = expandProgress.coerceIn(0f, 1f)
    val d = dismissFraction.coerceIn(0f, 1f)
    val focusBase = if (isDark) 0.28f else 0.14f
    val fullMax = if (isDark) 0.58f else 0.36f
    val raw = when {
        p > 0.001f -> focusBase + (fullMax - focusBase) * p
        focused -> focusBase
        else -> 0f
    }
    return (raw * (1f - d * 0.75f)).coerceIn(0f, fullMax)
}

/**
 * Shared state linking an [AHComposerCard] to its screen's [AHComposerScrimOverlay] and
 * [AHDetailTopHeader] so progressive dimming and tap-to-collapse track focus and live drag
 * without forcing host screen relayouts.
 */
class AHComposerBackdropState {
    var focused by mutableStateOf(false)
        internal set
    var expandProgress by mutableFloatStateOf(0f)
        internal set
    var dismissFraction by mutableFloatStateOf(0f)
        internal set
    internal var onDismissRequest: (() -> Unit)? = null

    /** Collapses any tall writing expansion and dismisses keyboard/focus. */
    fun dismiss() {
        onDismissRequest?.invoke()
    }
}

val LocalComposerBackdropState = compositionLocalOf<AHComposerBackdropState?> { null }

/**
 * Provides an [AHComposerBackdropState] scope so docked [AHComposerCard] instances automatically
 * drive progressive backdrop dimming across [AHComposerScrimOverlay] and [AHDetailTopHeader].
 */
@Composable
fun AHComposerBackdropHost(
    content: @Composable (AHComposerBackdropState) -> Unit,
) {
    val state = remember { AHComposerBackdropState() }
    CompositionLocalProvider(LocalComposerBackdropState provides state) {
        content(state)
    }
}

/**
 * Progressive dim scrim placed over page content (and inside [AHDetailTopHeader]) behind an active
 * [AHComposerCard]:
 * - Fades in gently on focus without blocking scrolling or inline controls (like option pills).
 * - Deepens 1:1 during live grabber expansion and intercepts taps while expanded so tapping the
 *   dark area collapses the tall sheet and dismisses the keyboard immediately.
 */
@Composable
fun AHComposerScrimOverlay(
    modifier: Modifier = Modifier.fillMaxSize(),
    state: AHComposerBackdropState? = LocalComposerBackdropState.current,
    interceptWhenFocused: Boolean = false,
) {
    if (state == null) return
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val active = state.focused || state.expandProgress > 0.001f
    val focusFade by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(180),
        label = "composer-scrim-fade",
    )
    val liveAlpha = computeComposerScrimAlpha(
        focused = state.focused,
        expandProgress = state.expandProgress,
        dismissFraction = state.dismissFraction,
        isDark = colors.isDark,
    )
    val effectiveAlpha = if (state.expandProgress > 0.001f || state.dismissFraction > 0.001f) {
        liveAlpha
    } else {
        val focusBase = if (colors.isDark) 0.28f else 0.14f
        focusBase * focusFade
    }
    if (effectiveAlpha <= 0.001f) return

    val shouldIntercept = state.expandProgress > 0.05f || (interceptWhenFocused && state.focused)
    val tapMod = if (shouldIntercept) {
        Modifier.pointerInput(state) {
            detectTapGestures(onTap = { state.dismiss() })
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = effectiveAlpha))
            .then(tapMod)
            .semantics { testTag = COMPOSER_SCRIM_TAG },
    )
}

/** Asymptotic rubber-band curve for gentle overscroll and pull-to-dismiss feedback. */
internal fun rubberBandOffset(excessPx: Float, maxPx: Float): Float {
    if (excessPx <= 0f || maxPx <= 0f) return 0f
    return maxPx * (1f - 1f / (1f + excessPx / maxPx))
}

/**
 * Computes the full-height target for an expanded [AHComposerCard] so it fills the available
 * viewport between the top status/header safe area and the software keyboard (or navigation bar).
 */
internal fun computeComposerExpandedCardHeightPx(
    windowHeightPx: Int,
    topInsetPx: Int,
    bottomInsetPx: Int,
    topClearancePx: Int,
    bottomClearancePx: Int,
    minCardHeightPx: Int,
): Int {
    val maxAllowed = (windowHeightPx - topInsetPx - bottomInsetPx).coerceAtLeast(0)
    if (maxAllowed <= 0) return minCardHeightPx
    val available = windowHeightPx - topInsetPx - topClearancePx - bottomInsetPx - bottomClearancePx
    return available.coerceIn(minCardHeightPx.coerceAtMost(maxAllowed), maxAllowed)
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
    val composerFillHeight = LocalComposerFillHeight.current && !singleLine
    val effectiveMinLines = if (composerFillHeight) minLines else composerEffectiveMinLines(minLines, composerExpanded)
    val effectiveMaxLines = if (composerFillHeight) Int.MAX_VALUE else composerEffectiveMaxLines(maxLines, composerExpanded)
    val effectiveAlignment = if (composerExpanded || composerFillHeight) Alignment.TopStart else contentAlignment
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
        .then(if (composerFillHeight) Modifier.fillMaxHeight() else Modifier)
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
                    .then(if (composerFillHeight) Modifier.fillMaxHeight() else Modifier)
                    .padding(contentPadding),
                contentAlignment = effectiveAlignment,
            ) {
                if (state.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.secondaryForeground.copy(alpha = 0.72f),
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
    val trailingBadge: String? = null,
    val sectionHeader: String? = null,
    val enabled: Boolean = true,
    val selected: Boolean = false,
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
    val configuration = LocalConfiguration.current
    val latestExpanded by rememberUpdatedState(expanded)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    var lastOutsideDismissUptimeMs by remember { mutableLongStateOf(Long.MIN_VALUE) }

    BackHandler(enabled = expanded, onBack = onDismiss)

    Box(modifier = modifier) {
        // Intercept anchor taps that occur while the menu is open (or in the exact same
        // ACTION_DOWN frame as Popup's ACTION_OUTSIDE dismissal) so re-tapping the trigger button
        // cleanly toggles the menu closed instead of dismissing on DOWN and re-opening on UP.
        Box(
            modifier = Modifier.pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val dismissedThisPress = lastOutsideDismissUptimeMs != Long.MIN_VALUE &&
                        abs(down.uptimeMillis - lastOutsideDismissUptimeMs) <= 120L
                    if (latestExpanded || dismissedThisPress) {
                        lastOutsideDismissUptimeMs = Long.MIN_VALUE
                        if (latestExpanded) {
                            latestOnDismiss()
                        }
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            change.consume()
                            if (change.changedToUp() || !change.pressed) break
                        }
                    }
                }
            },
        ) {
            anchor()
        }

        if (expanded && items.isNotEmpty()) {
            val menuBg = if (colors.isDark) Color(0xFF232428) else Color(0xFFFFFFFF)
            val menuBorder = if (colors.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
            val menuShape = RoundedCornerShape(18.dp)
            val gapPx = with(density) { 8.dp.roundToPx() }
            val edgePx = with(density) { 12.dp.roundToPx() }
            val topSafePx = with(density) { 48.dp.roundToPx() }
            val imeBottomDp = with(density) { WindowInsets.ime.getBottom(density).toDp() }
            val maxMenuHeight = (configuration.screenHeightDp.dp - imeBottomDp - 96.dp)
                .coerceIn(220.dp, 400.dp)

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
                onDismissRequest = {
                    lastOutsideDismissUptimeMs = SystemClock.uptimeMillis()
                    latestOnDismiss()
                },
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
                        .widthIn(min = 220.dp, max = 288.dp)
                        .heightIn(max = maxMenuHeight)
                        .border(0.75.dp, menuBorder, menuShape),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 5.dp),
                    ) {
                        items.forEachIndexed { idx, item ->
                            val showDivider = idx > 0 && (item.dividerBefore || item.sectionHeader != null)
                            if (showDivider) {
                                HorizontalDivider(
                                    color = colors.hairline,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                                )
                            }
                            if (!item.sectionHeader.isNullOrBlank()) {
                                Text(
                                    text = item.sectionHeader,
                                    color = colors.secondaryForeground.copy(alpha = 0.76f),
                                    style = AskHumanTextStyles.caption2.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = if (idx == 0) 4.dp else 2.dp,
                                        bottom = 2.dp,
                                    ),
                                )
                            }
                            val itemAlpha = if (item.enabled) 1f else 0.42f
                            val itemMod = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 42.dp)
                                .clickable(
                                    enabled = item.enabled,
                                    role = Role.Button,
                                    onClick = {
                                        lastOutsideDismissUptimeMs = Long.MIN_VALUE
                                        latestOnDismiss()
                                        item.onClick()
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp)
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
                                if (!item.trailingBadge.isNullOrBlank()) {
                                    Text(
                                        text = item.trailingBadge,
                                        color = colors.secondaryForeground.copy(alpha = itemAlpha * 0.9f),
                                        style = AskHumanTextStyles.caption2.copy(
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        maxLines = 1,
                                    )
                                }
                                if (item.selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = (item.iconTint ?: item.labelColor ?: colors.accent).copy(alpha = itemAlpha),
                                        modifier = Modifier.size(18.dp),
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

/**
 * Flush bottom dock for composer bars: floats cleanly above the gesture/navigation bar when the
 * keyboard is closed (with a subtle vertical fade so scrolling content glides underneath), and
 * snaps seamlessly onto the top edge of the keyboard with zero dead gap when the IME opens.
 */
@Composable
fun AHComposerDock(
    modifier: Modifier = Modifier,
    applyImePadding: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val backdrop = LocalComposerBackdropState.current
    val backdropActive = backdrop != null && (backdrop.focused || backdrop.expandProgress > 0.001f)
    val focusFade by animateFloatAsState(
        targetValue = if (backdropActive) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else tween(180),
        label = "composer-dock-scrim-fade",
    )
    val dimAlpha = if (backdrop == null) {
        0f
    } else if (backdrop.expandProgress > 0.001f || backdrop.dismissFraction > 0.001f) {
        computeComposerScrimAlpha(
            focused = backdrop.focused,
            expandProgress = backdrop.expandProgress,
            dismissFraction = backdrop.dismissFraction,
            isDark = colors.isDark,
        )
    } else {
        (if (colors.isDark) 0.28f else 0.14f) * focusFade
    }
    val dockScrim = if (dimAlpha > 0.001f) {
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = dimAlpha),
            1f to Color.Black.copy(alpha = dimAlpha),
        )
    } else {
        Brush.verticalGradient(
            0f to colors.groupedBackground.copy(alpha = 0f),
            0.28f to colors.groupedBackground.copy(alpha = 0.88f),
            1f to colors.groupedBackground,
        )
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyImePadding) Modifier.imePadding() else Modifier)
            .background(dockScrim)
            .imeAwareNavigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/**
 * Floating two-state Grok Build–style composer surface:
 * - When [expanded] is `false` (and [leadingAction] or [trailingAction] is supplied), renders as a
 *   sleek `56.dp` single-row floating capsule pill (`[+]  Placeholder…  [↑]`) with zero grabber.
 * - When [expanded] is `true`, morphs smoothly into a floating `28.dp`-radius writing card with an
 *   interactive grabber handle (drag up or tap to expand to full writing height, drag down to
 *   shrink back or collapse/dismiss the keyboard), optional quiet context [header], optional
 *   [topContent] chips, a generous multi-line writing area, and a bottom action row.
 *
 * [inputContent], [leadingAction], and [trailingAction] stay mounted in fixed slots of a single
 * [Layout] across collapsed ↔ expanded transitions so `BasicTextField` never unmounts or drops IME
 * focus when morphing.
 */
@Composable
fun AHComposerCard(
    focused: Boolean,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    showHandle: Boolean = expanded,
    onCollapse: (() -> Unit)? = null,
    header: (@Composable ColumnScope.() -> Unit)? = null,
    topContent: (@Composable ColumnScope.() -> Unit)? = null,
    leadingAction: (@Composable () -> Unit)? = null,
    middleActions: (@Composable RowScope.() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null,
    bottomActions: (@Composable RowScope.() -> Unit)? = null,
    inputContent: @Composable () -> Unit,
) {
    val colors = AskHumanTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val latestOnCollapse by rememberUpdatedState(onCollapse)
    val shape = RoundedCornerShape(28.dp)

    val targetSurface = when {
        colors.isDark && !expanded -> Color(0xFF222225)
        colors.isDark -> Color(0xFF1D1D20)
        else -> colors.surface
    }
    val surfaceColor by animateColorAsState(
        targetValue = targetSurface,
        animationSpec = if (reduceMotion) snap() else tween(160),
        label = "composer-card-surface",
    )
    val unfocusedBorder = if (colors.isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)
    val focusedBorder = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.15f)
    val borderColor by animateColorAsState(
        targetValue = if (focused) focusedBorder else unfocusedBorder,
        animationSpec = if (reduceMotion) snap() else tween(150),
        label = "composer-card-border",
    )
    val coroutineScope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val windowContainerHeightPx = LocalWindowInfo.current.containerSize.height
    val windowHeightPx = if (windowContainerHeightPx > 0) {
        windowContainerHeightPx
    } else {
        with(density) { configuration.screenHeightDp.dp.roundToPx() }
    }
    val topInsetPx = maxOf(
        WindowInsets.statusBars.getTop(density),
        WindowInsets.displayCutout.getTop(density),
    )
    val bottomInsetPx = maxOf(
        WindowInsets.ime.getBottom(density),
        WindowInsets.navigationBars.getBottom(density),
    )
    val topClearancePx = with(density) { COMPOSER_EXPANDED_TOP_CLEARANCE.roundToPx() }
    val bottomClearancePx = with(density) { COMPOSER_EXPANDED_BOTTOM_CLEARANCE.roundToPx() }
    val minCardHeightPx = with(density) { COMPOSER_EXPANDED_MIN_CARD_HEIGHT.roundToPx() }
    val minExpandedInputPx = with(density) { COMPOSER_EXPANDED_INPUT_MIN_HEIGHT.roundToPx() }
    val maxExpandedCardHeightPx = computeComposerExpandedCardHeightPx(
        windowHeightPx = windowHeightPx,
        topInsetPx = topInsetPx,
        bottomInsetPx = bottomInsetPx,
        topClearancePx = topClearancePx,
        bottomClearancePx = bottomClearancePx,
        minCardHeightPx = minCardHeightPx,
    )

    var sheetExpanded by remember { mutableStateOf(false) }
    var isDraggingHandle by remember { mutableStateOf(false) }
    val expandProgress = remember { Animatable(0f) }
    val dismissOffsetPx = remember { Animatable(0f) }
    var lastNaturalInputHeightPx by remember { mutableIntStateOf(0) }
    var lastFullInputHeightPx by remember { mutableIntStateOf(0) }
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(expanded) {
        if (!expanded) {
            sheetExpanded = false
            isDraggingHandle = false
            expandProgress.snapTo(0f)
            dismissOffsetPx.snapTo(0f)
        }
    }

    val latestSheetExpanded by rememberUpdatedState(sheetExpanded)
    val expandThresholdPx = with(density) { COMPOSER_EXPAND_DRAG_THRESHOLD.toPx() }
    val dismissThresholdPx = with(density) { COMPOSER_DISMISS_DRAG_THRESHOLD.toPx() }
    val pullThroughDismissThresholdPx = with(density) { COMPOSER_PULL_THROUGH_DISMISS_THRESHOLD.toPx() }
    val flingVelocityPx = with(density) { COMPOSER_FLING_VELOCITY_THRESHOLD.toPx() }
    val overscrollMaxPx = with(density) { COMPOSER_OVERSCROLL_MAX.toPx() }
    val dismissOffsetMaxPx = with(density) { COMPOSER_DISMISS_OFFSET_MAX.toPx() }
    val minTravelPx = with(density) { 160.dp.roundToPx() }

    val expandLabel = stringResource(R.string.expand)
    val collapseLabel = stringResource(R.string.collapse)
    val expandedLabel = stringResource(R.string.expanded)
    val collapsedLabel = stringResource(R.string.collapsed)

    fun animateSheetExpanded(
        next: Boolean,
        hapticOnChange: Boolean,
        releaseVelocityYPx: Float = 0f,
    ) {
        val changed = next != latestSheetExpanded
        sheetExpanded = next
        if (changed && hapticOnChange) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        val target = if (next) 1f else 0f
        val travelPx = (lastFullInputHeightPx - lastNaturalInputHeightPx)
            .coerceAtLeast(minTravelPx)
            .toFloat()
        val progressVelocity = (-releaseVelocityYPx / travelPx).coerceIn(-8f, 8f)
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (reduceMotion) {
                dismissOffsetPx.snapTo(0f)
                expandProgress.snapTo(target)
            } else {
                launch(start = CoroutineStart.UNDISPATCHED) {
                    dismissOffsetPx.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f),
                    )
                }
                expandProgress.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.80f, stiffness = 380f),
                    initialVelocity = progressVelocity,
                )
            }
        }
    }

    val hasSplitActions = leadingAction != null || trailingAction != null || middleActions != null
    val isCollapsedPill = !expanded && hasSplitActions
    val fillExpandedHeight by remember {
        derivedStateOf { expandProgress.value > 0.001f }
    }
    val useContentSizeAnimation = !reduceMotion && !isDraggingHandle && !fillExpandedHeight && !expandProgress.isRunning
    val sizeAnimModifier = if (useContentSizeAnimation) {
        Modifier.animateContentSize(
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
        )
    } else {
        Modifier
    }

    val backdrop = LocalComposerBackdropState.current
    if (backdrop != null && showHandle) {
        LaunchedEffect(backdrop, focused, isCollapsedPill) {
            backdrop.focused = focused && !isCollapsedPill
        }
        LaunchedEffect(backdrop, dismissOffsetMaxPx) {
            snapshotFlow { expandProgress.value to dismissOffsetPx.value }.collect { (progress, dismissPx) ->
                backdrop.expandProgress = progress.coerceIn(0f, 1f)
                backdrop.dismissFraction = if (dismissOffsetMaxPx > 0f) {
                    (dismissPx / dismissOffsetMaxPx).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
        }
        DisposableEffect(backdrop) {
            backdrop.onDismissRequest = {
                sheetExpanded = false
                isDraggingHandle = false
                coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    dismissOffsetPx.snapTo(0f)
                    if (reduceMotion) {
                        expandProgress.snapTo(0f)
                    } else {
                        expandProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 440f),
                        )
                    }
                }
                val custom = latestOnCollapse
                if (custom != null) {
                    custom()
                } else {
                    keyboard?.hide()
                    focusManager.clearFocus(force = false)
                }
            }
            onDispose {
                backdrop.focused = false
                backdrop.expandProgress = 0f
                backdrop.dismissFraction = 0f
                backdrop.onDismissRequest = null
            }
        }
    }

    CompositionLocalProvider(
        LocalComposerExpanded provides (sheetExpanded || fillExpandedHeight),
        LocalComposerFillHeight provides (!isCollapsedPill && fillExpandedHeight),
    ) {
        Layout(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val downOffset = dismissOffsetPx.value
                    translationY = downOffset
                    if (downOffset > 0f && dismissOffsetMaxPx > 0f) {
                        alpha = 1f - (downOffset / dismissOffsetMaxPx).coerceIn(0f, 1f) * 0.12f
                    }
                }
                .shadow(
                    elevation = if (colors.isDark) 10.dp else 6.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (colors.isDark) 0.46f else 0.08f),
                    spotColor = Color.Black.copy(alpha = if (colors.isDark) 0.50f else 0.12f),
                )
                .clip(shape)
                .background(surfaceColor, shape)
                .border(width = 0.75.dp, color = borderColor, shape = shape)
                .then(sizeAnimModifier),
            content = {
                // Fixed persistent slots: input / leading / trailing NEVER leave composition on morph.
                Box(
                    modifier = Modifier.layoutId("input"),
                    propagateMinConstraints = true,
                ) {
                    inputContent()
                }
                if (leadingAction != null) {
                    Box(modifier = Modifier.layoutId("leading")) {
                        leadingAction()
                    }
                }
                if (trailingAction != null) {
                    Box(modifier = Modifier.layoutId("trailing")) {
                        trailingAction()
                    }
                }

                // Expanded-only slots.
                if (!isCollapsedPill) {
                    if (showHandle) {
                        Box(
                            modifier = Modifier
                                .layoutId("handle")
                                .fillMaxWidth()
                                .height(32.dp)
                                .onGloballyPositioned { handleCoords = it }
                                .pointerInput(expandThresholdPx, dismissThresholdPx, pullThroughDismissThresholdPx, flingVelocityPx) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val startRootY = handleCoords?.localToRoot(down.position)?.y ?: down.position.y
                                        val startExpanded = latestSheetExpanded
                                        val startProgress = expandProgress.value.coerceIn(0f, 1f)
                                        val velocityTracker = VelocityTracker()
                                        velocityTracker.addPosition(down.uptimeMillis, Offset(0f, startRootY))
                                        var lastMoveUptimeMs = down.uptimeMillis
                                        var totalDragY = 0f
                                        var lastDownExcessPx = 0f
                                        var crossedDismissDetent = false
                                        var dragged = false
                                        val touchSlop = viewConfiguration.touchSlop
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == down.id }
                                                    ?: event.changes.firstOrNull()
                                                    ?: break
                                                val currentRootY = handleCoords?.localToRoot(change.position)?.y
                                                    ?: change.position.y
                                                totalDragY = currentRootY - startRootY

                                                if (change.changedToUp() || !change.pressed) {
                                                    // Do not add the stationary UP sample (Lsq2 overshoots and can
                                                    // invert velocity when the final sample repeats the last move).
                                                    val velocityY = if (change.uptimeMillis - lastMoveUptimeMs > 80L) {
                                                        0f
                                                    } else {
                                                        velocityTracker.calculateVelocity().y
                                                    }
                                                    if (dragged) {
                                                        val next = composerExpandedAfterInteractiveDrag(
                                                            startExpanded = startExpanded,
                                                            progress = expandProgress.value,
                                                            dragYPx = totalDragY,
                                                            velocityYPx = velocityY,
                                                            thresholdPx = expandThresholdPx,
                                                            flingVelocityPx = flingVelocityPx,
                                                        )
                                                        val dismiss = shouldDismissComposerAfterDrag(
                                                            startExpanded = startExpanded,
                                                            nextExpanded = next,
                                                            dragYPx = totalDragY,
                                                            velocityYPx = velocityY,
                                                            dismissThresholdPx = dismissThresholdPx,
                                                            flingVelocityPx = flingVelocityPx,
                                                            downExcessPx = lastDownExcessPx,
                                                            pullThroughDismissThresholdPx = pullThroughDismissThresholdPx,
                                                        )
                                                        isDraggingHandle = false
                                                        if (dismiss) {
                                                            sheetExpanded = false
                                                            coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                                dismissOffsetPx.snapTo(0f)
                                                                expandProgress.snapTo(0f)
                                                            }
                                                            if (!crossedDismissDetent) {
                                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                            val custom = latestOnCollapse
                                                            if (custom != null) {
                                                                custom()
                                                            } else {
                                                                keyboard?.hide()
                                                                focusManager.clearFocus(force = false)
                                                            }
                                                        } else {
                                                            animateSheetExpanded(
                                                                next = next,
                                                                hapticOnChange = next != startExpanded,
                                                                releaseVelocityYPx = velocityY,
                                                            )
                                                        }
                                                    } else {
                                                        animateSheetExpanded(!startExpanded, hapticOnChange = true)
                                                    }
                                                    break
                                                }

                                                velocityTracker.addPosition(change.uptimeMillis, Offset(0f, currentRootY))
                                                lastMoveUptimeMs = change.uptimeMillis

                                                if (!dragged && abs(totalDragY) >= touchSlop) {
                                                    dragged = true
                                                    isDraggingHandle = true
                                                }
                                                if (dragged) {
                                                    change.consume()
                                                    val travelPx = (lastFullInputHeightPx - lastNaturalInputHeightPx)
                                                        .coerceAtLeast(minTravelPx)
                                                        .toFloat()
                                                    val rawProgress = startProgress + (-totalDragY / travelPx)
                                                    val clampedProgress = when {
                                                        rawProgress > 1f -> {
                                                            val excessPx = (rawProgress - 1f) * travelPx * 0.55f
                                                            1f + rubberBandOffset(excessPx, overscrollMaxPx) / overscrollMaxPx
                                                        }
                                                        rawProgress < 0f -> 0f
                                                        else -> rawProgress
                                                    }
                                                    val downExcessPx = if (rawProgress < 0f) {
                                                        -rawProgress * travelPx
                                                    } else {
                                                        0f
                                                    }
                                                    lastDownExcessPx = downExcessPx
                                                    val activeDismissThreshold = if (startExpanded) {
                                                        pullThroughDismissThresholdPx
                                                    } else {
                                                        dismissThresholdPx
                                                    }
                                                    if (!crossedDismissDetent && downExcessPx >= activeDismissThreshold) {
                                                        crossedDismissDetent = true
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (crossedDismissDetent && downExcessPx < activeDismissThreshold * 0.80f) {
                                                        crossedDismissDetent = false
                                                    }
                                                    val targetDismissPx = rubberBandOffset(downExcessPx * 0.72f, dismissOffsetMaxPx)
                                                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                        expandProgress.snapTo(clampedProgress)
                                                        dismissOffsetPx.snapTo(targetDismissPx)
                                                    }
                                                }
                                            }
                                        } finally {
                                            if (isDraggingHandle) {
                                                isDraggingHandle = false
                                                animateSheetExpanded(latestSheetExpanded, hapticOnChange = false)
                                            }
                                        }
                                    }
                                }
                                .semantics {
                                    testTag = COMPOSER_GRABBER_TAG
                                    role = Role.Button
                                    contentDescription = if (sheetExpanded) collapseLabel else expandLabel
                                    stateDescription = if (sheetExpanded) expandedLabel else collapsedLabel
                                    onClick {
                                        animateSheetExpanded(!latestSheetExpanded, hapticOnChange = true)
                                        true
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            val handleAlpha = if (isDraggingHandle) {
                                if (colors.isDark) 0.40f else 0.34f
                            } else {
                                if (colors.isDark) 0.22f else 0.18f
                            }
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .size(width = if (isDraggingHandle) 42.dp else 36.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (colors.isDark) Color.White.copy(alpha = handleAlpha)
                                        else Color.Black.copy(alpha = handleAlpha),
                                    ),
                            )
                        }
                    }
                    if (header != null) {
                        Column(
                            modifier = Modifier
                                .layoutId("header")
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = if (showHandle) 2.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            content = header,
                        )
                    }
                    if (topContent != null) {
                        Column(
                            modifier = Modifier
                                .layoutId("top")
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, top = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            content = topContent,
                        )
                    }
                    if (middleActions != null) {
                        Row(
                            modifier = Modifier.layoutId("middle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            content = middleActions,
                        )
                    }
                    if (!hasSplitActions && bottomActions != null) {
                        Row(
                            modifier = Modifier
                                .layoutId("bottom")
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            content = bottomActions,
                        )
                    }
                }
            },
        ) { measurables, constraints ->
            val fullW = constraints.maxWidth
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val fullWConstraints = loose.copy(minWidth = fullW, maxWidth = fullW)

            val inputM = measurables.firstOrNull { it.layoutId == "input" }
            val leadingM = measurables.firstOrNull { it.layoutId == "leading" }
            val trailingM = measurables.firstOrNull { it.layoutId == "trailing" }

            if (isCollapsedPill) {
                val edgePad = 9.dp.roundToPx()
                val gap = 6.dp.roundToPx()
                val minPillH = 56.dp.roundToPx()
                val leadingP = leadingM?.measure(loose)
                val trailingP = trailingM?.measure(loose)
                val leftInset = if (leadingP != null) edgePad + leadingP.width + gap else 0
                val rightInset = if (trailingP != null) edgePad + trailingP.width + gap else edgePad
                val inputMaxW = (fullW - leftInset - rightInset).coerceAtLeast(0)
                val inputMinH = minPillH.coerceAtMost(constraints.maxHeight)
                val inputP = inputM?.measure(
                    loose.copy(
                        minWidth = inputMaxW,
                        maxWidth = inputMaxW,
                        minHeight = inputMinH,
                    ),
                )
                val totalH = maxOf(
                    minPillH,
                    leadingP?.height ?: 0,
                    trailingP?.height ?: 0,
                    inputP?.height ?: 0,
                )
                layout(fullW, totalH) {
                    leadingP?.placeRelative(edgePad, (totalH - leadingP.height) / 2)
                    inputP?.placeRelative(leftInset, (totalH - inputP.height) / 2)
                    trailingP?.placeRelative(fullW - edgePad - trailingP.width, (totalH - trailingP.height) / 2)
                }
            } else {
                val handleP = measurables.firstOrNull { it.layoutId == "handle" }?.measure(fullWConstraints)
                val headerP = measurables.firstOrNull { it.layoutId == "header" }?.measure(fullWConstraints)
                val topP = measurables.firstOrNull { it.layoutId == "top" }?.measure(fullWConstraints)

                val rowSidePad = 10.dp.roundToPx()
                val rowBottomPad = 10.dp.roundToPx()
                val rowGap = 8.dp.roundToPx()

                val leadingP = if (hasSplitActions) leadingM?.measure(loose) else null
                val trailingP = if (hasSplitActions) trailingM?.measure(loose) else null
                val middleLeft = rowSidePad + (leadingP?.let { it.width + rowGap } ?: 0)
                val middleRight = rowSidePad + (trailingP?.let { it.width + rowGap } ?: 0)
                val middleMaxW = (fullW - middleLeft - middleRight).coerceAtLeast(0)
                val middleP = if (hasSplitActions) {
                    measurables.firstOrNull { it.layoutId == "middle" }
                        ?.measure(loose.copy(minWidth = 0, maxWidth = middleMaxW))
                } else {
                    null
                }
                val actionRowH = maxOf(leadingP?.height ?: 0, middleP?.height ?: 0, trailingP?.height ?: 0)
                val splitBottomH = if (actionRowH > 0) actionRowH + rowBottomPad else 0
                val legacyBottomP = if (!hasSplitActions) {
                    measurables.firstOrNull { it.layoutId == "bottom" }?.measure(fullWConstraints)
                } else {
                    null
                }

                val chromeH = (handleP?.height ?: 0) +
                    (headerP?.height ?: 0) +
                    (topP?.height ?: 0) +
                    splitBottomH +
                    (legacyBottomP?.height ?: 0)

                val maxConstraintH = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight
                } else {
                    maxExpandedCardHeightPx
                }
                val maxExpandedCardH = minOf(maxExpandedCardHeightPx, maxConstraintH)
                val maxRemainingH = (maxConstraintH - chromeH).coerceAtLeast(0)
                val fullInputH = (maxExpandedCardH - chromeH)
                    .coerceAtLeast(minExpandedInputPx.coerceAtMost(maxRemainingH))
                    .coerceAtMost(maxRemainingH)

                val progress = expandProgress.value
                val inputP = if (progress <= 0.001f) {
                    val naturalP = inputM?.measure(
                        fullWConstraints.copy(maxHeight = maxRemainingH.coerceAtLeast(0)),
                    )
                    val naturalH = naturalP?.height ?: 0
                    lastNaturalInputHeightPx = naturalH
                    lastFullInputHeightPx = fullInputH.coerceAtLeast(naturalH)
                    naturalP
                } else {
                    val baseH = lastNaturalInputHeightPx.coerceIn(0, fullInputH)
                    lastFullInputHeightPx = fullInputH.coerceAtLeast(baseH)
                    val targetInputH = if (progress <= 1f) {
                        (baseH + (fullInputH - baseH) * progress).roundToInt()
                    } else {
                        val overPx = ((progress - 1f) * overscrollMaxPx).roundToInt()
                        (fullInputH + overPx).coerceAtMost(maxRemainingH.coerceAtLeast(fullInputH))
                    }.coerceIn(baseH, maxRemainingH.coerceAtLeast(baseH))
                    inputM?.measure(
                        fullWConstraints.copy(
                            minHeight = targetInputH,
                            maxHeight = targetInputH,
                        ),
                    )
                }

                val totalH = chromeH + (inputP?.height ?: 0)

                layout(fullW, totalH) {
                    var y = 0
                    handleP?.let {
                        it.placeRelative(0, y)
                        y += it.height
                    }
                    headerP?.let {
                        it.placeRelative(0, y)
                        y += it.height
                    }
                    topP?.let {
                        it.placeRelative(0, y)
                        y += it.height
                    }
                    inputP?.let {
                        it.placeRelative(0, y)
                        y += it.height
                    }
                    if (actionRowH > 0) {
                        leadingP?.placeRelative(rowSidePad, y + (actionRowH - leadingP.height) / 2)
                        middleP?.placeRelative(middleLeft, y + (actionRowH - middleP.height) / 2)
                        trailingP?.placeRelative(fullW - rowSidePad - trailingP.width, y + (actionRowH - trailingP.height) / 2)
                    }
                    legacyBottomP?.placeRelative(0, y)
                }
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
    activeTint: Color = AskHumanTheme.colors.accent,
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
        active -> activeTint.copy(alpha = 0.18f)
        colors.isDark -> Color.White.copy(alpha = 0.09f)
        else -> Color.Black.copy(alpha = 0.06f)
    }
    val tint = when {
        !enabled -> colors.secondaryForeground.copy(alpha = 0.40f)
        active -> activeTint
        else -> colors.heading.copy(alpha = 0.88f)
    }

    Box(
        modifier = modifier
            .size(38.dp)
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
        colors.isDark -> Color.White.copy(alpha = 0.09f)
        else -> Color.Black.copy(alpha = 0.06f)
    }
    val iconTint = when {
        sending || enabled -> Color.White
        colors.isDark -> Color.White.copy(alpha = 0.34f)
        else -> Color.Black.copy(alpha = 0.28f)
    }

    Box(
        modifier = modifier
            .size(38.dp)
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
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/**
 * Quiet context label used inside [AHComposerCard] (Mac, Workspace, Model, Permission).
 * Text plus an optional chevron, without a filled capsule, matching Grok Build's inline selectors.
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
    val fg = (tint ?: if (accent) colors.heading.copy(alpha = 0.90f) else colors.secondaryForeground).copy(alpha = alpha)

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
            style = AskHumanTextStyles.subheadline.copy(fontWeight = FontWeight.Normal),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 172.dp),
        )
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = colors.secondaryForeground.copy(alpha = alpha * 0.85f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
