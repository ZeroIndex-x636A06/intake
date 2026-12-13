package com.zeroindex.intake.domain.recipe

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.units.MeasureConverter
import com.zeroindex.intake.domain.units.MeasureUnit
import kotlinx.coroutines.runBlocking
import org.junit.Test

class EstimateInputsTest {
    /** A drink picked from the foods list, entered in [unit], as the editor stores it (grams from the unit, 1 g per ml). */
    private fun milk(amount: Double, unit: MeasureUnit): IngredientDraft {
        val grams = MeasureConverter.toGrams(amount, unit, MeasureConverter.densityOfFood(null, null, true))!!.grams
        return IngredientDraft(
            key = "m", name = "Milk, whole", foodId = "f", grams = grams, kcalPer100g = 61.0, proteinPer100g = 3.2,
            carbsPer100g = 4.8, fatPer100g = 3.3, isDrink = true,
            enteredAmount = amount.takeIf { unit != MeasureUnit.GRAM }, enteredUnit = unit.name.takeIf { unit != MeasureUnit.GRAM },
        )
    }

    private val oats = IngredientDraft(key = "o", name = "Oats", quantityText = "1 cup")

    // A lookup that would give a very different milk, to show a counted line is never re-guessed from its words.
    private val wrongMilk = ReferenceFood(1, "Milk, skim", 34.0, 3.4, 5.0, 0.1, 0.0, 5.0, 40.0, 0.1, listOf(ReferencePortion("1 cup", 245.0)))
    private val oatsRef = ReferenceFood(2, "Oats", 380.0, 13.0, 68.0, 6.0, 10.0, 1.0, 5.0, 1.0, listOf(ReferencePortion("1 cup", 81.0)))
    private val lookup: suspend (String) -> List<ReferenceFood> = { q -> if (q.contains("oat", true)) listOf(oatsRef) else listOf(wrongMilk) }

    private fun item(d: IngredientDraft): EstimateItem {
        val n = d.nutrition()
        return EstimateItem(
            d.line, n?.grams,
            n?.let { ReferenceFood(-1, d.name, it.kcalPer100g, it.proteinPer100g, it.carbsPer100g, it.fatPer100g, 0.0, 0.0, 0.0, 0.0) },
        )
    }

    @Test
    fun `a counted drink gives the editor's number whatever unit it was entered in`() = runBlocking {
        for ((amount, unit) in listOf(8.0 to MeasureUnit.FLUID_OUNCE, 240.0 to MeasureUnit.MILLILITRE, 240.0 to MeasureUnit.GRAM)) {
            val milk = milk(amount, unit)
            val editor = RecipeEditing.macros(listOf(milk, oats), 4)
            // One rule: the plain-text oats have no grams or macros, so they add nothing here either.
            assertThat(editor.missing).containsExactly(oats.line)
            val inputs = EstimateInputs.build(listOf(item(milk), item(oats)))
            val estimate = IngredientEstimator.estimate(inputs.lines, 4, lookup, inputs.overrides, inputs.skip)
            assertThat(estimate.perServing!!.kcal).isWithin(0.01).of(editor.perServing.kcal)
            assertThat(estimate.perServing!!.protein).isWithin(0.01).of(editor.perServing.protein)
            assertThat(estimate.countedLines).isEqualTo(1)
            assertThat(estimate.notCountedLines.map { it.line }).containsExactly(oats.line)
            assertThat(estimate.lines[0].food!!.kcal).isEqualTo(61.0)
        }
    }

    @Test
    fun `a recipe whose lines are all counted is the editor's total with nothing estimated`() = runBlocking {
        val milk = milk(500.0, MeasureUnit.MILLILITRE)
        val editor = RecipeEditing.macros(listOf(milk), 2)
        assertThat(editor.isComplete).isTrue()
        val inputs = EstimateInputs.build(listOf(item(milk)))
        val estimate = IngredientEstimator.estimate(inputs.lines, 2, lookup, inputs.overrides)
        assertThat(estimate.perServing!!.kcal).isWithin(0.01).of(editor.perServing.kcal)
        assertThat(editor.perServing.kcal).isWithin(0.01).of(61.0 * 5.0 / 2.0)
    }

    @Test
    fun `a pick made by hand wins over the line's own figures`() {
        val milk = milk(240.0, MeasureUnit.MILLILITRE)
        val inputs = EstimateInputs.build(listOf(item(milk)), mapOf(0 to wrongMilk))
        assertThat(inputs.overrides[0]).isEqualTo(wrongMilk)
    }

    @Test
    fun `a text-only recipe with nothing counted is still estimated from its words`() = runBlocking {
        val inputs = EstimateInputs.build(listOf(item(oats), item(IngredientDraft(key = "x", name = "Oats", quantityText = "2 cups"))))
        assertThat(inputs.skip).isEmpty()
        val estimate = IngredientEstimator.estimate(inputs.lines, 1, lookup, inputs.overrides, inputs.skip)
        assertThat(estimate.countedLines).isEqualTo(2)
    }

    @Test
    fun `the QA45 recipe shows the editor's number with the spice line not counted`() = runBlocking {
        val milk = milk(8.0, MeasureUnit.FLUID_OUNCE)
        val spice = IngredientDraft(key = "s", name = "Spice", quantityText = "10 g")
        val editor = RecipeEditing.macros(listOf(milk, spice), 4)
        val inputs = EstimateInputs.build(listOf(item(milk), item(spice)))
        assertThat(inputs.skip).containsExactly(1)
        // Even a lookup that knows "spice" does not bring the line back.
        val spiceRef = ReferenceFood(3, "Spices, mixed", 250.0, 10.0, 50.0, 5.0, 0.0, 0.0, 0.0, 0.0)
        val estimate = IngredientEstimator.estimate(inputs.lines, 4, { if (it.contains("spice", true)) listOf(spiceRef) else listOf(wrongMilk) }, inputs.overrides, inputs.skip)
        assertThat(estimate.perServing!!.kcal).isWithin(0.01).of(editor.perServing.kcal)
        assertThat(estimate.countedLines).isEqualTo(1)
        assertThat(estimate.lines[1].notCounted).isEqualTo(EstimateInputs.NO_MACROS_REASON)
        // The recipe screen's mark and the footer agree: one line marked, 1 of 2 counted.
        assertThat(UncountedLines.indexes(listOf(true, false))).containsExactly(1)
        Unit
    }
}
