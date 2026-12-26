package com.naituw.humaninloop.design

import androidx.compose.ui.graphics.Color
import com.naituw.humaninloop.design.markdown.NativeMarkdownFindState
import com.naituw.humaninloop.design.markdown.buildInlineAnnotatedString
import com.naituw.humaninloop.design.markdown.countNativeMarkdownMatches
import com.naituw.humaninloop.markdown.InlineRun
import com.naituw.humaninloop.markdown.InlineStyle
import com.naituw.humaninloop.markdown.InlineText
import com.naituw.humaninloop.markdown.MarkdownParser
import com.naituw.humaninloop.protocol.DeviceIcon
import java.io.File
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave1BComponentsTest {

    @Test
    fun deviceIconRegistryCoversAll12DeviceIconsWithDistinctVectors() {
        assertEquals(12, DeviceIcon.entries.size)
        assertEquals(12, DeviceIconRegistry.all.size)

        val seen = mutableSetOf<Any>()
        for ((deviceIcon, vector) in DeviceIconRegistry.all) {
            assertTrue("Expected distinct icon for $deviceIcon", seen.add(vector))
            assertEquals(vector, DeviceIconRegistry.iconFor(deviceIcon))
            assertEquals(vector, DeviceIconRegistry.iconForWireValue(deviceIcon.wireValue))
        }

        assertEquals(
            DeviceIconRegistry.iconFor(DeviceIcon.ANDROID),
            DeviceIconRegistry.iconForWireValue("android"),
        )
        assertEquals(
            DeviceIconRegistry.iconFor(DeviceIcon.ANDROID_TABLET),
            DeviceIconRegistry.iconForWireValue("android-tablet"),
        )
        assertEquals(
            DeviceIconRegistry.iconFor(DeviceIcon.MACBOOK),
            DeviceIconRegistry.iconForWireValue("  MACBOOK  "),
        )
        assertEquals(
            DeviceIconRegistry.iconFor(DeviceIcon.IMAC),
            DeviceIconRegistry.iconForWireValue("future-device"),
        )
    }

    @Test
    fun arrivalMotionPhysicsMatchesIosFixtureEveryFrame() {
        val fixturesDir = System.getProperty("askhuman.fixtures.dir")
            ?: error("System property askhuman.fixtures.dir must be set by Gradle test task")
        val fixtureFile = File(fixturesDir, "arrival-motion.json")
        assertTrue("Missing fixture: ${fixtureFile.absolutePath}", fixtureFile.isFile)
        val raw = fixtureFile.readText()

        // Parse each JSON sample object without requiring an extra JSON parser dependency in test scope.
        val entryPattern = Pattern.compile(
            """\{\s*"elapsed"\s*:\s*([^,\s]+)\s*,\s*"origin"\s*:\s*\{\s*"x"\s*:\s*([^,\s]+)\s*,\s*"y"\s*:\s*([^}\s]+)\s*\}\s*,\s*"target"\s*:\s*\{\s*"x"\s*:\s*([^,\s]+)\s*,\s*"y"\s*:\s*([^}\s]+)\s*\}\s*,\s*"frame"\s*:\s*\{\s*"x"\s*:\s*([^,\s]+)\s*,\s*"y"\s*:\s*([^,\s]+)\s*,\s*"scale"\s*:\s*([^,\s]+)\s*,\s*"stretchX"\s*:\s*([^,\s]+)\s*,\s*"stretchY"\s*:\s*([^,\s]+)\s*,\s*"opacity"\s*:\s*([^,\s]+)\s*,\s*"angle"\s*:\s*([^,\s]+)\s*,\s*"morph"\s*:\s*([^,\s]+)\s*,\s*"plateOpacity"\s*:\s*([^,\s]+)\s*,\s*"haloOpacity"\s*:\s*([^,\s]+)\s*,\s*"done"\s*:\s*(true|false)\s*\}\s*\}""",
        )
        val matcher = entryPattern.matcher(raw)
        var verified = 0
        while (matcher.find()) {
            val elapsed = matcher.group(1)!!.toDouble()
            val origin = ArrivalMotionPhysics.Point(matcher.group(2)!!.toDouble(), matcher.group(3)!!.toDouble())
            val target = ArrivalMotionPhysics.Point(matcher.group(4)!!.toDouble(), matcher.group(5)!!.toDouble())
            val actual = ArrivalMotionPhysics.frame(elapsed, origin, target)

            val eps = 1e-9
            assertEquals("x @ $elapsed", matcher.group(6)!!.toDouble(), actual.x, eps)
            assertEquals("y @ $elapsed", matcher.group(7)!!.toDouble(), actual.y, eps)
            assertEquals("scale @ $elapsed", matcher.group(8)!!.toDouble(), actual.scale, eps)
            assertEquals("stretchX @ $elapsed", matcher.group(9)!!.toDouble(), actual.stretchX, eps)
            assertEquals("stretchY @ $elapsed", matcher.group(10)!!.toDouble(), actual.stretchY, eps)
            assertEquals("opacity @ $elapsed", matcher.group(11)!!.toDouble(), actual.opacity, eps)
            assertEquals("angle @ $elapsed", matcher.group(12)!!.toDouble(), actual.angle, eps)
            assertEquals("morph @ $elapsed", matcher.group(13)!!.toDouble(), actual.morph, eps)
            assertEquals("plateOpacity @ $elapsed", matcher.group(14)!!.toDouble(), actual.plateOpacity, eps)
            assertEquals("haloOpacity @ $elapsed", matcher.group(15)!!.toDouble(), actual.haloOpacity, eps)
            assertEquals("done @ $elapsed", matcher.group(16)!!.toBooleanStrict(), actual.done)
            verified++
        }
        assertTrue("Expected at least 50 frames in arrival-motion.json, parsed $verified", verified >= 50)
    }

    @Test
    fun nativeMarkdownFindMatchesCountsAcrossAllBlockTypes() {
        val md = """
            # Alpha heading
            
            Paragraph with **alpha** and [todo item](askhuman://todo/t1).
            
            - [x] alpha task
            - [ ] other item
            
            > Quoted alpha line
            
            ```kotlin
            val alpha = "alpha"
            ```
            
            | Col | Val |
            | --- | --- |
            | alpha | beta |
            
            ![alpha diagram](img.png)
            
            ---
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        val totalCaseInsensitive = countNativeMarkdownMatches(blocks, query = "alpha", caseSensitive = false)
        // Heading(1) + Paragraph(1) + Task(1) + Quote(1) + Code(2) + Table(1) + Image alt(1) = 8
        assertEquals(8, totalCaseInsensitive)

        val totalCaseSensitive = countNativeMarkdownMatches(blocks, query = "Alpha", caseSensitive = true)
        assertEquals(1, totalCaseSensitive)
    }

    @Test
    fun buildInlineAnnotatedStringRoutesLinksTodosRefusedSchemesAndHighlights() {
        val inline = InlineText(
            runs = listOf(
                InlineRun("See "),
                InlineRun("docs", InlineStyle(link = "https://example.com/docs")),
                InlineRun(" and "),
                InlineRun("Fix bug", InlineStyle(link = "askhuman://todo/t_42", todoRefId = "t_42")),
                InlineRun(" and "),
                InlineRun("unsafe", InlineStyle(link = "javascript:alert(1)")),
                InlineRun(" end"),
            ),
        )
        val rendered = buildInlineAnnotatedString(
            inlineText = inline,
            colors = AskHumanLightColors,
            findState = NativeMarkdownFindState(query = "and", caseSensitive = false, activeMatchIndex = 1),
            matchStartOffset = 0,
            onTodoClick = {},
            onLinkClick = {},
        )

        val links = rendered.getLinkAnnotations(0, rendered.length)
        assertEquals(2, links.size)
        assertEquals("link:https://example.com/docs", (links[0].item as androidx.compose.ui.text.LinkAnnotation.Clickable).tag)
        assertEquals("todo:t_42", (links[1].item as androidx.compose.ui.text.LinkAnnotation.Clickable).tag)

        // Two "and" matches: index 0 uses findMatch, index 1 uses findActive.
        val highlightSpans = rendered.spanStyles.filter {
            it.item.background == AskHumanLightColors.findMatch || it.item.background == AskHumanLightColors.findActive
        }
        assertEquals(2, highlightSpans.size)
        assertEquals(AskHumanLightColors.findMatch, highlightSpans[0].item.background)
        assertEquals(AskHumanLightColors.findActive, highlightSpans[1].item.background)
    }

    @Test
    fun linkPromptTargetAppliesLinkPolicyRules() {
        val web = linkPromptTargetFor("https://example.com/path?q=1")
        assertTrue(web is LinkPromptTarget.Browser)
        assertEquals("example.com", (web as LinkPromptTarget.Browser).host)

        val app = linkPromptTargetFor("slack://channel?id=C123")
        assertTrue(app is LinkPromptTarget.ExternalApp)
        assertEquals("slack://channel?id=C123", app?.url)

        assertNull(linkPromptTargetFor("askhuman://todo/abc123"))
        assertNull(linkPromptTargetFor("mailto:dev@example.invalid"))
        assertNull(linkPromptTargetFor("tel:+15550100"))
        assertNull(linkPromptTargetFor("javascript:alert(1)"))
        assertNull(linkPromptTargetFor("vbscript:msgbox(1)"))
        assertNull(linkPromptTargetFor("file:///etc/hosts"))
        assertNull(linkPromptTargetFor("data:text/html,hi"))
        assertNull(linkPromptTargetFor("not a url"))
    }
}
