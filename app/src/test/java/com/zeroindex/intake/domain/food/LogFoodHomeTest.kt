package com.zeroindex.intake.domain.food

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.food.LogFoodHome.Section
import com.zeroindex.intake.domain.model.FoodSource
import org.junit.Test

class LogFoodHomeTest {
    private data class F(val id: String, val drink: Boolean = false)

    private val id = { f: F -> f.id }
    private val isDrink = { f: F -> f.drink }

    @Test
    fun `sections come in order and only when they have something`() {
        assertThat(LogFoodHome.sections(recent = 3, yours = 2, templates = 1, recipes = 4)).containsExactly(
            Section.RECENT, Section.YOURS, Section.DRINKS, Section.TEMPLATES, Section.RECIPES, Section.QUICK_CALORIES,
        ).inOrder()
        assertThat(LogFoodHome.sections(0, 0, 0, 0)).containsExactly(Section.DRINKS, Section.QUICK_CALORIES).inOrder()
        assertThat(LogFoodHome.sections(0, 2, 1, 0)).containsExactly(
            Section.YOURS, Section.DRINKS, Section.TEMPLATES, Section.QUICK_CALORIES,
        ).inOrder()
    }

    @Test
    fun `a custom food is made by hand and is not a drink`() {
        assertThat(LogFoodHome.isCustomFood(FoodSource.MANUAL, null)).isTrue()
        assertThat(LogFoodHome.isCustomFood(FoodSource.MANUAL, "COFFEE")).isFalse()
        assertThat(LogFoodHome.isCustomFood(FoodSource.DATABASE, null)).isFalse()
    }

    @Test
    fun `recent foods leave drinks out and stop at the limit`() {
        val recents = listOf(F("a"), F("tea", true), F("b"), F("c"))
        assertThat(LogFoodHome.recentFoods(recents, isDrink, limit = 2).map { it.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `your foods are starred then custom, once each, and not repeated from recent`() {
        val got = LogFoodHome.yourFoods(
            favorites = listOf(F("fav"), F("both"), F("latte", true)),
            custom = listOf(F("both"), F("mine"), F("recent")),
            alreadyShown = setOf("recent"),
            id = id,
            isDrink = isDrink,
        )
        assertThat(got.map { it.id }).containsExactly("fav", "both", "mine").inOrder()
    }

    @Test
    fun `drinks lead with the person's own, then recent, starred and common ones, each once`() {
        val got = LogFoodHome.drinks(
            recents = listOf(F("toast"), F("tea", true), F("water", true)),
            favorites = listOf(F("water", true), F("kombucha", true)),
            mine = listOf(F("creamer", true), F("tea", true)),
            common = listOf(F("cola", true), F("water", true)),
            id = id,
            isDrink = isDrink,
        )
        assertThat(got.map { it.id }).containsExactly("creamer", "tea", "water", "kombucha", "cola").inOrder()
    }

    @Test
    fun `a long list of the person's own drinks does not push recent and common ones out`() {
        val mine = (1..6).map { F("m$it", true) }
        val got = LogFoodHome.drinks(
            recents = listOf(F("tea", true)), favorites = emptyList(), mine = mine, common = listOf(F("cola", true)),
            id = id, isDrink = isDrink, limit = 5,
        )
        assertThat(got.map { it.id }).containsExactly("m1", "m2", "m3", "tea", "m4").inOrder()
    }

    @Test
    fun `a drink made by hand and never logged still shows`() {
        val got = LogFoodHome.drinks(
            recents = listOf(F("a", true), F("b", true), F("c", true), F("d", true), F("e", true), F("f", true), F("g", true), F("h", true)),
            favorites = emptyList(), mine = listOf(F("creamer", true)), id = id, isDrink = isDrink,
        )
        assertThat(got.first().id).isEqualTo("creamer")
    }

    @Test
    fun `an ingredient food a recipe made stays off My Foods, a recipe food and a typed food do not`() {
        assertThat(LogFoodHome.isRecipePrivate(FoodSource.RECIPE, "100 g")).isTrue()
        assertThat(LogFoodHome.isRecipePrivate(FoodSource.RECIPE, "1 serving")).isFalse()
        assertThat(LogFoodHome.isRecipePrivate(FoodSource.MANUAL, "100 g")).isFalse()
        assertThat(LogFoodHome.isRecipePrivate(FoodSource.SEARCH, "100 g")).isFalse()
    }
}
