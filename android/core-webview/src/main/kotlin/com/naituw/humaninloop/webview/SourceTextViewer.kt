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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.naituw.humaninloop.protocol.TextAttachmentEntry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Character-precise source selection reported by `source.js` when `annotatable = true`.
 */
data class SourceSelection(
    val start: Int,
    val end: Int,
    val quote: String,
    val lineStart: Int,
    val lineEnd: Int,
    val overlapId: Int? = null,
) {
    companion object {
        fun parse(payload: JSONObject?): SourceSelection? {
            if (payload == null) return null
            val quote = payload.optStringOrNull("quote") ?: return null
            val start = payload.optIntOrNull("start") ?: return null
            val end = payload.optIntOrNull("end") ?: return null
            if (quote.isBlank() || start < 0 || end <= start) return null
            val lineStart = payload.optIntOrNull("lineStart") ?: return null
            val lineEnd = payload.optIntOrNull("lineEnd") ?: return null
            if (lineStart < 1 || lineEnd < lineStart) return null
            return SourceSelection(
                start = start,
                end = end,
                quote = quote,
                lineStart = lineStart,
                lineEnd = lineEnd,
                overlapId = payload.optIntOrNull("overlapId"),
            )
        }
    }
}

/**
 * Placed source annotation marker consumed by `AHSource.render` / `AHSource.setNotes`.
 */
data class SourceNote(
    val id: Int,
    val start: Int,
    val end: Int,
    val quote: String,
) {
    companion object {
        private fun lineOffsetBounds(text: String): Pair<IntArray, IntArray> {
            val starts = ArrayList<Int>()
            val ends = ArrayList<Int>()
            var pos = 0
            starts.add(0)
            while (pos < text.length) {
                val ch = text[pos]
                if (ch == '\r') {
                    ends.add(pos)
                    pos += if (pos + 1 < text.length && text[pos + 1] == '\n') 2 else 1
                    starts.add(pos)
                } else if (ch == '\n') {
                    ends.add(pos)
                    pos += 1
                    starts.add(pos)
                } else {
                    pos += 1
                }
            }
            ends.add(text.length)
            return starts.toIntArray() to ends.toIntArray()
        }

        fun fromLineRanges(text: String, ranges: List<LineRange>): List<SourceNote> {
            if (text.isEmpty() || ranges.isEmpty()) return emptyList()
            val (starts, ends) = lineOffsetBounds(text)
            if (starts.isEmpty()) return emptyList()
            val out = ArrayList<SourceNote>(ranges.size)
            ranges.forEachIndexed { index, range ->
                val sLine = (range.start - 1).coerceIn(0, starts.lastIndex)
                val eLine = (range.end - 1).coerceIn(sLine, ends.lastIndex)
                val start = starts[sLine]
                val end = ends[eLine]
                if (end > start) {
                    out.add(SourceNote(id = index + 1, start = start, end = end, quote = text.substring(start, end)))
                }
            }
            return out
        }

        fun fromEntries(text: String, entries: List<TextAttachmentEntry>): List<SourceNote> {
            if (text.isEmpty() || entries.isEmpty()) return emptyList()
            var cachedBounds: Pair<IntArray, IntArray>? = null
            fun bounds(): Pair<IntArray, IntArray> {
                val existing = cachedBounds
                if (existing != null) return existing
                return lineOffsetBounds(text).also { cachedBounds = it }
            }

            val out = ArrayList<SourceNote>(entries.size)
            entries.forEachIndexed { index, entry ->
                val directStart = entry.start
                val directEnd = entry.end
                if (directStart != null && directEnd != null && directStart >= 0 && directEnd > directStart) {
                    out.add(
                        SourceNote(
                            id = index + 1,
                            start = directStart.coerceAtMost(text.length),
                            end = directEnd.coerceAtMost(text.length),
                            quote = entry.quote,
                        ),
                    )
                    return@forEachIndexed
                }
                val lineStart = entry.lineStart?.takeIf { it >= 1 } ?: return@forEachIndexed
                val lineEnd = (entry.lineEnd ?: lineStart).coerceAtLeast(lineStart)
                val (starts, ends) = bounds()
                if (starts.isEmpty()) return@forEachIndexed
                val sIdx = (lineStart - 1).coerceIn(0, starts.lastIndex)
                val eIdx = (lineEnd - 1).coerceIn(sIdx, ends.lastIndex)
                val start = starts[sIdx]
                val end = ends[eIdx]
                if (end > start) {
                    out.add(
                        SourceNote(
                            id = index + 1,
                            start = start,
                            end = end,
                            quote = entry.quote.ifBlank { text.substring(start, end) },
                        ),
                    )
                }
            }
            return out
        }
    }
}

/**
 * Pure Kotlin HTML document builder helper retained for line extraction and standalone HTML rendering tests.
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
 * Chunk-virtualized, syntax-highlighted monospace source viewer backed by shared
 * `WebMarkdown/source.html` + `source.js` + `codeHighlight.js` (mirroring iOS `SourceTextView.swift`
 * and Desktop `AttachmentSourcePreview.vue`).
 */
@Composable
fun SourceTextViewer(
    text: String,
    modifier: Modifier = Modifier,
    filename: String = "",
    kind: SourceTextKind = SourceTextKind.Plain,
    language: String? = null,
    wrap: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    highlightedLines: LineRange? = null,
    annotatedRanges: List<LineRange> = emptyList(),
    notes: List<SourceNote>? = null,
    pendingSelection: SourceSelection? = null,
    jumpNoteId: Int? = null,
    annotationCount: Int? = null,
    degradationNotice: String? = null,
    findController: WebFindController? = null,
    onSelectSource: ((SourceSelection) -> Unit)? = null,
    onTapNote: ((Int) -> Unit)? = null,
    onSelectLineRange: ((range: LineRange, snippet: String) -> Unit)? = null,
    onRenderProcessFallback: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val fontScale = LocalDensity.current.fontScale
    val annotatable = onSelectSource != null || onSelectLineRange != null
    val resolvedLanguage = remember(kind, language) {
        when {
            kind == SourceTextKind.Diff -> "diff"
            !language.isNullOrBlank() -> language
            else -> null
        }
    }
    val resolvedNotes = remember(text, notes, annotatedRanges) {
        notes ?: SourceNote.fromLineRanges(text, annotatedRanges)
    }
    val latestOnSelectSource by rememberUpdatedState(onSelectSource)
    val latestOnSelectLineRange by rememberUpdatedState(onSelectLineRange)
    val latestOnTapNote by rememberUpdatedState(onTapNote)
    val latestOnFallback by rememberUpdatedState(onRenderProcessFallback)

    var webViewFailed by remember(text) { mutableStateOf(false) }

    val host = remember(context) {
        SourceVirtualWebHost(
            context = context.applicationContext,
            onAddAnnotation = { sel ->
                val srcHandler = latestOnSelectSource
                if (srcHandler != null) {
                    srcHandler(sel)
                } else {
                    latestOnSelectLineRange?.invoke(LineRange(sel.lineStart, sel.lineEnd), sel.quote)
                }
            },
            onTapNote = { id -> latestOnTapNote?.invoke(id) },
            onFailure = {
                webViewFailed = true
                latestOnFallback?.invoke()
            },
        )
    }

    val input = remember(
        text,
        filename,
        resolvedLanguage,
        highlightedLines,
        annotatable,
        wrap,
        fontScale,
        resolvedNotes,
        pendingSelection,
        jumpNoteId,
    ) {
        SourceRenderInput(
            document = SourceRenderDocument(
                text = text,
                filename = filename,
                language = resolvedLanguage,
                lines = highlightedLines,
                annotatable = annotatable,
            ),
            wrap = wrap,
            fontSizePx = (14f * fontScale).coerceIn(11f, 28f),
            notes = resolvedNotes,
            pending = pendingSelection,
            jumpNoteId = jumpNoteId,
        )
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
            key(host) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx -> host.createWebView(ctx) },
                    update = { view ->
                        host.update(
                            view = view,
                            next = input,
                            darkTheme = darkTheme,
                            annotationCount = annotationCount ?: resolvedNotes.size,
                            findController = findController,
                        )
                    },
                    onRelease = { view -> host.releaseWebView(view) },
                )
            }
        }
    }
}

private data class SourceRenderDocument(
    val text: String,
    val filename: String,
    val language: String?,
    val lines: LineRange?,
    val annotatable: Boolean,
)

private data class SourceRenderInput(
    val document: SourceRenderDocument,
    val wrap: Boolean,
    val fontSizePx: Float,
    val notes: List<SourceNote>,
    val pending: SourceSelection?,
    val jumpNoteId: Int?,
) {
    fun notesJson(): String {
        val arr = JSONArray()
        for (note in notes) {
            arr.put(
                JSONObject()
                    .put("id", note.id)
                    .put("start", note.start)
                    .put("end", note.end)
                    .put("quote", note.quote),
            )
        }
        return arr.toString()
    }

    fun pendingJson(): String =
        pending?.let {
            JSONObject()
                .put("start", it.start)
                .put("end", it.end)
                .toString()
        } ?: "null"

    fun renderScript(): String {
        val opts = JSONObject()
            .put("filename", document.filename)
            .put("language", document.language ?: JSONObject.NULL)
            .put(
                "lines",
                document.lines?.let { range ->
                    JSONObject().put("start", range.start).put("end", range.end)
                } ?: JSONObject.NULL,
            )
            .put("wrap", wrap)
            .put("fontSize", fontSizePx.toDouble())
            .put("annotatable", document.annotatable)
            .put("notes", JSONArray(notesJson()))
            .put("pending", pending?.let { JSONObject().put("start", it.start).put("end", it.end) } ?: JSONObject.NULL)
        return "window.AHSource && typeof window.AHSource.render === 'function' ? window.AHSource.render(${WebJson.jsString(document.text)}, $opts) : 0"
    }

    fun updateScript(old: SourceRenderInput): String = buildString {
        if (old.wrap != wrap) append("window.AHSource&&window.AHSource.setWrap($wrap);")
        if (old.fontSizePx != fontSizePx) append("window.AHSource&&window.AHSource.setFontSize($fontSizePx);")
        if (old.notes != notes) append("window.AHSource&&window.AHSource.setNotes(${notesJson()});")
        if (old.pending != pending) append("window.AHSource&&window.AHSource.setPending(${pendingJson()});")
    }
}

private class SourceVirtualWebHost(
    context: Context,
    private val onAddAnnotation: (SourceSelection) -> Unit,
    private val onTapNote: (Int) -> Unit,
    private val onFailure: () -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val assetHandler = WebMarkdownAssetHandler(context.applicationContext, HtmlSandboxRegistry())

    private var webView: AnnotatingAndroidWebView? = null
    private var pageReady: Boolean = false
    private var appliedDark: Boolean? = null
    private var input: SourceRenderInput? = null
    private var drawn: SourceRenderInput? = null
    private var finder: WebFindController? = null
    private var currentSelection: SourceSelection? = null
    private var totalAnnotations: Int = 0

    fun createWebView(ctx: Context): AnnotatingAndroidWebView {
        val view = AnnotatingAndroidWebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            WebViewHardening.configureOfflineWebView(
                webView = this,
                javaScriptEnabled = true,
                transparentBackground = true,
            )
            annotationMenuOffer = { currentMenuOffer() }
            onAnnotationMenuChosen = { offer ->
                when (offer) {
                    is AnnotationMenuOffer.Add -> currentSelection?.let(onAddAnnotation)
                    is AnnotationMenuOffer.Edit -> onTapNote(offer.noteId)
                    is AnnotationMenuOffer.LimitReached -> Unit
                    AnnotationMenuOffer.InlineHtml -> Unit
                }
                evaluateJavascript("window.getSelection&&window.getSelection().removeAllRanges();", null)
                currentSelection = null
            }
            addJavascriptInterface(SourceBridge(this), "AHAndroidBridge")
            webViewClient = createClient()
        }
        webView = view
        pageReady = false
        appliedDark = null
        drawn = null
        view.loadUrl(WebMarkdownAssetHandler.SOURCE_URL)
        return view
    }

    private fun currentMenuOffer(): AnnotationMenuOffer? {
        val doc = input?.document ?: return null
        val sel = currentSelection ?: return null
        val webSel = WebNoteSelection(
            quote = sel.quote,
            start = sel.start,
            end = sel.end,
            overlapId = sel.overlapId,
        )
        val noteIds = input?.notes?.mapTo(HashSet()) { it.id }.orEmpty()
        return NotesBridgeParser.menuOfferFor(
            selection = webSel,
            annotatable = doc.annotatable,
            existingNoteIds = noteIds,
            annotationCount = totalAnnotations,
        )
    }

    fun update(
        view: AnnotatingAndroidWebView,
        next: SourceRenderInput,
        darkTheme: Boolean,
        annotationCount: Int,
        findController: WebFindController?,
    ) {
        if (view !== webView) return
        totalAnnotations = annotationCount
        if (finder !== findController) {
            finder?.detach(view)
            if (pageReady) view.evaluateJavascript("window.AHFind&&window.AHFind.stop();", null)
            finder = findController
            finder?.attach(view, ready = pageReady)
        }
        input = next
        if (pageReady && appliedDark != darkTheme) {
            appliedDark = darkTheme
            view.evaluateJavascript("window.__ahAndroidConfigure&&window.__ahAndroidConfigure($darkTheme, 1.0);", null)
        }
        drawIfNeeded(view, darkTheme)
    }

    private fun drawIfNeeded(view: AnnotatingAndroidWebView, darkTheme: Boolean) {
        val next = input ?: return
        if (!pageReady) return
        if (appliedDark != darkTheme) {
            appliedDark = darkTheme
            view.evaluateJavascript("window.__ahAndroidConfigure&&window.__ahAndroidConfigure($darkTheme, 1.0);", null)
        }
        val old = drawn
        drawn = next
        if (old == null || old.document != next.document) {
            currentSelection = null
            finder?.detach(view)
            val targetDoc = next.document
            view.evaluateJavascript(next.renderScript()) { result ->
                if (result != "1" && drawn?.document == targetDoc) {
                    onFailure()
                }
            }
            finder?.attach(view, ready = true)
        } else {
            val script = next.updateScript(old)
            if (script.isNotEmpty()) view.evaluateJavascript(script, null)
        }
        val jumpId = next.jumpNoteId
        if (jumpId != null && jumpId != old?.jumpNoteId && next.notes.any { it.id == jumpId }) {
            view.evaluateJavascript("window.AHSource&&window.AHSource.scrollToNote($jumpId);", null)
        }
    }

    fun releaseWebView(view: AnnotatingAndroidWebView) {
        if (webView === view) webView = null
        finder?.detach(view)
        finder = null
        drawn = null
        input = null
        currentSelection = null
        if (pageReady) {
            view.evaluateJavascript("window.AHSource&&window.AHSource.reset();", null)
        }
        pageReady = false
        view.removeJavascriptInterface("AHAndroidBridge")
        view.webViewClient = WebViewClient()
        view.stopLoading()
        view.destroy()
    }

    private fun createClient(): WebViewClient = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse = assetHandler.shouldInterceptRequest(request.url)

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean = true

        override fun onRenderProcessGone(
            view: WebView,
            detail: RenderProcessGoneDetail,
        ): Boolean {
            if (view === webView) {
                onFailure()
            }
            return true
        }
    }

    private inner class SourceBridge(private val ownerView: AnnotatingAndroidWebView) {
        @JavascriptInterface
        fun postMessage(name: String, payloadJson: String) {
            mainHandler.post {
                if (ownerView !== webView) return@post
                when (name) {
                    "source" -> {
                        val obj = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return@post
                        when (obj.optStringOrNull("type")) {
                            "ready" -> {
                                pageReady = true
                                val dark = appliedDark ?: false
                                drawIfNeeded(ownerView, dark)
                                finder?.attach(ownerView, ready = true)
                            }
                            "selection" -> {
                                currentSelection = SourceSelection.parse(obj)
                            }
                            "noteTap" -> {
                                obj.optIntOrNull("id")?.let(onTapNote)
                            }
                        }
                    }
                    "find" -> finder?.handleBridgeMessage(payloadJson)
                }
            }
        }
    }
}
