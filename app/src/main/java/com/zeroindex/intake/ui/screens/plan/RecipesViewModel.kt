package com.zeroindex.intake.ui.screens.plan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.recipes.HuntResult
import com.zeroindex.intake.data.ai.recipes.HuntProgress
import com.zeroindex.intake.data.ai.recipes.HuntedRecipe
import com.zeroindex.intake.data.ai.recipes.RecentHuntsStore
import com.zeroindex.intake.data.ai.recipes.RecipeHunter
import com.zeroindex.intake.domain.ai.SavedHunt
import com.zeroindex.intake.domain.ai.HuntKeys
import com.zeroindex.intake.data.db.dao.RecipeDao
import com.zeroindex.intake.data.db.entity.RecipeEntity
import com.zeroindex.intake.data.ai.AiGateway
import com.zeroindex.intake.data.repository.AllergenRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.MealPlanRepository
import com.zeroindex.intake.data.repository.RecipeRepository
import com.zeroindex.intake.data.repository.RecipeView
import com.zeroindex.intake.data.recipe.RecipeNutritionEstimator
import com.zeroindex.intake.domain.recipe.RecipeEstimate
import com.zeroindex.intake.domain.recipe.ServingsStep
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.screens.today.displayName
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.domain.recipe.ReferenceFood
import com.zeroindex.intake.domain.ai.RecipeQuery
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.ui.addfood.PendingRecipeLog
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import com.zeroindex.intake.ui.allergen.chipDetail
import com.zeroindex.intake.ui.allergen.traceChipLabel
import com.zeroindex.intake.ui.allergen.verdict
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** My recipes, for the Plan hub and recipe detail. */
@HiltViewModel
class RecipeLibraryViewModel @Inject constructor(
    private val recipeDao: RecipeDao,
    private val recipeLogger: com.zeroindex.intake.data.repository.RecipeLogger,
    private val plans: MealPlanRepository,
    private val recipeRepo: RecipeRepository,
    private val estimator: RecipeNutritionEstimator,
    private val allergens: AllergenRepository,
    private val messages: AppMessages,
    private val clock: Clock,
    private val settings: com.zeroindex.intake.data.settings.SettingsRepository,
) : ViewModel() {
    /** Foods the person picked for ingredient lines of the estimate, by recipe and line. Kept while the screen is open. */
    private val picks = MutableStateFlow<Map<String, Map<Int, ReferenceFood>>>(emptyMap())

    /**
     * The estimate from a recipe's ingredient lines, only for a recipe the page left without some of calories,
     * protein, carbs or fat. Offline and deterministic; it never touches the network or an AI model.
     */
    fun estimateOf(recipeId: String): Flow<RecipeEstimate?> =
        kotlinx.coroutines.flow.combine(viewOf(recipeId), picks) { view, chosen ->
            val r = view?.recipe
            if (view == null || r == null) return@combine null
            val missing = r.kcalPerServing == null || r.proteinPerServing == null || r.carbsPerServing == null || r.fatPerServing == null
            if (!missing || view.ingredients.isEmpty()) {
                null
            } else {
                estimator.estimate(view.ingredients.map { it.text }, r.servings, chosen[recipeId].orEmpty())
            }
        }

    fun pickFood(recipeId: String, lineIndex: Int, food: ReferenceFood) {
        picks.update { all -> all + (recipeId to (all[recipeId].orEmpty() + (lineIndex to food))) }
    }

    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    /** "Add to this week": puts the recipe in the current week of the active plan. */
    fun addToThisWeek(recipe: RecipeEntity) = viewModelScope.launch {
        val where = plans.addToCurrentWeek(recipe)
        _notice.value = if (where != null) "Added to $where." else "Could not add it to a plan."
    }

    /** Null until the first read finishes, so a screen can say "loading" and not "No recipes yet". */
    val recipesOrNull: StateFlow<List<RecipeEntity>?> =
        recipeDao.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val recipes: StateFlow<List<RecipeEntity>> =
        recipesOrNull.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * The local engine's verdict per saved recipe, from its name and every ingredient line (the same scan Log food and
     * recipe detail use), so the Recipes list shows the same chips. Re-read when a recipe or the person's allergens
     * change. Empty when the person avoids nothing. A recipe with no ingredient lines is "only the name was checked",
     * never clear. Nothing here can clear a warning.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val verdicts: StateFlow<Map<String, com.zeroindex.intake.ui.addfood.RowAllergen>> = kotlinx.coroutines.flow.combine(
        recipes, allergens.observeAvoidedAllergens(), allergens.observeAliases(),
    ) { list, _, _ -> list }.mapLatest { list ->
        if (list.isEmpty() || allergens.avoidedAllergens().isEmpty()) {
            emptyMap()
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                recipeLogger.rowAllergens(list)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * True while the person avoids anything, so a row without a verdict yet shows the "Checking..." chip at once and
     * never looks like a clear recipe while the verdicts load (Q5b-5).
     */
    val avoidsAnything: StateFlow<Boolean> = allergens.observeAvoidedAllergens().map { it.isNotEmpty() }
        .distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The recipe page's chip: the same single verdict as the list (null while it loads, or when nothing is avoided). */
    fun verdictOf(recipeId: String): Flow<com.zeroindex.intake.ui.addfood.RowAllergen?> =
        verdicts.map { it[recipeId] }.distinctUntilChanged()

    /** One recipe with its ingredients in order, their groups and each line's own allergen tag. Reloads when the recipe changes. */
    fun viewOf(recipeId: String): Flow<RecipeView?> =
        recipes.map { list -> list.firstOrNull { it.id == recipeId } }
            .distinctUntilChanged()
            .map { if (it == null) null else recipeRepo.view(recipeId, settings.settings.first().volumeUnit) }

    /**
     * Estimated calories per serving for saved recipes whose page gave none, from their ingredient lines. The list shows
     * them with a "~". Recipes with a stored figure, and recipes with no lines, are left out.
     */
    val estimatedKcal: StateFlow<Map<String, Double>> = recipes.mapLatest { list ->
        list.filter { it.kcalPerServing == null && it.ingredientsText.isNotBlank() }.mapNotNull { r ->
            val lines = recipeRepo.view(r.id)?.ingredients?.map { it.text }.orEmpty()
            if (lines.isEmpty()) null
            else runCatching { estimator.estimate(lines, r.servings).perServing?.kcal }.getOrNull()?.let { r.id to it }
        }.toMap()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * Logs servings of a recipe (a half-serving step, so 0.5 or 1.5 are fine) and posts an Undo for the row. Numbers the
     * page gave are logged as they are; protein, carbs and fat it did not give come from the estimate when there is one
     * (and the row says so), and otherwise are stored as unlisted, not as 0 g.
     *
     * The same gate as Cook mode and the plan: the local scan runs first and a match waits behind the warning sheet,
     * holding the chosen servings and slot. Nothing is written until the person decides.
     */
    fun logServing(
        recipe: RecipeEntity,
        slot: MealSlot,
        estimate: RecipeEstimate?,
        servings: Double = 1.0,
        onDone: () -> Unit,
    ) = viewModelScope.launch {
        val scan = recipeLogger.scan(recipe)
        if (com.zeroindex.intake.domain.allergen.AllergenLogGate.decide(scan) is com.zeroindex.intake.domain.allergen.AllergenLogGate.Decision.Review) {
            _pendingLog.value = PendingServing(
                PendingRecipeLog(recipe.id, recipe.name, scan, recipe.ingredientsText.takeIf { it.isNotBlank() }),
                recipe, slot, estimate, servings,
            )
        } else if (writeServing(recipe, slot, estimate, servings, overrideNote = null)) {
            onDone()
        }
    }

    /** Writes the serving and posts the Undo. False when nothing was logged (no calorie figure). */
    private suspend fun writeServing(
        recipe: RecipeEntity,
        slot: MealSlot,
        estimate: RecipeEstimate?,
        servings: Double,
        overrideNote: String?,
    ): Boolean {
        val entry = recipeLogger.logServings(recipe, slot, estimate?.perServing, servings, overrideNote = overrideNote) ?: return false
        messages.post(
            AppMessage(
                "Logged ${recipe.name}, ${ServingsStep.label(servings)}, to ${slot.displayName()}",
                actionLabel = "Undo",
                onAction = { plans.undoLog(entry) },
            ),
        )
        return true
    }

    /** "Log it anyway" on the warning sheet: logs the serving with "Logged despite: ..." kept on the entry. */
    fun confirmPendingServing(onDone: () -> Unit) {
        val p = _pendingLog.value ?: return
        _pendingLog.value = null
        viewModelScope.launch {
            val note = com.zeroindex.intake.domain.allergen.AllergenOverride.noteFor(p.pending.scan)
            if (writeServing(p.recipe, p.slot, p.estimate, p.servings, overrideNote = note)) onDone()
        }
    }

    fun dismissPendingServing() { _pendingLog.value = null }

    /** A serving held back by the allergen scan, waiting for the person's choice. */
    data class PendingServing(
        val pending: PendingRecipeLog,
        val recipe: RecipeEntity,
        val slot: MealSlot,
        val estimate: RecipeEstimate?,
        val servings: Double = 1.0,
    )

    private val _pendingLog = MutableStateFlow<PendingServing?>(null)
    val pendingLog: StateFlow<PendingServing?> = _pendingLog.asStateFlow()

    fun delete(recipe: RecipeEntity) = viewModelScope.launch { recipeDao.softDeleteRecipe(recipe.id, clock.nowMillis()) }
}

sealed interface HuntStage {
    data object NeedsKey : HuntStage
    data object Form : HuntStage
    data class Running(val steps: List<HuntProgress>) : HuntStage
    /** [working] is set while "Find more" runs, [error] when it failed and the earlier results are still shown. */
    data class Done(
        val result: HuntResult,
        /** [HuntKeys.urlKey] of every result already in My recipes, from the start and after each save. */
        val saved: Set<String> = emptySet(),
        val working: HuntProgress? = null,
        val error: String? = null,
        /** The Recent searches entry this result is saved under, so "Find more" updates it. */
        val huntId: String? = null,
    ) : HuntStage
    data class Failed(val message: String) : HuntStage
}

data class HuntUiState(
    val stage: HuntStage = HuntStage.Form,
    val query: RecipeQuery = RecipeQuery(),
    /** Recent searches, newest first, for the bottom of the start screen. */
    val recent: List<SavedHunt> = emptyList(),
)

@HiltViewModel
class RecipeHunterViewModel @Inject constructor(
    private val hunter: RecipeHunter,
    private val allergens: AllergenRepository,
    private val recentStore: RecentHuntsStore,
    private val gateway: AiGateway,
) : ViewModel() {

    private val _state = MutableStateFlow(
        HuntUiState(stage = if (!gateway.isConfigured()) HuntStage.NeedsKey else HuntStage.Form),
    )
    val state: StateFlow<HuntUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val avoided = allergens.avoidedAllergens()
            _state.update { it.copy(query = it.query.copy(avoidedAllergens = avoided)) }
        }
        viewModelScope.launch {
            recentStore.recent.collect { list -> _state.update { it.copy(recent = list) } }
        }
    }

    fun updateQuery(block: (RecipeQuery) -> RecipeQuery) = _state.update {
        // The avoided allergens are locked: nothing in the form can remove them.
        it.copy(query = block(it.query).copy(avoidedAllergens = it.query.avoidedAllergens))
    }

    fun hunt() {
        val query = _state.value.query
        _state.update { it.copy(stage = HuntStage.Running(emptyList())) }
        val huntId = "hunt-${hunter.now()}"
        viewModelScope.launch {
            runCatching {
                hunter.hunt(query) { progress ->
                    _state.update { s ->
                        val steps = (s.stage as? HuntStage.Running)?.steps.orEmpty()
                        s.copy(stage = HuntStage.Running(steps + progress))
                    }
                }
            }.onSuccess { result ->
                val saved = runCatching { hunter.savedKeys() }.getOrDefault(emptySet())
                remember(huntId, query, result)
                _state.update { it.copy(stage = HuntStage.Done(result, saved = saved, huntId = huntId)) }
            }
                .onFailure { e ->
                    _state.update {
                        it.copy(stage = HuntStage.Failed((e as? AiError)?.message ?: "The search failed. Try again."))
                    }
                }
        }
    }

    /** Continues the same search with everything already seen excluded. Runs only when the person taps Find more. */
    fun findMore() {
        val done = _state.value.stage as? HuntStage.Done ?: return
        if (done.working != null) return
        val query = _state.value.query
        _state.update { it.copy(stage = done.copy(working = HuntProgress("Looking for more recipes…", 0), error = null)) }
        viewModelScope.launch {
            runCatching {
                hunter.hunt(query, previous = done.result) { progress ->
                    _state.update { s ->
                        val cur = s.stage as? HuntStage.Done ?: return@update s
                        s.copy(stage = cur.copy(working = progress))
                    }
                }
            }.onSuccess { result ->
                val saved = runCatching { hunter.savedKeys() }.getOrDefault(emptySet())
                done.huntId?.let { remember(it, query, result) }
                _state.update { s ->
                    val cur = s.stage as? HuntStage.Done ?: return@update s
                    s.copy(stage = cur.copy(result = result, working = null, saved = cur.saved + saved))
                }
            }.onFailure { e ->
                _state.update { s ->
                    val cur = s.stage as? HuntStage.Done ?: return@update s
                    s.copy(stage = cur.copy(working = null, error = (e as? AiError)?.message ?: "The search failed. Try again."))
                }
            }
        }
    }

    fun save(hunted: HuntedRecipe) = viewModelScope.launch {
        hunter.save(hunted)
        _state.update { s ->
            val done = s.stage as? HuntStage.Done ?: return@update s
            s.copy(stage = done.copy(saved = done.saved + HuntKeys.urlKey(hunted.recipe.sourceUrl)))
        }
    }

    fun backToForm() = _state.update { it.copy(stage = if (gateway.isConfigured()) HuntStage.Form else HuntStage.NeedsKey) }

    /**
     * Writes a finished search to Recent searches (the list keeps the newest 20). A failure to save never costs the person
     * the results on screen. The first save of a search is stamped now; a "Find more" keeps the original time.
     */
    private fun remember(huntId: String, query: RecipeQuery, result: HuntResult) {
        viewModelScope.launch {
            runCatching {
                val now = hunter.now()
                val created = recentStore.find(huntId)?.createdAt ?: now
                recentStore.save(hunter.toSaved(huntId, query, result, created), now)
            }
        }
    }

    /**
     * Reopens a saved search from what was stored: no search, no AI, no page downloads, nothing spent. Every recipe is
     * judged again on this phone against the allergen profile as it is now, and "Saved" is re-read from My recipes.
     */
    fun openRecent(id: String) {
        val saved = _state.value.recent.firstOrNull { it.id == id } ?: return
        if (_state.value.stage is HuntStage.Running) return
        _state.update { it.copy(stage = HuntStage.Running(listOf(HuntProgress("Reopening the saved results…", 0)))) }
        viewModelScope.launch {
            runCatching {
                val (query, result) = hunter.rebuild(saved)
                val keys = runCatching { hunter.savedKeys() }.getOrDefault(emptySet())
                query to HuntStage.Done(result, saved = keys, huntId = saved.id)
            }.onSuccess { (query, done) ->
                _state.update { it.copy(query = query, stage = done) }
            }.onFailure {
                _state.update { it.copy(stage = HuntStage.Form) }
            }
        }
    }

    /** Puts a saved search's parameters in the form and runs it again. Spends money, so the screen asks with a visible button. */
    fun runAgain(id: String) {
        val saved = _state.value.recent.firstOrNull { it.id == id } ?: return
        _state.update { it.copy(query = saved.query.toQuery(it.query.avoidedAllergens)) }
        hunt()
    }

    fun deleteRecent(id: String) {
        viewModelScope.launch { runCatching { recentStore.softDelete(id, hunter.now()) } }
    }
}
