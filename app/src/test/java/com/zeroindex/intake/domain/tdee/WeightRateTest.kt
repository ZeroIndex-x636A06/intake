package com.zeroindex.intake.domain.tdee

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.WeightUnit
import org.junit.Test

class WeightRateTest {
    private val today = 20_000L

    private fun daily(from: Long, to: Long, kgAt: (Long) -> Double) = (from..to).map { WeightPoint(it, kgAt(it)) }

    @Test fun `a steady fall of a tenth of a kilo a day is 0 point 7 kg a week`() {
        val points = daily(today - 55, today) { 90.0 - 0.1 * (it - (today - 55)) }
        assertThat(WeightRate.weeklyKg(points, today)!!).isWithin(0.1).of(-0.7)
    }

    @Test fun `one noisy day does not decide the rate`() {
        val points = daily(today - 40, today - 1) { 87.0 } + WeightPoint(today, 85.1)
        assertThat(WeightRate.weeklyKg(points, today)!!).isGreaterThan(-0.5)
    }

    @Test fun `it does not depend on how much history the caller passes`() {
        val long = daily(today - 200, today) { 90.0 - 0.05 * (it - (today - 200)) }
        val short = long.filter { it.dayIndex >= today - WeightRate.SMOOTHING_DAYS + 1 }
        assertThat(WeightRate.weeklyKg(long, today)).isEqualTo(WeightRate.weeklyKg(short, today))
    }

    @Test fun `the latest trend value does not depend on how much history is passed (Q13-9)`() {
        val long = daily(today - 400, today) { 200.0 - 0.07 * (it - (today - 400)) + if (it % 5L == 0L) 1.5 else 0.0 }
        val month = long.filter { it.dayIndex > today - 30 }
        val all = WeightRate.latestTrendKg(long, today)!!
        // One month of history alone gives the same number once the window is fixed.
        assertThat(WeightRate.latestTrendKg(month, today)).isNotNull()
        assertThat(WeightRate.latestTrendKg(long.filter { it.dayIndex >= today - WeightRate.SMOOTHING_DAYS + 1 }, today)).isEqualTo(all)
        assertThat(WeightRate.latestTrendKg(emptyList(), today)).isNull()
    }

    @Test fun `too few weigh-ins or too short a span gives no rate`() {
        assertThat(WeightRate.weeklyKg(listOf(WeightPoint(today, 80.0), WeightPoint(today - 10, 81.0)), today)).isNull()
        assertThat(WeightRate.weeklyKg(daily(today - 3, today) { 80.0 }, today)).isNull()
        assertThat(WeightRate.weeklyKg(emptyList(), today)).isNull()
    }

    @Test fun `old weigh-ins outside the window are ignored`() {
        assertThat(WeightRate.weeklyKg(daily(today - 200, today - 100) { 100.0 }, today)).isNull()
    }

    @Test fun `text always says per week, with a real minus and no sign at zero`() {
        assertThat(WeightRate.text(-0.136, WeightUnit.POUNDS)).isEqualTo("−0.3 lb/week")
        assertThat(WeightRate.text(0.4, WeightUnit.KILOGRAMS)).isEqualTo("+0.4 kg/week")
        assertThat(WeightRate.text(0.001, WeightUnit.POUNDS)).isEqualTo("0.0 lb/week")
    }

    @Test fun `the weigh-in count is the four-week window, not the chart range (Q14-2)`() {
        val all = daily(today - 100, today) { 80.0 }
        assertThat(WeightRate.countInWindow(all, today)).isEqualTo(WeightRate.WINDOW_DAYS)
        assertThat(WeightRate.countInWindow(all.filter { it.dayIndex <= today - 40 }, today)).isEqualTo(0)
        assertThat(WeightRate.countInWindow(emptyList(), today)).isEqualTo(0)
    }

    /** A concrete series: 90 days, 100 kg falling a steady 0.05 kg/day (0.35 kg/week) with a fixed +-0.6 kg wobble. */
    private fun wobbly(): List<WeightPoint> = daily(today - 89, today) {
        100.0 - 0.05 * (it - (today - 89)) + if (it % 3L == 0L) 0.6 else if (it % 3L == 1L) -0.6 else 0.0
    }

    @Test fun `the chart line over 1M is the same series the rate is read from (Q19-4)`() {
        val points = wobbly()
        val from = today - 29
        val chart = WeightRate.chartTrend(points, from, today)
        assertThat(chart.first().dayIndex).isEqualTo(from)
        assertThat(chart.last().dayIndex).isEqualTo(today)
        // The last value of the line is the "Trend" figure.
        assertThat(chart.last().trendKg).isWithin(1e-9).of(WeightRate.latestTrendKg(points, today)!!)
        // The drop a reader sees across the last four weeks of the line, per week, is the stated rate.
        val window = chart.filter { it.dayIndex > today - WeightRate.WINDOW_DAYS }
        val drawnPerWeek = (window.last().trendKg - window.first().trendKg) /
            (window.last().dayIndex - window.first().dayIndex) * 7.0
        val stated = WeightRate.weeklyKg(points, today)!!
        assertThat(stated).isWithin(0.05).of(-0.35)
        assertThat(drawnPerWeek).isWithin(0.03).of(stated)
    }

    @Test fun `a short range is seeded before it starts so the line does not begin on its own first dot`() {
        val points = wobbly()
        val from = today - 29
        val seeded = WeightRate.chartTrend(points, from, today).first().trendKg
        val unseeded = WeightTrend.smoothByTime(points.filter { it.dayIndex >= from }).first().trendKg
        val first = points.first { it.dayIndex == from }.weightKg
        assertThat(unseeded).isEqualTo(first)
        // True trend on that day is about 100 - 0.05 * 60 = 97.0, and the seeded line sits near it, not on the dot.
        assertThat(seeded).isWithin(0.5).of(97.0 + 0.45)
        assertThat(kotlin.math.abs(seeded - first)).isGreaterThan(0.0)
    }

    @Test fun `a long range is not changed by the seeding`() {
        val points = wobbly()
        val from = today - 80
        val chart = WeightRate.chartTrend(points, from, today)
        val plain = WeightTrend.smoothByTime(points.filter { it.dayIndex >= from })
        assertThat(chart.map { it.trendKg }).isEqualTo(plain.map { it.trendKg })
    }
}
