package com.naituw.humaninloop.design

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Semantic Light and Dark color tokens matching the AskHuman iOS visual system.
 *
 * Invariant D13: `attentionOrange` (`#FF9500` / `#FF9F0A`) is reserved strictly for human
 * attention states (waiting Agents, attention bells, warnings, recommended badges).
 */
@Immutable
data class AskHumanColors(
    val accent: Color,
    val surface: Color,
    val groupedBackground: Color,
    val secondaryGroupedBackground: Color,
    val secondaryBackground: Color,
    val tertiaryFill: Color,
    val foreground: Color,
    val heading: Color,
    val secondaryForeground: Color,
    val marker: Color,
    val codeSurface: Color,
    val hairline: Color,
    val separator: Color,
    val link: Color,
    val success: Color,
    val successInk: Color,
    val warning: Color,
    val warningInk: Color,
    val attentionOrange: Color,
    val danger: Color,
    val dangerInk: Color,
    val supervisorIndigo: Color,
    val annotationPurple: Color,
    val awayTint: Color,
    val awayOnWhite: Color,
    val noteInk: Color,
    val noteTint: Color,
    val awayReportInk: Color,
    val awayReportTint: Color,
    val findMatch: Color,
    val findActive: Color,
    val systemGray: Color,
    val isDark: Boolean,
) {
    val awayInk: Color get() = if (isDark) awayTint else awayOnWhite
    val badgeFill: Color get() = if (isDark) danger else dangerInk
    val badgeInk: Color get() = if (isDark) Color.Black else Color.White
}

val AskHumanLightColors = AskHumanColors(
    accent = Color(0xFF0A7AFA),
    surface = Color(0xFFFFFFFF),
    groupedBackground = Color(0xFFF2F2F7),
    secondaryGroupedBackground = Color(0xFFFFFFFF),
    secondaryBackground = Color(0xFFF2F2F7),
    tertiaryFill = Color(0x1F767680),
    foreground = Color(0xFF303033),
    heading = Color(0xFF18181B),
    secondaryForeground = Color(0x993C3C43),
    marker = Color(0xFF737783),
    codeSurface = Color(0xFFF3F4F6),
    hairline = Color(0x14000000),
    separator = Color(0x17000000),
    link = Color(0xFF1857C8),
    success = Color(0xFF34C759),
    successInk = Color(0xFF12682C),
    warning = Color(0xFFFF9500),
    warningInk = Color(0xFF9B4100),
    attentionOrange = Color(0xFFFF9500),
    danger = Color(0xFFFF3B30),
    dangerInk = Color(0xFFB12220),
    supervisorIndigo = Color(0xFF5856D6),
    annotationPurple = Color(0xFFAF52DE),
    awayTint = Color(0xFF30B0C7),
    awayOnWhite = Color(0xFF006274),
    noteInk = Color(0xFF146375),
    noteTint = Color(0xFF30B0C7),
    awayReportInk = Color(0xFFB3620A),
    awayReportTint = Color(0xFFE8912D),
    findMatch = Color(0x80FFCC00),
    findActive = Color(0xD9FF9500),
    systemGray = Color(0xFF8E8E93),
    isDark = false,
)

val AskHumanDarkColors = AskHumanColors(
    accent = Color(0xFF388FFF),
    surface = Color(0xFF1C1C1E),
    groupedBackground = Color(0xFF000000),
    secondaryGroupedBackground = Color(0xFF1C1C1E),
    secondaryBackground = Color(0xFF2C2C2E),
    tertiaryFill = Color(0x3D767680),
    foreground = Color(0xFFDEDEE2),
    heading = Color(0xFFF5F5F7),
    secondaryForeground = Color(0x99EBEBF5),
    marker = Color(0xFFAAADB4),
    codeSurface = Color(0xFF202124),
    hairline = Color(0x17FFFFFF),
    separator = Color(0x25FFFFFF),
    link = Color(0xFF75B2FF),
    success = Color(0xFF30D158),
    successInk = Color(0xFF30D158),
    warning = Color(0xFFFF9F0A),
    warningInk = Color(0xFFFF9F0A),
    attentionOrange = Color(0xFFFF9F0A),
    danger = Color(0xFFFF453A),
    dangerInk = Color(0xFFFF453A),
    supervisorIndigo = Color(0xFF5E5CE6),
    annotationPurple = Color(0xFFBF5AF2),
    awayTint = Color(0xFF40C8E0),
    awayOnWhite = Color(0xFF006274),
    noteInk = Color(0xFF87D4E6),
    noteTint = Color(0xFF40C8E0),
    awayReportInk = Color(0xFFF7C27A),
    awayReportTint = Color(0xFFF2A74A),
    findMatch = Color(0x80FFCC00),
    findActive = Color(0xD9FF9500),
    systemGray = Color(0xFF8E8E93),
    isDark = true,
)

object AskHumanSpacing {
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val cardPadding: Dp = 14.dp
    val pageMargin: Dp = 16.dp
    val lg: Dp = 20.dp
    val xl: Dp = 24.dp
    val minTouchTarget: Dp = 44.dp
    val bottomBarHeight: Dp = 44.dp
}

object AskHumanRadii {
    val markPill: Dp = 5.dp
    val option: Dp = 12.dp
    val confirmChoice: Dp = 14.dp
    val card: Dp = 18.dp
    val sidebarPill: Dp = 16.dp
    val banner: Dp = 18.dp
}

/**
 * Width caps and thresholds matching iOS `Columns` in `ListDetail.swift`.
 */
object AskHumanColumns {
    val readableWidth: Dp = 720.dp
    val focusedWidth: Dp = 560.dp
    val tiledWidth: Dp = 700.dp
    val narrowWideThreshold: Dp = 600.dp
    val bannerWidth: Dp = 520.dp
    val sidebarMin: Dp = 280.dp
    val sidebarIdeal: Dp = 320.dp
    val sidebarMax: Dp = 380.dp
    const val accessibilityFontScaleThreshold: Float = 1.5f
}

object AskHumanTextStyles {
    val code: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    val sasCode: TextStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 44.sp,
        lineHeight = 52.sp,
        letterSpacing = 4.sp,
    )
    val caption2: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    )
    val subheadline: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    )
    val footnote: TextStyle = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

val AskHumanTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 17.sp,
        lineHeight = 23.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

val LocalAskHumanColors = staticCompositionLocalOf { AskHumanLightColors }
val LocalReduceMotion = compositionLocalOf { false }

internal fun AskHumanColors.toMaterialColorScheme() = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = Color.Black,
        secondary = awayTint,
        onSecondary = Color.White,
        tertiary = annotationPurple,
        onTertiary = Color.White,
        background = groupedBackground,
        onBackground = foreground,
        surface = surface,
        onSurface = foreground,
        surfaceVariant = secondaryBackground,
        onSurfaceVariant = secondaryForeground,
        outline = hairline,
        outlineVariant = separator,
        error = danger,
        onError = Color.White,
    )
} else {
    lightColorScheme(
        primary = link,
        onPrimary = Color.White,
        secondary = awayTint,
        onSecondary = Color.White,
        tertiary = annotationPurple,
        onTertiary = Color.White,
        background = groupedBackground,
        onBackground = foreground,
        surface = surface,
        onSurface = foreground,
        surfaceVariant = secondaryBackground,
        onSurfaceVariant = secondaryForeground,
        outline = hairline,
        outlineVariant = separator,
        error = danger,
        onError = Color.White,
    )
}

object AskHumanTheme {
    val colors: AskHumanColors
        @Composable
        @ReadOnlyComposable
        get() = LocalAskHumanColors.current
}

/**
 * Applies the AskHuman Light or Dark visual system and wires system Reduce Motion detection.
 */
@Composable
fun AskHumanTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reduceMotion: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) AskHumanDarkColors else AskHumanLightColors
    val context = LocalContext.current
    val effectiveReduceMotion = reduceMotion ?: remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    CompositionLocalProvider(
        LocalAskHumanColors provides colors,
        LocalReduceMotion provides effectiveReduceMotion,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(),
            typography = AskHumanTypography,
            content = content,
        )
    }
}

/**
 * Linearly mixes this color towards [other] by [amount] in sRGB space (0..1), matching iOS
 * `Color.mixed(with:by:)` and CSS `color-mix(in srgb, ...)`.
 */
fun Color.mixedWith(other: Color, amount: Float): Color {
    val t = amount.coerceIn(0f, 1f)
    return Color(
        red = red + (other.red - red) * t,
        green = green + (other.green - green) * t,
        blue = blue + (other.blue - blue) * t,
        alpha = alpha + (other.alpha - alpha) * t,
    )
}
