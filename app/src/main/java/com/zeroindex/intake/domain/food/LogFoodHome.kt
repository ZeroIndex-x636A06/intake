package com.zeroindex.intake.domain.food

import com.zeroindex.intake.domain.model.FoodSource

/**
 * What Log food lists before anything is typed: recent foods, the person's own foods, drinks, meal templates, saved
 * recipes and a Quick calories entry, in that order and each only when it has something. Drinks always show, because
 * they carry the "More drinks" link. Pure so the order and the picking can be tested.
 */
object LogFoodHome {
    enum class Section { RECENT, YOURS, DRINKS, TEMPLATES, RECIPES, QUICK_CALORIES }

    const val RECENT_LIMIT = 8
    const val YOURS_LIMIT = 8
    const val DRINKS_LIMIT = 6
    const val TEMPLATES_LIMIT = 5
    const val RECIPES_LIMIT = 6

    fun sections(recent: Int, yours: Int, templates: Int, recipes: Int): List<Section> = buildList {
        if (recent > 0) add(Section.RECENT)
        if (yours > 0) add(Section.YOURS)
        add(Section.DRINKS)
        if (templates > 0) add(Section.TEMPLATES)
        if (recipes > 0) add(Section.RECIPES)
        add(Section.QUICK_CALORIES)
    }

    /** A food typed in by hand, not a drink: what "Your foods" is made of. */
    fun isCustomFood(source: FoodSource, drinkCategory: String?): Boolean =
        source == FoodSource.MANUAL && drinkCategory == null

    /** Recent foods: the most logged first, drinks left for the Drinks section. */
    fun <T> recentFoods(recents: List<T>, isDrink: (T) -> Boolean, limit: Int = RECENT_LIMIT): List<T> =
        recents.filterNot(isDrink).take(limit)

    /**
     * Your foods: starred foods, then the ones made by hand, with what is already in Recent left out so no food shows twice.
     */
    fun <T> yourFoods(
        favorites: List<T>,
        custom: List<T>,
        alreadyShown: Set<String>,
        id: (T) -> String,
        isDrink: (T) -> Boolean,
        limit: Int = YOURS_LIMIT,
    ): List<T> = (favorites.filterNot(isDrink) + custom.filterNot(isDrink))
        .distinctBy(id)
        .filter { id(it) !in alreadyShown }
        .take(limit)

    /** Drinks: recent ones, starred ones, then the person's own ("My drinks"), each once. */
    fun <T> drinks(
        recents: List<T>,
        favorites: List<T>,
        mine: List<T>,
        id: (T) -> String,
        isDrink: (T) -> Boolean,
        limit: Int = DRINKS_LIMIT,
    ): List<T> = (recents.filter(isDrink) + favorites.filter(isDrink) + mine).distinctBy(id).take(limit)
}
