package com.zeroindex.intake.ui.screens.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.db.dao.HealthSummaryDao
import com.zeroindex.intake.data.db.entity.BodyMetricEntity
import com.zeroindex.intake.data.health.toDailyHealth
import com.zeroindex.intake.domain.health.DailyHealth
import com.zeroindex.intake.data.db.entity.TdeeEstimateEntity
import com.zeroindex.intake.data.photos.ProgressPhotoRepository
import com.zeroindex.intake.data.repository.BodyRepository
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.PerformanceRepository
import com.zeroindex.intake.data.repository.TargetRepository
import com.zeroindex.intake.data.repository.TdeeRepository
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.nutrition.MacroTarget
import com.zeroindex.intake.domain.progress.IntakeDays
import com.zeroindex.intake.domain.performance.OverlayWeek
import com.zeroindex.intake.domain.tdee.TrendPoint
import com.zeroindex.intake.domain.tdee.WeightPoint
import com.zeroindex.intake.domain.tdee.WeightRate
import com.zeroindex.intake.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** SPEC §11: selectable 1M / 3M / 6M / 1Y / All ranges. */
/**
 * [caption] is what the mockup prints beside a card title ("last 3 months"), so
 * every figure on the screen says which window it covers.
 */
enum class ProgressRange(val label: String, val days: Int?, val caption: String) {
    MONTH("1M", 30, "last month"),
    THREE_MONTHS("3M", 90, "last 3 months"),
    SIX_MONTHS("6M", 180, "last 6 months"),
    YEAR("1Y", 365, "last year"),
    ALL("All", null, "all time"),
}

data class ProgressUiState(
    val range: ProgressRange = ProgressRange.MONTH,
    val settings: AppSettings = AppSettings(),
    val metrics: List<BodyMetricEntity> = emptyList(),
    val trend: List<TrendPoint> = emptyList(),
    /** Oldest first, one slot per day in the range; null means nothing logged. */
    val dailyKcal: List<Double?> = emptyList(),
    val target: MacroTarget? = null,
    val tdee: TdeeEstimateEntity? = null,
    /** The last [ADHERENCE_DAYS] days, oldest first, null = nothing logged. Headline and grid both read this. */
    val adherence: List<Double?> = emptyList(),
    val proteinHitRate: Double? = null,
    /** Day counts, average and over-target count of [dailyKcal], from one computation. */
    val intakeStats: IntakeDays.Stats = IntakeDays.Stats(0, 0, null, 0),
    val photos: List<BodyMetricEntity> = emptyList(),
    val isRecalculating: Boolean = false,
    /** Amendment §2: weekly tonnage against best jump, for the overlay card. */
    val performance: List<OverlayWeek> = emptyList(),
    /** False only for the placeholder before the first database emission; the screen shows skeletons until then. */
    val loaded: Boolean = false,
    /** Health Connect days in the range, oldest first. Empty without data or permission; nothing is filled in. */
    val health: List<DailyHealth> = emptyList(),
    /** Progress photos (the dated timeline kept on this phone): how many, and when the newest was taken. */
    val photoCount: Int = 0,
    val photoNewestAt: Long? = null,
    /** The newest progress photo, whose thumbnail the Insights card shows. */
    val photoLatest: com.zeroindex.intake.domain.photos.PhotoMeta? = null,
    /** Kilograms per week over the last four weeks, whatever range is on screen; the same figure Today shows (Q11-4). */
    val weeklyChangeKg: Double? = null,
    val trendNowKg: Double? = null,
    /** Weigh-ins in the four-week window the rate is read over (Q14-2); not the chart range. */
    val rateWeighIns: Int = 0,
    /** Why there is no maintenance estimate yet, in days of each kind (Q11-6). */
    val tdeeReadiness: com.zeroindex.intake.domain.tdee.TdeeCalculator.Readiness? = null,
) {
    val latestWeightKg: Double? get() = metrics.maxByOrNull { it.measuredAt }?.weightKg
    /** The trend as of today over a fixed window, the same for every range (Q13-9); null when the range has no weigh-in. */
    val trendWeightKg: Double? get() = if (trend.isEmpty()) null else trendNowKg ?: trend.last().trendKg

    val averageIntake: Double? get() = intakeStats.averageKcal
    val daysLogged: Int get() = adherence.count { it != null && it > 0 }
    val daysInWindow: Int get() = adherence.size
}

/** The grid on Progress covers this many days, and so does the "N of the last N days" headline. */
const val ADHERENCE_DAYS = 28

@HiltViewModel
class ProgressViewModel @Inject constructor(
    private val bodyRepository: BodyRepository,
    private val foodLogRepository: FoodLogRepository,
    private val targetRepository: TargetRepository,
    private val tdeeRepository: TdeeRepository,
    private val autoTargets: com.zeroindex.intake.data.profile.AutoTargets,
    private val settingsRepository: SettingsRepository,
    private val performanceRepository: PerformanceRepository,
    private val healthDao: HealthSummaryDao,
    private val photoRepository: ProgressPhotoRepository,
    private val clock: Clock,
) : ViewModel() {

    private val range = MutableStateFlow(ProgressRange.MONTH)
    private val recalculating = MutableStateFlow(false)

    /** Any weigh-in or food log exists. True until read, so the first-run tip stays hidden until then (QA Q1-18). */
    val hasHistory: StateFlow<Boolean> = kotlinx.coroutines.flow.flow {
        emit(bodyRepository.hasAnyWeighIn() || foodLogRepository.hasAnyLog())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<ProgressUiState> = range
        .flatMapLatest { selected ->
            val today = clock.today()
            val from = selected.days?.let { today.minusDays((it - 1).toLong()) }
                ?: LocalDate.of(2000, 1, 1)

            combine(
                bodyRepository.observeInRange(from, today),
                bodyRepository.observeTrend(from, today),
                foodLogRepository.observeDayTotalsByDate(minOf(from, today.minusDays((ADHERENCE_DAYS - 1).toLong())), today),
                targetRepository.observeTargetFor(today),
                combine(
                    tdeeRepository.observeLatest(),
                    settingsRepository.settings,
                    bodyRepository.observeWithPhotos(),
                    photoRepository.observe(),
                    combine(
                        recalculating,
                        performanceRepository.observeOverlay(from, today),
                        healthDao.observeInRange(clock.rangeFor(from).startInclusive, clock.rangeFor(today).endExclusive),
                        // The weigh-ins the weekly rate is worked out from: the same window whatever the range (Q11-4).
                        bodyRepository.observeInRange(today.minusDays((WeightRate.SMOOTHING_DAYS - 1).toLong()), today),
                    ) { busy, weeks, health, recent -> Quad(busy, weeks, health.map { it.toDailyHealth() }, recent) },
                ) { tdee, settings, photos, timeline, busyWeeksHealth ->
                    val recent = busyWeeksHealth.fourth
                    val rate = WeightRate.weeklyKg(
                        recent.map { WeightPoint(com.zeroindex.intake.domain.time.localDateOf(it.measuredAt, clock.zone()).toEpochDay(), it.weightKg) },
                        today.toEpochDay(),
                    )
                    val points = recent.map { WeightPoint(com.zeroindex.intake.domain.time.localDateOf(it.measuredAt, clock.zone()).toEpochDay(), it.weightKg) }
                    Extras(rate, WeightRate.latestTrendKg(points, today.toEpochDay()), WeightRate.countInWindow(points, today.toEpochDay()), recent.map { com.zeroindex.intake.domain.time.localDateOf(it.measuredAt, clock.zone()).toEpochDay() }.toSet(), tdee, settings, photos, busyWeeksHealth.first, busyWeeksHealth.second, busyWeeksHealth.third, timeline.size, timeline.maxOfOrNull { it.takenAt }, timeline.maxByOrNull { it.takenAt })
                },
            ) { metrics, trend, intake, target, extras ->
                val byDay = intake
                val firstDay = if (selected.days != null) {
                    from
                } else {
                    metrics.minOfOrNull { com.zeroindex.intake.domain.time.localDateOf(it.measuredAt, clock.zone()) }
                        ?: byDay.keys.minOrNull()
                        ?: today
                }
                val series = IntakeDays.series(byDay, firstDay, today).takeLast(400)
                val seriesFirst = today.minusDays((series.size - 1).toLong())
                val adherence = IntakeDays.series(byDay, today.minusDays((ADHERENCE_DAYS - 1).toLong()), today)

                ProgressUiState(
                    range = selected,
                    settings = extras.settings,
                    metrics = metrics,
                    trend = trend,
                    dailyKcal = series,
                    target = target,
                    tdee = extras.tdee,
                    adherence = adherence,
                    intakeStats = IntakeDays.stats(series, target?.kcal),
                    proteinHitRate = IntakeDays.proteinHitRate(byDay, seriesFirst, today, target?.proteinG),
                    photos = extras.photos,
                    isRecalculating = extras.busy,
                    performance = extras.performance,
                    health = extras.health,
                    photoCount = extras.photoCount,
                    photoNewestAt = extras.photoNewestAt,
                    photoLatest = extras.photoLatest,
                    weeklyChangeKg = extras.weeklyChangeKg,
                    trendNowKg = extras.trendNowKg,
                    rateWeighIns = extras.rateWeighIns,
                    tdeeReadiness = com.zeroindex.intake.domain.tdee.TdeeCalculator.readiness(
                        extras.weighInDays,
                        adherence.withIndex().filter { (it.value ?: 0.0) > 0 }.map { today.minusDays((adherence.size - 1 - it.index).toLong()).toEpochDay() }.toSet(),
                        today.toEpochDay(),
                    ),
                    loaded = true,
                )
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ProgressUiState(),
        )

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private data class Extras(
        val weeklyChangeKg: Double?,
        val trendNowKg: Double?,
        val rateWeighIns: Int,
        val weighInDays: Set<Long>,
        val tdee: TdeeEstimateEntity?,
        val settings: AppSettings,
        val photos: List<BodyMetricEntity>,
        val busy: Boolean,
        val performance: List<OverlayWeek>,
        val health: List<DailyHealth>,
        val photoCount: Int,
        val photoNewestAt: Long?,
        val photoLatest: com.zeroindex.intake.domain.photos.PhotoMeta?,
    )

    fun fileOf(meta: com.zeroindex.intake.domain.photos.PhotoMeta): java.io.File? = photoRepository.fileOf(meta)

    fun selectRange(next: ProgressRange) {
        range.value = next
    }

    fun recalculateTdee() = viewModelScope.launch {
        recalculating.value = true
        try {
            tdeeRepository.recalculate()
            autoTargets.refresh()
        } finally {
            recalculating.value = false
        }
    }
}
