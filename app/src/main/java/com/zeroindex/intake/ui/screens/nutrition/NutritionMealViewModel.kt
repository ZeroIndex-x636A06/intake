package com.zeroindex.intake.ui.screens.nutrition

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.db.entity.FoodLogEntity
import com.zeroindex.intake.data.repository.AllergenRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.FoodRepository
import com.zeroindex.intake.data.repository.MealTemplateRepository
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.allergen.AllergenLogGate
import com.zeroindex.intake.domain.allergen.AllergenOverride
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.ui.allergen.PendingEntryAllergen
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.CoreMacro
import com.zeroindex.intake.domain.nutrition.MealItemFacts
import com.zeroindex.intake.domain.nutrition.MealSummary
import com.zeroindex.intake.domain.nutrition.MealTotals
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.nutrition.NutritionDay
import com.zeroindex.intake.domain.nutrition.PortionStep
import com.zeroindex.intake.domain.food.EntryPortion
import com.zeroindex.intake.domain.food.ServingDisplay
import com.zeroindex.intake.domain.food.ServingStep
import com.zeroindex.intake.domain.nutrition.QuickAddField
import com.zeroindex.intake.domain.nutrition.QuickAddLimits
import com.zeroindex.intake.domain.nutrition.Unlisted
import com.zeroindex.intake.domain.swap.SwapAllergen
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.units.PortionUnit
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.ui.allergen.chipDetail
import com.zeroindex.intake.ui.allergen.traceChipLabel
import com.zeroindex.intake.ui.allergen.verdict
import com.zeroindex.intake.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** One logged item on the per-meal screen. */
data class MealItemUi(
    val entry: FoodLogEntity,
    val name: String,
    /** What the food's brand says, when the entry is backed by a food. */
    val brand: String? = null,
    /** The food's picture address (Open Food Facts), when it has one. */
    val imageUrl: String? = null,
    /** What the amount is: "10 Chicken McNuggets (162 g)", "20 pieces · 2 servings", "1 serving (162 g)", "150 g". */
    val portion: String,
    val kcal: Int,
    /** True when − and + can change the entry. A quick add, or an entry from before servings were kept, cannot. */
    val canStep: Boolean,
    /** The middle of the stepper ("2", "1.5", or the grams of an entry with no serving weight). */
    val quantity: String? = null,
    /** How − and + act on this entry (see [EntryPortion]). */
    val portionView: EntryPortion.View = EntryPortion.View(EntryPortion.Mode.NONE, null, null, true, portion, null),
    val drinkCategory: String? = null,
    /** Set only when the local allergen check found something (Contains, May contain, Check the label). */
    val allergen: SwapAllergen? = null,
    val allergenDetail: String? = null,
    /** "May contain milk (trace)" when the whole verdict is a label's trace line (same words as Log food). */
    val allergenTrace: String? = null,
)

data class MealUi(
    val slot: MealSlot = MealSlot.BREAKFAST,
    val date: LocalDate = LocalDate.ofEpochDay(0),
    val dateLabel: String = "",
    val items: List<MealItemUi> = emptyList(),
    val totals: MealTotals = MealSummary.totals(emptyList()),
    /** What a new entry is stamped with, as a time of day: the entered time, else now (today) or the meal's usual time. */
    val time: LocalTime = LocalTime.NOON,
    val timeEntered: Boolean = false,
    val ready: Boolean = false,
)

/**
 * The per-meal screen: one meal of one day, with what is logged in it and the ways to add more. It reuses the food log
 * repository for every write (soft deletes only, with Undo) and Log food, reached through the nav host, for adding.
 * Nothing here calls a network or a model, and the allergen chip is the local engine's.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NutritionMealViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val foodLog: FoodLogRepository,
    private val foods: FoodRepository,
    private val allergens: AllergenRepository,
    private val templates: MealTemplateRepository,
    settings: SettingsRepository,
    private val messages: AppMessages,
    private val clock: Clock,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<Route.NutritionMeal>()

    /** The day this screen shows. Never later than today (see [NutritionDay]). */
    val date: LocalDate = NutritionDay.clamp(LocalDate.ofEpochDay(route.epochDay), clock.today())

    private val slot = MutableStateFlow(MealSlot.entries.firstOrNull { it.name == route.slot } ?: MealSlot.BREAKFAST)
    private val enteredTime = MutableStateFlow<LocalTime?>(null)

    private val items = combine(slot, foodLog.observeDay(date), foodLog.observeDrinkLogIds(date), settings.settings) { s, rows, drinkIds, st ->
        // A drink logged for this meal is listed in Drinks, not here (see DiaryGrouping).
        val inMeal = com.zeroindex.intake.domain.nutrition.DiaryGrouping.inMeal(rows, s, { it.mealSlot }, { it.id in drinkIds })
        Triple(s, inMeal.sortedBy { it.loggedAt }, st.portionUnit)
    }.mapLatest { (s, rows, u) ->
        // One engine setup for the whole meal, not one per item.
        val scanner = runCatching { allergens.foodScanner() }.getOrNull()
        Triple(s, rows.map { itemOf(it, u, scanner) }, rows)
    }

    val state: StateFlow<MealUi> = combine(items, enteredTime) { (s, itemUis, rows), entered ->
        val facts = rows.map {
            MealItemFacts(it.kcal, it.protein, it.carbs, it.fat, Unlisted.decodeMacros(it.unlistedNutrients))
        }
        val defaultTime = NutritionDay.timeOf(NutritionDay.loggingMillis(date, s, clock.nowMillis(), clock.zone()), clock.zone())
        MealUi(
            slot = s,
            date = date,
            dateLabel = NutritionDay.label(date, clock.today()),
            items = itemUis,
            totals = MealSummary.totals(facts),
            time = entered ?: defaultTime,
            timeEntered = entered != null,
            ready = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MealUi(slot = slot.value, date = date))

    private suspend fun itemOf(
        e: FoodLogEntity,
        u: PortionUnit,
        scanner: ((FoodEntity) -> AllergenScanResult)?,
    ): MealItemUi {
        val food = runCatching { e.foodId?.let { foods.findById(it) } }.getOrNull()
        val scan = runCatching {
            if (food != null && scanner != null) scanner(food) else allergens.scan(name = e.foodNameAtLog)
        }.getOrNull()
        val verdict = scan?.verdict()
        // The serving's own words: what was written at log time, else the food's. A note ("Logged despite milk") is not part
        // of it, and a recipe's "2 servings" label is a count, not a description (the count is kept in `servings`).
        val rawLabel = AllergenOverride.stripNoteOrNull(e.servingLabelAtLog)
        val countLabel = rawLabel?.let { Regex("""^\d+(\.\d+)? servings?\b""").containsMatchIn(it) } == true
        val label = EntryPortion.labelOf(e.servingLabelAtLog, e.servings, food?.servingLabel)
        val view = EntryPortion.of(
            grams = e.quantityGrams,
            servingGrams = e.servingGrams ?: food?.servingSizeGrams?.takeIf { it > 0 },
            servings = e.servings,
            label = label,
            weight = ServingDisplay.Weight { u.format(it) },
        )
        // "macros estimated" and the like ride after a recipe's count: keep them beside it.
        val tail = if (countLabel && e.servings != null) rawLabel?.substringAfter(" · ", "")?.takeIf { it.isNotBlank() } else null
        return MealItemUi(
            entry = e,
            name = e.foodNameAtLog,
            brand = food?.brand,
            imageUrl = food?.imageUrl,
            portion = if (tail != null) "${view.text} · $tail" else view.text,
            kcal = e.kcal.roundToInt(),
            canStep = view.canStep,
            quantity = view.quantity,
            portionView = view,
            drinkCategory = food?.drinkCategory,
            allergen = verdict?.takeIf { it != SwapAllergen.CLEAR },
            allergenDetail = scan?.chipDetail(),
            allergenTrace = scan?.traceChipLabel(),
        )
    }

    fun setSlot(s: MealSlot) { slot.value = s }
    fun setTime(t: LocalTime) { enteredTime.value = t }
    fun resetTime() { enteredTime.value = null }

    /** The stamp a new entry gets, for the route to Log food: the pill's time on this screen's day. */
    fun loggingMillis(): Long {
        val s = state.value
        return NutritionDay.loggingMillis(date, s.slot, clock.nowMillis(), clock.zone(), s.time)
    }

    /** True when the person set the time pill, so the stamp from [loggingMillis] is kept as chosen. */
    fun timeChosen(): Boolean = state.value.timeEntered

    /**
     * − and +: one step in servings (1 serving for a serving-based food, half a serving for a gram-based one; below one serving
     * 0.5 then 0.25, never zero). An entry with no serving weight steps by grams as before. Every write is the food log
     * repository's own edit, so sync and soft-delete rules hold. At the smallest amount a − asks to remove instead.
     */
    fun step(item: MealItemUi, up: Boolean) {
        val view = item.portionView
        val smallest = { messages.post(AppMessage("That is the smallest portion. Swipe the item to remove it.")) }
        viewModelScope.launch {
            when (view.mode) {
                EntryPortion.Mode.SERVINGS_OF_GRAMS -> {
                    val now = view.servings ?: return@launch
                    val sg = view.servingGrams ?: return@launch
                    val next = if (up) ServingStep.up(now, view.wholeSteps) else ServingStep.down(now, view.wholeSteps)
                    if (next == null) smallest() else foodLog.updateQuantity(item.entry, next * sg)
                }
                EntryPortion.Mode.SERVINGS_COUNT -> {
                    val now = view.servings ?: return@launch
                    val next = if (up) ServingStep.up(now, view.wholeSteps) else ServingStep.down(now, view.wholeSteps)
                    if (next == null) smallest() else foodLog.updateServings(item.entry, next)
                }
                EntryPortion.Mode.GRAMS -> {
                    val grams = item.entry.quantityGrams ?: return@launch
                    val next = if (up) PortionStep.up(grams) else PortionStep.down(grams)
                    if (next == null) smallest() else foodLog.updateQuantity(item.entry, next)
                }
                EntryPortion.Mode.NONE -> Unit
            }
        }
    }

    fun updateGrams(item: MealItemUi, grams: Double) { viewModelScope.launch { foodLog.updateQuantity(item.entry, grams) } }
    fun moveTo(item: MealItemUi, to: MealSlot) { viewModelScope.launch { foodLog.moveToSlot(item.entry, to) } }
    private val _pendingEntry = MutableStateFlow<PendingEntryAllergen?>(null)
    val pendingEntry: StateFlow<PendingEntryAllergen?> = _pendingEntry.asStateFlow()

    /**
     * Copies an entry to another meal. The entry's name is scanned as the profile is now (an entry that already says
     * "Logged despite" was chosen before and keeps that note), and a match waits behind the warning sheet.
     */
    fun copyTo(item: MealItemUi, to: MealSlot) {
        viewModelScope.launch {
            val e = item.entry
            val scan = if (AllergenOverride.alreadyNoted(e.foodNameAtLog)) {
                AllergenScanResult.CLEAN
            } else {
                allergens.scan(name = e.foodNameAtLog)
            }
            if (AllergenLogGate.decide(scan) is AllergenLogGate.Decision.Review) {
                _pendingEntry.value = PendingEntryAllergen(PendingEntryAllergen.Action.Copy(e, to), e.foodNameAtLog, scan)
            } else {
                foodLog.copyToSlot(e, to)
            }
        }
    }

    /** "Log it anyway" on the warning sheet. */
    fun confirmPendingEntry() {
        val p = _pendingEntry.value ?: return
        _pendingEntry.value = null
        viewModelScope.launch {
            val note = AllergenLogGate.overrideNote(p.scan)
            when (val a = p.action) {
                is PendingEntryAllergen.Action.Copy -> foodLog.markOverridden(foodLog.copyToSlot(a.entry, a.slot), note)
                is PendingEntryAllergen.Action.QuickCalories -> foodLog.markOverridden(writeQuickCalories(a.name, a.kcal, a.slot, a.at), note)
                is PendingEntryAllergen.Action.EatOut, is PendingEntryAllergen.Action.WaterAgain -> Unit
            }
        }
    }

    fun dismissPendingEntry() { _pendingEntry.value = null }

    /** Soft delete with Undo. */
    fun remove(item: MealItemUi) = removeAll(listOf(item.entry), "Removed ${item.name}")

    /** "Clear meal": every item of this meal, soft deleted, with one Undo. */
    fun clearMeal() {
        val rows = state.value.items.map { it.entry }
        if (rows.isEmpty()) return
        removeAll(rows, "Cleared ${slotName(state.value.slot)}")
    }

    private fun removeAll(rows: List<FoodLogEntity>, text: String) {
        viewModelScope.launch {
            rows.forEach { foodLog.softDelete(it.id) }
            messages.post(AppMessage(text = text, actionLabel = "Undo", onAction = { foodLog.restore(rows) }))
        }
    }

    /** What the calories dialog accepts, or the reason it does not. Blank name is fine. */
    fun quickAddProblem(kcalText: String): String? {
        val v = kcalText.trim().toDoubleOrNull() ?: return "Type the calories"
        return if (v <= 0.0) "Type the calories" else QuickAddLimits.problem(QuickAddField.KCAL, v)
    }

    /**
     * "Quick add calories": energy only. Protein, carbs and fat are recorded as not listed, never as 0 g, so the totals
     * say "at least" or "not listed" instead of claiming none.
     */
    fun quickAddCalories(name: String, kcalText: String) {
        val kcal = kcalText.trim().toDoubleOrNull() ?: return
        val label = name.trim().ifBlank { "Quick add" }
        val slotNow = state.value.slot
        val at = loggingMillis()
        viewModelScope.launch {
            // A typed name is scanned like any food name: a match waits behind the warning sheet.
            val scan = allergens.scan(name = label)
            if (AllergenLogGate.decide(scan) is AllergenLogGate.Decision.Review) {
                _pendingEntry.value = PendingEntryAllergen(PendingEntryAllergen.Action.QuickCalories(label, kcal, slotNow, at), label, scan)
            } else {
                writeQuickCalories(label, kcal, slotNow, at)
            }
        }
    }

    private suspend fun writeQuickCalories(label: String, kcal: Double, slot: MealSlot, at: Long): FoodLogEntity =
        foodLog.logPrepared(
            name = label,
            macros = Macros(kcal, 0.0, 0.0, 0.0),
            slot = slot,
            at = at,
            unknownMacros = setOf(CoreMacro.PROTEIN, CoreMacro.CARBS, CoreMacro.FAT),
        )

    /** "Save as meal template": this meal's items under [name]. An empty meal cannot be saved. */
    fun saveAsTemplate(name: String) {
        viewModelScope.launch {
            val r = runCatching { templates.saveSlotAsTemplate(date, state.value.slot, name) }
            messages.post(AppMessage(if (r.isSuccess) "Saved \"${name.trim()}\" as a meal template" else "Log something in this meal first."))
        }
    }

    companion object {
        fun slotName(slot: MealSlot): String = when (slot) {
            MealSlot.BREAKFAST -> "Breakfast"
            MealSlot.LUNCH -> "Lunch"
            MealSlot.DINNER -> "Dinner"
            MealSlot.SNACK -> "Snacks"
            MealSlot.DRINKS -> "Drinks"
        }
    }
}
