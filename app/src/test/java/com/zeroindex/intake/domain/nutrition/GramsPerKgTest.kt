package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GramsPerKgTest {
    @Test fun `170 g at 87 kg reads 1 point 95 everywhere`() {
        assertThat(GramsPerKg.text(170.0, 87.0, fallbackPerKg = 1.9)).isEqualTo("1.95")
        assertThat(GramsPerKg.textOrSetting(170.0, 87.0, fallbackPerKg = 1.9)).isEqualTo("1.95")
    }

    @Test fun `format rounds half up and keeps one decimal at least`() {
        assertThat(GramsPerKg.format(1.954)).isEqualTo("1.95")
        assertThat(GramsPerKg.format(1.955)).isEqualTo("1.96")
        assertThat(GramsPerKg.format(2.0)).isEqualTo("2.0")
        assertThat(GramsPerKg.format(1.9)).isEqualTo("1.9")
        assertThat(GramsPerKg.format(0.8)).isEqualTo("0.8")
        assertThat(GramsPerKg.format(1.999)).isEqualTo("2.0")
    }

    @Test fun `round1 is half up`() {
        assertThat(GramsPerKg.round1(1.95)).isEqualTo(2.0)
        assertThat(GramsPerKg.round1(1.94)).isEqualTo(1.9)
    }

    @Test fun `without a weight the setting is used`() {
        assertThat(GramsPerKg.text(170.0, null, fallbackPerKg = 1.9)).isEqualTo("1.9")
        assertThat(GramsPerKg.text(170.0, 0.0, fallbackPerKg = 1.9)).isEqualTo("1.9")
    }

    @Test fun `no target yet shows the setting the same way`() {
        assertThat(GramsPerKg.textOrSetting(null, 87.1, fallbackPerKg = 1.95)).isEqualTo("1.95")
    }

    @Test fun `fat per kg`() {
        assertThat(GramsPerKg.text(70.0, 87.0, fallbackPerKg = 0.8)).isEqualTo("0.8")
    }
}
