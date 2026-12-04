package com.zeroindex.intake.data.plan

import com.zeroindex.intake.data.db.dao.FoodDao
import com.zeroindex.intake.data.db.dao.RecipeDao
import com.zeroindex.intake.data.foodref.FoodRefRepository
import com.zeroindex.intake.data.repository.MealTemplateRepository
import com.zeroindex.intake.domain.plan.PlanFile
import com.zeroindex.intake.domain.script.IngredientLookup
import com.zeroindex.intake.domain.script.LookupFood
import com.zeroindex.intake.domain.script.LookupPortion
import com.zeroindex.intake.domain.script.LookupSource
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Gathers the local sources for [IngredientLookup]: the person's foods (My foods, custom foods, foods saved from a plan),
 * their recipes and their meal templates, then the bundled USDA database through the same search Log food uses. Local
 * only: it never reaches the network and never uses AI.
 */
@Singleton
class ScriptFoodLookup @Inject constructor(
    private val foodDao: FoodDao,
    private val recipeDao: RecipeDao,
    private val templates: MealTemplateRepository,
    private val foodRef: FoodRefRepository,
) {
    /** [file] with the nutrition of every figure-less ingredient filled in where a confident match exists. */
    suspend fun fill(file: PlanFile): IngredientLookup.Result {
        if (IngredientLookup.namesToLookUp(file).isEmpty()) return IngredientLookup.Result(file, emptyList())
        return IngredientLookup.fill(file, personalFoods()) { query ->
            foodRef.search(query, limit = REFERENCE_LIMIT).map { ref ->
                LookupFood(
                    name = ref.name,
                    kcal = ref.kcal, protein = ref.protein, carbs = ref.carbs, fat = ref.fat,
                    source = LookupSource.DATABASE,
                    servingGrams = ref.portions.firstOrNull()?.grams,
                    servingLabel = ref.portions.firstOrNull()?.label.orEmpty(),
                    portions = ref.portions.map { LookupPortion(it.label, it.grams) },
                )
            }
        }
    }

    private suspend fun personalFoods(): List<LookupFood> {
        val foods = foodDao.all()
            .sortedByDescending { it.timesLogged }
            .map { f ->
                LookupFood(
                    name = f.name, brand = f.brand.orEmpty(),
                    kcal = f.kcalPer100g, protein = f.proteinPer100g, carbs = f.carbsPer100g, fat = f.fatPer100g,
                    source = LookupSource.MY_FOOD,
                    servingGrams = f.servingSizeGrams.takeIf { it > 0 },
                    servingLabel = f.servingLabel,
                    allergenTags = f.allergenTags,
                )
            }
        // A recipe counts as 100 g per serving, as it does inside a meal template. Only a recipe with all four figures.
        val recipes = recipeDao.all().mapNotNull { r ->
            val kcal = r.kcalPerServing ?: return@mapNotNull null
            val p = r.proteinPerServing ?: return@mapNotNull null
            val c = r.carbsPerServing ?: return@mapNotNull null
            val f = r.fatPerServing ?: return@mapNotNull null
            LookupFood(r.name, kcal = kcal, protein = p, carbs = c, fat = f, source = LookupSource.RECIPE, servingGrams = 100.0)
        }
        val meals = templates.observeSummaries().first().mapNotNull { s ->
            if (s.items.isEmpty() || !s.totals.proteinComplete) return@mapNotNull null
            LookupFood(
                name = s.template.name,
                kcal = s.kcal, protein = s.protein,
                carbs = s.items.sumOf { (f, g) -> f.carbsPer100g * g / 100 },
                fat = s.items.sumOf { (f, g) -> f.fatPer100g * g / 100 },
                source = LookupSource.TEMPLATE,
                servingGrams = 100.0,
                allergenTags = s.items.joinToString("; ") { (f, _) -> f.name },
            )
        }
        return foods + recipes + meals
    }

    private companion object {
        const val REFERENCE_LIMIT = 10
    }
}
