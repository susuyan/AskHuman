package com.naituw.humaninloop.markdown

import java.util.regex.Pattern

/**
 * Pure-JVM CommonMark/GFM block and inline Markdown parser with:
 * - Native [MarkdownBlock] tree output for Compose fallback rendering and [FindLeaves]
 * - Safe HTML rendering ([renderSafeHtml]) matching `markdown-html.json` and `markdown-notes.json`
 * - Inline spacing gap calculation ([analyzeInlineSpacing]) matching `inline_spacing.json`
 *
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHMarkdown/MarkdownParser.swift` and desktop `markdown.ts`.
 */
object MarkdownParser {
    /** Parses [text] into a list of [MarkdownBlock]s. Never throws on malformed input. */
    fun parse(text: String): List<MarkdownBlock> {
        if (text.isEmpty()) return emptyList()
        return runCatching {
            val normalized = normalizeNewlines(text)
            val footnotes = collectFootnoteDefinitions(normalized)
            val ctx = ParseContext(footnotes)
            parseBlocks(normalized.split("\n"), ctx)
        }.getOrElse {
            listOf(MarkdownBlock.Paragraph(InlineText.plain(text)))
        }
    }

    /** Strips Markdown syntax and collapses all whitespace into a single plain line. */
    fun plainText(text: String): String {
        val joined = parse(text).joinToString(" ") { it.plainText }
        return joined.trim().replace(Regex("""\s+"""), " ")
    }

    /**
     * Renders Markdown [source] to sanitized HTML matching the shared `markdown-html.json` and
     * `markdown-notes.json` contracts (allowlisted HTML tags, wrapped HTML/GFM tables, numbered
     * footnotes, disabled task checkboxes, line breaks, and bare URL autolinking).
     */
    fun renderSafeHtml(source: String): String {
        if (source.isEmpty()) return ""
        val normalized = normalizeNewlines(source)
        val footnotes = collectFootnoteDefinitions(normalized)
        val ctx = ParseContext(footnotes)
        return renderBlocksToHtml(normalized.split("\n"), ctx)
    }

    /**
     * Analyzes inline spacing boundaries for [source], returning exact visible text and the
     * [InlineGap] of every `<a>` and `<code>` inline item in document order.
     */
    fun analyzeInlineSpacing(source: String): InlineSpacing.Analysis {
        val normalized = normalizeNewlines(source)
        val footnotes = collectFootnoteDefinitions(normalized)
        val ctx = ParseContext(footnotes)
        val tokens = tokenizeInline(normalized, ctx, linkify = true)
        val itemGaps = HashMap<InlineToken, InlineGap>()
        val tracker = InlineSpacingTracker<InlineToken> { item, edge ->
            itemGaps[item] = (itemGaps[item] ?: InlineGap.NONE).withEdge(edge)
        }
        val visible = StringBuilder()
        val orderedItems = ArrayList<InlineToken>()

        fun collectItems(list: List<InlineToken>, trackTopLevel: Boolean) {
            for (tok in list) {
                when (tok) {
                    is InlineToken.Text -> {
                        visible.append(tok.value)
                        if (trackTopLevel) tracker.text(tok.value)
                    }
                    is InlineToken.CodeSpan -> {
                        visible.append(tok.code)
                        orderedItems.add(tok)
                        if (trackTopLevel) tracker.item(tok)
                    }
                    is InlineToken.Link -> {
                        val containsImage = hasImage(tok.children)
                        orderedItems.add(tok)
                        if (trackTopLevel) {
                            if (containsImage) tracker.reset() else tracker.item(tok)
                        }
                        // Inner children contribute text and any nested `<code>` elements,
                        // but the link and its label count as one item for outer spacing.
                        collectItems(tok.children, trackTopLevel = false)
                    }
                    is InlineToken.Emphasis -> {
                        // Look through emphasis for spacing boundaries.
                        collectItems(tok.children, trackTopLevel = trackTopLevel)
                    }
                    is InlineToken.Image -> {
                        if (trackTopLevel) tracker.reset()
                    }
                    is InlineToken.LineBreak -> {
                        visible.append('\n')
                        if (trackTopLevel) tracker.reset()
                    }
                    is InlineToken.FootnoteReference -> {
                        visible.append(tok.number)
                        if (trackTopLevel) tracker.reset()
                    }
                    is InlineToken.RawHtml -> {
                        val plain = MarkdownHtml.htmlToPlainText(tok.raw)
                        visible.append(plain)
                        if (trackTopLevel) tracker.reset()
                    }
                }
            }
        }

        collectItems(tokens, trackTopLevel = true)
        val gaps = orderedItems.map { itemGaps[it] ?: InlineGap.NONE }
        return InlineSpacing.Analysis(text = visible.toString().trim(), gaps = gaps)
    }

    private fun hasImage(tokens: List<InlineToken>): Boolean = tokens.any { tok ->
        when (tok) {
            is InlineToken.Image -> true
            is InlineToken.Emphasis -> hasImage(tok.children)
            is InlineToken.Link -> hasImage(tok.children)
            else -> false
        }
    }

    // ---- shared parsing context ----

    private class ParseContext(
        val definedFootnotes: Set<String>,
    ) {
        private val footnoteNumbers = LinkedHashMap<String, Int>()

        fun numberFor(label: String): Int =
            footnoteNumbers.getOrPut(label) { footnoteNumbers.size + 1 }
    }

    private val headingRegex = Regex("""^ {0,3}(#{1,6})(?:[ \t]+(.*?))?(?:[ \t]+#+[ \t]*)?$""")
    private val thematicBreakRegex = Regex("""^ {0,3}(?:(?:-[ \t]*){3,}|(?:\*[ \t]*){3,}|(?:_[ \t]*){3,})$""")
    private val fenceOpenRegex = Regex("""^( {0,3})(`{3,}|~{3,})(.*)$""")
    private val unorderedListRegex = Regex("""^( *)([-*+])(?:[ \t]+(.*)|$)""")
    private val orderedListRegex = Regex("""^( *)(\d{1,9})([.)])(?:[ \t]+(.*)|$)""")
    private val taskMarkerRegex = Regex("""^\[([ xX])\](?:[ \t]+|$)""")
    private val footnoteDefRegex = Regex("""^ {0,3}\[\^([^\s\]]+)\]:[ \t]*(.*)$""")
    private val tableSepCellRegex = Regex("""^\s*:?-{1,}:?\s*$""")
    private val bareUrlPattern = Pattern.compile("""(?<![\w/])https?://[^\s<>()\[\]"'`]+""")
    private val htmlBlockStartRegex = Regex(
        """^ {0,3}<(/?)(?:table|thead|tbody|tfoot|tr|th|td|details|summary|section|div|p|h[1-6]|hr|blockquote|pre|ol|ul|li|dl|dt|dd|script|iframe|form|input|style|button|picture)\b""",
        RegexOption.IGNORE_CASE,
    )

    private fun normalizeNewlines(text: String): String =
        text.replace("\r\n", "\n").replace("\r", "\n")

    /** Pre-scans footnote definitions outside fenced code blocks so forward references resolve. */
    private fun collectFootnoteDefinitions(text: String): Set<String> {
        val labels = LinkedHashSet<String>()
        var fenceChar = '\u0000'
        var fenceLen = 0
        for (line in text.split("\n")) {
            if (fenceChar != '\u0000') {
                if (isFenceClose(line, fenceChar, fenceLen)) {
                    fenceChar = '\u0000'
                    fenceLen = 0
                }
                continue
            }
            val fence = fenceOpenRegex.matchEntire(line)
            if (fence != null) {
                val marker = fence.groupValues[2]
                val info = fence.groupValues[3]
                if (marker[0] != '`' || !info.contains('`')) {
                    fenceChar = marker[0]
                    fenceLen = marker.length
                    continue
                }
            }
            val fn = footnoteDefRegex.matchEntire(line)
            if (fn != null) {
                labels.add(fn.groupValues[1])
            }
        }
        return labels
    }

    private fun isFenceClose(line: String, fenceChar: Char, fenceLen: Int): Boolean {
        var i = 0
        while (i < line.length && i < 3 && line[i] == ' ') i++
        var run = 0
        while (i + run < line.length && line[i + run] == fenceChar) run++
        return run >= fenceLen && line.substring(i + run).trim().isEmpty()
    }

    // ---- block parser -> MarkdownBlock ----

    private fun parseBlocks(lines: List<String>, ctx: ParseContext): List<MarkdownBlock> {
        val out = ArrayList<MarkdownBlock>()
        var i = 0
        val n = lines.size
        while (i < n) {
            val line = lines[i]
            if (line.trim().isEmpty()) {
                i++
                continue
            }

            // 1. Fenced code block
            val fence = fenceOpenRegex.matchEntire(line)
            if (fence != null) {
                val indent = fence.groupValues[1].length
                val marker = fence.groupValues[2]
                val info = unescapeAll(fence.groupValues[3]).trim()
                if (marker[0] != '`' || !info.contains('`')) {
                    val codeLines = ArrayList<String>()
                    i++
                    while (i < n && !isFenceClose(lines[i], marker[0], marker.length)) {
                        codeLines.add(stripLeadingSpaces(lines[i], indent))
                        i++
                    }
                    if (i < n) i++ // consume closing fence
                    out.add(
                        MarkdownBlock.Code(
                            language = info.ifEmpty { null },
                            text = codeLines.joinToString("\n"),
                        ),
                    )
                    continue
                }
            }

            // 2. Footnote definition (`[^label]: ...`)
            val fnDef = footnoteDefRegex.matchEntire(line)
            if (fnDef != null) {
                val label = fnDef.groupValues[1]
                val number = ctx.numberFor(label)
                val bodyLines = ArrayList<String>()
                bodyLines.add(fnDef.groupValues[2])
                i++
                while (i < n) {
                    val next = lines[i]
                    if (next.trim().isEmpty()) {
                        if (i + 1 < n && (lines[i + 1].startsWith("  ") || lines[i + 1].startsWith("\t"))) {
                            bodyLines.add("")
                            i++
                            continue
                        }
                        break
                    }
                    if (next.startsWith("  ") || next.startsWith("\t")) {
                        bodyLines.add(stripIndent(next, 2))
                        i++
                    } else {
                        break
                    }
                }
                out.add(
                    MarkdownBlock.FootnoteDefinition(
                        label = label,
                        number = number,
                        blocks = parseBlocks(bodyLines, ctx),
                    ),
                )
                continue
            }

            // 3. ATX Heading
            val heading = headingRegex.matchEntire(line)
            if (heading != null) {
                val level = heading.groupValues[1].length
                val content = heading.groupValues[2].trim()
                val tokens = tokenizeInline(content, ctx, linkify = true)
                out.addAll(splitInlineBlocks(tokens) { MarkdownBlock.Heading(level, it) })
                i++
                continue
            }

            // 4. Thematic break
            if (thematicBreakRegex.matches(line)) {
                out.add(MarkdownBlock.Rule)
                i++
                continue
            }

            // 5. Block quote
            if (line.trimStart().startsWith(">") && leadingSpaces(line) <= 3) {
                val quoteLines = ArrayList<String>()
                while (i < n) {
                    val q = lines[i]
                    val spaces = leadingSpaces(q)
                    if (spaces <= 3 && spaces < q.length && q[spaces] == '>') {
                        var rest = q.substring(spaces + 1)
                        if (rest.startsWith(" ")) rest = rest.substring(1)
                        quoteLines.add(rest)
                        i++
                    } else {
                        break
                    }
                }
                out.add(MarkdownBlock.Quote(parseBlocks(quoteLines, ctx)))
                continue
            }

            // 6. GFM Pipe Table
            if (i + 1 < n) {
                val alignments = parseTableSeparator(lines[i + 1])
                if (alignments != null && line.contains('|')) {
                    val headerCells = splitTableCells(line)
                    if (headerCells.size == alignments.size) {
                        val header = headerCells.map { cell ->
                            buildInlineText(tokenizeInline(cell, ctx, linkify = true))
                        }
                        val rows = ArrayList<List<InlineText>>()
                        i += 2
                        while (i < n && lines[i].trim().isNotEmpty() && lines[i].contains('|')) {
                            val rowCells = splitTableCells(lines[i])
                            val normalizedRow = List(alignments.size) { idx ->
                                val rawCell = rowCells.getOrNull(idx).orEmpty()
                                buildInlineText(tokenizeInline(rawCell, ctx, linkify = true))
                            }
                            rows.add(normalizedRow)
                            i++
                        }
                        out.add(MarkdownBlock.Table(MarkdownTable(header, rows, alignments)))
                        continue
                    }
                }
            }

            // 7. Unordered / Ordered List
            val listStart = matchListItem(line)
            if (listStart != null) {
                val (listBlock, nextIdx) = parseList(lines, i, listStart, ctx)
                out.add(listBlock)
                i = nextIdx
                continue
            }

            // 8. Standalone HTML block line (e.g. `<details>`, `<summary>Title</summary>`, `</details>`)
            if (htmlBlockStartRegex.containsMatchIn(line)) {
                val plain = MarkdownHtml.htmlToPlainText(line).trim()
                if (plain.isNotEmpty()) {
                    out.add(MarkdownBlock.Paragraph(InlineText.plain(plain)))
                }
                i++
                continue
            }

            // 9. Paragraph (collect until blank line or interrupting block)
            val paraLines = ArrayList<String>()
            while (i < n) {
                val cur = lines[i]
                if (cur.trim().isEmpty()) break
                if (paraLines.isNotEmpty() && isParagraphInterrupt(lines, i)) break
                paraLines.add(cur)
                i++
            }
            val joined = joinParagraphLines(paraLines)
            val tokens = tokenizeInline(joined, ctx, linkify = true)
            out.addAll(splitInlineBlocks(tokens) { MarkdownBlock.Paragraph(it) })
        }
        return out
    }

    private fun isParagraphInterrupt(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        if (fenceOpenRegex.matches(line)) return true
        if (headingRegex.matches(line)) return true
        if (thematicBreakRegex.matches(line)) return true
        if (leadingSpaces(line) <= 3 && line.trimStart().startsWith(">")) return true
        if (footnoteDefRegex.matches(line)) return true
        if (matchListItem(line) != null) return true
        if (htmlBlockStartRegex.containsMatchIn(line)) return true
        if (index + 1 < lines.size && parseTableSeparator(lines[index + 1]) != null && line.contains('|')) return true
        return false
    }

    private fun joinParagraphLines(lines: List<String>): String {
        val sb = StringBuilder()
        for ((idx, rawLine) in lines.withIndex()) {
            var line = if (idx == 0) rawLine.trimStart() else rawLine.trimStart()
            if (idx < lines.lastIndex) {
                // Hard breaks (`\` or two trailing spaces) and soft breaks both become `\n`.
                line = when {
                    line.endsWith("\\") -> line.dropLast(1)
                    line.endsWith("  ") -> line.trimEnd(' ')
                    else -> line
                }
                sb.append(line).append('\n')
            } else {
                sb.append(line)
            }
        }
        return sb.toString()
    }

    private data class ListMatch(
        val indent: Int,
        val ordered: Boolean,
        val startNumber: Int,
        val delimiter: Char,
        val contentColumn: Int,
        val content: String,
    )

    private fun matchListItem(line: String): ListMatch? {
        unorderedListRegex.matchEntire(line)?.let { m ->
            val indent = m.groupValues[1].length
            val delim = m.groupValues[2][0]
            val content = m.groupValues[3]
            val contentCol = if (content.isEmpty()) indent + 2 else line.length - content.length
            return ListMatch(indent, ordered = false, startNumber = 1, delimiter = delim, contentColumn = contentCol, content = content)
        }
        orderedListRegex.matchEntire(line)?.let { m ->
            val indent = m.groupValues[1].length
            val num = m.groupValues[2].toIntOrNull() ?: return null
            val delim = m.groupValues[3][0]
            val content = m.groupValues[4]
            val contentCol = if (content.isEmpty()) indent + m.groupValues[2].length + 2 else line.length - content.length
            return ListMatch(indent, ordered = true, startNumber = num, delimiter = delim, contentColumn = contentCol, content = content)
        }
        return null
    }

    private fun parseList(
        lines: List<String>,
        startIdx: Int,
        first: ListMatch,
        ctx: ParseContext,
    ): Pair<MarkdownBlock.ListBlock, Int> {
        val items = ArrayList<MarkdownListItem>()
        var i = startIdx
        val n = lines.size
        while (i < n) {
            val match = matchListItem(lines[i]) ?: break
            if (match.indent != first.indent || match.ordered != first.ordered || match.delimiter != first.delimiter) {
                break
            }
            val itemLines = ArrayList<String>()
            itemLines.add(match.content)
            i++
            while (i < n) {
                val next = lines[i]
                if (next.trim().isEmpty()) {
                    // Continue item if next non-blank line is indented to at least contentColumn.
                    var look = i + 1
                    while (look < n && lines[look].trim().isEmpty()) look++
                    if (look < n && leadingSpaces(lines[look]) >= match.contentColumn) {
                        itemLines.add("")
                        i++
                        continue
                    }
                    break
                }
                val nextIndent = leadingSpaces(next)
                if (nextIndent >= match.contentColumn) {
                    itemLines.add(stripLeadingSpaces(next, match.contentColumn))
                    i++
                    continue
                }
                val nextItem = matchListItem(next)
                if (nextItem != null && nextItem.indent > first.indent) {
                    itemLines.add(stripLeadingSpaces(next, minOf(nextIndent, match.contentColumn)))
                    i++
                    continue
                }
                // Lazy continuation line belonging to the same list item if not starting a new block.
                if (nextItem == null && !isParagraphInterrupt(lines, i)) {
                    itemLines.add(next.trimStart())
                    i++
                    continue
                }
                break
            }

            // Detect read-only task-list marker `[ ] ` / `[x] ` / `[X] ` on first unescaped line.
            var checked: Boolean? = null
            if (itemLines.isNotEmpty()) {
                val task = taskMarkerRegex.find(itemLines[0])
                if (task != null) {
                    checked = task.groupValues[1] != " "
                    itemLines[0] = itemLines[0].substring(task.range.last + 1)
                }
            }
            items.add(MarkdownListItem(blocks = parseBlocks(itemLines, ctx), checked = checked))
        }
        return MarkdownBlock.ListBlock(ordered = first.ordered, start = first.startNumber, items = items) to i
    }

    // ---- GFM Table helpers ----

    private fun parseTableSeparator(line: String): List<MarkdownTable.Alignment>? {
        val trimmed = line.trim()
        if (!trimmed.contains('-') || !trimmed.contains('|')) return null
        val cells = splitTableCells(trimmed)
        if (cells.isEmpty()) return null
        val alignments = ArrayList<MarkdownTable.Alignment>(cells.size)
        for (cell in cells) {
            if (!tableSepCellRegex.matches(cell)) return null
            val c = cell.trim()
            val left = c.startsWith(':')
            val right = c.endsWith(':')
            alignments.add(
                when {
                    left && right -> MarkdownTable.Alignment.CENTER
                    right -> MarkdownTable.Alignment.TRAILING
                    else -> MarkdownTable.Alignment.LEADING
                },
            )
        }
        return alignments
    }

    /** Splits a GFM table row on unescaped `|` delimiters (preserving `\|` inside cells and code). */
    private fun splitTableCells(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith('|')) s = s.substring(1)
        if (s.endsWith('|') && !isEscaped(s, s.lastIndex)) s = s.dropLast(1)
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length && s[i + 1] == '|') {
                cur.append('|')
                i += 2
            } else if (c == '`') {
                val end = findClosingBackticks(s, i)
                val codeSlice = s.substring(i, end).replace("\\|", "|")
                cur.append(codeSlice)
                i = end
            } else if (c == '|') {
                cells.add(cur.toString().trim())
                cur.setLength(0)
                i++
            } else {
                cur.append(c)
                i++
            }
        }
        cells.add(cur.toString().trim())
        return cells
    }

    private fun isEscaped(s: String, idx: Int): Boolean {
        var slashes = 0
        var k = idx - 1
        while (k >= 0 && s[k] == '\\') {
            slashes++
            k--
        }
        return slashes % 2 == 1
    }

    private fun findClosingBackticks(s: String, start: Int): Int {
        var ticks = 0
        while (start + ticks < s.length && s[start + ticks] == '`') ticks++
        var i = start + ticks
        while (i < s.length) {
            if (s[i] != '`') {
                i++
                continue
            }
            var run = 0
            while (i + run < s.length && s[i + run] == '`') run++
            if (run == ticks) return i + run
            i += run
        }
        return start + ticks
    }

    // ---- Inline tokenizer ----

    private sealed interface InlineToken {
        class Text(val value: String) : InlineToken
        class CodeSpan(val code: String) : InlineToken
        class Emphasis(val kind: Kind, val children: List<InlineToken>) : InlineToken {
            enum class Kind { BOLD, ITALIC, STRIKETHROUGH }
        }

        class Link(val href: String, val children: List<InlineToken>) : InlineToken
        class Image(val src: String, val alt: String) : InlineToken
        data object LineBreak : InlineToken
        class FootnoteReference(val label: String, val number: Int) : InlineToken
        class RawHtml(val raw: String) : InlineToken
    }

    private val inlineHtmlTagRegex = Regex(
        """^(?:<!--[\s\S]*?-->|</?[a-zA-Z][a-zA-Z0-9-]*(?=[\s/>])(?:[^"'<>]|"[^"]*"|'[^']*')*>)""",
    )

    private fun tokenizeInline(
        input: String,
        ctx: ParseContext,
        linkify: Boolean,
    ): List<InlineToken> {
        val tokens = ArrayList<InlineToken>()
        val textBuf = StringBuilder()
        fun flushText() {
            if (textBuf.isNotEmpty()) {
                val raw = textBuf.toString()
                textBuf.setLength(0)
                if (linkify) appendWithBareUrls(raw, tokens) else tokens.add(InlineToken.Text(raw))
            }
        }

        val n = input.length
        var i = 0
        while (i < n) {
            val c = input[i]
            when {
                c == '\n' -> {
                    flushText()
                    tokens.add(InlineToken.LineBreak)
                    i++
                }
                c == '\\' && i + 1 < n && isAsciiPunctuation(input[i + 1]) -> {
                    textBuf.append(input[i + 1])
                    i += 2
                }
                c == '`' -> {
                    var ticks = 0
                    while (i + ticks < n && input[i + ticks] == '`') ticks++
                    val closeStart = findMatchingBacktickRun(input, i + ticks, ticks)
                    if (closeStart >= 0) {
                        flushText()
                        var inner = input.substring(i + ticks, closeStart).replace('\n', ' ')
                        if (inner.length >= 2 && inner.startsWith(' ') && inner.endsWith(' ') && inner.any { it != ' ' }) {
                            inner = inner.substring(1, inner.length - 1)
                        }
                        tokens.add(InlineToken.CodeSpan(inner))
                        i = closeStart + ticks
                    } else {
                        textBuf.append(input, i, i + ticks)
                        i += ticks
                    }
                }
                c == '!' && i + 1 < n && input[i + 1] == '[' -> {
                    val parsed = parseBracketLink(input, i + 1)
                    if (parsed != null) {
                        flushText()
                        tokens.add(InlineToken.Image(src = parsed.href, alt = parsed.labelRaw))
                        i = parsed.endExclusive
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                c == '[' && i + 1 < n && input[i + 1] == '^' -> {
                    val close = input.indexOf(']', i + 2)
                    if (close > i + 2) {
                        val label = input.substring(i + 2, close)
                        if (label in ctx.definedFootnotes && !label.any { it.isWhitespace() }) {
                            flushText()
                            tokens.add(InlineToken.FootnoteReference(label, ctx.numberFor(label)))
                            i = close + 1
                            continue
                        }
                    }
                    textBuf.append(c)
                    i++
                }
                c == '[' -> {
                    val parsed = parseBracketLink(input, i)
                    if (parsed != null) {
                        flushText()
                        val children = tokenizeInline(parsed.labelRaw, ctx, linkify = false)
                        tokens.add(InlineToken.Link(href = parsed.href, children = children))
                        i = parsed.endExclusive
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                (c == '*' && i + 1 < n && input[i + 1] == '*') ||
                    (c == '_' && i + 1 < n && input[i + 1] == '_' && isWordEdgeBefore(input, i)) -> {
                    val delim = input.substring(i, i + 2)
                    val close = findClosingDelim(input, i + 2, delim, wordEdge = c == '_')
                    if (close >= 0) {
                        flushText()
                        val children = tokenizeInline(input.substring(i + 2, close), ctx, linkify)
                        tokens.add(InlineToken.Emphasis(InlineToken.Emphasis.Kind.BOLD, children))
                        i = close + 2
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                c == '~' && i + 1 < n && input[i + 1] == '~' -> {
                    val close = findClosingDelim(input, i + 2, "~~", wordEdge = false)
                    if (close >= 0) {
                        flushText()
                        val children = tokenizeInline(input.substring(i + 2, close), ctx, linkify)
                        tokens.add(InlineToken.Emphasis(InlineToken.Emphasis.Kind.STRIKETHROUGH, children))
                        i = close + 2
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                c == '*' || (c == '_' && isWordEdgeBefore(input, i)) -> {
                    val delim = c.toString()
                    val close = findClosingDelim(input, i + 1, delim, wordEdge = c == '_')
                    if (close >= 0) {
                        flushText()
                        val children = tokenizeInline(input.substring(i + 1, close), ctx, linkify)
                        tokens.add(InlineToken.Emphasis(InlineToken.Emphasis.Kind.ITALIC, children))
                        i = close + 1
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                c == '<' -> {
                    val match = inlineHtmlTagRegex.find(input.substring(i))
                    if (match != null) {
                        flushText()
                        tokens.add(InlineToken.RawHtml(match.value))
                        i += match.value.length
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                c == '&' -> {
                    val entEnd = matchHtmlEntityEnd(input, i)
                    if (entEnd > i) {
                        textBuf.append(MarkdownHtml.decodeBasicEntities(input.substring(i, entEnd)))
                        i = entEnd
                    } else {
                        textBuf.append(c)
                        i++
                    }
                }
                else -> {
                    textBuf.append(c)
                    i++
                }
            }
        }
        flushText()
        return tokens
    }

    private fun appendWithBareUrls(text: String, tokens: MutableList<InlineToken>) {
        val matcher = bareUrlPattern.matcher(text)
        if (!matcher.find()) {
            tokens.add(InlineToken.Text(text))
            return
        }
        var last = 0
        do {
            val start = matcher.start()
            var end = matcher.end()
            while (end > start && text[end - 1] in ".,;:!?)") end--
            if (start > last) tokens.add(InlineToken.Text(text.substring(last, start)))
            val url = text.substring(start, end)
            tokens.add(InlineToken.Link(href = url, children = listOf(InlineToken.Text(url))))
            last = end
        } while (matcher.find())
        if (last < text.length) tokens.add(InlineToken.Text(text.substring(last)))
    }

    private data class ParsedLink(val labelRaw: String, val href: String, val endExclusive: Int)

    private fun parseBracketLink(input: String, openBracket: Int): ParsedLink? {
        val n = input.length
        var depth = 0
        var i = openBracket
        while (i < n) {
            when (input[i]) {
                '\\' -> i += 2
                '`' -> i = findClosingBackticks(input, i)
                '[' -> {
                    depth++
                    i++
                }
                ']' -> {
                    depth--
                    if (depth == 0) break
                    i++
                }
                else -> i++
            }
        }
        if (i >= n || input[i] != ']') return null
        val labelRaw = input.substring(openBracket + 1, i)
        val openParen = i + 1
        if (openParen >= n || input[openParen] != '(') return null

        var p = openParen + 1
        while (p < n && input[p] == ' ') p++
        val href: String
        if (p < n && input[p] == '<') {
            val closeAngle = input.indexOf('>', p + 1)
            if (closeAngle < 0) return null
            href = input.substring(p + 1, closeAngle)
            p = closeAngle + 1
            while (p < n && input[p] != ')') p++
            if (p >= n) return null
        } else {
            val destStart = p
            var parenDepth = 0
            while (p < n) {
                when (input[p]) {
                    '\\' -> p += 2
                    '(' -> {
                        parenDepth++
                        p++
                    }
                    ')' -> {
                        if (parenDepth == 0) break
                        parenDepth--
                        p++
                    }
                    else -> p++
                }
            }
            if (p >= n || input[p] != ')') return null
            val rawTarget = input.substring(destStart, p).trim()
            // Strip optional quoted title after destination (`url "title"`).
            val spaceIdx = rawTarget.indexOfFirst { it == ' ' || it == '\t' }
            href = if (spaceIdx > 0 && (rawTarget.endsWith('"') || rawTarget.endsWith('\''))) {
                rawTarget.substring(0, spaceIdx)
            } else {
                rawTarget
            }
        }
        return ParsedLink(labelRaw = labelRaw, href = href, endExclusive = p + 1)
    }

    private fun findMatchingBacktickRun(input: String, from: Int, ticks: Int): Int {
        var i = from
        val n = input.length
        while (i < n) {
            if (input[i] != '`') {
                i++
                continue
            }
            var run = 0
            while (i + run < n && input[i + run] == '`') run++
            if (run == ticks) return i
            i += run
        }
        return -1
    }

    private fun findClosingDelim(input: String, from: Int, delim: String, wordEdge: Boolean): Int {
        val n = input.length
        val dLen = delim.length
        if (from >= n || input[from].isWhitespace()) return -1
        var i = from
        while (i + dLen <= n) {
            when (input[i]) {
                '\\' -> {
                    i += 2
                    continue
                }
                '`' -> {
                    i = findClosingBackticks(input, i)
                    continue
                }
            }
            if (input.regionMatches(i, delim, 0, dLen) && !input[i - 1].isWhitespace()) {
                val afterIdx = i + dLen
                if (!wordEdge || isWordEdgeAfter(input, afterIdx)) {
                    // For single `*`/`_`, do not match inside `**`/`__` unless exact closing.
                    if (dLen == 1 && afterIdx < n && input[afterIdx] == delim[0]) {
                        i += 2
                        continue
                    }
                    return i
                }
            }
            i++
        }
        return -1
    }

    private fun isWordEdgeBefore(s: String, idx: Int): Boolean =
        idx == 0 || !isAsciiWord(s[idx - 1])

    private fun isWordEdgeAfter(s: String, idx: Int): Boolean =
        idx >= s.length || !isAsciiWord(s[idx])

    private fun isAsciiWord(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '_'

    private fun matchHtmlEntityEnd(s: String, start: Int): Int {
        val semi = s.indexOf(';', start + 1)
        if (semi < 0 || semi - start > 12) return -1
        val body = s.substring(start + 1, semi)
        val valid = when {
            body.startsWith("#x", ignoreCase = true) -> body.length > 2 && body.drop(2).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            body.startsWith("#") -> body.length > 1 && body.drop(1).all { it in '0'..'9' }
            else -> body.isNotEmpty() && body[0] in 'A'..'z' && body.all { it.isLetterOrDigit() }
        }
        return if (valid) semi + 1 else -1
    }

    private fun buildInlineText(tokens: List<InlineToken>): InlineText {
        val runs = ArrayList<InlineRun>()
        fun appendRun(text: String, style: InlineStyle) {
            if (text.isEmpty()) return
            val last = runs.lastOrNull()
            if (last != null && last.style == style) {
                runs[runs.lastIndex] = last.copy(text = last.text + text)
            } else {
                runs.add(InlineRun(text, style))
            }
        }

        fun emit(list: List<InlineToken>, style: InlineStyle) {
            for (tok in list) {
                when (tok) {
                    is InlineToken.Text -> appendRun(tok.value, style)
                    is InlineToken.CodeSpan -> appendRun(tok.code, style.copy(code = true))
                    is InlineToken.Emphasis -> {
                        val nextStyle = when (tok.kind) {
                            InlineToken.Emphasis.Kind.BOLD -> style.copy(bold = true)
                            InlineToken.Emphasis.Kind.ITALIC -> style.copy(italic = true)
                            InlineToken.Emphasis.Kind.STRIKETHROUGH -> style.copy(strikethrough = true)
                        }
                        emit(tok.children, nextStyle)
                    }
                    is InlineToken.Link -> {
                        val todoId = TodoRef.idOfHref(tok.href)
                        emit(tok.children, style.copy(link = tok.href, todoRefId = todoId))
                    }
                    is InlineToken.Image -> appendRun(tok.alt, style)
                    is InlineToken.LineBreak -> appendRun("\n", style)
                    is InlineToken.FootnoteReference -> appendRun(
                        tok.number.toString(),
                        style.copy(footnoteLabel = tok.label, footnoteNumber = tok.number),
                    )
                    is InlineToken.RawHtml -> {
                        val plain = MarkdownHtml.htmlToPlainText(tok.raw)
                        appendRun(plain, style)
                    }
                }
            }
        }

        emit(tokens, InlineStyle())
        return InlineText(runs)
    }

    /** Splits inline tokens at standalone images into separate [MarkdownBlock.Image] blocks. */
    private fun splitInlineBlocks(
        tokens: List<InlineToken>,
        make: (InlineText) -> MarkdownBlock,
    ): List<MarkdownBlock> {
        val out = ArrayList<MarkdownBlock>()
        val current = ArrayList<InlineToken>()
        fun flush() {
            if (current.isEmpty()) return
            val inline = buildInlineText(current)
            current.clear()
            if (!inline.isEmpty()) out.add(make(inline))
        }
        for (tok in tokens) {
            if (tok is InlineToken.Image) {
                flush()
                out.add(MarkdownBlock.Image(source = tok.src, alt = tok.alt))
            } else {
                current.add(tok)
            }
        }
        flush()
        return out
    }

    // ---- Safe HTML renderer (for markdown-html.json & markdown-notes.json verification) ----

    private fun renderBlocksToHtml(lines: List<String>, ctx: ParseContext): String {
        val html = StringBuilder()
        var i = 0
        val n = lines.size
        while (i < n) {
            val line = lines[i]
            if (line.trim().isEmpty()) {
                i++
                continue
            }

            // 1. Fenced code block
            val fence = fenceOpenRegex.matchEntire(line)
            if (fence != null) {
                val indent = fence.groupValues[1].length
                val marker = fence.groupValues[2]
                val info = unescapeAll(fence.groupValues[3]).trim()
                if (marker[0] != '`' || !info.contains('`')) {
                    val codeLines = ArrayList<String>()
                    i++
                    while (i < n && !isFenceClose(lines[i], marker[0], marker.length)) {
                        codeLines.add(stripLeadingSpaces(lines[i], indent))
                        i++
                    }
                    if (i < n) i++
                    val body = if (codeLines.isEmpty()) "" else codeLines.joinToString("\n") + "\n"
                    html.append("<pre><code>").append(MarkdownHtml.escapeHtml(body)).append("</code></pre>\n")
                    continue
                }
            }

            // 2. Footnote definition
            val fnDef = footnoteDefRegex.matchEntire(line)
            if (fnDef != null) {
                val label = fnDef.groupValues[1]
                val number = ctx.numberFor(label)
                val bodyLines = ArrayList<String>()
                bodyLines.add(fnDef.groupValues[2])
                i++
                while (i < n && (lines[i].startsWith("  ") || lines[i].startsWith("\t"))) {
                    bodyLines.add(stripIndent(lines[i], 2))
                    i++
                }
                html.append("<div class=\"footnote-definition\" id=\"")
                    .append(MarkdownHtml.escapeHtml(label))
                    .append("\"><sup class=\"footnote-definition-label\">")
                    .append(number)
                    .append("</sup>\n")
                    .append(renderBlocksToHtml(bodyLines, ctx))
                    .append("</div>\n")
                continue
            }

            // 3. ATX Heading
            val heading = headingRegex.matchEntire(line)
            if (heading != null) {
                val level = heading.groupValues[1].length
                val content = heading.groupValues[2].trim()
                html.append("<h$level>")
                    .append(renderInlineToHtml(tokenizeInline(content, ctx, linkify = true)))
                    .append("</h$level>\n")
                i++
                continue
            }

            // 4. Thematic break
            if (thematicBreakRegex.matches(line)) {
                html.append("<hr>\n")
                i++
                continue
            }

            // 5. Block quote
            if (leadingSpaces(line) <= 3 && line.trimStart().startsWith(">")) {
                val quoteLines = ArrayList<String>()
                while (i < n && leadingSpaces(lines[i]) <= 3 && lines[i].trimStart().startsWith(">")) {
                    var rest = lines[i].trimStart().substring(1)
                    if (rest.startsWith(" ")) rest = rest.substring(1)
                    quoteLines.add(rest)
                    i++
                }
                html.append("<blockquote>\n").append(renderBlocksToHtml(quoteLines, ctx)).append("</blockquote>\n")
                continue
            }

            // 6. GFM Pipe Table
            if (i + 1 < n) {
                val alignments = parseTableSeparator(lines[i + 1])
                if (alignments != null && line.contains('|')) {
                    val headerCells = splitTableCells(line)
                    if (headerCells.size == alignments.size) {
                        val headerHtml = headerCells.map { renderInlineToHtml(tokenizeInline(it, ctx, linkify = true)) }
                        val labels = headerHtml.map { MarkdownHtml.columnLabel(it) }
                        val rows = ArrayList<List<String>>()
                        i += 2
                        while (i < n && lines[i].trim().isNotEmpty() && lines[i].contains('|')) {
                            val cells = splitTableCells(lines[i])
                            rows.add(List(alignments.size) { idx ->
                                renderInlineToHtml(tokenizeInline(cells.getOrNull(idx).orEmpty(), ctx, linkify = true))
                            })
                            i++
                        }
                        html.append("<div class=\"table-block\" data-cols=\"${alignments.size}\" data-rows=\"${rows.size}\"><div class=\"table-scroll\"><table><thead><tr>")
                        for (h in headerHtml) html.append("<th>").append(h).append("</th>")
                        html.append("</tr></thead><tbody>")
                        for (row in rows) {
                            html.append("<tr>")
                            for ((colIdx, cellHtml) in row.withIndex()) {
                                html.append("<td data-col-label=\"")
                                    .append(MarkdownHtml.escapeHtml(labels[colIdx]))
                                    .append("\">")
                                    .append(cellHtml)
                                    .append("</td>")
                            }
                            html.append("</tr>")
                        }
                        html.append("</tbody></table></div></div>\n")
                        continue
                    }
                }
            }

            // 7. Lists
            val listStart = matchListItem(line)
            if (listStart != null) {
                val (listHtml, nextIdx) = renderListToHtml(lines, i, listStart, ctx)
                html.append(listHtml)
                i = nextIdx
                continue
            }

            // 8. HTML block lines (e.g. `<details>`, `<table>`, `<section><div>...`)
            if (htmlBlockStartRegex.containsMatchIn(line)) {
                val blockLines = ArrayList<String>()
                while (i < n && lines[i].trim().isNotEmpty()) {
                    blockLines.add(lines[i])
                    i++
                }
                val sanitized = MarkdownHtml.sanitizeSegment(blockLines.joinToString("\n"), isBlock = true)
                html.append(wrapRawHtmlTables(sanitized)).append('\n')
                continue
            }

            // 9. Paragraph
            val paraLines = ArrayList<String>()
            while (i < n) {
                val cur = lines[i]
                if (cur.trim().isEmpty()) break
                if (paraLines.isNotEmpty() && isParagraphInterrupt(lines, i)) break
                paraLines.add(cur)
                i++
            }
            val joined = joinParagraphLines(paraLines)
            html.append("<p>")
                .append(renderInlineToHtml(tokenizeInline(joined, ctx, linkify = true)))
                .append("</p>\n")
        }
        return html.toString()
    }

    private fun renderListToHtml(
        lines: List<String>,
        startIdx: Int,
        first: ListMatch,
        ctx: ParseContext,
    ): Pair<String, Int> {
        val sb = StringBuilder()
        val tag = if (first.ordered) "ol" else "ul"
        if (first.ordered && first.startNumber != 1) {
            sb.append("<ol start=\"${first.startNumber}\">\n")
        } else {
            sb.append("<$tag>\n")
        }
        var i = startIdx
        val n = lines.size
        while (i < n) {
            val match = matchListItem(lines[i]) ?: break
            if (match.indent != first.indent || match.ordered != first.ordered || match.delimiter != first.delimiter) {
                break
            }
            val itemLines = ArrayList<String>()
            itemLines.add(match.content)
            i++
            while (i < n) {
                val next = lines[i]
                if (next.trim().isEmpty()) break
                val nextIndent = leadingSpaces(next)
                if (nextIndent >= match.contentColumn) {
                    itemLines.add(stripLeadingSpaces(next, match.contentColumn))
                    i++
                    continue
                }
                val nextItem = matchListItem(next)
                if (nextItem != null && nextItem.indent > first.indent) {
                    itemLines.add(stripLeadingSpaces(next, minOf(nextIndent, match.contentColumn)))
                    i++
                    continue
                }
                break
            }
            var checkboxHtml = ""
            if (itemLines.isNotEmpty()) {
                val task = taskMarkerRegex.find(itemLines[0])
                if (task != null) {
                    val checkedAttr = if (task.groupValues[1] != " ") " checked" else ""
                    checkboxHtml = "<input disabled type=\"checkbox\"$checkedAttr>\n"
                    itemLines[0] = itemLines[0].substring(task.range.last + 1)
                }
            }
            sb.append("<li>").append(checkboxHtml).append(renderBlocksToHtml(itemLines, ctx)).append("</li>\n")
        }
        sb.append("</$tag>\n")
        return sb.toString() to i
    }

    private fun renderInlineToHtml(tokens: List<InlineToken>): String {
        val sb = StringBuilder()
        for (tok in tokens) {
            when (tok) {
                is InlineToken.Text -> sb.append(MarkdownHtml.escapeHtml(tok.value))
                is InlineToken.CodeSpan -> sb.append("<code>").append(MarkdownHtml.escapeHtml(tok.code)).append("</code>")
                is InlineToken.Emphasis -> {
                    val tag = when (tok.kind) {
                        InlineToken.Emphasis.Kind.BOLD -> "strong"
                        InlineToken.Emphasis.Kind.ITALIC -> "em"
                        InlineToken.Emphasis.Kind.STRIKETHROUGH -> "s"
                    }
                    sb.append("<$tag>").append(renderInlineToHtml(tok.children)).append("</$tag>")
                }
                is InlineToken.Link -> {
                    val inner = renderInlineToHtml(tok.children)
                    if (MarkdownHtml.validateLink(tok.href)) {
                        sb.append("<a href=\"").append(MarkdownHtml.escapeHtml(tok.href)).append("\">")
                            .append(inner).append("</a>")
                    } else {
                        sb.append("<a>").append(inner).append("</a>")
                    }
                }
                is InlineToken.Image -> {
                    if (MarkdownHtml.validateLink(tok.src)) {
                        sb.append("<img src=\"").append(MarkdownHtml.escapeHtml(tok.src))
                            .append("\" alt=\"").append(MarkdownHtml.escapeHtml(tok.alt)).append("\">")
                    } else {
                        sb.append(MarkdownHtml.escapeHtml(tok.alt))
                    }
                }
                is InlineToken.LineBreak -> sb.append("<br>")
                is InlineToken.FootnoteReference -> {
                    val encoded = MarkdownNotes.encodeFragmentComponent(tok.label)
                    sb.append("<sup class=\"footnote-reference\"><a href=\"#")
                        .append(MarkdownHtml.escapeHtml(encoded))
                        .append("\">")
                        .append(tok.number)
                        .append("</a></sup>")
                }
                is InlineToken.RawHtml -> {
                    sb.append(MarkdownHtml.sanitizeSegment(tok.raw, isBlock = false))
                }
            }
        }
        return sb.toString()
    }

    /** Wraps top-level `<table data-md-raw>...</table>` blocks in `.table-block` and normalizes implicit `<tbody>`. */
    private fun wrapRawHtmlTables(html: String): String {
        if (!html.contains("<table data-md-raw")) return html
        val tableRegex = Regex("""<table data-md-raw([^>]*)>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
        return tableRegex.replace(html) { m ->
            val attrs = m.groupValues[1]
            var inner = m.groupValues[2]
            // Match HTML5 implicit <tbody> wrapping when a raw table contains <tr> without <tbody>/<thead>/<tfoot>.
            if (!inner.contains("<tbody", ignoreCase = true) &&
                !inner.contains("<thead", ignoreCase = true) &&
                !inner.contains("<tfoot", ignoreCase = true) &&
                inner.contains("<tr", ignoreCase = true)
            ) {
                inner = "<tbody>$inner</tbody>"
            }
            "<div class=\"table-block\"><div class=\"table-scroll\"><table$attrs>$inner</table></div></div>"
        }
    }

    private fun leadingSpaces(line: String): Int {
        var count = 0
        while (count < line.length && line[count] == ' ') count++
        return count
    }

    private fun stripLeadingSpaces(line: String, max: Int): String {
        var i = 0
        while (i < line.length && i < max && line[i] == ' ') i++
        return line.substring(i)
    }

    private fun stripIndent(line: String, spaces: Int): String = when {
        line.startsWith("\t") -> line.substring(1)
        else -> stripLeadingSpaces(line, spaces)
    }

    private fun isAsciiPunctuation(c: Char): Boolean =
        (c in '!'..'/') || (c in ':'..'@') || (c in '['..'`') || (c in '{'..'~')

    private fun unescapeAll(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] == '\\' && i + 1 < text.length && isAsciiPunctuation(text[i + 1])) {
                sb.append(text[i + 1])
                i += 2
            } else {
                sb.append(text[i])
                i++
            }
        }
        return sb.toString()
    }
}
