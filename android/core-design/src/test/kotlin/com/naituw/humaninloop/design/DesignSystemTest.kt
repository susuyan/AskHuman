package com.naituw.humaninloop.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    fun badgesAndPrimaryActionsMeetNormalTextContrastInBothThemes() {
        fun checkContrast(ink: Color, background: Color) {
            val a = ink.compositeOver(background).luminance()
            val b = background.luminance()
            val contrast = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
            assertTrue("Contrast $contrast for $ink on $background", contrast >= 4.5f)
        }

        for (colors in listOf(AskHumanLightColors, AskHumanDarkColors)) {
            val scheme = colors.toMaterialColorScheme()
            checkContrast(scheme.onPrimary, scheme.primary)
            checkContrast(colors.badgeInk, colors.badgeFill)
            val card = colors.secondaryGroupedBackground
            val awayCard = colors.awayTint.copy(alpha = 0.09f).compositeOver(card)
            for (tint in listOf(colors.success, colors.awayTint, colors.accent)) {
                val fill = chipFill(tint)
                assertEquals(0.12f, fill.alpha, 0.003f)
                checkContrast(colors.chipInk(tint), fill.compositeOver(card))
            }
            checkContrast(colors.awayInk, chipFill(colors.awayTint).compositeOver(awayCard))
        }
        assertEquals(AskHumanLightColors.awayOnWhite, AskHumanLightColors.chipInk(AskHumanLightColors.awayTint))
        assertNotEquals(AskHumanLightColors.success, AskHumanLightColors.chipInk(AskHumanLightColors.success))
    }

    @Test
    fun themeTokensAndColorMixingMatchIosPalette() {
        assertEquals(Color(0xFF0A7AFA), AskHumanLightColors.accent)
        assertEquals(Color(0xFF388FFF), AskHumanDarkColors.accent)
        assertEquals(Color(0xFF006274), AskHumanLightColors.awayOnWhite)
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

    @Test
    fun floatingPillTabBarBadgeFormattingCapsAt99Plus() {
        assertNull(formatTabBadgeCount(-5))
        assertNull(formatTabBadgeCount(0))
        assertEquals("1", formatTabBadgeCount(1))
        assertEquals("9", formatTabBadgeCount(9))
        assertEquals("99", formatTabBadgeCount(99))
        assertEquals("99+", formatTabBadgeCount(100))
        assertEquals("99+", formatTabBadgeCount(1234))
    }

    @Test
    fun floatingPillTabBarIndicatorGeometryDividesSlotsAndClampsSelection() {
        val first = computeTabIndicatorGeometry(innerWidthDp = 360f, tabCount = 5, selectedIndex = 0)
        assertEquals(72f, first.slotWidthDp, 0.001f)
        assertEquals(0f, first.offsetXDp, 0.001f)

        val middle = computeTabIndicatorGeometry(innerWidthDp = 360f, tabCount = 5, selectedIndex = 2)
        assertEquals(72f, middle.slotWidthDp, 0.001f)
        assertEquals(144f, middle.offsetXDp, 0.001f)

        val last = computeTabIndicatorGeometry(innerWidthDp = 360f, tabCount = 5, selectedIndex = 4)
        assertEquals(72f, last.slotWidthDp, 0.001f)
        assertEquals(288f, last.offsetXDp, 0.001f)

        // Out-of-range selections clamp cleanly into valid slot bounds.
        assertEquals(0f, computeTabIndicatorGeometry(360f, 5, -3).offsetXDp, 0.001f)
        assertEquals(288f, computeTabIndicatorGeometry(360f, 5, 99).offsetXDp, 0.001f)

        // Degenerate dimensions or empty tab lists produce zero geometry.
        assertEquals(TabIndicatorGeometry(0f, 0f), computeTabIndicatorGeometry(360f, 0, 0))
        assertEquals(TabIndicatorGeometry(0f, 0f), computeTabIndicatorGeometry(0f, 5, 1))
        assertEquals(TabIndicatorGeometry(0f, 0f), computeTabIndicatorGeometry(-20f, 5, 1))
    }

    @Test
    fun floatingPillTabBarSelectionAndClearanceCalculations() {
        assertEquals(
            80f,
            FloatingPillTabBarDefaults.OverlayClearance.value,
            0.001f,
        )
        assertEquals(
            80f,
            FloatingPillTabBarDefaults.AwayStripBottomOffset.value,
            0.001f,
        )
        assertEquals(
            100f,
            computeContentBottomClearanceDp(
                floatingBarInsetDp = FloatingPillTabBarDefaults.OverlayClearance.value,
                awayStripVisible = false,
                extraPaddingDp = 20f,
            ),
            0.001f,
        )
        assertEquals(
            168f,
            computeContentBottomClearanceDp(
                floatingBarInsetDp = FloatingPillTabBarDefaults.OverlayClearance.value,
                awayStripVisible = true,
                extraPaddingDp = 20f,
            ),
            0.001f,
        )
        assertEquals(
            20f,
            computeContentBottomClearanceDp(
                floatingBarInsetDp = 0f,
                awayStripVisible = false,
                extraPaddingDp = 20f,
            ),
            0.001f,
        )
        assertEquals(
            88f,
            computeContentBottomClearanceDp(
                floatingBarInsetDp = 0f,
                awayStripVisible = true,
                extraPaddingDp = 20f,
            ),
            0.001f,
        )
        assertEquals(0, resolveSelectedTabIndex(emptyList(), "inbox"))
    }

    @Test
    fun glassHeaderDefaultsGeometryMaintainsTouchTargetsAnd8DpVisualGap() {
        assertEquals(36.dp, GlassHeaderDefaults.IconButtonVisualSize)
        assertEquals(44.dp, GlassHeaderDefaults.IconButtonTouchTarget)
        assertEquals(36.dp, GlassHeaderDefaults.ActionPillHeight)
        assertEquals(8.dp, GlassHeaderDefaults.VisualActionSpacing)
        assertEquals(0.dp, GlassHeaderDefaults.ActionSlotSpacing)
        assertEquals(12.dp, GlassHeaderDefaults.GlassEdgePadding)
        // Outer edge padding (12dp) + half of touch-to-visual delta (4dp) aligns pills to 16dp page margin.
        val insetPerSide = (GlassHeaderDefaults.IconButtonTouchTarget - GlassHeaderDefaults.IconButtonVisualSize) / 2
        assertEquals(AskHumanSpacing.pageMargin, GlassHeaderDefaults.GlassEdgePadding + insetPerSide)
        // Adjacent 44dp touch boxes leave 4dp + 4dp = 8dp visual spacing between 36dp pills.
        assertEquals(
            GlassHeaderDefaults.VisualActionSpacing,
            GlassHeaderDefaults.ActionSlotSpacing + insetPerSide * 2,
        )
    }

    @Test
    fun glassIconButtonPaletteCoversLightDarkActiveAndDisabledStates() {
        val lightInactive = resolveGlassIconButtonPalette(AskHumanLightColors, active = false, enabled = true)
        assertEquals(Color(0xE8FFFFFF), lightInactive.baseFill)
        assertNull(lightInactive.tintOverlay)
        assertEquals(Color.White.copy(alpha = 0.92f), lightInactive.borderTop)
        assertEquals(Color.Black.copy(alpha = 0.09f), lightInactive.borderBottom)
        assertEquals(AskHumanLightColors.heading, lightInactive.contentColor)
        assertEquals(4f, lightInactive.shadowElevationDp, 0.001f)

        val darkInactive = resolveGlassIconButtonPalette(AskHumanDarkColors, active = false, enabled = true)
        assertEquals(Color(0xD8242428), darkInactive.baseFill)
        assertNull(darkInactive.tintOverlay)
        assertEquals(Color.White.copy(alpha = 0.18f), darkInactive.borderTop)
        assertEquals(Color.White.copy(alpha = 0.06f), darkInactive.borderBottom)
        assertEquals(AskHumanDarkColors.heading, darkInactive.contentColor)
        assertEquals(4f, darkInactive.shadowElevationDp, 0.001f)

        val lightActive = resolveGlassIconButtonPalette(AskHumanLightColors, active = true, enabled = true)
        assertEquals(AskHumanLightColors.accent.copy(alpha = 0.16f), lightActive.tintOverlay)
        assertEquals(AskHumanLightColors.accent, lightActive.contentColor)

        val darkAwayActive = resolveGlassIconButtonPalette(
            colors = AskHumanDarkColors,
            active = true,
            enabled = true,
            activeTint = AskHumanDarkColors.awayTint,
        )
        assertEquals(AskHumanDarkColors.awayTint.copy(alpha = 0.16f), darkAwayActive.tintOverlay)
        assertEquals(AskHumanDarkColors.awayTint, darkAwayActive.contentColor)

        val disabled = resolveGlassIconButtonPalette(AskHumanLightColors, active = false, enabled = false)
        assertEquals(0f, disabled.shadowElevationDp, 0.001f)
        assertEquals(GlassHeaderDefaults.DisabledContentAlpha, disabled.contentColor.alpha, 0.005f)
    }

    @Test
    fun headerSurfaceAndFrostedBottomBarPalettesMatchLightAndDarkSpecs() {
        val lightHeader = resolveHeaderSurfacePalette(AskHumanLightColors)
        assertEquals(AskHumanLightColors.groupedBackground, lightHeader.atTopFill)
        assertNotEquals(lightHeader.atTopFill, lightHeader.scrolledFill)

        val darkHeader = resolveHeaderSurfacePalette(AskHumanDarkColors)
        assertEquals(AskHumanDarkColors.groupedBackground, darkHeader.atTopFill)
        assertNotEquals(darkHeader.atTopFill, darkHeader.scrolledFill)

        val lightBottom = resolveFrostedBottomBarPalette(AskHumanLightColors)
        assertEquals(Color(0xF4FFFFFF), lightBottom.fill)
        assertEquals(Color.Black.copy(alpha = 0.08f), lightBottom.topBorder)

        val darkBottom = resolveFrostedBottomBarPalette(AskHumanDarkColors)
        assertEquals(Color(0xF016161A), darkBottom.fill)
        assertEquals(Color.White.copy(alpha = 0.14f), darkBottom.topBorder)
    }

    @Test
    fun rootHeaderTitleStyleInterpolatesLargeToInlineAndClamps() {
        val large = resolveRootHeaderTitleStyle(0f)
        assertEquals(28.sp, large.fontSize)
        assertEquals(FontWeight.Bold, large.fontWeight)
        assertEquals((-0.4).sp, large.letterSpacing)

        val inline = resolveRootHeaderTitleStyle(1f)
        assertEquals(18.sp, inline.fontSize)
        assertEquals(FontWeight.SemiBold, inline.fontWeight)
        assertEquals(0.sp, inline.letterSpacing)

        val mid = resolveRootHeaderTitleStyle(0.5f)
        assertEquals(23.sp, mid.fontSize)
        assertEquals(FontWeight.SemiBold, mid.fontWeight)
        assertEquals((-0.2).sp, mid.letterSpacing)

        assertEquals(large, resolveRootHeaderTitleStyle(-1f))
        assertEquals(inline, resolveRootHeaderTitleStyle(2f))
    }

    @Test
    fun headerScrollDetectionAndGlassBadgeFormatting() {
        assertFalse(isHeaderScrolledForOffset(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0))
        assertFalse(isHeaderScrolledForOffset(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 8))
        assertTrue(isHeaderScrolledForOffset(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 9))
        assertTrue(isHeaderScrolledForOffset(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0))
        assertTrue(isHeaderScrolledForOffset(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 1, thresholdPx = 0))

        assertNull(formatGlassBadgeCount(0))
        assertNull(formatGlassBadgeCount(-3))
        assertEquals("4", formatGlassBadgeCount(4))
        assertEquals("99", formatGlassBadgeCount(99))
        assertEquals("99+", formatGlassBadgeCount(100))
    }

    @Test
    fun cardRadiiAndDarkLightBorderRhythm() {
        assertEquals(18.dp, AskHumanRadii.card)
        assertNull(resolveCardBorderColor(AskHumanLightColors, tint = null))
        assertEquals(Color.White.copy(alpha = 0.08f), resolveCardBorderColor(AskHumanDarkColors, tint = null))
        assertEquals(
            AskHumanLightColors.accent.copy(alpha = 0.24f),
            resolveCardBorderColor(AskHumanLightColors, tint = AskHumanLightColors.accent),
        )
        assertEquals(
            AskHumanDarkColors.awayTint.copy(alpha = 0.24f),
            resolveCardBorderColor(AskHumanDarkColors, tint = AskHumanDarkColors.awayTint),
        )
    }

    @Test
    fun awayStripPaletteMatchesFrostedTealLightAndDarkSpecs() {
        val light = resolveAwayStripPalette(isDark = false)
        assertEquals(Color(0xF2E6F7FA), light.fill)
        assertEquals(Color(0x9906B6D4), light.borderTop)
        assertEquals(Color(0x440891B2), light.borderBottom)
        assertEquals(10f, light.shadowElevationDp, 0.001f)
        assertEquals(Color(0xFF0E5A6D), light.iconTint)
        assertEquals(Color(0xFF0E5A6D), light.titleColor)
        assertEquals(Color(0xFF0E7490), light.endButtonFill)
        assertEquals(Color.White, light.endButtonContent)

        val dark = resolveAwayStripPalette(isDark = true)
        assertEquals(Color(0xEB0E2329), dark.fill)
        assertEquals(Color(0x662DD4BF), dark.borderTop)
        assertEquals(Color(0x222DD4BF), dark.borderBottom)
        assertEquals(12f, dark.shadowElevationDp, 0.001f)
        assertEquals(Color(0xFF5EEAD4), dark.iconTint)
        assertEquals(Color(0xFF14B8A6), dark.endButtonFill)
        assertEquals(Color(0xFF042F2E), dark.endButtonContent)
    }
}
