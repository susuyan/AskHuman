@file:OptIn(ExperimentalSerializationApi::class)

package com.naituw.humaninloop.protocol

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import java.util.Locale

/**
 * A validated session mark (glyph, color id, optional label).
 */
@Serializable
data class MarkView(
    val glyph: String,
    val color: String,
    val label: String = "",
)

/**
 * One row of a Mac's session marks table (`marks.state`).
 */
@Serializable
data class MarkEntry(
    val key: String,
    val glyph: String,
    val color: String,
    val label: String = "",
    @EncodeDefault(EncodeDefault.Mode.ALWAYS) val updatedAtMs: Long,
) {
    val mark: MarkView get() = MarkView(glyph = glyph, color = color, label = label)
}

/**
 * Cross-platform validation rules for session mark glyphs and labels (`docs/specs/session-marks.md`).
 * Mirrors `AHCore/SessionMarkRules.swift` and `src/lib/sessionMarks.ts`, pinned by `src/lib/sessionMarkCases.json`.
 */
object SessionMarkRules {
    const val ICON_PREFIX = "i:"
    const val DEFAULT_GLYPH = ICON_PREFIX + "circle"
    const val MAX_LABEL_CHARS = SessionMarkVocab.maxLabelChars

    private val iconSet: Set<String> = SessionMarkVocab.icons.toSet()

    fun isIcon(glyph: String): Boolean = glyph.startsWith(ICON_PREFIX)

    fun iconName(glyph: String): String = glyph.removePrefix(ICON_PREFIX)

    fun iconGlyph(name: String): String = ICON_PREFIX + name

    fun isColor(id: String): Boolean = SessionMarkVocab.colorHex.containsKey(id)

    private fun inRanges(ranges: List<IntRange>, codePoint: Int): Boolean =
        ranges.any { codePoint in it }

    /**
     * Normalizes a mark glyph, returning `null` if invalid.
     * Accepts either a known `i:<name>` built-in icon or a single Unicode scalar that is neither
     * blocked nor a color emoji (uppercased when uppercasing preserves a single Unicode scalar).
     */
    fun normalizeGlyph(raw: String): String? {
        if (raw.startsWith(ICON_PREFIX)) {
            return if (iconName(raw) in iconSet) raw else null
        }
        val codePoints = raw.codePoints().toArray()
        if (codePoints.size != 1) return null
        val only = codePoints[0]
        if (inRanges(SessionMarkVocab.blockedRanges, only) || inRanges(SessionMarkVocab.emojiRanges, only)) {
            return null
        }
        val single = String(intArrayOf(only), 0, 1)
        val upper = single.uppercase(Locale.ROOT)
        // Preserve characters whose uppercase expands to multiple scalars (e.g. `ß` -> `SS`).
        return if (upper.codePointCount(0, upper.length) == 1) upper else single
    }

    /**
     * Normalizes a mark label by folding whitespace separators into single spaces and enforcing
     * blocked/emoji exclusions and [MAX_LABEL_CHARS] Unicode scalar length.
     */
    fun normalizeLabel(raw: String): String? {
        val words = mutableListOf<String>()
        val word = StringBuilder()
        val iter = raw.codePoints().iterator()
        while (iter.hasNext()) {
            val cp = iter.nextInt()
            if (inRanges(SessionMarkVocab.separatorRanges, cp)) {
                if (word.isNotEmpty()) {
                    words.add(word.toString())
                    word.setLength(0)
                }
            } else if (inRanges(SessionMarkVocab.blockedRanges, cp) || inRanges(SessionMarkVocab.emojiRanges, cp)) {
                return null
            } else {
                word.appendCodePoint(cp)
            }
        }
        if (word.isNotEmpty()) words.add(word.toString())
        val label = words.joinToString(" ")
        return if (label.codePointCount(0, label.length) <= MAX_LABEL_CHARS) label else null
    }

    /**
     * Resolves the effective glyph for a mark draft: typed glyph, else first valid scalar of label,
     * else [DEFAULT_GLYPH].
     */
    fun draftGlyph(glyphInput: String, labelInput: String): String {
        val trimmedGlyph = glyphInput.trim()
        normalizeGlyph(trimmedGlyph)?.let { return it }
        val trimmedLabel = labelInput.trim()
        if (trimmedLabel.isNotEmpty()) {
            val firstCp = trimmedLabel.codePointAt(0)
            val firstStr = String(intArrayOf(firstCp), 0, 1)
            normalizeGlyph(firstStr)?.let { return it }
        }
        return DEFAULT_GLYPH
    }
}

/**
 * Editable draft state for a session mark editor.
 */
data class MarkDraft(
    val glyph: String = "",
    val color: String,
    val colorTouched: Boolean = false,
    val label: String = "",
) {
    val mark: MarkView?
        get() {
            val trimmedLabel = label.trim()
            if (glyph.isEmpty() && trimmedLabel.isEmpty() && !colorTouched) return null
            return MarkView(
                glyph = SessionMarkRules.draftGlyph(glyph, label),
                color = color,
                label = SessionMarkRules.normalizeLabel(label) ?: trimmedLabel,
            )
        }

    val labelIsValid: Boolean
        get() = SessionMarkRules.normalizeLabel(label) != null

    val glyphIsValid: Boolean
        get() {
            val typed = glyph.trim()
            return typed.isEmpty() || SessionMarkRules.normalizeGlyph(typed) != null
        }

    companion object {
        fun of(mark: MarkView?, suggestedColor: String): MarkDraft =
            if (mark != null) {
                MarkDraft(glyph = mark.glyph, color = mark.color, colorTouched = true, label = mark.label)
            } else {
                MarkDraft(color = suggestedColor)
            }
    }
}

/**
 * Per-Mac session mark lookup and recommendation table.
 */
data class MarkBook(
    val tables: Map<String, Map<String, MarkEntry>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = tables.values.all { it.isEmpty() }

    fun mark(macId: String, agentKey: String?): MarkView? {
        if (agentKey.isNullOrEmpty()) return null
        return tables[macId]?.get(agentKey)?.mark
    }

    fun entries(macId: String): List<MarkEntry> =
        tables[macId]?.values?.sortedBy { it.key } ?: emptyList()

    fun withMacEntries(macId: String, entries: List<MarkEntry>): MarkBook {
        val next = tables.toMutableMap()
        if (entries.isEmpty()) {
            next.remove(macId)
        } else {
            val map = LinkedHashMap<String, MarkEntry>(entries.size)
            for (entry in entries) {
                map[entry.key] = entry
            }
            next[macId] = map
        }
        return MarkBook(next)
    }

    fun withoutMac(macId: String): MarkBook {
        if (macId !in tables) return this
        val next = tables.toMutableMap()
        next.remove(macId)
        return MarkBook(next)
    }

    /**
     * Most frequently used marks on [macId] (tie-broken by most recently updated, then key order).
     */
    fun commonMarks(macId: String, skip: MarkView? = null, limit: Int = 6): List<MarkView> {
        data class Group(val mark: MarkView, var uses: Int, var latest: Long)
        val groups = mutableListOf<Group>()
        val sortedEntries = tables[macId]?.values?.sortedBy { it.key } ?: emptyList()
        for (entry in sortedEntries) {
            val mark = entry.mark
            if (skip != null && skip == mark) continue
            val existing = groups.firstOrNull { it.mark == mark }
            if (existing != null) {
                existing.uses += 1
                if (entry.updatedAtMs > existing.latest) existing.latest = entry.updatedAtMs
            } else {
                groups.add(Group(mark = mark, uses = 1, latest = entry.updatedAtMs))
            }
        }
        return groups.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<Group>> { it.value.uses }
                    .thenByDescending { it.value.latest }
                    .thenBy { it.index },
            )
            .take(limit)
            .map { it.value.mark }
    }

    /**
     * Returns the first unused vocabulary color on [macId], or the least-used color if all are taken.
     */
    fun nextFreeColor(macId: String): String {
        val uses = HashMap<String, Int>(SessionMarkVocab.colors.size)
        for (color in SessionMarkVocab.colors) uses[color] = 0
        tables[macId]?.values?.forEach { entry ->
            uses[entry.color] = (uses[entry.color] ?: 0) + 1
        }
        var best = SessionMarkVocab.colors[0]
        var bestCount = uses[best] ?: 0
        for (color in SessionMarkVocab.colors) {
            val count = uses[color] ?: 0
            if (count < bestCount) {
                best = color
                bestCount = count
            }
        }
        return best
    }
}
