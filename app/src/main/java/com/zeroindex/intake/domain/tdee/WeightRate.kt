package com.zeroindex.intake.domain.tdee

import com.zeroindex.intake.domain.units.WeightUnit
import kotlin.math.abs

/**
 * The one weekly weight rate (Q11-4). Today, the Insights weight card and its Averages row used to work it out three ways
 * (newest weigh-in minus one six days older; the whole chart range's first-to-last trend; the same again), so the same
 * body read "-1.9 lb this week", "-0.3 lb/week" and "-0.3 lb avg weight change". Now it is one number: the least-squares
 * slope of the smoothed trend ([WeightTrend.smoothByTime], the line the charts draw) over the last [WINDOW_DAYS] days,
 * in kilograms per week, whatever range is on screen. Water noise in a single week of raw weigh-ins does not move it.
 */
object WeightRate {
    /** The slope covers this many days ending today. */
    const val WINDOW_DAYS = 28

    /** The trend is smoothed over this many days so its start does not depend on the chart range. */
    const val SMOOTHING_DAYS = 56

    /** Weigh-in days needed in the window, and the days they must span, before a rate is shown. */
    const val MIN_POINTS = 3
    const val MIN_SPAN_DAYS = 7

    /** The words that say which period every figure is over. */
    const val PERIOD_LABEL = "4-week trend"

    /** Kilograms per week (negative while losing), or null without enough weigh-ins in the last [WINDOW_DAYS] days. */
    fun weeklyKg(points: List<WeightPoint>, todayIndex: Long): Double? {
        val recent = points.filter { it.dayIndex in (todayIndex - SMOOTHING_DAYS + 1)..todayIndex }
        val window = WeightTrend.smoothByTime(recent).filter { it.dayIndex > todayIndex - WINDOW_DAYS }
        if (window.size < MIN_POINTS) return null
        if (window.last().dayIndex - window.first().dayIndex < MIN_SPAN_DAYS) return null
        return WeightTrend.slopeKgPerDay(window)?.times(7.0)
    }

    /**
     * How many weigh-ins fall in the [WINDOW_DAYS] days the rate is read over, for the "from N weigh-ins" sentence (Q14-2).
     * It is the same window as [weeklyKg], not the chart range.
     */
    fun countInWindow(points: List<WeightPoint>, todayIndex: Long): Int =
        points.count { it.dayIndex > todayIndex - WINDOW_DAYS && it.dayIndex <= todayIndex }

    /**
     * The trend value as of today, smoothed over the fixed last [SMOOTHING_DAYS] days whatever range the chart shows, so the
     * "Trend" figure is the same on 1M and on All (Q13-9). Null without a weigh-in in that window.
     */
    fun latestTrendKg(points: List<WeightPoint>, todayIndex: Long): Double? {
        val recent = points.filter { it.dayIndex in (todayIndex - SMOOTHING_DAYS + 1)..todayIndex }
        return WeightTrend.smoothByTime(recent).lastOrNull()?.trendKg
    }

    /**
     * The line the weight chart draws for the range starting at [fromDay]: the same smoothed series the rate is read from
     * (Q19-4). The average is seeded at least [SMOOTHING_DAYS] days back, so a short range such as 1M does not start the
     * line on its own first dot (which made the drawn drop smaller than the stated rate), then the seed days are cut off.
     * Callers pass points from [seedStartDay] on; earlier ones are ignored.
     */
    fun chartTrend(points: List<WeightPoint>, fromDay: Long, todayIndex: Long): List<TrendPoint> {
        val seedFrom = seedStartDay(fromDay, todayIndex)
        return WeightTrend.smoothByTime(points.filter { it.dayIndex >= seedFrom && it.dayIndex <= todayIndex })
            .filter { it.dayIndex >= fromDay }
    }

    /** The first day whose weigh-ins feed the chart's trend for a range starting at [fromDay]. */
    fun seedStartDay(fromDay: Long, todayIndex: Long): Long = minOf(fromDay, todayIndex - SMOOTHING_DAYS + 1)

    /** "−0.3 lb/week", "+0.4 kg/week", or "0.0 lb/week" with no sign when it rounds to nothing. */
    fun text(kgPerWeek: Double, unit: WeightUnit): String {
        val value = unit.fromKg(kgPerWeek)
        val magnitude = "%.1f".format(abs(value))
        val sign = if (magnitude == "0.0") "" else if (value < 0) "−" else "+"
        return "$sign$magnitude ${unit.label}/week"
    }
}
