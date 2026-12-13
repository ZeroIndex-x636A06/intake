package com.zeroindex.intake.domain.nutrition

import com.zeroindex.intake.domain.model.MealSlot

/**
 * Which of a day's entries sit under a meal and which sit under Drinks. A drink is listed once, in Drinks, whichever meal it
 * was logged for; it is never also under the meal, so a meal's own list and subtotal leave it out. The day's totals add up
 * every entry once and are not touched by this.
 *
 * A drink is an entry in the Drinks slot (logged from the Drinks screen: no meal) or an entry whose water row links to it
 * ([drinkLinked]: logged for a meal from Log food or Food detail). Its meal is the slot it was logged in, when that is a meal.
 */
object DiaryGrouping {
    fun isDrink(slot: MealSlot, drinkLinked: Boolean): Boolean = slot == MealSlot.DRINKS || drinkLinked

    /** The meal a drink was logged for, or null for a drink with no meal. */
    fun mealOfDrink(slot: MealSlot): MealSlot? = slot.takeIf { it != MealSlot.DRINKS }

    /** The small label on a drink's row: "with Lunch"; null for a drink with no meal. */
    fun mealLabel(slot: MealSlot): String? = mealOfDrink(slot)?.let { "with ${name(it)}" }

    /** The entries under [meal]: its foods only. */
    fun <T> inMeal(entries: List<T>, meal: MealSlot, slotOf: (T) -> MealSlot, drinkLinked: (T) -> Boolean): List<T> =
        entries.filter { slotOf(it) == meal && !isDrink(slotOf(it), drinkLinked(it)) }

    /** Every drink of the day, wherever it was logged from, in the order given. */
    fun <T> drinks(entries: List<T>, slotOf: (T) -> MealSlot, drinkLinked: (T) -> Boolean): List<T> =
        entries.filter { isDrink(slotOf(it), drinkLinked(it)) }

    /** Entry id to its "with Lunch" label, for the drinks that were logged for a meal. */
    fun <T> labels(drinks: List<T>, id: (T) -> String, slotOf: (T) -> MealSlot): Map<String, String> =
        drinks.mapNotNull { e -> mealLabel(slotOf(e))?.let { id(e) to it } }.toMap()

    private fun name(slot: MealSlot): String = when (slot) {
        MealSlot.BREAKFAST -> "Breakfast"
        MealSlot.LUNCH -> "Lunch"
        MealSlot.DINNER -> "Dinner"
        MealSlot.SNACK -> "Snacks"
        MealSlot.DRINKS -> "Drinks"
    }
}
