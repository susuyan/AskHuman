package com.naituw.humaninloop.webview

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.naituw.humaninloop.design.AskHumanDarkColors
import com.naituw.humaninloop.design.AskHumanLightColors
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebViewComponentsTest {
    @Test
    fun `find reports only current navigation results in physical pixels`() {
        val view = AnnotatingAndroidWebView(RuntimeEnvironment.getApplication()).apply {
            embeddedInParentScroller = true
        }
        val revealed = mutableListOf<Pair<Float, Float>>()
        val controller = WebFindController(onRevealRect = { top, bottom -> revealed.add(top to bottom) })
        controller.attach(view)
        val rect = """{"top":32,"left":8,"width":56,"height":14}"""
        controller.handleBridgeMessage("""{"type":"result","seq":1,"total":1,"current":0,"rect":$rect}""")
        controller.handleBridgeMessage("""{"type":"result","seq":0,"total":1,"current":-1,"rect":$rect}""")
        assertTrue(revealed.isEmpty())
        controller.handleBridgeMessage("""{"type":"result","seq":0,"total":1,"current":0,"rect":$rect}""")
        val density = view.resources.displayMetrics.density
        assertEquals(listOf(32f * density to 46f * density), revealed)
        controller.detach(view)
        view.destroy()
    }

    @Test
    fun `pre Android 15 PDF search requires a provider`() {
        assertFalse(PdfViewerController().supportsPdfSearch)
        assertTrue(PdfViewerController { _, _, _ -> emptyList() }.supportsPdfSearch)
    }

    @Test
    fun `bundled WebMarkdown assets and android-bridge shim are packaged and intercepted cleanly`() {
        val app = RuntimeEnvironment.getApplication()
        val requiredAssets = listOf(
            "webmarkdown/index.html",
            "webmarkdown/render.js",
            "webmarkdown/style.css",
            "webmarkdown/annotations.js",
            "webmarkdown/notes.js",
            "webmarkdown/find.js",
            "webmarkdown/htmlFindScript.js",
            "webmarkdown/diagram.html",
            "webmarkdown/diagram.js",
            "webmarkdown/source.html",
            "webmarkdown/source.js",
            "webmarkdown/codeHighlight.js",
            "webmarkdown/annotator.js",
            "webmarkdown-android/android-bridge.js",
        )
        for (assetPath in requiredAssets) {
            val bytes = app.assets.open(assetPath).use { it.readBytes() }
            assertTrue("Expected non-empty asset $assetPath", bytes.isNotEmpty())
        }

        val registry = HtmlSandboxRegistry()
        assertTrue(registry.store("tok_1", "<!doctype html><p>Sandboxed</p>"))

        val handler = WebMarkdownAssetHandler(
            context = app,
            htmlSandboxRegistry = registry,
            inlineImageResolver = { assetId ->
                if (assetId == "img_42") "image/png" to byteArrayOf(1, 2, 3, 4) else null
            },
        )

        // 1. index.html is served with injected android-bridge.js and annotator.js
        val indexResp = handler.shouldInterceptRequest(Uri.parse(WebMarkdownAssetHandler.INDEX_URL))
        assertEquals(200, indexResp.statusCode)
        val indexHtml = indexResp.data.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val bridgeIdx = indexHtml.indexOf("/assets/webmarkdown-android/android-bridge.js")
        val annotatorIdx = indexHtml.indexOf("annotator.js")
        val mdIdx = indexHtml.indexOf("markdown-it.min.js")
        assertTrue("android-bridge.js must be injected", bridgeIdx > 0)
        assertTrue("annotator.js must be injected", annotatorIdx > 0)
        assertTrue("android-bridge.js must precede markdown-it.min.js", bridgeIdx < mdIdx)
        assertTrue("annotator.js must precede markdown-it.min.js", annotatorIdx < mdIdx)
        assertTrue(indexHtml.contains("https://sandbox.askhuman.invalid"))
        assertTrue(indexHtml.contains("https://inline.askhuman.invalid"))

        // 2. android-bridge.js served via WebViewAssetLoader
        val bridgeResp = handler.shouldInterceptRequest(
            Uri.parse("https://appassets.androidplatform.net/assets/webmarkdown-android/android-bridge.js"),
        )
        assertEquals(200, bridgeResp.statusCode)
        val bridgeJs = bridgeResp.data.bufferedReader(Charsets.UTF_8).use { it.readText() }
        assertTrue(bridgeJs.contains("__ahAndroidResolve"))
        assertTrue(bridgeJs.contains("AHAndroidBridge"))

        // 3. Sandboxed HTML served via virtual origin with strict CSP
        val sandboxResp = handler.shouldInterceptRequest(Uri.parse(HtmlSandboxRegistry.sandboxUrl("tok_1")))
        assertEquals(200, sandboxResp.statusCode)
        assertEquals(HtmlPageLook.OFFLINE_CSP, sandboxResp.responseHeaders["Content-Security-Policy"])

        // 4. Inline image served from decrypted resolver
        val imgResp = handler.shouldInterceptRequest(Uri.parse("ah-inline://img/img_42?v=2"))
        assertEquals(200, imgResp.statusCode)
        assertEquals("image/png", imgResp.mimeType)

        // 5. External network fetch is hard-blocked with 403
        val extResp = handler.shouldInterceptRequest(Uri.parse("https://example.com/tracker.png"))
        assertEquals(403, extResp.statusCode)

        // 6. source.html is served with injected android-bridge.js preceding codeHighlight.js and source.js
        val sourceResp = handler.shouldInterceptRequest(Uri.parse(WebMarkdownAssetHandler.SOURCE_URL))
        assertEquals(200, sourceResp.statusCode)
        val sourceHtml = sourceResp.data.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val srcBridgeIdx = sourceHtml.indexOf("/assets/webmarkdown-android/android-bridge.js")
        val srcHlIdx = sourceHtml.indexOf("codeHighlight.js")
        val srcJsIdx = sourceHtml.indexOf("source.js")
        assertTrue("android-bridge.js must be injected into source.html", srcBridgeIdx > 0)
        assertTrue("android-bridge.js must precede codeHighlight.js", srcBridgeIdx < srcHlIdx)
        assertTrue("codeHighlight.js must precede source.js", srcHlIdx < srcJsIdx)
    }

    @Test
    fun `SourceSelection parses valid selections and SourceNote maps character and line entries`() {
        fun selection(start: Int, end: Int, quote: String) = SourceSelection.parse(
            JSONObject()
                .put("start", start)
                .put("end", end)
                .put("quote", quote)
                .put("lineStart", 2)
                .put("lineEnd", 4)
                .put("overlapId", 7),
        )
        assertEquals(SourceSelection(3, 12, "a b", 2, 4, 7), selection(3, 12, "a b"))
        assertNull(SourceSelection.parse(JSONObject().put("quote", JSONObject.NULL)))
        assertNull(selection(0, 1, " "))
        assertNull(selection(-1, 1, "a"))
        assertNull(selection(1, 1, "a"))
        assertNull(selection(2, 1, "a"))

        val text = "first\nsecond\nthird"
        val notes = SourceNote.fromEntries(
            text,
            listOf(
                com.naituw.humaninloop.protocol.TextAttachmentEntry(quote = "sec", note = "n1", start = 6, end = 9, lineStart = 2, lineEnd = 2),
                com.naituw.humaninloop.protocol.TextAttachmentEntry(quote = "third", note = "n2", lineStart = 3, lineEnd = 3),
            ),
        )
        assertEquals(
            listOf(
                SourceNote(1, 6, 9, "sec"),
                SourceNote(2, 13, 18, "third"),
            ),
            notes,
        )
    }

    @Test
    fun `HtmlSandboxRegistry enforces token rules, entry cap, and byte limit`() {
        val registry = HtmlSandboxRegistry(maxEntries = 2, maxDocBytes = 16)
        assertFalse(registry.store("", "ok"))
        assertFalse(registry.store("../bad", "ok"))
        assertFalse(registry.store("too_big", "0123456789abcdefX"))
        assertTrue(registry.store("a1", "first"))
        assertTrue(registry.store("a2", "second"))
        assertTrue(registry.store("a3", "third"))
        assertEquals(2, registry.size())
        assertNull(registry.get("a1"))
        assertNotNull(registry.get("a2"))
        assertNotNull(registry.get("a3"))
    }

    @Test
    fun `WideBlockItem parses code, table with lines slice, mermaid, and themed html`() {
        val codeItem = WideBlockItem.fromExpandJson(
            JSONObject(mapOf("kind" to "code", "title" to "kotlin", "language" to "kotlin", "text" to "val x = 1", "wrapped" to true)),
            pageText = "",
        )
        assertEquals(WideBlockContent.Code("kotlin", "val x = 1", initialWrap = true), codeItem?.content)

        val pageText = "intro\n| A | B |\n| --- | --- |\n| 1 | 2 |\noutro"
        val tableJson = JSONObject().apply {
            put("kind", "table")
            put("title", "Table")
            put("rows", 1)
            put("cols", 2)
            put("lines", JSONArray(listOf(1, 4)))
            put("cardView", true)
        }
        val tableItem = WideBlockItem.fromExpandJson(tableJson, pageText = pageText)
        val tableContent = tableItem?.content as? WideBlockContent.Table
        assertNotNull(tableContent)
        assertEquals("| A | B |\n| --- | --- |\n| 1 | 2 |", tableContent?.markdown)
        assertTrue(tableContent?.initialCard == true)

        val mermaidJson = JSONObject(
            mapOf("kind" to "mermaid", "title" to "Mermaid", "text" to "graph TD; A-->B;", "svg" to "<svg/>", "width" to 320, "height" to 200),
        )
        val mermaidItem = WideBlockItem.fromExpandJson(mermaidJson, pageText = "")
        val mermaidContent = mermaidItem?.content as? WideBlockContent.Mermaid
        assertEquals("<svg/>", mermaidContent?.svg)
        assertEquals(320f, mermaidContent?.width)

        val htmlJson = JSONObject().apply {
            put("kind", "html")
            put("title", "HTML preview")
            put("text", "<h1>Chart</h1>")
            put("blockIndex", 2)
            put("initialTool", "element")
            put("preview", "auto")
            put("dark", true)
            put("tokens", "--background: #1c1c1e; --foreground: #dedee2;")
        }
        val htmlItem = WideBlockItem.fromExpandJson(htmlJson, pageText = "")
        assertNotNull(htmlItem)
        assertEquals(HtmlAnnotationTool.Element, (htmlItem?.content as? WideBlockContent.Html)?.initialTool)
        assertEquals(HtmlPageLook.Themed("--background: #1c1c1e; --foreground: #dedee2;", true), htmlItem?.htmlLook)

        // Exceeding size limit is rejected
        val huge = JSONObject(mapOf("kind" to "code", "title" to "Code", "text" to "x".repeat(200)))
        assertNull(WideBlockItem.fromExpandJson(huge, pageText = "", limit = 100))
    }

    @Test
    fun `NotesBridgeParser parses selection, noteTap, positions, and enforces 20-note limit`() {
        val sel = NotesBridgeParser.parseSelection(
            """{"quote":"hello world","start":5,"end":16,"overlapId":null}""",
        )
        assertEquals(WebNoteSelection("hello world", 5, 16, null), sel)
        assertNull(NotesBridgeParser.parseSelection("null"))
        assertEquals(7, NotesBridgeParser.parseNoteTapId("7"))

        val positions = NotesBridgeParser.parsePositions(
            """[{"id":1,"start":0,"end":4,"located":true},{"id":2,"start":10,"end":20,"located":false}]""",
        )
        assertEquals(2, positions.size)
        assertTrue(positions[0].located)
        assertFalse(positions[1].located)

        assertEquals(
            AnnotationMenuOffer.Add(sel!!),
            NotesBridgeParser.menuOfferFor(sel, annotatable = true, existingNoteIds = emptySet(), annotationCount = 0),
        )
        assertEquals(
            AnnotationMenuOffer.Edit(3),
            NotesBridgeParser.menuOfferFor(
                sel.copy(overlapId = 3),
                annotatable = true,
                existingNoteIds = setOf(3),
                annotationCount = 20,
            ),
        )
        assertEquals(
            AnnotationMenuOffer.LimitReached(20),
            NotesBridgeParser.menuOfferFor(
                sel,
                annotatable = true,
                existingNoteIds = emptySet(),
                annotationCount = 20,
            ),
        )
    }

    @Test
    fun `WebFindController filters stale seq and handles result and key messages`() {
        var revealed: FindMatchRect? = null
        var shortcut: FindKeyEvent? = null
        val controller = WebFindController(
            onRevealMatch = { revealed = it },
            onKeyShortcut = { shortcut = it },
        )

        // seq starts at 0; stale seq=99 is ignored
        controller.handleBridgeMessage("""{"type":"result","seq":99,"total":5,"current":1}""")
        assertEquals(0, controller.state.value.totalMatches)

        controller.handleBridgeMessage(
            """{"type":"result","seq":0,"total":4,"current":2,"rect":{"top":100,"left":12,"width":48,"height":18}}""",
        )
        assertEquals(4, controller.state.value.totalMatches)
        assertEquals(2, controller.state.value.currentIndex)
        assertEquals(FindMatchRect(12f, 100f, 48f, 18f), revealed)

        controller.handleBridgeMessage(
            """{"type":"key","key":"g","metaKey":false,"ctrlKey":true,"shiftKey":true,"altKey":false}""",
        )
        assertEquals(FindKeyEvent.KeyName.Next, shortcut?.key)
        assertTrue(shortcut?.shiftKey == true)
    }

    @Test
    fun `ImageAnnotationOverlay aspect-fit and zoom-invariant coordinate round-trip`() {
        val viewport = Size(400f, 800f)
        val container = Rect(Offset.Zero, viewport)
        val imageSize = Size(1600f, 800f) // 2:1 landscape image

        val baseFit = computeAspectFitRect(imageSize, container)
        assertEquals(0f, baseFit.left, 0.01f)
        assertEquals(400f, baseFit.width, 0.01f)
        assertEquals(200f, baseFit.height, 0.01f)
        assertEquals(300f, baseFit.top, 0.01f)

        // Verify normalized [0..1] mark stays anchored at 3x zoom + pan offset
        val zoomedRect = transformDisplayedImageRect(baseFit, viewport, scale = 3f, panOffset = Offset(42f, -28f))
        val screenPt = denormalizeImagePoint(0.25, 0.75, zoomedRect)
        val (nx, ny) = normalizeImagePoint(screenPt, zoomedRect)
        assertEquals(0.25, nx, 1e-4)
        assertEquals(0.75, ny, 1e-4)
    }

    @Test
    fun `SourceTextHtmlBuilder escapes HTML, colors diff lines, and highlights line ranges`() {
        val diff = "diff --git a/f b/f\n@@ -1,2 +1,2 @@\n-old <tag>\n+new & fresh"
        val doc = SourceTextHtmlBuilder.buildDocument(
            text = diff,
            kind = SourceTextKind.Diff,
            language = "diff",
            darkTheme = true,
            fontSizePx = 13f,
            highlightedLines = LineRange(3, 4),
            lineSelectionEnabled = true,
            enableFind = true,
        )
        assertTrue(doc.contains("diff-meta"))
        assertTrue(doc.contains("diff-hunk"))
        assertTrue(doc.contains("diff-del"))
        assertTrue(doc.contains("diff-add"))
        assertTrue(doc.contains("-old &lt;tag&gt;"))
        assertTrue(doc.contains("+new &amp; fresh"))
        assertTrue(doc.contains("<mark>"))
        assertTrue(doc.contains("htmlFindScript.js"))
        assertTrue(doc.contains("window.ahResetLineSelection"))
        assertTrue(doc.contains("window.ahSetSourceAnnotations"))
        assertEquals("-old <tag>\n+new & fresh", SourceTextHtmlBuilder.extractLines(diff, LineRange(3, 4)))
    }

    @Test
    fun `WebHeightsCache clamps and caches heights by text and fontScale`() {
        WebHeightsCache.clear()
        WebHeightsCache.put("hello", 350f, fontScale = 1.0f)
        WebHeightsCache.put("hello", 420f, fontScale = 1.3f)
        WebHeightsCache.put("huge", 99999f, fontScale = 1.0f)

        assertEquals(350f, WebHeightsCache.get("hello", 1.0f))
        assertEquals(420f, WebHeightsCache.get("hello", 1.3f))
        assertEquals(WebHeightsCache.MAX_HEIGHT_DP, WebHeightsCache.get("huge", 1.0f))
    }

    @Test
    fun `localizedWebMarkdownStrings translates for zh-CN and keeps render js tableSize tokens`() {
        val app = RuntimeEnvironment.getApplication()
        val enConfig = Configuration(app.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        val enCtx = app.createConfigurationContext(enConfig)
        val enStrings = localizedWebMarkdownStrings(enCtx)
        assertEquals("Copy", enStrings.copy)
        assertEquals("Expand", enStrings.expand)
        assertEquals("Annotate", enStrings.annotateHtml)
        assertEquals("%lld \u00d7 %lld", enStrings.tableSize)

        val zhConfig = Configuration(app.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        val zhCtx = app.createConfigurationContext(zhConfig)
        val zhStrings = localizedWebMarkdownStrings(zhCtx)
        assertFalse("Expected zh-CN translation for copy", zhStrings.copy == "Copy")
        assertFalse("Expected zh-CN translation for expand", zhStrings.expand == "Expand")
        assertFalse("Expected zh-CN translation for annotateHtml", zhStrings.annotateHtml == "Annotate")
        assertFalse("Expected zh-CN translation for todoPending", zhStrings.todoPending == "To do")
        assertEquals("%lld \u00d7 %lld", zhStrings.tableSize)

        val zhWebView = AnnotatingAndroidWebView(zhCtx)
        assertFalse("Annotate menu label must be localized", zhWebView.annotateLabel == "Annotate")
        assertFalse("Edit menu label must be localized", zhWebView.editAnnotationLabel == "Edit annotation")
        assertTrue(zhWebView.limitReachedLabelProvider(20).contains("20"))
    }

    @Test
    fun `tintedCardSurfaceCss blends Note and AwayReport tints accurately in Light and Dark themes`() {
        assertEquals("", tintedCardSurfaceCss(AskHumanLightColors.secondaryGroupedBackground, null))
        assertEquals("", tintedCardSurfaceCss(AskHumanDarkColors.secondaryGroupedBackground, null))

        val lightNote = tintedCardSurfaceCss(
            AskHumanLightColors.secondaryGroupedBackground,
            AskHumanLightColors.noteTint,
        )
        assertTrue("Expected #rrggbb CSS hex, got $lightNote", Regex("^#[0-9a-f]{6}$").matches(lightNote))
        assertFalse("Light note surface must differ from pure white", lightNote == "#ffffff")

        val darkAway = tintedCardSurfaceCss(
            AskHumanDarkColors.secondaryGroupedBackground,
            AskHumanDarkColors.awayReportTint,
        )
        assertTrue("Expected #rrggbb CSS hex, got $darkAway", Regex("^#[0-9a-f]{6}$").matches(darkAway))
        assertFalse("Dark away surface must differ from untinted surface", darkAway == "#1c1c1e")

        // 50% pure red over white -> #ff8080 (rounding 127.5 -> 128)
        val halfRed = tintedCardSurfaceCss(Color.White, Color.Red, tintAlpha = 0.5f)
        assertTrue(halfRed == "#ff8080" || halfRed == "#ff7f7f")
    }
}
