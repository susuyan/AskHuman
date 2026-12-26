package com.naituw.humaninloop.webview

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

/**
 * Isolated offscreen WebView worker that renders Mermaid diagrams via the bundled `diagram.html` +
 * `diagram.js` + `mermaid.min.js`.
 *
 * Isolating Mermaid rendering into a short-lived worker WebView ensures malformed or heavy graphs
 * cannot destabilize the document's main [WebMarkdownView], matching iOS `MermaidRenderer.swift`.
 */
internal class MermaidDiagramRenderer(
    private val context: Context,
) {
    private data class Request(
        val token: Int,
        val source: String,
        val id: Int,
        val dark: Boolean,
        val timeoutMs: Long,
        val onSuccess: (String) -> Unit,
        val onError: (String) -> Unit,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val assetLoader = WebViewAssetLoader.Builder()
        .setDomain(WebMarkdownAssetHandler.APP_ASSETS_DOMAIN)
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context.applicationContext))
        .build()

    private var worker: WebView? = null
    private var workerReady = false
    private var nextToken = 1
    private var active: Request? = null
    private var timeoutRunnable: Runnable? = null

    fun draw(
        source: String,
        id: Int,
        dark: Boolean,
        timeoutMs: Long = WebAnnotationLimits.DEFAULT_RENDER_TIMEOUT_MS,
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit,
    ) {
        mainHandler.post {
            cancelActive("Superseded diagram request")
            val token = nextToken++
            val req = Request(token, source, id, dark, timeoutMs, onSuccess, onError)
            active = req

            val timeout = Runnable {
                if (active?.token == token) {
                    resetInternal("Diagram timed out")
                }
            }
            timeoutRunnable = timeout
            mainHandler.postDelayed(timeout, timeoutMs)

            val existing = worker
            if (existing != null && workerReady) {
                dispatchRender(existing, req)
            } else if (existing == null) {
                createWorker()
            }
        }
    }

    fun releaseIfIdle() {
        mainHandler.post {
            if (active == null) {
                destroyWorker()
            }
        }
    }

    fun reset() {
        mainHandler.post {
            resetInternal("Diagram cancelled")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWorker() {
        val view = WebView(context.applicationContext).apply {
            WebViewHardening.configureOfflineWebView(
                webView = this,
                javaScriptEnabled = true,
                transparentBackground = false,
            )
            // Stable phone viewport for deterministic Mermaid layout measurement.
            layout(0, 0, 1050, 2220)
            addJavascriptInterface(WorkerBridge(), "AHMermaidBridge")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest,
                ): WebResourceResponse {
                    val uri = request.url
                    if (uri.scheme == "https" && uri.host == WebMarkdownAssetHandler.APP_ASSETS_DOMAIN) {
                        return assetLoader.shouldInterceptRequest(uri)
                            ?: WebMarkdownAssetHandler.emptyResponse(404, "Not Found")
                    }
                    return WebMarkdownAssetHandler.emptyResponse(403, "Forbidden")
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean = request.url.toString() != WebMarkdownAssetHandler.DIAGRAM_URL

                override fun onPageFinished(view: WebView, url: String?) {
                    if (view !== worker) return
                    workerReady = true
                    active?.let { dispatchRender(view, it) }
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError,
                ) {
                    if (view === worker && request.isForMainFrame) {
                        resetInternal("Diagram worker failed to load")
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView,
                    detail: RenderProcessGoneDetail,
                ): Boolean {
                    if (view === worker) {
                        resetInternal("Diagram renderer process terminated")
                    }
                    return true
                }
            }
        }
        worker = view
        workerReady = false
        view.loadUrl(WebMarkdownAssetHandler.DIAGRAM_URL)
    }

    private fun dispatchRender(view: WebView, req: Request) {
        val js = buildString {
            append("(function(){")
            append("try{")
            append("Promise.resolve(drawDiagram(")
            append(WebJson.jsString(req.source))
            append(",")
            append(req.id)
            append(",")
            append(if (req.dark) "true" else "false")
            append(")).then(function(svg){")
            append("if(window.AHMermaidBridge)window.AHMermaidBridge.onResult(")
            append(req.token)
            append(",typeof svg==='string'?svg:'');")
            append("},function(err){")
            append("if(window.AHMermaidBridge)window.AHMermaidBridge.onError(")
            append(req.token)
            append(",String(err||'Diagram failed'));")
            append("});")
            append("}catch(err){")
            append("if(window.AHMermaidBridge)window.AHMermaidBridge.onError(")
            append(req.token)
            append(",String(err||'Diagram failed'));")
            append("}")
            append("})();")
        }
        view.evaluateJavascript(js, null)
    }

    private fun completeSuccess(token: Int, svg: String) {
        val req = active ?: return
        if (req.token != token) return
        clearTimeout()
        active = null
        if (svg.isNotEmpty()) {
            req.onSuccess(svg)
        } else {
            req.onError("Empty SVG output")
        }
    }

    private fun completeError(token: Int, message: String) {
        val req = active ?: return
        if (req.token != token) return
        clearTimeout()
        active = null
        req.onError(message)
    }

    private fun cancelActive(reason: String) {
        clearTimeout()
        val req = active ?: return
        active = null
        req.onError(reason)
    }

    private fun resetInternal(reason: String) {
        destroyWorker()
        cancelActive(reason)
    }

    private fun destroyWorker() {
        workerReady = false
        val existing = worker ?: return
        worker = null
        existing.removeJavascriptInterface("AHMermaidBridge")
        existing.webViewClient = WebViewClient()
        existing.stopLoading()
        existing.destroy()
    }

    private fun clearTimeout() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
    }

    private inner class WorkerBridge {
        @JavascriptInterface
        fun onResult(token: Int, svg: String) {
            mainHandler.post { completeSuccess(token, svg) }
        }

        @JavascriptInterface
        fun onError(token: Int, message: String) {
            mainHandler.post { completeError(token, message) }
        }
    }
}
