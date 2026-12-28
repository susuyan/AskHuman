package com.naituw.humaninloop.webview

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

/**
 * Bounded in-memory registry serving sandboxed HTML preview documents over the virtual origin
 * `https://sandbox.askhuman.invalid/` (and `ah-html://`) with strict offline HTTP `Content-Security-Policy`
 * response headers.
 *
 * Mirrors iOS `HtmlSandboxSchemeHandler` in `WebPage.swift`: max 32 entries, max 512 KiB per
 * document, strict token validation, zero disk persistence.
 */
class HtmlSandboxRegistry(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxDocBytes: Int = DEFAULT_MAX_DOC_BYTES,
) {
    private val lock = Any()
    private val documents = LinkedHashMap<String, ByteArray>()

    fun store(token: String, html: String): Boolean {
        if (!isValidToken(token)) return false
        val bytes = html.toByteArray(Charsets.UTF_8)
        if (bytes.size > maxDocBytes) return false
        synchronized(lock) {
            if (!documents.containsKey(token)) {
                while (documents.size >= maxEntries) {
                    val oldest = documents.keys.firstOrNull() ?: break
                    documents.remove(oldest)
                }
            }
            documents[token] = bytes
        }
        return true
    }

    fun get(token: String): ByteArray? = synchronized(lock) { documents[token] }

    fun size(): Int = synchronized(lock) { documents.size }

    fun clear() {
        synchronized(lock) {
            documents.clear()
        }
    }

    fun responseFor(token: String, csp: String = HtmlPageLook.OFFLINE_CSP): WebResourceResponse {
        val bytes = get(token)
        if (bytes != null) {
            return WebResourceResponse(
                "text/html",
                "utf-8",
                200,
                "OK",
                mapOf(
                    "Content-Type" to "text/html; charset=utf-8",
                    "Content-Length" to bytes.size.toString(),
                    "Content-Security-Policy" to csp,
                    "Referrer-Policy" to "no-referrer",
                    "Cache-Control" to "no-store",
                ),
                ByteArrayInputStream(bytes),
            )
        }
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            404,
            "Not Found",
            mapOf(
                "Content-Type" to "text/plain; charset=utf-8",
                "Cache-Control" to "no-store",
            ),
            ByteArrayInputStream(ByteArray(0)),
        )
    }

    companion object {
        const val VIRTUAL_HOST: String = "sandbox.askhuman.invalid"
        const val VIRTUAL_SCHEME: String = "ah-html"
        const val DEFAULT_MAX_ENTRIES: Int = 32
        const val DEFAULT_MAX_DOC_BYTES: Int = 512 * 1024
        private const val MAX_TOKEN_LENGTH = 64

        fun sandboxUrl(token: String): String = "https://$VIRTUAL_HOST/sandbox/$token"

        fun documentUrl(token: String): String = "https://$VIRTUAL_HOST/doc/$token"

        fun isValidToken(token: String): Boolean {
            if (token.isEmpty() || token.length > MAX_TOKEN_LENGTH) return false
            for (ch in token) {
                val ok = (ch in 'a'..'z') ||
                    (ch in 'A'..'Z') ||
                    (ch in '0'..'9') ||
                    ch == '-' ||
                    ch == '_'
                if (!ok) return false
            }
            return true
        }
    }
}
