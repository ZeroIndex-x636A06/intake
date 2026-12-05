package com.zeroindex.intake.domain.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThemePalettesTest {
    private val normal = 4.5
    private val large = 3.0

    @Test
    fun everyPaletteMeetsAaInLightAndDark() {
        val report = StringBuilder()
        for (pal in ThemePalettes.all) {
            for ((mode, c, dock) in listOf(
                Triple("light", pal.light, ThemePalettes.DOCK_LIGHT),
                Triple("dark", pal.dark, ThemePalettes.DOCK_DARK),
            )) {
                // Text on the accent: Finish, Got it, chips, the selected pill.
                val onAccent = ThemePalettes.contrast(c.accent, c.onAccent)
                // The selected tab's label is accent-coloured text on the dock.
                val onDock = ThemePalettes.contrast(c.onDark, dock)
                report.appendLine("${pal.id} $mode: on accent %.2f, accent on dock %.2f".format(onAccent, onDock))
                assertThat(onAccent).isAtLeast(normal)
                assertThat(onDock).isAtLeast(normal)
            }
            // Icons and rings of the accent on a dark card need 3:1.
            assertThat(ThemePalettes.contrast(pal.dark.accent, ThemePalettes.CARD_DARK)).isAtLeast(large)
            assertThat(ThemePalettes.contrast(pal.dark.onDark, ThemePalettes.CARD_DARK)).isAtLeast(large)
        }
        println(report)
    }

    @Test
    fun defaultIsTheOriginalLime() {
        val d = ThemePalettes.byId(null)
        assertThat(d.id).isEqualTo("lime")
        assertThat(d.light.accent).isEqualTo(0xD4F25A)
        assertThat(d.dark.accent).isEqualTo(0xD4F25A)
        assertThat(d.light.onAccent).isEqualTo(0x111514)
    }

    @Test
    fun idsAreUniqueAndResolveSafely() {
        assertThat(ThemePalettes.all.map { it.id }.toSet()).hasSize(ThemePalettes.all.size)
        assertThat(ThemePalettes.all.size).isAtLeast(6)
        assertThat(ThemePalettes.resolve("nonsense", false)).isEqualTo("lime")
        assertThat(ThemePalettes.resolve(null, true)).isEqualTo("wallpaper")
        assertThat(ThemePalettes.resolve("ocean", true)).isEqualTo("ocean")
        assertThat(ThemePalettes.resolve("wallpaper", false)).isEqualTo("wallpaper")
    }

    @Test
    fun contrastMathMatchesKnownValues() {
        assertThat(ThemePalettes.contrast(0x000000, 0xFFFFFF)).isWithin(0.01).of(21.0)
        assertThat(ThemePalettes.contrast(0x777777, 0x777777)).isWithin(0.001).of(1.0)
    }

    private fun channelOf(c: Int, shift: Int) = ((c shr shift) and 0xFF).toDouble()

    private fun distance(a: Int, b: Int): Double {
        val dr = channelOf(a, 16) - channelOf(b, 16)
        val dg = channelOf(a, 8) - channelOf(b, 8)
        val db = channelOf(a, 0) - channelOf(b, 0)
        return Math.sqrt(dr * dr + dg * dg + db * db)
    }

    private fun hue(c: Int): Double {
        val r = channelOf(c, 16) / 255.0
        val g = channelOf(c, 8) / 255.0
        val b = channelOf(c, 0) / 255.0
        val max = maxOf(r, g, b)
        val d = max - minOf(r, g, b)
        if (d == 0.0) return 0.0
        val h = when (max) {
            r -> ((g - b) / d + 6) % 6
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        }
        return h * 60.0
    }

    private fun hueGap(a: Int, b: Int): Double {
        val d = Math.abs(hue(a) - hue(b))
        return minOf(d, 360.0 - d)
    }

    @Test
    fun crimsonStaysClearOfTheErrorRedInBothThemes() {
        val crimson = ThemePalettes.byId("crimson")
        assertThat(crimson.id).isEqualTo("crimson")
        for ((accent, error) in listOf(
            crimson.light.accent to ThemePalettes.ERROR_LIGHT,
            crimson.dark.accent to ThemePalettes.ERROR_DARK,
        )) {
            assertThat(distance(accent, error)).isAtLeast(45.0)
            assertThat(hueGap(accent, error)).isAtLeast(12.0)
        }
        // White text on the light crimson fill.
        assertThat(ThemePalettes.contrast(crimson.light.accent, crimson.light.onAccent)).isAtLeast(4.5)
    }
}
