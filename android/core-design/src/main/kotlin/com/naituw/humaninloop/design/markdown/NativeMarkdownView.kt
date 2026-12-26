package com.naituw.humaninloop.design.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naituw.humaninloop.design.AskHumanColors
import com.naituw.humaninloop.design.AskHumanTextStyles
import com.naituw.humaninloop.design.AskHumanTheme
import com.naituw.humaninloop.design.R
import com.naituw.humaninloop.markdown.FindMatcher
import com.naituw.humaninloop.markdown.InlineText
import com.naituw.humaninloop.markdown.LinkAction
import com.naituw.humaninloop.markdown.LinkPolicy
import com.naituw.humaninloop.markdown.MarkdownBlock
import com.naituw.humaninloop.markdown.MarkdownParser
import com.naituw.humaninloop.markdown.MarkdownTable
import kotlinx.coroutines.delay

/** Search state passed into [NativeMarkdownView] for in-page Find highlight synchronization. */
@Immutable
data class NativeMarkdownFindState(
    val query: String = "",
    val caseSensitive: Boolean = false,
    /** Zero-based index of the active match across all blocks, or null when no active focus. */
    val activeMatchIndex: Int? = null,
)

/**
 * Counts total Find matches across a parsed [MarkdownBlock] tree using the exact rules applied by
 * [NativeMarkdownView] (whitespace-collapsed in prose, exact spacing in code blocks).
 */
fun countNativeMarkdownMatches(
    blocks: List<MarkdownBlock>,
    query: String,
    caseSensitive: Boolean = false,
): Int {
    if (query.isEmpty()) return 0
    var count = 0
    fun visit(list: List<MarkdownBlock>) {
        for (block in list) {
            when (block) {
                is MarkdownBlock.Heading -> {
                    count += FindMatcher.utf16Ranges(query, block.text.text, caseSensitive, true).size
                }
                is MarkdownBlock.Paragraph -> {
                    count += FindMatcher.utf16Ranges(query, block.text.text, caseSensitive, true).size
                }
                is MarkdownBlock.ListBlock -> {
                    for (item in block.items) visit(item.blocks)
                }
                is MarkdownBlock.Quote -> visit(block.blocks)
                is MarkdownBlock.Code -> {
                    count += FindMatcher.utf16Ranges(query, block.text, caseSensitive, false).size
                }
                is MarkdownBlock.Table -> {
                    for (cell in block.table.header) {
                        count += FindMatcher.utf16Ranges(query, cell.text, caseSensitive, true).size
                    }
                    for (row in block.table.rows) {
                        for (cell in row) {
                            count += FindMatcher.utf16Ranges(query, cell.text, caseSensitive, true).size
                        }
                    }
                }
                is MarkdownBlock.Image -> {
                    if (block.alt.isNotEmpty()) {
                        count += FindMatcher.utf16Ranges(query, block.alt, caseSensitive, true).size
                    }
                }
                is MarkdownBlock.FootnoteDefinition -> visit(block.blocks)
                MarkdownBlock.Rule -> Unit
            }
        }
    }
    visit(blocks)
    return count
}

/**
 * Builds a Compose [AnnotatedString] from [inlineText] with bold, italic, code, strikethrough,
 * superscript footnote numbers, clickable links routed through [LinkPolicy], clickable
 * `askhuman://todo/<id>` inline badges, and optional [FindMatcher] highlight spans.
 */
fun buildInlineAnnotatedString(
    inlineText: InlineText,
    colors: AskHumanColors,
    findState: NativeMarkdownFindState = NativeMarkdownFindState(),
    matchStartOffset: Int = 0,
    onTodoClick: ((String) -> Unit)? = null,
    onLinkClick: ((String) -> Unit)? = null,
): AnnotatedString = buildAnnotatedString {
    for (run in inlineText.runs) {
        if (run.text.isEmpty()) continue
        val start = length
        append(run.text)
        val end = length
        val s = run.style

        val todoId = s.todoRefId ?: s.link?.let { href ->
            (LinkPolicy.action(href) as? LinkAction.Todo)?.id
        }

        val spanStyle = SpanStyle(
            fontWeight = when {
                s.bold -> FontWeight.Bold
                todoId != null -> FontWeight.Medium
                else -> null
            },
            fontStyle = if (s.italic) FontStyle.Italic else null,
            textDecoration = when {
                s.strikethrough && s.link != null && todoId == null ->
                    TextDecoration.combine(listOf(TextDecoration.LineThrough, TextDecoration.Underline))
                s.strikethrough -> TextDecoration.LineThrough
                s.link != null && todoId == null -> TextDecoration.Underline
                else -> null
            },
            fontFamily = if (s.code) FontFamily.Monospace else null,
            background = when {
                todoId != null -> colors.accent.copy(alpha = 0.13f)
                s.code -> colors.codeSurface
                else -> Color.Unspecified
            },
            color = when {
                todoId != null -> colors.accent
                s.footnoteNumber != null -> colors.accent
                s.link != null && LinkPolicy.action(s.link!!) != LinkAction.Ignore -> colors.link
                else -> Color.Unspecified
            },
            baselineShift = if (s.footnoteNumber != null) BaselineShift.Superscript else null,
            fontSize = if (s.footnoteNumber != null) 11.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
        )
        addStyle(spanStyle, start, end)

        if (todoId != null && onTodoClick != null) {
            addLink(
                LinkAnnotation.Clickable(
                    tag = "todo:$todoId",
                    styles = TextLinkStyles(style = SpanStyle(color = colors.accent)),
                ) {
                    onTodoClick(todoId)
                },
                start,
                end,
            )
        } else if (s.link != null && onLinkClick != null) {
            val href = s.link!!
            val action = LinkPolicy.action(href)
            if (action != LinkAction.Ignore) {
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "link:$href",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = colors.link,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    ) {
                        when (action) {
                            is LinkAction.Todo -> onTodoClick?.invoke(action.id)
                            LinkAction.Browser, LinkAction.System, LinkAction.App -> onLinkClick(href)
                            LinkAction.Ignore -> Unit
                        }
                    },
                    start,
                    end,
                )
            }
        }
    }

    if (findState.query.isNotEmpty()) {
        val plain = inlineText.text
        val matches = FindMatcher.utf16Ranges(
            query = findState.query,
            text = plain,
            caseSensitive = findState.caseSensitive,
            collapsesWhitespace = true,
        )
        matches.forEachIndexed { localIdx, range ->
            val globalIdx = matchStartOffset + localIdx
            val bg = if (findState.activeMatchIndex == globalIdx) colors.findActive else colors.findMatch
            val safeStart = range.first.coerceIn(0, length)
            val safeEnd = (range.last + 1).coerceIn(safeStart, length)
            if (safeEnd > safeStart) {
                addStyle(SpanStyle(background = bg, color = Color.Black), safeStart, safeEnd)
            }
        }
    }
}

/**
 * Native Jetpack Compose Markdown renderer powered by [MarkdownParser] (`:core-markdown`).
 *
 * Serves both as the graceful fallback when Android WebView times out or crashes, and as a
 * lightweight renderer for watch cards, todo threads, and history snippets.
 */
@Composable
fun NativeMarkdownView(
    markdown: String,
    modifier: Modifier = Modifier,
    findState: NativeMarkdownFindState = NativeMarkdownFindState(),
    baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    onTodoClick: ((String) -> Unit)? = null,
    onLinkClick: ((String) -> Unit)? = null,
    onImageClick: ((source: String, alt: String) -> Unit)? = null,
    imageContent: (@Composable (source: String, alt: String) -> Unit)? = null,
) {
    val blocks = remember(markdown) { MarkdownParser.parse(markdown) }
    NativeMarkdownBlocks(
        blocks = blocks,
        modifier = modifier,
        findState = findState,
        baseStyle = baseStyle,
        onTodoClick = onTodoClick,
        onLinkClick = onLinkClick,
        onImageClick = onImageClick,
        imageContent = imageContent,
    )
}

/** Renders a pre-parsed [MarkdownBlock] tree with synchronized Find match indexing. */
@Composable
fun NativeMarkdownBlocks(
    blocks: List<MarkdownBlock>,
    modifier: Modifier = Modifier,
    findState: NativeMarkdownFindState = NativeMarkdownFindState(),
    baseStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    onTodoClick: ((String) -> Unit)? = null,
    onLinkClick: ((String) -> Unit)? = null,
    onImageClick: ((source: String, alt: String) -> Unit)? = null,
    imageContent: (@Composable (source: String, alt: String) -> Unit)? = null,
) {
    val matchCursor = MatchCursor()
    BlockListView(
        blocks = blocks,
        modifier = modifier,
        findState = findState,
        matchCursor = matchCursor,
        baseStyle = baseStyle,
        onTodoClick = onTodoClick,
        onLinkClick = onLinkClick,
        onImageClick = onImageClick,
        imageContent = imageContent,
    )
}

private class MatchCursor {
    var nextIndex: Int = 0
    fun advance(count: Int): Int {
        val start = nextIndex
        nextIndex += count
        return start
    }
}

@Composable
private fun BlockListView(
    blocks: List<MarkdownBlock>,
    modifier: Modifier = Modifier,
    findState: NativeMarkdownFindState,
    matchCursor: MatchCursor,
    baseStyle: TextStyle,
    onTodoClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?,
    onImageClick: ((String, String) -> Unit)?,
    imageContent: (@Composable (String, String) -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (block in blocks) {
            when (block) {
                is MarkdownBlock.Heading -> {
                    val count = if (findState.query.isNotEmpty()) {
                        FindMatcher.utf16Ranges(findState.query, block.text.text, findState.caseSensitive, true).size
                    } else 0
                    val offset = matchCursor.advance(count)
                    val headingStyle = headingStyleFor(block.level, baseStyle)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = buildInlineAnnotatedString(
                                inlineText = block.text,
                                colors = colors,
                                findState = findState,
                                matchStartOffset = offset,
                                onTodoClick = onTodoClick,
                                onLinkClick = onLinkClick,
                            ),
                            color = colors.heading,
                            style = headingStyle,
                        )
                        if (block.level <= 2) {
                            HorizontalDivider(thickness = 0.5.dp, color = colors.separator)
                        }
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    val count = if (findState.query.isNotEmpty()) {
                        FindMatcher.utf16Ranges(findState.query, block.text.text, findState.caseSensitive, true).size
                    } else 0
                    val offset = matchCursor.advance(count)
                    Text(
                        text = buildInlineAnnotatedString(
                            inlineText = block.text,
                            colors = colors,
                            findState = findState,
                            matchStartOffset = offset,
                            onTodoClick = onTodoClick,
                            onLinkClick = onLinkClick,
                        ),
                        color = colors.foreground,
                        style = baseStyle,
                    )
                }
                is MarkdownBlock.ListBlock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        block.items.forEachIndexed { idx, item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                when {
                                    item.checked != null -> {
                                        Icon(
                                            imageVector = if (item.checked == true) {
                                                Icons.Rounded.CheckBox
                                            } else {
                                                Icons.Rounded.CheckBoxOutlineBlank
                                            },
                                            contentDescription = null,
                                            tint = if (item.checked == true) colors.success else colors.marker,
                                            modifier = Modifier
                                                .padding(top = 2.dp)
                                                .size(18.dp),
                                        )
                                    }
                                    block.ordered -> {
                                        Text(
                                            text = "${block.start + idx}.",
                                            color = colors.marker,
                                            style = baseStyle,
                                            modifier = Modifier.widthIn(min = 20.dp),
                                        )
                                    }
                                    else -> {
                                        Text(
                                            text = "\u2022",
                                            color = colors.marker,
                                            style = baseStyle,
                                            modifier = Modifier.width(14.dp),
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                                BlockListView(
                                    blocks = item.blocks,
                                    modifier = Modifier.weight(1f),
                                    findState = findState,
                                    matchCursor = matchCursor,
                                    baseStyle = baseStyle,
                                    onTodoClick = onTodoClick,
                                    onLinkClick = onLinkClick,
                                    onImageClick = onImageClick,
                                    imageContent = imageContent,
                                )
                            }
                        }
                    }
                }
                is MarkdownBlock.Quote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(colors.marker.copy(alpha = 0.45f), RoundedCornerShape(2.dp)),
                        )
                        BlockListView(
                            blocks = block.blocks,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 2.dp),
                            findState = findState,
                            matchCursor = matchCursor,
                            baseStyle = baseStyle.copy(color = colors.secondaryForeground),
                            onTodoClick = onTodoClick,
                            onLinkClick = onLinkClick,
                            onImageClick = onImageClick,
                            imageContent = imageContent,
                        )
                    }
                }
                is MarkdownBlock.Code -> {
                    val matches = if (findState.query.isNotEmpty()) {
                        FindMatcher.utf16Ranges(findState.query, block.text, findState.caseSensitive, false)
                    } else emptyList()
                    val offset = matchCursor.advance(matches.size)
                    NativeCodeBlock(
                        language = block.language,
                        code = block.text,
                        matches = matches,
                        matchOffset = offset,
                        activeMatchIndex = findState.activeMatchIndex,
                    )
                }
                is MarkdownBlock.Table -> {
                    NativeTableBlock(
                        table = block.table,
                        findState = findState,
                        matchCursor = matchCursor,
                        onTodoClick = onTodoClick,
                        onLinkClick = onLinkClick,
                    )
                }
                is MarkdownBlock.Image -> {
                    val count = if (findState.query.isNotEmpty() && block.alt.isNotEmpty()) {
                        FindMatcher.utf16Ranges(findState.query, block.alt, findState.caseSensitive, true).size
                    } else 0
                    val offset = matchCursor.advance(count)
                    if (imageContent != null) {
                        imageContent(block.source, block.alt)
                    } else {
                        NativeImagePlaceholder(
                            source = block.source,
                            alt = block.alt,
                            findState = findState,
                            matchOffset = offset,
                            onClick = onImageClick?.let { cb -> { cb(block.source, block.alt) } },
                        )
                    }
                }
                is MarkdownBlock.FootnoteDefinition -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        HorizontalDivider(thickness = 0.5.dp, color = colors.separator)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "${block.number}.",
                                color = colors.marker,
                                style = AskHumanTextStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            )
                            BlockListView(
                                blocks = block.blocks,
                                modifier = Modifier.weight(1f),
                                findState = findState,
                                matchCursor = matchCursor,
                                baseStyle = AskHumanTextStyles.footnote,
                                onTodoClick = onTodoClick,
                                onLinkClick = onLinkClick,
                                onImageClick = onImageClick,
                                imageContent = imageContent,
                            )
                        }
                    }
                }
                MarkdownBlock.Rule -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        thickness = 1.dp,
                        color = colors.separator,
                    )
                }
            }
        }
    }
}

@Composable
private fun NativeCodeBlock(
    language: String?,
    code: String,
    matches: List<IntRange>,
    matchOffset: Int,
    activeMatchIndex: Int?,
) {
    val colors = AskHumanTheme.colors
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500L)
            copied = false
        }
    }

    val shape = RoundedCornerShape(10.dp)
    val highlightedCode = remember(code, matches, matchOffset, activeMatchIndex, colors) {
        buildAnnotatedString {
            append(code)
            matches.forEachIndexed { localIdx, range ->
                val bg = if (activeMatchIndex == matchOffset + localIdx) colors.findActive else colors.findMatch
                val safeStart = range.first.coerceIn(0, length)
                val safeEnd = (range.last + 1).coerceIn(safeStart, length)
                if (safeEnd > safeStart) {
                    addStyle(SpanStyle(background = bg, color = Color.Black), safeStart, safeEnd)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.codeSurface, shape)
            .border(0.5.dp, colors.hairline, shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language?.takeIf { it.isNotBlank() } ?: "code",
                color = colors.marker,
                style = AskHumanTextStyles.caption2.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
                modifier = Modifier.size(32.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(if (copied) R.string.copied else R.string.copy),
                    tint = if (copied) colors.success else colors.secondaryForeground,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
        ) {
            Text(
                text = highlightedCode,
                color = colors.foreground,
                style = AskHumanTextStyles.code,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun NativeTableBlock(
    table: MarkdownTable,
    findState: NativeMarkdownFindState,
    matchCursor: MatchCursor,
    onTodoClick: ((String) -> Unit)?,
    onLinkClick: ((String) -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val columnCount = maxOf(
        table.header.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    ).coerceAtLeast(1)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val bodyStyle = AskHumanTextStyles.footnote
    val headerStyle = bodyStyle.copy(fontWeight = FontWeight.SemiBold)
    val widths = remember(table, measurer, density, bodyStyle, headerStyle) {
        with(density) {
            val minWidth = 84.dp.roundToPx()
            val maxWidth = 240.dp.roundToPx()
            val widthsPx = IntArray(columnCount) { minWidth }
            fun measureRow(row: List<InlineText>, style: TextStyle) {
                row.forEachIndexed { column, cell ->
                    if (widthsPx[column] < maxWidth) {
                        val text = buildInlineAnnotatedString(cell, colors)
                        val measured = measurer.measure(text, style, softWrap = false).size.width
                        widthsPx[column] = measured.coerceIn(widthsPx[column], maxWidth)
                    }
                }
            }
            measureRow(table.header, headerStyle)
            table.rows.forEach { measureRow(it, bodyStyle) }
            widthsPx.map { it.toDp() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(0.5.dp, colors.separator, shape)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column {
            if (table.header.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .background(colors.codeSurface)
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (col in 0 until columnCount) {
                        val cell = table.header.getOrNull(col) ?: InlineText.EMPTY
                        val count = if (findState.query.isNotEmpty()) {
                            FindMatcher.utf16Ranges(findState.query, cell.text, findState.caseSensitive, true).size
                        } else 0
                        val offset = matchCursor.advance(count)
                        Text(
                            text = buildInlineAnnotatedString(
                                inlineText = cell,
                                colors = colors,
                                findState = findState,
                                matchStartOffset = offset,
                                onTodoClick = onTodoClick,
                                onLinkClick = onLinkClick,
                            ),
                            color = colors.heading,
                            style = headerStyle,
                            textAlign = tableAlignOf(table.alignments.getOrNull(col)),
                            modifier = Modifier.width(widths[col]),
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = colors.separator)
            }

            table.rows.forEachIndexed { rowIdx, row ->
                Row(
                    modifier = Modifier.padding(vertical = 7.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (col in 0 until columnCount) {
                        val cell = row.getOrNull(col) ?: InlineText.EMPTY
                        val count = if (findState.query.isNotEmpty()) {
                            FindMatcher.utf16Ranges(findState.query, cell.text, findState.caseSensitive, true).size
                        } else 0
                        val offset = matchCursor.advance(count)
                        Text(
                            text = buildInlineAnnotatedString(
                                inlineText = cell,
                                colors = colors,
                                findState = findState,
                                matchStartOffset = offset,
                                onTodoClick = onTodoClick,
                                onLinkClick = onLinkClick,
                            ),
                            color = colors.foreground,
                            style = bodyStyle,
                            textAlign = tableAlignOf(table.alignments.getOrNull(col)),
                            modifier = Modifier.width(widths[col]),
                        )
                    }
                }
                if (rowIdx < table.rows.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = colors.hairline)
                }
            }
        }
    }
}

@Composable
private fun NativeImagePlaceholder(
    source: String,
    alt: String,
    findState: NativeMarkdownFindState,
    matchOffset: Int,
    onClick: (() -> Unit)?,
) {
    val colors = AskHumanTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.secondaryBackground, shape)
            .border(0.5.dp, colors.hairline, shape)
            .then(clickMod)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Image,
            contentDescription = null,
            tint = colors.secondaryForeground,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = if (alt.isNotEmpty()) {
                buildInlineAnnotatedString(
                    inlineText = InlineText.plain(alt),
                    colors = colors,
                    findState = findState,
                    matchStartOffset = matchOffset,
                )
            } else {
                AnnotatedString(source)
            },
            color = colors.secondaryForeground,
            style = AskHumanTextStyles.footnote,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun headingStyleFor(level: Int, base: TextStyle): TextStyle = when (level) {
    1 -> base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
    2 -> base.copy(fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
    3 -> base.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
    4 -> base.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    5 -> base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    else -> base.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
}

private fun tableAlignOf(alignment: MarkdownTable.Alignment?): TextAlign = when (alignment) {
    MarkdownTable.Alignment.CENTER -> TextAlign.Center
    MarkdownTable.Alignment.TRAILING -> TextAlign.End
    MarkdownTable.Alignment.LEADING, null -> TextAlign.Start
}
