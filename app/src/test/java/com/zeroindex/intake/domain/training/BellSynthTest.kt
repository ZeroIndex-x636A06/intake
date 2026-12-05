package com.zeroindex.intake.domain.training

import com.google.common.truth.Truth.assertThat
import kotlin.math.abs
import org.junit.Test

class BellSynthTest {
    private val rate = 44_100

    private fun peak(a: ShortArray, from: Int = 0, to: Int = a.size) = (from until to).maxOf { abs(a[it].toInt()) }

    @Test fun lengthMatchesRequest() {
        assertThat(BellSynth.bell(rate, durationMs = 1200)).hasLength(rate * 1200 / 1000)
        assertThat(BellSynth.bell(48_000, durationMs = 500)).hasLength(24_000)
        assertThat(BellSynth.ding(rate)).hasLength(rate * BellSynth.DING_MILLIS / 1000)
    }

    @Test fun peakIsGentle() {
        assertThat(peak(BellSynth.bell(rate)).toDouble()).isWithin(300.0).of(BellSynth.PEAK * 32767)
        assertThat(peak(BellSynth.ding(rate)).toDouble()).isWithin(300.0).of(BellSynth.PEAK * 32767)
    }

    @Test fun attackRampsUpSoftly() {
        val b = BellSynth.bell(rate)
        val ms = rate / 1000
        assertThat(b[0].toInt()).isEqualTo(0)
        assertThat(peak(b, 0, ms)).isLessThan(peak(b) / 3)
        assertThat(peak(b, 0, ms)).isLessThan(peak(b, 8 * ms, 12 * ms))
    }

    @Test fun lastFiftyMillisecondsAreQuiet() {
        val b = BellSynth.bell(rate)
        assertThat(peak(b, b.size - rate / 20)).isLessThan(peak(b) / 40)
    }

    @Test fun dominantFrequencyIsNearFundamental() {
        val b = BellSynth.bell(rate)
        val n = rate / 10
        var crossings = 0
        for (i in 1 until n) if ((b[i - 1] < 0) != (b[i] < 0)) crossings++
        val expected = 2 * BellSynth.FUNDAMENTAL_HZ * 0.1
        assertThat(crossings.toDouble()).isWithin(expected * 0.25).of(expected)
    }

    @Test fun peakIsWellBelowOldLevel() {
        assertThat(BellSynth.PEAK).isLessThan(0.4)
        assertThat(BellSynth.FUNDAMENTAL_HZ).isAtMost(1050.0)
        assertThat(BellSynth.SECOND_STRIKE_HZ).isWithin(1.0).of(BellSynth.FUNDAMENTAL_HZ * 4 / 3)
    }

    @Test fun isDeterministic() {
        assertThat(BellSynth.ding(rate)).isEqualTo(BellSynth.ding(rate))
    }

    @Test fun dingIsTheDefault() {
        assertThat(RestSound.DEFAULT).isEqualTo(RestSound.DING)
        assertThat(RestSound.fromName(null)).isEqualTo(RestSound.DING)
        assertThat(RestSound.fromName("BEEP")).isEqualTo(RestSound.BEEP)
        assertThat(RestSound.fromName("OFF")).isEqualTo(RestSound.OFF)
    }
}
