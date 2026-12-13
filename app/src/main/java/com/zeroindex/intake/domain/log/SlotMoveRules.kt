package com.zeroindex.intake.domain.log

import com.zeroindex.intake.domain.model.MealSlot

/**
 * Where a diary entry may be moved or copied. Drinks is not a place to put food: a drink there has a water row beside it
 * (the one drink flow), and a plain food entry would not. So nothing is moved into Drinks; a drink can only change which
 * meal it is with.
 */
object SlotMoveRules {
    /** The slots a picker offers for an entry now in [from]. */
    fun targets(from: MealSlot): List<MealSlot> = MealSlot.MEALS

    fun allowed(from: MealSlot, to: MealSlot): Boolean = to != MealSlot.DRINKS || from == MealSlot.DRINKS
}
