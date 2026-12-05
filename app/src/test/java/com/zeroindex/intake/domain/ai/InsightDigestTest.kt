package com.zeroindex.intake.domain.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InsightDigestTest {

    private val base = InsightInputs(
        days = 14,
        kcalTarget = 2_040,
        proteinTarget = 190,
        dailyKcal = List(11) { 2_000.0 } + listOf(null, 1_900.0, 1_950.0),
        dailyProtein = List(11) { 185.0 } + listOf(null, 140.0, 150.0),
        weightTrendKgPerWeek = -0.31,
        tdeeKcal = 2_540.0,
        tdeeConfidence = "medium",
        bodyFatPercent = 18.24,
        leanMassKg = null,
        sessionsLastWeek = 3,
        sessionsWeekBefore = 4,
        weeklyAvgRpe = listOf(7.5, 8.5),
        sleepMinutesAvg = 400.0,
        restingHrFirstWeek = 56.0,
        restingHrLastWeek = 61.0,
        stepsAvg = 8_123.0,
        waterMlAvg = 2_100.0,
        waterTargetMl = 3_000.0,
    )

    @Test
    fun `the digest carries numbers and trends only`() {
        val text = InsightDigest.lines(base).joinToString("\n")
        assertThat(text).contains("Days with food logged: 13 of 14 (13 complete)")
        assertThat(text).contains("Protein under 90% of target for the last 2 complete days")
        assertThat(text).contains("-0.31 kg per week")
        assertThat(text).contains("7.5 → 8.5")
        assertThat(text).contains("56 → 61 bpm")
        assertThat(text).contains("8,123")
    }

    @Test
    fun `a missing day ends a short-protein run rather than extending it`() {
        val i = base.copy(dailyProtein = listOf(140.0, 140.0, null, 150.0))
        assertThat(InsightDigest.lines(i).none { it.startsWith("Protein under") }).isTrue()
    }

    @Test
    fun `absent sources are simply left out`() {
        val i = base.copy(sleepMinutesAvg = null, restingHrFirstWeek = null, stepsAvg = null, bodyFatPercent = null, weeklyAvgRpe = listOf(8.0))
        val text = InsightDigest.lines(i).joinToString("\n")
        assertThat(text).doesNotContain("Sleep")
        assertThat(text).doesNotContain("Resting heart rate")
        assertThat(text).doesNotContain("RPE")
    }

    @Test
    fun `fewer than three logged days is not enough to say anything`() {
        assertThat(InsightDigest.hasEnough(base.copy(dailyKcal = listOf(2_000.0, null, 1_900.0, null)))).isFalse()
        assertThat(InsightDigest.hasEnough(base)).isTrue()
    }

    @Test
    fun `partly logged days are reported apart and left out of the averages`() {
        val i = base.copy(
            kcalTarget = 2_110,
            proteinTarget = 212,
            dailyKcal = listOf(192.0, 150.0, 2_000.0, 120.0, null, 1_800.0),
            dailyProtein = listOf(2.0, 1.0, 190.0, 0.0, null, 180.0),
            days = 6,
        )
        val text = InsightDigest.lines(i).joinToString("\n")
        assertThat(text).contains("Days with food logged: 5 of 6 (2 complete)")
        assertThat(text).contains("3 partly logged days")
        assertThat(text).contains("averaging 1900 against a 2110 base target")
        assertThat(text).contains("the diary adds active calories on top")
        assertThat(text).contains("Protein on complete days: averaging 185 g")
    }

    @Test
    fun `no complete day means no intake average at all`() {
        val i = base.copy(dailyKcal = listOf(192.0, 150.0, 300.0, null), dailyProtein = listOf(1.0, 1.0, 5.0, null), days = 4)
        val text = InsightDigest.lines(i).joinToString("\n")
        assertThat(text).contains("(0 complete)")
        assertThat(text).contains("average intake is unknown")
        assertThat(text).doesNotContain("averaging 1")
        assertThat(text).doesNotContain("Calories on")
        assertThat(text).doesNotContain("Protein on")
        // Three days with some food is still enough to say something about sleep, steps and training.
        assertThat(InsightDigest.hasEnough(i)).isTrue()
    }

    @Test
    fun `a complete day is half the base target, or two meal slots with no target`() {
        assertThat(LoggedDay.isComplete(1_055.0, 1, 2_110)).isTrue()
        assertThat(LoggedDay.isComplete(1_054.0, 3, 2_110)).isFalse()
        assertThat(LoggedDay.isComplete(400.0, 2, null)).isTrue()
        assertThat(LoggedDay.isComplete(400.0, 1, null)).isFalse()
        assertThat(LoggedDay.isComplete(null, 4, 2_110)).isFalse()
        assertThat(LoggedDay.isComplete(0.0, 4, null)).isFalse()
    }

    @Test
    fun `without a target the meal slots decide`() {
        val i = base.copy(kcalTarget = null, dailyKcal = listOf(300.0, 300.0), dailyProtein = listOf(10.0, 10.0), dailyMealSlots = listOf(1, 2), days = 2)
        assertThat(InsightDigest.completeDays(i)).containsExactly(false, true).inOrder()
    }

    @Test
    fun `the prompt keeps partial logging out of intake and weighs health flags`() {
        val prompt = com.zeroindex.intake.data.ai.insight.InsightPrompts.system(emptySet())
        assertThat(prompt).contains("partly logged days are not intake")
        assertThat(prompt).contains("sleep under 6 hours")
        assertThat(prompt).contains("Never frame a single food")
    }
}
