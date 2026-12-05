package com.zeroindex.intake.domain.ai

import kotlin.math.roundToInt

/** Everything the daily insight may know, already reduced to numbers. */
data class InsightInputs(
    val days: Int,
    /** The BASE calorie target (without the day's added activity calories); the diary shows it plus activity. */
    val kcalTarget: Int?,
    val proteinTarget: Int?,
    /** One entry per day, oldest first; null means nothing logged. */
    val dailyKcal: List<Double?>,
    val dailyProtein: List<Double?>,
    /** Different meal slots logged per day, same order as [dailyKcal]; empty when unknown. See [LoggedDay]. */
    val dailyMealSlots: List<Int> = emptyList(),
    val weightTrendKgPerWeek: Double?,
    val tdeeKcal: Double?,
    val tdeeConfidence: String?,
    val bodyFatPercent: Double?,
    val leanMassKg: Double?,
    val sessionsLastWeek: Int,
    val sessionsWeekBefore: Int,
    /** Average working-set RPE per week, oldest first. */
    val weeklyAvgRpe: List<Double?>,
    val sleepMinutesAvg: Double?,
    val restingHrFirstWeek: Double?,
    val restingHrLastWeek: Double?,
    val stepsAvg: Double?,
    val waterMlAvg: Double?,
    val waterTargetMl: Double?,
)

/**
 * Amendment §3: what goes into the daily insight, built here so it is
 * reviewable and tested rather than assembled ad hoc in a prompt.
 *
 * Privacy by construction: only numbers and trends. No food names, no notes,
 * no dates, no location - the model learns that protein ran 40 g short three
 * days running, not what was eaten. [lines] is shown to the user verbatim
 * in the card's "why" disclosure, so they see exactly what was sent.
 */
object InsightDigest {

    /** Which days count as completely logged: see [LoggedDay]. */
    fun completeDays(i: InsightInputs): List<Boolean> = i.dailyKcal.mapIndexed { idx, kcal ->
        LoggedDay.isComplete(kcal, i.dailyMealSlots.getOrElse(idx) { 0 }, i.kcalTarget)
    }

    fun lines(i: InsightInputs): List<String> = buildList {
        val withFood = i.dailyKcal.count { LoggedDay.hasFood(it) }
        val complete = completeDays(i)
        val completeCount = complete.count { it }
        add("Days with food logged: $withFood of ${i.days} ($completeCount complete)")
        val partial = withFood - completeCount
        if (partial > 0) {
            add("$partial partly logged ${if (partial == 1) "day" else "days"}: left out of the averages, not what was eaten")
        }
        // Intake figures use complete days only, so a creamer-only day never reads as eating 192 kcal.
        val kcal = i.dailyKcal.filterIndexed { idx, _ -> complete[idx] }
        val protein = i.dailyProtein.mapIndexed { idx, p -> if (complete[idx]) p else null }
        if (completeCount == 0) {
            if (withFood > 0) add("Intake: no completely logged day, so average intake is unknown")
        } else {
            val dayWord = if (completeCount == 1) "day" else "days"
            if (i.kcalTarget != null) {
                avg(kcal)?.let {
                    add("Calories on $completeCount complete $dayWord: averaging ${it.roundToInt()} against a ${i.kcalTarget} base target (the diary adds active calories on top)")
                }
            }
            if (i.proteinTarget != null) {
                avg(protein)?.let { add("Protein on complete days: averaging ${it.roundToInt()} g against a ${i.proteinTarget} g target") }
                val shortRun = protein.takeLastWhile { it != null && it < i.proteinTarget * 0.9 }.size
                if (shortRun >= 2) add("Protein under 90% of target for the last $shortRun complete days")
            }
        }
        i.weightTrendKgPerWeek?.let { add("Weight trend: ${signed(it, 2)} kg per week") }
        i.tdeeKcal?.let { add("Measured maintenance: ${it.roundToInt()} kcal (${i.tdeeConfidence ?: "unknown"} confidence)") }
        i.bodyFatPercent?.let { add("Body fat: ${"%.1f".format(it)}%") }
        i.leanMassKg?.let { add("Lean mass: ${"%.1f".format(it)} kg") }
        add("Training sessions: ${i.sessionsLastWeek} last 7 days, ${i.sessionsWeekBefore} the 7 before")
        val rpe = i.weeklyAvgRpe.filterNotNull()
        if (rpe.size >= 2) add("Average set RPE by week: ${rpe.joinToString(" → ") { "%.1f".format(it) }}")
        i.sleepMinutesAvg?.let { add("Sleep: averaging ${"%.1f".format(it / 60)} h a night") }
        if (i.restingHrFirstWeek != null && i.restingHrLastWeek != null) {
            add("Resting heart rate: ${i.restingHrFirstWeek.roundToInt()} → ${i.restingHrLastWeek.roundToInt()} bpm")
        }
        i.stepsAvg?.let { add("Steps: averaging ${"%,d".format(it.roundToInt())} a day") }
        if (i.waterMlAvg != null && i.waterTargetMl != null) {
            add("Water: averaging ${i.waterMlAvg.roundToInt()} ml against ${i.waterTargetMl.roundToInt()} ml")
        }
    }

    /** Too little data and the insight would be noise; better to say nothing. */
    fun hasEnough(i: InsightInputs): Boolean = i.dailyKcal.count { LoggedDay.hasFood(it) } >= 3

    private fun avg(values: List<Double?>): Double? = values.filterNotNull().takeIf { it.isNotEmpty() }?.average()

    private fun signed(v: Double, decimals: Int): String = (if (v > 0) "+" else "") + "%.${decimals}f".format(v)
}
