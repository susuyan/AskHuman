package com.naituw.humaninloop.webview

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.naituw.humaninloop.design.R as DesignR
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.UUID

/**
 * Pure Kotlin HTML document builder for [SourceTextViewer], producing a line-numbered monospaced
 * view with diff tinting, optional syntax highlighting via bundled `codeHighlight.js`, line-range
 * highlights, interactive line-range selection, and Find-in-Page (`htmlFindScript.js` + `find.js`).
 */
object SourceTextHtmlBuilder {
    const val SOURCE_HOST: String = "appassets.androidplatform.net"
    const val SOURCE_CSP: String =
        "default-src 'none'; script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval'; " +
            "style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'"

    private const val MAX_SYNTAX_HIGHLIGHT_BYTES = 512 * 1024

    fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length + text.length / 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Extracts 1-based inclusive [range] lines from [text].
     */
    fun extractLines(text: String, range: LineRange): String {
        val lines = splitLinesPreservingEmpty(text)
        if (lines.isEmpty()) return ""
        val startIdx = (range.start - 1).coerceIn(0, lines.lastIndex)
        val endIdx = (range.end - 1).coerceIn(startIdx, lines.lastIndex)
        return lines.subList(startIdx, endIdx + 1).joinToString("\n")
    }

    fun buildDocument(
        text: String,
        kind: SourceTextKind,
        language: String?,
        darkTheme: Boolean,
        fontSizePx: Float,
        highlightedLines: LineRange? = null,
        annotatedRanges: List<LineRange> = emptyList(),
        lineSelectionEnabled: Boolean = false,
        enableFind: Boolean = true,
    ): String {
        val lines = splitLinesPreservingEmpty(text)
        val effectiveKind = if (kind == SourceTextKind.Plain && isDiffLanguage(language)) {
            SourceTextKind.Diff
        } else {
            kind
        }
        val scheme = if (darkTheme) "dark" else "light"
        val fg = if (darkTheme) "#dedee2" else "#24292f"
        val gutterFg = if (darkTheme) "rgba(235,235,245,0.42)" else "rgba(60,60,67,0.45)"
        val gutterBorder = if (darkTheme) "rgba(255,255,255,0.08)" else "rgba(0,0,0,0.08)"
        val highlightBg = if (darkTheme) "rgba(255,190,40,0.24)" else "rgba(255,190,40,0.32)"
        val annBg = if (darkTheme) "rgba(191,90,242,0.18)" else "rgba(175,82,222,0.14)"
        val annBorder = if (darkTheme) "#bf5af2" else "#af52de"
        val addBg = if (darkTheme) "rgba(46,160,67,0.22)" else "rgba(46,160,67,0.14)"
        val addFg = if (darkTheme) "#7ee787" else "#116329"
        val delBg = if (darkTheme) "rgba(248,81,73,0.22)" else "rgba(248,81,73,0.14)"
        val delFg = if (darkTheme) "#ffa198" else "#82071e"
        val hunkBg = if (darkTheme) "rgba(56,139,253,0.18)" else "rgba(9,105,218,0.10)"
        val hunkFg = if (darkTheme) "#79c0ff" else "#0550ae"
        val digits = maxOf(2, lines.size.toString().length)
        val gutterWidthCh = digits + 2

        val bodyRows = StringBuilder(text.length + lines.size * 64)
        for (idx in lines.indices) {
            val lineNum = idx + 1
            val rawLine = lines[idx]
            val isHighlighted = highlightedLines != null && lineNum in highlightedLines.start..highlightedLines.end
            val isAnnotated = annotatedRanges.any { lineNum in it.start..it.end }
            val diffClass = if (effectiveKind == SourceTextKind.Diff) classifyDiffLine(rawLine) else ""
            val rowClasses = buildString {
                append("ln-row")
                if (diffClass.isNotEmpty()) append(' ').append(diffClass)
                if (isHighlighted) append(" is-hl")
                if (isAnnotated) append(" is-ann")
            }
            bodyRows.append("<div class=\"").append(rowClasses).append("\" data-line=\"").append(lineNum).append("\">")
            bodyRows.append("<span class=\"ln-num\" data-find-skip=\"\" data-line-btn=\"").append(lineNum).append("\">")
            bodyRows.append(lineNum).append("</span>")
            bodyRows.append("<span class=\"ln-code\">")
            if (isHighlighted) {
                bodyRows.append("<mark>").append(escapeHtml(rawLine)).append("</mark>")
            } else {
                bodyRows.append(escapeHtml(rawLine))
            }
            if (rawLine.isEmpty()) bodyRows.append('\n')
            bodyRows.append("</span></div>\n")
        }

        val canSyntaxHighlight = effectiveKind == SourceTextKind.Code &&
            !language.isNullOrBlank() &&
            text.length <= MAX_SYNTAX_HIGHLIGHT_BYTES

        val hlLangLiteral = WebJson.jsString(language.orEmpty().lowercase())
        val bridgeScript = """
            <script>
            (function(){
              "use strict";
              window.webkit = {
                messageHandlers: {
                  find: {
                    postMessage: function(m) {
                      try { if (window.AHSourceBridge) window.AHSourceBridge.postMessage("find", JSON.stringify(m)); } catch(e) {}
                    }
                  },
                  lineSelect: {
                    postMessage: function(m) {
                      try { if (window.AHSourceBridge) window.AHSourceBridge.postMessage("lineSelect", JSON.stringify(m)); } catch(e) {}
                    }
                  }
                }
              };
            })();
            </script>
        """.trimIndent()

        val findScripts = if (enableFind) {
            """
            <script src="/assets/webmarkdown/htmlFindScript.js"></script>
            <script src="/assets/webmarkdown/find.js"></script>
            """.trimIndent()
        } else {
            ""
        }

        val syntaxScripts = if (canSyntaxHighlight) {
            """
            <script src="/assets/webmarkdown/codeHighlight.js"></script>
            <script>
            (function(){
              "use strict";
              var lang = $hlLangLiteral;
              function applySyntax() {
                var hl = window.AHCodeHighlight;
                if (!hl || typeof hl.highlightCodeHtml !== "function") return;
                var nodes = document.querySelectorAll(".ln-code");
                var budget = { remaining: hl.MAX_DOCUMENT_HIGHLIGHT_SPANS || 30000 };
                for (var i = 0; i < nodes.length && budget.remaining > 0; i++) {
                  var node = nodes[i];
                  if (node.querySelector("mark")) continue;
                  var raw = node.textContent || "";
                  if (!raw || raw === "\n") continue;
                  var html = hl.highlightCodeHtml(raw, lang, budget);
                  if (html !== null) node.innerHTML = html;
                }
              }
              if (window.AHCodeHighlight && typeof window.AHCodeHighlight.ensureCodeHighlightLoaded === "function") {
                window.AHCodeHighlight.ensureCodeHighlightLoaded().then(applySyntax, function(){});
              }
            })();
            </script>
            """.trimIndent()
        } else {
            ""
        }

        val selectionScript = if (lineSelectionEnabled) {
            """
            <script>
            (function(){
              "use strict";
              var anchorLine = null;
              window.ahResetLineSelection = function() {
                anchorLine = null;
                document.querySelectorAll(".is-pick").forEach(function(row){ row.classList.remove("is-pick"); });
              };
              document.addEventListener("click", function(ev) {
                var btn = ev.target && ev.target.closest ? ev.target.closest("[data-line-btn]") : null;
                if (!btn) return;
                var line = parseInt(btn.getAttribute("data-line-btn"), 10);
                if (!line || line < 1) return;
                if (anchorLine === null) {
                  anchorLine = line;
                  document.querySelectorAll(".ln-row.is-pick").forEach(function(r){ r.classList.remove("is-pick"); });
                  var row = btn.closest(".ln-row");
                  if (row) row.classList.add("is-pick");
                  window.webkit.messageHandlers.lineSelect.postMessage({ start: line, end: line });
                } else {
                  var s = Math.min(anchorLine, line);
                  var e = Math.max(anchorLine, line);
                  anchorLine = null;
                  document.querySelectorAll(".ln-row").forEach(function(r){
                    var n = parseInt(r.getAttribute("data-line"), 10);
                    r.classList.toggle("is-pick", n >= s && n <= e);
                  });
                  window.webkit.messageHandlers.lineSelect.postMessage({ start: s, end: e });
                }
              });
            })();
            </script>
            """.trimIndent()
        } else {
            ""
        }

        return """
            <!doctype html>
            <html data-theme="$scheme">
            <head>
            <meta charset="utf-8">
            <meta http-equiv="Content-Security-Policy" content="$SOURCE_CSP">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <meta name="color-scheme" content="$scheme">
            <style>
            html { -webkit-text-size-adjust: none; background: transparent; color-scheme: $scheme; }
            body { margin: 0; padding: 8px 0 24px; background: transparent; color: $fg; font: ${fontSizePx}px/1.48 ui-monospace, "Roboto Mono", Menlo, monospace; }
            .src-wrap { min-width: 100%; width: max-content; }
            .ln-row { display: flex; align-items: stretch; padding-right: 16px; }
            .ln-num { flex: 0 0 ${gutterWidthCh}ch; text-align: right; padding: 0 10px 0 8px; color: $gutterFg; border-right: 1px solid $gutterBorder; user-select: none; -webkit-user-select: none; cursor: ${if (lineSelectionEnabled) "pointer" else "default"}; font-variant-numeric: tabular-nums; }
            .ln-code { flex: 1 1 auto; padding-left: 12px; white-space: pre; tab-size: 4; user-select: text; -webkit-user-select: text; }
            .ln-row.is-hl { background: $highlightBg; }
            .ln-row.is-ann { background: $annBg; box-shadow: inset 3px 0 0 $annBorder; }
            .ln-row.diff-add { background: $addBg; color: $addFg; }
            .ln-row.diff-del { background: $delBg; color: $delFg; }
            .ln-row.diff-hunk { background: $hunkBg; color: $hunkFg; font-weight: 600; }
            .ln-row.diff-meta { color: $gutterFg; font-weight: 600; }
            .ln-row.is-pick { background: $highlightBg; box-shadow: inset 3px 0 0 $annBorder; }
            mark { background: transparent; color: inherit; scroll-margin-top: 64px; }
            .ah-hl { color: var(${if (darkTheme) "--hl-d" else "--hl-l"}, inherit); }
            </style>
            $bridgeScript
            $findScripts
            </head>
            <body>
            <div class="src-wrap">
            $bodyRows
            </div>
            $syntaxScripts
            $selectionScript
            <script>
            window.ahSetSourceAnnotations = function(ranges) {
              const rows = document.querySelector(".src-wrap").children;
              document.querySelectorAll(".is-ann").forEach(row => row.classList.remove("is-ann"));
              for (const [start, end] of ranges) {
                for (let i = start - 1; i < Math.min(end, rows.length); i++) rows[i].classList.add("is-ann");
              }
            };
            </script>
            </body>
            </html>
        """.trimIndent()
    }

    internal fun classifyDiffLine(line: String): String = when {
        line.startsWith("@@") -> "diff-hunk"
        line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff --git") -> "diff-meta"
        line.startsWith("+") -> "diff-add"
        line.startsWith("-") -> "diff-del"
        else -> ""
    }

    private fun isDiffLanguage(language: String?): Boolean {
        val l = language?.lowercase()?.trim() ?: return false
        return l == "diff" || l == "patch"
    }

    private fun splitLinesPreservingEmpty(text: String): List<String> {
        if (text.isEmpty()) return listOf("")
        return text.split(Regex("\r\n|\n|\r"))
    }
}

/**
 * Monospace line-numbered source viewer for code, unified diffs, plain text, and large-file
 * fallback attachments (mirroring iOS `SourceTextView.swift` with enhanced line numbers, diff
 * tinting, bundled syntax highlighting, annotation line selection, and Find-in-Page highlight).
 */
@Composable
fun SourceTextViewer(
    text: String,
    modifier: Modifier = Modifier,
    kind: SourceTextKind = SourceTextKind.Plain,
    language: String? = null,
    darkTheme: Boolean = isSystemInDarkTheme(),
    highlightedLines: LineRange? = null,
    annotatedRanges: List<LineRange> = emptyList(),
    degradationNotice: String? = null,
    findController: WebFindController? = null,
    onSelectLineRange: ((range: LineRange, snippet: String) -> Unit)? = null,
    onRenderProcessFallback: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    val selectionEnabled = onSelectLineRange != null
    var selectedRange by remember(text, selectionEnabled) { mutableStateOf<LineRange?>(null) }
    val latestOnFallback by rememberUpdatedState(onRenderProcessFallback)

    var webViewFailed by remember(text) { mutableStateOf(false) }

    val host = remember(context, text, selectionEnabled, findController) {
        SourceTextWebHost(
            context = context.applicationContext,
            findController = findController,
            onLineRangeSelected = { selectedRange = it },
            onProcessTerminated = {
                webViewFailed = true
                latestOnFallback?.invoke()
            },
        )
    }

    fun resetSelection() {
        selectedRange = null
        host.clearSelection()
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (!degradationNotice.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        text = degradationNotice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }

        if (webViewFailed) {
            // Graceful Compose fallback when WebView renderer process is terminated under memory pressure.
            SelectionContainer(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text(
                    text = text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                )
            }
        } else {
            selectedRange?.let { range ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(range.formatLabel(), modifier = Modifier.weight(1f))
                    TextButton(onClick = ::resetSelection) { Text(stringResource(DesignR.string.cancel)) }
                    TextButton(onClick = {
                        resetSelection()
                        onSelectLineRange?.invoke(range, SourceTextHtmlBuilder.extractLines(text, range))
                    }) { Text(stringResource(DesignR.string.html_annotate_uselabel)) }
                }
            }
            key(host) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx -> host.createWebView(ctx) },
                    update = { view ->
                        host.update(
                            view = view,
                            text = text,
                            kind = kind,
                            language = language,
                            darkTheme = darkTheme,
                            fontSizePx = 13f * fontScale.coerceIn(0.6f, 2.5f),
                            highlightedLines = highlightedLines,
                            annotatedRanges = annotatedRanges,
                            lineSelectionEnabled = onSelectLineRange != null,
                            enableFind = findController != null,
                        )
                    },
                    onRelease = { view -> host.releaseWebView(view) },
                )
            }
        }
    }
}

private class SourceTextWebHost(
    private val context: Context,
    private val findController: WebFindController?,
    private val onLineRangeSelected: (LineRange) -> Unit,
    private val onProcessTerminated: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val assetLoader = WebViewAssetLoader.Builder()
        .setDomain(SourceTextHtmlBuilder.SOURCE_HOST)
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    private var webView: WebView? = null
    private var currentDocToken: String = ""
    private var currentDocBytes: ByteArray = ByteArray(0)
    private var lastRenderKey: String? = null
    private var lastTextRef: String? = null
    private var scrollToHighlightPending: Boolean = false
    private var annotations: List<LineRange> = emptyList()
    private var pageReady = false

    fun clearSelection() {
        webView?.evaluateJavascript("window.ahResetLineSelection?.()", null)
    }

    private fun updateMarkers(view: WebView) {
        val ranges = annotations.joinToString(prefix = "[", postfix = "]") { "[${it.start},${it.end}]" }
        view.evaluateJavascript("window.ahSetSourceAnnotations($ranges)", null)
    }

    fun createWebView(ctx: Context): WebView {
        val view = WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            WebViewHardening.configureOfflineWebView(
                webView = this,
                javaScriptEnabled = true,
                transparentBackground = true,
            )
            addJavascriptInterface(SourceBridge(this), "AHSourceBridge")
            webViewClient = createClient()
        }
        webView = view
        findController?.attach(view, ready = false)
        return view
    }

    fun update(
        view: WebView,
        text: String,
        kind: SourceTextKind,
        language: String?,
        darkTheme: Boolean,
        fontSizePx: Float,
        highlightedLines: LineRange?,
        annotatedRanges: List<LineRange>,
        lineSelectionEnabled: Boolean,
        enableFind: Boolean,
    ) {
        if (view !== webView) return
        val key = "$kind|$language|$darkTheme|$fontSizePx|$highlightedLines|$lineSelectionEnabled|$enableFind"
        val markersChanged = annotations != annotatedRanges
        annotations = annotatedRanges.toList()
        if (lastRenderKey == key && lastTextRef == text) {
            if (markersChanged && pageReady) updateMarkers(view)
            return
        }
        pageReady = false
        lastRenderKey = key
        lastTextRef = text
        scrollToHighlightPending = highlightedLines != null

        val html = SourceTextHtmlBuilder.buildDocument(
            text = text,
            kind = kind,
            language = language,
            darkTheme = darkTheme,
            fontSizePx = fontSizePx,
            highlightedLines = highlightedLines,
            lineSelectionEnabled = lineSelectionEnabled,
            enableFind = enableFind,
        )
        currentDocToken = UUID.randomUUID().toString().replace("-", "")
        currentDocBytes = html.toByteArray(Charsets.UTF_8)
        view.loadUrl("https://${SourceTextHtmlBuilder.SOURCE_HOST}/source/$currentDocToken")
    }

    fun releaseWebView(view: WebView) {
        if (webView === view) webView = null
        findController?.detach(view)
        view.removeJavascriptInterface("AHSourceBridge")
        view.webViewClient = WebViewClient()
        view.stopLoading()
        view.destroy()
    }

    private fun createClient(): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse {
            val uri = request.url
            if (uri.scheme == "https" && uri.host == SourceTextHtmlBuilder.SOURCE_HOST) {
                val path = uri.path.orEmpty()
                if (path == "/source/$currentDocToken") {
                    val bytes = currentDocBytes
                    return WebResourceResponse(
                        "text/html",
                        "utf-8",
                        200,
                        "OK",
                        mapOf(
                            "Content-Type" to "text/html; charset=utf-8",
                            "Content-Length" to bytes.size.toString(),
                            "Content-Security-Policy" to SourceTextHtmlBuilder.SOURCE_CSP,
                            "Cache-Control" to "no-store",
                        ),
                        ByteArrayInputStream(bytes),
                    )
                }
                if (path.startsWith("/assets/")) {
                    return assetLoader.shouldInterceptRequest(uri)
                        ?: WebMarkdownAssetHandler.emptyResponse(404, "Not Found")
                }
            }
            return WebMarkdownAssetHandler.emptyResponse(403, "Forbidden")
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean = true

        override fun onPageFinished(view: WebView, url: String?) {
            if (view !== webView || url?.endsWith("/$currentDocToken") != true) return
            pageReady = true
            if (annotations.isNotEmpty()) updateMarkers(view)
            if (scrollToHighlightPending) {
                scrollToHighlightPending = false
                view.evaluateJavascript(
                    "var m=document.querySelector('mark');if(m&&m.scrollIntoView)m.scrollIntoView({block:'center',inline:'start'});",
                    null,
                )
            }
            findController?.markReady()
        }

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            if (view === webView) {
                onProcessTerminated()
            }
            return true
        }
    }

    private inner class SourceBridge(private val ownerView: WebView) {
        @JavascriptInterface
        fun postMessage(name: String, payloadJson: String) {
            mainHandler.post {
                if (ownerView !== webView) return@post
                when (name) {
                    "find" -> findController?.handleBridgeMessage(payloadJson)
                    "lineSelect" -> {
                        val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return@post
                        val s = obj.optIntOrNull("start") ?: return@post
                        val e = obj.optIntOrNull("end") ?: return@post
                        if (s >= 1 && e >= s) {
                            onLineRangeSelected(LineRange(s, e))
                        }
                    }
                }
            }
        }
    }
}
