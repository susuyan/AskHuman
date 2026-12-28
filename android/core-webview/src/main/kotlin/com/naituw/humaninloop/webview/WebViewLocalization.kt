package com.naituw.humaninloop.webview

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import com.naituw.humaninloop.design.R as DesignR
import java.util.Locale

/**
 * Returns localized [WebMarkdownStrings] backed by `:core-design` Android string resources
 * (`en` and `zh-rCN`), preserving `%lld` tokens required by `render.js` for `tableSize`.
 */
@Composable
fun localizedWebMarkdownStrings(): WebMarkdownStrings = WebMarkdownStrings(
    imageUnavailable = stringResource(DesignR.string.image_could_not_be_displayed),
    copy = stringResource(DesignR.string.copy),
    wrap = stringResource(DesignR.string.wrap),
    expand = stringResource(DesignR.string.expand),
    card = stringResource(DesignR.string.card),
    table = stringResource(DesignR.string.table),
    code = stringResource(DesignR.string.code),
    tableSize = "%lld \u00d7 %lld",
    showSource = stringResource(DesignR.string.show_mermaid_source),
    showDiagram = stringResource(DesignR.string.show_diagram),
    drawing = stringResource(DesignR.string.rendering_diagram),
    tooMany = stringResource(DesignR.string.diagram_limit_reached_showing_source),
    tooLarge = stringResource(DesignR.string.diagram_exceeds_the_safety_limit_showing_source),
    failed = stringResource(DesignR.string.diagram_could_not_be_rendered_showing_source),
    unavailable = stringResource(DesignR.string.diagrams_cannot_be_drawn_here_showing_source),
    retry = stringResource(DesignR.string.try_again),
    htmlPreview = stringResource(DesignR.string.html_preview),
    annotateHtml = stringResource(DesignR.string.html_annotate_uselabel),
    previewHtml = stringResource(DesignR.string.preview_html),
    showHtmlSource = stringResource(DesignR.string.show_html_source),
    showHtmlPreview = stringResource(DesignR.string.show_html_preview),
    htmlTooLarge = stringResource(DesignR.string.html_preview_exceeds_the_256_kb_safety_limit_ed8f38),
    htmlTooMany = stringResource(DesignR.string.auto_preview_limit_reached_tap_preview_to_render),
    todoPending = stringResource(DesignR.string.to_do),
    todoClaimed = stringResource(DesignR.string.in_progress),
    todoWaiting = stringResource(DesignR.string.waiting_for_your_reply),
    todoDone = stringResource(DesignR.string.done),
    todoGone = stringResource(DesignR.string.not_on_this_computer),
)

/**
 * Non-Composable variant of [localizedWebMarkdownStrings] for imperative callers and tests.
 */
fun localizedWebMarkdownStrings(context: Context): WebMarkdownStrings = WebMarkdownStrings(
    imageUnavailable = context.getString(DesignR.string.image_could_not_be_displayed),
    copy = context.getString(DesignR.string.copy),
    wrap = context.getString(DesignR.string.wrap),
    expand = context.getString(DesignR.string.expand),
    card = context.getString(DesignR.string.card),
    table = context.getString(DesignR.string.table),
    code = context.getString(DesignR.string.code),
    tableSize = "%lld \u00d7 %lld",
    showSource = context.getString(DesignR.string.show_mermaid_source),
    showDiagram = context.getString(DesignR.string.show_diagram),
    drawing = context.getString(DesignR.string.rendering_diagram),
    tooMany = context.getString(DesignR.string.diagram_limit_reached_showing_source),
    tooLarge = context.getString(DesignR.string.diagram_exceeds_the_safety_limit_showing_source),
    failed = context.getString(DesignR.string.diagram_could_not_be_rendered_showing_source),
    unavailable = context.getString(DesignR.string.diagrams_cannot_be_drawn_here_showing_source),
    retry = context.getString(DesignR.string.try_again),
    htmlPreview = context.getString(DesignR.string.html_preview),
    annotateHtml = context.getString(DesignR.string.html_annotate_uselabel),
    previewHtml = context.getString(DesignR.string.preview_html),
    showHtmlSource = context.getString(DesignR.string.show_html_source),
    showHtmlPreview = context.getString(DesignR.string.show_html_preview),
    htmlTooLarge = context.getString(DesignR.string.html_preview_exceeds_the_256_kb_safety_limit_ed8f38),
    htmlTooMany = context.getString(DesignR.string.auto_preview_limit_reached_tap_preview_to_render),
    todoPending = context.getString(DesignR.string.to_do),
    todoClaimed = context.getString(DesignR.string.in_progress),
    todoWaiting = context.getString(DesignR.string.waiting_for_your_reply),
    todoDone = context.getString(DesignR.string.done),
    todoGone = context.getString(DesignR.string.not_on_this_computer),
)

@Composable
fun HtmlAnnotationTool.localizedLabel(): String = when (this) {
    HtmlAnnotationTool.Browse -> stringResource(DesignR.string.html_annotate_tool_browse)
    HtmlAnnotationTool.Element -> stringResource(DesignR.string.html_annotate_tool_element)
    HtmlAnnotationTool.Area -> stringResource(DesignR.string.html_annotate_tool_area)
    HtmlAnnotationTool.Text -> stringResource(DesignR.string.html_annotate_tool_text)
}

@Composable
fun ImageAnnotationTool.localizedLabel(): String = when (this) {
    ImageAnnotationTool.Browse -> stringResource(DesignR.string.image_annotate_browse)
    ImageAnnotationTool.Box -> stringResource(DesignR.string.image_annotate_box)
    ImageAnnotationTool.Arrow -> stringResource(DesignR.string.image_annotate_arrow)
    ImageAnnotationTool.Pin -> stringResource(DesignR.string.image_annotate_pin)
}

/**
 * Computes the exact opaque CSS `#rrggbb` background of a tinted `AHCard` (`tint` blended at
 * [tintAlpha] over [baseSurface]) for `--table-surface` so sticky table columns and fade edges
 * match Note and Away Report card backgrounds in both Light and Dark themes.
 *
 * Returns `""` when [tint] is `null` so `WebMarkdown` uses its default `--surface` token.
 */
fun tintedCardSurfaceCss(
    baseSurface: Color,
    tint: Color?,
    tintAlpha: Float = 0.09f,
): String {
    if (tint == null) return ""
    val blended = tint.copy(alpha = tintAlpha).compositeOver(baseSurface)
    val rgb = blended.toArgb() and 0x00FFFFFF
    return String.format(Locale.US, "#%06x", rgb)
}
