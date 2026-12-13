package com.zeroindex.intake.ui.screens.templates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.db.dao.FoodLogDao
import com.zeroindex.intake.data.db.dao.RecipeDao
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.db.entity.newId
import com.zeroindex.intake.data.foodref.FoodRefRepository
import com.zeroindex.intake.data.foodref.RefFood
import com.zeroindex.intake.data.repository.FoodRepository
import com.zeroindex.intake.data.repository.MealTemplateRepository
import com.zeroindex.intake.data.repository.TemplateItemInput
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.drinks.DrinkRule
import com.zeroindex.intake.domain.drinks.SearchScope
import com.zeroindex.intake.domain.model.FoodSource
import com.zeroindex.intake.domain.recipe.RecipeCandidate
import com.zeroindex.intake.domain.recipe.RecipeSearch
import com.zeroindex.intake.domain.template.MealTemplateRules
import com.zeroindex.intake.domain.template.PickItem
import com.zeroindex.intake.domain.template.PickLists
import com.zeroindex.intake.domain.template.TemplatePicker
import com.zeroindex.intake.domain.template.RecipeFood
import com.zeroindex.intake.domain.template.TemplateLine
import com.zeroindex.intake.domain.units.PortionUnit
import com.zeroindex.intake.ui.allergen.chipDetail
import com.zeroindex.intake.ui.allergen.traceChipLabel
import com.zeroindex.intake.ui.allergen.verdict
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One line in the editor. [amountText] is what the person typed: servings for a recipe, the portion unit for a food. */
data class EditorItem(
    val key: String,
    val foodId: String,
    val name: String,
    val kcalPer100g: Double,
    val proteinPer100g: Double,
    val proteinListed: Boolean,
    val isRecipe: Boolean,
    val amountText: String,
    /** The grams the line was saved with and the text shown for them: untouched, the line counts the stored grams, not the text. */
    val storedGrams: Double? = null,
    val shownText: String = amountText,
)

/** The picker: Recent and All saved (filtered by the typed words), then the offline USDA hits for them. */
data class SearchHits(
    val lists: PickLists = PickLists(emptyList(), emptyList()),
    val database: List<RefFood> = emptyList(),
)

data class EditorUi(
    val loading: Boolean = true,
    val missing: Boolean = false,
    val isNew: Boolean = true,
    val name: String = "",
    val items: List<EditorItem> = emptyList(),
    val unit: PortionUnit = PortionUnit.GRAMS,
    val problem: String? = null,
    val saving: Boolean = false,
)

/**
 * Makes or edits a meal template: a name, then foods and recipes with amounts, found with the same on-phone search Log
 * food uses. A template needs no meal plan. Nothing here is sent anywhere and no model is involved.
 */
@HiltViewModel
class MealTemplateEditorViewModel @Inject constructor(
    private val templates: MealTemplateRepository,
    private val foods: FoodRepository,
    private val foodRef: FoodRefRepository,
    private val recipeDao: RecipeDao,
    private val foodLogDao: FoodLogDao,
    private val allergens: com.zeroindex.intake.data.repository.AllergenRepository,
    private val recipeLogger: com.zeroindex.intake.data.repository.RecipeLogger,
    settings: SettingsRepository,
) : ViewModel() {

    private val ui = MutableStateFlow(EditorUi())
    private var editingId: String? = null
    private var started = false

    private val unit = settings.settings.map { it.portionUnit }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PortionUnit.GRAMS)

    val state: StateFlow<EditorUi> = combine(ui, unit) { u, p -> u.copy(unit = p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUi())

    /**
     * The allergen chip for each food in the template, by food id, from the local engine (the same scan the list and
     * the log use). Re-read when a food is added or removed or the person's allergens change. Empty when the person
     * avoids nothing. A clear result keeps its basis: a food with no ingredient text is "only the name was checked".
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val chips: StateFlow<Map<String, com.zeroindex.intake.ui.addfood.RowAllergen>> = combine(
        ui.map { s -> s.items.map { it.foodId }.distinct() }.distinctUntilChanged(),
        allergens.observeAvoidedAllergens(),
        allergens.observeAliases(),
    ) { ids, _, _ -> ids }.mapLatest { ids ->
        if (ids.isEmpty() || allergens.avoidedAllergens().isEmpty()) {
            emptyMap()
        } else {
            val scan = allergens.foodScanner()
            ids.mapNotNull { id -> foods.findById(id) }.associate { f -> f.id to com.zeroindex.intake.ui.addfood.rowAllergenOf(f, scan(f)) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val query = MutableStateFlow("")
    fun setQuery(text: String) { query.value = text }

    /** Every saved food (not a recipe's stand-in food, not a drink) and recipe, with when it was last logged. */
    private val saved: Flow<List<PickItem>> = combine(
        foods.observeAll(),
        recipeDao.observeAll(),
        foodLogDao.observeRecentPrepared(60),
        foodLogDao.observeLastLoggedByFood(),
    ) { allFoods, recipes, prepared, lastByFood ->
        // A food's last use is its last logged row. The food row's own time moves on every edit, so it is not used.
        val lastLogged = lastByFood.associate { it.foodId to it.at }
        val foodItems = allFoods
            .filter { SearchScope.FOODS.keeps(DrinkRule.isStoredDrink(it.drinkCategory)) && !isRecipeFood(it) }
            .map {
                PickItem(
                    PickItem.Kind.FOOD, it.id, it.name,
                    "${it.kcalPer100g.roundToInt()} kcal per 100 g · ${it.servingLabel}",
                    lastUsedAt = lastLogged[it.id],
                    searchText = it.brand.orEmpty(),
                )
            }
        val candidates = RecipeSearch.withLastLogged(
            recipes.map { RecipeCandidate(it.id, it.name, it.kcalPerServing, it.proteinPerServing) },
            prepared.map { RecipeSearch.LoggedName(it.name, it.at) },
        )
        val recipeItems = candidates.map { PickItem(PickItem.Kind.RECIPE, it.id, it.name, "Per serving · ${it.summary}", lastUsedAt = it.lastLoggedAt) }
        foodItems + recipeItems
    }

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val hits: StateFlow<SearchHits> = query.debounce(250).flatMapLatest { q ->
        combine(
            saved,
            if (q.isBlank()) flowOf(emptyList()) else flow { emit(runCatching { foodRef.search(q, scope = SearchScope.FOODS) }.getOrDefault(emptyList())) },
        ) { items, db ->
            SearchHits(lists = TemplatePicker.build(q, items), database = db.take(15))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchHits())

    /** The allergen chips of the picker's rows: saved foods and recipes by [PickItem.key], database foods by [RefFood.id]. */
    data class PickChips(
        val rows: Map<String, com.zeroindex.intake.ui.addfood.RowAllergen> = emptyMap(),
        val refs: Map<Int, com.zeroindex.intake.ui.addfood.RowAllergen> = emptyMap(),
    )

    /**
     * The same local-engine chip Log food shows, on every row the picker lists (foods, recipes and the offline USDA hits),
     * so a food is not chosen blind. Empty when the person avoids nothing. Text work, so off the main thread.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pickChips: StateFlow<PickChips> = combine(
        hits,
        allergens.observeAvoidedAllergens(),
        allergens.observeAliases(),
    ) { h, _, _ -> h }.mapLatest { h ->
        if (allergens.avoidedAllergens().isEmpty()) return@mapLatest PickChips()
        val rows = (h.lists.recent + h.lists.allSaved).distinctBy { it.key }
        val myFoods = foods.observeAll().first().associateBy { it.id }
        val myRecipes = recipeDao.observeAll().first().associateBy { it.id }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val scan = allergens.foodScanner()
            val rowChips = rows.mapNotNull { p ->
                when (p.kind) {
                    PickItem.Kind.FOOD -> myFoods[p.id]?.let { f -> p.key to com.zeroindex.intake.ui.addfood.rowAllergenOf(f, scan(f)) }
                    PickItem.Kind.RECIPE -> myRecipes[p.id]?.let { r ->
                        val sc = recipeLogger.scan(r)
                        p.key to com.zeroindex.intake.ui.addfood.RowAllergen(
                            sc.verdict(), sc.chipDetail(), traceLabel = sc.traceChipLabel(),
                        )
                    }
                }
            }.toMap()
            val refChips = h.database.associate { ref ->
                val f = FoodRefRepository.toFoodEntity(ref)
                ref.id to com.zeroindex.intake.ui.addfood.rowAllergenOf(f, scan(f))
            }
            PickChips(rowChips, refChips)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PickChips())

    /** Adds a food or recipe the picker listed. */
    fun addPicked(item: PickItem) {
        when (item.kind) {
            PickItem.Kind.RECIPE -> addRecipe(item.id)
            PickItem.Kind.FOOD -> viewModelScope.launch { foods.findById(item.id)?.let(::addFood) }
        }
    }

    /** Loads the template to edit once; a null id starts an empty one. Safe to call again on recomposition. */
    fun start(templateId: String?) {
        if (started) return
        started = true
        editingId = templateId
        if (templateId == null) {
            ui.update { it.copy(loading = false, isNew = true) }
            return
        }
        viewModelScope.launch {
            val found = templates.find(templateId)
            if (found == null) {
                ui.update { it.copy(loading = false, missing = true) }
                return@launch
            }
            val p = unit.value
            ui.value = EditorUi(
                loading = false,
                isNew = false,
                name = found.template.name,
                items = found.items.map { (food, grams) -> itemOf(food, grams, p) },
            )
        }
    }

    private fun isRecipeFood(f: FoodEntity) =
        f.source == FoodSource.RECIPE && f.servingLabel == RecipeFood.SERVING_LABEL && f.servingSizeGrams == RecipeFood.SERVING_GRAMS

    private fun itemOf(food: FoodEntity, grams: Double, p: PortionUnit): EditorItem {
        val line = com.zeroindex.intake.data.repository.templateLineOf(food, grams)
        val recipe = isRecipeFood(food)
        return EditorItem(
            key = newId(),
            foodId = food.id,
            name = food.name,
            kcalPer100g = food.kcalPer100g,
            proteinPer100g = food.proteinPer100g,
            proteinListed = line.proteinListed,
            isRecipe = recipe,
            amountText = if (recipe) RecipeFood.servingsText(grams) else p.editNumber(grams),
            storedGrams = grams,
        )
    }

    fun setName(text: String) = ui.update { it.copy(name = text.take(MealTemplateRules.MAX_NAME + 20), problem = null) }

    fun setAmount(key: String, text: String) = ui.update { s ->
        s.copy(items = s.items.map { if (it.key == key) it.copy(amountText = text) else it }, problem = null)
    }

    fun remove(key: String) = ui.update { s -> s.copy(items = s.items.filterNot { it.key == key }, problem = null) }

    fun addFood(food: FoodEntity) = ui.update { s ->
        s.copy(items = s.items + itemOf(food, food.servingSizeGrams.coerceAtLeast(1.0), unit.value), problem = null)
    }

    /** A bundled database food is copied into the person's foods first, like Log food does. */
    fun addRef(ref: RefFood) {
        viewModelScope.launch { addFood(foodRef.copyToMyFoods(ref)) }
    }

    /** Adds a recipe at one serving. A recipe with no calorie figure cannot be added: it says so instead. */
    fun addRecipe(id: String) {
        viewModelScope.launch {
            val recipe = recipeDao.findById(id) ?: return@launch
            val food = templates.foodForRecipe(recipe)
            if (food == null) {
                ui.update { it.copy(problem = "${recipe.name} has no calories listed, so it cannot go in a template yet. Open it in Recipes to add or estimate them.") }
            } else {
                addFood(food)
            }
        }
    }

    private fun gramsOf(item: EditorItem, p: PortionUnit): Double? =
        if (item.storedGrams != null && item.amountText == item.shownText) {
            item.storedGrams
        } else if (item.isRecipe) {
            item.amountText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }?.let(RecipeFood::gramsForServings)
        } else {
            p.parseToGrams(item.amountText)
        }

    /** Why this line's amount cannot be saved ("Up to 5,000 g per entry"), or null. A blank box is not flagged until saving. */
    fun lineProblem(item: EditorItem, p: PortionUnit): String? {
        if (item.amountText.isBlank()) return null
        val grams = gramsOf(item, p)
        if (item.isRecipe && grams != null && grams > com.zeroindex.intake.domain.nutrition.QuantityLimits.MAX_GRAMS) {
            return "Up to ${(com.zeroindex.intake.domain.nutrition.QuantityLimits.MAX_GRAMS / RecipeFood.SERVING_GRAMS).roundToInt()} servings per entry"
        }
        return com.zeroindex.intake.domain.nutrition.QuantityLimits.gramsProblem(grams)
    }

    /** The totals line under the list, from what is typed now. Unreadable amounts count as nothing yet. */
    fun linesOf(s: EditorUi): List<TemplateLine> = s.items.map { i ->
        TemplateLine(i.name, gramsOf(i, s.unit) ?: 0.0, i.kcalPer100g, i.proteinPer100g, i.proteinListed)
    }

    fun save(onSaved: () -> Unit) {
        val s = state.value
        val lines = linesOf(s)
        val problem = MealTemplateRules.problem(s.name, lines)
        if (problem != null) {
            ui.update { it.copy(problem = problem) }
            return
        }
        ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            val inputs = s.items.mapIndexed { i, item -> TemplateItemInput(item.foodId, lines[i].grams) }
            val id = editingId
            if (id == null) templates.create(s.name, inputs) else templates.update(id, s.name, inputs)
            ui.update { it.copy(saving = false) }
            onSaved()
        }
    }
}
