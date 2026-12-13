package com.zeroindex.intake.domain.goals

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WorkoutTopUpTest {

    private val bmr = 1_274.75

    @Test
    fun `allowance is one session's share of the training bonus`() {
        // 0.03 x 7 x 1,274.75 = 267.7
        assertThat(WorkoutTopUp.allowancePerSession(bmr, 1)).isEqualTo(268)
        // The weekly bonus grows with the days, and so do the sessions: each still covers the same share.
        assertThat(WorkoutTopUp.allowancePerSession(bmr, 4)).isEqualTo(268)
        assertThat(WorkoutTopUp.allowancePerSession(bmr, 0)).isEqualTo(0)
    }

    @Test
    fun `allowance over a week equals the bonus the activity factor added`() {
        val days = 3
        val weeklyBonus = EnergyModel.TRAINING_DAY_FACTOR * days * bmr * 7
        assertThat(WorkoutTopUp.allowancePerSession(bmr, days) * days.toDouble()).isWithin(2.0).of(weeklyBonus)
    }

    @Test
    fun `a pilates class inside the allowance adds nothing`() {
        val top = WorkoutTopUp.of(netKcal = 180.0, bmrKcal = bmr, trainingDaysPerWeek = 1)
        assertThat(top.addedKcal).isEqualTo(0)
        assertThat(top.line).contains("already counted")
    }

    @Test
    fun `only the burn above the allowance is added`() {
        val top = WorkoutTopUp.of(netKcal = 400.0, bmrKcal = bmr, trainingDaysPerWeek = 1)
        assertThat(top.addedKcal).isEqualTo(400 - 268)
        assertThat(top.line).isEqualTo(
            "Includes +132 kcal from today's workout: it burned 400, and your plan already counts 268 for a training day.",
        )
    }

    @Test
    fun `no training days in the plan adds the whole workout`() {
        val top = WorkoutTopUp.of(netKcal = 250.0, bmrKcal = bmr, trainingDaysPerWeek = 0)
        assertThat(top.addedKcal).isEqualTo(250)
        assertThat(top.line).isEqualTo("Includes +250 kcal from today's workout.")
    }

    @Test
    fun `unknown resting burn keeps the old behaviour`() {
        assertThat(WorkoutTopUp.of(netKcal = 250.0, bmrKcal = null, trainingDaysPerWeek = 3).addedKcal).isEqualTo(250)
    }

    @Test
    fun `no workout means no line and nothing added`() {
        val top = WorkoutTopUp.of(netKcal = null, bmrKcal = bmr, trainingDaysPerWeek = 1)
        assertThat(top).isEqualTo(WorkoutTopUp.NONE)
        assertThat(top.line).isNull()
        assertThat(WorkoutTopUp.of(netKcal = -20.0, bmrKcal = bmr, trainingDaysPerWeek = 1).addedKcal).isEqualTo(0)
    }
}
