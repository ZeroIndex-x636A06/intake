package com.zeroindex.intake.domain.goals

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Different people with different goals, built the way the app builds them (ProfileRepository passes the Settings
 * protein and fat, defaults 2.0 and 0.8 g/kg). Every plan must pass the same sanity rules; anything that breaks one is
 * a plan that would not work for that person.
 */
class GoalPersonasTest {

    data class Persona(
        val name: String,
        val sex: Sex,
        val age: Int,
        val heightCm: Double,
        val weightKg: Double,
        val phase: Phase,
        val pace: Pace = Pace.STEADY,
        val activity: ActivityLevel = ActivityLevel.SITTING,
        val trainingDays: Int = 0,
        val bodyFat: Double? = null,
        val lifeStage: LifeStage = LifeStage.NONE,
        val trimester: Int = 1,
    ) {
        val bmi: Double get() = weightKg / (heightCm / 100) / (heightCm / 100)
    }

    private val year = 2026

    private val personas = listOf(
        Persona("Stylist, recomp", Sex.FEMALE, 21, 155.0, 57.2, Phase.RECOMP, Pace.GENTLE, ActivityLevel.MIXED, 1),
        Persona("Stylist, maintain", Sex.FEMALE, 21, 155.0, 57.2, Phase.MAINTAIN, activity = ActivityLevel.MIXED, trainingDays = 1),
        Persona("Stylist, cut", Sex.FEMALE, 21, 155.0, 57.2, Phase.CUT, Pace.GENTLE, ActivityLevel.MIXED, 1),
        Persona("Man with obesity starting out", Sex.MALE, 40, 178.0, 130.0, Phase.CUT),
        Persona("Woman with obesity, walks twice a week", Sex.FEMALE, 35, 165.0, 105.0, Phase.CUT, Pace.GENTLE, trainingDays = 2),
        Persona("Small woman of 70 cutting", Sex.FEMALE, 70, 150.0, 50.0, Phase.CUT, Pace.GENTLE),
        Persona("Underweight woman asking to cut", Sex.FEMALE, 24, 165.0, 48.0, Phase.CUT),
        Persona("Underweight man gaining", Sex.MALE, 22, 183.0, 58.0, Phase.BULK, trainingDays = 3),
        Persona("Lean lifter, lean bulk", Sex.MALE, 25, 180.0, 75.0, Phase.LEAN_BULK, activity = ActivityLevel.STANDING, trainingDays = 5),
        Persona("Teen athlete asking to cut", Sex.MALE, 16, 175.0, 65.0, Phase.CUT, trainingDays = 6),
        Persona("Teen gaining", Sex.MALE, 16, 175.0, 65.0, Phase.LEAN_BULK, trainingDays = 4),
        Persona("Runner, maintain", Sex.FEMALE, 30, 168.0, 60.0, Phase.MAINTAIN, activity = ActivityLevel.STANDING, trainingDays = 6),
        Persona("Man of 68, recomp", Sex.MALE, 68, 175.0, 82.0, Phase.RECOMP, Pace.GENTLE, trainingDays = 3),
        Persona("Heavy lifter with body fat known", Sex.MALE, 30, 180.0, 100.0, Phase.CUT, trainingDays = 5, bodyFat = 15.0),
        Persona("Heavy lifter, body fat unknown", Sex.MALE, 30, 180.0, 100.0, Phase.CUT, trainingDays = 5),
        Persona("Physical job, maintain", Sex.MALE, 45, 175.0, 90.0, Phase.MAINTAIN, activity = ActivityLevel.PHYSICAL),
        Persona("Pregnant, second trimester, asking to cut", Sex.FEMALE, 29, 165.0, 68.0, Phase.CUT, trainingDays = 2, lifeStage = LifeStage.PREGNANT, trimester = 2),
        Persona("Pregnant, third trimester, maintain", Sex.FEMALE, 33, 160.0, 75.0, Phase.MAINTAIN, lifeStage = LifeStage.PREGNANT, trimester = 3),
        Persona("Breastfeeding, asking to cut", Sex.FEMALE, 31, 168.0, 72.0, Phase.CUT, Pace.FAST, ActivityLevel.MIXED, 1, lifeStage = LifeStage.BREASTFEEDING),
    )

    private fun build(p: Persona) = GoalBuilder.build(
        GoalInputs(
            profile = UserProfile(
                sex = p.sex, birthYear = year - p.age, heightCm = p.heightCm, bodyFatPercent = p.bodyFat,
                phase = p.phase, pace = p.pace, activity = p.activity, trainingDaysPerWeek = p.trainingDays,
                lifeStage = p.lifeStage, trimester = p.trimester,
            ),
            weightKg = p.weightKg, currentYear = year, proteinPerKg = 2.0, fatPerKg = 0.8,
        ),
    )

    /** The rules every plan must keep. Returns what broke, empty when the plan is fine. */
    private fun problems(p: Persona): List<String> {
        val plan = build(p)
        val m = plan.macros
        val kcal = plan.kcal
        val burn = plan.tdee.roundToInt()
        val floor = (plan.bmr.kcal * PhasePlanner.FLOOR_OF_BMR).roundToInt()
        val texts = plan.warnings.map { it.text }
        val out = mutableListOf<String>()
        fun check(ok: Boolean, what: String) { if (!ok) out += what }

        check(kcal >= floor, "kcal $kcal is under the floor $floor")
        check(abs(m.gramsKcal - kcal) <= 10, "macros add to ${m.gramsKcal}, not $kcal")
        check(m.fatG * 9 >= 0.2 * kcal - 9, "fat ${m.fatG} g is under 20% of kcal")
        check(m.fatG * 9 <= 0.4 * kcal, "fat ${m.fatG} g is over 40% of kcal")
        check(m.proteinG * 4 <= 0.4 * kcal, "protein ${m.proteinG} g is over 40% of kcal")
        check(m.carbsG >= 50, "carbs ${m.carbsG} g are under 50 g")
        val perKg = m.proteinG / p.weightKg
        check(perKg in 0.8..2.6, "protein ${"%.2f".format(perKg)} g per kg of body weight")
        check(m.proteinG <= 220, "protein ${m.proteinG} g is more than anyone needs")

        val losing = p.phase.losesWeight || p.phase == Phase.RECOMP
        val noDeficit = p.age < PhasePlanner.ADULT_AGE || p.bmi < PhasePlanner.UNDERWEIGHT_BMI
        val stageExtra = LifeStageNeeds.extraKcal(p.lifeStage, p.trimester)
        when {
            p.lifeStage != LifeStage.NONE ->
                check(kcal >= (plan.tdee + stageExtra).roundToInt(), "$kcal is under the burn $burn plus $stageExtra for ${p.lifeStage.label.lowercase()}")
            losing && noDeficit -> check(kcal >= burn, "a deficit ($kcal under a burn of $burn) for someone who should not diet")
            p.phase == Phase.CUT -> {
                check(kcal < burn, "a cut at $kcal is not under the burn $burn")
                check(-plan.calories.percentBodyWeightPerWeek <= PhasePlanner.FAST_LOSS_PERCENT || texts.any { "1% limit" in it }, "loses over 1% a week with no warning")
            }
            p.phase == Phase.RECOMP -> check(kcal <= burn && kcal >= burn * 0.88, "a recomp at $kcal is not a small deficit from $burn")
            p.phase == Phase.MAINTAIN -> check(kcal == burn, "maintenance $kcal is not the burn $burn")
            p.phase == Phase.LEAN_BULK || p.phase == Phase.BULK -> check(kcal > burn, "a gain phase at $kcal is not over the burn $burn")
        }
        val lowIntake = if (p.sex == Sex.FEMALE) PhasePlanner.LOW_INTAKE_FEMALE else PhasePlanner.LOW_INTAKE_MALE
        if (kcal < lowIntake) check(texts.any { "vitamins and minerals" in it }, "eats $kcal kcal, under $lowIntake, with no warning")
        return out
    }

    @Test
    fun `every persona gets a plan that works for them`() {
        val failures = mutableListOf<String>()
        for (p in personas) {
            val plan = build(p)
            println(
                "${p.name} (BMI ${"%.1f".format(p.bmi)}): burn ${plan.tdee.roundToInt()}, kcal ${plan.kcal}, " +
                    "P ${plan.macros.proteinG} C ${plan.macros.carbsG} F ${plan.macros.fatG}, " +
                    "${"%+.2f".format(plan.calories.kgPerWeek)} kg/week",
            )
            plan.warnings.filter { it.level == WarningLevel.WARN }.forEach { println("    WARN: ${it.text}") }
            problems(p).forEach { failures += "${p.name}: $it" }
        }
        assertWithMessage(failures.joinToString("\n")).that(failures).isEmpty()
    }
}
