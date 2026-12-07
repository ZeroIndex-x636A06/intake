package com.zeroindex.intake.domain.progress

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test

class MetricHistoryTest {
    private val today = LocalDate.of(2026, 12, 4)
    private fun day(ago: Int, v: Double, partial: Boolean = false) = DayValue(today.minusDays(ago.toLong()), v, partial)

    @Test
    fun `the window keeps the last N days oldest first`() {
        val values = listOf(day(0, 1.0), day(6, 2.0), day(7, 3.0), day(40, 4.0))
        val week = MetricHistory.window(values, today, HistoryRange.WEEK)
        assertThat(week.map { it.value }).containsExactly(2.0, 1.0).inOrder()
        assertThat(MetricHistory.window(values, today, HistoryRange.MONTH)).hasSize(3)
        assertThat(MetricHistory.window(values, today, HistoryRange.THREE_MONTHS)).hasSize(4)
    }

    @Test
    fun `a longer range is offered only when there is data older than the shorter one`() {
        assertThat(MetricHistory.availableRanges(emptyList(), today)).containsExactly(HistoryRange.WEEK)
        assertThat(MetricHistory.availableRanges(listOf(day(3, 1.0)), today)).containsExactly(HistoryRange.WEEK)
        assertThat(MetricHistory.availableRanges(listOf(day(20, 1.0)), today))
            .containsExactly(HistoryRange.WEEK, HistoryRange.MONTH).inOrder()
        assertThat(MetricHistory.availableRanges(listOf(day(200, 1.0)), today)).hasSize(4)
    }

    @Test
    fun `stats cover the counted days and say when the extremes were`() {
        val stats = MetricHistory.stats(listOf(day(2, 6.0), day(1, 8.0), day(0, 4.0)))!!
        assertThat(stats.count).isEqualTo(3)
        assertThat(stats.average).isWithin(1e-9).of(6.0)
        assertThat(stats.min.date).isEqualTo(today)
        assertThat(stats.max.date).isEqualTo(today.minusDays(1))
        assertThat(stats.latest.value).isEqualTo(4.0)
    }

    @Test
    fun `partly logged days never reach the stats or the trend`() {
        val values = listOf(day(2, 2_000.0), day(1, 192.0, partial = true), day(0, 1_800.0))
        val stats = MetricHistory.stats(values)!!
        assertThat(stats.count).isEqualTo(2)
        assertThat(stats.average).isWithin(1e-9).of(1_900.0)
        assertThat(stats.min.value).isEqualTo(1_800.0)
        assertThat(MetricHistory.movingAverage(values, 7).map { it.value }).containsExactly(2_000.0, 1_900.0).inOrder()
        assertThat(MetricHistory.stats(listOf(day(0, 100.0, partial = true)))).isNull()
        assertThat(MetricHistory.stats(emptyList())).isNull()
    }

    @Test
    fun `the moving average looks back by calendar days, not by entries`() {
        val values = listOf(day(10, 10.0), day(1, 4.0), day(0, 6.0))
        val avg = MetricHistory.movingAverage(values, 3)
        assertThat(avg.map { it.value }).containsExactly(10.0, 4.0, 5.0).inOrder()
        assertThat(MetricHistory.movingAverage(values, 1).map { it.value }).containsExactly(10.0, 4.0, 6.0).inOrder()
    }

    @Test
    fun `route keys round trip and an unknown key falls back to weight`() {
        InsightMetric.entries.forEach { assertThat(InsightMetric.fromKey(it.routeKey)).isEqualTo(it) }
        assertThat(InsightMetric.fromKey("nonsense")).isEqualTo(InsightMetric.WEIGHT)
        assertThat(InsightMetric.fromKey(null)).isEqualTo(InsightMetric.WEIGHT)
    }
}
