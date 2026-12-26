package com.naituw.humaninloop.webview

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HtmlPageLookTest {

    @Test
    fun `HtmlOpenTag finds head and html tags ignoring comments and prefix collisions`() {
        val html = "<!-- <head>commented</head> --><header>h</header><HEAD data-x=\"1\"><body>hi</body>"
        val end = HtmlOpenTag.endIndexOf("head", html)
        assertEquals(html.indexOf("<body>"), end)

        assertNull(HtmlOpenTag.endIndexOf("head", "<header>no head here</header>"))
        assertNull(HtmlOpenTag.endIndexOf("head", "<head unclosed"))
        assertNull(HtmlOpenTag.endIndexOf("", "<head></head>"))
    }

    @Test
    fun `isPlainDeclarations rejects injection characters and oversized payloads`() {
        assertTrue(HtmlPageLook.isPlainDeclarations("--background: #fff; --foreground: #111;"))
        assertFalse(HtmlPageLook.isPlainDeclarations(""))
        assertFalse(HtmlPageLook.isPlainDeclarations("--a: 1;</style><script>alert(1)</script>"))
        assertFalse(HtmlPageLook.isPlainDeclarations("--a: 1; } body { color: red;"))
        assertFalse(HtmlPageLook.isPlainDeclarations("--a: /* comment */ 1;"))
        assertFalse(HtmlPageLook.isPlainDeclarations("--a: \\003c;"))
        assertFalse(HtmlPageLook.isPlainDeclarations("a".repeat(16_385)))
    }

    @Test
    fun `tokenDeclarations emits all 35+ theme tokens for light and dark`() {
        val expectedVars = listOf(
            "--background:", "--foreground:", "--card:", "--card-foreground:",
            "--popover:", "--popover-foreground:", "--primary:", "--primary-foreground:",
            "--secondary:", "--secondary-foreground:", "--muted:", "--muted-foreground:",
            "--accent:", "--accent-foreground:", "--destructive:", "--border:",
            "--input:", "--ring:", "--blue:", "--orange:", "--green:", "--red:",
            "--purple:", "--yellow:", "--viz-series-1:", "--viz-series-2:",
            "--viz-series-3:", "--viz-series-4:", "--viz-series-5:", "--viz-series-6:",
            "--link:", "--font-sans:", "--font-mono:", "--font-size-base:",
            "--radius:", "--radius-sm:", "--radius-lg:",
        )

        val light = HtmlPageLook.tokenDeclarations(dark = false, fontSizePx = 17.0)
        val dark = HtmlPageLook.tokenDeclarations(dark = true, fontSizePx = 19.5)

        for (token in expectedVars) {
            assertTrue("Light tokens missing $token", light.contains(token))
            assertTrue("Dark tokens missing $token", dark.contains(token))
        }
        assertTrue(light.contains("--background: #ffffff"))
        assertTrue(dark.contains("--background: #1c1c1e"))
        assertTrue(light.contains("--purple: #af52de"))
        assertTrue(dark.contains("--purple: #bf5af2"))
        assertTrue(light.contains("--font-size-base: 17px"))
        assertTrue(dark.contains("--font-size-base: 19.5px"))
    }

    @Test
    fun `fromExpandJson returns Themed only for safe auto previews`() {
        val valid = JSONObject(
            mapOf(
                "preview" to "auto",
                "dark" to true,
                "tokens" to "--background: #1c1c1e; --foreground: #dedee2;",
            ),
        )
        assertEquals(
            HtmlPageLook.Themed("--background: #1c1c1e; --foreground: #dedee2;", dark = true),
            HtmlPageLook.fromExpandJson(valid),
        )

        val manual = JSONObject(mapOf("preview" to "manual", "dark" to true, "tokens" to "--a: 1;"))
        assertEquals(HtmlPageLook.Paper, HtmlPageLook.fromExpandJson(manual))

        val malicious = JSONObject(
            mapOf("preview" to "auto", "dark" to false, "tokens" to "</style><script>alert(1)</script>"),
        )
        assertEquals(HtmlPageLook.Paper, HtmlPageLook.fromExpandJson(malicious))
    }

    @Test
    fun `wrapDocument injects CSP and theme correctly for Paper and Themed`() {
        val fragment = "<div>Hello</div>"
        val paperDoc = HtmlPageLook.wrapDocument(
            source = fragment,
            dark = false,
            look = HtmlPageLook.Paper,
            padding = "16px",
        )
        assertTrue(paperDoc.contains("Content-Security-Policy"))
        assertTrue(paperDoc.contains(HtmlPageLook.OFFLINE_CSP))
        assertFalse(paperDoc.contains("<meta name=\"color-scheme\""))
        assertTrue(paperDoc.contains("--viz-series-1"))
        assertTrue(paperDoc.contains("<div>Hello</div>"))

        val themed = HtmlPageLook.Themed(tokens = "--background: #1c1c1e; --foreground: #dedee2;", dark = true)
        val themedDoc = HtmlPageLook.wrapDocument(
            source = "<!doctype html><html><head><title>T</title></head><body><p>Hi</p></body></html>",
            dark = false, // Themed look pins dark = true regardless of host scheme
            look = themed,
            padding = "16px",
        )
        assertTrue(themedDoc.contains("<meta name=\"color-scheme\" content=\"dark\">"))
        assertTrue(themedDoc.contains("setAttribute(\"data-theme\",\"dark\")"))
        assertTrue(themedDoc.indexOf("Content-Security-Policy") < themedDoc.indexOf("<title>T</title>"))
    }
}
