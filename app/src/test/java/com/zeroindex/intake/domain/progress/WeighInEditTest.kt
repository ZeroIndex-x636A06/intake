package com.zeroindex.intake.domain.progress

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.WeightUnit
import org.junit.Test

class WeighInEditTest {
    @Test fun `pounds are stored as kilograms`() {
        assertThat(WeighInEdit.parseKg("180", WeightUnit.POUNDS)!!).isWithin(0.01).of(81.65)
    }

    @Test fun `kilograms are stored as typed and a comma counts as a point`() {
        assertThat(WeighInEdit.parseKg("72,5", WeightUnit.KILOGRAMS)).isEqualTo(72.5)
    }

    @Test fun `empty, zero and silly values are refused`() {
        listOf("", "abc", "0", "5", "9999").forEach { assertThat(WeighInEdit.parseKg(it, WeightUnit.KILOGRAMS)).isNull() }
    }
}
