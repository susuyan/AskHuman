package com.naituw.humaninloop.webview

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature

/**
 * Bounded in-memory cache of reported CSS pixel (= Android dp) document heights keyed by
 * `(markdownText, fontScale)` so returning to a previously seen message does not jump vertically.
 */
object WebHeightsCache {
    const val PLACEHOLDER_DP: Float = 24f
    const val MAX_HEIGHT_DP: Float = 20_000f
    private const val MAX_ENTRIES: Int = 200

    private val lock = Any()
    private val values = LinkedHashMap<Int, Float>(64, 0.75f, true)

    private fun key(text: String, fontScaleBucket: Int?): Int {
        var h = text.hashCode()
        if (fontScaleBucket != null) {
            h = 31 * h + fontScaleBucket
        }
        return h
    }

    private fun bucket(fontScale: Float?): Int? =
        fontScale?.let { kotlin.math.round(it * 100f).toInt() }

    fun get(text: String, fontScale: Float? = null): Float? = synchronized(lock) {
        val exact = bucket(fontScale)?.let { values[key(text, it)] }
        exact ?: values[key(text, null)]
    }

    fun put(text: String, heightDp: Float, fontScale: Float? = null) {
        val clamped = heightDp.coerceIn(0f, MAX_HEIGHT_DP)
        synchronized(lock) {
            if (values.size >= MAX_ENTRIES) {
                val oldest = values.keys.firstOrNull()
                if (oldest != null) values.remove(oldest)
            }
            bucket(fontScale)?.let { values[key(text, it)] = clamped }
            values[key(text, null)] = clamped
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
