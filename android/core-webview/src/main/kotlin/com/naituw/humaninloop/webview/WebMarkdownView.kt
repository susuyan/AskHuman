package com.naituw.humaninloop.webview

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.naituw.humaninloop.design.markdown.NativeMarkdownView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private const val TAG = "AskHumanWebMarkdown"

/**
 * Callbacks emitted by [WebMarkdownView] to host feature screens.
 */
data class WebMarkdownCallbacks(
    /** Invoked on any link tap (`askhuman://todo/<id>`, `http(s)://`, `mailto:`, custom schemes). */
    val onLinkClick: (url: String, target: WebLinkTarget) -> Unit = { _, _ -> },
    /** Invoked once initial layout + Mermaid rendering completes (or when fallback takes over). */
    val onSettled: () -> Unit = {},
    /** Invoked when a code block copy button is tapped (clipboard write already happened). */
    val onCopyText: (String) -> Unit = {},
    /** Invoked when the user taps Expand on a table, code block, Mermaid diagram, or HTML preview. */
    val onOpenWideBlock: (WideBlockItem) -> Unit = {},
    /** Optional specialized hook also notified when a Mermaid diagram is expanded/tapped. */
    val onMermaidTap: ((WideBlockItem) -> Unit)? = null,
    /** Invoked when the user selects "Annotate" in the text-selection ActionMode menu. */
    val onAddAnnotation: (WebNoteSelection) -> Unit = {},
    /** Invoked when the user taps an existing ①②③ highlight or chooses "Edit annotation". */
    val onEditAnnotation: (noteId: Int) -> Unit = {},
    /** Invoked when `notes.js` reports the live text selection (or `null` when cleared). */
    val onSelectionChanged: (WebNoteSelection?) -> Unit = {},
    /** Invoked when `notes.js` relocates annotations after rendering. */
    val onNotesRelocated: (List<WebNotePosition>) -> Unit = {},
    /** Invoked when an inline asset or HTML preview inside the message changes render phase. */
    val onPhaseChanged: (WebRenderPhase) -> Unit = {},
    /** Bounds relative to the embedded view, in physical pixels. */
    val onRevealRect: ((topPx: Float, bottomPx: Float) -> Unit)? = null,
)

/**
 * Imperative controller for driving annotations, note reveal/flash, inline image updates, and
 * in-page Find on a mounted [WebMarkdownView].
 */
class WebMarkdownController(
    val findController: WebFindController = WebFindController(),
) {
    @Volatile
    internal var webView: AnnotatingAndroidWebView? = null

    @Volatile
    internal var isPageReady: Boolean = false

    fun clearSelection() {
        val view = webView ?: return
        view.post { view.evaluateJavascript(NotesBridgeParser.CLEAR_SELECTION_SCRIPT, null) }
    }

    fun captureHtmlSelection() {
        val view = webView ?: return
        view.post {
            view.evaluateJavascript(
                "window.AH && window.AH.captureHtmlSelection && window.AH.captureHtmlSelection()",
                null,
            )
        }
    }

    fun refreshInlineImage(assetId: String, version: Int = 1) {
        val view = webView ?: return
        view.post {
            view.evaluateJavascript(
                "window.AH && window.AH.refreshInlineImage && window.AH.refreshInlineImage(${WebJson.jsString(assetId)}, $version)",
                null,
            )
        }
    }

    fun updateImageViewport(topDp: Float, bottomDp: Float) {
        val view = webView ?: return
        if (!isPageReady) return
        view.post {
            view.evaluateJavascript("window.AH && window.AH.imageViewport && window.AH.imageViewport($topDp, $bottomDp)", null)
        }
    }

    /**
     * Locates a note's Y offset in dp from the top of the [WebMarkdownView], invokes
     * [onScrollToOffsetDp] so the outer Compose scroll container can scroll it into view,
     * and pulses the highlight (`an-flash`).
     */
    suspend fun revealNote(
        noteId: Int,
        onScrollToOffsetDp: (suspend (offsetDp: Float) -> Unit)? = null,
    ): Boolean {
        val view = webView ?: return false
        if (!isPageReady) return false
        val bounds = suspendCancellableCoroutine<Pair<Float, Float>?> { cont ->
            val script = """
                (function(){
                  const top = ${NotesBridgeParser.locateScript(noteId)};
                  if (top < 0) return null;
                  const mark = document.querySelector('mark[data-annotation-id="$noteId"]');
                  return mark ? {top, height: mark.getBoundingClientRect().height} : null;
                })()
            """.trimIndent()
            view.post {
                view.evaluateJavascript(script) { raw ->
                    if (!cont.isActive) return@evaluateJavascript
                    val rect = raw?.takeIf { it.startsWith("{") }?.let(::JSONObject)
                    val top = rect?.optDoubleOrNull("top")?.toFloat()
                    val height = rect?.optDoubleOrNull("height")?.toFloat()
                    cont.resume(if (top != null && height != null) top to height else null)
                }
            }
        } ?: return false
        if (webView !== view) return false
        if (onScrollToOffsetDp != null) onScrollToOffsetDp(bounds.first)
        else findController.reveal(view, bounds.first, bounds.second)
        view.post {
            view.evaluateJavascript(NotesBridgeParser.flashScript(noteId), null)
        }
        return true
    }

    fun flashNote(noteId: Int) {
        val view = webView ?: return
        if (!isPageReady) return
        view.post {
            view.evaluateJavascript(NotesBridgeParser.flashScript(noteId), null)
        }
    }
}

/**
 * Renders rich AskHuman Markdown using the shared `WebMarkdown` bundle (`markdown-it`,
 * `@pierre/highlights`, `mermaid`, table layout engine, `annotations.js`, `notes.js`, `find.js`)
 * via [WebView] + [WebViewAssetLoader] + `android-bridge.js`.
 *
 * Automatically falls back to [fallback] if WebView fails to load, times out past [timeoutMillis],
 * or its renderer process crashes more than twice.
 */
@Composable
fun WebMarkdownView(
    text: String,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
    enabled: Boolean = true,
    timeoutMillis: Long = WebAnnotationLimits.DEFAULT_RENDER_TIMEOUT_MS,
    tableSurfaceCss: String = "",
    notes: List<WebNoteItem> = emptyList(),
    pendingAnchor: WebNoteAnchor? = null,
    annotatable: Boolean = false,
    maxAnnotations: Int = WebAnnotationLimits.MAX_MESSAGE_ANNOTATIONS,
    isAttachmentDocument: Boolean = false,
    allowsHtmlAnnotations: Boolean = false,
    htmlAnnotationCounts: Map<String, Int> = emptyMap(),
    todoRefs: Map<String, String> = emptyMap(),
    inlineFiles: WebInlineFilesConfig = WebInlineFilesConfig(),
    strings: WebMarkdownStrings = localizedWebMarkdownStrings(),
    controller: WebMarkdownController = remember { WebMarkdownController() },
    callbacks: WebMarkdownCallbacks = WebMarkdownCallbacks(),
    fallback: @Composable (String) -> Unit = { fallbackText ->
        NativeMarkdownView(
            markdown = fallbackText,
            modifier = Modifier.fillMaxWidth(),
            onTodoClick = { todoId ->
                callbacks.onLinkClick("askhuman://todo/$todoId", WebLinkTarget.Todo(todoId))
            },
            onLinkClick = { rawUrl ->
                val target = WebLinkPolicy.classify(rawUrl)
                if (target !is WebLinkTarget.Ignored) {
                    callbacks.onLinkClick(rawUrl, target)
                }
            },
        )
    },
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val latestCallbacks by rememberUpdatedState(callbacks)
    val latestInlineFiles by rememberUpdatedState(inlineFiles)
    var phase by remember { mutableStateOf(if (enabled) WebRenderPhase.Loading else WebRenderPhase.Failed) }
    var measured by remember { mutableStateOf<Pair<WebHeightsCache.Key, Float>?>(null) }
    var animateHeight by remember { mutableStateOf(false) }
    var showSpinner by remember { mutableStateOf(false) }
    var settledOnce by remember { mutableStateOf(false) }
    var reloadAttempt by remember { mutableIntStateOf(0) }
    var webViewGeneration by remember { mutableIntStateOf(0) }
    var leaseId by remember { mutableLongStateOf(1L) }

    fun notifySettled() {
        if (!settledOnce) {
            settledOnce = true
            latestCallbacks.onSettled()
        }
    }

    fun updatePhase(next: WebRenderPhase) {
        if (phase != next) {
            phase = next
            latestCallbacks.onPhaseChanged(next)
        }
    }

    LaunchedEffect(enabled) {
        if (!enabled) {
            updatePhase(WebRenderPhase.Failed)
        }
    }

    // Show subtle loading spinner only if initial WebView bootstrap exceeds 600ms, matching iOS.
    LaunchedEffect(phase) {
        if (phase == WebRenderPhase.Shown) {
            showSpinner = false
            delay(16)
            animateHeight = true
        } else {
            animateHeight = false
            if (phase == WebRenderPhase.Loading) {
                delay(600)
                if (phase == WebRenderPhase.Loading) {
                    showSpinner = true
                }
            } else {
                showSpinner = false
            }
        }
    }

    if (!enabled || phase == WebRenderPhase.Failed) {
        LaunchedEffect(Unit) { notifySettled() }
        Box(modifier = modifier.fillMaxWidth()) {
            fallback(text)
        }
        return
    }

    val runtime = remember(context, controller) {
        WebMarkdownRuntime(
            context = context,
            coroutineScope = coroutineScope,
            controller = controller,
            onHeight = { key, newHeightDp, settled ->
                val clamped = newHeightDp.coerceIn(0f, WebHeightsCache.MAX_HEIGHT_DP)
                measured = key to clamped
                WebHeightsCache.put(key, clamped)
                if (phase == WebRenderPhase.Loading) {
                    updatePhase(WebRenderPhase.Shown)
                }
                if (settled) {
                    notifySettled()
                }
            },
            onCopy = { copied ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("AskHuman", copied))
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                latestCallbacks.onCopyText(copied)
            },
            onLink = { rawUrl ->
                val target = WebLinkPolicy.classify(rawUrl)
                if (target !is WebLinkTarget.Ignored) {
                    latestCallbacks.onLinkClick(rawUrl, target)
                }
            },
            onExpand = { item ->
                latestCallbacks.onOpenWideBlock(item)
                if (item.content is WideBlockContent.Mermaid) {
                    latestCallbacks.onMermaidTap?.invoke(item)
                }
            },
            onInlineAssetClick = { event ->
                latestInlineFiles.onOpenInlineAsset?.invoke(event)
            },
            onRequestInlineImageUpgrade = { assetId ->
                latestInlineFiles.onRequestInlineImageUpgrade?.invoke(assetId)
            },
            resolveInlineImageBytes = { assetId ->
                latestInlineFiles.resolveInlineImageBytes?.invoke(assetId)
            },
            loadDocumentThumbnail = { href ->
                latestInlineFiles.loadDocumentThumbnail?.invoke(href)
            },
            onSelection = { selection ->
                latestCallbacks.onSelectionChanged(selection)
            },
            onAddAnnotation = { selection ->
                latestCallbacks.onAddAnnotation(selection)
            },
            onEditAnnotation = { noteId ->
                latestCallbacks.onEditAnnotation(noteId)
            },
            onNotesRelocated = { positions ->
                latestCallbacks.onNotesRelocated(positions)
            },
            onFail = { reason ->
                Log.w(TAG, "Falling back to native Markdown renderer: $reason")
                updatePhase(WebRenderPhase.Failed)
                notifySettled()
            },
            onRendererCrash = {
                if (reloadAttempt < WebAnnotationLimits.MAX_RENDERER_RELOADS) {
                    reloadAttempt += 1
                    leaseId += 1
                    webViewGeneration += 1
                    updatePhase(WebRenderPhase.Loading)
                } else {
                    Log.w(TAG, "WebView renderer terminated repeatedly; falling back to native renderer")
                    updatePhase(WebRenderPhase.Failed)
                    notifySettled()
                }
            },
            timeoutMillis = timeoutMillis,
        )
    }

    DisposableEffect(runtime) {
        onDispose {
            runtime.dispose()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthDp = maxWidth.value.roundToInt()
        val heightKey = remember(text, widthDp, fontScale) {
            WebHeightsCache.keyFor(text, widthDp, fontScale)
        }
        val heightDp = measured?.takeIf { it.first == heightKey }?.second
            ?: WebHeightsCache.get(heightKey) ?: WebHeightsCache.PLACEHOLDER_DP
        val displayedHeightDp by key(heightKey) {
            animateDpAsState(
                targetValue = heightDp.coerceAtLeast(WebHeightsCache.PLACEHOLDER_DP).dp,
                animationSpec = tween(durationMillis = if (animateHeight) 180 else 0),
                label = "webMarkdownHeight",
            )
        }

        // Read the snapshot inside AndroidView.update, even if the runtime instance never changes.
        val inputs = rememberUpdatedState(
            WebMarkdownInputs(
                text = text,
                layout = heightKey,
                dark = darkTheme,
                tableSurface = tableSurfaceCss,
                notes = notes.toList(),
                pending = pendingAnchor,
                annotatable = annotatable,
                maxAnnotations = maxAnnotations,
                isAttachmentDoc = isAttachmentDocument,
                allowsHtmlAnnotations = allowsHtmlAnnotations,
                htmlCounts = htmlAnnotationCounts.toMap(),
                todoRefs = todoRefs.toMap(),
                inlineFiles = inlineFiles.copy(
                    inlineMap = inlineFiles.inlineMap.toMap(),
                    annotationCounts = inlineFiles.annotationCounts.toMap(),
                ),
                strings = strings,
                leaseId = leaseId,
                onRevealRect = callbacks.onRevealRect,
            ),
        )

        key(runtime, webViewGeneration) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(displayedHeightDp)
                    .onGloballyPositioned { coordinates ->
                        val bounds = coordinates.boundsInWindow()
                        val originY = coordinates.positionInWindow().y
                        val top = if (bounds.isEmpty) 0f else (bounds.top - originY) / density.density
                        runtime.reportViewport(top, top + bounds.height / density.density)
                    }
                    .alpha(if (phase == WebRenderPhase.Loading) 0f else 1f),
                factory = { ctx ->
                    runtime.createWebView(ctx, inputs.value)
                },
                update = { view ->
                    runtime.updateWebView(view, inputs.value)
                },
                onRelease = { view ->
                    runtime.releaseWebView(view)
                },
            )
        }

        if (phase == WebRenderPhase.Loading && showSpinner) {
            CircularProgressIndicator(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(16.dp),
                strokeWidth = 2.dp,
            )
        }
    }
}

private data class WebMarkdownInputs(
    val text: String,
    val layout: WebHeightsCache.Key,
    val dark: Boolean,
    val tableSurface: String,
    val notes: List<WebNoteItem>,
    val pending: WebNoteAnchor?,
    val annotatable: Boolean,
    val maxAnnotations: Int,
    val isAttachmentDoc: Boolean,
    val allowsHtmlAnnotations: Boolean,
    val htmlCounts: Map<String, Int>,
    val todoRefs: Map<String, String>,
    val inlineFiles: WebInlineFilesConfig,
    val strings: WebMarkdownStrings,
    val leaseId: Long,
    val onRevealRect: ((Float, Float) -> Unit)?,
)

private class WebMarkdownRuntime(
    context: Context,
    private val coroutineScope: CoroutineScope,
    private val controller: WebMarkdownController,
    private val onHeight: (WebHeightsCache.Key, Float, Boolean) -> Unit,
    private val onCopy: (String) -> Unit,
    private val onLink: (String) -> Unit,
    private val onExpand: (WideBlockItem) -> Unit,
    private val onInlineAssetClick: (InlineAssetClickEvent) -> Unit,
    private val onRequestInlineImageUpgrade: (String) -> Unit,
    private val resolveInlineImageBytes: (String) -> Pair<String, ByteArray>?,
    private val loadDocumentThumbnail: suspend (String) -> String?,
    private val onSelection: (WebNoteSelection?) -> Unit,
    private val onAddAnnotation: (WebNoteSelection) -> Unit,
    private val onEditAnnotation: (Int) -> Unit,
    private val onNotesRelocated: (List<WebNotePosition>) -> Unit,
    private val onFail: (String) -> Unit,
    private val onRendererCrash: () -> Unit,
    private val timeoutMillis: Long,
) {
    private data class RenderSignature(
        val layout: WebHeightsCache.Key,
        val dark: Boolean,
        val hasThumbnailResolver: Boolean,
        val tableSurfaceCss: String,
        val inlineMap: Map<String, InlineAssetWebEntry>,
        val attachmentLinks: Boolean,
        val projectFileLinks: Boolean,
        val inlineAutoUpgrade: Boolean,
        val todoRefs: Map<String, String>,
        val strings: WebMarkdownStrings,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sandboxRegistry = HtmlSandboxRegistry()
    private val mermaidRenderer = MermaidDiagramRenderer(context)
    private val assetHandler = WebMarkdownAssetHandler(
        context = context.applicationContext,
        htmlSandboxRegistry = sandboxRegistry,
        inlineImageResolver = { assetId -> resolveInlineImageBytes(assetId) },
    )

    private var activeWebView: AnnotatingAndroidWebView? = null
    private var pageReady: Boolean = false
    private var renderRevision: Long = 0L
    private var watchdogJob: Job? = null
    private lateinit var inputs: WebMarkdownInputs
    private val leaseId: Long get() = inputs.leaseId
    private var viewport: Pair<Float, Float>? = null

    private var lastDrawn: RenderSignature? = null
    private var sentNotes: List<WebNoteItem> = emptyList()
    private var sentPending: WebNoteAnchor? = null
    private var sentInlineCounts: Map<String, Int> = emptyMap()
    private var sentAllowsHtml: Boolean = false
    private var sentHtmlCounts: Map<String, Int> = emptyMap()

    private var currentSelection: WebNoteSelection? = null
    private var hasHtmlSelection: Boolean = false

    fun reportViewport(topDp: Float, bottomDp: Float) {
        val bounds = topDp to bottomDp
        if (viewport == bounds) return
        viewport = bounds
        inputs.inlineFiles.onImageViewportChanged?.invoke(topDp, bottomDp)
        if (inputs.inlineFiles.loadDocumentThumbnail != null) {
            controller.updateImageViewport(topDp, bottomDp)
        }
    }

    fun createWebView(ctx: Context, snapshot: WebMarkdownInputs): AnnotatingAndroidWebView {
        inputs = snapshot
        val view = AnnotatingAndroidWebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            embeddedInParentScroller = true
            WebViewHardening.configureOfflineWebView(
                webView = this,
                javaScriptEnabled = true,
                transparentBackground = true,
            )
            annotationMenuOffer = { computeMenuOffer() }
            onAnnotationMenuChosen = { offer -> handleMenuChosen(offer) }
            addJavascriptInterface(AndroidBridgeInterface(this), "AHAndroidBridge")
            webViewClient = createWebViewClient(this)
        }
        activeWebView = view
        pageReady = false
        lastDrawn = null
        hasHtmlSelection = false
        currentSelection = null
        controller.webView = view
        controller.isPageReady = false
        controller.findController.attach(view, ready = false)

        startWatchdog(leaseId)
        view.loadUrl(WebMarkdownAssetHandler.INDEX_URL)
        return view
    }

    fun updateWebView(view: AnnotatingAndroidWebView, snapshot: WebMarkdownInputs) {
        if (view !== activeWebView) return
        inputs = snapshot
        view.onRevealRect = inputs.onRevealRect
        view.annotateLabel = inputs.strings.annotateHtml
        if (pageReady) {
            renderIfNeeded(view)
            pushIncrementalUpdates(view)
            view.refreshAnnotationMenu()
        }
    }

    fun releaseWebView(view: AnnotatingAndroidWebView) {
        if (activeWebView === view) {
            activeWebView = null
            pageReady = false
            controller.webView = null
            controller.isPageReady = false
        }
        controller.findController.detach(view)
        view.onRevealRect = null
        view.annotationMenuOffer = null
        view.onAnnotationMenuChosen = null
        view.removeJavascriptInterface("AHAndroidBridge")
        view.webViewClient = WebViewClient()
        view.stopLoading()
        view.destroy()
    }

    fun dispose() {
        cancelWatchdog()
        mermaidRenderer.reset()
        sandboxRegistry.clear()
        activeWebView?.let { releaseWebView(it) }
    }

    private fun startWatchdog(expectedLease: Long) {
        cancelWatchdog()
        watchdogJob = coroutineScope.launch {
            delay(timeoutMillis)
            if (leaseId == expectedLease && activeWebView != null) {
                onFail("WebMarkdown did not finish rendering within ${timeoutMillis}ms")
            }
        }
    }

    private fun cancelWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun computeMenuOffer(): AnnotationMenuOffer? {
        if (hasHtmlSelection && inputs.allowsHtmlAnnotations) {
            return AnnotationMenuOffer.InlineHtml
        }
        return NotesBridgeParser.menuOfferFor(
            selection = currentSelection,
            annotatable = inputs.annotatable,
            existingNoteIds = inputs.notes.mapTo(HashSet()) { it.id },
            annotationCount = inputs.notes.size,
            maxAnnotations = inputs.maxAnnotations,
        )
    }

    private fun handleMenuChosen(offer: AnnotationMenuOffer) {
        when (offer) {
            AnnotationMenuOffer.InlineHtml -> controller.captureHtmlSelection()
            is AnnotationMenuOffer.Add -> onAddAnnotation(offer.selection)
            is AnnotationMenuOffer.Edit -> onEditAnnotation(offer.noteId)
            is AnnotationMenuOffer.LimitReached -> return
        }
        if (offer !is AnnotationMenuOffer.InlineHtml) activeWebView?.finishAnnotationSelection()
    }

    private fun renderIfNeeded(view: AnnotatingAndroidWebView) {
        if (!pageReady) return
        val signature = RenderSignature(
            layout = inputs.layout,
            dark = inputs.dark,
            hasThumbnailResolver = inputs.inlineFiles.loadDocumentThumbnail != null,
            tableSurfaceCss = inputs.tableSurface,
            inlineMap = inputs.inlineFiles.inlineMap,
            attachmentLinks = inputs.inlineFiles.attachmentLinks,
            projectFileLinks = inputs.inlineFiles.projectFileLinks,
            inlineAutoUpgrade = inputs.inlineFiles.inlineAutoUpgrade,
            todoRefs = inputs.todoRefs,
            strings = inputs.strings,
        )
        if (lastDrawn == signature) return
        lastDrawn = signature

        renderRevision += 1L
        val rev = renderRevision
        val lease = leaseId
        sentNotes = inputs.notes
        sentPending = inputs.pending
        sentInlineCounts = emptyMap()
        sentAllowsHtml = inputs.allowsHtmlAnnotations
        sentHtmlCounts = inputs.htmlCounts
        hasHtmlSelection = false
        currentSelection = null

        val optionsJson = buildString {
            append("{")
            append("strings:").append(inputs.strings.toJsonObject().toString())
            append(",dark:").append(if (inputs.dark) "true" else "false")
            viewport?.let { (top, bottom) -> append(",viewport:[$top,$bottom]") }
            append(",inlineMap:").append(WebJson.inlineMapToJson(inputs.inlineFiles.inlineMap))
            append(",projectFileLinks:").append(if (inputs.inlineFiles.projectFileLinks) "true" else "false")
            append(",attachmentLinks:").append(if (inputs.inlineFiles.attachmentLinks) "true" else "false")
            append(",inlineAutoUpgrade:").append(if (inputs.inlineFiles.inlineAutoUpgrade) "true" else "false")
            append(",blockLimit:").append(WebAnnotationLimits.MAX_COPY_AND_EXPAND_UTF16)
            append(",lease:").append(lease)
            append(",rev:").append(rev)
            append(",notes:").append(WebJson.notesToJson(inputs.notes))
            append(",pending:").append(WebJson.anchorToJson(inputs.pending))
            append(",allowsHtmlAnnotations:").append(if (inputs.allowsHtmlAnnotations) "true" else "false")
            append(",htmlAnnotationCounts:").append(WebJson.intMapToJson(inputs.htmlCounts))
            append(",todoRefs:").append(WebJson.stringMapToJson(inputs.todoRefs))
            append(",tableSurface:").append(WebJson.jsString(inputs.tableSurface))
            append("}")
        }

        val configureScript = "if(window.__ahAndroidConfigure)window.__ahAndroidConfigure(${if (inputs.dark) "true" else "false"}, ${inputs.layout.fontScale});"
        val renderScript = "$configureScript AH.render(${WebJson.jsString(inputs.text)}, $optionsJson);"
        view.evaluateJavascript(renderScript, null)
    }

    private fun pushIncrementalUpdates(view: AnnotatingAndroidWebView) {
        if (!pageReady) return
        if (sentInlineCounts != inputs.inlineFiles.annotationCounts) {
            sentInlineCounts = inputs.inlineFiles.annotationCounts
            view.evaluateJavascript(
                "window.AH && window.AH.setInlineBadges && window.AH.setInlineBadges(${WebJson.intMapToJson(sentInlineCounts)})",
                null,
            )
        }
        if (sentNotes != inputs.notes) {
            sentNotes = inputs.notes
            view.evaluateJavascript(NotesBridgeParser.setNotesScript(sentNotes), null)
        }
        if (sentPending != inputs.pending) {
            sentPending = inputs.pending
            view.evaluateJavascript(NotesBridgeParser.setPendingScript(sentPending), null)
        }
        if (sentAllowsHtml != inputs.allowsHtmlAnnotations || sentHtmlCounts != inputs.htmlCounts) {
            sentAllowsHtml = inputs.allowsHtmlAnnotations
            sentHtmlCounts = inputs.htmlCounts
            val allows = if (sentAllowsHtml) "true" else "false"
            view.evaluateJavascript(
                "window.AH && window.AH.setHtmlAnnotationState && window.AH.setHtmlAnnotationState($allows, ${WebJson.intMapToJson(sentHtmlCounts)})",
                null,
            )
        }
    }

    private fun handleBridgeMessage(sourceView: AnnotatingAndroidWebView, name: String, payloadJson: String) {
        if (sourceView !== activeWebView) return
        when (name) {
            "ready" -> {
                pageReady = true
                controller.isPageReady = true
                renderIfNeeded(sourceView)
                pushIncrementalUpdates(sourceView)
                controller.findController.markReady()
            }

            "height" -> handleHeightPayload(payloadJson, settled = false)
            "rendered" -> {
                mermaidRenderer.releaseIfIdle()
                handleHeightPayload(payloadJson, settled = true)
            }

            "copy" -> {
                val copied = parseStringPayload(payloadJson) ?: return
                if (copied.length <= WebAnnotationLimits.MAX_COPY_AND_EXPAND_UTF16) {
                    onCopy(copied)
                }
            }

            "expand" -> {
                val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
                val item = WideBlockItem.fromExpandJson(obj, inputs.text) ?: return
                onExpand(item)
                if (item.htmlSelectionJson != null) sourceView.finishAnnotationSelection()
            }

            "openLink" -> {
                val raw = parseStringPayload(payloadJson)?.trim() ?: return
                val lower = raw.lowercase()
                if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
                    onLink(raw)
                }
            }

            "openInlineAsset" -> {
                val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
                if (!matchesActiveRev(obj)) return
                val href = obj.optStringOrNull("href") ?: return
                val refKey = obj.optStringOrNull("refKey").orEmpty()
                val rectObj = obj.optJSONObject("rect")
                val anchorRect = if (rectObj != null) {
                    val x = rectObj.optDoubleOrNull("x")?.toFloat()
                    val y = rectObj.optDoubleOrNull("y")?.toFloat()
                    val w = rectObj.optDoubleOrNull("width")?.toFloat()
                    val h = rectObj.optDoubleOrNull("height")?.toFloat()
                    if (x != null && y != null && w != null && h != null) {
                        HtmlAnchorRect(left = x, top = y, width = w, height = h)
                    } else {
                        null
                    }
                } else {
                    null
                }
                onInlineAssetClick(InlineAssetClickEvent(refKey = refKey, href = href, anchorRectCss = anchorRect))
            }

            "loadInlineImage" -> {
                val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
                if (!matchesActiveRev(obj)) return
                val assetId = obj.optStringOrNull("assetId") ?: return
                onRequestInlineImageUpgrade(assetId)
            }

            "registerHtml" -> {
                val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
                val token = obj.optStringOrNull("token") ?: return
                val html = obj.optStringOrNull("html") ?: return
                if (sandboxRegistry.store(token, html)) {
                    sourceView.evaluateJavascript(
                        "window.AH && window.AH.mountHtml(${WebJson.jsString(token)});",
                        null,
                    )
                }
            }

            "htmlSelection" -> {
                val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
                if (!matchesActiveRev(obj)) return
                hasHtmlSelection = obj.optBoolean("selected", false)
                sourceView.refreshAnnotationMenu()
            }

            "selection" -> {
                val parsed = NotesBridgeParser.parseSelection(payloadJson)
                currentSelection = parsed
                sourceView.refreshAnnotationMenu()
                if (parsed != null && inputs.isAttachmentDoc) {
                    sourceView.evaluateJavascript(NotesBridgeParser.NEAREST_HEADING_SCRIPT) { rawHeading ->
                        val heading = parseStringPayload(rawHeading)?.takeIf { it.isNotEmpty() }
                        val enriched = parsed.copy(nearestHeading = heading)
                        if (currentSelection == parsed) {
                            currentSelection = enriched
                            sourceView.refreshAnnotationMenu()
                            onSelection(enriched)
                        }
                    }
                } else {
                    onSelection(parsed)
                }
            }

            "noteTap" -> {
                val id = NotesBridgeParser.parseNoteTapId(payloadJson) ?: return
                if (inputs.notes.any { it.id == id }) {
                    coroutineScope.launch { controller.revealNote(id) }
                    onEditAnnotation(id)
                }
            }

            "notes" -> {
                val positions = NotesBridgeParser.parsePositions(payloadJson)
                if (positions.isNotEmpty()) {
                    onNotesRelocated(positions)
                }
            }

            "find" -> {
                controller.findController.handleBridgeMessage(payloadJson)
            }

            "drawDiagram" -> handleDrawDiagramAsync(sourceView, payloadJson)
            "documentThumbnail" -> handleDocumentThumbnailAsync(sourceView, payloadJson)

            "failed" -> {
                cancelWatchdog()
                onFail("WebMarkdown page reported failure: $payloadJson")
            }

            "log" -> {
                Log.d(TAG, "page: $payloadJson")
            }
        }
    }

    private fun handleDrawDiagramAsync(sourceView: AnnotatingAndroidWebView, envelopeJson: String) {
        val envelope = runCatching { JSONObject(envelopeJson) }.getOrNull() ?: return
        val reqId = envelope.optIntOrNull("requestId") ?: return
        val payload = envelope.optJSONObject("payload")
        if (payload == null || !matchesActiveRev(payload)) {
            rejectAsync(sourceView, reqId, "Inactive document")
            return
        }
        val source = payload.optStringOrNull("source")
        val id = payload.optIntOrNull("id")
        val dark = payload.optBoolean("dark", inputs.dark)
        if (source == null || id == null) {
            rejectAsync(sourceView, reqId, "Invalid diagram request")
            return
        }
        mermaidRenderer.draw(
            source = source,
            id = id,
            dark = dark,
            timeoutMs = timeoutMillis,
            onSuccess = { svg ->
                if (sourceView === activeWebView) {
                    resolveAsync(sourceView, reqId, WebJson.jsString(svg))
                }
            },
            onError = { err ->
                if (sourceView === activeWebView) {
                    rejectAsync(sourceView, reqId, err)
                }
            },
        )
    }

    private fun handleDocumentThumbnailAsync(sourceView: AnnotatingAndroidWebView, envelopeJson: String) {
        val envelope = runCatching { JSONObject(envelopeJson) }.getOrNull() ?: return
        val reqId = envelope.optIntOrNull("requestId") ?: return
        val payload = envelope.optJSONObject("payload")
        if (payload == null || !matchesActiveRev(payload)) {
            resolveAsync(sourceView, reqId, "null")
            return
        }
        val href = payload.optStringOrNull("href")
        if (href == null) {
            resolveAsync(sourceView, reqId, "null")
            return
        }
        val expectedRev = renderRevision
        coroutineScope.launch {
            try {
                val base64 = withContext(Dispatchers.IO) { loadDocumentThumbnail(href) }
                if (sourceView === activeWebView) {
                    val value = base64?.takeIf { renderRevision == expectedRev }
                    resolveAsync(sourceView, reqId, value?.let(WebJson::jsString) ?: "null")
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Document thumbnail request failed", error)
                if (sourceView === activeWebView) rejectAsync(sourceView, reqId, "Thumbnail unavailable")
            }
        }
    }

    private fun resolveAsync(view: WebView, reqId: Int, jsValueLiteral: String) {
        view.post {
            view.evaluateJavascript("window.__ahAndroidResolve && window.__ahAndroidResolve($reqId, $jsValueLiteral);", null)
        }
    }

    private fun rejectAsync(view: WebView, reqId: Int, errorMessage: String) {
        view.post {
            view.evaluateJavascript(
                "window.__ahAndroidReject && window.__ahAndroidReject($reqId, ${WebJson.jsString(errorMessage)});",
                null,
            )
        }
    }

    private fun handleHeightPayload(payloadJson: String, settled: Boolean) {
        val trimmed = payloadJson.trim()
        val height: Double = if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return
            if (!matchesActiveRev(obj)) return
            obj.optDoubleOrNull("height") ?: return
        } else {
            trimmed.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return
        }
        cancelWatchdog()
        lastDrawn?.let { onHeight(it.layout, height.toFloat(), settled) }
    }

    private fun matchesActiveRev(obj: JSONObject): Boolean {
        val msgLease = obj.optLong("lease", -1L)
        val msgRev = obj.optLong("rev", -1L)
        return msgLease == leaseId && msgRev == renderRevision
    }

    private fun parseStringPayload(rawJson: String?): String? {
        if (rawJson == null) return null
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        return runCatching {
            JSONObject("{\"v\":$trimmed}").optStringOrNull("v")
        }.getOrNull() ?: trimmed
    }

    private fun createWebViewClient(ownerView: AnnotatingAndroidWebView): WebViewClient =
        object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse = assetHandler.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean {
                val url = request.url?.toString().orEmpty()
                if (!request.isForMainFrame) {
                    val allowedFrame = url.startsWith("https://${HtmlSandboxRegistry.VIRTUAL_HOST}/") ||
                        url.startsWith("${HtmlSandboxRegistry.VIRTUAL_SCHEME}://") ||
                        url == "about:srcdoc" ||
                        url.startsWith("blob:") ||
                        url.startsWith("data:text/html;charset=UTF-8;base64,")
                    return !allowedFrame
                }
                // Never allow main-frame navigation away from index.html.
                if (url.isNotEmpty() &&
                    url != WebMarkdownAssetHandler.INDEX_URL &&
                    !url.startsWith("${WebMarkdownAssetHandler.INDEX_URL}#") &&
                    url != "about:blank"
                ) {
                    onLink(url)
                }
                return true
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (view === activeWebView && request.isForMainFrame) {
                    cancelWatchdog()
                    onFail("WebView load error: ${error.description}")
                }
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
            ): Boolean {
                if (view === activeWebView) {
                    cancelWatchdog()
                    releaseWebView(ownerView)
                    onRendererCrash()
                }
                return true
            }
        }

    private inner class AndroidBridgeInterface(
        private val ownerView: AnnotatingAndroidWebView,
    ) {
        @JavascriptInterface
        fun postMessage(name: String, payloadJson: String) {
            mainHandler.post {
                handleBridgeMessage(ownerView, name, payloadJson)
            }
        }
    }
}
