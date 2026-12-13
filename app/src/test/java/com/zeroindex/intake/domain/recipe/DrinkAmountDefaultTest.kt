package com.zeroindex.intake.domain.recipe

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.MeasureUnit
import com.zeroindex.intake.domain.units.VolumeUnit
import org.junit.Test

class DrinkAmountDefaultTest {
    @Test fun drinkStartsAtACupInFluidOunces() {
        val s = DrinkAmountDefault.start(true, 244.0, VolumeUnit.US_FLUID_OUNCES)
        assertThat(s.unit).isEqualTo(MeasureUnit.FLUID_OUNCE)
        assertThat(s.amount).isEqualTo(8.0)
    }

    @Test fun drinkStartsAt240MlInMillilitres() {
        val s = DrinkAmountDefault.start(true, 244.0, VolumeUnit.MILLILITRES)
        assertThat(s.unit).isEqualTo(MeasureUnit.MILLILITRE)
        assertThat(s.amount).isEqualTo(240.0)
    }

    @Test fun foodStartsAtItsServingInGrams() {
        val s = DrinkAmountDefault.start(false, 45.4, VolumeUnit.MILLILITRES)
        assertThat(s.unit).isEqualTo(MeasureUnit.GRAM)
        assertThat(s.amount).isEqualTo(45.0)
    }
}
