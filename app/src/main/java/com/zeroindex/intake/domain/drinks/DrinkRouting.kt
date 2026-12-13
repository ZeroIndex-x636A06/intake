package com.zeroindex.intake.domain.drinks

/**
 * Which write a logged item takes. An item that is a drink by the food's own category (the stored `drinkCategory`, the same
 * flag Log food and the Drinks section use) goes through the one drink flow, `DrinkRepository.log`, so its water counts and
 * it is listed under Drinks. Everything else is a plain food row. Used by a meal template, so a template with Almond milk in
 * it logs the milk as a drink.
 */
object DrinkRouting {
    enum class Path { DRINK, FOOD }

    fun pathFor(drinkCategory: String?): Path = if (DrinkRule.isStoredDrink(drinkCategory)) Path.DRINK else Path.FOOD
}
