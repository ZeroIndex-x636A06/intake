package com.zeroindex.intake.domain.onboarding

import com.zeroindex.intake.domain.goals.ActivityLevel
import com.zeroindex.intake.domain.goals.GoalInputs
import com.zeroindex.intake.domain.goals.Phase
import com.zeroindex.intake.domain.goals.Sex
import com.zeroindex.intake.domain.goals.UserProfile
import com.zeroindex.intake.domain.units.LengthUnit
import com.zeroindex.intake.domain.units.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingValidationTest {

    // --- Fields ----------------------------------------------------------------------------

    @Test
    fun nameIsTrimmedCollapsedAndCapped() {
        assertEquals("Sam Lee", OnboardingValidation.name("  Sam    Lee  "))
        assertNull(OnboardingValidation.name("   "))
        assertEquals(OnboardingValidation.NAME_MAX, OnboardingValidation.name("x".repeat(80))!!.length)
    }

    @Test
    fun birthYearMustMakeThePersonTenToAHundredYearsOld() {
        assertEquals(1990, OnboardingValidation.birthYear("1990", 2026))
        assertEquals(1926, OnboardingValidation.birthYear("1926", 2026))
        assertEquals(2016, OnboardingValidation.birthYear("2016", 2026))
        assertNull(OnboardingValidation.birthYear("1925", 2026))
        assertNull(OnboardingValidation.birthYear("2020", 2026))
        assertNull(OnboardingValidation.birthYear("abc", 2026))
        assertNull(OnboardingValidation.birthYear("", 2026))
    }

    @Test
    fun heightIsConvertedToCentimetresAndRangeChecked() {
        assertEquals(178.0, OnboardingValidation.heightCm("178", LengthUnit.CENTIMETRES)!!, 0.001)
        assertEquals(177.8, OnboardingValidation.heightCm("70", LengthUnit.INCHES)!!, 0.01)
        assertNull(OnboardingValidation.heightCm("70", LengthUnit.CENTIMETRES))
        assertNull(OnboardingValidation.heightCm("300", LengthUnit.CENTIMETRES))
        assertNull(OnboardingValidation.heightCm("x", LengthUnit.INCHES))
    }

    @Test
    fun weightIsConvertedToKilogramsAndRangeChecked() {
        assertEquals(75.0, OnboardingValidation.weightKg("75", WeightUnit.KILOGRAMS)!!, 0.001)
        assertEquals(77.11, OnboardingValidation.weightKg("170", WeightUnit.POUNDS)!!, 0.01)
        assertNull(OnboardingValidation.weightKg("0", WeightUnit.KILOGRAMS))
        assertNull(OnboardingValidation.weightKg("-5", WeightUnit.KILOGRAMS))
        assertNull(OnboardingValidation.weightKg("10", WeightUnit.KILOGRAMS))
        assertNull(OnboardingValidation.weightKg("900", WeightUnit.KILOGRAMS))
    }

    @Test
    fun bodyFatAndTrainingDaysAreBounded() {
        assertEquals(18.5, OnboardingValidation.bodyFat("18.5")!!, 0.001)
        assertNull(OnboardingValidation.bodyFat("2"))
        assertNull(OnboardingValidation.bodyFat("61"))
        assertEquals(0, OnboardingValidation.trainingDays(0))
        assertEquals(0, OnboardingValidation.trainingDays(-3))
        assertEquals(1, OnboardingValidation.trainingDays(1))
        assertEquals(7, OnboardingValidation.trainingDays(12))
        assertEquals(4, OnboardingValidation.trainingDays(4))
    }

    // --- Step order and gating -------------------------------------------------------------

    @Test
    fun theFlowAsksForEverythingTheAppNeedsInOrder() {
        val order = OnboardingFlow.steps
        fun at(step: OnboardingStep) = order.indexOf(step)
        assertEquals(OnboardingStep.WELCOME, order.first())
        assertEquals(OnboardingStep.DONE, order.last())
        assertTrue(at(OnboardingStep.NAME) < at(OnboardingStep.UNITS))
        assertTrue(at(OnboardingStep.UNITS) < at(OnboardingStep.ABOUT_YOU))
        assertTrue(at(OnboardingStep.ABOUT_YOU) < at(OnboardingStep.ACTIVITY))
        assertTrue(at(OnboardingStep.ACTIVITY) < at(OnboardingStep.GOAL))
        assertTrue(at(OnboardingStep.GOAL) < at(OnboardingStep.EQUIPMENT))
        assertTrue(at(OnboardingStep.EQUIPMENT) < at(OnboardingStep.ALLERGENS))
        assertTrue(at(OnboardingStep.ALLERGENS) < at(OnboardingStep.HEALTH))
        // The numbers are shown for confirmation after every answer they depend on, and before choosing how to start.
        assertTrue(at(OnboardingStep.GOAL) < at(OnboardingStep.TARGETS))
        assertTrue(at(OnboardingStep.EQUIPMENT) < at(OnboardingStep.TARGETS))
        assertTrue(at(OnboardingStep.TARGETS) < at(OnboardingStep.HOW_TO_START))
    }

    @Test
    fun everyQuestionStepCanBeSkippedExceptAllergens() {
        val unskippable = OnboardingFlow.steps.filterNot { OnboardingFlow.canSkip(it) }.toSet()
        assertEquals(setOf(OnboardingStep.WELCOME, OnboardingStep.ALLERGENS, OnboardingStep.DONE), unskippable)
        // A skipped optional step moves on and leaves its answers alone.
        assertEquals(OnboardingStep.UNITS, OnboardingFlow.skip(OnboardingStep.NAME))
        assertEquals(OnboardingStep.ALLERGENS, OnboardingFlow.skip(OnboardingStep.ALLERGENS))
    }

    @Test
    fun allergensNeedAnExplicitDecisionToContinue() {
        assertFalse(OnboardingFlow.canContinue(OnboardingStep.ALLERGENS, allergensDecided = false))
        assertTrue(OnboardingFlow.canContinue(OnboardingStep.ALLERGENS, allergensDecided = true))
        OnboardingFlow.steps.filter { it != OnboardingStep.ALLERGENS }.forEach {
            assertTrue(OnboardingFlow.canContinue(it, allergensDecided = false))
        }
    }

    @Test
    fun stepsAddedLaterStillResumeFromAnOlderSavedKey() {
        // A step saved by the earlier nine-step flow resumes on the same step in the new one.
        listOf("welcome", "units", "about_you", "goal", "equipment", "allergens", "how_to_start", "plans", "extras", "done")
            .forEach { assertEquals(it, OnboardingFlow.resume(it).key) }
    }

    // --- Target hand-off -------------------------------------------------------------------

    private val profile = UserProfile(
        sex = Sex.MALE,
        birthYear = 1990,
        heightCm = 180.0,
        activity = ActivityLevel.STANDING,
        phase = Phase.MAINTAIN,
    )

    @Test
    fun missingBasicsAreNamedInTheOrderTheyAreAsked() {
        assertEquals(listOf("sex", "birth year", "height", "current weight"), OnboardingTargets.missing(UserProfile(), hasWeighIn = false))
        assertEquals(listOf("current weight"), OnboardingTargets.missing(profile, hasWeighIn = false))
        assertTrue(OnboardingTargets.missing(profile, hasWeighIn = true).isEmpty())
    }

    @Test
    fun withoutAllTheBasicsThePreviewAsksForThemAndBuildsNothing() {
        val preview = OnboardingTargets.preview(UserProfile(), plan = null, hasWeighIn = false)
        assertTrue(preview is TargetsPreview.NeedsAnswers)
        assertEquals(4, (preview as TargetsPreview.NeedsAnswers).missing.size)
        assertNull(OnboardingTargets.build(null))
    }

    @Test
    fun theNumbersShownAreTheNumbersThatWouldBeApplied() {
        val inputs = GoalInputs(profile = profile, weightKg = 80.0, currentYear = 2026)
        val plan = OnboardingTargets.build(inputs)!!
        val preview = OnboardingTargets.preview(profile, plan, hasWeighIn = true) as TargetsPreview.Ready
        assertEquals(plan.calories.kcal, preview.kcal)
        assertEquals(plan.macros.proteinG, preview.proteinG)
        assertEquals(plan.macros.carbsG, preview.carbsG)
        assertEquals(plan.macros.fatG, preview.fatG)
        assertTrue(preview.kcal in 1200..5000)
        assertTrue(OnboardingTargets.summary(plan).startsWith("${plan.calories.kcal} kcal, ${plan.macros.proteinG} g protein"))
    }

    @Test
    fun theTargetsReactToTheAnswers() {
        val base = OnboardingTargets.build(GoalInputs(profile, 80.0, 2026))!!
        val cut = OnboardingTargets.build(GoalInputs(profile.copy(phase = Phase.CUT), 80.0, 2026))!!
        val bulk = OnboardingTargets.build(GoalInputs(profile.copy(phase = Phase.BULK), 80.0, 2026))!!
        assertTrue(cut.calories.kcal < base.calories.kcal)
        assertTrue(bulk.calories.kcal > base.calories.kcal)
    }

    @Test
    fun aPlanWithoutAWeighInIsNotShown() {
        val inputs = GoalInputs(profile = profile, weightKg = 80.0, currentYear = 2026)
        val plan = OnboardingTargets.build(inputs)
        assertTrue(OnboardingTargets.preview(profile, plan, hasWeighIn = false) is TargetsPreview.NeedsAnswers)
    }
}
