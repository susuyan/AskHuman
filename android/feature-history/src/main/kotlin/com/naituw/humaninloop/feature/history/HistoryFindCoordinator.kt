package com.naituw.humaninloop.feature.history

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.markdown.FindMatcher

/**
 * Snapshot of unified in-page Find state across both native text blocks and `WebMarkdownView`
 * inside [HistoryDetailScreen].
 */
@Immutable
data class HistoryFindState(
    val isOpen: Boolean = false,
    val query: String = "",
    val caseSensitive: Boolean = false,
    /** Number of matches reported by the primary WebMarkdownView. */
    val webMatchCount: Int = 0,
    /** Number of matches across all native text regions on the page. */
    val nativeMatchCount: Int = 0,
    /** Zero-based index across `[0 until totalMatches)` (`[0..web)` in WebView, `[web..total)` in native). */
    val activeGlobalIndex: Int? = null,
) {
    val totalMatches: Int get() = webMatchCount + nativeMatchCount

    /** One-based display position for [com.naituw.humaninloop.design.FindBar], or `null` when none selected. */
    val displayPosition: Int?
        get() = activeGlobalIndex?.takeIf { it in 0 until totalMatches }?.plus(1)

    /** Zero-based index into WebView matches when the active match lies inside WebMarkdownView. */
    val activeWebIndex: Int?
        get() = activeGlobalIndex?.takeIf { it in 0 until webMatchCount }

    /** Zero-based index into native matches when the active match lies outside WebMarkdownView. */
    val activeNativeIndex: Int?
        get() = activeGlobalIndex
            ?.takeIf { it in webMatchCount until totalMatches }
            ?.minus(webMatchCount)

    fun withQuery(newQuery: String, newCaseSensitive: Boolean = caseSensitive): HistoryFindState {
        val next = copy(
            query = newQuery,
            caseSensitive = newCaseSensitive,
            activeGlobalIndex = null,
        )
        return next.normalized()
    }

    fun withCounts(webCount: Int, nativeCount: Int): HistoryFindState {
        val next = copy(
            webMatchCount = webCount.coerceAtLeast(0),
            nativeMatchCount = nativeCount.coerceAtLeast(0),
        )
        return next.normalized()
    }

    fun next(): HistoryFindState {
        val total = totalMatches
        if (total <= 0 || query.isEmpty()) return copy(activeGlobalIndex = null)
        val target = when (val cur = activeGlobalIndex) {
            null -> 0
            else -> (cur + 1) % total
        }
        return copy(activeGlobalIndex = target)
    }

    fun previous(): HistoryFindState {
        val total = totalMatches
        if (total <= 0 || query.isEmpty()) return copy(activeGlobalIndex = null)
        val target = when (val cur = activeGlobalIndex) {
            null -> total - 1
            else -> (cur - 1 + total) % total
        }
        return copy(activeGlobalIndex = target)
    }

    private fun normalized(): HistoryFindState {
        if (query.isEmpty() || totalMatches <= 0) {
            return copy(activeGlobalIndex = null)
        }
        val idx = activeGlobalIndex
        val valid = when {
            idx == null -> 0
            idx < 0 -> 0
            idx >= totalMatches -> totalMatches - 1
            else -> idx
        }
        return copy(activeGlobalIndex = valid)
    }
}

/**
 * Counts total matches across a list of plain text regions using [FindMatcher].
 */
fun countHistoryNativeMatches(
    texts: List<String>,
    query: String,
    caseSensitive: Boolean,
): Int {
    if (query.isEmpty()) return 0
    var sum = 0
    for (t in texts) {
        if (t.isNotEmpty()) {
            sum += FindMatcher.utf16Ranges(
                query = query,
                text = t,
                caseSensitive = caseSensitive,
                collapsesWhitespace = true,
            ).size
        }
    }
    return sum
}

/**
 * Sequential native match index cursor passed through [HistoryDetailScreen] text blocks so the
 * active match highlight aligns cleanly with [HistoryFindState.activeNativeIndex].
 */
internal class NativeFindOffsetTracker {
    var cursor: Int = 0

    fun allocate(text: String, query: String, caseSensitive: Boolean): Pair<Int, List<IntRange>> {
        if (query.isEmpty() || text.isEmpty()) return cursor to emptyList()
        val ranges = FindMatcher.utf16Ranges(
            query = query,
            text = text,
            caseSensitive = caseSensitive,
            collapsesWhitespace = true,
        )
        val startOffset = cursor
        cursor += ranges.size
        return startOffset to ranges
    }
}

/**
 * Native Compose text composable participating in unified in-page Find highlights
 * (yellow 50% for all matches, orange 85% for the active match).
 */
@Composable
internal fun FindableText(
    text: String,
    findState: HistoryFindState,
    matchStartOffset: Int = 0,
    modifier: Modifier = Modifier,
    color: Color = AskHumanTheme.colors.foreground,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    selectable: Boolean = false,
) {
    val colors = AskHumanTheme.colors
    val effectiveStyle = if (fontWeight != null) style.copy(fontWeight = fontWeight) else style
    val annotated = remember(text, findState.query, findState.caseSensitive, findState.activeNativeIndex, matchStartOffset, colors) {
        buildAnnotatedString {
            append(text)
            if (findState.query.isNotEmpty() && text.isNotEmpty()) {
                val ranges = FindMatcher.utf16Ranges(
                    query = findState.query,
                    text = text,
                    caseSensitive = findState.caseSensitive,
                    collapsesWhitespace = true,
                )
                ranges.forEachIndexed { localIdx, range ->
                    val globalNativeIdx = matchStartOffset + localIdx
                    val bg = if (findState.activeNativeIndex == globalNativeIdx) {
                        colors.findActive
                    } else {
                        colors.findMatch
                    }
                    val safeStart = range.first.coerceIn(0, length)
                    val safeEnd = (range.last + 1).coerceIn(safeStart, length)
                    if (safeEnd > safeStart) {
                        addStyle(SpanStyle(background = bg, color = Color.Black), safeStart, safeEnd)
                    }
                }
            }
        }
    }

    if (selectable) {
        SelectionContainer {
            Text(
                text = annotated,
                color = color,
                style = effectiveStyle,
                maxLines = maxLines,
                overflow = overflow,
                modifier = modifier,
            )
        }
    } else {
        Text(
            text = annotated,
            color = color,
            style = effectiveStyle,
            maxLines = maxLines,
            overflow = overflow,
            modifier = modifier,
        )
    }
}
