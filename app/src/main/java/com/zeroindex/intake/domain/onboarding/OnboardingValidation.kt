package com.zeroindex.intake.domain.onboarding

import com.zeroindex.intake.domain.goals.GoalBuilder
import com.zeroindex.intake.domain.goals.GoalInputs
import com.zeroindex.intake.domain.goals.GoalPlan
import com.zeroindex.intake.domain.goals.UserProfile
import com.zeroindex.intake.domain.text.NumberInput
import com.zeroindex.intake.domain.units.BodyWeight
import com.zeroindex.intake.domain.units.LengthUnit
import com.zeroindex.intake.domain.units.WeightUnit

/**
 * What each welcome-flow field accepts. A value outside the range is ignored (the field keeps what was saved), never
 * clamped, so a typo cannot silently become a plausible number.
 */
object OnboardingValidation {
    const val NAME_MAX = 40

    /** A display name: trimmed, runs of spaces collapsed, at most [NAME_MAX] characters; null when blank. */
    fun name(raw: String): String? =
        raw.trim().replace(Regex("\\s+"), " ").take(NAME_MAX).trim().ifEmpty { null }

    /** A birth year that makes the person between 10 and 100 years old. */
    fun birthYear(text: String, currentYear: Int): Int? =
        text.trim().toIntOrNull()?.takeIf { it in (currentYear - 100)..(currentYear - 10) }

    /** Height typed in [unit], returned in cm (the stored unit), between 100 and 250 cm. */
    fun heightCm(text: String, unit: LengthUnit): Double? =
        NumberInput.parse(text)?.let(unit::toCm)?.takeIf { it in 100.0..250.0 }

    /** Body weight typed in [unit], returned in kg (the stored unit), in the one shared plausible range ([BodyWeight]). */
    fun weightKg(text: String, unit: WeightUnit): Double? = BodyWeight.parseKg(text, unit)

    /** Body fat percent between 3 and 60. */
    fun bodyFat(text: String): Double? = NumberInput.parse(text)?.takeIf { it in 3.0..60.0 }

    /** Training days a week: 1 to 7. */
    fun trainingDays(days: Int): Int = days.coerceIn(com.zeroindex.intake.domain.goals.GoalDefaults.TRAINING_DAYS)
}

/** What the "Your numbers" step shows, decided from the answers alone. */
sealed interface TargetsPreview {
    data class Ready(
        val kcal: Int,
        val proteinG: Int,
        val carbsG: Int,
        val fatG: Int,
        val why: String,
    ) : TargetsPreview

    /** The answers still missing, by name, in the order the flow asks for them. */
    data class NeedsAnswers(val missing: List<String>) : TargetsPreview
}

/**
 * The hand-off from the answers to the daily targets. It runs the same [GoalBuilder] as "Your plan", so the numbers shown
 * for confirmation are the numbers that get applied. No AI, no network.
 */
object OnboardingTargets {
    /** The basics the energy formulas need, named for the person. Empty when a plan can be built. */
    fun missing(profile: UserProfile, hasWeighIn: Boolean): List<String> = buildList {
        if (profile.sex == null) add("sex")
        if (profile.birthYear == null) add("birth year")
        if (profile.heightCm == null) add("height")
        if (!hasWeighIn) add("current weight")
    }

    fun preview(profile: UserProfile, plan: GoalPlan?, hasWeighIn: Boolean): TargetsPreview {
        val missing = missing(profile, hasWeighIn)
        if (missing.isNotEmpty() || plan == null) {
            return TargetsPreview.NeedsAnswers(missing.ifEmpty { listOf("current weight") })
        }
        return TargetsPreview.Ready(
            kcal = plan.calories.kcal,
            proteinG = plan.macros.proteinG,
            carbsG = plan.macros.carbsG,
            fatG = plan.macros.fatG,
            why = plan.calories.why,
        )
    }

    /** The one-line summary stored with an applied plan. */
    fun summary(plan: GoalPlan): String = "${plan.calories.kcal} kcal, ${plan.macros.proteinG} g protein: ${plan.calories.why}"

    /** Builds the plan from [inputs]; null when the basics are missing. */
    fun build(inputs: GoalInputs?): GoalPlan? = inputs?.let(GoalBuilder::build)
}
