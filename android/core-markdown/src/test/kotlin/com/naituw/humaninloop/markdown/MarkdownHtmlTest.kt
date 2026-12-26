package com.naituw.humaninloop.markdown

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.regex.Pattern

class MarkdownHtmlTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun everySharedMarkdownHtmlFixtureCasePassesSelectorsLabelAndText() {
        val cases = json.parseToJsonElement(FixtureLoader.readText("wire-v1/markdown-html.json")).jsonArray
        assertFalse(cases.isEmpty())
        for (entry in cases) {
            val obj = entry.jsonObject
            val name = obj["name"]!!.jsonPrimitive.content
            val source = obj["source"]!!.jsonPrimitive.content
            val html = MarkdownHtml.renderMarkdownToHtml(source)
            val doc = MiniDom.parse(html)

            val counts = obj["counts"]!!.jsonObject
            for ((selector, expectedElement) in counts) {
                val expected = expectedElement.jsonPrimitive.int
                val actual = doc.querySelectorAll(selector).size
                assertEquals("[$name] selector '$selector' in:\n$html", expected, actual)
            }

            obj["label"]?.jsonPrimitive?.content?.let { expectedLabel ->
                val firstTd = doc.querySelectorAll("td").firstOrNull()
                assertEquals("[$name] data-col-label", expectedLabel, firstTd?.attrs?.get("data-col-label"))
            }

            obj["text"]?.jsonArray?.forEach { part ->
                val expectedPart = part.jsonPrimitive.content
                val actualText = doc.textContent()
                assertTrue(
                    "[$name] expected text '$expectedPart' in '$actualText'",
                    actualText.contains(expectedPart),
                )
            }
        }
    }

    @Test
    fun htmlOpenTagFindsHeadAndHtmlIgnoringComments() {
        val commented = "<!-- <head> --><HEAD data-x='1'><body>hi</body>"
        val end = HtmlOpenTag.end("head", commented)
        assertEquals("<!-- <head> --><HEAD data-x='1'>".length, end)
        assertNull(HtmlOpenTag.end("head", "<!-- <head> --><body>hi</body>"))
        // Must match whole tag name only (`<header>` is not `<head>`).
        assertNull(HtmlOpenTag.end("head", "<header>top</header>"))
        assertEquals("<html lang='en'>".length, HtmlOpenTag.end("html", "<html lang='en'><body>"))
    }

    @Test
    fun extractHtmlBlocksDetectsAutoPreviewAndManualFences() {
        val md = """
            ```html preview
            <div>auto</div>
            ```

            ```htm
            <p>manual</p>
            ```

            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        val blocks = MarkdownHtml.extractHtmlBlocks(md)
        assertEquals(2, blocks.size)
        assertEquals(HtmlFenceMode.AUTO, blocks[0].mode)
        assertEquals("<div>auto</div>", blocks[0].source)
        assertEquals(HtmlFenceMode.MANUAL, blocks[1].mode)
        assertEquals("<p>manual</p>", blocks[1].source)
    }

    @Test
    fun validateLinkAllowsSafeUrlsAndRasterDataImagesOnly() {
        assertTrue(MarkdownHtml.validateLink("https://example.org/docs"))
        assertTrue(MarkdownHtml.validateLink("data:image/png;base64,AA=="))
        assertTrue(MarkdownHtml.validateLink("data:image/webp;base64,AA=="))
        assertFalse(MarkdownHtml.validateLink("javascript:alert(1)"))
        assertFalse(MarkdownHtml.validateLink("vbscript:msgbox(1)"))
        assertFalse(MarkdownHtml.validateLink("file:///etc/hosts"))
        assertFalse(MarkdownHtml.validateLink("data:text/html,hi"))
        assertFalse(MarkdownHtml.validateLink("data:image/svg+xml,<svg/>"))
    }

    @Test
    fun pictureSourceElementsAreStrippedWhileFallbackImageStays() {
        val src = "<picture><source media=\"(prefers-color-scheme: dark)\" srcset=\"night.webp\"><img src=\"day.webp\" alt=\"demo\"></picture>"
        val html = MarkdownHtml.renderMarkdownToHtml(src)
        val doc = MiniDom.parse(html)
        assertTrue(doc.querySelectorAll("source, [srcset]").isEmpty())
        assertEquals(1, doc.querySelectorAll("picture img[alt='demo']").size)
        assertFalse(doc.textContent().contains("<source"))
    }
}

/**
 * Minimal HTML fragment DOM + CSS selector matcher used solely to assert the exact selector
 * contracts in `ios/Fixtures/wire-v1/markdown-html.json` and `markdown-notes.json` on pure JVM.
 */
internal class MiniDom(
    val tag: String,
    val attrs: Map<String, String> = emptyMap(),
    val text: String? = null,
    val parent: MiniDom? = null,
) {
    val children = ArrayList<MiniDom>()

    fun textContent(): String {
        if (text != null) return text
        val sb = StringBuilder()
        for (child in children) sb.append(child.textContent())
        return sb.toString()
    }

    fun querySelectorAll(selectorGroup: String): List<MiniDom> {
        val selectors = selectorGroup.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val allElements = ArrayList<MiniDom>()
        fun collect(node: MiniDom) {
            for (child in node.children) {
                if (child.text == null) {
                    allElements.add(child)
                    collect(child)
                }
            }
        }
        collect(this)
        return allElements.filter { el -> selectors.any { matchesDescendantChain(el, it) } }
    }

    private fun matchesDescendantChain(element: MiniDom, selector: String): Boolean {
        val parts = selector.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        if (!matchesCompound(element, parts.last())) return false
        var current = element.parent
        for (idx in parts.lastIndex - 1 downTo 0) {
            val needed = parts[idx]
            while (current != null && current.tag != "#root" && !matchesCompound(current, needed)) {
                current = current.parent
            }
            if (current == null || current.tag == "#root") return false
            current = current.parent
        }
        return true
    }

    private fun matchesCompound(el: MiniDom, compound: String): Boolean {
        var i = 0
        val n = compound.length
        while (i < n) {
            when (compound[i]) {
                '#' -> {
                    val start = i + 1
                    var end = start
                    while (end < n && compound[end] !in ".#[") end++
                    val wantId = compound.substring(start, end)
                    if (el.attrs["id"] != wantId) return false
                    i = end
                }
                '.' -> {
                    val start = i + 1
                    var end = start
                    while (end < n && compound[end] !in ".#[") end++
                    val wantClass = compound.substring(start, end)
                    val classes = el.attrs["class"].orEmpty().split(Regex("""\s+"""))
                    if (wantClass !in classes) return false
                    i = end
                }
                '[' -> {
                    val close = compound.indexOf(']', i + 1)
                    if (close < 0) return false
                    val body = compound.substring(i + 1, close)
                    val eq = body.indexOf('=')
                    if (eq < 0) {
                        if (!el.attrs.containsKey(body.trim())) return false
                    } else {
                        val key = body.substring(0, eq).trim()
                        var value = body.substring(eq + 1).trim()
                        if ((value.startsWith('\'') && value.endsWith('\'')) ||
                            (value.startsWith('"') && value.endsWith('"'))
                        ) {
                            value = value.substring(1, value.length - 1)
                        }
                        if (el.attrs[key] != value) return false
                    }
                    i = close + 1
                }
                else -> {
                    val start = i
                    var end = start
                    while (end < n && compound[end] !in ".#[") end++
                    val wantTag = compound.substring(start, end).lowercase()
                    if (el.tag != wantTag) return false
                    i = end
                }
            }
        }
        return true
    }

    companion object {
        private val voidElements = setOf("br", "hr", "img", "input", "meta", "link", "source")
        private val tokenPattern = Pattern.compile(
            """<(\/?)([a-zA-Z][a-zA-Z0-9-]*)((?:\s+[^<>]*)?)>|([^<]+)""",
        )
        private val attrPattern = Pattern.compile(
            """([a-zA-Z_:][a-zA-Z0-9_.:-]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+)))?""",
        )

        fun parse(html: String): MiniDom {
            val root = MiniDom("#root")
            val stack = ArrayDeque<MiniDom>()
            stack.addLast(root)
            val matcher = tokenPattern.matcher(html)
            while (matcher.find()) {
                val textNode = matcher.group(4)
                if (textNode != null) {
                    stack.last().children.add(
                        MiniDom("#text", text = MarkdownHtml.decodeBasicEntities(textNode), parent = stack.last()),
                    )
                    continue
                }
                val closing = !matcher.group(1).isNullOrEmpty()
                val tag = matcher.group(2).lowercase()
                val attrsRaw = matcher.group(3) ?: ""
                if (closing) {
                    val idx = stack.indexOfLast { it.tag == tag }
                    if (idx > 0) {
                        while (stack.size > idx) stack.removeLast()
                    }
                    continue
                }
                val attrs = LinkedHashMap<String, String>()
                val attrMatcher = attrPattern.matcher(attrsRaw)
                while (attrMatcher.find()) {
                    val key = attrMatcher.group(1).lowercase()
                    if (key == "/") continue
                    val value = attrMatcher.group(2) ?: attrMatcher.group(3) ?: attrMatcher.group(4) ?: ""
                    attrs[key] = MarkdownHtml.decodeBasicEntities(value)
                }
                val node = MiniDom(tag = tag, attrs = attrs, parent = stack.last())
                stack.last().children.add(node)
                if (tag !in voidElements && !attrsRaw.trimEnd().endsWith("/")) {
                    stack.addLast(node)
                }
            }
            return root
        }
    }
}
