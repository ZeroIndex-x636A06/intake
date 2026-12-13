package com.zeroindex.intake.domain.drinks

import com.zeroindex.intake.domain.model.MealSlot

/** What one drink log writes: the water (always) and, when the drink has nutrition, a food-log row in [nutritionSlot]. */
data class DrinkLogPlan(val hydrationMl: Double, val nutritionSlot: MealSlot?)

/**
 * The one rule for what logging a drink writes, shared by Drinks, Log food and Food detail (they all log through
 * `DrinkRepository.log`). Water counts once, always. The drink's calories, sugar and the rest are written once, as a
 * food-log row, only when the drink has any; that row sits in the meal the person chose, or in "no meal" (Drinks).
 */
object DrinkLogRule {
    /** The slot a drink's nutrition goes to: the chosen meal, or Drinks (no meal) when none was chosen. */
    fun slotFor(chosen: MealSlot?): MealSlot = chosen ?: MealSlot.DRINKS

    /** A drink with no calories, macros, sugar or sodium (water) writes no food row. */
    fun hasNutrition(kcal: Double, protein: Double, carbs: Double, fat: Double, sugar: Double, sodium: Double): Boolean =
        kcal > 0.0 || protein > 0.0 || carbs > 0.0 || fat > 0.0 || sugar > 0.0 || sodium > 0.0

    fun plan(volumeMl: Double, hasNutrition: Boolean, chosen: MealSlot?): DrinkLogPlan =
        DrinkLogPlan(hydrationMl = volumeMl, nutritionSlot = if (hasNutrition) slotFor(chosen) else null)
}
