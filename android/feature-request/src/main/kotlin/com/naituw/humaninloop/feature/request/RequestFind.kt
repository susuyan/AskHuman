package com.naituw.humaninloop.feature.request

import com.naituw.humaninloop.webview.WebMarkdownController

/** The controller and its scroll bounds must follow the member when a page refolds. */
internal class RequestDocument {
    val controller = WebMarkdownController()
    val viewport = DocumentViewport()
    var pendingReveal: Int? = null
}

internal data class RequestMatch(val member: String, val index: Int)

/** A selected hit stays with its document as other WebViews report their counts. */
internal class RequestMatches(private val counts: Map<String, Int>) {
    val total = counts.values.sum()

    fun position(hit: RequestMatch?): Int? {
        if (hit == null) return null
        var offset = 0
        for ((id, count) in counts) {
            if (id == hit.member) return if (hit.index in 0 until count) offset + hit.index + 1 else null
            offset += count
        }
        return null
    }

    fun step(hit: RequestMatch?, direction: Int): RequestMatch? {
        if (total == 0) return null
        val current = position(hit)?.minus(1) ?: if (direction > 0) -1 else 0
        var next = (current + direction + total) % total
        for ((id, count) in counts) {
            if (next < count) return RequestMatch(id, next)
            next -= count
        }
        return null
    }
}
