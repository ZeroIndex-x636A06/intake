package com.zeroindex.intake.domain.goals

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.roundToInt

class LifeStageNeedsTest {

    private val her = UserProfile(
        sex = Sex.FEMALE, birthYear = 2005, heightCm = 155.0, phase = Phase.CUT, pace = Pace.GENTLE,
        activity = ActivityLevel.MIXED, trainingDaysPerWeek = 1,
    )

    private fun plan(p: UserProfile, adaptive: MeasuredEnergy.Adaptive? = null) = GoalBuilder.build(
        GoalInputs(profile = p, weightKg = 57.2, currentYear = 2026, adaptive = adaptive, proteinPerKg = 2.0, fatPerKg = 0.8),
    )

    @Test
    fun `extra calories by trimester and while breastfeeding`() {
        assertThat(LifeStageNeeds.extraKcal(LifeStage.PREGNANT, 1)).isEqualTo(0)
        assertThat(LifeStageNeeds.extraKcal(LifeStage.PREGNANT, 2)).isEqualTo(340)
        assertThat(LifeStageNeeds.extraKcal(LifeStage.PREGNANT, 3)).isEqualTo(452)
        assertThat(LifeStageNeeds.extraKcal(LifeStage.BREASTFEEDING, 1)).isEqualTo(330)
        assertThat(LifeStageNeeds.extraKcal(LifeStage.NONE, 2)).isEqualTo(0)
    }

    @Test
    fun `a cut while pregnant becomes the burn plus the trimester's extra`() {
        for (t in 1..3) {
            val p = plan(her.copy(lifeStage = LifeStage.PREGNANT, trimester = t))
            val burn = p.tdee
            assertThat(p.kcal).isEqualTo((burn + LifeStageNeeds.extraKcal(LifeStage.PREGNANT, t)).roundToInt())
            assertThat(p.calories.noDeficitWhy).isEqualTo("while pregnant")
            assertThat(p.warnings.any { it.text.startsWith("Pregnant:") }).isTrue()
        }
        assertThat(plan(her.copy(lifeStage = LifeStage.PREGNANT, trimester = 2)).calories.why)
            .isEqualTo("2,023 kcal = your estimated burn 1,683 + 340 for the second trimester of pregnancy.")
    }

    @Test
    fun `a cut while breastfeeding becomes the burn plus 330`() {
        val p = plan(her.copy(lifeStage = LifeStage.BREASTFEEDING))
        assertThat(p.kcal).isEqualTo((p.tdee + 330).roundToInt())
        assertThat(p.warnings.any { it.text.startsWith("Breastfeeding:") }).isTrue()
    }

    @Test
    fun `a bulk above the stage's need is kept`() {
        val bulk = plan(her.copy(phase = Phase.BULK, pace = Pace.FAST, lifeStage = LifeStage.BREASTFEEDING))
        assertThat(bulk.kcal).isEqualTo((bulk.tdee * 1.2).roundToInt())
    }

    @Test
    fun `water adds 300 ml pregnant and 700 ml breastfeeding`() {
        val none = plan(her).water.baseMl
        assertThat(plan(her.copy(lifeStage = LifeStage.PREGNANT)).water.baseMl).isEqualTo(none + 300)
        assertThat(plan(her.copy(lifeStage = LifeStage.BREASTFEEDING)).water.baseMl).isEqualTo(none + 700)
    }

    @Test
    fun `the measured burn is set aside in pregnancy only`() {
        val adaptive = MeasuredEnergy.Adaptive(2_000.0, com.zeroindex.intake.domain.model.TdeeConfidence.HIGH)
        assertThat(plan(her.copy(lifeStage = LifeStage.PREGNANT), adaptive).tdeeSource).isEqualTo(TdeeSource.ESTIMATE)
        assertThat(plan(her.copy(lifeStage = LifeStage.BREASTFEEDING), adaptive).tdeeSource).isEqualTo(TdeeSource.MEASURED)
    }

    @Test
    fun `only a woman's answer counts`() {
        val man = her.copy(sex = Sex.MALE, lifeStage = LifeStage.PREGNANT)
        assertThat(man.activeLifeStage).isEqualTo(LifeStage.NONE)
        assertThat(plan(man).calories.noDeficitWhy).isNull()
    }

    @Test
    fun `the daily water card adds the same amount`() {
        val base = com.zeroindex.intake.domain.hydration.HydrationPlan.compose(null, 57.2, dynamic = false)
        val pregnant = com.zeroindex.intake.domain.hydration.HydrationPlan.compose(null, 57.2, dynamic = false, lifeStage = LifeStage.PREGNANT)
        assertThat(pregnant.totalMl - base.totalMl).isEqualTo(300.0)
        val nursing = com.zeroindex.intake.domain.hydration.HydrationPlan.compose(null, 57.2, dynamic = true, lifeStage = LifeStage.BREASTFEEDING)
        assertThat(nursing.adjustments.first().ml).isEqualTo(700.0)
    }
}
