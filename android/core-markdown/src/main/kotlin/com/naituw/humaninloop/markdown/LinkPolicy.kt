package com.naituw.humaninloop.markdown

import java.net.URI

/** What the app does with a link tapped in a rendered message. */
sealed interface LinkAction {
    /** HTTP(S) web address: show domain confirmation, then open in Chrome Custom Tabs / browser. */
    data object Browser : LinkAction

    /** Mail or telephone links: hand directly to the Android system chooser/dialer. */
    data object System : LinkAction

    /** Any other non-refused custom scheme: confirm full URL, then hand to Android `ACTION_VIEW`. */
    data object App : LinkAction

    /** In-app todo reference (`askhuman://todo/<id>`): open in-app, never externally. */
    data class Todo(val id: String) : LinkAction

    /** Inert target: missing scheme, refused active/local scheme, or malformed todo reference. */
    data object Ignore : LinkAction
}

/**
 * Shared link routing policy for both WebView and native Compose Markdown renderers.
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHMarkdown/LinkPolicy.swift`.
 */
object LinkPolicy {
    /** Schemes refused by markdown-it's `validateLink` and never offered externally. */
    val refusedSchemes: Set<String> = setOf("javascript", "vbscript", "file", "data")

    private val schemePattern = Regex("^([A-Za-z][A-Za-z0-9+.-]*):")

    /** Determines the [LinkAction] for a raw href or URL string. */
    fun action(rawUrl: String): LinkAction {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return LinkAction.Ignore
        // A todo target is always handled in-app; a malformed id stays inert rather than leaving the app.
        if (TodoRef.isTodoTarget(trimmed)) {
            val id = TodoRef.idOfHref(trimmed)
            return if (id != null) LinkAction.Todo(id) else LinkAction.Ignore
        }
        val scheme = schemePattern.find(trimmed)?.groupValues?.get(1)?.lowercase()
            ?: return LinkAction.Ignore
        return when (scheme) {
            "http", "https" -> LinkAction.Browser
            "mailto", "tel" -> LinkAction.System
            in refusedSchemes -> LinkAction.Ignore
            else -> LinkAction.App
        }
    }

    /** Convenience overload for [URI]. */
    fun action(uri: URI): LinkAction = action(uri.toString())
}
