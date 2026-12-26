package com.naituw.humaninloop.markdown

/**
 * Determines whether a fenced code block should soft-wrap by default (prose/logs) vs scroll
 * horizontally (code, ASCII diagrams, box-drawing trees, column-aligned tables), and serializes
 * [MarkdownTable] back to copyable GFM Markdown.
 *
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHMarkdown/WideBlockHeuristic.swift`.
 */
object WideBlockHeuristic {
    private val textLanguages: Set<String> = setOf(
        "text", "txt", "plain", "plaintext", "markdown", "md", "log", "output", "prompt", "quote", "note", "doc",
    )

    private val borderRegex = Regex("""^\s*\+[-=+]+\+\s*$""")
    private val pipeRowRegex = Regex("""^\s*\|.*\|\s*$""")
    private val gapRegex = Regex("""(?<=\S) {3,}(?=\S)""")
    private val entityAmpRegex = Regex("""&(?=[#A-Za-z][A-Za-z0-9]*;)""")

    /**
     * Returns `true` when [text] with fenced [language] reads like ordinary prose/text that should
     * soft-wrap, or `false` when it is code, box-drawing art, bordered tables, or column-aligned.
     */
    fun shouldDefaultWrap(language: String?, text: String): Boolean {
        val firstToken = language?.trim()?.split(Regex("""\s+"""))?.firstOrNull()?.takeIf { it.isNotEmpty() }
        if (firstToken != null && firstToken.lowercase() !in textLanguages) return false

        // Entire Unicode Box Drawing block (U+2500..U+257F) indicates diagrams or directory trees.
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp in 0x2500..0x257F) return false
            i += Character.charCount(cp)
        }

        var borders = 0
        var pipeRows = 0
        val counts = HashMap<Int, Int>()

        for (line in splitLines(text)) {
            if (line.isEmpty()) continue
            if (borderRegex.matches(line)) {
                borders++
                if (borders == 2) return false
            }
            if (pipeRowRegex.matches(line)) {
                pipeRows++
                if (pipeRows == 2) return false
            }
            if (!line.contains("   ")) continue
            val columns = expandEastAsianWideBmp(line)
            // Count distinct lines having an internal gap ending within +/-2 display columns.
            val centers = HashSet<Int>()
            for (match in gapRegex.findAll(columns)) {
                val endCol = match.range.last + 1
                for (center in (endCol - 2)..(endCol + 2)) {
                    if (centers.add(center)) {
                        val next = (counts[center] ?: 0) + 1
                        counts[center] = next
                        if (next == 3) return false
                    }
                }
            }
        }
        return true
    }

    /** Serializes a parsed [MarkdownTable] back to copyable GFM Markdown. */
    fun markdownTable(table: MarkdownTable): String {
        if (table.header.isEmpty()) return ""
        fun formatRow(cells: List<String>): String = "| ${cells.joinToString(" | ")} |"

        val separators = table.header.indices.map { index ->
            when (table.alignments.getOrNull(index) ?: MarkdownTable.Alignment.LEADING) {
                MarkdownTable.Alignment.LEADING -> "---"
                MarkdownTable.Alignment.CENTER -> ":---:"
                MarkdownTable.Alignment.TRAILING -> "---:"
            }
        }
        val body = table.rows.map { cells ->
            formatRow(table.header.indices.map { idx ->
                cells.getOrNull(idx)?.let(::markdownCell) ?: ""
            })
        }
        return (listOf(formatRow(table.header.map(::markdownCell)), formatRow(separators)) + body)
            .joinToString("\n")
    }

    private fun markdownCell(cell: InlineText): String {
        val sb = StringBuilder()
        for (run in cell.runs) {
            var text = run.text
            if (run.style.code) {
                var longest = 0
                var current = 0
                for (ch in text) {
                    if (ch == '`') {
                        current++
                        if (current > longest) longest = current
                    } else {
                        current = 0
                    }
                }
                val fence = "`".repeat(longest + 1)
                val spacesAtBothEnds = text.startsWith(" ") && text.endsWith(" ") && text.any { it != ' ' }
                val pad = if (text.startsWith("`") || text.endsWith("`") || spacesAtBothEnds) " " else ""
                text = "$fence$pad$text$pad$fence"
            } else {
                text = entityAmpRegex.replace(text, "&amp;")
                for (literal in listOf("\\", "*", "_", "`", "[", "]", "<", "~")) {
                    text = text.replace(literal, "\\$literal")
                }
            }
            text = text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "<br>")
            if (run.style.bold) text = "**$text**"
            if (run.style.italic) text = "*$text*"
            if (run.style.strikethrough) text = "~~$text~~"
            run.style.link?.let { url -> text = "[$text](<$url>)" }
            sb.append(text.replace("|", "\\|"))
        }
        return sb.toString()
    }

    private fun splitLines(text: String): List<String> {
        val lines = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '\n' -> {
                    lines.add(text.substring(start, i))
                    i++
                    start = i
                }
                '\r' -> {
                    lines.add(text.substring(start, i))
                    i += if (i + 1 < text.length && text[i + 1] == '\n') 2 else 1
                    start = i
                }
                else -> i++
            }
        }
        if (start < text.length) lines.add(text.substring(start))
        return lines
    }

    /**
     * Doubles BMP East Asian Wide (`ea=W`) and Fullwidth (`ea=F`) characters so UTF-16 positions
     * approximate terminal display columns. Supplementary code points already occupy 2 UTF-16 units.
     */
    private fun expandEastAsianWideBmp(line: String): String {
        val sb = StringBuilder(line.length)
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (Character.isHighSurrogate(c) && i + 1 < line.length && Character.isLowSurrogate(line[i + 1])) {
                sb.append(c)
                sb.append(line[i + 1])
                i += 2
            } else {
                sb.append(c)
                if (isEastAsianWideOrFullwidthBmp(c.code)) sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun isEastAsianWideOrFullwidthBmp(cp: Int): Boolean = when (cp) {
        in 0x1100..0x115F, // Hangul Jamo
        0x231A, 0x231B,
        0x2329, 0x232A,
        in 0x23E9..0x23EC,
        0x23F0, 0x23F3,
        0x25FD, 0x25FE,
        0x2614, 0x2615,
        in 0x2648..0x2653,
        0x267F, 0x2693, 0x26A1, 0x26AA, 0x26AB, 0x26BD, 0x26BE,
        0x26C4, 0x26C5, 0x26CE, 0x26D4, 0x26EA, 0x26F2, 0x26F3, 0x26F5, 0x26FA, 0x26FD,
        0x2705, 0x270A, 0x270B, 0x2728, 0x274C, 0x274E, in 0x2753..0x2755, 0x2757,
        in 0x2795..0x2797, 0x27B0, 0x27BF, 0x2B1B, 0x2B1C, 0x2B50, 0x2B55,
        in 0x2E80..0x303E, // CJK Radicals, Ideographic Description, CJK Symbols and Punctuation
        in 0x3040..0x3247, // Hiragana, Katakana, Bopomofo, Hangul Compat Jamo, Kanbun, Enclosed CJK
        in 0x3250..0x4DBF, // CJK Compat, Extension A
        in 0x4E00..0xA4CF, // CJK Unified Ideographs, Yi
        in 0xA960..0xA97C, // Hangul Jamo Extended-A
        in 0xAC00..0xD7A3, // Hangul Syllables
        in 0xF900..0xFAFF, // CJK Compatibility Ideographs
        in 0xFE10..0xFE19, // Vertical Forms
        in 0xFE30..0xFE6B, // CJK Compatibility Forms & Small Form Variants
        in 0xFF01..0xFF60, // Fullwidth ASCII & Punctuation
        in 0xFFE0..0xFFE6, // Fullwidth Symbol Variants
        -> true
        else -> false
    }
}
