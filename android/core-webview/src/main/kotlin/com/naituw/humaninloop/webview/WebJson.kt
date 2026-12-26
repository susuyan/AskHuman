package com.naituw.humaninloop.webview

import org.json.JSONArray
import org.json.JSONObject

/**
 * Small JSON helpers for JS <-> Kotlin WebView messaging without requiring extra serialization plugins.
 */
internal object WebJson {
    /** Encodes [value] as a safe JavaScript string literal. */
    fun jsString(value: String): String = JSONObject.quote(value)

    fun notesToJson(notes: List<WebNoteItem>): String {
        val arr = JSONArray()
        for (note in notes) {
            arr.put(
                JSONObject().apply {
                    put("id", note.id)
                    put("start", note.start)
                    put("end", note.end)
                    put("quote", note.quote)
                },
            )
        }
        return arr.toString()
    }

    fun anchorToJson(anchor: WebNoteAnchor?): String {
        if (anchor == null) return "null"
        return JSONObject().apply {
            put("start", anchor.start)
            put("end", anchor.end)
        }.toString()
    }

    fun inlineMapToJson(map: Map<String, InlineAssetWebEntry>): String {
        val obj = JSONObject()
        for ((key, entry) in map) {
            obj.put(
                key,
                JSONObject().apply {
                    put("status", entry.status)
                    if (entry.assetId != null) put("assetId", entry.assetId)
                    if (entry.thumbnailBase64 != null) put("thumbnail", entry.thumbnailBase64)
                    if (entry.hasThumb) put("hasThumb", true)
                    if (entry.annotationCount > 0) put("annotationCount", entry.annotationCount)
                },
            )
        }
        return obj.toString()
    }

    fun intMapToJson(map: Map<String, Int>): String {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        return obj.toString()
    }

    fun stringMapToJson(map: Map<String, String>): String {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        return obj.toString()
    }
}

internal fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val raw = opt(key)
    return raw as? String
}

internal fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val raw = opt(key)
    return when (raw) {
        is Number -> raw.toDouble().takeIf { it.isFinite() }
        else -> null
    }
}

internal fun JSONObject.optIntOrNull(key: String): Int? {
    if (!has(key) || isNull(key)) return null
    val raw = opt(key)
    if (raw is Boolean || raw !is Number) return null
    val d = raw.toDouble()
    if (!d.isFinite() || d != kotlin.math.round(d) || kotlin.math.abs(d) >= 1_000_000_000.0) return null
    return d.toInt()
}
