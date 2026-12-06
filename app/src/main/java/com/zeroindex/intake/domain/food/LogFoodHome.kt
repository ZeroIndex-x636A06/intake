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
    const val DRINKS_LIMIT = 8
    /** How many of the person's own drinks lead the list, so a long list of them cannot push recent and common drinks out. */
    const val MINE_DRINKS_LIMIT = 3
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

    /**
     * A food a recipe made for one of its typed ingredients ("Oats" with macros): it belongs to that recipe, so My Foods does
     * not list it (search and the recipe itself still use it). A recipe turned into a food of its own, which has a serving
     * label of "1 serving", is not one of these. Nothing is deleted; the row is only left off the list.
     */
    fun isRecipePrivate(source: FoodSource, servingLabel: String): Boolean =
        source == FoodSource.RECIPE && servingLabel != com.zeroindex.intake.domain.template.RecipeFood.SERVING_LABEL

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

    /**
     * Drinks: the person's own first (made by hand or saved with add-ins, so a drink just created is on top before it was ever
     * logged), then recent ones, then starred ones, then the common drinks, each once.
     */
    fun <T> drinks(
        recents: List<T>,
        favorites: List<T>,
        mine: List<T>,
        common: List<T> = emptyList(),
        id: (T) -> String,
        isDrink: (T) -> Boolean,
        limit: Int = DRINKS_LIMIT,
    ): List<T> = (mine.take(MINE_DRINKS_LIMIT) + recents.filter(isDrink) + favorites.filter(isDrink) + mine + common.filter(isDrink))
        .distinctBy(id).take(limit)
}
