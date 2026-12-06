package com.zeroindex.intake.ui.addfood

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.BackgroundDispatchers
import com.zeroindex.intake.data.db.dao.FoodLogDao
import com.zeroindex.intake.data.db.dao.RecipeDao
import com.zeroindex.intake.data.db.entity.RecipeEntity
import com.zeroindex.intake.data.repository.AllergenRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.RecipeLogger
import com.zeroindex.intake.domain.allergen.AllergenOverride
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.recipe.RecipeCandidate
import com.zeroindex.intake.domain.recipe.RecipeSearch
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.ui.allergen.chipDetail
import com.zeroindex.intake.ui.allergen.traceChipLabel
import com.zeroindex.intake.ui.allergen.verdict
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One recipe row in Log food: its per-serving numbers (or "not listed") and the allergen chip when the person avoids anything. */
data class RecipeRowUi(val recipe: RecipeCandidate, val allergen: RowAllergen?)

data class RecipeSearchUi(
    /** Matches for the words typed, best first. */
    val results: List<RecipeRowUi> = emptyList(),
    /** Recipes logged lately, shown with Recent before anything is typed. */
    val recents: List<RecipeRowUi> = emptyList(),
    /** Every saved recipe, A to Z, for the Mine tab. */
    val all: List<RecipeRowUi> = emptyList(),
    /** False until the first read of the saved recipes: the screen shows nothing, not "no recipes". */
    val loaded: Boolean = false,
)

/** A recipe serving waiting on the allergen sheet's explicit confirmation. */
data class PendingRecipeLog(val recipeId: String, val name: String, val scan: AllergenScanResult, val ingredientText: String?)

/**
 * Saved recipes in Log food (feedback round 4, item 6). Kept apart from [AddFoodViewModel] so the food search is not
 * touched: the screen forwards the typed words here. Everything is on this phone; no network and no model.
 */
@HiltViewModel
class RecipeSearchViewModel @Inject constructor(
    private val recipeDao: RecipeDao,
    foodLogDao: FoodLogDao,
    private val allergens: AllergenRepository,
    private val logger: RecipeLogger,
    private val recipeRepo: com.zeroindex.intake.data.repository.RecipeRepository,
    private val estimator: com.zeroindex.intake.data.recipe.RecipeNutritionEstimator,
    private val foodLog: FoodLogRepository,
    private val messages: AppMessages,
    private val clock: com.zeroindex.intake.domain.time.Clock,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val _pending = MutableStateFlow<PendingRecipeLog?>(null)
    val pending: StateFlow<PendingRecipeLog?> = _pending

    fun setQuery(text: String) { query.value = text }

    /** One recipe with its figures, as candidates are built, plus the allergen chip: the same for every query. */
    private data class Prepared(
        val candidates: List<RecipeCandidate>,
        val logged: List<RecipeSearch.LoggedName>,
        val chips: Map<String, RowAllergen>,
    )

    /**
     * The per-recipe work (calorie estimate, allergen scan) does not depend on the words typed, so it runs when the
     * recipes, the log or the allergen settings change, never per settled query (Q5b-1: it was redone for every
     * recipe on every pause in typing, on top of the food list's own scan).
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val prepared: Flow<Prepared> = combine(
        recipeDao.observeAll(),
        foodLogDao.observeRecentPrepared(60),
        allergens.observeAvoidedAllergens(),
        allergens.observeAliases(),
    ) { recipes, prepared, _, _ -> recipes to prepared }.mapLatest { (recipes, prepared) ->
        val logged = prepared.map { RecipeSearch.LoggedName(it.name, it.at) }
        val candidates = RecipeSearch.withLastLogged(withContext(BackgroundDispatchers.recipes) { recipes.map { candidateOf(it) } }, logged)
        Prepared(candidates, logged, chipsFor(recipes))
    }.flowOn(BackgroundDispatchers.recipes)

    @OptIn(FlowPreview::class)
    val state: StateFlow<RecipeSearchUi> = combine(query.debounce(300), prepared) { q, p ->
        val shown = RecipeSearch.rank(q, p.candidates).take(12)
        val recents = if (q.isBlank()) RecipeSearch.recents(p.candidates, p.logged) else emptyList()
        val everything = p.candidates.sortedBy { it.name.lowercase() }
        fun row(c: RecipeCandidate) = RecipeRowUi(c, p.chips[c.id])
        RecipeSearchUi(shown.map(::row), recents.map(::row), everything.map(::row), loaded = true)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipeSearchUi())

    /** The engine's verdict per recipe, empty when the person avoids nothing. Text work, so off the main thread. */
    private suspend fun chipsFor(recipes: List<RecipeEntity>): Map<String, RowAllergen> {
        if (recipes.isEmpty() || allergens.avoidedAllergens().isEmpty()) return emptyMap()
        return withContext(BackgroundDispatchers.recipes) {
            recipes.associate { r ->
                ensureActive()
                r.id to logger.rowAllergen(r)
            }
        }
    }

    private suspend fun scanOf(r: RecipeEntity): AllergenScanResult = logger.scan(r)

    /**
     * The recipe as Log food shows it: its stored per-serving figures, or, for a recipe the page gave none for, the
     * estimate from its ingredient lines (the same one the Recipes list and the recipe page use), marked "~". A recipe
     * that still has no figure says why. Offline and deterministic.
     */
    private suspend fun candidateOf(r: RecipeEntity): RecipeCandidate {
        if (r.kcalPerServing != null) return RecipeCandidate(r.id, r.name, r.kcalPerServing, r.proteinPerServing)
        val lines = estimateLines(r)
        // The estimate walks the bundled food database for every ingredient line. The same lines give the same figure,
        // so it is kept for the process instead of being redone each time Log food opens (Q5b-1).
        val key = EstimateKey(r.id, r.name, r.servings, r.proteinPerServing, lines.map { it.estimateItem })
        estimateMemo[key]?.let { return it }
        val est = if (lines.isEmpty()) null else runCatching { estimator.estimateView(lines, r.servings) }.getOrNull()
        val per = est?.perServing
        val candidate = if (per != null) {
            RecipeCandidate(r.id, r.name, per.kcal, r.proteinPerServing ?: per.protein, estimated = true)
        } else {
            RecipeCandidate(
                r.id, r.name, null, r.proteinPerServing,
                whyNoKcal = RecipeCandidate.reasonNoKcal(lines.size, est?.notCountedLines?.map { it.line }.orEmpty()),
            )
        }
        if (estimateMemo.size > 500) estimateMemo.clear()
        estimateMemo[key] = candidate
        return candidate
    }

    private data class EstimateKey(val id: String, val name: String, val servings: Int?, val protein: Double?, val lines: List<com.zeroindex.intake.domain.recipe.EstimateItem>)

    private suspend fun estimateLines(r: RecipeEntity): List<com.zeroindex.intake.data.repository.IngredientView> =
        recipeRepo.view(r.id)?.ingredients.orEmpty()

    /** The estimate to log with, only for a recipe with no stored calories. Null otherwise. */
    private suspend fun estimateTotalsFor(r: RecipeEntity): com.zeroindex.intake.domain.recipe.EstimateTotals? {
        if (r.kcalPerServing != null) return null
        val lines = estimateLines(r)
        if (lines.isEmpty()) return null
        return runCatching { estimator.estimateView(lines, r.servings).perServing }.getOrNull()
    }

    /**
     * The "+" on a recipe row: one serving through the one recipe logging path. The allergen scan runs first, and a
     * match stages the log behind the warning sheet. A recipe with no calorie figure is not logged.
     */
    fun requestLog(row: RecipeRowUi, slot: MealSlot, at: Long, timeChosen: Boolean = false) = viewModelScope.launch {
        if (!row.recipe.loggable) {
            messages.post(AppMessage(row.recipe.whyNoKcal ?: "${row.recipe.name} has no calories listed. Open it in Recipes to estimate them."))
            return@launch
        }
        val recipe = recipeDao.findById(row.recipe.id) ?: return@launch
        val scan = scanOf(recipe)
        if (scan.hasAnything) {
            _pending.value = PendingRecipeLog(recipe.id, recipe.name, scan, recipe.ingredientsText.takeIf { it.isNotBlank() })
        } else {
            logNow(recipe, slot, at, timeChosen)
        }
    }

    fun confirmPending(slot: MealSlot, at: Long, timeChosen: Boolean = false) {
        val p = _pending.value ?: return
        _pending.value = null
        viewModelScope.launch {
            val recipe = recipeDao.findById(p.recipeId) ?: return@launch
            logNow(recipe, slot, at, timeChosen, AllergenOverride.noteFor(p.scan))
        }
    }

    fun dismissPending() { _pending.value = null }

    private suspend fun logNow(recipe: RecipeEntity, slot: MealSlot, requestedAt: Long, timeChosen: Boolean, overrideNote: String? = null) {
        // Stamped when confirmed for today; a backdated day keeps its noon.
        val at = com.zeroindex.intake.domain.log.LogMoment.resolve(requestedAt, timeChosen, clock.nowMillis(), clock.zone())
        val logged = logger.logServings(recipe, slot, estimate = estimateTotalsFor(recipe), servings = 1.0, at = at) ?: return
        val entry = if (overrideNote != null) foodLog.markOverridden(logged, overrideNote) else logged
        messages.post(AppMessage("Logged ${recipe.name} to ${slot.label}", "Undo", logConfirmation = true) { foodLog.softDelete(entry.id) })
    }

    private companion object {
        val estimateMemo = java.util.concurrent.ConcurrentHashMap<EstimateKey, RecipeCandidate>()
    }
}
