package com.zeroindex.intake.domain.food

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.MeasureUnit
import com.zeroindex.intake.domain.units.VolumeUnit
import org.junit.Test

class ServingUnitSwitchTest {
    @Test
    fun `a volume converts to another volume`() {
        assertThat(ServingUnitSwitch.convert("240", MeasureUnit.MILLILITRE, MeasureUnit.TABLESPOON)).isEqualTo("16.25")
        assertThat(ServingUnitSwitch.convert("240", MeasureUnit.MILLILITRE, MeasureUnit.LITRE)).isEqualTo("0.24")
        assertThat(ServingUnitSwitch.convert("1", MeasureUnit.LITRE, MeasureUnit.MILLILITRE)).isEqualTo("1000")
    }

    @Test
    fun `converted amounts are rounded to tidy kitchen values`() {
        assertThat(ServingUnitSwitch.convert("240", MeasureUnit.MILLILITRE, MeasureUnit.CUP)).isEqualTo("1")
        assertThat(ServingUnitSwitch.convert("100", MeasureUnit.MILLILITRE, MeasureUnit.TEASPOON)).isEqualTo("20.25")
        assertThat(ServingUnitSwitch.convert("1", MeasureUnit.MILLILITRE, MeasureUnit.TEASPOON)).isEqualTo("0.25")
        assertThat(ServingUnitSwitch.convert("240", MeasureUnit.MILLILITRE, MeasureUnit.FLUID_OUNCE)).isEqualTo("8.1")
        assertThat(ServingUnitSwitch.convert("1", MeasureUnit.FLUID_OUNCE, MeasureUnit.MILLILITRE)).isEqualTo("30")
        assertThat(ServingUnitSwitch.convert("1", MeasureUnit.OUNCE, MeasureUnit.GRAM)).isEqualTo("28")
        assertThat(ServingUnitSwitch.convert("100", MeasureUnit.GRAM, MeasureUnit.OUNCE)).isEqualTo("3.53")
        assertThat(ServingUnitSwitch.convert("500", MeasureUnit.GRAM, MeasureUnit.POUND)).isEqualTo("1.1")
    }

    @Test
    fun `a weight converts to another weight`() {
        assertThat(ServingUnitSwitch.convert("100", MeasureUnit.GRAM, MeasureUnit.KILOGRAM)).isEqualTo("0.1")
        assertThat(ServingUnitSwitch.convert("1", MeasureUnit.KILOGRAM, MeasureUnit.GRAM)).isEqualTo("1000")
    }

    @Test
    fun `across kinds the amount resets to 1`() {
        assertThat(ServingUnitSwitch.convert("100", MeasureUnit.GRAM, MeasureUnit.MILLILITRE)).isEqualTo("1")
        assertThat(ServingUnitSwitch.convert("240", MeasureUnit.MILLILITRE, MeasureUnit.SERVING)).isEqualTo("1")
    }

    @Test
    fun `an empty or invalid amount resets to 1, and the same unit keeps it`() {
        assertThat(ServingUnitSwitch.convert("", MeasureUnit.MILLILITRE, MeasureUnit.TABLESPOON)).isEqualTo("1")
        assertThat(ServingUnitSwitch.convert("0", MeasureUnit.MILLILITRE, MeasureUnit.TABLESPOON)).isEqualTo("1")
        assertThat(ServingUnitSwitch.convert("240", MeasureUnit.MILLILITRE, MeasureUnit.MILLILITRE)).isEqualTo("240")
    }

    @Test
    fun `a comma decimal is read`() {
        assertThat(ServingUnitSwitch.convert("0,5", MeasureUnit.LITRE, MeasureUnit.MILLILITRE)).isEqualTo("500")
    }

    @Test
    fun `a drink serving reads as a volume in the persons unit`() {
        assertThat(ServingDisplay.drinkLine("1 tbsp", 15.0, VolumeUnit.MILLILITRES)).isEqualTo("1 tbsp (15 ml)")
        assertThat(ServingDisplay.drinkLine("1 serving", 15.0, VolumeUnit.MILLILITRES)).isEqualTo("1 serving (15 ml)")
        assertThat(ServingDisplay.drinkLine("1 cup (240 g)", 240.0, VolumeUnit.US_FLUID_OUNCES)).isEqualTo("1 cup (8.1 fl oz)")
    }

    @Test
    fun `a label typed without a space is spaced`() {
        assertThat(ServingDisplay.spaced("1tbsp")).isEqualTo("1 tbsp")
        assertThat(ServingDisplay.spaced("1 cup")).isEqualTo("1 cup")
        assertThat(ServingDisplay.drinkLine("1tbsp", 15.0, VolumeUnit.MILLILITRES)).isEqualTo("1 tbsp (15 ml)")
    }

    @Test
    fun `the detail title is the name, or Drink for a drink`() {
        assertThat(FoodDetailTitle.of("Banana", false)).isEqualTo("Banana")
        assertThat(FoodDetailTitle.of("QAcreamer", true)).isEqualTo("Drink")
        assertThat(FoodDetailTitle.of(null, false)).isEqualTo("Food")
    }
}
