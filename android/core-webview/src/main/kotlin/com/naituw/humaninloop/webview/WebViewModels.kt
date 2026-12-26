package com.naituw.humaninloop.webview

import androidx.compose.ui.geometry.Rect
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Shared protocol and UI limits enforced across the four annotation surfaces and WebMarkdown views.
 */
object WebAnnotationLimits {
    const val MAX_MESSAGE_ANNOTATIONS: Int = 20
    const val MAX_ATTACHMENT_ANNOTATIONS_PER_TARGET: Int = 50
    const val MAX_TOTAL_ANNOTATIONS: Int = 300
    const val MAX_NOTE_CHARS: Int = 2_000
    const val MAX_QUOTE_CHARS: Int = 2_000
    const val MAX_COPY_AND_EXPAND_UTF16: Int = 1_000_000
    const val DEFAULT_RENDER_TIMEOUT_MS: Long = 5_000L
    const val MAX_RENDERER_RELOADS: Int = 2
}

/**
 * Render lifecycle of a [WebMarkdownView].
 */
enum class WebRenderPhase {
    /** Waiting for first height/render report from WebView. */
    Loading,

    /** Content is laid out and visible inside WebView. */
    Shown,

    /** WebView failed, timed out, or crashed repeatedly; native fallback is displayed. */
    Failed,
}

/**
 * Classified destination for any link tapped inside [WebMarkdownView] or [HtmlSandboxViewer].
 */
sealed interface WebLinkTarget {
    /** In-app todo reference (`askhuman://todo/<id>`). */
    data class Todo(val todoId: String) : WebLinkTarget

    /** External `http://` or `https://` URL (should confirm domain before opening Custom Tabs). */
    data class ExternalBrowser(val url: String, val host: String?) : WebLinkTarget

    /** System handler URI (`mailto:` or `tel:`). */
    data class System(val url: String) : WebLinkTarget

    /** Any other non-blocked custom app URI scheme (should confirm full URL before launching). */
    data class ExternalApp(val url: String) : WebLinkTarget

    /** Blocked or inert URI (`javascript:`, `vbscript:`, `file:`, `data:`, malformed todo link, empty). */
    data object Ignored : WebLinkTarget
}

/**
 * Pure Kotlin link classification mirroring iOS `LinkPolicy.swift` and `todo_refs.json`.
 */
object WebLinkPolicy {
    private const val TODO_PREFIX = "askhuman://todo/"
    private val TODO_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val SCHEME_REGEX = Regex("^([A-Za-z][A-Za-z0-9+.-]*):(.*)$", RegexOption.DOT_MATCHES_ALL)

    fun todoIdOrNull(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.length <= TODO_PREFIX.length) return null
        val head = trimmed.substring(0, TODO_PREFIX.length).lowercase(Locale.US)
        if (head != TODO_PREFIX) return null
        val id = trimmed.substring(TODO_PREFIX.length)
        return if (TODO_ID_REGEX.matches(id)) id else null
    }

    fun classify(rawUrl: String): WebLinkTarget {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return WebLinkTarget.Ignored

        val schemeMatch = SCHEME_REGEX.matchEntire(trimmed) ?: return WebLinkTarget.Ignored
        val scheme = schemeMatch.groupValues[1].lowercase(Locale.US)

        if (scheme == "askhuman") {
            val todoId = todoIdOrNull(trimmed)
            return if (todoId != null) WebLinkTarget.Todo(todoId) else WebLinkTarget.Ignored
        }

        return when (scheme) {
            "javascript", "vbscript", "file", "data", "about", "blob" -> WebLinkTarget.Ignored
            "http", "https" -> WebLinkTarget.ExternalBrowser(trimmed, extractHost(trimmed))
            "mailto", "tel" -> WebLinkTarget.System(trimmed)
            else -> WebLinkTarget.ExternalApp(trimmed)
        }
    }

    private fun extractHost(url: String): String? {
        val afterScheme = url.substringAfter("://", "")
        if (afterScheme.isEmpty()) return null
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isEmpty()) return null
        return if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']') + "]"
        } else {
            hostPort.substringBefore(':')
        }.takeIf { it.isNotBlank() }
    }
}

/**
 * A saved text annotation drawn on [WebMarkdownView] via `notes.js`.
 */
data class WebNoteItem(
    val id: Int,
    val start: Int,
    val end: Int,
    val quote: String,
)

/**
 * Passage currently being annotated (rendered with a dashed purple outline in `notes.js`).
 */
data class WebNoteAnchor(
    val start: Int,
    val end: Int,
)

/**
 * Text passage reported as selected by `notes.js`.
 */
data class WebNoteSelection(
    val quote: String,
    val start: Int,
    val end: Int,
    val overlapId: Int? = null,
    val nearestHeading: String? = null,
)

/**
 * Relocated note offsets reported back by `notes.js` after re-rendering.
 */
data class WebNotePosition(
    val id: Int,
    val start: Int,
    val end: Int,
    val located: Boolean,
)

/**
 * Action offered in the WebView text-selection floating ActionMode menu.
 */
sealed interface AnnotationMenuOffer {
    data class Add(val selection: WebNoteSelection) : AnnotationMenuOffer
    data class Edit(val noteId: Int) : AnnotationMenuOffer
    data class LimitReached(val limit: Int = WebAnnotationLimits.MAX_MESSAGE_ANNOTATIONS) : AnnotationMenuOffer
    data object InlineHtml : AnnotationMenuOffer
}

/**
 * Sidecar entry passed into `AH.render(..., { inlineMap })` for inline local files and images.
 */
data class InlineAssetWebEntry(
    val status: String,
    val assetId: String? = null,
    val thumbnailBase64: String? = null,
    val hasThumb: Boolean = false,
    val annotationCount: Int = 0,
)

/**
 * Event emitted when the user taps an inline file link or inline image figure inside [WebMarkdownView].
 */
data class InlineAssetClickEvent(
    val refKey: String,
    val href: String,
    val anchorRectCss: HtmlAnchorRect? = null,
)

/**
 * Provider for inline file resolution, inline image bytes, and lazy document thumbnails.
 */
data class WebInlineFilesConfig(
    val inlineMap: Map<String, InlineAssetWebEntry> = emptyMap(),
    val annotationCounts: Map<String, Int> = emptyMap(),
    val attachmentLinks: Boolean = false,
    val projectFileLinks: Boolean = false,
    val inlineAutoUpgrade: Boolean = false,
    val onOpenInlineAsset: ((InlineAssetClickEvent) -> Unit)? = null,
    val onRequestInlineImageUpgrade: ((assetId: String) -> Unit)? = null,
    val resolveInlineImageBytes: ((assetId: String) -> Pair<String, ByteArray>?)? = null,
    /** Resolves a project-relative image to a base64 thumbnail on the IO dispatcher. */
    val loadDocumentThumbnail: (suspend (href: String) -> String?)? = null,
    /** Visible bounds relative to the Markdown document, in CSS pixels. */
    val onImageViewportChanged: ((topDp: Float, bottomDp: Float) -> Unit)? = null,
)

/**
 * Localized strings passed into `AH.render(source, { strings })`, matching iOS `WebStrings.words`.
 */
data class WebMarkdownStrings(
    val imageUnavailable: String = "Image could not be displayed",
    val copy: String = "Copy",
    val wrap: String = "Wrap",
    val expand: String = "Expand",
    val card: String = "Card",
    val table: String = "Table",
    val code: String = "Code",
    val tableSize: String = "%lld \u00d7 %lld",
    val showSource: String = "Show Mermaid source",
    val showDiagram: String = "Show diagram",
    val drawing: String = "Rendering diagram\u2026",
    val tooMany: String = "Diagram limit reached; showing source",
    val tooLarge: String = "Diagram exceeds the safety limit; showing source",
    val failed: String = "Diagram could not be rendered; showing source",
    val unavailable: String = "Diagrams cannot be drawn here; showing source",
    val retry: String = "Try again",
    val htmlPreview: String = "HTML preview",
    val annotateHtml: String = "Annotate",
    val previewHtml: String = "Preview HTML",
    val showHtmlSource: String = "Show HTML source",
    val showHtmlPreview: String = "Show HTML preview",
    val htmlTooLarge: String = "HTML preview exceeds the 256 KB safety limit; showing source",
    val htmlTooMany: String = "Auto-preview limit reached; tap Preview to render",
    val todoPending: String = "To do",
    val todoClaimed: String = "In progress",
    val todoWaiting: String = "Waiting for your reply",
    val todoDone: String = "Done",
    val todoGone: String = "Not on this Mac",
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("imageUnavailable", imageUnavailable)
        put("copy", copy)
        put("wrap", wrap)
        put("expand", expand)
        put("card", card)
        put("table", table)
        put("code", code)
        put("tableSize", tableSize)
        put("showSource", showSource)
        put("showDiagram", showDiagram)
        put("drawing", drawing)
        put("tooMany", tooMany)
        put("tooLarge", tooLarge)
        put("failed", failed)
        put("unavailable", unavailable)
        put("retry", retry)
        put("htmlPreview", htmlPreview)
        put("annotateHtml", annotateHtml)
        put("previewHtml", previewHtml)
        put("showHtmlSource", showHtmlSource)
        put("showHtmlPreview", showHtmlPreview)
        put("htmlTooLarge", htmlTooLarge)
        put("htmlTooMany", htmlTooMany)
        put("todoPending", todoPending)
        put("todoClaimed", todoClaimed)
        put("todoWaiting", todoWaiting)
        put("todoDone", todoDone)
        put("todoGone", todoGone)
    }
}

/**
 * Payload opened in [WideBlockViewerDialog] when expanding a code block, table, Mermaid diagram,
 * or sandboxed HTML preview.
 */
sealed interface WideBlockContent {
    data class Code(
        val language: String?,
        val text: String,
        val initialWrap: Boolean = false,
    ) : WideBlockContent

    data class Table(
        val title: String,
        val html: String?,
        val markdown: String,
        val rows: Int,
        val cols: Int = 0,
        val gridOnly: Boolean = false,
        val initialCard: Boolean = false,
    ) : WideBlockContent {
        val hasRows: Boolean get() = !gridOnly && rows > 0
    }

    data class Mermaid(
        val title: String,
        val source: String,
        val svg: String?,
        val width: Float?,
        val height: Float?,
    ) : WideBlockContent

    data class Html(
        val title: String,
        val source: String,
        val initialSource: Boolean = false,
        val blockIndex: Int? = null,
        val initialTool: HtmlAnnotationTool = HtmlAnnotationTool.Browse,
    ) : WideBlockContent
}

data class WideBlockItem(
    val id: String = UUID.randomUUID().toString(),
    val content: WideBlockContent,
    val htmlLook: HtmlPageLook = HtmlPageLook.Paper,
    val htmlSelectionJson: String? = null,
) {
    val title: String
        get() = when (content) {
            is WideBlockContent.Code -> content.language?.takeIf { it.isNotBlank() } ?: "Code"
            is WideBlockContent.Table -> content.title
            is WideBlockContent.Mermaid -> content.title
            is WideBlockContent.Html -> content.title
        }

    val copyText: String
        get() = when (content) {
            is WideBlockContent.Code -> content.text
            is WideBlockContent.Table -> content.markdown
            is WideBlockContent.Mermaid -> content.source
            is WideBlockContent.Html -> content.source
        }

    companion object {
        /**
         * Parses the `expand` script message from `render.js` under the combined UTF-16 size cap.
         */
        fun fromExpandJson(
            json: JSONObject,
            pageText: String,
            limit: Int = WebAnnotationLimits.MAX_COPY_AND_EXPAND_UTF16,
        ): WideBlockItem? {
            val title = json.optStringOrNull("title") ?: return null
            val kind = json.optStringOrNull("kind") ?: return null
            val text = json.optStringOrNull("text")
            val language = json.optStringOrNull("language")
            val html = json.optStringOrNull("html")
            val svg = json.optStringOrNull("svg")

            val combinedUtf16 = listOfNotNull(text, title, language, html, svg).sumOf { it.length }
            if (combinedUtf16 > limit) return null

            return when (kind) {
                "code" -> {
                    val codeText = text ?: return null
                    WideBlockItem(
                        content = WideBlockContent.Code(
                            language = language,
                            text = codeText,
                            initialWrap = json.optBoolean("wrapped", false),
                        ),
                    )
                }

                "table" -> {
                    val markdown = text ?: sliceOriginalTable(json.optJSONArray("lines"), pageText) ?: return null
                    val rows = json.optInt("rows", 0)
                    val cols = json.optInt("cols", 0)
                    val gridOnly = json.optBoolean("gridOnly", false)
                    val hasRows = !gridOnly && rows > 0
                    WideBlockItem(
                        content = WideBlockContent.Table(
                            title = title,
                            html = html,
                            markdown = markdown,
                            rows = if (gridOnly) 0 else rows,
                            cols = cols,
                            gridOnly = gridOnly,
                            initialCard = hasRows && json.optBoolean("cardView", false),
                        ),
                    )
                }

                "mermaid" -> {
                    val source = text ?: return null
                    val width = json.optDoubleOrNull("width")?.toFloat()
                    val height = json.optDoubleOrNull("height")?.toFloat()
                    WideBlockItem(
                        content = WideBlockContent.Mermaid(
                            title = title,
                            source = source,
                            svg = svg,
                            width = width,
                            height = height,
                        ),
                    )
                }

                "html" -> {
                    val source = text ?: return null
                    val blockIndex = if (json.has("blockIndex") && !json.isNull("blockIndex")) {
                        json.optInt("blockIndex", 0)
                    } else {
                        null
                    }
                    val initialTool = HtmlAnnotationTool.fromWire(json.optStringOrNull("initialTool"))
                    val look = HtmlPageLook.fromExpandJson(json)
                    val selectionObj = json.optJSONObject("selection")
                    WideBlockItem(
                        content = WideBlockContent.Html(
                            title = title,
                            source = source,
                            initialSource = json.optBoolean("source", false),
                            blockIndex = blockIndex,
                            initialTool = initialTool,
                        ),
                        htmlLook = look,
                        htmlSelectionJson = selectionObj?.toString(),
                    )
                }

                else -> null
            }
        }

        private fun sliceOriginalTable(linesArray: JSONArray?, pageText: String): String? {
            if (linesArray == null || linesArray.length() != 2) return null
            val start = linesArray.optInt(0, -1)
            val end = linesArray.optInt(1, -1)
            val lines = pageText.split(Regex("\r\n|\n|\r"))
            if (start < 0 || start >= end || end > lines.size) return null
            return lines.subList(start, end).joinToString("\n")
        }
    }
}

// ---- HTML Sandbox Annotation models (mirroring AHProtocol / HtmlAnnotationViews.swift) ----

enum class HtmlAnnotationTool(val wireValue: String, val label: String) {
    Browse("browse", "Browse"),
    Element("element", "Element"),
    Area("area", "Area"),
    Text("text", "Text"),
    ;

    companion object {
        fun fromWire(raw: String?): HtmlAnnotationTool =
            entries.firstOrNull { it.wireValue == raw } ?: Browse
    }
}

data class HtmlRect(
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
)

data class HtmlViewport(
    val width: Int,
    val height: Int,
)

data class HtmlAnchorRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
)

data class HtmlAreaElement(
    val label: String,
    val selector: String,
)

sealed interface HtmlAnnotationKind {
    val kindName: String
    val docRect: HtmlRect?

    data class Element(
        val label: String,
        val selector: String,
        val htmlSnippet: String?,
        val bbox: HtmlRect,
    ) : HtmlAnnotationKind {
        override val kindName: String = "element"
        override val docRect: HtmlRect = bbox
    }

    data class Area(
        val bbox: HtmlRect,
        val container: String?,
        val elements: List<HtmlAreaElement>,
        val totalElements: Int,
    ) : HtmlAnnotationKind {
        override val kindName: String = "area"
        override val docRect: HtmlRect = bbox
    }

    data class Text(
        val quote: String,
        val prefix: String?,
        val suffix: String?,
        val label: String,
        val selector: String,
        val bbox: HtmlRect?,
    ) : HtmlAnnotationKind {
        override val kindName: String = "text"
        override val docRect: HtmlRect? = bbox
    }
}

data class HtmlAnnotationEntry(
    val number: Int,
    val payload: HtmlAnnotationKind,
    val note: String? = null,
    val viewport: HtmlViewport? = null,
)

data class HtmlTextFallback(
    val quote: String,
    val label: String,
    val selector: String,
    val bbox: HtmlRect,
    val anchor: HtmlAnchorRect,
    val viewport: HtmlViewport,
)

sealed interface HtmlSandboxEvent {
    data class Ready(val viewport: HtmlViewport) : HtmlSandboxEvent
    data class PickElement(
        val label: String,
        val selector: String,
        val htmlSnippet: String?,
        val bbox: HtmlRect,
        val anchor: HtmlAnchorRect,
        val viewport: HtmlViewport,
    ) : HtmlSandboxEvent

    data class PickArea(
        val bbox: HtmlRect,
        val container: String?,
        val elements: List<HtmlAreaElement>,
        val totalElements: Int,
        val anchor: HtmlAnchorRect,
        val viewport: HtmlViewport,
    ) : HtmlSandboxEvent

    data class PickText(
        val quote: String,
        val prefix: String?,
        val suffix: String?,
        val label: String,
        val selector: String,
        val bbox: HtmlRect,
        val anchor: HtmlAnchorRect,
        val viewport: HtmlViewport,
    ) : HtmlSandboxEvent

    data class BadgeClick(val number: Int, val anchor: HtmlAnchorRect) : HtmlSandboxEvent
    data class Hint(val code: String, val fallback: HtmlTextFallback?) : HtmlSandboxEvent
}

// ---- Image Gallery & Vector Annotation models ----

enum class ImageAnnotationTool(val wireValue: String, val label: String) {
    Browse("browse", "Browse"),
    Box("box", "Box"),
    Arrow("arrow", "Arrow"),
    Pin("pin", "Pin"),
}

/**
 * Zoom-invariant vector mark geometry stored in normalized `[0..1]` aspect-fit image coordinates.
 */
sealed interface ImageMarkGeometry {
    data class Box(val x: Double, val y: Double, val w: Double, val h: Double) : ImageMarkGeometry
    data class Arrow(val x1: Double, val y1: Double, val x2: Double, val y2: Double) : ImageMarkGeometry
    data class Pin(val x: Double, val y: Double) : ImageMarkGeometry
}

data class ImageMark(
    val number: Int,
    val geometry: ImageMarkGeometry,
    val note: String? = null,
)

sealed interface OriginalDownloadState {
    data object NotNeeded : OriginalDownloadState
    data object Idle : OriginalDownloadState
    data class Downloading(val progress: Float) : OriginalDownloadState
    data class Failed(val message: String) : OriginalDownloadState
}

/**
 * Single image displayed inside [ImageGalleryViewer] (supports incoming attachments, user reply
 * images, and read-only history replay).
 */
data class GalleryImageItem(
    val id: String,
    val name: String,
    /** Model passed to Coil (File, Uri, ByteArray, or Drawable resource). Prefer original if present. */
    val previewModel: Any?,
    /** Full-resolution local file or model once available. */
    val originalModel: Any? = null,
    /** Declared byte size of the original image for the `"Original · X MB"` pill. */
    val originalSizeBytes: Long? = null,
    val downloadState: OriginalDownloadState = OriginalDownloadState.NotNeeded,
) {
    val activeModel: Any? get() = originalModel ?: previewModel
    val isPreviewOnly: Boolean get() = originalModel == null && previewModel != null && downloadState != OriginalDownloadState.NotNeeded
}

// ---- SourceTextViewer & PdfViewer models ----

/**
 * One-based inclusive line range for [SourceTextViewer] highlight and annotation targeting.
 */
data class LineRange(
    val start: Int,
    val end: Int = start,
) {
    init {
        require(start >= 1) { "Line numbers are 1-based" }
        require(end >= start) { "Line range end must be >= start" }
    }

    val normalized: LineRange get() = this

    fun formatLabel(): String = if (start == end) "L$start" else "L$start-$end"
}

enum class SourceTextKind {
    Plain,
    Code,
    Diff,
}

/**
 * A logical PDF match in page points. The first rectangle is the navigation target.
 */
data class PdfSearchHighlight(
    val pageIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val isCurrent: Boolean = false,
    val additionalBounds: List<Rect> = emptyList(),
) {
    val bounds = listOf(Rect(left, top, right, bottom)) + additionalBounds
}

/**
 * Optional pluggable PDF text search provider for API levels below Android 15 (API 35) where
 * `PdfRenderer.Page.searchText` is unavailable, or for custom search engines.
 */
fun interface PdfTextSearcher {
    suspend fun search(file: File, query: String, caseSensitive: Boolean): List<PdfSearchHighlight>
}
