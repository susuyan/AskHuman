package com.naituw.humaninloop.markdown

import java.text.Normalizer
import java.util.Locale

/**
 * Searches text with the same semantics as the desktop popup and iOS WebMarkdown find:
 * case-insensitive by default, collapsing line breaks and runs of spaces (including NBSP) in prose
 * while preserving exact spacing in code blocks.
 *
 * Mirrors `ios/Packages/AskHumanKit/Sources/AHMarkdown/FindMatcher.swift`.
 */
object FindMatcher {
    /** Hard cap on matches returned so a 1-character search in a huge file stays responsive. */
    const val LIMIT: Int = 50_000

    /**
     * Finds non-overlapping matches of [query] in [text], returning ranges of **grapheme-cluster**
     * offsets (`start until endExclusive`), matching Swift's `Character`-indexed `FindMatcher`.
     */
    fun ranges(
        query: String,
        text: String,
        caseSensitive: Boolean = false,
        collapsesWhitespace: Boolean = true,
    ): List<IntRange> = search(query, text, caseSensitive, collapsesWhitespace).map { it.clusterRange }

    /**
     * Finds non-overlapping matches of [query] in [text], returning ranges of **UTF-16 `String`**
     * indices (`start until endExclusive`) ready for Compose `AnnotatedString` span highlighting.
     */
    fun utf16Ranges(
        query: String,
        text: String,
        caseSensitive: Boolean = false,
        collapsesWhitespace: Boolean = true,
    ): List<IntRange> = search(query, text, caseSensitive, collapsesWhitespace).map { it.utf16Range }

    private data class MatchSpan(
        val clusterRange: IntRange,
        val utf16Range: IntRange,
    )

    private data class Cluster(
        val text: String,
        val utf16Start: Int,
        val utf16End: Int,
        val nfc: String,
    )

    private fun search(
        query: String,
        text: String,
        caseSensitive: Boolean,
        collapsesWhitespace: Boolean,
    ): List<MatchSpan> {
        val needle = fold(segment(normalized(query)), caseSensitive)
        if (needle.isEmpty() || text.isEmpty()) return emptyList()

        val source = segment(text)
        val hay = ArrayList<String>(source.size)
        val origin = IntArray(source.size)
        var hayLen = 0
        var inSpace = false

        for (offset in source.indices) {
            val cluster = source[offset]
            if (collapsesWhitespace && isSpaceCluster(cluster)) {
                if (inSpace) continue
                inSpace = true
                hay.add(" ")
            } else {
                inSpace = false
                hay.add(if (caseSensitive) cluster.nfc else lowered(cluster.nfc))
            }
            origin[hayLen] = offset
            hayLen++
        }

        if (hayLen < needle.size) return emptyList()
        val found = ArrayList<MatchSpan>()
        var index = 0
        val last = hayLen - needle.size
        val first = needle[0]
        while (index <= last && found.size < LIMIT) {
            if (hay[index] == first && matches(hay, index, needle)) {
                val end = index + needle.size - 1
                val startCluster = origin[index]
                val endStartCluster = origin[end]
                val endClusterExclusive = endStartCluster + runLength(
                    source = source,
                    from = endStartCluster,
                    collapsing = collapsesWhitespace && hay[end] == " ",
                )
                found.add(
                    MatchSpan(
                        clusterRange = startCluster until endClusterExclusive,
                        utf16Range = source[startCluster].utf16Start until source[endClusterExclusive - 1].utf16End,
                    ),
                )
                index += needle.size
            } else {
                index++
            }
        }
        return found
    }

    private fun matches(hay: List<String>, index: Int, needle: List<String>): Boolean {
        for (offset in 1 until needle.size) {
            if (hay[index + offset] != needle[offset]) return false
        }
        return true
    }

    private fun runLength(source: List<Cluster>, from: Int, collapsing: Boolean): Int {
        if (!collapsing) return 1
        var end = from
        while (end < source.size && isSpaceCluster(source[end])) end++
        return maxOf(1, end - from)
    }

    private fun isSpaceCodePoint(cp: Int): Boolean =
        cp == 0x00A0 || Character.isWhitespace(cp) || Character.isSpaceChar(cp)

    private fun isSpaceCluster(cluster: Cluster): Boolean {
        if (cluster.text == "\r\n") return true
        val cp = cluster.text.codePointAt(0)
        return Character.charCount(cp) == cluster.text.length && isSpaceCodePoint(cp)
    }

    private fun normalized(query: String): String {
        val sb = StringBuilder(query.length)
        var inSpace = false
        var i = 0
        while (i < query.length) {
            val cp = query.codePointAt(i)
            val step = Character.charCount(cp)
            if (isSpaceCodePoint(cp)) {
                if (!inSpace) sb.append(' ')
                inSpace = true
            } else {
                sb.appendCodePoint(cp)
                inSpace = false
            }
            i += step
        }
        return sb.toString()
    }

    private fun fold(clusters: List<Cluster>, caseSensitive: Boolean): List<String> =
        clusters.map { if (caseSensitive) it.nfc else lowered(it.nfc) }

    /**
     * Lowercases one grapheme cluster; a cluster whose lowercased form expands to multiple
     * clusters keeps its original shape so offsets stay aligned (e.g. `İ` -> `i\u0307`).
     */
    private fun lowered(nfcCluster: String): String {
        val lower = nfcCluster.lowercase(Locale.ROOT)
        // Guard against characters like U+0130 (`İ`) whose lowercase expands to multiple scalars
        // where Swift treats the result as 2 characters (i + combining dot above) or mismatching.
        if (nfcCluster == "\u0130") return nfcCluster
        val lowerClusters = segment(lower)
        return if (lowerClusters.size == 1) lowerClusters[0].nfc else nfcCluster
    }

    /**
     * Deterministic extended-grapheme-cluster segmentation covering `\r\n`, combining marks,
     * variation selectors, emoji skin-tone modifiers, ZWJ sequences, and regional-indicator pairs.
     */
    private fun segment(text: String): List<Cluster> {
        val result = ArrayList<Cluster>(text.length)
        val len = text.length
        var i = 0
        while (i < len) {
            val start = i
            val first = text.codePointAt(i)
            i += Character.charCount(first)

            // CRLF stays one cluster.
            if (first == '\r'.code && i < len && text[i] == '\n') {
                i++
            } else if (isRegionalIndicator(first)) {
                // Pair two regional indicators into one flag cluster.
                if (i < len && isRegionalIndicator(text.codePointAt(i))) {
                    i += Character.charCount(text.codePointAt(i))
                }
            }

            // Attach extending marks, variation selectors, Fitzpatrick skin tones, and ZWJ chains.
            while (i < len) {
                val next = text.codePointAt(i)
                when {
                    next == 0x200D -> {
                        i += Character.charCount(next)
                        if (i < len) {
                            val joined = text.codePointAt(i)
                            i += Character.charCount(joined)
                        }
                    }
                    isExtendOrModifier(next) -> {
                        i += Character.charCount(next)
                    }
                    else -> break
                }
            }

            val raw = text.substring(start, i)
            val nfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
            result.add(Cluster(text = raw, utf16Start = start, utf16End = i, nfc = nfc))
        }
        return result
    }

    private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

    private fun isExtendOrModifier(cp: Int): Boolean {
        if (cp in 0x1F3FB..0x1F3FF) return true // Emoji Fitzpatrick skin tone modifiers
        if (cp in 0xFE00..0xFE0F) return true // Variation selectors
        if (cp in 0xE0100..0xE01EF) return true // Variation selectors supplement
        if (cp in 0xE0020..0xE007F) return true // Tag characters (subdivision flags)
        if (cp == 0x20E3) return true // Combining enclosing keycap
        return when (Character.getType(cp)) {
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
            -> true
            else -> false
        }
    }
}
