package com.zeroindex.intake.domain.recipe

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecipeAllergenEvidenceTest {
    private val milk = IngredientDraft(
        key = "f0", name = "Milk, whole", foodId = "f", grams = 237.0, kcalPer100g = 61.0, proteinPer100g = 3.2,
        carbsPer100g = 4.8, fatPer100g = 3.3, enteredAmount = 8.0, enteredUnit = "FLUID_OUNCE", isDrink = true,
    )
    private val spice = IngredientDraft(key = "t1", name = "Spice", quantityText = "10 g")

    @Test
    fun `a match from a picked food is listed under that food's line, not the typed spice line`() {
        // The stored typed text alone is only the spice line; the evidence must hold both.
        val lines = RecipeAllergenEvidence.linesWith(listOf(milk, spice), "milk")
        assertThat(lines).hasSize(1)
        assertThat(lines.single()).contains("Milk, whole")
        assertThat(lines.single()).doesNotContain("Spice")
    }

    @Test
    fun `the text holds every line in order`() {
        val text = RecipeAllergenEvidence.text(listOf(milk, spice))!!
        assertThat(text.lines()).hasSize(2)
        assertThat(text.lines()[0]).contains("Milk, whole")
        assertThat(text.lines()[1]).isEqualTo("10 g Spice")
        assertThat(RecipeAllergenEvidence.text(emptyList())).isNull()
    }
}
