package com.zeroindex.intake.data.repository

import com.zeroindex.intake.data.db.dao.FoodDao
import com.zeroindex.intake.data.db.dao.FoodLogDao
import com.zeroindex.intake.data.db.dao.HydrationDao
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.db.entity.FoodLogEntity
import com.zeroindex.intake.data.db.entity.newId
import com.zeroindex.intake.data.db.projection.DailyIntake
import com.zeroindex.intake.domain.progress.DayTotals
import com.zeroindex.intake.domain.progress.IntakeDays
import com.zeroindex.intake.domain.progress.IntakeRow
import com.zeroindex.intake.data.db.projection.SlotTotals
import com.zeroindex.intake.domain.model.AiConfidence
import com.zeroindex.intake.domain.log.SlotMoveRules
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.CoreMacro
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.nutrition.Unlisted
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.time.localDateOf
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class FoodLogRepository @Inject constructor(
    private val foodLogDao: FoodLogDao,
    private val foodDao: FoodDao,
    private val hydrationDao: HydrationDao,
    private val clock: Clock,
) {
    fun observeDay(date: LocalDate): Flow<List<FoodLogEntity>> {
        val range = clock.rangeFor(date)
        return foodLogDao.observeInRange(range.startInclusive, range.endExclusive)
    }

    /**
     * The ids of the day's food-log rows that are drinks, whatever meal they were logged for. A drink's calories live in an
     * ordinary food-log row linked from its water row, so this is how the diary tells a drink from a food (no schema change).
     */
    fun observeDrinkLogIds(date: LocalDate): Flow<Set<String>> {
        val range = clock.rangeFor(date)
        return hydrationDao.observeFoodLogIdsInRange(range.startInclusive, range.endExclusive).map { it.toSet() }
    }

    fun observeDayTotals(date: LocalDate): Flow<Macros> {
        val range = clock.rangeFor(date)
        return foodLogDao.observeTotalsInRange(range.startInclusive, range.endExclusive).map {
            Macros(
                kcal = it.kcalOrZero,
                protein = it.proteinOrZero,
                carbs = it.carbsOrZero,
                fat = it.fatOrZero,
            )
        }
    }

    fun observeSlotTotals(date: LocalDate): Flow<List<SlotTotals>> {
        val range = clock.rangeFor(date)
        return foodLogDao.observeSlotTotalsInRange(range.startInclusive, range.endExclusive)
    }

    /** Local-day totals for [from]..[to] inclusive, bucketed by local date (see [IntakeDays]). */
    fun observeDailyIntake(from: LocalDate, to: LocalDate): Flow<List<DailyIntake>> =
        foodLogDao.observeIntakeRows(
            clock.rangeFor(from).startInclusive,
            clock.rangeFor(to).endExclusive,
        ).map { toDailyIntake(it) }

    /** The same day totals as [observeDailyIntake], once. */
    suspend fun dailyIntake(from: LocalDate, to: LocalDate): List<DailyIntake> =
        toDailyIntake(
            foodLogDao.intakeRows(
                clock.rangeFor(from).startInclusive,
                clock.rangeFor(to).endExclusive,
            ),
        )

    /** Per-day calories and protein, for Progress. One definition of "a day" for every figure there. */
    fun observeDayTotalsByDate(from: LocalDate, to: LocalDate): Flow<Map<LocalDate, DayTotals>> =
        foodLogDao.observeIntakeRows(
            clock.rangeFor(from).startInclusive,
            clock.rangeFor(to).endExclusive,
        ).map { IntakeDays.byDay(it, clock.zone()) }

    private fun toDailyIntake(rows: List<IntakeRow>): List<DailyIntake> {
        val zone = clock.zone()
        return IntakeDays.byDay(rows, zone).toSortedMap().map { (date, t) ->
            DailyIntake(dayStartMillis = clock.rangeFor(date).startInclusive, kcal = t.kcal)
        }
    }

    /**
     * Protein totals per local day, bucketed in Kotlin rather than SQL: the
     * windows this serves are weeks, not years, and doing it here keeps DST
     * handling in DayRange instead of in an integer division.
     */
    suspend fun proteinByDay(from: LocalDate, to: LocalDate): Map<LocalDate, Double> {
        val logs = foodLogDao.inRange(
            clock.rangeFor(from).startInclusive,
            clock.rangeFor(to).endExclusive,
        )
        return logs
            .groupBy { localDateOf(it.loggedAt, clock.zone()) }
            .mapValues { (_, dayLogs) -> dayLogs.sumOf { it.protein } }
    }

    /** Different meal slots with something logged per local day, for the daily insight's complete-day rule. */
    suspend fun mealSlotsByDay(from: LocalDate, to: LocalDate): Map<LocalDate, Int> =
        foodLogDao.inRange(
            clock.rangeFor(from).startInclusive,
            clock.rangeFor(to).endExclusive,
        ).groupBy { localDateOf(it.loggedAt, clock.zone()) }
            .mapValues { (_, dayLogs) -> dayLogs.map { it.mealSlot }.distinct().size }

    suspend fun findById(id: String): FoodLogEntity? = foodLogDao.findById(id)

    /** Logs [grams] of [food], copying its macros so later edits leave history alone. */
    suspend fun logFood(
        food: FoodEntity,
        grams: Double,
        slot: MealSlot,
        at: Long = clock.nowMillis(),
    ): FoodLogEntity {
        val macros = Macros.fromPer100g(
            grams = grams,
            kcal = food.kcalPer100g,
            protein = food.proteinPer100g,
            carbs = food.carbsPer100g,
            fat = food.fatPer100g,
            fiber = food.fiberPer100g,
            sugar = food.sugarPer100g,
            sodium = food.sodiumPer100g,
            saturatedFat = food.saturatedFatPer100g,
        )
        val log = newLog(
            foodId = food.id,
            name = food.name,
            servingLabel = food.servingLabel,
            grams = grams,
            slot = slot,
            macros = macros,
            at = at,
            unlisted = food.unlistedNutrients,
            servingGrams = food.servingSizeGrams.takeIf { it > 0 },
        )
        foodLogDao.upsert(log)
        foodDao.incrementTimesLogged(food.id, clock.nowMillis())
        return log
    }

    /** SPEC §5.4: quick add writes raw macros with no food record behind it. */
    suspend fun quickAdd(
        name: String,
        macros: Macros,
        slot: MealSlot,
        at: Long = clock.nowMillis(),
        /** A published serving (a menu item): its count and weight are kept, so the Meal screen can step it. */
        servings: Double? = null,
        servingGrams: Double? = null,
    ): FoodLogEntity {
        val log = newLog(
            foodId = null,
            name = name.ifBlank { "Quick add" },
            servingLabel = null,
            grams = null,
            slot = slot,
            macros = macros,
            at = at,
            servings = servings,
            servingGrams = servingGrams,
        )
        foodLogDao.upsert(log)
        return log
    }

    /** Used by recipes, meal templates and eat-out estimates, which log as one row. */
    suspend fun logPrepared(
        name: String,
        macros: Macros,
        slot: MealSlot,
        servingLabel: String? = null,
        grams: Double? = null,
        photoUri: String? = null,
        aiConfidence: AiConfidence? = null,
        at: Long = clock.nowMillis(),
        /**
         * Protein, carbs or fat nobody gave a number for. The row stores 0 (its columns are not nullable) and lists
         * them as unlisted, so the screens say "not listed" rather than "0 g".
         */
        unknownMacros: Set<CoreMacro> = emptySet(),
        /** How many servings this is, when it is a count of servings (a recipe). Null for an estimate or a typed-in amount. */
        servings: Double? = null,
    ): FoodLogEntity {
        val log = newLog(
            foodId = null,
            name = name,
            servingLabel = servingLabel,
            grams = grams,
            slot = slot,
            macros = macros,
            at = at,
            photoUri = photoUri,
            aiConfidence = aiConfidence,
            unlisted = if (unknownMacros.isEmpty()) null else Unlisted.encode(Unlisted.forTypedMacros(macros), unknownMacros),
            servings = servings,
        )
        foodLogDao.upsert(log)
        return log
    }

    /**
     * Keeps the person's override on the entry: the note ("Logged despite: dairy") is added to its name and serving
     * label. The allergen warning itself is never cleared; this only records that the person chose it anyway.
     */
    suspend fun markOverridden(log: FoodLogEntity, note: String): FoodLogEntity {
        val (name, label) = com.zeroindex.intake.domain.allergen.AllergenOverride.annotate(log.foodNameAtLog, log.servingLabelAtLog, note)
        val marked = log.copy(foodNameAtLog = name, servingLabelAtLog = label, updatedAt = clock.nowMillis())
        foodLogDao.upsert(marked)
        return marked
    }

    /** Rescales an entry to a new gram amount, proportionally to what was logged. */
    suspend fun updateQuantity(log: FoodLogEntity, newGrams: Double) {
        // The screens already stop these; this keeps a slipped value (0, 99999999 g) out of the log whatever calls in.
        if (!com.zeroindex.intake.domain.nutrition.QuantityLimits.gramsValid(newGrams)) return
        val oldGrams = log.quantityGrams
        val factor = if (oldGrams != null && oldGrams > 0) newGrams / oldGrams else 1.0
        foodLogDao.upsert(
            log.copy(
                quantityGrams = newGrams,
                kcal = log.kcal * factor,
                protein = log.protein * factor,
                carbs = log.carbs * factor,
                fat = log.fat * factor,
                fiber = log.fiber * factor,
                sugar = log.sugar * factor,
                sodium = log.sodium * factor,
                saturatedFat = log.saturatedFat * factor,
                wasEdited = true,
                updatedAt = clock.nowMillis(),
            ),
        )
    }

    /**
     * A drink's new volume: like [updateQuantity] (a millilitre counts as a gram), and the water row beside it is rescaled
     * too, so the day's water and the diary agree.
     */
    suspend fun updateDrinkVolume(log: FoodLogEntity, newMl: Double) {
        updateQuantity(log, newMl)
        val water = hydrationDao.liveLogForFoodLog(log.id) ?: return
        val f = if (water.volumeMl > 0) newMl / water.volumeMl else 1.0
        hydrationDao.upsertLog(water.copy(volumeMl = newMl, caffeineMg = water.caffeineMg * f, alcoholMl = water.alcoholMl * f, updatedAt = clock.nowMillis()))
    }

    /**
     * The Meal screen's − and + for an entry that has no gram amount: it becomes [newServings] servings, with its energy and
     * macros scaled by the change. Same write path as [updateQuantity] (one upsert, `updatedAt` bumped, so it syncs); an entry
     * that never recorded its servings is left alone.
     */
    suspend fun updateServings(log: FoodLogEntity, newServings: Double) {
        val old = log.servings ?: return
        if (old <= 0.0 || newServings <= 0.0) return
        val factor = newServings / old
        foodLogDao.upsert(
            log.copy(
                servings = newServings,
                kcal = log.kcal * factor,
                protein = log.protein * factor,
                carbs = log.carbs * factor,
                fat = log.fat * factor,
                fiber = log.fiber * factor,
                sugar = log.sugar * factor,
                sodium = log.sodium * factor,
                saturatedFat = log.saturatedFat * factor,
                wasEdited = true,
                updatedAt = clock.nowMillis(),
            ),
        )
    }

    suspend fun update(log: FoodLogEntity) {
        foodLogDao.upsert(log.copy(updatedAt = clock.nowMillis(), wasEdited = true))
    }

    /** SPEC §5: swipe to copy an entry into another slot. */
    suspend fun copyToSlot(log: FoodLogEntity, slot: MealSlot): FoodLogEntity {
        if (!SlotMoveRules.allowed(log.mealSlot, slot)) return log
        val now = clock.nowMillis()
        val copy = log.copy(id = newId(), mealSlot = slot, createdAt = now, updatedAt = now)
        foodLogDao.upsert(copy)
        return copy
    }

    suspend fun moveToSlot(log: FoodLogEntity, slot: MealSlot) {
        if (!SlotMoveRules.allowed(log.mealSlot, slot)) return
        foodLogDao.upsert(log.copy(mealSlot = slot, updatedAt = clock.nowMillis()))
    }

    /**
     * Soft delete. A drink's food row has a hydration row beside it (the one drink flow), so removing it here removes
     * that too: the water total and the meals never disagree.
     */
    suspend fun softDelete(id: String) {
        val now = clock.nowMillis()
        foodLogDao.softDelete(id, now)
        hydrationDao.softDeleteByFoodLog(id, now)
    }

    /** True when the food log holds any row, deleted or not: an install with history is not a first run (QA Q1-18). */
    suspend fun hasAnyLog(): Boolean = foodLogDao.hasAnyRow()

    /** Undo of [softDelete]: brings the rows back as they were, drink hydration rows included. Nothing is hard-deleted. */
    suspend fun restore(logs: List<FoodLogEntity>) {
        val now = clock.nowMillis()
        logs.forEach {
            foodLogDao.upsert(it.copy(deletedAt = null, updatedAt = now))
            hydrationDao.restoreByFoodLog(it.id, now)
        }
    }

    private fun newLog(
        foodId: String?,
        name: String,
        servingLabel: String?,
        grams: Double?,
        slot: MealSlot,
        macros: Macros,
        at: Long,
        photoUri: String? = null,
        aiConfidence: AiConfidence? = null,
        unlisted: String? = null,
        servings: Double? = null,
        servingGrams: Double? = null,
    ) = FoodLogEntity(
        id = newId(),
        foodId = foodId,
        loggedAt = at,
        mealSlot = slot,
        quantityGrams = grams,
        foodNameAtLog = name,
        servingLabelAtLog = servingLabel,
        kcal = macros.kcal,
        protein = macros.protein,
        carbs = macros.carbs,
        fat = macros.fat,
        fiber = macros.fiber,
        sugar = macros.sugar,
        sodium = macros.sodium,
        saturatedFat = macros.saturatedFat,
        sourcePhotoUri = photoUri,
        aiConfidence = aiConfidence,
        // A food's own list, or for typed-in rows (quick add, recipes, estimates) whatever was left at zero.
        unlistedNutrients = unlisted ?: Unlisted.encode(Unlisted.forTypedMacros(macros)),
        servings = servings,
        servingGrams = servingGrams,
        // loggedAt may be backdated; createdAt and updatedAt are when the row was written, or sync never pushes it.
        createdAt = clock.nowMillis(),
        updatedAt = clock.nowMillis(),
    )
}
