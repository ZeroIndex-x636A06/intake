package com.zeroindex.intake.ui.screens.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.coach.CoachRepository
import com.zeroindex.intake.data.db.dao.HealthSummaryDao
import com.zeroindex.intake.data.health.toDailyHealth
import com.zeroindex.intake.domain.health.ActivityToday
import com.zeroindex.intake.data.repository.MealPlanRepository
import com.zeroindex.intake.data.repository.MealLogResult
import com.zeroindex.intake.data.repository.RecipeContent
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.settings.ExportReminderRule
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.data.profile.BaselineSnapshot
import com.zeroindex.intake.data.repository.BodyRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.HydrationRepository
import com.zeroindex.intake.domain.coach.DailyFocus
import com.zeroindex.intake.domain.time.Clock
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import com.zeroindex.intake.data.profile.ProfileRepository
import com.zeroindex.intake.data.repository.TrainingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import com.zeroindex.intake.domain.training.ScheduleDay
import com.zeroindex.intake.domain.training.TodayPlan
import com.zeroindex.intake.domain.training.WorkoutSchedule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.zeroindex.intake.ui.screens.plan.PendingPlanAllergen
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

/** What the "Today's workout" card shows. */
sealed interface WorkoutCardState {
    data object Loading : WorkoutCardState

    /** No active program: offer to make one. */
    data object NoProgram : WorkoutCardState

    /** A session is open right now. */
    data class InProgress(val sessionId: String, val programName: String?) : WorkoutCardState

    /** [weekday] is the ISO weekday the day is scheduled on, or null when the program runs as a rotation. */
    data class Next(
        val programName: String,
        val dayName: String,
        val dayNumber: Int,
        val daysInProgram: Int,
        val weekday: Int? = null,
    ) : WorkoutCardState

    /** A weekday-scheduled program with nothing scheduled today: say what is next and when. */
    data class Rest(
        val programName: String,
        val nextDayName: String,
        val nextWeekday: Int,
        val daysAway: Int,
    ) : WorkoutCardState
}

/**
 * The planned or prepped meal: the main recipe of this week of the active plan, and the meal it is logged to now.
 * A plan week names no slot, so this is the time-of-day meal (never a snack): see [PlannedMealSlot].
 */
data class NextMealUi(val content: RecipeContent, val slot: MealSlot, val plannedMinute: Int? = null) {
    /** "7:30 AM" when the plan gave this meal a time, else null (the slot then comes from the clock, as before). */
    fun timeLabel(): String? = plannedMinute?.let { com.zeroindex.intake.domain.script.MealPlacement.display(it) }

    companion object {
        /**
         * The planned meal for a plan week: the slot and time the plan names for it (script `Meal:` / `At:`), else the
         * time-of-day meal at [now]. Never used by the quick log, which keeps choosing the nearest meal itself.
         */
        fun of(content: RecipeContent, extras: com.zeroindex.intake.domain.plan.PlanWeekExtras, now: java.time.LocalTime): NextMealUi {
            val minute = com.zeroindex.intake.domain.script.MealPlacement.parseStored(extras.mealTime)
            val slot = com.zeroindex.intake.domain.plan.PlannedMealSlot.resolve(
                com.zeroindex.intake.domain.script.MealPlacement.slotOfName(extras.mealSlot), minute, now,
            )
            return NextMealUi(content, slot, minute)
        }
    }
}

data class TodayExtras(
    val nextMeal: NextMealUi? = null,
    /** True when the monthly "export now" reminder is due (switch on, sync off, 30 days). */
    val exportDue: Boolean = false,
    val lastExportAt: Long? = null,
    val workout: WorkoutCardState = WorkoutCardState.Loading,
    val baseline: BaselineSnapshot? = null,
    /** "One thing to do today"; null until the first calculation. */
    val focus: DailyFocus? = null,
    /** Steps, last night's sleep and active calories from Health Connect; null with no data or no permission. */
    val activity: ActivityToday? = null,
)

/**
 * Today's two small additions, kept apart from [TodayViewModel] so the nutrition screen's state
 * stays as it was: the baseline-week card and the next-workout card.
 */
@HiltViewModel
class TodayExtrasViewModel @Inject constructor(
    private val training: TrainingRepository,
    profile: ProfileRepository,
    private val coach: CoachRepository,
    foodLog: FoodLogRepository,
    body: BodyRepository,
    hydration: HydrationRepository,
    private val plans: MealPlanRepository,
    private val settingsRepository: SettingsRepository,
    private val healthDao: HealthSummaryDao,
    private val messages: AppMessages,
    private val clock: Clock,
) : ViewModel() {

    init {
        viewModelScope.launch { settingsRepository.ensureFirstUse(clock.nowMillis()) }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val nextMeal = plans.observeCurrentWeekNumber().flatMapLatest { plans.observeWeekContent(it) }.map { week ->
        week?.main?.let { NextMealUi.of(it, week.extras, java.time.LocalTime.now(clock.zone())) }
    }

    private val exportState = settingsRepository.settings.map {
        ExportReminderRule.isDue(it.exportReminder, it.sync.paired, it.lastExportAtMillis, it.firstUseAtMillis, clock.nowMillis()) to it.lastExportAtMillis
    }

    /** "Log it": one tap logs the planned meal. An allergen match blocks it, exactly as on the Plan screen. */
    fun logNextMeal(next: NextMealUi) {
        viewModelScope.launch {
            val scan = plans.scanMeal(next.content)
            if (scan.hasAnything) {
                _allergenPending.value = PendingPlanAllergen(next.content, next.slot, null, null, scan)
                return@launch
            }
            doLogNextMeal(next, confirmed = false)
        }
    }

    private val _allergenPending = MutableStateFlow<PendingPlanAllergen?>(null)
    val allergenPending: StateFlow<PendingPlanAllergen?> = _allergenPending.asStateFlow()

    fun dismissAllergenPending() { _allergenPending.value = null }

    /** "Log it anyway": the entry keeps "Logged despite: ...". */
    fun confirmAllergenPending() {
        val p = _allergenPending.value ?: return
        _allergenPending.value = null
        viewModelScope.launch { doLogNextMeal(NextMealUi(p.content, p.slot), confirmed = true) }
    }

    private suspend fun doLogNextMeal(next: NextMealUi, confirmed: Boolean) {
        run {
            when (val r = plans.logMeal(next.content, next.slot, allergenOverride = confirmed, noteDespite = confirmed)) {
                is MealLogResult.Blocked -> messages.post(AppMessage("Not logged: ${r.terms.joinToString()} matches your allergen profile."))
                is MealLogResult.Logged -> messages.post(
                    AppMessage(
                        text = "Logged ${next.content.recipe.name} to ${next.slot.label}",
                        actionLabel = "Undo",
                        onAction = { plans.undoLog(r.log) },
                    ),
                )
            }
        }
    }

    init {
        // The nightly job may not have run yet (a phone that was off); make the check-in if it is due.
        viewModelScope.launch { runCatching { coach.generateIfDue() } }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val workout = training.observeActiveProgram().flatMapLatest { program ->
        val days = if (program == null) flowOf(emptyList()) else training.observeDays(program.id)
        combine(days, training.observeInProgress(), training.observeSessionStats(1)) { dayList, inProgress, last ->
            val finished = last.firstOrNull()?.finishedAt
            when {
                inProgress != null -> WorkoutCardState.InProgress(inProgress.id, program?.name)
                program == null -> WorkoutCardState.NoProgram
                dayList.isEmpty() -> WorkoutCardState.NoProgram
                else -> {
                    val plan = WorkoutSchedule.planFor(
                        dayList.map { ScheduleDay(it.dayIndex, it.name, it.weekday) },
                        program.currentDayIndex,
                        clock.today().dayOfWeek.value,
                        trainedToday = finished != null && com.zeroindex.intake.domain.time.localDateOf(finished, clock.zone()) == clock.today(),
                    )
                    when (plan) {
                        is TodayPlan.Train -> WorkoutCardState.Next(
                            program.name, plan.day.name, dayList.indexOfFirst { it.dayIndex == plan.day.dayIndex } + 1,
                            dayList.size, plan.day.weekday,
                        )
                        is TodayPlan.Rest -> WorkoutCardState.Rest(program.name, plan.next.name, plan.next.weekday ?: 1, plan.daysAway)
                        TodayPlan.NoDays -> WorkoutCardState.NoProgram
                    }
                }
            }
        }
    }

    /** Recomputed whenever anything it reads changes: food, weigh-ins, water, workouts, the baseline or a pending check-in. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val focus = listOf<kotlinx.coroutines.flow.Flow<Any?>>(
        coach.observePendingCount(),
        foodLog.observeDayTotals(clock.today()),
        body.observeLatest(),
        hydration.observeDay(clock.today()),
        training.observeSessions(),
        profile.observeBaseline(),
    ).let { fs -> combine(fs) { Unit } }.mapLatest { runCatching { coach.dailyFocus() }.getOrNull() }

    private val activity = healthDao.observeForDay(clock.todayRange().startInclusive).map { ActivityToday.from(it?.toDailyHealth()) }

    val extras: StateFlow<TodayExtras> = combine(workout, profile.observeBaseline(), focus, nextMeal, combine(exportState, activity) { e, a -> e to a }) { w, b, f, n, ea ->
        val (e, a) = ea
        TodayExtras(nextMeal = n, exportDue = e.first, lastExportAt = e.second, workout = w, baseline = b, focus = f, activity = a)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayExtras())
}
