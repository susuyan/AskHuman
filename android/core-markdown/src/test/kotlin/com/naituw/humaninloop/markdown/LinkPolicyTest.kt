package com.naituw.humaninloop.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkPolicyTest {
    @Test
    fun webAddressesOpenInBrowser() {
        assertEquals(LinkAction.Browser, LinkPolicy.action("https://example.com/docs"))
        assertEquals(LinkAction.Browser, LinkPolicy.action("http://example.com"))
        assertEquals(LinkAction.Browser, LinkPolicy.action("HTTPS://Example.com"))
    }

    @Test
    fun mailAndPhoneLinksGoStraightToSystem() {
        assertEquals(LinkAction.System, LinkPolicy.action("mailto:hi@example.com"))
        assertEquals(LinkAction.System, LinkPolicy.action("tel:+8613800000000"))
        assertEquals(LinkAction.System, LinkPolicy.action("TEL:123"))
    }

    @Test
    fun anyNonRefusedCustomSchemeLeadsToApp() {
        val links = listOf(
            "myapp://debug/panel?id=42",
            "shortcuts://run-shortcut?name=Build",
            "maps://?q=AskHuman",
            "sms:123",
            "x-apple-reminderkit://",
            "cursor://file/Users/me/a.swift:12",
            "obsidian://open?vault=Notes",
            "ahdemo-unclaimed://open/panel?id=42&name=%E4%B8%AD%E6%96%87",
            "MYAPP://Upper",
            "myapp:",
            "a+b.c-d://x",
        )
        for (link in links) {
            assertEquals(link, LinkAction.App, LinkPolicy.action(link))
        }
    }

    @Test
    fun refusedSchemesAreIgnored() {
        val links = listOf(
            "javascript:alert(1)",
            "JavaScript:alert(1)",
            "vbscript:x",
            "file:///etc/hosts",
            "data:text/html,hi",
        )
        for (link in links) {
            assertEquals(link, LinkAction.Ignore, LinkPolicy.action(link))
        }
    }

    @Test
    fun linksWithoutSchemeAreIgnored() {
        assertEquals(LinkAction.Ignore, LinkPolicy.action("docs/readme.md"))
        assertEquals(LinkAction.Ignore, LinkPolicy.action("#section"))
        assertEquals(LinkAction.Ignore, LinkPolicy.action("/absolute/path"))
        assertEquals(LinkAction.Ignore, LinkPolicy.action(""))
    }

    @Test
    fun todoLinksOpenInAppAndMalformedTodoLinksStayInert() {
        assertEquals(
            LinkAction.Todo("a1b2c3d4-0000-4000-8000-000000000001"),
            LinkPolicy.action("askhuman://todo/a1b2c3d4-0000-4000-8000-000000000001"),
        )
        assertEquals(LinkAction.Todo("Abc_1-2"), LinkPolicy.action("ASKHUMAN://TODO/Abc_1-2"))

        for (bad in listOf(
            "askhuman://todo/",
            "askhuman://todo/a%20b",
            "askhuman://todo/a/b",
            "askhuman://todo/" + "a".repeat(65),
        )) {
            assertEquals(bad, LinkAction.Ignore, LinkPolicy.action(bad))
        }

        assertNull(TodoRef.idOfHref("askhuman://other/abc"))
        assertEquals(LinkAction.App, LinkPolicy.action("askhuman://other/abc"))
        assertEquals("abc", TodoRef.idOf(java.net.URI.create("askhuman://todo/abc")))
        assertEquals(LinkAction.Browser, LinkPolicy.action(java.net.URI.create("https://example.org")))
    }

    @Test
    fun nativeParserKeepsEverySchemePolicyCanFollow() {
        val blocks = MarkdownParser.parse(
            "[a](myapp://debug/panel?id=42) [b](maps://?q=x) [c](https://example.com) [d](mailto:a@b.c)",
        )
        val para = blocks.first() as MarkdownBlock.Paragraph
        val links = para.text.runs.mapNotNull { it.style.link }
        assertEquals(
            listOf("myapp://debug/panel?id=42", "maps://?q=x", "https://example.com", "mailto:a@b.c"),
            links,
        )
        assertTrue(links.all { LinkPolicy.action(it) != LinkAction.Ignore })
    }
}
