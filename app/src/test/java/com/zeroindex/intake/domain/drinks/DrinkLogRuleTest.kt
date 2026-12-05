package com.zeroindex.intake.domain.drinks

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import org.junit.Test

class DrinkLogRuleTest {
    @Test
    fun `no chosen meal means no meal`() {
        assertThat(DrinkLogRule.slotFor(null)).isEqualTo(MealSlot.DRINKS)
        assertThat(DrinkLogRule.slotFor(MealSlot.LUNCH)).isEqualTo(MealSlot.LUNCH)
    }

    @Test
    fun `a drink with calories counts the water once and writes its nutrition to the chosen meal`() {
        val plan = DrinkLogRule.plan(volumeMl = 355.0, hasNutrition = true, chosen = MealSlot.LUNCH)
        assertThat(plan.hydrationMl).isEqualTo(355.0)
        assertThat(plan.nutritionSlot).isEqualTo(MealSlot.LUNCH)
    }

    @Test
    fun `the same drink from Drinks with no meal writes its nutrition to no meal`() {
        val plan = DrinkLogRule.plan(355.0, hasNutrition = true, chosen = null)
        assertThat(plan.hydrationMl).isEqualTo(355.0)
        assertThat(plan.nutritionSlot).isEqualTo(MealSlot.DRINKS)
    }

    @Test
    fun `water writes hydration only, in a meal or not`() {
        assertThat(DrinkLogRule.plan(500.0, hasNutrition = false, chosen = MealSlot.DINNER).nutritionSlot).isNull()
        assertThat(DrinkLogRule.plan(500.0, hasNutrition = false, chosen = null).nutritionSlot).isNull()
        assertThat(DrinkLogRule.plan(500.0, hasNutrition = false, chosen = null).hydrationMl).isEqualTo(500.0)
    }

    @Test
    fun `any calorie macro sugar or sodium counts as nutrition`() {
        assertThat(DrinkLogRule.hasNutrition(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)).isFalse()
        assertThat(DrinkLogRule.hasNutrition(0.0, 0.0, 0.0, 0.0, 0.1, 0.0)).isTrue()
        assertThat(DrinkLogRule.hasNutrition(0.0, 0.0, 0.0, 0.0, 0.0, 5.0)).isTrue()
        assertThat(DrinkLogRule.hasNutrition(42.0, 0.0, 0.0, 0.0, 0.0, 0.0)).isTrue()
    }
}
