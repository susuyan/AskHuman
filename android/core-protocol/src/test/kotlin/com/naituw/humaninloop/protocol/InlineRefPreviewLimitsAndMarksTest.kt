package com.naituw.humaninloop.protocol

import com.naituw.humaninloop.crypto.Bytes
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InlineRefPreviewLimitsAndMarksTest {
    private fun fixturesDir(): File =
        File(System.getProperty("askhuman.fixtures.dir") ?: File("../ios/Fixtures").canonicalPath)

    private fun repoRoot(): File =
        File(System.getProperty("askhuman.repo.root") ?: File("..").canonicalPath)

    @Test
    fun inlineRefKeysMatchFixture100Percent() {
        val file = File(fixturesDir(), "wire-v1/inline_ref_keys.json")
        assertTrue("Missing fixture ${file.absolutePath}", file.exists())
        val fx = AhJson.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
        val cases = fx["cases"]!!.jsonArray
        assertTrue(cases.isNotEmpty())

        for (el in cases) {
            val c = el.jsonObject
            val raw = c["raw"]!!.jsonPrimitive.content
            val normalized = InlineRef.normalize(raw)
            assertNotNull("Expected non-null normalized ref for $raw", normalized)
            assertEquals(raw, c["canonical"]!!.jsonPrimitive.content, normalized!!.canonical)
            assertEquals(raw, c["ref_key"]!!.jsonPrimitive.content, normalized.refKey)
            assertEquals(20, normalized.refKey.length)
            val expectedRange = c["line_range"]
            if (expectedRange == null || expectedRange is JsonNull) {
                assertNull(raw, normalized.lineRange)
            } else {
                val obj = expectedRange.jsonObject
                assertEquals(
                    raw,
                    LineRange(obj["start"]!!.jsonPrimitive.int, obj["end"]!!.jsonPrimitive.int),
                    normalized.lineRange,
                )
            }
        }
    }

    @Test
    fun previewLimitsMatchFixture100Percent() {
        val file = File(fixturesDir(), "preview-limits/cases.json")
        assertTrue("Missing fixture ${file.absolutePath}", file.exists())
        val fx = AhJson.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject

        val limits = fx["limits"]!!.jsonObject
        assertEquals(limits["sourceBytes"]!!.jsonPrimitive.int, PreviewLimits.SOURCE_BYTES)
        assertEquals(limits["sourceLines"]!!.jsonPrimitive.int, PreviewLimits.SOURCE_LINES)
        assertEquals(limits["renderBytes"]!!.jsonPrimitive.int, PreviewLimits.RENDER_BYTES)
        assertEquals(limits["renderLines"]!!.jsonPrimitive.int, PreviewLimits.RENDER_LINES)
        assertEquals(limits["diffLineBytes"]!!.jsonPrimitive.int, PreviewLimits.DIFF_LINE_BYTES)
        assertEquals(limits["htmlElements"]!!.jsonPrimitive.int, PreviewLimits.HTML_ELEMENTS)

        for (el in fx["decide"]!!.jsonArray) {
            val c = el.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val kind = PreviewLimits.Kind.fromWireName(c["kind"]!!.jsonPrimitive.content)!!
            val expected = PreviewLimits.Tier.fromWireName(c["tier"]!!.jsonPrimitive.content)!!
            val measure = PreviewLimits.Measure(
                bytes = c["bytes"]!!.jsonPrimitive.int,
                lines = c["lines"]!!.jsonPrimitive.int,
                elements = c["elements"]!!.jsonPrimitive.int,
                longestLine = c["longestLine"]!!.jsonPrimitive.int,
            )
            assertEquals(name, expected, PreviewLimits.decide(kind, measure))
        }

        for (el in fx["measure"]!!.jsonArray) {
            val c = el.jsonObject
            val name = c["name"]!!.jsonPrimitive.content
            val bytes = c["text"]!!.jsonPrimitive.content.toByteArray(Charsets.UTF_8)
            assertEquals("$name lines", c["lines"]!!.jsonPrimitive.int, PreviewLimits.countLines(bytes))
            assertEquals("$name elements", c["elements"]!!.jsonPrimitive.int, PreviewLimits.countElements(bytes))
            assertEquals("$name longestLine", c["longestLine"]!!.jsonPrimitive.int, PreviewLimits.longestLine(bytes))
        }

        // PreviewText BOM stripping and <pre> escaping with highlight.
        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "a < b & c\nline2".toByteArray()
        val outcome = PreviewText.outcome(withBom, PreviewLimits.Kind.TEXT)
        assertTrue(outcome is PreviewText.Outcome.Text)
        assertEquals("a < b & c\nline2", (outcome as PreviewText.Outcome.Text).text)
        assertEquals(PreviewLimits.Tier.SOURCE, outcome.tier)
        assertEquals(
            "a &lt; b &amp; c\n<mark>line2</mark>",
            PreviewText.escapedForPre("a < b & c\nline2", LineRange(2, 2)),
        )
    }

    @Test
    fun sessionMarkRulesMatchFixture100Percent() {
        val file = File(repoRoot(), "src/lib/sessionMarkCases.json")
        assertTrue("Missing fixture ${file.absolutePath}", file.exists())
        val fx = AhJson.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject

        for (el in fx["glyph"]!!.jsonArray) {
            val c = el.jsonObject
            val input = c["input"]!!.jsonPrimitive.content
            val expectEl = c["expect"]
            val expect = if (expectEl == null || expectEl is JsonNull) null else expectEl.jsonPrimitive.content
            assertEquals("glyph('$input')", expect, SessionMarkRules.normalizeGlyph(input))
        }

        for (el in fx["label"]!!.jsonArray) {
            val c = el.jsonObject
            val input = c["input"]!!.jsonPrimitive.content
            val expectEl = c["expect"]
            val expect = if (expectEl == null || expectEl is JsonNull) null else expectEl.jsonPrimitive.content
            assertEquals("label('$input')", expect, SessionMarkRules.normalizeLabel(input))
        }

        // Draft and MarkBook behavior.
        assertEquals("i:circle", SessionMarkRules.draftGlyph("", ""))
        assertEquals("F", SessionMarkRules.draftGlyph("", "frontend"))
        assertEquals("i:star", SessionMarkRules.draftGlyph("i:star", "frontend"))

        val book = MarkBook().withMacEntries(
            "m1",
            listOf(
                MarkEntry("claude:1", "F", "red", "FE", 100),
                MarkEntry("claude:2", "F", "red", "FE", 200),
                MarkEntry("codex:3", "i:bug", "orange", "Fix", 300),
            ),
        )
        assertEquals("gold", book.nextFreeColor("m1"))
        val common = book.commonMarks("m1")
        assertEquals(listOf(MarkView("F", "red", "FE"), MarkView("i:bug", "orange", "Fix")), common)
    }

    @Test
    fun deviceIconHtmlOpenTagHtmlPageLookAndHtmlBlockManifest() {
        assertEquals(12, DeviceIcon.entries.size)
        assertEquals(DeviceIcon.MAC_MINI, DeviceIcon.fromWireValue("  MAC-MINI "))
        assertEquals(DeviceIcon.ANDROID, DeviceIcon.fromWireValue("android"))
        assertEquals(DeviceIcon.ANDROID_TABLET, DeviceIcon.fromWireValue("  ANDROID-TABLET "))
        assertNull(DeviceIcon.fromWireValue("future-device"))
        assertEquals(DeviceIcon.IPHONE, DeviceIcon.effective(null, "iphone"))
        assertEquals(DeviceIcon.ANDROID, DeviceIcon.effective(null, "android"))
        assertEquals(DeviceIcon.ANDROID_TABLET, DeviceIcon.effective("android-tablet", "android"))
        assertEquals(DeviceIcon.MACBOOK, DeviceIcon.effective("macbook", "imac"))
        assertEquals(DeviceIcon.IMAC, DeviceIcon.effective("unknown", "unknown"))

        // Hello.platform is omitted when null and preserved when set.
        val legacyHello = Hello(nonce = "n1", appVer = "1.0", deviceName = "Phone")
        val legacyObj = AhJson.encodeToJsonElement(Hello.serializer(), legacyHello).jsonObject
        assertNull(legacyObj["platform"])
        assertEquals(legacyHello, AhJson.decodeFromJsonElement(Hello.serializer(), legacyObj))

        val androidHello = Hello(
            nonce = "n2",
            appVer = "1.0",
            deviceName = "Pixel",
            deviceIcon = DeviceIcon.ANDROID.wireValue,
            platform = "android",
        )
        val androidObj = AhJson.encodeToJsonElement(Hello.serializer(), androidHello).jsonObject
        assertEquals("android", androidObj["platform"]?.jsonPrimitive?.content)
        assertEquals("android", androidObj["deviceIcon"]?.jsonPrimitive?.content)
        assertEquals(androidHello, AhJson.decodeFromJsonElement(Hello.serializer(), androidObj))

        // HtmlOpenTag skips comments and matches whole tag names case-insensitively.
        val html = "<!-- <head> --><HTML lang=\"en\"><HEAD><title>x</title></HEAD><body>hi</body></HTML>"
        val headEnd = HtmlOpenTag.end("head", html)
        assertNotNull(headEnd)
        assertEquals("<title>", html.substring(headEnd!!, headEnd + 7))
        assertNull(HtmlOpenTag.end("head", "<header>nope</header>"))

        // HtmlPageLook declarations validation, palette order, and wrapping parity.
        assertTrue(HtmlPageLook.isPlainDeclarations("--background: #fff; --foreground: #000;"))
        assertTrue(HtmlPageLook.isPlainDeclarations("\u00e9".repeat(8192)))
        assertFalse(HtmlPageLook.isPlainDeclarations("\u00e9".repeat(8192) + "x"))
        assertFalse(HtmlPageLook.isPlainDeclarations("</style><script>alert(1)</script>"))
        assertFalse(HtmlPageLook.isPlainDeclarations("/* comment */"))

        val expectedProps = listOf(
            "--ah-bg", "--ah-surface", "--ah-text", "--ah-muted", "--ah-border", "--ah-accent",
            "--background", "--foreground", "--card", "--card-foreground", "--popover", "--popover-foreground",
            "--primary", "--primary-foreground", "--secondary", "--secondary-foreground", "--muted", "--muted-foreground",
            "--accent", "--accent-foreground", "--destructive", "--border", "--input", "--ring",
            "--blue", "--orange", "--green", "--red", "--purple", "--yellow",
            "--viz-series-1", "--viz-series-2", "--viz-series-3", "--viz-series-4", "--viz-series-5", "--viz-series-6",
            "--link", "--font-sans", "--font-mono", "--font-size-base", "--radius", "--radius-sm", "--radius-lg",
        )
        for (dark in listOf(false, true)) {
            val css = HtmlPageLook.Paper.css(dark = dark, padding = "16px", fontSize = 19.5)
            val root = css.removePrefix(":where(:root){").substringBefore("}")
            val props = root.split(";").map { it.trim() }.filter { it.isNotEmpty() }.map { it.substringBefore(":") }
            assertEquals(expectedProps, props)
            assertTrue(css.contains("--font-size-base: 19.5px;"))
        }
        for (badSize in listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 17.0)) {
            assertTrue(HtmlPageLook.tokenDeclarations(dark = false, fontSize = badSize).contains("--font-size-base: 17px;"))
        }

        val themed = HtmlPageLook.asked(mapOf("preview" to "auto", "tokens" to "--background:#111;", "dark" to true))
        assertTrue(themed is HtmlPageLook.Themed)
        val wrapped = HtmlPageLook.wrapDocument("<p>Hello</p>", dark = false, look = themed, padding = "16px", csp = "default-src 'none'")
        assertTrue(wrapped.contains("data-theme=\"dark\""))
        assertTrue(wrapped.contains("Content-Security-Policy"))

        // Quick reply bounds match Mac daemon config.
        assertEquals(10, Wire.QUICK_REPLIES_MAX)
        assertEquals(200, Wire.QUICK_REPLY_MAX_CHARS)

        // HtmlBlock manifest binary parsing ([u32 BE size, 32B sha256]).
        val h1 = Bytes.sha256("a".toByteArray())
        val h2 = Bytes.sha256("b".toByteArray())
        val manifest = ByteArray(72)
        // Block 0: 4096 bytes
        manifest[2] = 0x10
        manifest[3] = 0x00
        System.arraycopy(h1, 0, manifest, 4, 32)
        // Block 1 (last): 512 bytes (allowed < 4096 because it is the last block)
        manifest[38] = 0x02
        manifest[39] = 0x00
        System.arraycopy(h2, 0, manifest, 40, 32)
        val blocks = HtmlBlock.parseManifest(manifest)
        assertEquals(2, blocks.size)
        assertEquals(0, blocks[0].start)
        assertEquals(4096, blocks[0].endExclusive)
        assertEquals(4096, blocks[1].start)
        assertEquals(4608, blocks[1].endExclusive)
    }
}
