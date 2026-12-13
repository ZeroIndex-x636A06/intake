package com.zeroindex.intake.ui.screens.today

import kotlin.math.roundToInt
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.ai.insight.DailyInsights
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.data.db.entity.AiInsightEntity
import com.zeroindex.intake.data.db.entity.FoodLogEntity
import com.zeroindex.intake.data.db.entity.HydrationLogEntity
import com.zeroindex.intake.data.db.entity.HydrationPresetEntity
import com.zeroindex.intake.data.repository.BodyRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.HydrationDay
import com.zeroindex.intake.domain.hydration.DrinkType
import com.zeroindex.intake.data.repository.HydrationRepository
import com.zeroindex.intake.data.repository.MealTemplateRepository
import com.zeroindex.intake.data.repository.TargetRepository
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.DayProgress
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.units.VolumeUnit
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One immutable state object per screen (SPEC §2). */
data class TodayUiState(
    val date: LocalDate = LocalDate.ofEpochDay(0),
    val isToday: Boolean = true,
    val isFuture: Boolean = false,
    val progress: DayProgress = DayProgress(Macros.ZERO, null),
    val slots: List<MealSlotUi> = emptyList(),
    val hasTarget: Boolean = false,
    val hydration: HydrationDay? = null,
    /** The water card's rows: one per actual drink and size (not per drink type). */
    val waterRows: List<com.zeroindex.intake.domain.hydration.WaterRow> = emptyList(),
    val hydrationPresets: List<HydrationPresetEntity> = emptyList(),
    val settings: AppSettings = AppSettings(),
    /** Net workout kcal included in the target (SPEC §12: clearly labelled). */
    val activityBonusKcal: Int = 0,
    /** What today's workout added to the target and why, or null with no workout or the option off. */
    val workoutLine: String? = null,
    /** Amendment §3: today's insight, if enabled, generated and not dismissed. */
    val insight: AiInsightEntity? = null,
    /** The latest weigh-in and its change over the last week, for the weight tile. */
    val latestWeightKg: Double? = null,
    val weightWeekDeltaKg: Double? = null,
    /** False only for the placeholder before the first database emission, so motion never fires on it. */
    val loaded: Boolean = false,
) {
    val totalEntries: Int get() = slots.sumOf { it.entries.size }
}

data class MealSlotUi(
    val slot: MealSlot,
    val entries: List<FoodLogEntity>,
    /** For the Drinks card: entry id to "with Lunch", for a drink that was logged for a meal. A drink with no meal has none. */
    val mealLabels: Map<String, String> = emptyMap(),
) {
    /** Each entry as its row shows it (whole kcal), so a meal card equals its rows and the day (Q24-3). */
    val kcal: Double get() = entries.sumOf { it.kcal.roundToInt().toDouble() }
    val protein: Double get() = entries.sumOf { it.protein }
}

internal fun MealSlot.displayName(): String = label

@HiltViewModel
class TodayViewModel @Inject constructor(
    private val foodLogRepository: FoodLogRepository,
    private val allergens: com.zeroindex.intake.data.repository.AllergenRepository,
    private val targetRepository: TargetRepository,
    private val hydrationRepository: HydrationRepository,
    private val drinkRepository: com.zeroindex.intake.data.repository.DrinkRepository,
    private val settingsRepository: SettingsRepository,
    private val templates: MealTemplateRepository,
    private val insights: DailyInsights,
    private val body: BodyRepository,
    private val clock: Clock,
    private val sharedDay: com.zeroindex.intake.ui.SharedDay,
    private val messages: AppMessages,
) : ViewModel() {

    private val selectedDate = sharedDay.date

    init {
        viewModelScope.launch { hydrationRepository.ensureDefaultPresets() }
        viewModelScope.launch { hydrationRepository.refreshWeather() }
        viewModelScope.launch { insights.ensureToday() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<TodayUiState> = selectedDate
        .flatMapLatest { date ->
            combine(
                combine(foodLogRepository.observeDay(date), foodLogRepository.observeDrinkLogIds(date)) { rows, drinkIds -> rows to drinkIds },
                foodLogRepository.observeDayTotals(date),
                targetRepository.observeTargetFor(date),
                hydrationRepository.observeDay(date),
                combine(
                    hydrationRepository.observePresets(),
                    settingsRepository.settings,
                    targetRepository.observeWorkoutTopUp(date),
                    insights.observeToday(),
                    body.observeAll(),
                ) { presets, settings, bonus, insight, metrics -> Extras(presets, settings, bonus, insight, metrics) },
            ) { (logs, drinkIds), totals, target, hydration, presetsAndSettings ->
                val today = clock.today()
                val slotOf = { e: FoodLogEntity -> e.mealSlot }
                val linked = { e: FoodLogEntity -> e.id in drinkIds }
                val drinks = com.zeroindex.intake.domain.nutrition.DiaryGrouping.drinks(logs, slotOf, linked)
                TodayUiState(
                    date = date,
                    isToday = date == today,
                    isFuture = date.isAfter(today),
                    progress = DayProgress(consumed = totals, target = target),
                    // The four meals always show, with their foods only. "Drinks" shows once any drink was logged that day,
                    // wherever it was logged from; a drink logged for a meal says which one and is not also under the meal.
                    slots = MealSlot.MEALS.map { slot ->
                        MealSlotUi(slot = slot, entries = com.zeroindex.intake.domain.nutrition.DiaryGrouping.inMeal(logs, slot, slotOf, linked))
                    } + MealSlotUi(
                        slot = MealSlot.DRINKS,
                        entries = drinks,
                        mealLabels = drinks.mapNotNull { e -> com.zeroindex.intake.domain.nutrition.DiaryGrouping.mealLabel(e.mealSlot)?.let { e.id to it } }.toMap(),
                    ).takeIf { it.entries.isNotEmpty() }.let { listOfNotNull(it) },
                    hasTarget = target != null,
                    hydration = hydration,
                    waterRows = run {
                        val byId = logs.associateBy { it.id }
                        com.zeroindex.intake.domain.hydration.WaterRows.group(
                            hydration.logs.map { h ->
                                val f = h.foodLogId?.let(byId::get)
                                com.zeroindex.intake.domain.hydration.WaterEntry(h.id, h.loggedAt, h.volumeMl, h.drinkType, f?.foodId, f?.foodNameAtLog, h.hydrationFactor)
                            },
                        )
                    },
                    hydrationPresets = presetsAndSettings.presets,
                    settings = presetsAndSettings.settings,
                    activityBonusKcal = presetsAndSettings.bonus.addedKcal,
                    workoutLine = presetsAndSettings.bonus.line,
                    insight = presetsAndSettings.insight?.takeIf { date == today && it.dismissedAt == null },
                    latestWeightKg = presetsAndSettings.metrics.firstOrNull()?.weightKg,
                    weightWeekDeltaKg = weeklyRate(presetsAndSettings.metrics),
                    loaded = true,
                )
            }
        }
        // The combine builds the whole state, including the weight smoothing: off the main thread (Q16-1, a cold-start ANR).
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = TodayUiState(date = clock.today()),
        )

    private data class Extras(
        val presets: List<HydrationPresetEntity>,
        val settings: AppSettings,
        val bonus: com.zeroindex.intake.domain.goals.WorkoutTopUp,
        val insight: AiInsightEntity?,
        val metrics: List<com.zeroindex.intake.data.db.entity.BodyMetricEntity>,
    )

    /** Kilograms per week over the last four weeks: the same number the Insights screen shows (Q11-4, [WeightRate]). */
    private fun weeklyRate(metrics: List<com.zeroindex.intake.data.db.entity.BodyMetricEntity>): Double? {
        val zone = clock.zone()
        val points = metrics.map {
            com.zeroindex.intake.domain.tdee.WeightPoint(com.zeroindex.intake.domain.time.localDateOf(it.measuredAt, zone).toEpochDay(), it.weightKg)
        }
        return com.zeroindex.intake.domain.tdee.WeightRate.weeklyKg(points, clock.today().toEpochDay())
    }

    /**
     * Water card "+": one more of exactly the entry's drink and portion (its food row and hydration numbers are copied,
     * never a generic drink picked by type). The food is scanned like any log: a warning waits behind the standard sheet.
     */
    fun addAnother(sampleId: String) {
        val sample = uiState.value.hydration?.logs?.firstOrNull { it.id == sampleId } ?: return
        if (!messages.logTapAllowed()) return
        viewModelScope.launch {
            val src = sample.foodLogId?.let { foodLogRepository.findById(it) }
            if (src != null) {
                val food = src.foodId?.let { drinkRepository.findFood(it) }
                val scan = if (food != null) allergens.scan(food) else allergens.scan(name = com.zeroindex.intake.domain.allergen.AllergenOverride.stripNote(src.foodNameAtLog))
                if (com.zeroindex.intake.domain.allergen.AllergenLogGate.decide(scan) is com.zeroindex.intake.domain.allergen.AllergenLogGate.Decision.Review) {
                    _pendingCopy.value = com.zeroindex.intake.ui.allergen.PendingEntryAllergen(
                        com.zeroindex.intake.ui.allergen.PendingEntryAllergen.Action.WaterAgain(sample),
                        com.zeroindex.intake.domain.allergen.AllergenOverride.stripNote(src.foodNameAtLog), scan,
                    )
                    return@launch
                }
            }
            drinkRepository.logAgain(sample, timestampForSelectedDay())
        }
    }

    /** Water card "-": removes the newest entry of that drink and size (a soft delete of its hydration and food rows). */
    fun removeLast(sampleId: String) {
        val log = uiState.value.hydration?.logs?.firstOrNull { it.id == sampleId } ?: return
        deleteWater(log)
    }

    /** The epoch day the protein burst last played; it plays once per day. */
    val lastCelebration: StateFlow<Long?> = settingsRepository.celebratedProteinDay
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun markCelebrated(epochDay: Long) { viewModelScope.launch { settingsRepository.setCelebratedProteinDay(epochDay) } }

    fun dismissInsight(insight: AiInsightEntity) = viewModelScope.launch { insights.dismiss(insight.id) }

    fun showPreviousDay() { selectedDate.value = selectedDate.value.minusDays(1) }
    /** Stops at today: a future day has nothing logged yet and would read as "today" (QA Q1-10). */
    fun showNextDay() {
        val next = selectedDate.value.plusDays(1)
        if (!next.isAfter(clock.today())) selectedDate.value = next
    }
    fun showToday() { selectedDate.value = clock.today() }
    /** The week strip and the month calendar: any day up to today (a later one is ignored by clamping to today). */
    fun showDay(date: LocalDate) { selectedDate.value = com.zeroindex.intake.domain.time.WeekStrip.clampToToday(clock.today(), date) }
    fun today(): LocalDate = clock.today()

    /** Soft delete with an Undo that brings the entry back (and its drink row, if it has one). */
    fun deleteLog(log: FoodLogEntity) = viewModelScope.launch {
        foodLogRepository.softDelete(log.id)
        messages.post(AppMessage("Removed ${log.foodNameAtLog}", "Undo") { foodLogRepository.restore(listOf(log)) })
    }

    private val _pendingCopy = MutableStateFlow<com.zeroindex.intake.ui.allergen.PendingEntryAllergen?>(null)
    val pendingCopy: StateFlow<com.zeroindex.intake.ui.allergen.PendingEntryAllergen?> = _pendingCopy.asStateFlow()

    /**
     * Copies an entry to another meal. The name is scanned as the profile is now (an entry that already says "Logged
     * despite" was chosen before and keeps that note), and a match waits behind the warning sheet.
     */
    fun copyLogToSlot(log: FoodLogEntity, slot: MealSlot) = viewModelScope.launch {
        val scan = if (com.zeroindex.intake.domain.allergen.AllergenOverride.alreadyNoted(log.foodNameAtLog)) {
            com.zeroindex.intake.domain.allergen.AllergenScanResult.CLEAN
        } else {
            allergens.scan(name = log.foodNameAtLog)
        }
        if (com.zeroindex.intake.domain.allergen.AllergenLogGate.decide(scan) is com.zeroindex.intake.domain.allergen.AllergenLogGate.Decision.Review) {
            _pendingCopy.value = com.zeroindex.intake.ui.allergen.PendingEntryAllergen(
                com.zeroindex.intake.ui.allergen.PendingEntryAllergen.Action.Copy(log, slot), log.foodNameAtLog, scan,
            )
        } else {
            foodLogRepository.copyToSlot(log, slot)
        }
    }

    /** "Log it anyway" on the warning sheet. */
    fun confirmPendingCopy() {
        val p = _pendingCopy.value ?: return
        _pendingCopy.value = null
        (p.action as? com.zeroindex.intake.ui.allergen.PendingEntryAllergen.Action.WaterAgain)?.let { w ->
            viewModelScope.launch {
                val logged = drinkRepository.logAgain(w.sample, timestampForSelectedDay())
                logged.foodLog?.let { foodLogRepository.markOverridden(it, com.zeroindex.intake.domain.allergen.AllergenLogGate.overrideNote(p.scan)) }
            }
            return
        }
        val a = p.action as? com.zeroindex.intake.ui.allergen.PendingEntryAllergen.Action.Copy ?: return
        viewModelScope.launch {
            foodLogRepository.markOverridden(
                foodLogRepository.copyToSlot(a.entry, a.slot),
                com.zeroindex.intake.domain.allergen.AllergenLogGate.overrideNote(p.scan),
            )
        }
    }

    fun dismissPendingCopy() { _pendingCopy.value = null }

    fun moveLogToSlot(log: FoodLogEntity, slot: MealSlot) = viewModelScope.launch {
        foodLogRepository.moveToSlot(log, slot)
    }

    fun updateQuantity(log: FoodLogEntity, grams: Double) = viewModelScope.launch {
        foodLogRepository.updateQuantity(log, grams)
    }

    /** Amendment §2: a prepped meal, saved so a tag or one tap logs it again. */
    fun saveSlotAsTemplate(slot: MealSlot, name: String, onSaved: () -> Unit) = viewModelScope.launch {
        templates.saveSlotAsTemplate(selectedDate.value, slot, name)
        onSaved()
    }

    // --- Water (amendment §3) ---------------------------------------------

    fun logWater(
        volumeMl: Double,
        presetId: String? = null,
        drink: DrinkType? = null,
        onLogged: (HydrationLogEntity) -> Unit = {},
    ) =
        viewModelScope.launch {
            onLogged(hydrationRepository.log(volumeMl, timestampForSelectedDay(), presetId, drink))
        }

    fun deleteWater(log: HydrationLogEntity) = viewModelScope.launch {
        // Names the actual drink, in the person's unit: "Removed 8.1 fl oz Oat milk, unsweetened".
        val name = log.foodLogId?.let { foodLogRepository.findById(it)?.foodNameAtLog }
            ?.let(com.zeroindex.intake.domain.allergen.AllergenOverride::stripNote) ?: log.drinkType.label
        hydrationRepository.delete(log.id)
        val unit = uiState.value.settings.volumeUnit
        messages.post(
            AppMessage(
                com.zeroindex.intake.domain.hydration.WaterRows.removedText(name, unit.format(log.volumeMl), unit.format(log.effectiveMl)),
                "Undo",
            ) { hydrationRepository.restore(log) },
        )
    }
    fun restoreWater(log: HydrationLogEntity) = viewModelScope.launch { hydrationRepository.restore(log) }

    fun saveWaterPreset(name: String, volumeMl: Double, existing: HydrationPresetEntity?, drink: DrinkType? = null) =
        viewModelScope.launch {
            if (drink == null) hydrationRepository.savePreset(name, volumeMl, existing)
            else hydrationRepository.savePreset(name, volumeMl, existing, drink)
        }

    fun deleteWaterPreset(preset: HydrationPresetEntity) =
        viewModelScope.launch { hydrationRepository.deletePreset(preset.id) }


    /**
     * Timestamp to attach when logging onto the viewed day. Logging onto a past
     * day keeps midday rather than "now", so the entry lands on the day the
     * user is looking at (SPEC §3.4).
     */
    fun timestampForSelectedDay(): Long {
        val date = selectedDate.value
        return if (date == clock.today()) {
            clock.nowMillis()
        } else {
            clock.rangeFor(date).startInclusive + 12 * 60 * 60 * 1000L
        }
    }
}
