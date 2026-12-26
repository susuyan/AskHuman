package com.naituw.humaninloop.design

import androidx.compose.ui.graphics.Color
import com.naituw.humaninloop.protocol.SessionMarkVocab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignSystemTest {

    @Test
    fun markIconRegistryCoversAll24VocabIconsWithDistinctDrawables() {
        assertEquals(24, SessionMarkVocab.icons.size)
        assertEquals(24, MarkIconRegistry.allIcons.size)

        val seenDrawables = mutableSetOf<Int>()
        for ((name, resId) in MarkIconRegistry.allIcons) {
            assertTrue("Drawable ID for $name must be non-zero", resId != 0)
            assertTrue("Duplicate drawable resource for $name", seenDrawables.add(resId))
            assertEquals(resId, MarkIconRegistry.drawableForIcon(name))
        }

        // Unknown future icons from a newer Mac fall back to the circle icon.
        assertEquals(R.drawable.ic_mark_circle, MarkIconRegistry.drawableForIcon("future_unknown_icon"))
    }

    @Test
    fun markIconRegistryCoversAll10EqualLuminanceColorsAndFallback() {
        assertEquals(10, SessionMarkVocab.colors.size)
        assertEquals(10, MarkIconRegistry.allColors.size)

        assertEquals(Color(0xFFDD313D), MarkIconRegistry.colorOf("red"))
        assertEquals(Color(0xFF178479), MarkIconRegistry.colorOf("teal"))
        assertEquals(Color(0xFF1E75D8), MarkIconRegistry.colorOf("blue"))
        assertEquals(Color(0xFF6A7787), MarkIconRegistry.colorOf("slate"))
        assertEquals(MarkIconRegistry.colorOf("slate"), MarkIconRegistry.colorOf("unknown_color_id"))
    }

    @Test
    fun markGlyphHelpersDistinguishIconsFromTextGlyphs() {
        assertTrue(MarkIconRegistry.isIconGlyph("icon:rocket"))
        assertEquals("rocket", MarkIconRegistry.iconNameOf("icon:rocket"))
        assertEquals("icon:star", MarkIconRegistry.iconGlyph("star"))

        assertTrue(MarkIconRegistry.isIconGlyph("i:rocket"))
        assertEquals("rocket", MarkIconRegistry.iconNameOf("i:rocket"))
        assertEquals("i:star", MarkIconRegistry.wireIconGlyph("star"))

        // Verify both `i:` (wire protocol) and `icon:` prefixes resolve every one of the 24 icons identically.
        for (name in SessionMarkVocab.icons) {
            val wireGlyph = "i:$name"
            val legacyGlyph = "icon:$name"
            assertTrue("Expected wire glyph $wireGlyph to be recognized as icon", MarkIconRegistry.isIconGlyph(wireGlyph))
            assertTrue("Expected legacy glyph $legacyGlyph to be recognized as icon", MarkIconRegistry.isIconGlyph(legacyGlyph))
            assertEquals(name, MarkIconRegistry.iconNameOf(wireGlyph))
            assertEquals(name, MarkIconRegistry.iconNameOf(legacyGlyph))
            val expectedDrawable = MarkIconRegistry.drawableForIcon(name)
            assertEquals(expectedDrawable, MarkIconRegistry.drawableForIcon(MarkIconRegistry.iconNameOf(wireGlyph)))
            assertEquals(expectedDrawable, MarkIconRegistry.drawableForIcon(MarkIconRegistry.iconNameOf(legacyGlyph)))
        }

        assertFalse(MarkIconRegistry.isIconGlyph("A"))
        assertEquals("", MarkIconRegistry.iconNameOf("A"))
    }

    @Test
    fun agentBrandStylesResolveAll7AgentsAndPorcelainFallback() {
        assertEquals(7, AgentBrandStyles.knownKinds.size)
        val logos = mutableSetOf<Int>()
        for (kind in AgentBrandStyles.knownKinds) {
            assertTrue(AgentBrandStyles.isKnownAgent(kind))
            assertTrue(AgentBrandStyles.isKnownAgent("  ${kind.uppercase()}  "))
            val style = AgentBrandStyles.styleFor(kind)
            assertNotNull("Expected vector logo for $kind", style.logoRes)
            assertTrue("Logo drawable for $kind must be distinct", logos.add(style.logoRes!!))
        }

        val codex = AgentBrandStyles.styleFor("codex")
        assertTrue(codex.tintsLogo)
        assertNotNull(codex.logoGradientBrush)
        assertEquals(0.68f, codex.markScale, 0.001f)

        val pi = AgentBrandStyles.styleFor("pi")
        assertFalse(pi.tintsLogo)
        assertEquals(0.48f, pi.markScale, 0.001f)

        val antigravity = AgentBrandStyles.styleFor("antigravity")
        assertFalse(antigravity.tintsLogo)
        assertEquals(0.62f, antigravity.markScale, 0.001f)

        val fallback = AgentBrandStyles.styleFor("custom-script")
        assertFalse(AgentBrandStyles.isKnownAgent("custom-script"))
        assertNull(fallback.logoRes)
        assertEquals(0.64f, fallback.markScale, 0.001f)
    }

    @Test
    fun themeTokensAndColorMixingMatchIosPalette() {
        assertEquals(Color(0xFF0A7AFA), AskHumanLightColors.accent)
        assertEquals(Color(0xFF388FFF), AskHumanDarkColors.accent)
        assertEquals(Color(0xFF007387), AskHumanLightColors.awayOnWhite)
        assertNotEquals(AskHumanLightColors.attentionOrange, AskHumanLightColors.awayTint)
        assertFalse(AskHumanLightColors.isDark)
        assertTrue(AskHumanDarkColors.isDark)

        val halfGray = Color.Black.mixedWith(Color.White, 0.5f)
        // Compose packs sRGB channels into 8-bit integers (1/255 ~= 0.00392).
        assertEquals(0.5f, halfGray.red, 0.005f)
        assertEquals(0.5f, halfGray.green, 0.005f)
        assertEquals(0.5f, halfGray.blue, 0.005f)
    }

    @Test
    fun adaptiveSplitLayoutRespectsWidthAndAccessibilityFontScale() {
        assertEquals(AdaptiveLayoutMode.Stack, computeAdaptiveLayoutMode(widthDp = 390f, fontScale = 1.0f))
        assertEquals(AdaptiveLayoutMode.Stack, computeAdaptiveLayoutMode(widthDp = 599f, fontScale = 1.0f))
        assertEquals(AdaptiveLayoutMode.NarrowOverlay, computeAdaptiveLayoutMode(widthDp = 600f, fontScale = 1.0f))
        assertEquals(AdaptiveLayoutMode.NarrowOverlay, computeAdaptiveLayoutMode(widthDp = 699f, fontScale = 1.0f))
        assertEquals(AdaptiveLayoutMode.Tiled, computeAdaptiveLayoutMode(widthDp = 700f, fontScale = 1.0f))
        assertEquals(AdaptiveLayoutMode.Tiled, computeAdaptiveLayoutMode(widthDp = 1280f, fontScale = 1.3f))

        // Accessibility font scales >= 1.5x always fall back to full-width single-pane Stack.
        assertEquals(AdaptiveLayoutMode.Stack, computeAdaptiveLayoutMode(widthDp = 1280f, fontScale = 1.5f))
        assertEquals(AdaptiveLayoutMode.Stack, computeAdaptiveLayoutMode(widthDp = 900f, fontScale = 2.0f))

        assertEquals(280f, computeSidebarWidthDp(700f), 0.001f)
        assertEquals(324f, computeSidebarWidthDp(900f), 0.001f)
        assertEquals(380f, computeSidebarWidthDp(1400f), 0.001f)
    }

    @Test
    fun generatedStringCatalogHasCompleteIosParity() {
        // Exact .xcstrings parity is enforced by `sync-strings-from-xcstrings.mjs --check`.
        assertTrue(AHStrings.totalStringCount >= 933)
        assertTrue(AHStrings.totalPluralCount >= 31)
        assertTrue(AHStrings.mainByIosKey.size >= 914)
        assertTrue(AHStrings.notificationByIosKey.size >= 16)
        assertEquals(AHStrings.totalPluralCount, AHStrings.pluralByIosKey.size)
        assertEquals(
            AHStrings.mainByIosKey.size + AHStrings.notificationByIosKey.size + 3,
            AHStrings.totalStringCount,
        )

        // Spot-check main keys, dot-namespaced keys, notification overrides, plurals, and permissions.
        assertNotNull(AHStrings.stringResOrNull("Inbox"))
        assertNotNull(AHStrings.stringResOrNull("asset.view.rendered"))
        assertNotNull(AHStrings.stringResOrNull("html.annotate.tool.element"))
        assertNotNull(AHStrings.stringResOrNull("image.annotate.arrow"))
        assertNotNull(AHStrings.stringResOrNull("Waiting for Apple"))
        assertNotNull(AHStrings.notificationResOrNull("Waiting for you"))
        assertNotNull(AHStrings.notificationResOrNull("Handled elsewhere"))
        assertNotNull(AHStrings.pluralResOrNull("%lld pending requests"))
        assertNotNull(AHStrings.pluralResOrNull("%lld questions will be cancelled."))

        assertTrue(AHStrings.Permissions.cameraUsage != 0)
        assertTrue(AHStrings.Permissions.biometricUsage != 0)
        assertTrue(AHStrings.Permissions.photoLibraryAddUsage != 0)
    }

    @Test
    fun relativeTimeReturnsNowWithin45Seconds() {
        val now = 1_700_000_000_000L
        assertEquals("now", formatRelativeTime(epochMillis = now, nowMillis = now, nowLabel = "now"))
        assertEquals("now", formatRelativeTime(epochMillis = now - 44_000L, nowMillis = now, nowLabel = "now"))
    }
}
