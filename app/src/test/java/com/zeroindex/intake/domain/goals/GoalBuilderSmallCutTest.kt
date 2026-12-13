package com.zeroindex.intake.domain.goals

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.roundToInt

/**
 * A small, mostly sedentary woman cutting: 21, 155 cm, 57.2 kg, one weekly class. Prints every plan so the numbers can
 * be read off the test report, and pins the ones the hand check worked out (Mifflin-St Jeor, floor 1.1 x BMR).
 */
class GoalBuilderSmallCutTest {

    private val profile = UserProfile(
        sex = Sex.FEMALE,
        birthYear = 2005,
        heightCm = 155.0,
        phase = Phase.CUT,
        trainingDaysPerWeek = 1,
    )

    private fun plan(activity: ActivityLevel, pace: Pace, days: Int = 1) = GoalBuilder.build(
        GoalInputs(profile = profile.copy(activity = activity, pace = pace, trainingDaysPerWeek = days), weightKg = 57.2, currentYear = 2026),
    )

    /** As the app builds it: ProfileRepository passes the Settings protein and fat (defaults 2.0 and 0.8 g/kg). */
    private fun appPlan(activity: ActivityLevel, pace: Pace) = GoalBuilder.build(
        GoalInputs(
            profile = profile.copy(activity = activity, pace = pace), weightKg = 57.2, currentYear = 2026,
            proteinPerKg = 2.0, fatPerKg = 0.8,
        ),
    )

    @Test
    fun `prints every pace and activity for the report`() {
        for (activity in listOf(ActivityLevel.SITTING, ActivityLevel.MIXED, ActivityLevel.STANDING)) {
            for (pace in Pace.entries) {
                val p = plan(activity, pace)
                println(
                    "${activity.label} / ${pace.label}: BMR ${p.bmr.kcal.roundToInt()}, factor ${"%.3f".format(p.activity.value)}, " +
                        "burn ${p.tdee.roundToInt()}, kcal ${p.kcal}, P ${p.macros.proteinG} C ${p.macros.carbsG} F ${p.macros.fatG}, " +
                        "water ${p.water.baseMl} ml (training day ${p.water.trainingDayMl}), " +
                        "${"%.2f".format(p.calories.kgPerWeek)} kg/week, why: ${p.calories.why}",
                )
                p.warnings.forEach { println("    ${it.level}: ${it.text}") }
            }
        }
    }

    @Test
    fun `resting burn and floor match the hand check`() {
        val p = plan(ActivityLevel.SITTING, Pace.GENTLE)
        // 10 x 57.2 + 6.25 x 155 - 5 x 21 - 161 = 1,274.75
        assertThat(p.bmr.kcal).isWithin(0.01).of(1_274.75)
        assertThat(p.activity.value).isWithin(1e-9).of(1.23)
        assertThat(p.tdee.roundToInt()).isEqualTo(1_568)
    }

    @Test
    fun `mostly sitting is held at the floor for every pace`() {
        val floor = (1_274.75 * PhasePlanner.FLOOR_OF_BMR).roundToInt()
        for (pace in Pace.entries) assertThat(plan(ActivityLevel.SITTING, pace).kcal).isEqualTo(floor)
    }

    @Test
    fun `on my feet gives gentle and steady their own numbers`() {
        // burn = 1,274.75 x 1.405 = 1,791
        assertThat(plan(ActivityLevel.STANDING, Pace.GENTLE).kcal).isEqualTo((1_791 * 0.85).roundToInt())
        assertThat(plan(ActivityLevel.STANDING, Pace.STEADY).kcal).isEqualTo((1_791 * 0.80).roundToInt())
    }

    @Test
    fun `at the floor the why line and the picker say the floor caps the pace`() {
        val p = plan(ActivityLevel.SITTING, Pace.GENTLE)
        assertThat(p.calories.cappedByFloor).isTrue()
        assertThat(p.calories.everyPaceCapped).isTrue()
        assertThat(p.calories.uncappedKcal).isEqualTo((1_568 * 0.85).roundToInt())
        assertThat(p.calories.why).startsWith("1,402 kcal is your safety floor (1.1 x calories at rest). A gentle cut (−15%")
        assertThat(p.calories.why).contains("caps your pace at −11%")
        assertThat(PhasePlanner.floorNote(p.calories)).contains("Gentle, Steady and Fast all give 1,402 kcal")
    }

    @Test
    fun `steady on my feet is not capped and says nothing about the floor`() {
        val p = plan(ActivityLevel.STANDING, Pace.STEADY)
        assertThat(p.calories.cappedByFloor).isFalse()
        assertThat(PhasePlanner.floorNote(p.calories)).isNull()
        assertThat(p.calories.why).isEqualTo("1,433 kcal = your estimated burn 1,791 − 20% for a steady cut.")
    }

    @Test
    fun `fast at the floor is capped while gentle is not, on my feet some days`() {
        // burn = 1,274.75 x (1.29 + 0.03) = 1,683; gentle 1,430 clears the floor, fast (1,262) does not.
        val gentle = plan(ActivityLevel.MIXED, Pace.GENTLE)
        assertThat(gentle.tdee.roundToInt()).isEqualTo(1_683)
        assertThat(gentle.kcal).isEqualTo(1_430) // 1,682.7 x 0.85, from the unrounded burn
        assertThat(gentle.calories.cappedByFloor).isFalse()
        val fast = plan(ActivityLevel.MIXED, Pace.FAST)
        assertThat(fast.calories.cappedByFloor).isTrue()
        assertThat(fast.calories.everyPaceCapped).isFalse()
        assertThat(PhasePlanner.floorNote(fast.calories)).contains("caps this pace at 1,402 kcal")
    }

    @Test
    fun `the floor never triggers the fast loss warning`() {
        for (activity in ActivityLevel.entries) for (pace in Pace.entries) {
            assertThat(plan(activity, pace).warnings.map { it.text }.none { "1% limit" in it }).isTrue()
        }
    }

    @Test
    fun `macros at the floor`() {
        val m = plan(ActivityLevel.SITTING, Pace.GENTLE).macros
        assertThat(m.proteinG).isEqualTo((57.2 * 2.4).roundToInt())
        assertThat(m.fatG).isEqualTo((57.2 * 0.7).roundToInt())
        assertThat(m.gramsKcal).isWithin(4).of(1_402)
    }

    @Test
    fun `with the app's default Settings protein and fat`() {
        for (activity in listOf(ActivityLevel.SITTING, ActivityLevel.MIXED)) {
            val p = appPlan(activity, Pace.GENTLE)
            println("App defaults, ${activity.label} / Gentle: kcal ${p.kcal}, P ${p.macros.proteinG} C ${p.macros.carbsG} F ${p.macros.fatG}")
            p.warnings.forEach { println("    ${it.level}: ${it.text}") }
        }
        val m = appPlan(ActivityLevel.MIXED, Pace.GENTLE).macros
        assertThat(m.proteinG).isEqualTo(114) // 2.0 x 57.2
        assertThat(m.fatG).isEqualTo(46) // 0.8 x 57.2
    }
}
