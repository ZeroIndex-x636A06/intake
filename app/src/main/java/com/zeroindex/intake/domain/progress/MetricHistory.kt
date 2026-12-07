package com.zeroindex.intake.domain.progress

import java.time.LocalDate

/** The things the Insights page can open a history for. [routeKey] is what the navigation route carries. */
enum class InsightMetric(val title: String, val routeKey: String) {
    WEIGHT("Weight", "weight"),
    STEPS("Steps", "steps"),
    SLEEP("Sleep", "sleep"),
    RESTING_HR("Resting heart rate", "resting_hr"),
    WATER("Water", "water"),
    CALORIES("Calories", "calories"),
    PROTEIN("Protein", "protein"),
    TRAINING_VOLUME("Training volume", "training_volume"),
    ;

    companion object {
        fun fromKey(key: String?): InsightMetric = entries.firstOrNull { it.routeKey == key } ?: WEIGHT
    }
}

/** The windows a history can show, newest day last. */
enum class HistoryRange(val label: String, val days: Int, val caption: String) {
    WEEK("Week", 7, "last 7 days"),
    MONTH("Month", 30, "last 30 days"),
    THREE_MONTHS("3 months", 90, "last 90 days"),
    YEAR("Year", 365, "last 365 days"),
}

/**
 * One day's value of a metric. [partial] marks a food day that is logged only in part (see
 * [com.zeroindex.intake.domain.ai.LoggedDay]): it stays in the list, but is left out of the average, minimum, maximum and chart.
 */
data class DayValue(
    val date: LocalDate,
    val value: Double,
    val partial: Boolean = false,
    /** The stored row behind the value when it can be changed from the list (a weigh-in); null for derived figures. */
    val rowId: String? = null,
)

data class MetricStats(
    val count: Int,
    val average: Double,
    val min: DayValue,
    val max: DayValue,
    val latest: DayValue,
)

/** Pure helpers for the metric history screen, so the window, the ranges on offer and the figures are unit-tested. */
object MetricHistory {

    /** Days inside [range] ending on [today], oldest first. */
    fun window(values: List<DayValue>, today: LocalDate, range: HistoryRange): List<DayValue> {
        val first = today.minusDays((range.days - 1).toLong())
        return values.filter { !it.date.isBefore(first) && !it.date.isAfter(today) }.sortedBy { it.date }
    }

    /**
     * The ranges worth offering: the week always, and a longer one only when there is data older than the shorter window
     * before it, so "Year" is not shown for a person with nine days of data.
     */
    fun availableRanges(values: List<DayValue>, today: LocalDate): List<HistoryRange> {
        val earliest = values.minOfOrNull { it.date } ?: return listOf(HistoryRange.WEEK)
        val ranges = HistoryRange.entries
        return ranges.filterIndexed { i, _ ->
            i == 0 || !earliest.isAfter(today.minusDays(ranges[i - 1].days.toLong()))
        }
    }

    /** Average, minimum, maximum and latest over the days that count (not partial). Null when none do. */
    fun stats(values: List<DayValue>): MetricStats? {
        val counted = values.filter { !it.partial }.sortedBy { it.date }
        if (counted.isEmpty()) return null
        return MetricStats(
            count = counted.size,
            average = counted.map { it.value }.average(),
            min = counted.minBy { it.value },
            max = counted.maxBy { it.value },
            latest = counted.last(),
        )
    }

    /** How many days the trend line averages over for [range]: none for a week, longer for longer ranges. */
    fun smoothingDays(range: HistoryRange): Int = when (range) {
        HistoryRange.WEEK -> 1
        HistoryRange.MONTH, HistoryRange.THREE_MONTHS -> 7
        HistoryRange.YEAR -> 14
    }

    /** For each day, the average of the days in the [windowDays] calendar days up to and including it. */
    fun movingAverage(values: List<DayValue>, windowDays: Int): List<DayValue> {
        val sorted = values.filter { !it.partial }.sortedBy { it.date }
        if (windowDays <= 1) return sorted
        return sorted.map { day ->
            val from = day.date.minusDays((windowDays - 1).toLong())
            val inside = sorted.filter { !it.date.isBefore(from) && !it.date.isAfter(day.date) }
            DayValue(day.date, inside.map { it.value }.average())
        }
    }
}
