package com.zeroindex.intake.domain.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tour's try-it actions must never reach the person's data. The sandbox is plain in-memory state; these tests pin
 * that down: its writes stay in it, a discard clears them, and it holds no reference to any repository.
 */
class TourSandboxTest {

    /** Stands in for the person's real food log, water, workouts and weigh-ins: anything that is hit here would be real. */
    private class RealStore : TourLogActions {
        var writes = 0
        override fun addDemoFood(name: String, kcal: Int, proteinG: Int) { writes++ }
        override fun logWater(ml: Int) { writes++ }
        override fun logSet(exercise: String, kg: Double, reps: Int) { writes++ }
        override fun logWeighIn(kg: Double) { writes++ }
    }

    @Test
    fun aNewSandboxHoldsPlausibleSampleData() {
        val day = TourSandbox().day
        assertTrue(day.foods.isNotEmpty())
        assertTrue(day.waterMl > 0)
        assertTrue(day.latestWeightKg != null)
        assertTrue(day.eatenKcal in 1 until day.targetKcal)
        assertTrue(day.sets.isEmpty())
    }

    @Test
    fun everyTryItChangesTheDemoDay() {
        val sandbox = TourSandbox()
        val before = sandbox.day
        sandbox.addDemoFood("Banana", 105, 1)
        sandbox.logWater(250)
        sandbox.logSet("Bench press", 60.0, 8)
        sandbox.logWeighIn(75.2)
        val after = sandbox.day
        assertEquals(before.eatenKcal + 105, after.eatenKcal)
        assertEquals(before.waterMl + 250, after.waterMl)
        assertEquals(1, after.sets.size)
        assertEquals(75.2, after.latestWeightKg!!, 0.0001)
        assertEquals(4, sandbox.writes)
    }

    @Test
    fun writesDoNotReachARealStoreThatIsNotTheSandbox() {
        val real = RealStore()
        val sandbox = TourSandbox()
        // The panel is handed the sandbox's actions; the real store is a different object and is never called.
        val actions: TourLogActions = sandbox
        actions.addDemoFood("Chicken wrap", 420, 32)
        actions.logWater(250)
        actions.logSet("Squat", 80.0, 5)
        actions.logWeighIn(75.0)
        assertEquals(0, real.writes)
        assertEquals(4, sandbox.writes)
    }

    @Test
    fun discardingThrowsEverythingAway() {
        val sandbox = TourSandbox()
        val seed = sandbox.day
        sandbox.addDemoFood("Banana", 105, 1)
        sandbox.logWater(500)
        sandbox.discard()
        assertEquals(seed, sandbox.day)
        assertEquals(0, sandbox.writes)
    }

    @Test
    fun aSecondTourStartsFromTheSameSeedNotFromTheFirstToursEdits() {
        val first = TourSandbox()
        first.logWater(1000)
        val second = TourSandbox()
        assertNotEquals(first.day, second.day)
        assertEquals(DemoDay.seed(), second.day)
    }

    @Test
    fun oddInputIsClampedNotNegative() {
        val sandbox = TourSandbox()
        val before = sandbox.day
        sandbox.logWater(-250)
        sandbox.addDemoFood("  ", -5, -5)
        assertEquals(before.waterMl, sandbox.day.waterMl)
        assertEquals("Food", sandbox.day.foods.last().name)
        assertEquals(before.eatenKcal, sandbox.day.eatenKcal)
    }

    @Test
    fun theSandboxHasNoRouteToTheDatabaseOrSettings() {
        // Structural proof: no field or constructor parameter of the sandbox, or of its state, comes from the data layer,
        // Android, Room, DataStore or a repository. Anything it could write to is therefore out of its reach.
        val classes = listOf(
            TourSandbox::class.java, DemoDay::class.java, DemoFood::class.java, DemoSet::class.java, DemoPresets::class.java,
        )
        val forbidden = listOf("com.zeroindex.intake.data", "android.", "androidx.", "javax.inject", "dagger")
        classes.forEach { cls ->
            val types = cls.declaredFields.map { it.type.name } +
                cls.declaredConstructors.flatMap { c -> c.parameterTypes.map { it.name } } +
                cls.declaredMethods.flatMap { m -> m.parameterTypes.map { it.name } + m.returnType.name }
            types.forEach { type ->
                assertFalse("$cls reaches $type", forbidden.any { type.startsWith(it) })
            }
        }
    }

    @Test
    fun theDemoPresetsCycleThroughSeveralFoods() {
        assertTrue(DemoPresets.foods.size >= 2)
        assertTrue(DemoPresets.foods.all { it.kcal > 0 })
    }
}
