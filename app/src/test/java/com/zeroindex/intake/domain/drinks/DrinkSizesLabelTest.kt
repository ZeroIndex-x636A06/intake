package com.zeroindex.intake.domain.drinks

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.VolumeUnit
import org.junit.Test

class DrinkSizesLabelTest {
    @Test fun aSavedSizeIsNamedLikeSettingsNamesIt() {
        assertThat(DrinkSizes.presetLabel("Shaker", "24 fl oz")).isEqualTo("Shaker 24 fl oz")
        assertThat(DrinkSizes.presetLabel("  ", "24 fl oz")).isEqualTo("24 fl oz")
    }

    @Test fun aSavedSizeThatMatchesADefaultIsNotListedTwice() {
        val saved = listOf(DrinkSize("Glass 8 fl oz", VolumeUnit.US_FLUID_OUNCES.toMl(8.0)), DrinkSize("Shaker 24 fl oz", VolumeUnit.US_FLUID_OUNCES.toMl(24.0)))
        val labels = DrinkSizes.buttons(VolumeUnit.US_FLUID_OUNCES, saved).map { it.label }
        assertThat(labels).contains("8 fl oz glass")
        assertThat(labels).doesNotContain("Glass 8 fl oz")
        assertThat(labels).contains("Shaker 24 fl oz")
    }
}
