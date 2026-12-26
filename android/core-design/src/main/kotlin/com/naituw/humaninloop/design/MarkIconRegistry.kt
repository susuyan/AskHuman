package com.naituw.humaninloop.design

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.naituw.humaninloop.protocol.SessionMarkVocab

/**
 * Registry mapping every built-in icon and equal-luminance color of [SessionMarkVocab] to its
 * Android Vector Drawable resource and Compose [Color].
 *
 * Unknown icon or color IDs sent by a newer Mac fall back gracefully to `circle` and `slate`,
 * matching iOS `SessionMark.swift`.
 */
object MarkIconRegistry {
    private const val WIRE_ICON_PREFIX = "i:"
    private const val LEGACY_ICON_PREFIX = "icon:"
    private const val FALLBACK_COLOR_HEX = 0x6A7787

    private val iconDrawables: Map<String, Int> = mapOf(
        "circle" to R.drawable.ic_mark_circle,
        "square" to R.drawable.ic_mark_square,
        "triangle" to R.drawable.ic_mark_triangle,
        "diamond" to R.drawable.ic_mark_diamond,
        "star" to R.drawable.ic_mark_star,
        "heart" to R.drawable.ic_mark_heart,
        "bolt" to R.drawable.ic_mark_bolt,
        "flag" to R.drawable.ic_mark_flag,
        "bookmark" to R.drawable.ic_mark_bookmark,
        "bug" to R.drawable.ic_mark_bug,
        "wrench" to R.drawable.ic_mark_wrench,
        "code" to R.drawable.ic_mark_code,
        "terminal" to R.drawable.ic_mark_terminal,
        "rocket" to R.drawable.ic_mark_rocket,
        "flask" to R.drawable.ic_mark_flask,
        "book" to R.drawable.ic_mark_book,
        "chat" to R.drawable.ic_mark_chat,
        "shield" to R.drawable.ic_mark_shield,
        "gear" to R.drawable.ic_mark_gear,
        "globe" to R.drawable.ic_mark_globe,
        "phone" to R.drawable.ic_mark_phone,
        "chart" to R.drawable.ic_mark_chart,
        "fire" to R.drawable.ic_mark_fire,
        "moon" to R.drawable.ic_mark_moon,
    )

    /** Ordered list of `(iconId, drawableRes)` matching `SessionMarkVocab.icons`. */
    val allIcons: List<Pair<String, Int>> = SessionMarkVocab.icons.map { name ->
        name to drawableForIcon(name)
    }

    /** Ordered list of `(colorId, Color)` matching `SessionMarkVocab.colors`. */
    val allColors: List<Pair<String, Color>> = SessionMarkVocab.colors.map { id ->
        id to colorOf(id)
    }

    /** Resolves an icon name (without `icon:` prefix) to its vector drawable, defaulting to `circle`. */
    @DrawableRes
    fun drawableForIcon(name: String): Int = iconDrawables[name] ?: R.drawable.ic_mark_circle

    /** Resolves a color ID from `SessionMarkVocab.colorHex`, falling back to neutral `slate`. */
    fun colorOf(colorId: String): Color {
        val hex = SessionMarkVocab.colorHex[colorId]
            ?: SessionMarkVocab.colorHex["slate"]
            ?: FALLBACK_COLOR_HEX
        return Color(
            red = ((hex shr 16) and 0xFF) / 255f,
            green = ((hex shr 8) and 0xFF) / 255f,
            blue = (hex and 0xFF) / 255f,
            alpha = 1f,
        )
    }

    /**
     * Returns true when a stored mark glyph selects a built-in vector icon, accepting both the
     * canonical wire prefix (`i:<name>` from `SessionMarkRules`) and `icon:<name>`.
     */
    fun isIconGlyph(glyph: String): Boolean =
        glyph.startsWith(WIRE_ICON_PREFIX) || glyph.startsWith(LEGACY_ICON_PREFIX)

    /**
     * Returns the bare icon name from an `i:<name>` or `icon:<name>` glyph, or empty string for
     * text glyphs.
     */
    fun iconNameOf(glyph: String): String = when {
        glyph.startsWith(WIRE_ICON_PREFIX) -> glyph.removePrefix(WIRE_ICON_PREFIX)
        glyph.startsWith(LEGACY_ICON_PREFIX) -> glyph.removePrefix(LEGACY_ICON_PREFIX)
        else -> ""
    }

    /** Builds the stored glyph string for a built-in icon name (`icon:<name>`). */
    fun iconGlyph(name: String): String = "$LEGACY_ICON_PREFIX$name"

    /** Builds the canonical wire glyph string for a built-in icon name (`i:<name>`). */
    fun wireIconGlyph(name: String): String = "$WIRE_ICON_PREFIX$name"
}
