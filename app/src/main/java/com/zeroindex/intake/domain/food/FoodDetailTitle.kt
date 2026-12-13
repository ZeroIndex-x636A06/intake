package com.zeroindex.intake.domain.food

/** The title of the Food detail page: the food's own name, or "Drink" for a drink; "Food" only while it is still being read. */
object FoodDetailTitle {
    fun of(name: String?, isDrink: Boolean): String = when {
        isDrink -> "Drink"
        name.isNullOrBlank() -> "Food"
        else -> name.trim()
    }
}
