package com.zeroindex.intake.data.repository

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.data.db.dao.FoodDao
import com.zeroindex.intake.data.db.dao.FoodLogDao
import com.zeroindex.intake.data.db.dao.HydrationDao
import com.zeroindex.intake.data.db.entity.FoodLogEntity
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.time.Clock
import java.lang.reflect.Proxy
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * A log onto a past day keeps its loggedAt on that day, but createdAt and updatedAt are the real time: sync pushes rows
 * by updatedAt, so a row stamped in the past would never go out.
 */
class BackdatedLogStampTest {
    private val now = 1_800_000_000_000L
    private val pastNoon = now - 5 * 86_400_000L

    private val clock = object : Clock {
        override fun nowMillis() = now
        override fun zone(): ZoneId = ZoneId.of("UTC")
    }

    private val saved = mutableListOf<FoodLogEntity>()

    private val logDao = Proxy.newProxyInstance(FoodLogDao::class.java.classLoader, arrayOf(FoodLogDao::class.java)) { _, m, args ->
        if (m.name == "upsert") saved += args!![0] as FoodLogEntity
        null
    } as FoodLogDao
    private val noop = { c: Class<*> -> Proxy.newProxyInstance(c.classLoader, arrayOf(c)) { _, _, _ -> null } }
    private val repo = FoodLogRepository(logDao, noop(FoodDao::class.java) as FoodDao, noop(HydrationDao::class.java) as HydrationDao, clock)

    @Test
    fun `a quick add on a past day keeps loggedAt and stamps createdAt and updatedAt now`() {
        val row = runBlocking { repo.quickAdd("Snack", Macros(kcal = 100.0), MealSlot.SNACK, at = pastNoon) }
        assertThat(row.loggedAt).isEqualTo(pastNoon)
        assertThat(row.createdAt).isEqualTo(now)
        assertThat(row.updatedAt).isEqualTo(now)
    }

    @Test
    fun `prepared rows (recipes, templates, estimates) on a past day are stamped now`() {
        val row = runBlocking { repo.logPrepared("Chili", Macros(kcal = 500.0), MealSlot.DINNER, at = pastNoon) }
        assertThat(row.loggedAt).isEqualTo(pastNoon)
        assertThat(row.createdAt).isEqualTo(now)
        assertThat(row.updatedAt).isEqualTo(now)
        assertThat(saved.single().updatedAt).isEqualTo(now)
    }

    @Test
    fun `a copy of an old entry is stamped now`() {
        val old = runBlocking { repo.quickAdd("Old", Macros(kcal = 1.0), MealSlot.LUNCH, at = pastNoon) }
            .copy(createdAt = pastNoon, updatedAt = pastNoon)
        val copy = runBlocking { repo.copyToSlot(old, MealSlot.DINNER) }
        assertThat(copy.loggedAt).isEqualTo(pastNoon)
        assertThat(copy.createdAt).isEqualTo(now)
        assertThat(copy.updatedAt).isEqualTo(now)
    }

    @Test
    fun `moving an old entry bumps updatedAt so the move syncs, and never into Drinks`() {
        val old = runBlocking { repo.quickAdd("Salad", Macros(kcal = 480.0), MealSlot.LUNCH, at = pastNoon) }
            .copy(updatedAt = pastNoon)
        saved.clear()
        runBlocking { repo.moveToSlot(old, MealSlot.DRINKS) }
        assertThat(saved).isEmpty()
        runBlocking { repo.moveToSlot(old, MealSlot.DINNER) }
        assertThat(saved.single().mealSlot).isEqualTo(MealSlot.DINNER)
        assertThat(saved.single().updatedAt).isEqualTo(now)
    }
}
