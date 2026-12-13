package com.zeroindex.intake.domain.onboarding

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.VolumeUnit
import com.zeroindex.intake.domain.units.WeightUnit
import org.junit.Test

class TourUnitsTest {
    @Test fun `water in millilitres`() {
        assertThat(TourUnits.waterPresetMl(VolumeUnit.MILLILITRES)).isEqualTo(250)
        assertThat(TourUnits.water(250, VolumeUnit.MILLILITRES)).isEqualTo("250 ml")
        assertThat(TourUnits.waterProgress(500, 2500, VolumeUnit.MILLILITRES)).isEqualTo("500 of 2500 ml")
    }

    @Test fun `water in fluid ounces`() {
        val ml = TourUnits.waterPresetMl(VolumeUnit.US_FLUID_OUNCES)
        assertThat(TourUnits.water(ml, VolumeUnit.US_FLUID_OUNCES)).isEqualTo("8 fl oz")
        assertThat(TourUnits.waterProgress(500, 2500, VolumeUnit.US_FLUID_OUNCES)).isEqualTo("17 of 85 fl oz")
    }

    @Test fun `a set in kilograms and pounds`() {
        assertThat(TourUnits.setKg(WeightUnit.KILOGRAMS)).isEqualTo(60.0)
        assertThat(TourUnits.setWeight(TourUnits.setKg(WeightUnit.KILOGRAMS), WeightUnit.KILOGRAMS)).isEqualTo("60 kg")
        assertThat(TourUnits.setWeight(TourUnits.setKg(WeightUnit.POUNDS), WeightUnit.POUNDS)).isEqualTo("135 lb")
    }

    @Test fun `body weight keeps one decimal`() {
        assertThat(TourUnits.bodyWeight(75.4, WeightUnit.KILOGRAMS)).isEqualTo("75.4 kg")
        assertThat(TourUnits.bodyWeight(75.4, WeightUnit.POUNDS)).isEqualTo("166.2 lb")
    }
}
