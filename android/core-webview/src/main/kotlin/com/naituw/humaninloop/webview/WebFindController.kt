package com.naituw.humaninloop.webview

import android.graphics.Rect
import android.webkit.WebView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * Location of the currently highlighted Find match in CSS pixel coordinates relative to the WebView.
 */
data class FindMatchRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

/**
 * Keyboard shortcut forwarded from `find.js` / `htmlFindScript.js` when a hardware keyboard is attached.
 */
data class FindKeyEvent(
    val key: KeyName,
    val metaKey: Boolean,
    val ctrlKey: Boolean,
    val shiftKey: Boolean,
    val altKey: Boolean,
) {
    enum class KeyName(val wireValue: String) {
        Find("f"),
        Next("g"),
        Escape("Escape"),
        ;

        companion object {
            fun fromWire(raw: String?): KeyName? = entries.firstOrNull { it.wireValue == raw }
        }
    }
}

/**
 * Current state of an in-page Find session inside a WebView.
 */
data class WebFindState(
    val query: String = "",
    val caseSensitive: Boolean = false,
    val totalMatches: Int = 0,
    val currentIndex: Int? = null,
    val lastMatchRect: FindMatchRect? = null,
) {
    val isActive: Boolean get() = query.isNotEmpty()
}

/**
 * Coordinates in-page search with bundled `find.js` + `htmlFindScript.js`, mirroring iOS
 * `WebFindEndpoint.swift` and `WebFindParticipants.swift`.
 *
 * Works uniformly for [WebMarkdownView], [HtmlSandboxViewer], and [SourceTextViewer].
 */
class WebFindController(
    private val onRevealMatch: ((FindMatchRect) -> Unit)? = null,
    private val onKeyShortcut: ((FindKeyEvent) -> Unit)? = null,
    private val onRevealRect: ((topPx: Float, bottomPx: Float) -> Unit)? = null,
) {
    private val _state = MutableStateFlow(WebFindState())
    val state: StateFlow<WebFindState> = _state.asStateFlow()

    @Volatile
    private var webView: WebView? = null

    @Volatile
    private var pageReady: Boolean = false

    private var seq: Int = 0

    internal fun attach(view: WebView, ready: Boolean = false) {
        webView = view
        pageReady = ready
        if (ready && _state.value.isActive) {
            replayActiveSearch()
        }
    }

    internal fun markReady() {
        pageReady = true
        if (_state.value.isActive) {
            replayActiveSearch()
        }
    }

    internal fun detach(view: WebView) {
        if (webView === view) {
            webView = null
            pageReady = false
        }
    }

    /**
     * Starts or updates an in-page search query.
     */
    fun start(query: String, caseSensitive: Boolean = false) {
        val current = _state.value
        if (query.isEmpty()) {
            stop()
            return
        }
        _state.value = current.copy(
            query = query,
            caseSensitive = caseSensitive,
            totalMatches = 0,
            currentIndex = null,
            lastMatchRect = null,
        )
        if (!pageReady || webView == null) return
        val currentSeq = ++seq
        evaluate("AHFind.start(${WebJson.jsString(query)}, ${if (caseSensitive) "true" else "false"}, $currentSeq)")
    }

    /**
     * Selects a specific 0-based match index (`null` clears active highlight while keeping all hits).
     */
    fun select(index: Int?, navigate: Boolean = true) {
        if (!_state.value.isActive || !pageReady || webView == null) return
        val currentSeq = ++seq
        val jsIndex = index ?: -1
        evaluate("AHFind.select($jsIndex, ${if (navigate) "true" else "false"}, $currentSeq)")
    }

    /**
     * Advances to the next match (wrapping around from last to first).
     */
    fun next() {
        val s = _state.value
        if (!s.isActive || s.totalMatches <= 0) return
        val target = when (val cur = s.currentIndex) {
            null -> 0
            else -> (cur + 1) % s.totalMatches
        }
        select(target, navigate = true)
    }

    /**
     * Moves to the previous match (wrapping around from first to last).
     */
    fun previous() {
        val s = _state.value
        if (!s.isActive || s.totalMatches <= 0) return
        val target = when (val cur = s.currentIndex) {
            null -> s.totalMatches - 1
            else -> (cur - 1 + s.totalMatches) % s.totalMatches
        }
        select(target, navigate = true)
    }

    /**
     * Clears all Find highlights and resets search state.
     */
    fun stop() {
        val wasActive = _state.value.isActive
        seq += 1
        _state.value = WebFindState()
        if (wasActive && pageReady && webView != null) {
            evaluate("AHFind.stop()")
        }
    }

    /**
     * Reads the current WebView text selection so Find bars can prefill from selected text.
     */
    suspend fun selectedText(): String? {
        val view = webView ?: return null
        if (!pageReady) return null
        return suspendCancellableCoroutine { cont ->
            view.post {
                view.evaluateJavascript(
                    "(function(){return typeof AHFind==='object'&&typeof AHFind.selection==='function'?AHFind.selection():'';})()",
                ) { raw ->
                    if (!cont.isActive) return@evaluateJavascript
                    val parsed = parseJsStringResult(raw)
                    cont.resume(parsed?.takeIf { it.isNotEmpty() })
                }
            }
        }
    }

    /**
     * Consumes a `find` bridge message JSON string emitted by `find.js`.
     */
    fun handleBridgeMessage(payloadJson: String) {
        val json = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
        handleBridgeObject(json)
    }

    fun handleBridgeObject(json: JSONObject) {
        when (json.optStringOrNull("type")) {
            "result" -> {
                val msgSeq = json.optIntOrNull("seq") ?: return
                if (msgSeq != seq) return
                val total = json.optIntOrNull("total") ?: return
                if (total < 0) return
                val rawCurrent = json.optIntOrNull("current")
                val validCurrent = rawCurrent?.takeIf { it in 0 until total }
                val rect = parseRect(json.optJSONObject("rect"))
                val prev = _state.value
                // If total > 0 and nothing is selected yet after initial start, keep reported current.
                _state.value = prev.copy(
                    totalMatches = total,
                    currentIndex = validCurrent,
                    lastMatchRect = rect ?: prev.lastMatchRect,
                )
                if (rect != null && validCurrent != null) {
                    onRevealMatch?.invoke(rect)
                    webView?.let { reveal(it, rect.top, rect.height) }
                }
            }

            "key" -> {
                val keyName = FindKeyEvent.KeyName.fromWire(json.optStringOrNull("key")) ?: return
                val event = FindKeyEvent(
                    key = keyName,
                    metaKey = json.optBoolean("metaKey", false),
                    ctrlKey = json.optBoolean("ctrlKey", false),
                    shiftKey = json.optBoolean("shiftKey", false),
                    altKey = json.optBoolean("altKey", false),
                )
                onKeyShortcut?.invoke(event)
            }
        }
    }

    internal fun reveal(view: WebView, topCss: Float, heightCss: Float) {
        if (view !== webView) return
        val density = view.resources.displayMetrics.density
        val top = topCss * density
        val bottom = top + heightCss * density
        val callback = (view as? AnnotatingAndroidWebView)?.onRevealRect ?: onRevealRect
        callback?.invoke(top, bottom)
        if (view is AnnotatingAndroidWebView && view.embeddedInParentScroller) {
            if (callback == null) {
                view.requestRectangleOnScreen(Rect(0, top.toInt(), view.width, kotlin.math.ceil(bottom).toInt()))
            }
        } else if (top < 0f || bottom > view.height) {
            // htmlFindScript reports viewport coordinates after scrolling nested containers.
            view.scrollBy(0, ((top + bottom - view.height) / 2f).toInt())
        }
    }

    private fun replayActiveSearch() {
        val s = _state.value
        if (!s.isActive) return
        val currentSeq = ++seq
        evaluate("AHFind.start(${WebJson.jsString(s.query)}, ${if (s.caseSensitive) "true" else "false"}, $currentSeq)")
    }

    private fun evaluate(command: String) {
        val view = webView ?: return
        val guarded = "typeof AHFind === 'object' ? ($command, 1) : 0"
        view.post {
            view.evaluateJavascript(guarded, null)
        }
    }

    companion object {
        internal fun parseRect(obj: JSONObject?): FindMatchRect? {
            if (obj == null) return null
            val top = obj.optDoubleOrNull("top") ?: return null
            val left = obj.optDoubleOrNull("left") ?: return null
            val width = obj.optDoubleOrNull("width") ?: return null
            val height = obj.optDoubleOrNull("height") ?: return null
            return FindMatchRect(
                left = left.toFloat(),
                top = top.toFloat(),
                width = width.coerceAtLeast(0.0).toFloat(),
                height = height.coerceAtLeast(0.0).toFloat(),
            )
        }

        private fun parseJsStringResult(raw: String?): String? {
            if (raw == null || raw == "null") return null
            return runCatching {
                JSONObject("{\"v\":$raw}").optStringOrNull("v")
            }.getOrNull()
        }
    }
}
