package com.zeroindex.intake.ui.screens.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.zeroindex.intake.data.db.dao.HealthSummaryDao
import com.zeroindex.intake.data.db.dao.HydrationDao
import com.zeroindex.intake.data.db.dao.WorkoutDao
import com.zeroindex.intake.data.repository.BodyRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.TargetRepository
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.ai.LoggedDay
import com.zeroindex.intake.domain.health.HealthSeries
import com.zeroindex.intake.data.health.toDailyHealth
import com.zeroindex.intake.domain.health.DailyHealth
import com.zeroindex.intake.domain.health.DayPoint
import com.zeroindex.intake.domain.progress.DayValue
import com.zeroindex.intake.domain.progress.HistoryRange
import com.zeroindex.intake.domain.progress.InsightMetric
import com.zeroindex.intake.domain.progress.MetricHistory
import com.zeroindex.intake.domain.progress.MetricStats
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.time.localDateOf
import com.zeroindex.intake.ui.navigation.Route
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MetricDetailUiState(
    val metric: InsightMetric = InsightMetric.WEIGHT,
    val settings: AppSettings = AppSettings(),
    val today: LocalDate = LocalDate.now(),
    /** Ranges that have data to fill them; the selected [range] is always one of these. */
    val availableRanges: List<HistoryRange> = listOf(HistoryRange.WEEK),
    val range: HistoryRange = HistoryRange.MONTH,
    /** Days inside [range], oldest first, in display units. */
    val days: List<DayValue> = emptyList(),
    /** The line over the dots: a moving average of the counted days (the days themselves for a week). */
    val trend: List<DayValue> = emptyList(),
    val stats: MetricStats? = null,
    val loaded: Boolean = false,
) {
    val partialDays: Int get() = days.count { it.partial }
}

/**
 * The history behind an Insights card: one metric's daily values over a week, month, 3 months or year, from the Room rows the
 * card itself reads (health days, hydration logs, food logs, weigh-ins, working sets). Nothing is stored here and nothing
 * is filled in for a missing day.
 */
@HiltViewModel
class MetricDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val bodyRepository: BodyRepository,
    private val foodLogRepository: FoodLogRepository,
    private val targetRepository: TargetRepository,
    private val settingsRepository: SettingsRepository,
    private val healthDao: HealthSummaryDao,
    private val hydrationDao: HydrationDao,
    private val workoutDao: WorkoutDao,
    private val clock: Clock,
    private val tdeeRepository: com.zeroindex.intake.data.repository.TdeeRepository,
    private val autoTargets: com.zeroindex.intake.data.profile.AutoTargets,
    private val messages: com.zeroindex.intake.ui.AppMessages,
) : ViewModel() {

    private val metric = MutableStateFlow(InsightMetric.fromKey(savedStateHandle.toRoute<Route.MetricDetail>().metric))
    private val requestedRange = MutableStateFlow(
        // Opens on the Insights range it was reached from; a range with too little data still falls back to the longest that has some.
        when (savedStateHandle.toRoute<Route.MetricDetail>().range?.let { r -> ProgressRange.entries.firstOrNull { it.name == r } }) {
            ProgressRange.THREE_MONTHS, ProgressRange.SIX_MONTHS -> HistoryRange.THREE_MONTHS
            ProgressRange.YEAR, ProgressRange.ALL -> HistoryRange.YEAR
            else -> HistoryRange.MONTH
        },
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MetricDetailUiState> = metric
        .flatMapLatest { selected ->
            val today = clock.today()
            val from = today.minusDays((HistoryRange.YEAR.days - 1).toLong())
            val zone = clock.zone()
            val start = clock.rangeFor(from).startInclusive
            val end = clock.rangeFor(today).endExclusive
            val settingsFlow = settingsRepository.settings
            val all: kotlinx.coroutines.flow.Flow<List<DayValue>> = when (selected) {
                InsightMetric.WEIGHT -> combine(bodyRepository.observeInRange(from, today), settingsFlow) { metrics, s ->
                    metrics.groupBy { localDateOf(it.measuredAt, zone) }
                        .map { (date, rows) -> rows.maxBy { it.measuredAt }.let { r -> DayValue(date, s.weightUnit.fromKg(r.weightKg), rowId = r.id) } }
                }
                InsightMetric.STEPS -> healthDao.observeInRange(start, end).map { rows ->
                    healthPoints(rows.map { it.toDailyHealth() }, zone) { HealthSeries.steps(it) }
                }
                InsightMetric.SLEEP -> healthDao.observeInRange(start, end).map { rows ->
                    healthPoints(rows.map { it.toDailyHealth() }, zone) { HealthSeries.sleepHours(it) }
                }
                InsightMetric.RESTING_HR -> healthDao.observeInRange(start, end).map { rows ->
                    healthPoints(rows.map { it.toDailyHealth() }, zone) { HealthSeries.restingHeartRate(it) }
                }
                InsightMetric.WATER -> combine(hydrationDao.observeLogsInRange(start, end), settingsFlow) { logs, s ->
                    logs.groupBy { localDateOf(it.loggedAt, zone) }
                        .mapNotNull { (date, rows) ->
                            rows.sumOf { it.effectiveMl }.takeIf { it > 0 }?.let { DayValue(date, s.volumeUnit.fromMl(it)) }
                        }
                }
                InsightMetric.CALORIES, InsightMetric.PROTEIN -> combine(
                    foodLogRepository.observeDayTotalsByDate(from, today),
                    kotlinx.coroutines.flow.flow { emit(targetRepository.baseTargetFor(today)) },
                ) { totals, target ->
                    totals.mapNotNull { (date, t) ->
                        if (!LoggedDay.hasFood(t.kcal)) return@mapNotNull null
                        // Complete-day rule (domain/ai/LoggedDay), against the base target. With no target there is nothing to
                        // measure against, so every day with food counts.
                        val complete = target == null || LoggedDay.isComplete(t.kcal, 0, target.kcal)
                        val value = if (selected == InsightMetric.CALORIES) t.kcal else t.protein
                        DayValue(date, value, partial = !complete)
                    }
                }
                InsightMetric.TRAINING_VOLUME -> combine(workoutDao.observeWorkingSetsInRange(start, end), settingsFlow) { sets, s ->
                    sets.groupBy { localDateOf(it.completedAt, zone) }
                        .mapNotNull { (date, rows) ->
                            rows.sumOf { it.weightKg * it.reps }.takeIf { it > 0 }?.let { DayValue(date, s.weightUnit.fromKg(it)) }
                        }
                }
            }
            combine(all, requestedRange, settingsFlow) { values, requested, settings ->
                val available = MetricHistory.availableRanges(values, today)
                val range = if (requested in available) requested else available.last { it.days <= requested.days }
                val days = MetricHistory.window(values, today, range)
                MetricDetailUiState(
                    metric = selected,
                    settings = settings,
                    today = today,
                    availableRanges = available,
                    range = range,
                    days = days,
                    trend = MetricHistory.movingAverage(days, MetricHistory.smoothingDays(range)),
                    stats = MetricHistory.stats(days),
                    loaded = true,
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MetricDetailUiState(metric = metric.value))

    /** Corrects a weigh-in. [kg] is already in kilograms (see WeighInEdit). */
    fun editWeighIn(id: String, kg: Double) = viewModelScope.launch {
        bodyRepository.updateWeight(id, kg)
        refreshTargets()
    }

    /** Soft-deletes a weigh-in and offers Undo. */
    fun deleteWeighIn(id: String) = viewModelScope.launch {
        bodyRepository.softDelete(id)
        // Post at once: recalculating the targets can take seconds on a slow phone, and the Undo window must not be spent on it.
        messages.post(
            com.zeroindex.intake.ui.AppMessage("Weigh-in deleted", "Undo") {
                bodyRepository.restore(id)
                refreshTargets()
            },
        )
        refreshTargets()
    }

    private suspend fun refreshTargets() {
        tdeeRepository.recalculate()
        autoTargets.refresh()
    }

    fun selectRange(range: HistoryRange) {
        requestedRange.value = range
    }

    fun selectMetric(next: InsightMetric) {
        metric.value = next
    }

    private fun healthPoints(
        days: List<DailyHealth>,
        zone: java.time.ZoneId,
        pick: (List<DailyHealth>) -> List<DayPoint>,
    ): List<DayValue> = pick(days).map { DayValue(localDateOf(it.dayStartMillis, zone), it.value) }
}
