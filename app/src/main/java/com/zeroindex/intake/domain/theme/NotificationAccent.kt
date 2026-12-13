package com.zeroindex.intake.domain.theme

/**
 * The theme colour as a notification sees it. Notifications are built where no screen is composed (a worker, a service), so
 * the settings repository keeps the chosen palette id here each time the settings are read, and the builders ask for the colour.
 */
object NotificationAccent {
    @Volatile var themeId: String = ThemePalettes.DEFAULT_ID

    /** The accent as an opaque ARGB int, or null for "Match wallpaper" (no fixed colour: the system picks its own). */
    fun argb(id: String = themeId): Int? =
        if (id == ThemePalettes.WALLPAPER_ID) null else 0xFF000000.toInt() or ThemePalettes.byId(id).dark.onDark
}
