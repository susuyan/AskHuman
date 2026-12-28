package com.naituw.humaninloop.webview

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.HighlightAlt
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.naituw.humaninloop.design.R as DesignR
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private const val HTML_SANDBOX_TAG = "AskHumanHtmlSandbox"
internal val AnnotationPurpleLight = Color(0xFFAF52DE)
internal val AnnotationPurpleDark = Color(0xFFBF5AF2)

private data class HtmlEditorState(
    val id: String = UUID.randomUUID().toString(),
    val isNew: Boolean,
    val number: Int,
    val payload: HtmlAnnotationKind,
    val viewport: HtmlViewport?,
    val initialNote: String,
    val anchor: HtmlAnchorRect,
)

private data class HtmlHintBannerState(
    val code: String,
    val fallback: HtmlTextFallback?,
)

/**
 * Sandboxed offline HTML viewer and 4-tool interactive annotation workspace (`Browse`, `Element`,
 * `Area`, `Text`), mirroring iOS `HtmlAnnotationWorkspaceView` + `AnnotatableHtmlWebView`.
 *
 * Serves documents from the virtual origin `https://sandbox.askhuman.invalid/doc/<token>` with a strict
 * offline CSP header, applies [HtmlPageLook] (all 35+ CSS theme variables), injects `annotator.js`
 * with a fresh per-load nonce, supports `Find-in-HTML` via [findController], and coordinates a
 * keyboard-avoidant [HtmlAnnotationNoteCard] with automatic WebView scroll avoidance.
 */
@Composable
fun HtmlSandboxViewer(
    source: String,
    modifier: Modifier = Modifier,
    look: HtmlPageLook = HtmlPageLook.Paper,
    darkTheme: Boolean = isSystemInDarkTheme(),
    allowsAnnotations: Boolean = false,
    entries: List<HtmlAnnotationEntry> = emptyList(),
    canAddAnnotation: Boolean = true,
    initialTool: HtmlAnnotationTool = HtmlAnnotationTool.Browse,
    initialSelectionJson: String? = null,
    findController: WebFindController? = null,
    onAddAnnotation: (payload: HtmlAnnotationKind, viewport: HtmlViewport?, note: String?) -> Unit = { _, _, _ -> },
    onUpdateAnnotationNote: (number: Int, note: String?) -> Unit = { _, _ -> },
    onDeleteAnnotation: (number: Int) -> Unit = {},
    onLinkClick: (url: String, target: WebLinkTarget) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val imeBottomDp = with(density) { imeBottomPx.toDp().value }
    val fontScale = density.fontScale

    var tool by remember(allowsAnnotations, initialTool) {
        mutableStateOf(if (allowsAnnotations) initialTool else HtmlAnnotationTool.Browse)
    }
    var editor by remember { mutableStateOf<HtmlEditorState?>(null) }
    var hintBanner by remember { mutableStateOf<HtmlHintBannerState?>(null) }
    var noteCardHeightDp by remember { mutableIntStateOf(140) }
    var pendingInitialSelection by remember(source) { mutableStateOf(initialSelectionJson) }

    val latestEntries by rememberUpdatedState(entries)
    val latestAllows by rememberUpdatedState(allowsAnnotations)
    val latestCanAdd by rememberUpdatedState(canAddAnnotation)
    val latestOnAdd by rememberUpdatedState(onAddAnnotation)
    val latestOnUpdate by rememberUpdatedState(onUpdateAnnotationNote)
    val latestOnDelete by rememberUpdatedState(onDeleteAnnotation)
    val latestOnLink by rememberUpdatedState(onLinkClick)

    val enableAnnotator = allowsAnnotations || entries.isNotEmpty()
    val effectiveDark = look.fixedDark ?: darkTheme
    val activeNumber = editor?.takeIf { !it.isNew }?.number
    val draftKindAndRect = editor?.takeIf { it.isNew }?.let { ed ->
        ed.payload.docRect?.let { rect -> ed.payload.kindName to rect }
    }

    val handleSandboxEvent: (HtmlSandboxEvent) -> Unit = remember {
        handle@{ event ->
            if (editor != null && latestAllows) return@handle
            when (event) {
                is HtmlSandboxEvent.Ready -> Unit
                is HtmlSandboxEvent.PickElement -> {
                    if (latestAllows) {
                        hintBanner = null
                        val existing = latestEntries.firstOrNull { entry ->
                            val payload = entry.payload
                            payload is HtmlAnnotationKind.Element && payload.selector == event.selector
                        }
                        if (existing != null) {
                            editor = HtmlEditorState(
                                isNew = false,
                                number = existing.number,
                                payload = existing.payload,
                                viewport = null,
                                initialNote = existing.note.orEmpty(),
                                anchor = event.anchor,
                            )
                        } else if (latestCanAdd) {
                            editor = HtmlEditorState(
                                isNew = true,
                                number = latestEntries.size + 1,
                                payload = HtmlAnnotationKind.Element(
                                    label = event.label,
                                    selector = event.selector,
                                    htmlSnippet = event.htmlSnippet,
                                    bbox = event.bbox,
                                ),
                                viewport = event.viewport,
                                initialNote = "",
                                anchor = event.anchor,
                            )
                        }
                    }
                }

                is HtmlSandboxEvent.PickArea -> {
                    if (latestAllows && latestCanAdd) {
                        hintBanner = null
                        editor = HtmlEditorState(
                            isNew = true,
                            number = latestEntries.size + 1,
                            payload = HtmlAnnotationKind.Area(
                                bbox = event.bbox,
                                container = event.container,
                                elements = event.elements,
                                totalElements = event.totalElements,
                            ),
                            viewport = event.viewport,
                            initialNote = "",
                            anchor = event.anchor,
                        )
                    }
                }

                is HtmlSandboxEvent.PickText -> {
                    if (latestAllows && latestCanAdd) {
                        hintBanner = null
                        editor = HtmlEditorState(
                            isNew = true,
                            number = latestEntries.size + 1,
                            payload = HtmlAnnotationKind.Text(
                                quote = event.quote,
                                prefix = event.prefix,
                                suffix = event.suffix,
                                label = event.label,
                                selector = event.selector,
                                bbox = event.bbox,
                            ),
                            viewport = event.viewport,
                            initialNote = "",
                            anchor = event.anchor,
                        )
                    }
                }

                is HtmlSandboxEvent.BadgeClick -> {
                    val existing = latestEntries.firstOrNull { it.number == event.number }
                    if (existing != null) {
                        hintBanner = null
                        editor = HtmlEditorState(
                            isNew = false,
                            number = existing.number,
                            payload = existing.payload,
                            viewport = null,
                            initialNote = existing.note.orEmpty(),
                            anchor = event.anchor,
                        )
                    }
                }

                is HtmlSandboxEvent.Hint -> {
                    if (latestAllows) {
                        hintBanner = HtmlHintBannerState(event.code, event.fallback)
                    }
                }
            }
        }
    }

    val bridgeHost = remember(context) {
        HtmlSandboxBridgeHost(
            context = context.applicationContext,
            findController = findController,
            onEvent = handleSandboxEvent,
            onLink = { url ->
                val target = WebLinkPolicy.classify(url)
                if (target !is WebLinkTarget.Ignored) {
                    latestOnLink(url, target)
                }
            },
        )
    }

    DisposableEffect(bridgeHost) {
        onDispose { bridgeHost.dispose() }
    }

    val revealRect = editor?.payload?.docRect
    val revealId = editor?.id
    val bottomClearanceDp = when {
        editor != null -> imeBottomDp + noteCardHeightDp + 36f
        enableAnnotator && allowsAnnotations -> 84f
        else -> 0f
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                bridgeHost.createWebView(ctx)
            },
            update = { view ->
                bridgeHost.update(
                    view = view,
                    source = source,
                    look = look,
                    dark = effectiveDark,
                    fontSizePx = (17.0 * fontScale),
                    enableAnnotator = enableAnnotator,
                    tool = if (allowsAnnotations) tool else HtmlAnnotationTool.Browse,
                    readonly = !allowsAnnotations,
                    isEditing = editor != null,
                    canAdd = canAddAnnotation,
                    initialSelectionJson = pendingInitialSelection?.also { pendingInitialSelection = null },
                    entries = entries,
                    activeNumber = activeNumber,
                    draft = draftKindAndRect,
                    bottomClearanceDp = bottomClearanceDp,
                    revealId = revealId,
                    revealRect = revealRect,
                )
            },
            onRelease = { view ->
                bridgeHost.releaseWebView(view)
            },
        )

        // Top hint banner when user tries text-drag on a canvas/button.
        AnimatedVisibility(
            visible = hintBanner != null && allowsAnnotations,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            val hint = hintBanner ?: return@AnimatedVisibility
            Surface(
                shape = RoundedCornerShape(12.dp),
                tonalElevation = 4.dp,
                shadowElevation = 4.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (hint.code == "non_selectable_canvas") {
                            stringResource(DesignR.string.html_annotate_hintcanvas)
                        } else {
                            stringResource(DesignR.string.html_annotate_hintbutton)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hint.fallback != null && latestCanAdd) {
                        OutlinedButton(
                            onClick = {
                                val fb = hint.fallback
                                hintBanner = null
                                editor = HtmlEditorState(
                                    isNew = true,
                                    number = latestEntries.size + 1,
                                    payload = HtmlAnnotationKind.Text(
                                        quote = fb.quote,
                                        prefix = null,
                                        suffix = null,
                                        label = fb.label,
                                        selector = fb.selector,
                                        bbox = fb.bbox,
                                    ),
                                    viewport = fb.viewport,
                                    initialNote = "",
                                    anchor = fb.anchor,
                                )
                            },
                        ) {
                            Text(
                                stringResource(DesignR.string.html_annotate_uselabel),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            hintBanner = null
                            tool = HtmlAnnotationTool.Element
                        },
                    ) {
                        Text(
                            HtmlAnnotationTool.Element.localizedLabel(),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }

        // Bottom keyboard-avoidant note card OR 4-tool floating dock.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val activeEditor = editor
            if (activeEditor != null) {
                HtmlAnnotationNoteCard(
                    number = activeEditor.number,
                    payload = activeEditor.payload,
                    initialNote = activeEditor.initialNote,
                    readonly = !allowsAnnotations,
                    isExisting = !activeEditor.isNew,
                    darkTheme = darkTheme,
                    onSave = { text ->
                        val trimmed = text.trim()
                        if (activeEditor.isNew) {
                            latestOnAdd(
                                activeEditor.payload,
                                activeEditor.viewport,
                                trimmed.ifEmpty { null },
                            )
                        } else {
                            latestOnUpdate(
                                activeEditor.number,
                                trimmed.ifEmpty { null },
                            )
                        }
                        editor = null
                    },
                    onDelete = {
                        if (!activeEditor.isNew) {
                            latestOnDelete(activeEditor.number)
                        }
                        editor = null
                    },
                    onCancel = { editor = null },
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .onSizeChanged { sz ->
                            val dp = with(density) { sz.height.toDp().value.toInt() }
                            if (dp > 40) noteCardHeightDp = dp
                        },
                )
            } else if (allowsAnnotations) {
                HtmlAnnotationDock(
                    selectedTool = tool,
                    onSelectTool = { tool = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

/**
 * Floating 4-segment monochrome annotation tool dock (`Browse`, `Element`, `Area`, `Text`).
 */
@Composable
fun HtmlAnnotationDock(
    selectedTool: HtmlAnnotationTool,
    onSelectTool: (HtmlAnnotationTool) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HtmlAnnotationTool.entries.forEach { item ->
                val selected = item == selectedTool
                val icon: ImageVector = when (item) {
                    HtmlAnnotationTool.Browse -> Icons.Outlined.TouchApp
                    HtmlAnnotationTool.Element -> Icons.Outlined.HighlightAlt
                    HtmlAnnotationTool.Area -> Icons.Outlined.CropFree
                    HtmlAnnotationTool.Text -> Icons.Outlined.TextFields
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                            else Color.Transparent,
                        )
                        .clickable { onSelectTool(item) }
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = item.localizedLabel(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Keyboard-docked note card for editing or viewing an HTML Element, Area, or Text annotation.
 *
 * Text annotations require a non-empty note; Element and Area notes are optional.
 */
@Composable
fun HtmlAnnotationNoteCard(
    number: Int,
    payload: HtmlAnnotationKind,
    initialNote: String,
    readonly: Boolean,
    isExisting: Boolean,
    darkTheme: Boolean = isSystemInDarkTheme(),
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var noteText by remember(number, payload) { mutableStateOf(initialNote) }
    val focusRequester = remember { FocusRequester() }
    val requiresNote = payload is HtmlAnnotationKind.Text
    val canSave = !requiresNote || noteText.trim().isNotEmpty()
    val purple = if (darkTheme) AnnotationPurpleDark else AnnotationPurpleLight

    val titleText = when (payload) {
        is HtmlAnnotationKind.Element -> payload.label
        is HtmlAnnotationKind.Area -> {
            if (payload.elements.isEmpty()) {
                stringResource(R.string.webview_html_area_dimensions, payload.bbox.w, payload.bbox.h)
            } else {
                val names = payload.elements.take(2).joinToString(", ") { it.label }
                stringResource(R.string.webview_html_area_elements, payload.totalElements, names)
            }
        }

        is HtmlAnnotationKind.Text -> "\u201c${payload.quote}\u201d"
    }

    val subtitleText = when (payload) {
        is HtmlAnnotationKind.Element -> payload.selector
        is HtmlAnnotationKind.Area -> payload.container
        is HtmlAnnotationKind.Text -> payload.selector
    }

    LaunchedEffect(readonly, number) {
        if (!readonly) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(purple),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = number.toString(),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitleText.isNullOrEmpty()) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (readonly) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(DesignR.string.close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (readonly) {
                if (noteText.isNotEmpty()) {
                    Text(
                        text = noteText,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        text = stringResource(DesignR.string.html_annotate_nonote),
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { updated ->
                        noteText = if (updated.length > WebAnnotationLimits.MAX_NOTE_CHARS) {
                            updated.take(WebAnnotationLimits.MAX_NOTE_CHARS)
                        } else {
                            updated
                        }
                    },
                    placeholder = {
                        Text(
                            if (requiresNote) {
                                stringResource(DesignR.string.write_your_question_or_comment)
                            } else {
                                stringResource(DesignR.string.html_annotate_optionalplaceholder)
                            },
                        )
                    },
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isExisting) {
                        TextButton(onClick = onDelete) {
                            Text(stringResource(DesignR.string.delete), color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onCancel) {
                        Text(stringResource(DesignR.string.cancel))
                    }
                    Button(
                        onClick = { onSave(noteText) },
                        enabled = canSave,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = purple,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(stringResource(DesignR.string.done))
                    }
                }
            }
        }
    }
}

/**
 * Coordinates the sandboxed HTML WebView, virtual `https://sandbox.askhuman.invalid/` serving, nonce
 * authentication for `annotator.js`, Find-in-HTML (`htmlFindScript.js` + `find.js`), and
 * keyboard/note-card scroll avoidance.
 */
private class HtmlSandboxBridgeHost(
    private val context: Context,
    private val findController: WebFindController?,
    private val onEvent: (HtmlSandboxEvent) -> Unit,
    private val onLink: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val registry = HtmlSandboxRegistry(maxEntries = 4, maxDocBytes = 10 * 1024 * 1024)

    private var webView: AnnotatingAndroidWebView? = null
    private var loadedKey: String? = null
    private var loadedSource: String? = null
    private var activeNonce: String = ""
    private var isAnnotatorReady: Boolean = false
    private var hasTextSelection: Boolean = false
    private var allowsTextMenu: Boolean = false
    private var pendingTool: HtmlAnnotationTool = HtmlAnnotationTool.Browse
    private var pendingReadonly: Boolean = false
    private var pendingEntries: List<HtmlAnnotationEntry> = emptyList()
    private var pendingActiveNumber: Int? = null
    private var pendingDraft: Pair<String, HtmlRect>? = null
    private var pendingInitialSelection: String? = null
    private var lastBottomClearanceDp: Float = -1f
    private var lastRevealedId: String? = null

    private val annotatorScript: String by lazy {
        readAssetText(context, "webmarkdown/annotator.js")
    }
    private val findScript: String by lazy {
        val core = readAssetText(context, "webmarkdown/htmlFindScript.js")
        val controller = readAssetText(context, "webmarkdown/find.js")
        if (core.isNotEmpty() && controller.isNotEmpty()) "$core\n$controller" else ""
    }

    fun createWebView(ctx: Context): AnnotatingAndroidWebView {
        val view = AnnotatingAndroidWebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            // Keep opaque so Paper mode paints the document's own canvas color.
            WebViewHardening.configureOfflineWebView(
                webView = this,
                javaScriptEnabled = true,
                transparentBackground = false,
            )
            annotationMenuOffer = {
                if (allowsTextMenu && hasTextSelection) AnnotationMenuOffer.InlineHtml else null
            }
            onAnnotationMenuChosen = { captureSelection() }
            addJavascriptInterface(SandboxJsBridge(this), "AHHtmlBridge")
            webViewClient = createClient()
        }
        webView = view
        findController?.attach(view, ready = false)
        return view
    }

    fun update(
        view: AnnotatingAndroidWebView,
        source: String,
        look: HtmlPageLook,
        dark: Boolean,
        fontSizePx: Double,
        enableAnnotator: Boolean,
        tool: HtmlAnnotationTool,
        readonly: Boolean,
        isEditing: Boolean,
        canAdd: Boolean,
        initialSelectionJson: String?,
        entries: List<HtmlAnnotationEntry>,
        activeNumber: Int?,
        draft: Pair<String, HtmlRect>?,
        bottomClearanceDp: Float,
        revealId: String?,
        revealRect: HtmlRect?,
    ) {
        if (view !== webView) return
        if (initialSelectionJson != null) {
            pendingInitialSelection = initialSelectionJson
        }
        allowsTextMenu = enableAnnotator && canAdd && !readonly && !isEditing &&
            (tool == HtmlAnnotationTool.Browse || tool == HtmlAnnotationTool.Text)
        if (!allowsTextMenu) {
            hasTextSelection = false
        }
        view.captureAllTouchDrags = enableAnnotator && !readonly && tool == HtmlAnnotationTool.Area && !isEditing

        val key = "${if (dark) "d" else "l"}:${if (enableAnnotator) "a" else "p"}:${look.cacheKey}:${if (look == HtmlPageLook.Paper) fontSizePx else 0.0}"
        if (loadedKey != key || loadedSource != source) {
            loadedKey = key
            loadedSource = source
            isAnnotatorReady = false
            hasTextSelection = false
            lastBottomClearanceDp = -1f
            lastRevealedId = null
            val nonce = UUID.randomUUID().toString()
            activeNonce = nonce

            val extraHead = buildString {
                append(bridgeBootstrapTag(nonce, includeAnnotator = enableAnnotator, includeFind = findController != null))
            }
            val document = HtmlPageLook.wrapDocument(
                source = source,
                dark = dark,
                look = look,
                padding = if (enableAnnotator) "16px 16px 88px" else "16px",
                fontSizePx = fontSizePx,
                csp = HtmlPageLook.OFFLINE_CSP,
                extraHead = extraHead,
            )
            val docToken = UUID.randomUUID().toString().replace("-", "")
            registry.clear()
            registry.store(docToken, document)
            view.loadUrl(HtmlSandboxRegistry.documentUrl(docToken))
        }

        view.refreshAnnotationMenu()
        pendingReadonly = readonly || isEditing
        pendingTool = if (pendingReadonly) HtmlAnnotationTool.Browse else tool
        pendingEntries = entries
        pendingActiveNumber = activeNumber
        pendingDraft = draft
        syncIfReady()
        updateScrollClearanceAndReveal(
            view = view,
            bottomClearanceDp = bottomClearanceDp,
            revealId = revealId,
            revealRect = revealRect,
        )
    }

    fun releaseWebView(view: AnnotatingAndroidWebView) {
        if (webView === view) {
            webView = null
            isAnnotatorReady = false
        }
        findController?.detach(view)
        view.annotationMenuOffer = null
        view.onAnnotationMenuChosen = null
        view.removeJavascriptInterface("AHHtmlBridge")
        view.webViewClient = WebViewClient()
        view.stopLoading()
        view.destroy()
    }

    fun dispose() {
        registry.clear()
        webView?.let { releaseWebView(it) }
    }

    private fun captureSelection() {
        sendCommand(
            JSONObject().apply {
                put("type", "ah-html-capture-selection")
                put("nonce", activeNonce)
            },
        )
    }

    private fun syncIfReady() {
        if (!isAnnotatorReady) return
        sendCommand(
            JSONObject().apply {
                put("type", "ah-html-set-tool")
                put("nonce", activeNonce)
                put("tool", if (pendingReadonly) "browse" else pendingTool.wireValue)
                put("readonly", pendingReadonly)
            },
        )
        val entriesJson = JSONArray()
        for (entry in pendingEntries) {
            val item = JSONObject().apply {
                put("id", entry.number.toString())
                put("number", entry.number)
                put("kind", entry.payload.kindName)
                when (val payload = entry.payload) {
                    is HtmlAnnotationKind.Element -> {
                        put("selector", payload.selector)
                        put("bbox", rectJson(payload.bbox))
                    }

                    is HtmlAnnotationKind.Area -> {
                        put("bbox", rectJson(payload.bbox))
                    }

                    is HtmlAnnotationKind.Text -> {
                        put("quote", payload.quote)
                        if (payload.prefix != null) put("prefix", payload.prefix)
                        if (payload.suffix != null) put("suffix", payload.suffix)
                        put("selector", payload.selector)
                        if (payload.bbox != null) put("bbox", rectJson(payload.bbox))
                    }
                }
            }
            entriesJson.put(item)
        }
        val syncPayload = JSONObject().apply {
            put("type", "ah-html-sync-annotations")
            put("nonce", activeNonce)
            put("entries", entriesJson)
            if (pendingActiveNumber != null) put("activeId", pendingActiveNumber.toString())
            val draft = pendingDraft
            if (draft != null) {
                put(
                    "draft",
                    JSONObject().apply {
                        put("kind", draft.first)
                        put("bbox", rectJson(draft.second))
                    },
                )
            }
        }
        sendCommand(syncPayload)
    }

    private fun updateScrollClearanceAndReveal(
        view: AnnotatingAndroidWebView,
        bottomClearanceDp: Float,
        revealId: String?,
        revealRect: HtmlRect?,
    ) {
        if (!isAnnotatorReady) return
        val clearanceChanged = kotlin.math.abs(bottomClearanceDp - lastBottomClearanceDp) > 1f
        if (clearanceChanged) {
            lastBottomClearanceDp = bottomClearanceDp
            val px = bottomClearanceDp.coerceAtLeast(0f).toInt()
            view.evaluateJavascript(
                "if(document.body)document.body.style.paddingBottom='${px + 16}px';",
                null,
            )
        }
        if (revealId == null) {
            lastRevealedId = null
            return
        }
        if (revealRect != null && (revealId != lastRevealedId || clearanceChanged)) {
            lastRevealedId = revealId
            val clearance = bottomClearanceDp.coerceAtLeast(0f)
            val script = """
                (function(){
                  var vh = window.innerHeight || document.documentElement.clientHeight || 0;
                  var clearH = Math.max(64, vh - $clearance);
                  var topY = ${revealRect.y};
                  var h = ${revealRect.h};
                  var curY = window.scrollY || document.documentElement.scrollTop || 0;
                  var margin = 14;
                  if (topY < curY + margin || topY + h > curY + clearH - margin) {
                    var target = h <= clearH - margin * 2
                      ? topY - Math.max(margin, (clearH - h) * 0.45)
                      : topY - margin;
                    window.scrollTo({ top: Math.max(0, Math.round(target)), behavior: 'smooth' });
                  }
                })();
            """.trimIndent()
            view.evaluateJavascript(script, null)
        }
    }

    private fun sendCommand(payload: JSONObject) {
        val view = webView ?: return
        val eventName = WebJson.jsString("ah-cmd-$activeNonce")
        val json = payload.toString()
        view.post {
            view.evaluateJavascript(
                "document.dispatchEvent(new CustomEvent($eventName, { detail: $json }));",
                null,
            )
        }
    }

    private fun handleBridgeMessage(name: String, payloadJson: String) {
        if (name == "find") {
            findController?.handleBridgeMessage(payloadJson)
            return
        }
        if (name != "ahHtmlAnnotate") return
        val dict = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
        if (dict.optStringOrNull("nonce") != activeNonce) return
        when (dict.optStringOrNull("type")) {
            "ah-html-ready" -> {
                isAnnotatorReady = true
                syncIfReady()
                val sel = pendingInitialSelection
                if (sel != null && !pendingReadonly) {
                    pendingInitialSelection = null
                    val pick = runCatching { JSONObject(sel) }.getOrNull()
                    if (pick != null) {
                        sendCommand(
                            JSONObject().apply {
                                put("type", "ah-html-open-selection")
                                put("nonce", activeNonce)
                                put("pick", pick)
                            },
                        )
                    }
                }
                onEvent(HtmlSandboxEvent.Ready(parseViewport(dict.optJSONObject("viewport"))))
            }

            "ah-html-selection-state" -> {
                hasTextSelection = dict.optBoolean("hasSelection", false) && allowsTextMenu
                webView?.refreshAnnotationMenu()
            }

            "ah-html-log" -> {
                dict.optStringOrNull("message")?.let { Log.w(HTML_SANDBOX_TAG, "sandbox: $it") }
            }

            "ah-html-pick-element" -> {
                val label = dict.optStringOrNull("label") ?: return
                val selector = dict.optStringOrNull("selector") ?: return
                val bbox = parseRect(dict.optJSONObject("bbox")) ?: return
                val anchor = parseAnchor(dict.optJSONObject("anchorRect")) ?: return
                val snippet = dict.optStringOrNull("htmlSnippet")?.takeIf { it.isNotEmpty() }
                onEvent(
                    HtmlSandboxEvent.PickElement(
                        label = label,
                        selector = selector,
                        htmlSnippet = snippet,
                        bbox = bbox,
                        anchor = anchor,
                        viewport = parseViewport(dict.optJSONObject("viewport")),
                    ),
                )
            }

            "ah-html-pick-area" -> {
                val bbox = parseRect(dict.optJSONObject("bbox")) ?: return
                val anchor = parseAnchor(dict.optJSONObject("anchorRect")) ?: return
                val container = dict.optStringOrNull("container")?.takeIf { it.isNotEmpty() }
                val rawEls = dict.optJSONArray("elements")
                val elements = buildList {
                    if (rawEls != null) {
                        for (i in 0 until minOf(5, rawEls.length())) {
                            val item = rawEls.optJSONObject(i) ?: continue
                            val l = item.optStringOrNull("label") ?: continue
                            val s = item.optStringOrNull("selector") ?: continue
                            add(HtmlAreaElement(l, s))
                        }
                    }
                }
                val total = maxOf(elements.size, dict.optIntOrNull("totalElements") ?: elements.size)
                onEvent(
                    HtmlSandboxEvent.PickArea(
                        bbox = bbox,
                        container = container,
                        elements = elements,
                        totalElements = total,
                        anchor = anchor,
                        viewport = parseViewport(dict.optJSONObject("viewport")),
                    ),
                )
            }

            "ah-html-pick-text" -> {
                val quote = dict.optStringOrNull("quote")?.takeIf { it.isNotEmpty() } ?: return
                val label = dict.optStringOrNull("label") ?: return
                val selector = dict.optStringOrNull("selector") ?: return
                val bbox = parseRect(dict.optJSONObject("bbox")) ?: return
                val anchor = parseAnchor(dict.optJSONObject("anchorRect")) ?: return
                val prefix = dict.optStringOrNull("prefix")?.takeIf { it.isNotEmpty() }
                val suffix = dict.optStringOrNull("suffix")?.takeIf { it.isNotEmpty() }
                onEvent(
                    HtmlSandboxEvent.PickText(
                        quote = quote,
                        prefix = prefix,
                        suffix = suffix,
                        label = label,
                        selector = selector,
                        bbox = bbox,
                        anchor = anchor,
                        viewport = parseViewport(dict.optJSONObject("viewport")),
                    ),
                )
                webView?.finishAnnotationSelection()
            }

            "ah-html-badge-click" -> {
                val number = dict.optStringOrNull("id")?.toIntOrNull()
                    ?: dict.optIntOrNull("id")
                    ?: return
                val anchor = parseAnchor(dict.optJSONObject("anchorRect")) ?: return
                onEvent(HtmlSandboxEvent.BadgeClick(number = number, anchor = anchor))
            }

            "ah-html-hint" -> {
                val code = dict.optStringOrNull("code") ?: return
                val fp = dict.optJSONObject("fallbackPayload")
                val fallback = if (fp != null) {
                    val quote = fp.optStringOrNull("quote")
                    val label = fp.optStringOrNull("label")
                    val selector = fp.optStringOrNull("selector")
                    val bbox = parseRect(fp.optJSONObject("bbox"))
                    val anchor = parseAnchor(fp.optJSONObject("anchorRect"))
                    if (quote != null && label != null && selector != null && bbox != null && anchor != null) {
                        HtmlTextFallback(
                            quote = quote,
                            label = label,
                            selector = selector,
                            bbox = bbox,
                            anchor = anchor,
                            viewport = parseViewport(fp.optJSONObject("viewport")),
                        )
                    } else {
                        null
                    }
                } else {
                    null
                }
                onEvent(HtmlSandboxEvent.Hint(code = code, fallback = fallback))
            }
        }
    }

    private fun bridgeBootstrapTag(
        nonce: String,
        includeAnnotator: Boolean,
        includeFind: Boolean,
    ): String {
        val safeNonce = WebJson.jsString(nonce)
        val shim = """
            (function(){
            "use strict";
            var send=function(name,msg){try{if(window.AHHtmlBridge)window.AHHtmlBridge.postMessage(name,JSON.stringify(msg));}catch(e){}};
            window.webkit=window.webkit||{};
            window.webkit.messageHandlers={
              ahHtmlAnnotate:{postMessage:function(m){send("ahHtmlAnnotate",m);}},
              find:{postMessage:function(m){send("find",m);}}
            };
            })();
        """.trimIndent()

        val annotatorBlock = if (includeAnnotator && annotatorScript.isNotEmpty()) {
            """
            (function(){
            "use strict";
            var N=$safeNonce;
            var post=function(msg){try{window.webkit.messageHandlers.ahHtmlAnnotate.postMessage(msg);}catch(e){}};
            window.addEventListener("error",function(e){post({type:"ah-html-log",nonce:N,message:"JS error: "+e.message+" (line "+e.lineno+")"});});
            $annotatorScript
            var api=initAskHumanHtmlAnnotator({nonce:N,post:post,isIos:true});
            document.addEventListener("ah-cmd-"+N,function(ev){if(api&&typeof api.handleCommand==="function"){api.handleCommand(ev.detail);}});
            })();
            """.trimIndent()
        } else {
            ""
        }

        val findBlock = if (includeFind && findScript.isNotEmpty()) {
            "\n<script data-ah-sandbox-find>\n$findScript\n</script>"
        } else {
            ""
        }

        return buildString {
            append("\n<script data-ah-sandbox-bridge>")
            append(shim)
            append("</script>")
            if (annotatorBlock.isNotEmpty()) {
                append("\n<script data-ah-sandbox-annotator>")
                append(annotatorBlock)
                append("</script>")
            }
            append(findBlock)
        }
    }

    private fun createClient(): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse {
            val uri = request.url
            if (uri.scheme == "https" && uri.host == HtmlSandboxRegistry.VIRTUAL_HOST) {
                val token = WebMarkdownAssetHandler.extractSandboxToken(uri.path.orEmpty())
                if (token != null) {
                    return registry.responseFor(token, csp = HtmlPageLook.OFFLINE_CSP)
                }
                return WebMarkdownAssetHandler.emptyResponse(404, "Not Found")
            }
            return WebMarkdownAssetHandler.emptyResponse(403, "Forbidden")
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            val url = request.url?.toString().orEmpty()
            // Allow in-document hash fragment jumps on the virtual origin.
            if (url.startsWith("https://${HtmlSandboxRegistry.VIRTUAL_HOST}/doc/") && url.contains("#")) {
                return false
            }
            if (pendingTool == HtmlAnnotationTool.Browse) {
                val lower = url.lowercase()
                if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
                    onLink(url)
                }
            }
            return true
        }

        override fun onPageFinished(view: WebView, url: String?) {
            if (view === webView) {
                findController?.markReady()
            }
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            if (view === webView) {
                Log.w(HTML_SANDBOX_TAG, "HTML sandbox renderer process terminated")
            }
            return true
        }
    }

    private inner class SandboxJsBridge(
        private val ownerView: AnnotatingAndroidWebView,
    ) {
        @JavascriptInterface
        fun postMessage(name: String, payloadJson: String) {
            mainHandler.post {
                if (ownerView === webView) {
                    handleBridgeMessage(name, payloadJson)
                }
            }
        }
    }

    companion object {
        private fun rectJson(rect: HtmlRect): JSONObject = JSONObject().apply {
            put("x", rect.x)
            put("y", rect.y)
            put("w", rect.w)
            put("h", rect.h)
        }

        private fun parseRect(obj: JSONObject?): HtmlRect? {
            if (obj == null) return null
            val x = obj.optIntOrNull("x") ?: return null
            val y = obj.optIntOrNull("y") ?: return null
            val w = obj.optIntOrNull("w") ?: return null
            val h = obj.optIntOrNull("h") ?: return null
            if (w <= 0 || h <= 0) return null
            return HtmlRect(x = x, y = y, w = w, h = h)
        }

        private fun parseAnchor(obj: JSONObject?): HtmlAnchorRect? {
            if (obj == null) return null
            val left = obj.optDoubleOrNull("left")?.toFloat() ?: return null
            val top = obj.optDoubleOrNull("top")?.toFloat() ?: return null
            val width = obj.optDoubleOrNull("width")?.toFloat() ?: return null
            val height = obj.optDoubleOrNull("height")?.toFloat() ?: return null
            return HtmlAnchorRect(left = left, top = top, width = maxOf(1f, width), height = maxOf(1f, height))
        }

        private fun parseViewport(obj: JSONObject?): HtmlViewport {
            val w = obj?.optIntOrNull("width")
            val h = obj?.optIntOrNull("height")
            return if (w != null && h != null && w > 0 && h > 0) {
                HtmlViewport(w, h)
            } else {
                HtmlViewport(390, 640)
            }
        }

        private fun readAssetText(context: Context, assetPath: String): String =
            runCatching {
                context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrDefault("")
    }
}
