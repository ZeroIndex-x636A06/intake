package com.zeroindex.intake.domain.script

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.plan.PlanFile
import kotlinx.coroutines.runBlocking
import org.junit.Test

class IngredientLookupTest {

    private val chicken = LookupFood(
        "Chicken, broilers or fryers, breast, raw", kcal = 120.0, protein = 22.5, carbs = 0.0, fat = 2.6,
        source = LookupSource.DATABASE, servingGrams = 172.0, servingLabel = "1 breast",
        portions = listOf(LookupPortion("1 breast, bone and skin removed", 172.0)),
    )
    private val cucumber = LookupFood(
        "Cucumber, with peel, raw", kcal = 15.0, protein = 0.7, carbs = 3.6, fat = 0.1,
        source = LookupSource.DATABASE,
        portions = listOf(LookupPortion("1 cup, sliced", 104.0), LookupPortion("1 cucumber", 301.0)),
    )
    private val avocado = LookupFood(
        "Avocados, raw, all commercial varieties", kcal = 160.0, protein = 2.0, carbs = 8.5, fat = 14.7,
        source = LookupSource.DATABASE, portions = listOf(LookupPortion("1 fruit, without skin and seeds", 136.0)),
    )
    private val database = listOf(chicken, cucumber, avocado)

    private val myChicken = LookupFood(
        "Chicken breast", kcal = 165.0, protein = 31.0, carbs = 0.0, fat = 3.6, source = LookupSource.MY_FOOD,
        servingGrams = 100.0, servingLabel = "100 g",
    )

    /** What the repository does: the database search returns candidates that contain every word of the query. */
    private val reference: suspend (String) -> List<LookupFood> = { q ->
        val words = q.lowercase().split(" ")
        database.filter { f -> words.all { f.name.lowercase().contains(it) } }
    }

    private fun file(vararg ingredients: String): PlanFile {
        val body = ingredients.joinToString("\n") { "- $it" }
        val r = MealPlanScript.parse("# Meal plan: T\n## Week 1: Dish\nIngredients:\n$body\n")
        assertThat(r.errors).isEmpty()
        return r.document!!.file
    }

    private fun run(f: PlanFile, personal: List<LookupFood> = emptyList()) =
        runBlocking { IngredientLookup.fill(f, personal, reference) }

    private fun IngredientLookup.Result.ing(i: Int) = file.weeks.single().recipes.single().ingredients[i]

    @Test fun `a named food with no figures is filled from the database and scaled to the weight`() {
        val r = run(file("600 g chicken breast"))
        val i = r.ing(0)
        assertThat(i.grams).isEqualTo(600.0)
        assertThat(i.kcalPer100g).isEqualTo(120.0)
        assertThat(i.proteinPer100g).isEqualTo(22.5)
        assertThat(i.hasNutrition).isTrue()
        assertThat(r.filled.single().matched!!.source).isEqualTo(LookupSource.DATABASE)
        assertThat(r.warnings).isEmpty()
    }

    @Test fun `my foods win over the database`() {
        val r = run(file("600 g chicken breast"), listOf(myChicken))
        assertThat(r.ing(0).kcalPer100g).isEqualTo(165.0)
        assertThat(r.filled.single().matched!!.source).isEqualTo(LookupSource.MY_FOOD)
    }

    @Test fun `a lb amount uses the weight the parser worked out`() {
        val r = run(file("2 lb chicken breast"))
        assertThat(r.ing(0).grams).isEqualTo(907.2)
    }

    @Test fun `a count uses the food's portion times the count`() {
        val r = run(file("4 avocados"))
        assertThat(r.ing(0).grams).isEqualTo(544.0) // 4 x 136 g
        assertThat(r.ing(0).kcalPer100g).isEqualTo(160.0)
    }

    @Test fun `a cup uses the cup portion`() {
        val r = run(file("2 cups cucumber, sliced"))
        assertThat(r.ing(0).grams).isEqualTo(208.0) // 2 x 104 g
    }

    @Test fun `a personal food reads its serving label for a cup`() {
        val rice = LookupFood(
            "Rice", kcal = 130.0, protein = 2.7, carbs = 28.0, fat = 0.3, source = LookupSource.MY_FOOD,
            servingGrams = 158.0, servingLabel = "1 cup (158 g)",
        )
        assertThat(run(file("1/2 cup rice"), listOf(rice)).ing(0).grams).isEqualTo(79.0)
    }

    @Test fun `figures the person wrote are never replaced`() {
        val f = file("600 g chicken breast\n  per 100g: 100 kcal, 20 g protein, 0 g carbs, 2 g fat")
        val r = run(f, listOf(myChicken))
        assertThat(r.file).isEqualTo(f)
        assertThat(r.notes).isEmpty()
    }

    @Test fun `a partly written set of figures is left alone`() {
        val f = file("600 g chicken breast\n  per 100g: 100 kcal")
        assertThat(run(f, listOf(myChicken)).file).isEqualTo(f)
    }

    @Test fun `no match leaves the ingredient as text and warns`() {
        val r = run(file("2 tbsp grandma's secret sauce"))
        assertThat(r.ing(0).kcalPer100g).isNull()
        val n = r.warnings.single()
        assertThat(n.outcome).isEqualTo(IngredientLookup.Outcome.NO_MATCH)
        assertThat(n.message).startsWith("No match for \"grandma's secret sauce\"")
        assertThat(n.message).contains("add calories or pick a food")
    }

    @Test fun `a word inside another word is not a match`() {
        val salmon = LookupFood("Fish, salmon, raw", kcal = 142.0, protein = 20.0, carbs = 0.0, fat = 6.3, source = LookupSource.MY_FOOD)
        val r = run(file("100 g almo"), listOf(salmon))
        assertThat(r.warnings.single().outcome).isEqualTo(IngredientLookup.Outcome.NO_MATCH)
    }

    @Test fun `a match with no way to weigh the amount warns and adds nothing`() {
        val r = run(file("2 cups chicken breast"))
        assertThat(r.ing(0).kcalPer100g).isNull()
        assertThat(r.warnings.single().outcome).isEqualTo(IngredientLookup.Outcome.NO_WEIGHT)
    }

    @Test fun `an ingredient with no amount cannot be weighed`() {
        val r = run(file("chicken breast"))
        assertThat(r.warnings.single().outcome).isEqualTo(IngredientLookup.Outcome.NO_WEIGHT)
    }

    @Test fun `descriptors plurals and numbers fall back to the plain food`() {
        assertThat(IngredientLookup.queries("1/2 chopped Avocados (ripe)")).contains("avocado")
        assertThat(IngredientLookup.queries("ground beef 90/10")).contains("ground beef")
        assertThat(IngredientLookup.queries("chicken breast, boneless").first()).isEqualTo("chicken breast")
        val r = run(file("3 large fresh avocados"))
        assertThat(r.ing(0).grams).isEqualTo(408.0)
    }

    @Test fun `the matched food is also given to the allergen engine and the original name is kept`() {
        val cheese = LookupFood(
            "Cheese, cheddar", kcal = 400.0, protein = 25.0, carbs = 1.0, fat = 33.0, source = LookupSource.MY_FOOD,
            servingGrams = 28.0, servingLabel = "1 slice", allergenTags = "milk",
        )
        val i = run(file("2 slices cheddar".replace("slices ", "")), listOf(cheese)).ing(0)
        assertThat(i.name).isEqualTo("cheddar")
        assertThat(i.allergenTags).contains("Cheese, cheddar")
        assertThat(i.allergenTags).contains("milk")
    }

    @Test fun `implausible figures in my foods are never used`() {
        val broken = LookupFood("Chicken breast", kcal = 5000.0, protein = 1.0, carbs = 0.0, fat = 1.0, source = LookupSource.MY_FOOD, servingGrams = 100.0)
        val r = run(file("600 g chicken breast"), listOf(broken))
        // falls through to the database
        assertThat(r.filled.single().matched!!.source).isEqualTo(LookupSource.DATABASE)
    }

    @Test fun `the lookup is the same every time`() {
        val f = file("600 g chicken breast", "4 avocados", "salt")
        assertThat(run(f)).isEqualTo(run(f))
    }

    @Test fun `a recipe counts as one serving per unit`() {
        val chili = LookupFood("Beef chili", kcal = 420.0, protein = 30.0, carbs = 35.0, fat = 18.0, source = LookupSource.RECIPE, servingGrams = 100.0)
        val i = run(file("2 chili"), listOf(chili)).ing(0)
        assertThat(i.grams).isEqualTo(200.0)
        assertThat(i.kcalPer100g).isEqualTo(420.0)
    }

    @Test fun `filling completes a recipe so the incomplete macros check goes quiet`() {
        val f = file("600 g chicken breast", "4 avocados")
        assertThat(IngredientLookup.incompleteMacros(run(f).file)).isEmpty()
        val withText = file("600 g chicken breast", "2 tbsp grandma's secret sauce")
        assertThat(IngredientLookup.incompleteMacros(run(withText).file)).hasSize(1)
    }

    @Test fun `lines are recorded so a warning can point at its ingredient`() {
        val doc = MealPlanScript.parse("# Meal plan: T\n## Week 1: Dish\nIngredients:\n- 1 lemon\n- 2 tbsp sauce\n").document!!
        assertThat(doc.ingredientLines[MealPlanDoc.ingredientKey(1, "Dish", 1)]).isEqualTo(5)
    }

    @Test fun `leading numbers of portion labels`() {
        assertThat(IngredientLookup.leadingNumber("1 cup, diced")).isEqualTo(1.0)
        assertThat(IngredientLookup.leadingNumber("2 tbsp")).isEqualTo(2.0)
        assertThat(IngredientLookup.leadingNumber("1/2 cup")).isEqualTo(0.5)
        assertThat(IngredientLookup.leadingNumber("1 1/2 cup")).isEqualTo(1.5)
        assertThat(IngredientLookup.leadingNumber("cup")).isEqualTo(1.0)
    }
}
