package com.zeroindex.intake.domain.units

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.hydration.HydrationTarget
import com.zeroindex.intake.domain.nutrition.MacroSplit
import com.zeroindex.intake.domain.health.ActivityNetting
import org.junit.Test

class BodyWeightTest {
    @Test fun `five pounds is not a weight and 150 is`() {
        assertThat(BodyWeight.parseKg("5", WeightUnit.POUNDS)).isNull()
        assertThat(BodyWeight.parseKg("-5", WeightUnit.POUNDS)).isNull()
        assertThat(BodyWeight.parseKg("0", WeightUnit.KILOGRAMS)).isNull()
        assertThat(BodyWeight.parseKg("5000", WeightUnit.POUNDS)).isNull()
        assertThat(BodyWeight.parseKg("", WeightUnit.POUNDS)).isNull()
        assertThat(BodyWeight.parseKg("192,4", WeightUnit.POUNDS)!!).isWithin(0.01).of(87.27)
        assertThat(BodyWeight.parseKg("72,5", WeightUnit.KILOGRAMS)).isEqualTo(72.5)
    }

    @Test fun `the message states the range in the person's unit`() {
        assertThat(BodyWeight.rangeMessage(WeightUnit.POUNDS)).isEqualTo("Enter a weight between 45 and 1,543 lb")
        assertThat(BodyWeight.rangeMessage(WeightUnit.KILOGRAMS)).isEqualTo("Enter a weight between 20 and 700 kg")
        assertThat(BodyWeight.errorFor("5", WeightUnit.POUNDS)).isNotNull()
        assertThat(BodyWeight.errorFor("", WeightUnit.POUNDS)).isNull()
        assertThat(BodyWeight.errorFor("150", WeightUnit.POUNDS)).isNull()
    }

    @Test fun `an implausible stored weight cannot collapse the water target`() {
        val good = HydrationTarget.baseMl(null, 80.0)
        assertThat(good).isEqualTo(2800.0)
        assertThat(HydrationTarget.baseMl(null, 2.268)).isEqualTo(HydrationTarget.FALLBACK_BASE_ML)
        assertThat(HydrationTarget.baseMl(null, 5000.0)).isEqualTo(HydrationTarget.FALLBACK_BASE_ML)
    }

    @Test fun `an implausible stored weight is ignored for resting energy and macro splits`() {
        assertThat(ActivityNetting.bmrPerDay(null, 2.268, null)).isNull()
        assertThat(ActivityNetting.bmrPerDay(null, 80.0, null)).isNotNull()
        val tiny = MacroSplit.forKcal(2000, 2.268)
        val floor = MacroSplit.forKcal(2000, BodyWeight.MIN_KG)
        assertThat(tiny).isEqualTo(floor)
    }

    @Test fun `body fat and lengths have sane ranges and blanks are fine`() {
        assertThat(BodyMeasure.bodyFat("")).isEqualTo(BodyMeasure.Result.Blank)
        assertThat(BodyMeasure.bodyFat("18,5")).isEqualTo(BodyMeasure.Result.Ok(18.5))
        assertThat(BodyMeasure.bodyFat("2")).isInstanceOf(BodyMeasure.Result.Bad::class.java)
        assertThat(BodyMeasure.bodyFat("99")).isInstanceOf(BodyMeasure.Result.Bad::class.java)
        assertThat(BodyMeasure.length("32", LengthUnit.INCHES)).isEqualTo(BodyMeasure.Result.Ok(32.0))
        assertThat(BodyMeasure.length("0", LengthUnit.INCHES)).isInstanceOf(BodyMeasure.Result.Bad::class.java)
        assertThat(BodyMeasure.length("5000", LengthUnit.CENTIMETRES)).isInstanceOf(BodyMeasure.Result.Bad::class.java)
    }
}
