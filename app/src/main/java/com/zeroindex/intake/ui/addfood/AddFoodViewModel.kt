package com.zeroindex.intake.ui.addfood

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.BackgroundDispatchers
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.foodref.FoodRefRepository
import com.zeroindex.intake.data.foodref.RefFood
import com.zeroindex.intake.data.foodref.RefPortion
import com.zeroindex.intake.data.keys.ApiKeyStore
import com.zeroindex.intake.data.repository.OffSearchOutcome
import com.zeroindex.intake.data.repository.OffSearchRepository
import com.zeroindex.intake.data.settings.FoodDataPrefs
import com.zeroindex.intake.domain.barcode.Barcodes
import com.zeroindex.intake.data.repository.AllergenRepository
import com.zeroindex.intake.data.repository.DrinkRepository
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.swap.SwapAllergen
import com.zeroindex.intake.domain.units.PortionUnit
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.domain.log.LogConfirmation
import com.zeroindex.intake.domain.log.LogUndoTarget
import com.zeroindex.intake.domain.log.LogUndoToken
import com.zeroindex.intake.ui.allergen.chipDetail
import com.zeroindex.intake.ui.allergen.recipeChipDetail
import com.zeroindex.intake.ui.allergen.traceChipLabel
import com.zeroindex.intake.ui.allergen.verdict
import com.zeroindex.intake.data.repository.BarcodeRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.FoodRepository
import com.zeroindex.intake.data.repository.FoodSearchRepository
import com.zeroindex.intake.data.repository.MenuHit
import com.zeroindex.intake.data.repository.MenuLogOutcome
import com.zeroindex.intake.data.repository.MenuLogRepository
import com.zeroindex.intake.data.repository.RemoteResult
import com.zeroindex.intake.data.repository.ScannedProduct
import com.zeroindex.intake.domain.allergen.AllergenEvidence
import com.zeroindex.intake.domain.allergen.AllergenOverride
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.domain.drinks.SearchScope
import com.zeroindex.intake.domain.food.settled
import com.zeroindex.intake.domain.allergen.CheckLabelTerm
import com.zeroindex.intake.domain.model.FoodSource
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.nutrition.NutrientKey
import com.zeroindex.intake.domain.nutrition.QuickAddLimits
import com.zeroindex.intake.domain.nutrition.Unlisted
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The modes of the Log food screen. There is no tab row: Search is the home (the lists before typing, the results after),
 * Scan and Photo are the buttons beside the search field, and Quick add is the "Quick calories" entry. [MY_FOODS] is the
 * mode of the separate My Foods and Drinks screen, which reads the person's whole list.
 */
enum class AddFoodTab {
    SEARCH,
    MY_FOODS,
    BARCODE,
    QUICK_ADD,
    PHOTO,
    ;

    companion object {
        /** Reads a route argument; anything unknown (including the old DRINKS) opens Search. */
        fun fromName(name: String?): AddFoodTab = entries.firstOrNull { it.name == name } ?: SEARCH
    }
}

/** What makes a food typed in by hand a drink: its category, caffeine (mg per serving) and strength (percent by volume). */
data class NewDrink(val category: com.zeroindex.intake.domain.drinks.DrinkCategory, val caffeineMg: Double? = null, val abvPercent: Double? = null)

/**
 * One result row's allergen chip: the local engine's verdict and the words it matched ("milk and peanuts").
 * [basis] says what a clear result rests on (a packaged product with no ingredient list and no allergen tags: the
 * chip then says so instead of "No allergens", `AllergenEvidence`).
 */
data class RowAllergen(
    val verdict: SwapAllergen,
    val detail: String?,
    /** What a clear verdict rests on; only read when [verdict] is clear. */
    val basis: AllergenEvidence.ClearBasis = AllergenEvidence.ClearBasis.LABEL_READ,
    /** The whole verdict is a label's "may contain" trace line: worded as a trace, still a warning. */
    val traceLabel: String? = null,
    /** True for a row whose verdict is still being worked out. It is shown as "Checking..." and is never a clear. */
    val checking: Boolean = false,
) {
    /** True when this is a clear result that must not read as clear: the chip says what was (not) checked. */
    val cautionClear: Boolean get() = verdict == SwapAllergen.CLEAR && basis.isCaution

    /**
     * True when the green "logged before, no flag" tick may sit beside the name: only a plain clear that rests on a read
     * label. Never beside a name-only or no-list chip, a flag or a placeholder (Q5a-24: one signal per row).
     */
    val allowsSafeTick: Boolean get() = !checking && !cautionClear && verdict == SwapAllergen.CLEAR

    companion object {
        /** The neutral placeholder for a row that has no verdict yet while the person avoids something. */
        val Checking = RowAllergen(SwapAllergen.CHECK_LABEL, null, checking = true)
    }
}

/** The chip for a food row, from the engine's scan of everything the row carries. */
fun rowAllergenOf(food: FoodEntity, scan: AllergenScanResult): RowAllergen {
    val verdict = scan.verdict()
    return RowAllergen(
        verdict = verdict,
        detail = scan.chipDetail(),
        basis = AllergenEvidence.clearBasis(food.source, food.isVerified, food.allergenTags),
        traceLabel = scan.traceChipLabel(),
    )
}

/**
 * The chip for a saved recipe or a template: THE one mapper every recipe surface uses (Recipes list, Log food > Mine,
 * recipe page, plan picker, templates), so one recipe never reads differently in two places. [ingredientLineCount] is
 * how many ingredient lines (foods, for a template) it has; [readLineCount] how many of them were read from a label or
 * allergen tags. A clear verdict is green only when every line was read (`AllergenEvidence.recipeClearBasis`).
 */
fun recipeRowAllergenOf(scan: AllergenScanResult, ingredientLineCount: Int, readLineCount: Int): RowAllergen =
    recipeRowAllergenOf(scan.verdict(), scan.recipeChipDetail(), scan.traceChipLabel(), ingredientLineCount, readLineCount)

/**
 * The same recipe chip from an already-decided verdict (the Swap sheet, Today's planned card and the plan screen carry a
 * verdict and matched terms rather than a scan). The basis is always `AllergenEvidence.recipeClearBasis`, so a recipe that
 * was only name-checked is never green anywhere (QA Q5b-2).
 */
fun recipeRowAllergenOf(
    verdict: SwapAllergen,
    detail: String?,
    traceLabel: String?,
    ingredientLineCount: Int,
    readLineCount: Int,
): RowAllergen = RowAllergen(
    verdict = verdict,
    detail = detail,
    traceLabel = traceLabel,
    basis = AllergenEvidence.recipeClearBasis(ingredientLineCount, readLineCount),
)

/**
 * The chip for an imported menu item, from today's scan. [statesNothing] is `MenuAllergenEvidence.statesNothing`: an
 * estimate, or an item with no ingredient text and no stated allergens, is never clear ("No ingredient list").
 */
fun menuRowAllergenOf(scan: AllergenScanResult, statesNothing: Boolean): RowAllergen = RowAllergen(
    verdict = scan.verdict(),
    detail = scan.chipDetail(),
    traceLabel = scan.traceChipLabel(),
    basis = if (statesNothing) AllergenEvidence.ClearBasis.NO_LIST else AllergenEvidence.ClearBasis.LABEL_READ,
)

/** One imported restaurant-menu row in search: the item, and its allergen chip when the person avoids anything. */
data class MenuRow(val hit: MenuHit, val allergen: RowAllergen?)

/** A save waiting on the allergen sheet's explicit confirmation (SPEC §7.2). */
data class PendingLog(
    val food: FoodEntity?,
    val name: String,
    val grams: Double?,
    val macros: Macros?,
    val scan: AllergenScanResult,
    /** A menu item's stated serving weight: it is logged as one serving of that weight. Null for a plain quick add. */
    val menuServingGrams: Double? = null,
    val isMenuItem: Boolean = false,
)

sealed interface SearchState {
    data object Idle : SearchState
    data object Loading : SearchState
    data class Remote(val results: List<FoodEntity>) : SearchState
    data object NeedsKey : SearchState
    data object NoResults : SearchState
    data class Failed(val message: String) : SearchState
}

/** The "Packaged foods (Open Food Facts)" section of search. */
sealed interface OffUiState {
    /** Not shown: switched off in settings, offline, or the query is too short. */
    data object Hidden : OffUiState
    data object Loading : OffUiState
    data class Results(val foods: List<FoodEntity>) : OffUiState
    data object Failed : OffUiState
}

sealed interface BarcodeState {
    data object Idle : BarcodeState
    data object Scanning : BarcodeState
    data object LookingUp : BarcodeState
    data class Found(val food: FoodEntity, val scan: AllergenScanResult, val fromCache: Boolean) :
        BarcodeState
    /** Open Food Facts answered, and has no usable record: offer "Add this product". */
    data class Unknown(val barcode: String, val reason: String?) : BarcodeState

    /** The lookup itself failed (offline, server error): offer retry as well as adding by hand. */
    data class LookupFailed(val barcode: String, val message: String) : BarcodeState
}

/**
 * Where a lookup result goes. Pure, so the routing is tested without a camera: a
 * product is shown, a missing one offers "Add this product" with the barcode kept,
 * and a failed lookup offers a retry.
 */
internal fun routeBarcodeResult(barcode: String, result: RemoteResult<ScannedProduct>): BarcodeState =
    when (result) {
        is RemoteResult.Success -> BarcodeState.Found(
            food = result.value.food,
            scan = result.value.scan,
            fromCache = result.value.fromCache,
        )
        RemoteResult.NotFound, RemoteResult.MissingKey -> BarcodeState.Unknown(barcode, null)
        is RemoteResult.Failed -> BarcodeState.LookupFailed(barcode, result.message)
    }

data class AddFoodUiState(
    val tab: AddFoodTab = AddFoodTab.SEARCH,
    /** Portions are shown and typed in this unit (Settings > Appearance and units). */
    val portionUnit: PortionUnit = PortionUnit.GRAMS,
    /** A drink's serving is shown as a volume in this unit (ml or fl oz). */
    val volumeUnit: com.zeroindex.intake.domain.units.VolumeUnit = com.zeroindex.intake.domain.units.VolumeUnit.MILLILITRES,
    /** The engine's verdict per food id, for the rows on screen. Empty when the person avoids nothing. */
    val rowAllergens: Map<String, RowAllergen> = emptyMap(),
    /** The same for the bundled USDA rows, keyed by `RefFood.id`. */
    val refAllergens: Map<Int, RowAllergen> = emptyMap(),
    /**
     * True when the person avoids something, so a row with no verdict yet is "Checking...", not blank. Rows and
     * verdicts come from different flows; a row must never look clear only because its verdict has not arrived.
     */
    val avoidsAnything: Boolean = false,
    /** False until the first real read of the phone's lists: the screen shows nothing, not "Nothing logged yet". */
    val loaded: Boolean = false,
    val recents: List<FoodEntity> = emptyList(),
    val localResults: List<FoodEntity> = emptyList(),
    val myFoods: List<FoodEntity> = emptyList(),
    val favorites: List<FoodEntity> = emptyList(),
    /** The foods the person typed in by hand, most logged first (a short list for the lists before typing). */
    val customFoods: List<FoodEntity> = emptyList(),
    /** The person's own drinks ("My drinks" and drinks typed in by hand), for the Drinks list before typing. */
    val myDrinks: List<FoodEntity> = emptyList(),
    /** The size each drink was last logged at (ml), so a drink row reads like the Drinks page. */
    val lastDrinkMl: Map<String, Double> = emptyMap(),
    /** The common drinks (water, coffee, milk...), most logged first, that fill the Drinks list after the person's own and recent ones. */
    val commonDrinks: List<FoodEntity> = emptyList(),
    val safeFoodIds: Set<String> = emptySet(),
    val searchState: SearchState = SearchState.Idle,
    val barcodeState: BarcodeState = BarcodeState.Idle,
    val pendingLog: PendingLog? = null,
    val hasUsdaKey: Boolean = false,
    /** The offline USDA database matches, ranked (docs/FOOD-DATA.md). */
    val refResults: List<RefFood> = emptyList(),
    val offState: OffUiState = OffUiState.Hidden,
    /** False once the debounce has settled and every local source has answered. */
    val offSearchEnabled: Boolean = true,
    /** Soft "Check the label" terms in force, for list rows and the portion step. */
    val checkLabelTerms: List<CheckLabelTerm> = emptyList(),
    /** Imported restaurant menu items matching the query (B1), scanned on this phone. */
    val menuRows: List<MenuRow> = emptyList(),
) {
    /** The chip for a phone or Open Food Facts row: the verdict, a "Checking..." placeholder, or none when nothing is avoided. */
    fun chipFor(foodId: String): RowAllergen? = rowAllergens[foodId] ?: RowAllergen.Checking.takeIf { avoidsAnything }

    /** The same for a bundled USDA row. */
    fun refChipFor(refId: Int): RowAllergen? = refAllergens[refId] ?: RowAllergen.Checking.takeIf { avoidsAnything }
}

@HiltViewModel
class AddFoodViewModel @Inject constructor(
    private val foodRepository: FoodRepository,
    private val foodLogRepository: FoodLogRepository,
    private val foodSearchRepository: FoodSearchRepository,
    private val barcodeRepository: BarcodeRepository,
    private val allergenRepository: AllergenRepository,
    private val apiKeyStore: ApiKeyStore,
    private val foodRefRepository: FoodRefRepository,
    private val offSearchRepository: OffSearchRepository,
    private val drinkRepository: DrinkRepository,
    private val menuLogRepository: MenuLogRepository,
    private val messages: AppMessages,
    private val clock: com.zeroindex.intake.domain.time.Clock,
    private val settingsRepository: SettingsRepository,
    foodDataPrefs: FoodDataPrefs,
) : ViewModel() {

    private val tab = MutableStateFlow(AddFoodTab.SEARCH)
    private val query = MutableStateFlow("")
    private val searchState = MutableStateFlow<SearchState>(SearchState.Idle)
    private val barcodeState = MutableStateFlow<BarcodeState>(BarcodeState.Idle)
    private val pendingLog = MutableStateFlow<PendingLog?>(null)

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private val localResults = query
        // Q11-1: one settled, trimmed query (SettledQuery), the same rule for every source.
        .settled()
        .flatMapLatest { q ->
            // Foods and drinks both: a drink found here is logged into the chosen meal like a food.
            if (q.isBlank()) flowOf(emptyList()) else foodRepository.search(q.trim()).map { found ->
                // Word-start matches first ("almo" before Salmon), the database's own order inside a tier.
                com.zeroindex.intake.domain.food.NameMatchRank.rank(found, q.trim(), { it.name }, { it.brand.orEmpty() })
            }
        }
        // Building the Room query flow and ranking its rows were running on the main thread, once per settled query
        // (seen in a main-thread stack sample while typing: FoodDao_Impl.searchByName).
        .flowOn(Dispatchers.Default)

    /**
     * Imported restaurant menu items for the query. Scanned again here, off the main thread, so the chip is today's
     * verdict and not the one stored at import; it is also redone when the person changes what they avoid.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private val menuRows: kotlinx.coroutines.flow.Flow<List<MenuRow>> = combine(
        query.settled(),
        allergenRepository.observeAvoidedAllergens(),
        allergenRepository.observeAliases(),
    ) { q, _, _ -> q }.mapLatest { q ->
        if (q.trim().length < 2) {
            emptyList()
        } else {
            val avoidsSomething = allergenRepository.avoidedAllergens().isNotEmpty()
            menuLogRepository.search(q.trim()).map { hit ->
                val verdict = hit.scan.verdict()
                MenuRow(
                    hit,
                    if (avoidsSomething) {
                        RowAllergen(
                            verdict,
                            hit.scan.chipDetail(),
                            traceLabel = hit.scan.traceChipLabel(),
                            // A menu item whose source states nothing is "no list"; one with stated text was read.
                            basis = if (hit.noIngredientInfo) AllergenEvidence.ClearBasis.NO_LIST else AllergenEvidence.ClearBasis.LABEL_READ,
                        )
                    } else {
                        null
                    },
                )
            }
        }
    }

    /** The offline database's foods and drinks for the query (a drink is logged into the chosen meal like a food). */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private val refResults = query
        .settled()
        .flatMapLatest { q ->
            flow {
                emit(
                    if (q.length < com.zeroindex.intake.domain.food.SettledQuery.MIN_REFERENCE_CHARS) emptyList()
                    else foodRefRepository.search(q, scope = SearchScope.ALL),
                )
            }
        }
        .flowOn(BackgroundDispatchers.lookup)

    /**
     * Open Food Facts runs on a longer debounce than the on-phone sources, so a word
     * being typed does not become a request per keystroke. Only the query text is sent.
     */
    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    private val offState = query
        .debounce(OFF_DEBOUNCE_MS)
        .map { it.trim() }
        .distinctUntilChanged()
        .flatMapLatest { q ->
            flow {
                if (q.trim().length < OffSearchRepository.MIN_QUERY) {
                    emit(OffUiState.Hidden)
                } else {
                    emit(OffUiState.Loading)
                    emit(
                        when (val outcome = offSearchRepository.search(q, SearchScope.ALL)) {
                            is OffSearchOutcome.Results -> OffUiState.Results(outcome.foods)
                            OffSearchOutcome.Unavailable -> OffUiState.Hidden
                            OffSearchOutcome.Failed -> OffUiState.Failed
                        },
                    )
                }
            }
        }

    private data class Extras(
        val barcode: BarcodeState,
        val pending: PendingLog?,
        val refResults: List<RefFood>,
        val off: OffUiState,
        val offEnabled: Boolean,
    )

    // Shared, because both the screen state and the allergen chips read these. Collected twice, each collector
    // would run its own Open Food Facts search and get rows with different ids, and the chips, which are keyed by
    // id, would then belong to rows that are not on screen.
    private val extras = combine(
        barcodeState,
        pendingLog,
        refResults,
        offState,
        foodDataPrefs.settings,
    ) { barcode, pending, ref, off, prefs ->
        Extras(barcode, pending, ref, if (prefs.offSearch) off else OffUiState.Hidden, prefs.offSearch)
    }.flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val lists = combine(
        foodRepository.observeRecents(),
        foodRepository.observeFavorites(),
        allergenRepository.observeSafeFoodIds(),
        localResults,
        allergenRepository.observeCheckLabelTerms(),
    ) { recents, favorites, safeIds, results, terms ->
        Lists(recents, favorites, safeIds, results, terms)
        // The combine runs filters over up to 500 foods and the keyword table: not on the main thread (it was, as
        // shareIn collects in viewModelScope).
    }.flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private data class RowAllergens(val rows: Map<String, RowAllergen>, val refs: Map<Int, RowAllergen>, val avoids: Boolean)

    /** Every food on this phone, read once for both the Mine tab and its scan. Kept five seconds after the last watcher. */
    private val allFoods = foodRepository.observeAll()
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /** The whole food list, plus the two short lists the screen shows before anything is typed (the person's own foods and drinks). */
    private class Everything(val foods: List<FoodEntity>, val customFoods: List<FoodEntity>, val myDrinks: List<FoodEntity>, val commonDrinks: List<FoodEntity>, val lastDrinkMl: Map<String, Double>)

    private val everythingFlow = combine(allFoods, drinkRepository.observeMyDrinks(), drinkRepository.observeDrinks(null), drinkRepository.observeRecentDrinks(limit = 60)) { foods, drinks, common, recent ->
        Everything(
            foods = foods,
            customFoods = foods
                .filter { com.zeroindex.intake.domain.food.LogFoodHome.isCustomFood(it.source, it.drinkCategory) }
                .sortedWith(compareByDescending<FoodEntity> { it.timesLogged }.thenBy { it.name })
                .take(HOME_LIST_LIMIT),
            myDrinks = drinks.take(HOME_LIST_LIMIT),
            commonDrinks = common.take(HOME_LIST_LIMIT),
            // Latest log first, so the first size per drink is the last-logged one: the Drinks page's rule.
            lastDrinkMl = recent.asReversed().associate { it.food.id to it.lastMl },
        )
    }.flowOn(Dispatchers.Default).shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /**
     * The local engine's verdict for every row on screen, so a result list shows "Contains milk" before anything is
     * tapped. One engine setup per list. Empty when the person avoids nothing (no chips then).
     *
     * The scan starts again only when the rows to scan change ([ScanTargets]) or what the person avoids changes. The
     * lists, the search sources and the tab emit many times per keystroke (rows, drinks pointer, Open Food Facts,
     * verdicts); each one used to cancel and restart the whole scan although the rows were the same (Q6-3).
     */
    private val lastVerdicts = java.util.concurrent.ConcurrentHashMap<String, RowAllergen>()
    private val lastRefVerdicts = java.util.concurrent.ConcurrentHashMap<Int, RowAllergen>()
    private var verdictRules: Pair<*, *>? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val rowAllergens = combine(
        combine(lists, extras, searchState, tab, everythingFlow) { l, e, s, t, all ->
            ScanTargets.of(l.recents, l.favorites, l.localResults, all.foods, all.customFoods + all.myDrinks + all.commonDrinks, t, e.off, s, e.refResults)
        }.distinctUntilChanged(),
        allergenRepository.observeAvoidedAllergens().distinctUntilChanged(),
        allergenRepository.observeAliases(),
    ) { targets, avoided, aliases -> Triple(targets, avoided, aliases) }.transformLatest { (targets, avoided, aliases) ->
        // The last known verdict per food id survives a change of the rows (a one-tap log reorders the lists), so a row that
        // was already checked never goes back to "Checking..." while the scan runs again. A change in what the person
        // avoids (or its aliases) makes every verdict stale, so those start again.
        val rules = avoided to aliases
        if (rules != verdictRules) {
            verdictRules = rules
            lastVerdicts.clear()
            lastRefVerdicts.clear()
        }
        if (allergenRepository.avoidedAllergens().isEmpty()) {
            lastVerdicts.clear()
            lastRefVerdicts.clear()
            emit(RowAllergens(emptyMap(), emptyMap(), avoids = false))
        } else {
            val scan = allergenRepository.foodScanner()
            val foods = targets.foods
            val done = LinkedHashMap<String, RowAllergen>()
            val refs = LinkedHashMap<Int, RowAllergen>()
            for (food in foods) lastVerdicts[food.id]?.let { done[food.id] = it }
            for (ref in targets.refs) lastRefVerdicts[ref.id]?.let { refs[ref.id] = it }
            if (done.isNotEmpty() || refs.isNotEmpty()) emit(RowAllergens(LinkedHashMap(done), LinkedHashMap(refs), avoids = true))
            // A row not scanned yet has no entry and shows "Checking...", never a clear (chipFor). The first rows are
            // scanned and shown at once; the rest follow, one background thread, and stop as soon as the rows change.
            withContext(BackgroundDispatchers.scan) {
                for (food in foods.take(FIRST_SCAN_ROWS)) {
                    ensureActive()
                    done[food.id] = rowAllergenOf(food, scan(food)).also { lastVerdicts[food.id] = it }
                }
            }
            if (foods.size > FIRST_SCAN_ROWS || targets.refs.isNotEmpty()) {
                emit(RowAllergens(LinkedHashMap(done), LinkedHashMap(refs), avoids = true))
            }
            withContext(BackgroundDispatchers.scan) {
                for (food in foods.drop(FIRST_SCAN_ROWS)) {
                    ensureActive()
                    done[food.id] = rowAllergenOf(food, scan(food)).also { lastVerdicts[food.id] = it }
                }
                // A bundled USDA row is scanned as the food it becomes when chosen (its name: it is a generic food).
                for (ref in targets.refs) {
                    ensureActive()
                    FoodRefRepository.toFoodEntity(ref).let { refs[ref.id] = rowAllergenOf(it, scan(it)).also { v -> lastRefVerdicts[ref.id] = v } }
                }
            }
            emit(RowAllergens(done, refs, avoids = true))
        }
    }

    val uiState: StateFlow<AddFoodUiState> = combine(
        combine(tab, lists, searchState, extras) { a, c, d, f -> Quad(a, c, d, f) },
        rowAllergens,
        settingsRepository.settings.map { it.portionUnit to it.volumeUnit }.distinctUntilChanged(),
        everythingFlow,
        menuRows,
    ) { core, allergens, (portionUnit, volumeUnit), everything, menu ->
        val (tab, lists, search, extras) = core
        AddFoodUiState(
            portionUnit = portionUnit,
            volumeUnit = volumeUnit,
            rowAllergens = allergens.rows,
            refAllergens = allergens.refs,
            tab = tab,
            avoidsAnything = allergens.avoids,
            loaded = true,
            recents = lists.recents,
            localResults = lists.localResults,
            // Mine: every food on this phone (searched, scanned or made by hand) but the built-in drinks nobody touched.
            // Only the Mine tab reads this list: the other tabs get an empty one, so a food written elsewhere does not
            // make a new state (and a new composition) for a list nobody is looking at.
            myFoods = if (tab == AddFoodTab.MY_FOODS) {
                everything.foods.filter { it.createdAt != com.zeroindex.intake.data.db.entity.SEED_TIMESTAMP }
            } else {
                emptyList()
            },
            favorites = lists.favorites,
            customFoods = everything.customFoods,
            myDrinks = everything.myDrinks,
            commonDrinks = everything.commonDrinks,
            lastDrinkMl = everything.lastDrinkMl,
            safeFoodIds = lists.safeIds,
            searchState = search,
            barcodeState = extras.barcode,
            pendingLog = extras.pending,
            // The cached state, not a read of the encrypted store on every emission (it decrypts each time).
            hasUsdaKey = apiKeyStore.state.value.hasUsdaKey,
            refResults = extras.refResults,
            offState = extras.off,
            offSearchEnabled = extras.offEnabled,
            checkLabelTerms = lists.checkLabelTerms,
            menuRows = menu,
        )
    }
        // The assembling (a filter over every food on the phone, among others) is not main-thread work.
        .flowOn(Dispatchers.Default)
        .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AddFoodUiState(),
    )

    private data class Quad(
        val tab: AddFoodTab,
        val lists: Lists,
        val search: SearchState,
        val extras: Extras,
    )

    private data class Lists(
        val recents: List<FoodEntity>,
        val favorites: List<FoodEntity>,
        val safeIds: Set<String>,
        val localResults: List<FoodEntity>,
        val checkLabelTerms: List<CheckLabelTerm>,
    )

    fun selectTab(next: AddFoodTab) {
        tab.value = next
        if (next == AddFoodTab.BARCODE && barcodeState.value is BarcodeState.Idle) {
            barcodeState.value = BarcodeState.Scanning
        }
    }

    /** The words last sent, so the screen's own text field can start from them after a rotation. */
    val currentQuery: String get() = query.value

    /**
     * The words typed. The text field itself keeps its own state in the screen, so a keystroke never waits on the
     * flows below (Q1-3); each source debounces this on its own.
     */
    fun setQuery(next: String) {
        query.value = next
        if (next.isBlank()) searchState.value = SearchState.Idle
    }

    /** SPEC §5.1: local results show above remote ones; remote is explicit. */
    fun searchRemote() = viewModelScope.launch {
        val q = query.value.trim()
        if (q.isBlank()) return@launch
        searchState.value = SearchState.Loading
        searchState.value = when (val result = foodSearchRepository.searchRemote(q)) {
            is RemoteResult.Success -> {
                val foods = result.value
                if (foods.isEmpty()) SearchState.NoResults else SearchState.Remote(foods)
            }
            RemoteResult.MissingKey -> SearchState.NeedsKey
            RemoteResult.NotFound -> SearchState.NoResults
            is RemoteResult.Failed -> SearchState.Failed(result.message)
        }
    }

    fun onBarcodeScanned(barcode: String) {
        // The scanner and the typed field both deliver a normalized code; this is the
        // last line of defence for a caller that did not.
        val code = Barcodes.normalize(barcode) ?: return
        val current = barcodeState.value
        if (current !is BarcodeState.Scanning && current !is BarcodeState.Idle) return
        lookUp(code)
    }

    fun retryBarcode(barcode: String) = lookUp(barcode)

    private fun lookUp(code: String) {
        barcodeState.value = BarcodeState.LookingUp
        viewModelScope.launch {
            barcodeState.value = routeBarcodeResult(code, barcodeRepository.lookup(code))
        }
    }

    /** Copies a bundled USDA food into the user's foods and hands it back for the portion step. */
    fun chooseRef(ref: RefFood, onReady: (FoodEntity, List<RefPortion>) -> Unit) = viewModelScope.launch {
        onReady(foodRefRepository.copyToMyFoods(ref), ref.portions)
    }

    /** Saves a chosen Open Food Facts result and hands it back for the portion step. */
    fun chooseOff(food: FoodEntity, onReady: (FoodEntity) -> Unit) = viewModelScope.launch {
        onReady(offSearchRepository.adopt(food))
    }

    fun rescanBarcode() { barcodeState.value = BarcodeState.Scanning }

    /**
     * SPEC §7: every path runs the engine before anything is written. A match
     * stages the log behind the red sheet instead of saving.
     */
    fun requestLogFood(
        food: FoodEntity,
        grams: Double,
        slot: MealSlot,
        at: Long,
        timeChosen: Boolean = false,
        onLogged: () -> Unit,
    ) = viewModelScope.launch {
        val scan = allergenRepository.scan(food)
        if (scan.hasAnything) {
            pendingLog.value = PendingLog(food, food.name, grams, null, scan)
        } else {
            logOne(food, grams, slot, at, timeChosen)
            onLogged()
        }
    }

    fun requestQuickAdd(
        name: String,
        macros: Macros,
        slot: MealSlot,
        requestedAt: Long,
        onLogged: () -> Unit,
        timeChosen: Boolean = false,
    ) = viewModelScope.launch {
        val at = stamp(requestedAt, timeChosen)
        // The form disables Save for an out-of-range value; this keeps the save path honest too.
        if (QuickAddLimits.firstProblem(macros) != null) return@launch
        val label = name.ifBlank { "Quick add" }
        val scan = allergenRepository.scan(name = label)
        if (scan.hasAnything) {
            pendingLog.value = PendingLog(null, label, null, macros, scan)
        } else {
            val entry = foodLogRepository.quickAdd(label, macros, slot, at)
            // Quick calories leaves Log food at once (onLogged), taking the meal bar with it, so this snackbar is the only
            // confirmation and is never held back for the bar.
            messages.post(AppMessage(LogConfirmation.text(label), LogConfirmation.UNDO) { foodLogRepository.softDelete(entry.id) })
            onLogged()
        }
    }

    /**
     * The "+" on a restaurant-menu row: one serving as a quick add with the item's own numbers. The item is scanned
     * again first (the stored verdict can be stale); anything the person avoids stages it behind the warning sheet.
     * A row that says "ingredients not listed" is logged like any other: the chip on the row was the warning.
     */
    fun logMenuItem(row: MenuRow, slot: MealSlot, at: Long, timeChosen: Boolean = false) {
        if (!acceptQuickTap(row.hit.item.id)) return
        viewModelScope.launch { logMenuItemNow(row, slot, at, timeChosen) }
    }

    private suspend fun logMenuItemNow(row: MenuRow, slot: MealSlot, requestedAt: Long, timeChosen: Boolean) {
        when (val outcome = menuLogRepository.log(row.hit.item.id, slot, stamp(requestedAt, timeChosen))) {
            null -> messages.post(AppMessage("That menu item is no longer saved"))
            is MenuLogOutcome.NeedsConfirmation -> pendingLog.value = PendingLog(null, outcome.name, null, outcome.macros, outcome.scan, outcome.servingGrams, isMenuItem = true)
            is MenuLogOutcome.Logged -> messages.post(
                AppMessage("Logged ${row.hit.item.name} to ${slot.label}", "Undo", logConfirmation = true) { foodLogRepository.softDelete(outcome.log.id) },
            )
        }
    }

    fun confirmPendingLog(slot: MealSlot, requestedAt: Long, timeChosen: Boolean = false, onLogged: () -> Unit) {
        val pending = pendingLog.value ?: return
        pendingLog.value = null
        viewModelScope.launch {
            val at = stamp(requestedAt, timeChosen)
            // Every override path keeps "Logged despite: ..." on the entry (the warning itself is never cleared).
            val note = AllergenOverride.noteFor(pending.scan)
            when {
                pending.food != null && pending.grams != null ->
                    logOne(pending.food, pending.grams, slot, at, timeChosen, note)
                pending.macros != null ->
                    foodLogRepository.quickAdd(
                        pending.name, pending.macros, slot, at,
                        servings = if (pending.isMenuItem) 1.0 else null,
                        servingGrams = pending.menuServingGrams,
                    ).let { entry ->
                        foodLogRepository.markOverridden(entry, note)
                        messages.post(AppMessage(LogConfirmation.text(pending.name), LogConfirmation.UNDO) { foodLogRepository.softDelete(entry.id) })
                    }
            }
            onLogged()
        }
    }

    fun dismissPendingLog() { pendingLog.value = null }

    /** A drink goes through the one drink flow (hydration row and food-log row together); everything else is a food log. */
    /** A log for today is stamped when it is confirmed, not when the screen opened; a backdated day keeps its noon. */
    private fun stamp(at: Long, chosen: Boolean): Long = com.zeroindex.intake.domain.log.LogMoment.resolve(at, chosen, clock.nowMillis(), clock.zone())

    private suspend fun logOne(food: FoodEntity, amount: Double, slot: MealSlot, requestedAt: Long, timeChosen: Boolean, overrideNote: String? = null) {
        val at = stamp(requestedAt, timeChosen)
        if (food.drinkCategory != null) {
            val token = LogUndoToken()
            val logged = drinkRepository.log(food, amount, at, slot)
            token.complete(LogUndoTarget.drink(logged.hydration.id, logged.foodLog?.id))
            if (overrideNote != null) logged.foodLog?.let { foodLogRepository.markOverridden(it, overrideNote) }
            messages.post(AppMessage(LogConfirmation.text(food.name), LogConfirmation.UNDO) { drinkRepository.undoLog(token) })
        } else {
            val entry = foodLogRepository.logFood(food, amount, slot, at)
            if (overrideNote != null) foodLogRepository.markOverridden(entry, overrideNote)
            messages.post(AppMessage(LogConfirmation.text(food.name, slot.label), LogConfirmation.UNDO, logConfirmation = true) { foodLogRepository.softDelete(entry.id) })
        }
    }

    /** The "+" on a result row: logs the food's own serving (after the allergen check) and stays on the screen. */
    fun quickAddDefault(food: FoodEntity, slot: MealSlot, at: Long, timeChosen: Boolean = false) {
        // A fast double tap on the "+" must not write two identical entries: ignore a repeat for the same food at once.
        if (!acceptQuickTap(food.id)) return
        // A second tap while the first is still being written (the phone is lagging) is ignored too.
        if (!quickInFlight.add(food.id)) return
        val amount = if (food.drinkCategory != null) {
            com.zeroindex.intake.domain.drinks.DrinkSizes.defaultMl(uiState.value.lastDrinkMl[food.id], food.servingSizeGrams, 1.0)
        } else food.servingSizeGrams.coerceAtLeast(1.0)
        requestLogFood(food, amount.coerceAtLeast(1.0), slot, at, timeChosen) { }.invokeOnCompletion {
            // The repeat window restarts when the write ends, then the in-flight mark goes.
            quickTapGuard.finished(food.id, System.currentTimeMillis())
            quickInFlight.remove(food.id)
        }
    }

    private val quickInFlight: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private val quickTapGuard = com.zeroindex.intake.domain.log.TapGuard(QUICK_TAP_WINDOW_MS)

    private fun acceptQuickTap(key: String): Boolean =
        messages.logTapAllowed() && quickTapGuard.accept(key, System.currentTimeMillis())

    /** True while a snackbar is up: the lists on Log food keep room for their last row above it. */
    val snackbarVisible: StateFlow<Boolean> get() = messages.snackbarVisible

    /**
     * Creates a food by hand. The numbers the user types are for the serving
     * they described, so they are converted to per-100g before storing
     * (SPEC §4).
     */
    fun createFood(
        name: String,
        brand: String?,
        servingGrams: Double,
        servingLabel: String,
        kcal: Double,
        protein: Double,
        carbs: Double,
        fat: Double,
        barcode: String? = null,
        drink: NewDrink? = null,
        /** Allergens ticked by hand (catalog keys); stored as structured tags, which can only raise a warning. */
        allergenKeys: Set<String> = emptySet(),
        onCreated: (FoodEntity) -> Unit,
    ) = viewModelScope.launch {
        val per100 = 100.0 / servingGrams
        val food = foodRepository.create(
            name = name,
            brand = brand?.takeIf { it.isNotBlank() },
            barcode = barcode,
            servingSizeGrams = servingGrams,
            servingLabel = servingLabel.ifBlank { "1 serving" },
            kcalPer100g = kcal * per100,
            proteinPer100g = protein * per100,
            carbsPer100g = carbs * per100,
            fatPer100g = fat * per100,
            source = if (barcode.isNullOrBlank()) FoodSource.MANUAL else FoodSource.BARCODE,
            allergenTags = com.zeroindex.intake.domain.food.ManualAllergens.tags(allergenKeys),
            // The form asks for energy and the three macros only: the rest is not listed, not zero.
            unlistedNutrients = Unlisted.encode(NutrientKey.entries.toSet()),
            // A drink's serving is a volume and its numbers are per 100 ml, so the same per-100 maths holds (1 ml is 1 g).
            drinkCategory = drink?.category?.name,
            caffeineMgPer100ml = drink?.caffeineMg?.let { it * per100 },
            abvPercent = drink?.abvPercent?.takeIf { it > 0.0 },
        )
        onCreated(food)
    }

    fun toggleFavorite(food: FoodEntity) = viewModelScope.launch {
        foodRepository.toggleFavorite(food.id, !food.isFavorite)
    }

    private companion object {
        const val OFF_DEBOUNCE_MS = 600L
        const val QUICK_TAP_WINDOW_MS = 1_000L
        const val HOME_LIST_LIMIT = 12
        const val FIRST_SCAN_ROWS = 24
    }
}
