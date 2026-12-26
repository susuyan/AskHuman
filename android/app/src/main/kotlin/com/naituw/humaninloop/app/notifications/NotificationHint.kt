package com.naituw.humaninloop.app.notifications

import android.content.Intent
import com.naituw.humaninloop.markdown.TodoRef
import com.naituw.humaninloop.protocol.AhJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Tap metadata carried on every AskHuman notification so `MainActivity` can open the exact
 * request or agent immediately (and render a placeholder preview while MQTT resyncs).
 */
data class NotificationHint(
    val macId: String,
    val requestId: String? = null,
    val kind: String,
    val agentKey: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val body: String? = null,
) {
    /** Serializes into a flat string map suitable for Intent extras or test assertions. */
    fun toExtrasMap(): Map<String, String> = buildMap {
        put(EXTRA_MAC_ID, macId)
        put(EXTRA_KIND, kind)
        requestId?.takeIf { it.isNotEmpty() }?.let { put(EXTRA_REQUEST_ID, it) }
        agentKey?.takeIf { it.isNotEmpty() }?.let { put(EXTRA_AGENT_KEY, it) }
        title?.takeIf { it.isNotEmpty() }?.let { put(EXTRA_TITLE, it) }
        subtitle?.takeIf { it.isNotEmpty() }?.let { put(EXTRA_SUBTITLE, it) }
        body?.takeIf { it.isNotEmpty() }?.let { put(EXTRA_BODY, it) }
    }

    /** Writes all present hint fields into [intent]. */
    fun writeToIntent(intent: Intent): Intent {
        for ((key, value) in toExtrasMap()) {
            intent.putExtra(key, value)
        }
        return intent
    }

    /** Serializes into a compact UTF-8 JSON object string. */
    fun toJson(): String = buildJsonObject {
        put("macId", macId)
        put("kind", kind)
        requestId?.takeIf { it.isNotEmpty() }?.let { put("requestId", it) }
        agentKey?.takeIf { it.isNotEmpty() }?.let { put("agentKey", it) }
        title?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
        subtitle?.takeIf { it.isNotEmpty() }?.let { put("subtitle", it) }
        body?.takeIf { it.isNotEmpty() }?.let { put("body", it) }
    }.toString()

    companion object {
        const val EXTRA_MAC_ID = "com.naituw.humaninloop.extra.MAC_ID"
        const val EXTRA_REQUEST_ID = "com.naituw.humaninloop.extra.REQUEST_ID"
        const val EXTRA_KIND = "com.naituw.humaninloop.extra.KIND"
        const val EXTRA_AGENT_KEY = "com.naituw.humaninloop.extra.AGENT_KEY"
        const val EXTRA_TITLE = "com.naituw.humaninloop.extra.TITLE"
        const val EXTRA_SUBTITLE = "com.naituw.humaninloop.extra.SUBTITLE"
        const val EXTRA_BODY = "com.naituw.humaninloop.extra.BODY"

        /** Reconstructs a [NotificationHint] from a flat extras map, or `null` if required keys are missing. */
        fun fromExtrasMap(extras: Map<String, String?>): NotificationHint? {
            val macId = extras[EXTRA_MAC_ID]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val kind = extras[EXTRA_KIND]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return NotificationHint(
                macId = macId,
                requestId = extras[EXTRA_REQUEST_ID]?.takeIf { it.isNotEmpty() },
                kind = kind,
                agentKey = extras[EXTRA_AGENT_KEY]?.takeIf { it.isNotEmpty() },
                title = extras[EXTRA_TITLE]?.takeIf { it.isNotEmpty() },
                subtitle = extras[EXTRA_SUBTITLE]?.takeIf { it.isNotEmpty() },
                body = extras[EXTRA_BODY]?.takeIf { it.isNotEmpty() },
            )
        }

        /** Reads a [NotificationHint] from an Android [Intent], or `null` if not a notification intent. */
        fun fromIntent(intent: Intent?): NotificationHint? {
            if (intent == null) return null
            val macId = intent.getStringExtra(EXTRA_MAC_ID) ?: return null
            val kind = intent.getStringExtra(EXTRA_KIND) ?: return null
            return fromExtrasMap(
                mapOf(
                    EXTRA_MAC_ID to macId,
                    EXTRA_REQUEST_ID to intent.getStringExtra(EXTRA_REQUEST_ID),
                    EXTRA_KIND to kind,
                    EXTRA_AGENT_KEY to intent.getStringExtra(EXTRA_AGENT_KEY),
                    EXTRA_TITLE to intent.getStringExtra(EXTRA_TITLE),
                    EXTRA_SUBTITLE to intent.getStringExtra(EXTRA_SUBTITLE),
                    EXTRA_BODY to intent.getStringExtra(EXTRA_BODY),
                ),
            )
        }

        /** Parses a [NotificationHint] from JSON produced by [toJson]. */
        fun fromJson(raw: String?): NotificationHint? {
            if (raw.isNullOrBlank()) return null
            val obj = try {
                AhJson.parseToJsonElement(raw) as? JsonObject
            } catch (_: Exception) {
                null
            } ?: return null
            val macId = obj["macId"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() } ?: return null
            val kind = obj["kind"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() } ?: return null
            return NotificationHint(
                macId = macId,
                requestId = obj["requestId"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() },
                kind = kind,
                agentKey = obj["agentKey"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() },
                title = obj["title"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() },
                subtitle = obj["subtitle"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() },
                body = obj["body"]?.jsonPrimitive?.content?.takeIf { it.isNotEmpty() },
            )
        }
    }
}

/** Incoming navigation target resolved from an app launch/new-intent (notification tap or `askhuman://todo/<id>`). */
sealed interface DeepLinkTarget {
    data class Todo(val id: String) : DeepLinkTarget
    data class Notification(val hint: NotificationHint) : DeepLinkTarget

    companion object {
        /** Parses an `askhuman://todo/<id>` URI string (never opens externally). */
        fun fromUriString(rawUri: String?): DeepLinkTarget? {
            if (rawUri.isNullOrBlank()) return null
            val todoId = TodoRef.idOfHref(rawUri) ?: return null
            return Todo(todoId)
        }

        /** Resolves a [DeepLinkTarget] from an Android [Intent]. */
        fun fromIntent(intent: Intent?): DeepLinkTarget? {
            if (intent == null) return null
            NotificationHint.fromIntent(intent)?.let { return Notification(it) }
            val dataString = intent.dataString
            return fromUriString(dataString)
        }
    }
}
