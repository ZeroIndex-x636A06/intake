package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import org.junit.Test

class DiaryGroupingTest {
    private data class E(val id: String, val slot: MealSlot, val linked: Boolean = false)

    private val day = listOf(
        E("toast", MealSlot.BREAKFAST),
        E("latte-at-lunch", MealSlot.LUNCH, linked = true),
        E("salad", MealSlot.LUNCH),
        E("water", MealSlot.DRINKS, linked = true),
        E("tea-no-link", MealSlot.DRINKS),
    )
    private val slotOf = { e: E -> e.slot }
    private val linked = { e: E -> e.linked }

    @Test
    fun `a drink logged for a meal is listed in drinks and not under the meal`() {
        assertThat(DiaryGrouping.inMeal(day, MealSlot.LUNCH, slotOf, linked).map { it.id }).containsExactly("salad")
        assertThat(DiaryGrouping.drinks(day, slotOf, linked).map { it.id })
            .containsExactly("latte-at-lunch", "water", "tea-no-link").inOrder()
    }

    @Test
    fun `every entry is in exactly one place`() {
        val meals = MealSlot.MEALS.flatMap { DiaryGrouping.inMeal(day, it, slotOf, linked) }
        val drinks = DiaryGrouping.drinks(day, slotOf, linked)
        assertThat((meals + drinks).map { it.id }).containsExactlyElementsIn(day.map { it.id })
        assertThat(meals.map { it.id }.intersect(drinks.map { it.id }.toSet())).isEmpty()
    }

    @Test
    fun `a drink from the drinks screen has no meal label`() {
        assertThat(DiaryGrouping.mealLabel(MealSlot.DRINKS)).isNull()
        assertThat(DiaryGrouping.mealOfDrink(MealSlot.DRINKS)).isNull()
    }

    @Test
    fun `a drink from a meal says which meal`() {
        assertThat(DiaryGrouping.mealLabel(MealSlot.LUNCH)).isEqualTo("with Lunch")
        assertThat(DiaryGrouping.mealLabel(MealSlot.SNACK)).isEqualTo("with Snacks")
        assertThat(DiaryGrouping.mealOfDrink(MealSlot.DINNER)).isEqualTo(MealSlot.DINNER)
    }

    @Test
    fun `only the drinks slot or a drink link makes a drink`() {
        assertThat(DiaryGrouping.isDrink(MealSlot.DRINKS, false)).isTrue()
        assertThat(DiaryGrouping.isDrink(MealSlot.LUNCH, true)).isTrue()
        assertThat(DiaryGrouping.isDrink(MealSlot.LUNCH, false)).isFalse()
    }

    @Test
    fun `the drinks card labels each drink that was had with a meal`() {
        val drinks = DiaryGrouping.drinks(day, { it.slot }, { it.linked })
        val labels = DiaryGrouping.labels(drinks, { it.id }, { it.slot })
        assertThat(labels).containsExactly("latte-at-lunch", "with Lunch")
    }
}
