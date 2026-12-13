package com.zeroindex.intake.domain.log

import com.zeroindex.intake.domain.model.MealSlot
import java.time.LocalTime

/**
 * The one rule for "which meal is it now": Breakfast from 04:00, Lunch from 10:00, Dinner from 15:00, Snack from 21:00 until 04:00.
 * Today's Log food button, the "+" sheet, tag taps and the quick log all use it, so they never disagree. Pure Kotlin.
 */
object MealClock {
    fun slotForHour(hour: Int): MealSlot = when {
        hour < 4 -> MealSlot.SNACK
        hour < 10 -> MealSlot.BREAKFAST
        hour < 15 -> MealSlot.LUNCH
        hour < 21 -> MealSlot.DINNER
        else -> MealSlot.SNACK
    }

    fun slotFor(time: LocalTime): MealSlot = slotForHour(time.hour)
}
