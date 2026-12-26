package com.naituw.humaninloop.webview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebLinkPolicyTest {

    @Test
    fun `classifies valid todo refs case-insensitively and rejects malformed ids`() {
        assertEquals(WebLinkTarget.Todo("abc_123-XYZ"), WebLinkPolicy.classify("askhuman://todo/abc_123-XYZ"))
        assertEquals(WebLinkTarget.Todo("Task-9"), WebLinkPolicy.classify("ASKHUMAN://TODO/Task-9"))
        assertEquals(WebLinkTarget.Todo("a".repeat(64)), WebLinkPolicy.classify("askhuman://todo/${"a".repeat(64)}"))

        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("askhuman://todo/"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("askhuman://todo/${"a".repeat(65)}"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("askhuman://todo/bad/path"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("askhuman://todo/bad?x=1"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("askhuman://other/123"))
        assertNull(WebLinkPolicy.todoIdOrNull("https://example.com"))
    }

    @Test
    fun `classifies external browser, system, custom app, and blocked schemes`() {
        assertEquals(
            WebLinkTarget.ExternalBrowser("https://example.com/docs?q=1", "example.com"),
            WebLinkPolicy.classify("https://example.com/docs?q=1"),
        )
        assertEquals(
            WebLinkTarget.ExternalBrowser("http://192.0.2.1:8080/test", "192.0.2.1"),
            WebLinkPolicy.classify("http://192.0.2.1:8080/test"),
        )
        assertEquals(WebLinkTarget.System("mailto:dev@example.invalid"), WebLinkPolicy.classify("mailto:dev@example.invalid"))
        assertEquals(WebLinkTarget.System("tel:+15550100"), WebLinkPolicy.classify("tel:+15550100"))
        assertEquals(WebLinkTarget.ExternalApp("slack://open"), WebLinkPolicy.classify("slack://open"))

        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("javascript:alert(1)"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("vbscript:msgbox(1)"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("file:///Users/me/secret.txt"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("data:text/html,<h1>x</h1>"))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("   "))
        assertEquals(WebLinkTarget.Ignored, WebLinkPolicy.classify("relative/path.md"))
    }
}
