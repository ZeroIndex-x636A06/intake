package com.zeroindex.intake.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import com.zeroindex.intake.data.settings.ThemeMode
import com.zeroindex.intake.domain.theme.ThemePalettes

/**
 * Material 3 roles for the Ink and Lime palette (DESIGN-V6 a.1). `primary` is the ink, so every default filled button, selected
 * chip and switch is a black pill; the lime is `primaryContainer` (the one thing to look at) and the extra tokens are in [IntakeColors].
 *
 * Deviation from the brief, on purpose: `tertiary` is the *warning* pair (amber), not the AI pair. The screens that already use
 * `tertiary` use it for "over", "record" and "may contain"; the AI pair is `MaterialTheme.intake.ai` and is applied per screen.
 */
private val LightColors = lightColorScheme(
    primary = InkLight,
    onPrimary = InkOnLight,
    primaryContainer = Accent,
    onPrimaryContainer = OnAccent,
    inversePrimary = Accent,
    secondary = MutedLight,
    onSecondary = InkOnLight,
    secondaryContainer = SoftLight,
    onSecondaryContainer = InkLight,
    tertiary = WarnLight,
    onTertiary = InkOnLight,
    tertiaryContainer = WarnBgLight,
    onTertiaryContainer = WarnLight,
    background = BgLight,
    onBackground = InkLight,
    surface = CardLight,
    onSurface = InkLight,
    surfaceVariant = SoftLight,
    onSurfaceVariant = MutedLight,
    surfaceTint = CardLight,
    inverseSurface = InkLight,
    inverseOnSurface = InkOnLight,
    error = BadLight,
    onError = InkOnLight,
    errorContainer = BadBgLight,
    onErrorContainer = BadLight,
    outline = MutedLight,
    outlineVariant = LineLight,
    scrim = Scrim,
    surfaceBright = CardLight,
    surfaceDim = BgLight,
    surfaceContainerLowest = CardLight,
    surfaceContainerLow = CardLight,
    surfaceContainer = CardLight,
    surfaceContainerHigh = CardLight,
    surfaceContainerHighest = SoftLight,
)

private val DarkColors = darkColorScheme(
    primary = InkDark,
    onPrimary = InkOnDark,
    primaryContainer = Accent,
    onPrimaryContainer = OnAccent,
    inversePrimary = Accent,
    secondary = MutedDark,
    onSecondary = InkOnDark,
    secondaryContainer = SoftDark,
    onSecondaryContainer = InkDark,
    tertiary = WarnDark,
    onTertiary = InkOnDark,
    tertiaryContainer = WarnBgDark,
    onTertiaryContainer = WarnDark,
    background = BgDark,
    onBackground = InkDark,
    surface = CardDark,
    onSurface = InkDark,
    surfaceVariant = SoftDark,
    onSurfaceVariant = MutedDark,
    surfaceTint = CardDark,
    // Snackbars: in dark, ink is near-white, which would put the lime action on white. The dock grey carries it instead.
    inverseSurface = DockDark,
    inverseOnSurface = InkDark,
    error = BadDark,
    onError = InkOnDark,
    errorContainer = BadBgDark,
    onErrorContainer = BadDark,
    outline = MutedDark,
    outlineVariant = LineDark,
    scrim = Scrim,
    surfaceBright = CardDark,
    surfaceDim = BgDark,
    surfaceContainerLowest = CardDark,
    surfaceContainerLow = CardDark,
    surfaceContainer = CardDark,
    surfaceContainerHigh = CardDark,
    surfaceContainerHighest = SoftDark,
)

/** Puts a palette's accent and its ink into the roles that carry the accent (`primaryContainer`, `inversePrimary`). */
private fun ColorScheme.withAccent(accent: Color, onAccent: Color): ColorScheme = copy(
    primaryContainer = accent,
    onPrimaryContainer = onAccent,
    inversePrimary = accent,
)

/** "Match wallpaper": the neutral surfaces and ink follow the wallpaper; status and macro colours stay fixed (the accent is set after this). */
private fun ColorScheme.withFixedMeaning(fixed: ColorScheme): ColorScheme = copy(
    primaryContainer = fixed.primaryContainer,
    onPrimaryContainer = fixed.onPrimaryContainer,
    inversePrimary = fixed.inversePrimary,
    tertiary = fixed.tertiary,
    onTertiary = fixed.onTertiary,
    tertiaryContainer = fixed.tertiaryContainer,
    onTertiaryContainer = fixed.onTertiaryContainer,
    error = fixed.error,
    onError = fixed.onError,
    errorContainer = fixed.errorContainer,
    onErrorContainer = fixed.onErrorContainer,
    scrim = fixed.scrim,
)

/**
 * SPEC section 3.6: dark and light both fully supported, following the system setting unless overridden in Settings.
 *
 * [themeColour] is a palette id of [ThemePalettes] ("lime" is the designed default) or "wallpaper" (Material You, Android 12 and up;
 * below that it reads as the default). A palette changes only the accent family; status, allergen and macro colours never move.
 */
@Composable
fun IntakeTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themeColour: String = ThemePalettes.DEFAULT_ID,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val fixed = if (darkTheme) DarkColors else LightColors
    val palette = ThemePalettes.byId(themeColour)
    val pair = if (darkTheme) palette.dark else palette.light
    var accent = Color(0xFF000000L or pair.accent.toLong())
    var onAccent = Color(0xFF000000L or pair.onAccent.toLong())
    var accentOnDark = Color(0xFF000000L or pair.onDark.toLong())
    val wallpaper = themeColour == ThemePalettes.WALLPAPER_ID && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = if (wallpaper) {
        val context = LocalContext.current
        // The accent is the wallpaper's light tone (tone 80 with tone 20 ink, always AA) in both modes, like the lime it replaces.
        val pastel = dynamicDarkColorScheme(context)
        accent = pastel.primary
        onAccent = pastel.onPrimary
        accentOnDark = accent
        (if (darkTheme) pastel else dynamicLightColorScheme(context)).withFixedMeaning(fixed).withAccent(accent, onAccent)
    } else {
        fixed.withAccent(accent, onAccent)
    }
    val base = if (darkTheme) IntakeColorsDark else IntakeColorsLight

    CompositionLocalProvider(LocalIntakeColors provides base.withAccent(accent, onAccent, accentOnDark)) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = IntakeTypography,
            shapes = IntakeShapes,
            content = content,
        )
    }
}
