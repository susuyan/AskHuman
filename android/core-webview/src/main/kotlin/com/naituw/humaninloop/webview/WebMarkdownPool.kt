package com.naituw.humaninloop.webview

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * One CSS height per document, whole-dp layout width, and font scale.
 */
object WebHeightsCache {
    const val PLACEHOLDER_DP: Float = 24f
    const val MAX_HEIGHT_DP: Float = 20_000f
    private const val MAX_ENTRIES: Int = 200

    private val lock = Any()
    internal data class Key(val contentDigest: String, val contentLength: Int, val widthDp: Int, val fontScale: Float?)

    private val values = LinkedHashMap<Key, Float>(64, 0.75f, true)

    internal fun keyFor(text: String, widthDp: Int, fontScale: Float?): Key =
        Key(sha256Hex(text), text.length, widthDp, fontScale)

    private fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val chars = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val b = digest[i].toInt() and 0xFF
            chars[i * 2] = hex[b ushr 4]
            chars[i * 2 + 1] = hex[b and 0x0F]
        }
        return String(chars)
    }

    fun get(text: String, fontScale: Float? = null, widthDp: Float = 0f): Float? =
        get(keyFor(text, widthDp.roundToInt(), fontScale))

    internal fun get(key: Key): Float? = synchronized(lock) { values[key] }

    fun put(text: String, heightDp: Float, fontScale: Float? = null, widthDp: Float = 0f) {
        put(keyFor(text, widthDp.roundToInt(), fontScale), heightDp)
    }

    internal fun put(key: Key, heightDp: Float) {
        synchronized(lock) {
            values[key] = heightDp.coerceIn(0f, MAX_HEIGHT_DP)
            if (values.size > MAX_ENTRIES) values.remove(values.keys.first())
        }
    }

    fun clear() {
        synchronized(lock) { values.clear() }
    }
}

/**
 * Applies hardened offline [WebSettings] shared across all AskHuman WebViews.
 */
internal object WebViewHardening {
    @SuppressLint("SetJavaScriptEnabled")
    fun configureOfflineWebView(
        webView: WebView,
        javaScriptEnabled: Boolean,
        transparentBackground: Boolean,
    ) {
        if (transparentBackground) {
            webView.setBackgroundColor(Color.TRANSPARENT)
        }
        webView.isHorizontalScrollBarEnabled = false
        webView.isVerticalScrollBarEnabled = !transparentBackground

        val settings = webView.settings
        settings.javaScriptEnabled = javaScriptEnabled
        settings.domStorageEnabled = false
        settings.databaseEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        @Suppress("DEPRECATION")
        settings.allowFileAccessFromFileURLs = false
        @Suppress("DEPRECATION")
        settings.allowUniversalAccessFromFileURLs = false
        settings.blockNetworkLoads = true
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.loadsImagesAutomatically = true
        settings.setSupportMultipleWindows(false)
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.mediaPlaybackRequiresUserGesture = true
        settings.setGeolocationEnabled(false)
        // Typography scaling is explicitly driven by Android `fontScale` CSS variables so text
        // never double-scales between WebView textZoom and CSS font-size.
        settings.textZoom = 100
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = false
        }

        // Disable Chromium algorithmic darkening so dark mode uses our explicit CSS tokens
        // rather than double-inverting colors or diagrams.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_OFF)
        }
    }
}
