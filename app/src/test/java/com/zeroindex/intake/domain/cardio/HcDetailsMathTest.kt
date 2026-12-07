package com.zeroindex.intake.domain.cardio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HcDetailsMathTest {
    private val s = 1_000_000L
    private val e = s + 3_600_000L

    @Test fun distanceSumsTheRecordsInsideTheWindow() {
        val v = listOf(SpanValue(s, s + 1_800_000, 2_500.0, "w"), SpanValue(s + 1_800_000, e, 2_700.0, "w"))
        assertThat(HcDetailsMath.total(v, s, e, "w")).isEqualTo(5_200.0)
    }

    @Test fun aRecordOnTheEdgeCountsForThePartInside() {
        val v = listOf(SpanValue(s - 1_800_000, s + 1_800_000, 1_000.0, "w"))
        assertThat(HcDetailsMath.total(v, s, e, "w")!!).isWithin(0.001).of(500.0)
    }

    @Test fun phoneAndWatchAreNotAddedTogether() {
        val v = listOf(SpanValue(s, e, 5_000.0, "watch"), SpanValue(s, e, 4_900.0, "phone"))
        assertThat(HcDetailsMath.total(v, s, e, "watch")).isEqualTo(5_000.0)
        // With no preferred origin, the one with the most data is used, never both.
        assertThat(HcDetailsMath.total(v, s, e, null)).isEqualTo(5_000.0)
        assertThat(HcDetailsMath.total(v, s, e, "other.app")).isEqualTo(5_000.0)
    }

    @Test fun noRecordsMeansNoDataNotZero() {
        assertThat(HcDetailsMath.total(emptyList(), s, e, "w")).isNull()
        assertThat(HcDetailsMath.total(listOf(SpanValue(e + 10, e + 20, 5.0, "w")), s, e, "w")).isNull()
    }

    @Test fun heartRateAverageAndMax() {
        val samples = listOf(HeartSample(s + 1, 120, "w"), HeartSample(s + 2, 160, "w"), HeartSample(s + 3, 180, "w"), HeartSample(e + 5, 60, "w"))
        assertThat(HcDetailsMath.heartRate(samples, s, e, "w")).isEqualTo(153 to 180)
        assertThat(HcDetailsMath.heartRate(emptyList(), s, e, "w")).isNull()
    }

    @Test fun heartRateFromTwoDevicesUsesOne() {
        val samples = listOf(HeartSample(s + 1, 150, "watch"), HeartSample(s + 2, 90, "band"), HeartSample(s + 3, 95, "band"), HeartSample(s + 4, 155, "watch"))
        assertThat(HcDetailsMath.heartRate(samples, s, e, "watch")).isEqualTo(153 to 155)
    }
}
