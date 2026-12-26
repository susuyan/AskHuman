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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.naituw.humaninloop.design.R as DesignR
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
        val offsetDp = suspendCancellableCoroutine<Float?> { cont ->
            view.post {
                view.evaluateJavascript(NotesBridgeParser.locateScript(noteId)) { raw ->
                    if (!cont.isActive) return@evaluateJavascript
                    val value = raw?.trim()?.toFloatOrNull()
                    cont.resume(if (value != null && value.isFinite() && value >= 0f) value else null)
                }
            }
        } ?: return false

        onScrollToOffsetDp?.invoke(offsetDp)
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
    val latestNotes by rememberUpdatedState(notes)
    val latestPending by rememberUpdatedState(pendingAnchor)
    val latestAnnotatable by rememberUpdatedState(annotatable)
    val latestMaxAnnotations by rememberUpdatedState(maxAnnotations)
    val latestIsAttachmentDoc by rememberUpdatedState(isAttachmentDocument)
    val latestAllowsHtmlAnn by rememberUpdatedState(allowsHtmlAnnotations)
    val latestHtmlCounts by rememberUpdatedState(htmlAnnotationCounts)
    val latestTodoRefs by rememberUpdatedState(todoRefs)
    val latestStrings by rememberUpdatedState(strings)
    val latestTableSurface by rememberUpdatedState(tableSurfaceCss)
    val latestDark by rememberUpdatedState(darkTheme)
    val latestFontScale by rememberUpdatedState(fontScale)
    val latestText by rememberUpdatedState(text)

    var phase by remember { mutableStateOf(if (enabled) WebRenderPhase.Loading else WebRenderPhase.Failed) }
    var heightDp by remember {
        mutableFloatStateOf(WebHeightsCache.get(text, fontScale) ?: WebHeightsCache.PLACEHOLDER_DP)
    }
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

    LaunchedEffect(text, fontScale) {
        if (phase == WebRenderPhase.Loading) {
            WebHeightsCache.get(text, fontScale)?.let { cached ->
                heightDp = cached
            }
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

    val displayedHeightDp by animateDpAsState(
        targetValue = heightDp.coerceAtLeast(WebHeightsCache.PLACEHOLDER_DP).dp,
        animationSpec = if (animateHeight) tween(durationMillis = 180) else tween(durationMillis = 0),
        label = "webMarkdownHeight",
    )

    if (!enabled || phase == WebRenderPhase.Failed) {
        LaunchedEffect(Unit) { notifySettled() }
        Box(modifier = modifier.fillMaxWidth()) {
            fallback(text)
        }
        return
    }

    val runtime = remember(context) {
        WebMarkdownRuntime(
            context = context,
            coroutineScope = coroutineScope,
            controller = controller,
            onHeight = { newHeightDp, settled ->
                val clamped = newHeightDp.coerceIn(0f, WebHeightsCache.MAX_HEIGHT_DP)
                if (kotlin.math.abs(heightDp - clamped) > 0.5f) {
                    heightDp = clamped
                }
                WebHeightsCache.put(latestText, clamped, latestFontScale)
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

    // Keep runtime snapshot synchronized with Compose state before render/push checks.
    runtime.syncInputs(
        text = text,
        dark = darkTheme,
        fontScale = fontScale,
        tableSurfaceCss = tableSurfaceCss,
        notes = notes,
        pending = pendingAnchor,
        annotatable = annotatable,
        maxAnnotations = maxAnnotations,
        isAttachmentDocument = isAttachmentDocument,
        allowsHtmlAnnotations = allowsHtmlAnnotations,
        htmlAnnotationCounts = htmlAnnotationCounts,
        todoRefs = todoRefs,
        inlineFiles = inlineFiles,
        strings = strings,
        leaseId = leaseId,
    )

    DisposableEffect(runtime) {
        onDispose {
            runtime.dispose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(displayedHeightDp),
    ) {
        key(webViewGeneration) {
            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(displayedHeightDp)
                    .alpha(if (phase == WebRenderPhase.Loading) 0f else 1f),
                factory = { ctx ->
                    runtime.createWebView(ctx)
                },
                update = { view ->
                    runtime.updateWebView(view)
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

private class WebMarkdownRuntime(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    private val controller: WebMarkdownController,
    private val onHeight: (Float, Boolean) -> Unit,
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
        val text: String,
        val dark: Boolean,
        val fontScaleBucket: Int,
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
    private var leaseId: Long = 1L
    private var watchdogJob: Job? = null

    private var currentText: String = ""
    private var currentDark: Boolean = false
    private var currentFontScale: Float = 1f
    private var currentTableSurface: String = ""
    private var currentNotes: List<WebNoteItem> = emptyList()
    private var currentPending: WebNoteAnchor? = null
    private var currentAnnotatable: Boolean = false
    private var currentMaxAnnotations: Int = WebAnnotationLimits.MAX_MESSAGE_ANNOTATIONS
    private var currentIsAttachmentDoc: Boolean = false
    private var currentAllowsHtmlAnnotations: Boolean = false
    private var currentHtmlCounts: Map<String, Int> = emptyMap()
    private var currentTodoRefs: Map<String, String> = emptyMap()
    private var currentInlineFiles: WebInlineFilesConfig = WebInlineFilesConfig()
    private var currentStrings: WebMarkdownStrings = WebMarkdownStrings()

    private var lastDrawn: RenderSignature? = null
    private var sentNotes: List<WebNoteItem> = emptyList()
    private var sentPending: WebNoteAnchor? = null
    private var sentInlineCounts: Map<String, Int> = emptyMap()
    private var sentAllowsHtml: Boolean = false
    private var sentHtmlCounts: Map<String, Int> = emptyMap()

    private var currentSelection: WebNoteSelection? = null
    private var hasHtmlSelection: Boolean = false

    fun syncInputs(
        text: String,
        dark: Boolean,
        fontScale: Float,
        tableSurfaceCss: String,
        notes: List<WebNoteItem>,
        pending: WebNoteAnchor?,
        annotatable: Boolean,
        maxAnnotations: Int,
        isAttachmentDocument: Boolean,
        allowsHtmlAnnotations: Boolean,
        htmlAnnotationCounts: Map<String, Int>,
        todoRefs: Map<String, String>,
        inlineFiles: WebInlineFilesConfig,
        strings: WebMarkdownStrings,
        leaseId: Long,
    ) {
        currentText = text
        currentDark = dark
        currentFontScale = fontScale
        currentTableSurface = tableSurfaceCss
        currentNotes = notes
        currentPending = pending
        currentAnnotatable = annotatable
        currentMaxAnnotations = maxAnnotations
        currentIsAttachmentDoc = isAttachmentDocument
        currentAllowsHtmlAnnotations = allowsHtmlAnnotations
        currentHtmlCounts = htmlAnnotationCounts
        currentTodoRefs = todoRefs
        currentInlineFiles = inlineFiles
        currentStrings = strings
        this.leaseId = leaseId
    }

    fun createWebView(ctx: Context): AnnotatingAndroidWebView {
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

    fun updateWebView(view: AnnotatingAndroidWebView) {
        if (view !== activeWebView) return
        view.annotateLabel = currentStrings.annotateHtml
        view.editAnnotationLabel = runCatching {
            context.getString(DesignR.string.edit_annotation)
        }.getOrDefault(view.editAnnotationLabel)
        view.limitReachedLabelProvider = { limit ->
            runCatching {
                context.getString(DesignR.string.annotation_limit_reached_arg, limit)
            }.getOrDefault("Annotation limit reached ($limit)")
        }
        if (pageReady) {
            renderIfNeeded(view)
            pushIncrementalUpdates(view)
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
        if (hasHtmlSelection && currentAllowsHtmlAnnotations) {
            return AnnotationMenuOffer.InlineHtml
        }
        return NotesBridgeParser.menuOfferFor(
            selection = currentSelection,
            annotatable = currentAnnotatable,
            existingNoteIds = currentNotes.mapTo(HashSet()) { it.id },
            annotationCount = currentNotes.size,
            maxAnnotations = currentMaxAnnotations,
        )
    }

    private fun handleMenuChosen(offer: AnnotationMenuOffer) {
        when (offer) {
            AnnotationMenuOffer.InlineHtml -> controller.captureHtmlSelection()
            is AnnotationMenuOffer.Add -> onAddAnnotation(offer.selection)
            is AnnotationMenuOffer.Edit -> onEditAnnotation(offer.noteId)
            is AnnotationMenuOffer.LimitReached -> Unit
        }
    }

    private fun renderIfNeeded(view: AnnotatingAndroidWebView) {
        if (!pageReady) return
        val signature = RenderSignature(
            text = currentText,
            dark = currentDark,
            fontScaleBucket = kotlin.math.round(currentFontScale * 100f).toInt(),
            tableSurfaceCss = currentTableSurface,
            inlineMap = currentInlineFiles.inlineMap,
            attachmentLinks = currentInlineFiles.attachmentLinks,
            projectFileLinks = currentInlineFiles.projectFileLinks,
            inlineAutoUpgrade = currentInlineFiles.inlineAutoUpgrade,
            todoRefs = currentTodoRefs,
            strings = currentStrings,
        )
        if (lastDrawn == signature) return
        lastDrawn = signature

        renderRevision += 1L
        val rev = renderRevision
        val lease = leaseId
        sentNotes = currentNotes
        sentPending = currentPending
        sentInlineCounts = currentInlineFiles.annotationCounts
        sentAllowsHtml = currentAllowsHtmlAnnotations
        sentHtmlCounts = currentHtmlCounts
        hasHtmlSelection = false
        currentSelection = null

        val optionsJson = buildString {
            append("{")
            append("strings:").append(currentStrings.toJsonObject().toString())
            append(",dark:").append(if (currentDark) "true" else "false")
            append(",viewport:[0,0]")
            append(",inlineMap:").append(WebJson.inlineMapToJson(currentInlineFiles.inlineMap))
            append(",projectFileLinks:").append(if (currentInlineFiles.projectFileLinks) "true" else "false")
            append(",attachmentLinks:").append(if (currentInlineFiles.attachmentLinks) "true" else "false")
            append(",inlineAutoUpgrade:").append(if (currentInlineFiles.inlineAutoUpgrade) "true" else "false")
            append(",blockLimit:").append(WebAnnotationLimits.MAX_COPY_AND_EXPAND_UTF16)
            append(",lease:").append(lease)
            append(",rev:").append(rev)
            append(",notes:").append(WebJson.notesToJson(currentNotes))
            append(",pending:").append(WebJson.anchorToJson(currentPending))
            append(",allowsHtmlAnnotations:").append(if (currentAllowsHtmlAnnotations) "true" else "false")
            append(",htmlAnnotationCounts:").append(WebJson.intMapToJson(currentHtmlCounts))
            append(",todoRefs:").append(WebJson.stringMapToJson(currentTodoRefs))
            append(",tableSurface:").append(WebJson.jsString(currentTableSurface))
            append("}")
        }

        val configureScript = "if(window.__ahAndroidConfigure)window.__ahAndroidConfigure(${if (currentDark) "true" else "false"}, $currentFontScale);"
        val renderScript = "$configureScript AH.render(${WebJson.jsString(currentText)}, $optionsJson);"
        view.evaluateJavascript(renderScript, null)
    }

    private fun pushIncrementalUpdates(view: AnnotatingAndroidWebView) {
        if (!pageReady) return
        if (sentInlineCounts != currentInlineFiles.annotationCounts) {
            sentInlineCounts = currentInlineFiles.annotationCounts
            view.evaluateJavascript(
                "window.AH && window.AH.setInlineBadges && window.AH.setInlineBadges(${WebJson.intMapToJson(sentInlineCounts)})",
                null,
            )
        }
        if (sentNotes != currentNotes) {
            sentNotes = currentNotes
            view.evaluateJavascript(NotesBridgeParser.setNotesScript(sentNotes), null)
        }
        if (sentPending != currentPending) {
            sentPending = currentPending
            view.evaluateJavascript(NotesBridgeParser.setPendingScript(sentPending), null)
        }
        if (sentAllowsHtml != currentAllowsHtmlAnnotations || sentHtmlCounts != currentHtmlCounts) {
            sentAllowsHtml = currentAllowsHtmlAnnotations
            sentHtmlCounts = currentHtmlCounts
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
                val item = WideBlockItem.fromExpandJson(obj, currentText) ?: return
                onExpand(item)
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
            }

            "selection" -> {
                val parsed = NotesBridgeParser.parseSelection(payloadJson)
                currentSelection = parsed
                if (parsed != null && currentIsAttachmentDoc) {
                    sourceView.evaluateJavascript(NotesBridgeParser.NEAREST_HEADING_SCRIPT) { rawHeading ->
                        val heading = parseStringPayload(rawHeading)?.takeIf { it.isNotEmpty() }
                        val enriched = parsed.copy(nearestHeading = heading)
                        if (currentSelection == parsed) {
                            currentSelection = enriched
                        }
                        onSelection(enriched)
                    }
                } else {
                    onSelection(parsed)
                }
            }

            "noteTap" -> {
                val id = NotesBridgeParser.parseNoteTapId(payloadJson) ?: return
                if (currentNotes.any { it.id == id }) {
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
        val dark = payload.optBoolean("dark", currentDark)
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
            val base64 = runCatching {
                withContext(Dispatchers.IO) { loadDocumentThumbnail(href) }
            }.getOrNull()
            if (sourceView === activeWebView && renderRevision == expectedRev) {
                val valueLiteral = if (base64 != null) WebJson.jsString(base64) else "null"
                resolveAsync(sourceView, reqId, valueLiteral)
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
        onHeight(height.toFloat(), settled)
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
