package com.zeroindex.intake.data.repository

import com.zeroindex.intake.data.db.dao.HealthSummaryDao
import com.zeroindex.intake.data.db.dao.NutritionTargetDao
import com.zeroindex.intake.data.db.entity.NutritionTargetEntity
import com.zeroindex.intake.data.db.entity.newId
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.data.db.entity.BodyMetricEntity
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.domain.goals.EnergyModel
import com.zeroindex.intake.domain.goals.WeekPattern
import com.zeroindex.intake.domain.goals.WorkoutTopUp
import com.zeroindex.intake.domain.nutrition.MacroTarget
import com.zeroindex.intake.domain.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Singleton
class TargetRepository @Inject constructor(
    private val dao: NutritionTargetDao,
    private val healthDao: HealthSummaryDao,
    private val settings: SettingsRepository,
    private val body: BodyRepository,
    private val clock: Clock,
) {
    /**
     * The target in force on [date], or null if none was ever set - plus that
     * day's net workout calories above the plan's training allowance when the
     * user has opted in (SPEC §12: off by default and clearly labelled;
     * amendment §2: BMR already taken out; [WorkoutTopUp] for the allowance).
     * The extra goes to carbohydrate: protein and fat targets are set from
     * bodyweight and do not move with a workout.
     */
    fun observeTargetFor(date: LocalDate): Flow<MacroTarget?> = combine(
        dao.observeEffectiveAt(clock.rangeFor(date).endExclusive - 1),
        observeActivityBonus(date),
        settings.settings.map { it.weekPattern }.distinctUntilChanged(),
    ) { base, bonus, pattern -> base?.toDomain()?.withWeekPattern(pattern, date)?.plusActivity(bonus) }

    suspend fun targetFor(date: LocalDate): MacroTarget? {
        val base = dao.effectiveAt(clock.rangeFor(date).endExclusive - 1)?.toDomain() ?: return null
        val pattern = settings.settings.first().weekPattern
        return base.withWeekPattern(pattern, date).plusActivity(activityBonusFor(date))
    }

    /** [targetFor] without the day's added activity calories: what the daily insight quotes, so it never disagrees with itself during the day. */
    suspend fun baseTargetFor(date: LocalDate): MacroTarget? {
        val base = dao.effectiveAt(clock.rangeFor(date).endExclusive - 1)?.toDomain() ?: return null
        return base.withWeekPattern(settings.settings.first().weekPattern, date)
    }

    /** Advanced carb cycling and refeeds: see [WeekPattern.targetFor] for when it applies. */
    private fun MacroTarget.withWeekPattern(pattern: WeekPattern?, date: LocalDate): MacroTarget =
        pattern?.targetFor(this, date.dayOfWeek.value) ?: this

    /** Net activity kcal added to [date]'s target, 0 when the option is off. */
    fun observeActivityBonus(date: LocalDate): Flow<Int> = observeWorkoutTopUp(date).map { it.addedKcal }

    /**
     * The day's recorded workout and how much of it goes onto the target. With the option off it is
     * [WorkoutTopUp.NONE]. Only the burn above the training allowance the plan already holds is added, so the
     * workout is not counted twice.
     */
    fun observeWorkoutTopUp(date: LocalDate): Flow<WorkoutTopUp> = combine(
        settings.settings,
        healthDao.observeForDay(clock.rangeFor(date).startInclusive),
        body.observeLatest(),
    ) { prefs, day, latest ->
        if (!prefs.addActiveCaloriesToTarget) WorkoutTopUp.NONE
        else WorkoutTopUp.of(day?.activeKcalNet, bmrFor(prefs, latest), prefs.profile.trainingDaysPerWeek)
    }.distinctUntilChanged()

    private suspend fun activityBonusFor(date: LocalDate): Int {
        val prefs = settings.settings.first()
        if (!prefs.addActiveCaloriesToTarget) return 0
        val net = healthDao.forDay(clock.rangeFor(date).startInclusive)?.activeKcalNet
        return WorkoutTopUp.of(net, bmrFor(prefs, body.latest()), prefs.profile.trainingDaysPerWeek).addedKcal
    }

    /** Calories at rest from the profile and the latest weigh-in, the same way the plan works it out; null when unknown. */
    private fun bmrFor(prefs: AppSettings, latest: BodyMetricEntity?): Double? {
        val p = prefs.profile
        val weight = latest?.weightKg ?: return null
        if (!p.hasBasics) return null
        val age = (clock.today().year - p.birthYear!!).coerceAtLeast(0)
        return EnergyModel.bmr(weight, p.heightCm!!, age, p.sex!!, p.bodyFatPercent ?: latest.bodyFatPercent).kcal
    }

    private fun MacroTarget.plusActivity(kcal: Int): MacroTarget =
        if (kcal <= 0) this else copy(kcal = this.kcal + kcal, carbsG = carbsG + kcal / 4)

    /** Every stored target as a dated point, for [com.zeroindex.intake.domain.goals.ManualTargets]. */
    suspend fun points(): List<com.zeroindex.intake.domain.goals.ManualTargets.Point> =
        dao.all().map { com.zeroindex.intake.domain.goals.ManualTargets.Point(it.effectiveFrom, it.toDomain(), it.isAutoCalculated) }

    /**
     * Switching automatic targets off: the person's latest hand-set target becomes the active one again (a new dated
     * target, so history is kept). Returns it, or null when there is none or it is already active.
     */
    suspend fun restoreManualTarget(): MacroTarget? {
        val restore = com.zeroindex.intake.domain.goals.ManualTargets.restoreOnAutoOff(points(), latestEntity()?.toDomain()) ?: return null
        setTarget(restore, isAutoCalculated = false)
        return restore
    }

    fun observeHistory(): Flow<List<NutritionTargetEntity>> = dao.observeHistory()

    suspend fun latestEntity(): NutritionTargetEntity? = dao.effectiveAt(clock.nowMillis())

    /**
     * Appends a new dated target. SPEC §4 keeps these as a series so past days
     * keep the target they were actually judged against.
     */
    suspend fun setTarget(
        target: MacroTarget,
        effectiveFrom: Long = clock.nowMillis(),
        isAutoCalculated: Boolean,
    ) {
        val now = clock.nowMillis()
        dao.upsert(
            NutritionTargetEntity(
                id = newId(),
                effectiveFrom = effectiveFrom,
                kcal = target.kcal,
                proteinG = target.proteinG,
                carbsG = target.carbsG,
                fatG = target.fatG,
                isAutoCalculated = isAutoCalculated,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    private fun NutritionTargetEntity.toDomain() =
        MacroTarget(kcal = kcal, proteinG = proteinG, carbsG = carbsG, fatG = fatG)
}
