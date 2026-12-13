package com.zeroindex.intake.domain.theme

import kotlin.math.pow

/**
 * The accent palettes behind Settings > Appearance > Theme colour. Pure Kotlin (colours are 0xRRGGBB ints) so the contrast
 * of every pair is unit-tested. A palette changes only the accent family: the fill on the + button, the Finish button, the
 * selected tab and the lime-style chips, and the ink on it. Status, allergen and macro colours never change with it.
 */
object ThemePalettes {
    /**
     * The accent and the on-colour for one of the two brightness modes. [onDark] is the accent as text or an icon on the dark dock and
     * dark overlays; it is the accent itself unless the accent is too deep to read there (Crimson).
     */
    data class Pair(val accent: Int, val onAccent: Int, val onDark: Int = accent)

    data class Palette(val id: String, val label: String, val light: Pair, val dark: Pair)

    const val DEFAULT_ID = "lime"

    /** The id stored for "Match wallpaper" (Material You, Android 12 and up). It has no fixed colours here. */
    const val WALLPAPER_ID = "wallpaper"

    /** Ink on the accent, and the surfaces the accent sits on (the dock and the dark cards), from the base palette. */
    const val INK = 0x111514
    const val DOCK_LIGHT = 0x111514
    const val DOCK_DARK = 0x232927
    const val CARD_DARK = 0x171B1A

    private fun p(id: String, label: String, accent: Int, onAccent: Int = INK) =
        Palette(id, label, Pair(accent, onAccent), Pair(accent, onAccent))

    /** The error and "Contains" red of the base palette (BadLight, BadDark); never themed. The test keeps Crimson clear of them. */
    const val ERROR_LIGHT = 0xA8231A
    const val ERROR_DARK = 0xFF9384

    val all: List<Palette> = listOf(
        p("lime", "Lime", 0xD4F25A),
        p("ocean", "Ocean blue", 0x7CC4FA),
        p("violet", "Violet", 0xBFA8FF),
        p("amber", "Amber", 0xFFC95C),
        p("mint", "Mint", 0x7EE3BC),
        // A deep crimson, leaning toward pink so it is not read as the error red. White on it in light; ink on the lighter red in dark.
        Palette("crimson", "Crimson", Pair(0xC41640, 0xFFFFFF, onDark = 0xF76486), Pair(0xF76486, INK)),
    )

    fun byId(id: String?): Palette = all.firstOrNull { it.id == id } ?: all.first()

    /** Whether [id] names a stored choice: a palette or "Match wallpaper". */
    fun isKnown(id: String?): Boolean = id == WALLPAPER_ID || all.any { it.id == id }

    /** The choice for a settings file: a known id, else the default. A file with no id and the old wallpaper switch on reads as wallpaper. */
    fun resolve(storedId: String?, legacyDynamic: Boolean): String = when {
        storedId != null && isKnown(storedId) -> storedId
        storedId == null && legacyDynamic -> WALLPAPER_ID
        else -> DEFAULT_ID
    }

    // ---- WCAG 2.x contrast ----
    private fun channel(v: Int): Double {
        val s = v / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    fun luminance(rgb: Int): Double =
        0.2126 * channel((rgb shr 16) and 0xFF) + 0.7152 * channel((rgb shr 8) and 0xFF) + 0.0722 * channel(rgb and 0xFF)

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
