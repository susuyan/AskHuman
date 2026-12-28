package com.naituw.humaninloop.webview

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream

/**
 * Serves the shared WebMarkdown bundle and Android bridge shim over HTTPS via [WebViewAssetLoader]
 * (`https://appassets.androidplatform.net/assets/...`), avoiding `file://` origin leaks while
 * keeping `ios/AskHuman/Resources/WebMarkdown/` completely unforked.
 *
 * Also intercepts virtual sandboxed HTML frames (`https://sandbox.askhuman.invalid/` and `ah-html://`) and
 * inline attachment images (`https://inline.askhuman.invalid/` and `ah-inline://`), and blocks all
 * external network subresource fetches.
 */
class WebMarkdownAssetHandler(
    private val context: Context,
    private val htmlSandboxRegistry: HtmlSandboxRegistry,
    private val inlineImageResolver: ((assetId: String) -> Pair<String, ByteArray>?)? = null,
) {
    private val assetLoader: WebViewAssetLoader = WebViewAssetLoader.Builder()
        .setDomain(APP_ASSETS_DOMAIN)
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    fun shouldInterceptRequest(uri: Uri): WebResourceResponse {
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path.orEmpty()

        // 1. Virtual sandboxed HTML preview iframes (`https://sandbox.askhuman.invalid/sandbox/<token>` or `ah-html://sandbox/<token>`).
        if ((scheme == "https" && host == HtmlSandboxRegistry.VIRTUAL_HOST) ||
            (scheme == HtmlSandboxRegistry.VIRTUAL_SCHEME && host == "sandbox")
        ) {
            val token = extractSandboxToken(path)
            return if (token != null) {
                htmlSandboxRegistry.responseFor(token)
            } else {
                emptyResponse(404, "Not Found")
            }
        }

        // 2. Inline decrypted attachment images (`ah-inline://img/<assetId>` or `https://inline.askhuman.invalid/img/<assetId>`).
        if ((scheme == INLINE_IMAGE_SCHEME && host == "img") ||
            (scheme == "https" && host == INLINE_IMAGE_VIRTUAL_HOST && path.startsWith("/img/"))
        ) {
            val assetId = extractInlineAssetId(path)
            if (assetId != null) {
                val resolved = inlineImageResolver?.invoke(assetId)
                if (resolved != null) {
                    val (mime, bytes) = resolved
                    return WebResourceResponse(
                        mime,
                        null,
                        200,
                        "OK",
                        mapOf(
                            "Content-Type" to mime,
                            "Content-Length" to bytes.size.toString(),
                            "Cache-Control" to "no-store",
                        ),
                        ByteArrayInputStream(bytes),
                    )
                }
            }
            return emptyResponse(404, "Not Found")
        }

        // 3. Shared WebMarkdown & Android bridge assets via WebViewAssetLoader.
        if (scheme == "https" && host == APP_ASSETS_DOMAIN) {
            if (path == INDEX_ASSET_PATH) {
                return servePatchedIndexHtml()
            }
            if (path == SOURCE_ASSET_PATH) {
                return servePatchedSourceHtml()
            }
            val loaded = assetLoader.shouldInterceptRequest(uri) ?: return emptyResponse(404, "Not Found")
            return normalizeAssetResponse(loaded)
        }

        // 4. Hard deny every other external network / file request.
        return emptyResponse(403, "Forbidden")
    }

    private fun servePatchedIndexHtml(): WebResourceResponse {
        val raw = runCatching {
            context.assets.open("webmarkdown/index.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return emptyResponse(404, "Not Found")

        val patched = patchIndexHtmlForAndroid(raw)
        val bytes = patched.toByteArray(Charsets.UTF_8)
        return WebResourceResponse(
            "text/html",
            "utf-8",
            200,
            "OK",
            mapOf(
                "Content-Type" to "text/html; charset=utf-8",
                "Content-Length" to bytes.size.toString(),
                "Cache-Control" to "no-store",
            ),
            ByteArrayInputStream(bytes),
        )
    }

    private fun servePatchedSourceHtml(): WebResourceResponse {
        val raw = runCatching {
            context.assets.open("webmarkdown/source.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrNull() ?: return emptyResponse(404, "Not Found")

        val patched = patchSourceHtmlForAndroid(raw)
        val bytes = patched.toByteArray(Charsets.UTF_8)
        return WebResourceResponse(
            "text/html",
            "utf-8",
            200,
            "OK",
            mapOf(
                "Content-Type" to "text/html; charset=utf-8",
                "Content-Length" to bytes.size.toString(),
                "Cache-Control" to "no-store",
            ),
            ByteArrayInputStream(bytes),
        )
    }

    companion object {
        const val APP_ASSETS_DOMAIN: String = WebViewAssetLoader.DEFAULT_DOMAIN
        const val INDEX_ASSET_PATH: String = "/assets/webmarkdown/index.html"
        const val INDEX_URL: String = "https://$APP_ASSETS_DOMAIN$INDEX_ASSET_PATH"
        const val SOURCE_ASSET_PATH: String = "/assets/webmarkdown/source.html"
        const val SOURCE_URL: String = "https://$APP_ASSETS_DOMAIN$SOURCE_ASSET_PATH"
        const val DIAGRAM_URL: String = "https://$APP_ASSETS_DOMAIN/assets/webmarkdown/diagram.html"
        const val ANDROID_BRIDGE_PATH: String = "/assets/webmarkdown-android/android-bridge.js"
        const val INLINE_IMAGE_SCHEME: String = "ah-inline"
        const val INLINE_IMAGE_VIRTUAL_HOST: String = "inline.askhuman.invalid"

        /**
         * Injects the Android bridge shim (`android-bridge.js`) and `annotator.js` into the shared
         * `index.html` in memory and widens `img-src`/`frame-src` to include the virtual HTTPS
         * origins used by Chromium WebView, without forking any shared iOS/Desktop asset.
         */
        fun patchIndexHtmlForAndroid(rawIndexHtml: String): String {
            var html = rawIndexHtml
                .replace(
                    "img-src data: ah-inline:;",
                    "img-src data: ah-inline: https://$INLINE_IMAGE_VIRTUAL_HOST;",
                )
                .replace(
                    "frame-src ah-html: blob: data:;",
                    "frame-src ah-html: https://${HtmlSandboxRegistry.VIRTUAL_HOST} blob: data:;",
                )

            val bridgeScriptTag = "<script src=\"$ANDROID_BRIDGE_PATH\"></script>"
            val annotatorScriptTag = "<script src=\"annotator.js\"></script>"

            // Load android-bridge.js before all other scripts (and right after color-scheme meta)
            // so `window.webkit.messageHandlers` and error listeners exist before render.js runs.
            val styleMarker = "<link rel=\"stylesheet\" href=\"style.css\">"
            html = if (html.contains(styleMarker)) {
                html.replace(styleMarker, "$bridgeScriptTag\n$styleMarker")
            } else {
                val headEnd = HtmlOpenTag.endIndexOf("head", html)
                if (headEnd != null) {
                    html.substring(0, headEnd) + "\n$bridgeScriptTag\n" + html.substring(headEnd)
                } else {
                    "$bridgeScriptTag\n$html"
                }
            }

            // Load annotator.js before markdown-it/render.js so `window.initAskHumanHtmlAnnotator`
            // is available to inline HTML previews for text-selection capture (matching WKUserScript on iOS).
            val mdMarker = "<script src=\"markdown-it.min.js\"></script>"
            html = if (html.contains(mdMarker)) {
                html.replace(mdMarker, "$annotatorScriptTag\n$mdMarker")
            } else {
                html
            }

            return html
        }

        /**
         * Injects `android-bridge.js` into the shared `source.html` in memory so `window.webkit`
         * message handlers and explicit Compose light/dark theme tokens work without forking
         * `ios/AskHuman/Resources/WebMarkdown/source.html`.
         */
        fun patchSourceHtmlForAndroid(rawSourceHtml: String): String {
            val bridgeScriptTag = "<script src=\"$ANDROID_BRIDGE_PATH\"></script>"
            val styleMarker = "<link rel=\"stylesheet\" href=\"style.css\">"
            return if (rawSourceHtml.contains(styleMarker)) {
                rawSourceHtml.replace(styleMarker, "$bridgeScriptTag\n$styleMarker")
            } else {
                val headEnd = HtmlOpenTag.endIndexOf("head", rawSourceHtml)
                if (headEnd != null) {
                    rawSourceHtml.substring(0, headEnd) + "\n$bridgeScriptTag\n" + rawSourceHtml.substring(headEnd)
                } else {
                    "$bridgeScriptTag\n$rawSourceHtml"
                }
            }
        }

        internal fun extractSandboxToken(path: String): String? {
            val trimmed = path.trim('/')
            val token = when {
                trimmed.startsWith("sandbox/") -> trimmed.removePrefix("sandbox/")
                trimmed.startsWith("doc/") -> trimmed.removePrefix("doc/")
                else -> trimmed
            }
            return token.takeIf { HtmlSandboxRegistry.isValidToken(it) }
        }

        internal fun extractInlineAssetId(path: String): String? {
            val trimmed = path.trim('/')
            val raw = if (trimmed.startsWith("img/")) trimmed.removePrefix("img/") else trimmed
            return raw.takeIf { it.isNotEmpty() && !it.contains('/') && !it.contains("..") }
        }

        internal fun normalizeAssetResponse(response: WebResourceResponse): WebResourceResponse {
            if (response.statusCode != 0 && !response.reasonPhrase.isNullOrEmpty()) {
                return response
            }
            // WebViewAssetLoader.AssetsPathHandler uses the 3-arg WebResourceResponse constructor
            // (leaving statusCode = 0); promote it to an explicit HTTP 200 OK response.
            val headers = LinkedHashMap<String, String>()
            response.responseHeaders?.let { headers.putAll(it) }
            headers.putIfAbsent("Cache-Control", "no-store")
            return WebResourceResponse(
                response.mimeType,
                response.encoding,
                200,
                "OK",
                headers,
                response.data,
            )
        }

        internal fun emptyResponse(code: Int, reason: String): WebResourceResponse =
            WebResourceResponse(
                "text/plain",
                "utf-8",
                code,
                reason,
                mapOf("Cache-Control" to "no-store"),
                ByteArrayInputStream(ByteArray(0)),
            )
    }
}
