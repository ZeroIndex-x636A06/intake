package com.zeroindex.intake.domain.goals

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TrainingDaysTest {

    private val base = UserProfile(sex = Sex.FEMALE, birthYear = 2005, heightCm = 155.0, trainingDaysPerWeek = 4)

    @Test
    fun `zero and one day can be chosen and are kept`() {
        assertThat(base.withTrainingDays(0).trainingDaysPerWeek).isEqualTo(0)
        assertThat(base.withTrainingDays(1).trainingDaysPerWeek).isEqualTo(1)
        assertThat(base.withTrainingDays(9).trainingDaysPerWeek).isEqualTo(7)
        assertThat(base.withTrainingDays(-1).trainingDaysPerWeek).isEqualTo(0)
    }

    @Test
    fun `weekdays survive only when they still match the count`() {
        val withDays = base.copy(trainingDaysPerWeek = 2, trainingWeekdays = setOf(1, 4))
        assertThat(withDays.withTrainingDays(2).trainingWeekdays).containsExactly(1, 4)
        assertThat(withDays.withTrainingDays(1).trainingWeekdays).isEmpty()
    }

    @Test
    fun `ticking one weekday makes the count one`() {
        val p = base.copy(trainingDaysPerWeek = 4).withTrainingWeekdayToggled(3)
        assertThat(p.trainingWeekdays).containsExactly(3)
        assertThat(p.trainingDaysPerWeek).isEqualTo(1)
    }

    @Test
    fun `clearing every weekday keeps the count`() {
        val p = base.copy(trainingDaysPerWeek = 1, trainingWeekdays = setOf(3)).withTrainingWeekdayToggled(3)
        assertThat(p.trainingWeekdays).isEmpty()
        assertThat(p.trainingDaysPerWeek).isEqualTo(1)
    }

    @Test
    fun `the training bonus uses the count the person sees`() {
        val p = base.copy(trainingDaysPerWeek = 4).withTrainingWeekdayToggled(3)
        val factor = EnergyModel.activityFactor(p.activity, p.trainingDaysPerWeek, null)
        assertThat(factor.value).isWithin(1e-9).of(ActivityLevel.SITTING.factor + EnergyModel.TRAINING_DAY_FACTOR)
    }

    @Test
    fun `zero days spreads to no weekdays`() {
        assertThat(GoalDefaults.spreadWeekdays(0)).isEmpty()
        assertThat(base.copy(trainingDaysPerWeek = 0).effectiveTrainingWeekdays).isEmpty()
        assertThat(GoalDefaults.spreadWeekdays(1)).containsExactly(3)
    }
}
