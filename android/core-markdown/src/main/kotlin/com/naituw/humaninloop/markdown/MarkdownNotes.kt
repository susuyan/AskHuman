package com.naituw.humaninloop.markdown

/** A footnote definition parsed from `[^label]: content` in document order. */
data class FootnoteEntry(
    val label: String,
    val number: Int,
    val content: String,
    val blocks: List<MarkdownBlock>,
)

/** A footnote inline reference `[^label]` matched to a [FootnoteEntry]. */
data class FootnoteRef(
    val label: String,
    val number: Int,
    val href: String,
)

/** A read-only task-list item parsed from `- [x] ...` or `- [ ] ...`. */
data class TaskListItem(
    val checked: Boolean,
    val text: String,
    val depth: Int,
)

/** A passage annotation anchor against rendered document text. */
data class NoteAnchor(
    val id: Int,
    val start: Int,
    val end: Int,
    val quote: String,
)

/** Relocation outcome for a [NoteAnchor] after re-rendering text. */
data class RelocatedNote(
    val id: Int,
    val start: Int,
    val end: Int,
    val located: Boolean,
)

/**
 * Footnotes, read-only task lists, and passage-annotation anchor utilities.
 *
 * Mirrors `src/lib/markdownNotes.ts` (`ios/Fixtures/wire-v1/markdown-notes.json`) and passage
 * relocation helpers from `ios/AskHuman/Resources/WebMarkdown/notes.js`.
 */
object MarkdownNotes {
    /** Maximum message-body annotations enforced across desktop, iOS, and Android. */
    const val MAX_ANNOTATIONS: Int = 20

    /** Maximum annotations on a single attachment target. */
    const val MAX_ANNOTATIONS_PER_TARGET: Int = 50

    /** Maximum total annotations across a request and all of its attachments. */
    const val MAX_TOTAL_ANNOTATIONS: Int = 300

    /** Maximum length of a note body or captured quote. */
    const val MAX_NOTE_CHARS: Int = 2000
    const val MAX_QUOTE_CHARS: Int = 2000

    private val whitespaceCollapse = Regex("""\s+""")

    /** Extracts footnote definitions in document order (including unreferenced ones). */
    fun extractFootnotes(markdown: String): List<FootnoteEntry> {
        val parsed = MarkdownParser.parse(markdown)
        val entries = ArrayList<FootnoteEntry>()
        for (block in parsed) {
            if (block is MarkdownBlock.FootnoteDefinition) {
                entries.add(
                    FootnoteEntry(
                        label = block.label,
                        number = block.number,
                        content = block.blocks.joinToString("\n") { it.plainText },
                        blocks = block.blocks,
                    ),
                )
            }
        }
        return entries
    }

    /** Extracts all read-only task list items (`- [x]` / `- [ ]`) in reading order with nesting depth. */
    fun extractTaskItems(markdown: String): List<TaskListItem> {
        val parsed = MarkdownParser.parse(markdown)
        val result = ArrayList<TaskListItem>()
        fun walk(blocks: List<MarkdownBlock>, depth: Int) {
            for (block in blocks) {
                when (block) {
                    is MarkdownBlock.ListBlock -> {
                        for (item in block.items) {
                            val checked = item.checked
                            if (checked != null) {
                                val labelText = item.blocks
                                    .filterNot { it is MarkdownBlock.ListBlock }
                                    .joinToString(" ") { it.plainText }
                                result.add(TaskListItem(checked = checked, text = labelText, depth = depth))
                            }
                            walk(item.blocks, depth + 1)
                        }
                    }
                    is MarkdownBlock.Quote -> walk(block.blocks, depth)
                    is MarkdownBlock.FootnoteDefinition -> walk(block.blocks, depth)
                    else -> Unit
                }
            }
        }
        walk(parsed, 0)
        return result
    }

    /** Normalizes a passage quote by trimming and collapsing internal whitespace runs. */
    fun normalizeQuote(quote: String): String =
        whitespaceCollapse.replace(quote.trim(), " ")

    /**
     * Relocates [notes] inside rendered plain [documentText]:
     * 1. Exact range match if `[note.start, note.end)` still holds [note.quote].
     * 2. Nearest exact substring match of [note.quote] to `note.start`.
     * 3. Case-sensitive whitespace-collapsed match via [FindMatcher] when formatting shifted spaces.
     */
    fun relocateNotes(documentText: String, notes: List<NoteAnchor>): List<RelocatedNote> =
        notes.map { note -> relocateOne(documentText, note) }

    /**
     * Returns the id of the first existing note in [placed] whose `[start, end)` range overlaps
     * `[candidateStart, candidateEnd)`, or `null` if disjoint.
     */
    fun overlappingNoteId(placed: List<RelocatedNote>, candidateStart: Int, candidateEnd: Int): Int? {
        if (candidateEnd <= candidateStart) return null
        return placed.firstOrNull { item ->
            item.located && item.start < candidateEnd && candidateStart < item.end
        }?.id
    }

    private fun relocateOne(documentText: String, note: NoteAnchor): RelocatedNote {
        val quote = note.quote
        if (quote.isEmpty()) {
            val valid = note.start in 0..documentText.length &&
                note.end in note.start..documentText.length &&
                note.end > note.start
            return RelocatedNote(note.id, note.start, note.end, located = valid)
        }
        // 1. Check original offset first.
        if (note.start >= 0 && note.end <= documentText.length && note.end > note.start) {
            val slice = documentText.substring(note.start, note.end)
            if (slice == quote || normalizeQuote(slice) == normalizeQuote(quote)) {
                return RelocatedNote(note.id, note.start, note.end, located = true)
            }
        }
        // 2. Search for exact substring occurrences and pick closest to original start.
        val exactHits = ArrayList<Int>()
        var from = 0
        while (true) {
            val hit = documentText.indexOf(quote, from)
            if (hit < 0) break
            exactHits.add(hit)
            from = hit + 1
        }
        if (exactHits.isNotEmpty()) {
            val best = exactHits.minBy { kotlin.math.abs(it - note.start) }
            return RelocatedNote(note.id, best, best + quote.length, located = true)
        }
        // 3. Fallback to whitespace-collapsed match.
        val normalized = normalizeQuote(quote)
        if (normalized.isNotEmpty()) {
            val matches = FindMatcher.utf16Ranges(
                query = normalized,
                text = documentText,
                caseSensitive = true,
                collapsesWhitespace = true,
            )
            if (matches.isNotEmpty()) {
                val best = matches.minBy { kotlin.math.abs(it.first - note.start) }
                return RelocatedNote(note.id, best.first, best.last + 1, located = true)
            }
        }
        return RelocatedNote(note.id, note.start, note.end, located = false)
    }

    /** Encodes a footnote label for use in a URL fragment (`#<encoded>`), matching JS `encodeURIComponent`. */
    internal fun encodeFragmentComponent(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val sb = StringBuilder(bytes.size)
        for (b in bytes) {
            val ch = b.toInt() and 0xFF
            val unreserved = (ch in 'A'.code..'Z'.code) ||
                (ch in 'a'.code..'z'.code) ||
                (ch in '0'.code..'9'.code) ||
                ch == '-'.code || ch == '_'.code || ch == '.'.code ||
                ch == '!'.code || ch == '~'.code || ch == '*'.code ||
                ch == '\''.code || ch == '('.code || ch == ')'.code
            if (unreserved) {
                sb.append(ch.toChar())
            } else {
                sb.append('%')
                sb.append("0123456789ABCDEF"[ch ushr 4])
                sb.append("0123456789ABCDEF"[ch and 0x0F])
            }
        }
        return sb.toString()
    }
}
