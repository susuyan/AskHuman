package com.naituw.humaninloop.webview

/**
 * Finds where an HTML document's `<head>` or `<html>` open tag ends so the offline sandbox can
 * inject its CSP, theme tokens, and bridge scripts ahead of author markup.
 *
 * Scans linearly while skipping HTML comments (`<!-- ... -->`) so large multi-megabyte HTML
 * documents do not stall the UI thread with backtracking regular expressions.
 */
object HtmlOpenTag {
    /**
     * Returns the UTF-16 character index immediately after the closing `>` of the first
     * `<name ...>` tag in [html] (case-insensitive whole-word match), or `null` if absent.
     */
    fun endIndexOf(name: String, html: String): Int? {
        if (name.isEmpty()) return null
        val needle = name.lowercase()
        val needleLen = needle.length
        val count = html.length
        var index = 0
        while (index + needleLen < count) {
            if (html[index] != '<') {
                index += 1
                continue
            }
            // Skip from <!-- through --> or EOF.
            if (index + 3 < count &&
                html[index + 1] == '!' &&
                html[index + 2] == '-' &&
                html[index + 3] == '-'
            ) {
                index += 4
                while (index + 2 < count &&
                    (html[index] != '-' || html[index + 1] != '-' || html[index + 2] != '>')
                ) {
                    index += 1
                }
                index = minOf(index + 3, count)
                continue
            }
            if (matchesTagName(html, index + 1, needle)) {
                var close = index + 1 + needleLen
                while (close < count && html[close] != '>') {
                    close += 1
                }
                return if (close < count) close + 1 else null
            }
            index += 1
        }
        return null
    }

    private fun matchesTagName(html: String, start: Int, needleLower: String): Boolean {
        val len = needleLower.length
        if (start + len > html.length) return false
        for (i in 0 until len) {
            val ch = html[start + i]
            val lower = if (ch in 'A'..'Z') (ch.code or 0x20).toChar() else ch
            if (lower != needleLower[i]) return false
        }
        val after = start + len
        return after >= html.length || !isWordChar(html[after])
    }

    private fun isWordChar(ch: Char): Boolean =
        (ch in '0'..'9') || (ch in 'A'..'Z') || (ch in 'a'..'z') || ch == '_'
}
