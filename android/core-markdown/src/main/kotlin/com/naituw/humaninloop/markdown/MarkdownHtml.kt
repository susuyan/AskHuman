package com.naituw.humaninloop.markdown

import java.util.regex.Pattern

/** Mode of a fenced ```html code block. */
enum class HtmlFenceMode {
    /** Explicit ` ```html preview ` block rendered inline automatically. */
    AUTO,

    /** Plain ` ```html ` block offered for manual on-demand preview. */
    MANUAL,
}

/** An extracted fenced HTML block inside a Markdown document. */
data class HtmlBlock(
    val index: Int,
    val mode: HtmlFenceMode,
    val info: String,
    val source: String,
)

/**
 * Finds where an HTML document's `<head>` or `<html>` open tag ends outside comments, so offline
 * sandboxes can inject CSP and theme tokens ahead of author markup in O(N) time.
 *
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHProtocol/HtmlOpenTag.swift`.
 */
object HtmlOpenTag {
    /**
     * Returns the UTF-16 index just past the `>` of the first `<name ...>` in [html] outside
     * `<!-- ... -->` comments (case-insensitive, whole tag name), or `null` when absent.
     */
    fun end(name: String, html: String): Int? {
        if (name.isEmpty()) return null
        val needle = name.lowercase()
        val count = html.length
        var index = 0
        while (index + needle.length < count) {
            if (html[index] != '<') {
                index++
                continue
            }
            // Skip HTML comments (`<!-- ... -->`) up to closing marker or end of string.
            if (index + 3 < count && html[index + 1] == '!' && html[index + 2] == '-' && html[index + 3] == '-') {
                index += 4
                while (index + 2 < count &&
                    (html[index] != '-' || html[index + 1] != '-' || html[index + 2] != '>')
                ) {
                    index++
                }
                index = minOf(index + 3, count)
                continue
            }
            if (matchesTagName(html, index + 1, needle, count)) {
                var close = index + 1 + needle.length
                while (close < count && html[close] != '>') close++
                return if (close < count) close + 1 else null
            }
            index++
        }
        return null
    }

    private fun matchesTagName(html: String, start: Int, needle: String, count: Int): Boolean {
        for (pos in needle.indices) {
            val ch = html[start + pos]
            val lower = if (ch in 'A'..'Z') (ch.code or 0x20).toChar() else ch
            if (lower != needle[pos]) return false
        }
        val after = start + needle.length
        return after >= count || !isWordChar(html[after])
    }

    private fun isWordChar(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'A'..'Z' || ch in 'a'..'z' || ch == '_'
}

/**
 * HTML-in-Markdown sanitization, readable-text fallback extraction, and HTML fence detection.
 *
 * Mirrors `src/lib/markdownHtml.ts`, `src/lib/htmlSandbox.ts` (`parseHtmlFenceMode`), and
 * `MarkdownParser.swift` (`htmlText`), verified against `ios/Fixtures/wire-v1/markdown-html.json`.
 */
object MarkdownHtml {
    val INLINE_TAGS: Set<String> = setOf(
        "br", "b", "strong", "i", "em", "s", "strike", "del", "ins", "kbd", "code", "samp",
        "var", "tt", "sub", "sup", "q", "span", "ruby", "rp", "rt", "details", "summary",
        "a", "img", "picture",
    )

    val BLOCK_TAGS: Set<String> = setOf(
        "p", "div", "section", "h1", "h2", "h3", "h4", "h5", "h6", "hr", "blockquote", "pre",
        "ol", "ul", "li", "dl", "dt", "dd", "table", "thead", "tbody", "tfoot", "tr", "th", "td",
    )

    val VOID_TAGS: Set<String> = setOf("br", "hr", "img")

    val READABLE_TAGS: Set<String> = INLINE_TAGS + BLOCK_TAGS

    private val tagPattern: Pattern = Pattern.compile(
        """<!--[\s\S]*?-->|<(\/?)([a-z][a-z0-9-]*)(?=[\s/>])((?:[^"'<>]|"[^"]*"|'[^']*')*)>""",
        Pattern.CASE_INSENSITIVE,
    )

    private val attrPattern: Pattern = Pattern.compile(
        """([a-zA-Z_:][a-zA-Z0-9_.:-]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+)))?""",
    )

    private val entityPreservePattern = Regex("""&amp;((?:#\d+|#x[\da-fA-F]+|[a-zA-Z][a-zA-Z\d]+);)""")
    private val badProtoPattern = Regex("""^(vbscript|javascript|file|data):""", RegexOption.IGNORE_CASE)
    private val goodDataImagePattern = Regex("""^data:image/(gif|png|jpeg|webp);""", RegexOption.IGNORE_CASE)
    private val alignPattern = Regex("""^(left|center|right)$""", RegexOption.IGNORE_CASE)
    private val dirPattern = Regex("""^(ltr|rtl|auto)$""", RegexOption.IGNORE_CASE)
    private val digitsPattern = Regex("""^\d+$""")

    /** Matches `markdown-it`'s `validateLink`: allows safe schemes and raster `data:image/` URLs only. */
    fun validateLink(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        return if (badProtoPattern.containsMatchIn(trimmed)) {
            goodDataImagePattern.containsMatchIn(trimmed)
        } else {
            true
        }
    }

    /** Parses a fenced code block's info string to detect `html preview` ([HtmlFenceMode.AUTO]) or `html` ([HtmlFenceMode.MANUAL]). */
    fun parseHtmlFenceMode(info: String): HtmlFenceMode? {
        val tokens = info.trim().lowercase().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val lang = tokens[0]
        if (lang != "html" && lang != "htm") return null
        return if (tokens.drop(1).contains("preview")) HtmlFenceMode.AUTO else HtmlFenceMode.MANUAL
    }

    /** Extracts all fenced `html` / `htm` blocks from [markdown] in document order. */
    fun extractHtmlBlocks(markdown: String): List<HtmlBlock> {
        val blocks = MarkdownParser.parse(markdown)
        val result = ArrayList<HtmlBlock>()
        fun walk(list: List<MarkdownBlock>) {
            for (block in list) {
                when (block) {
                    is MarkdownBlock.Code -> {
                        val info = block.language ?: continue
                        val mode = parseHtmlFenceMode(info) ?: continue
                        result.add(HtmlBlock(index = result.size, mode = mode, info = info, source = block.text))
                    }
                    is MarkdownBlock.Quote -> walk(block.blocks)
                    is MarkdownBlock.ListBlock -> block.items.forEach { walk(it.blocks) }
                    is MarkdownBlock.FootnoteDefinition -> walk(block.blocks)
                    else -> Unit
                }
            }
        }
        walk(blocks)
        return result
    }

    /**
     * Converts raw HTML markup to readable plain text for native fallback rendering without
     * loading a WebView: keeps unknown tags literal (`List<T>`), strips comments, turns `<br>`/`<hr>`
     * and closing block tags into newlines, and `<td>`/`<th>` closings into tabs.
     *
     * Mirrors `Builder.htmlText` in `ios/Packages/AskHumanKit/Sources/AHMarkdown/MarkdownParser.swift`.
     */
    fun htmlToPlainText(raw: String): String {
        val matcher = tagPattern.matcher(raw)
        if (!matcher.find()) return raw
        val sb = StringBuilder(raw.length)
        var cursor = 0
        do {
            sb.append(raw, cursor, matcher.start())
            cursor = matcher.end()
            val tagNameRaw = matcher.group(2) ?: continue // comment -> strip
            val tag = tagNameRaw.lowercase()
            val isClosing = !matcher.group(1).isNullOrEmpty()
            if (tag !in READABLE_TAGS) {
                sb.append(matcher.group(0))
            } else if (tag == "br" || tag == "hr") {
                sb.append('\n')
            } else if (isClosing) {
                when (tag) {
                    "td", "th" -> sb.append('\t')
                    "tr", "li", "p", "div", "summary", "blockquote", "pre",
                    "h1", "h2", "h3", "h4", "h5", "h6",
                    -> sb.append('\n')
                }
            }
        } while (matcher.find())
        sb.append(raw, cursor, raw.length)
        return sb.toString()
    }

    /**
     * Sanitizes a raw HTML inline or block segment using the exact allowlist from
     * `src/lib/markdownHtml.ts`:
     * - Strips HTML comments and `<source>` inside `<picture>`.
     * - Escapes disallowed tags (`<script>`, `<iframe>`, `List<T>`, `<filename>`, etc.) as literal text.
     * - Escapes any tag carrying an `on*` event handler attribute.
     * - Strips disallowed attributes (`id`, `class`, `style`, `data-*`, etc.) while keeping safe
     *   structural attributes (`align`, `dir`, `open`, `start`, `colspan`, `rowspan`, `width`,
     *   `height`, validated `href`/`src`, `title`, `alt`).
     */
    fun sanitizeSegment(raw: String, isBlock: Boolean): String {
        val matcher = tagPattern.matcher(raw)
        val out = StringBuilder(raw.length)
        var end = 0
        var inPicture = false

        while (matcher.find()) {
            out.append(escapeTextPreservingEntities(raw.substring(end, matcher.start())))
            end = matcher.end()
            val nameRaw = matcher.group(2) ?: continue // HTML comment
            val name = nameRaw.lowercase()
            val close = !matcher.group(1).isNullOrEmpty()
            val attrsRaw = matcher.group(3) ?: ""

            if (name == "picture") {
                inPicture = !close
            }
            if (name == "source" && inPicture) {
                // Local `<picture><source>` metadata is handled by native/JS theme image loaders, never emitted.
                continue
            }
            val allowed = name in INLINE_TAGS || (isBlock && name in BLOCK_TAGS)
            if (!allowed) {
                out.append(escapeHtml(matcher.group(0)))
                continue
            }
            if (close && name in VOID_TAGS) continue
            if (close) {
                out.append("</").append(name).append('>')
                continue
            }

            val parsedAttrs = parseAttributes(attrsRaw)
            if (parsedAttrs.keys.any { it.startsWith("on") }) {
                out.append(escapeHtml(matcher.group(0)))
                continue
            }

            val kept = LinkedHashMap<String, String>()
            if (name == "table") {
                kept["data-md-raw"] = ""
            }
            parsedAttrs["align"]?.takeIf { alignPattern.matches(it) }?.let { kept["align"] = it }
            parsedAttrs["dir"]?.takeIf { dirPattern.matches(it) }?.let { kept["dir"] = it }
            if (name == "details" && parsedAttrs.containsKey("open")) {
                kept["open"] = ""
            }
            val numericKeys = when (name) {
                "ol" -> listOf("start")
                "td", "th" -> listOf("colspan", "rowspan")
                "img" -> listOf("width", "height")
                else -> emptyList()
            }
            for (key in numericKeys) {
                parsedAttrs[key]?.takeIf { digitsPattern.matches(it) }?.let { kept[key] = it }
            }
            if (name == "a" || name == "img") {
                val urlKey = if (name == "a") "href" else "src"
                val url = parsedAttrs[urlKey]?.trim().orEmpty()
                if (url.isNotEmpty() && validateLink(url)) {
                    kept[urlKey] = url
                } else if (name == "img") {
                    out.append(escapeHtml(parsedAttrs["alt"].orEmpty()))
                    continue
                }
                parsedAttrs["title"]?.takeIf { it.isNotEmpty() }?.let { kept["title"] = it }
                if (name == "img") {
                    kept["alt"] = parsedAttrs["alt"].orEmpty()
                }
            }

            out.append('<').append(name)
            for ((k, v) in kept) {
                if (v.isEmpty() && (k == "open" || k == "data-md-raw")) {
                    out.append(' ').append(k)
                } else {
                    out.append(' ').append(k).append("=\"").append(escapeHtml(v)).append('"')
                }
            }
            out.append('>')
        }
        out.append(escapeTextPreservingEntities(raw.substring(end)))
        return out.toString()
    }

    /**
     * Computes a plain single-line column label from header cell HTML, replacing `<br>` with a
     * single space and collapsing whitespace (e.g. `Big<br>Title` -> `"Big Title"`).
     */
    fun columnLabel(cellHtml: String): String {
        val withSpaces = Regex("""<br\b[^>]*>""", RegexOption.IGNORE_CASE).replace(cellHtml, " ")
        val stripped = Regex("""<[^>]+>""").replace(withSpaces, "")
        return decodeBasicEntities(stripped).trim().replace(Regex("""\s+"""), " ")
    }

    /**
     * Renders Markdown [source] to sanitized HTML matching the shared `markdown-html.json` and
     * `markdown-notes.json` contracts (tables wrapped in `.table-block`, `<br>` preserved,
     * allowed inline/block HTML tags kept, disallowed/active markup neutralized).
     */
    fun renderMarkdownToHtml(source: String): String = MarkdownParser.renderSafeHtml(source)

    internal fun escapeHtml(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) {
            when (c) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    internal fun escapeTextPreservingEntities(text: String): String =
        entityPreservePattern.replace(escapeHtml(text), "&$1")

    internal fun decodeBasicEntities(text: String): String {
        val entityRegex = Regex("""&(?:#(\d+)|#x([0-9a-fA-F]+)|([a-zA-Z][a-zA-Z0-9]+));""")
        return entityRegex.replace(text) { m ->
            val dec = m.groupValues[1]
            val hex = m.groupValues[2]
            val named = m.groupValues[3]
            when {
                dec.isNotEmpty() -> {
                    val cp = dec.toIntOrNull()
                    if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else m.value
                }
                hex.isNotEmpty() -> {
                    val cp = hex.toIntOrNull(16)
                    if (cp != null && cp in 1..0x10FFFF) String(Character.toChars(cp)) else m.value
                }
                else -> when (named) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> "\u00A0"
                    "copy" -> "©"
                    "mdash" -> "—"
                    "ndash" -> "–"
                    "hellip" -> "…"
                    else -> m.value
                }
            }
        }
    }

    private fun parseAttributes(attrsRaw: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val matcher = attrPattern.matcher(attrsRaw)
        while (matcher.find()) {
            val name = matcher.group(1).lowercase()
            if (name == "/") continue
            val value = matcher.group(2) ?: matcher.group(3) ?: matcher.group(4) ?: ""
            result.putIfAbsent(name, decodeBasicEntities(value))
        }
        return result
    }
}
