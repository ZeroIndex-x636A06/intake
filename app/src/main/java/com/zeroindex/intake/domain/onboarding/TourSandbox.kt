package com.zeroindex.intake.domain.onboarding

/** The four things the tour lets a person try. Nothing outside this file's demo state is ever written by them. */
interface TourLogActions {
    fun addDemoFood(name: String, kcal: Int, proteinG: Int)
    fun logWater(ml: Int)
    fun logSet(exercise: String, kg: Double, reps: Int)
    fun logWeighIn(kg: Double)
}

data class DemoFood(val name: String, val kcal: Int, val proteinG: Int)

data class DemoSet(val exercise: String, val kg: Double, val reps: Int)

/** A made-up day: what the tour's "try it" panel shows and changes. */
data class DemoDay(
    val foods: List<DemoFood>,
    val waterMl: Int,
    val sets: List<DemoSet>,
    val weighInsKg: List<Double>,
    val targetKcal: Int = 2300,
    val targetProteinG: Int = 150,
    val targetWaterMl: Int = 2500,
) {
    val eatenKcal: Int get() = foods.sumOf { it.kcal }
    val eatenProteinG: Int get() = foods.sumOf { it.proteinG }
    val latestWeightKg: Double? get() = weighInsKg.lastOrNull()

    companion object {
        /** The starting point of every tour: plausible, and the same each time. */
        fun seed() = DemoDay(
            foods = listOf(
                DemoFood("Oatmeal with berries", 380, 14),
                DemoFood("Chicken salad", 520, 42),
            ),
            waterMl = 500,
            sets = emptyList(),
            weighInsKg = listOf(75.6),
        )
    }
}

/** The things a person can tap to log in the demo; the tour cycles through them. */
object DemoPresets {
    val foods = listOf(
        DemoFood("Banana", 105, 1),
        DemoFood("Greek yogurt", 150, 15),
        DemoFood("Chicken wrap", 420, 32),
    )
    const val WATER_ML = 250
    val set = DemoSet("Bench press", 60.0, 8)
    val weighIns = listOf(75.4, 75.2, 75.5)
}

/**
 * The tour's in-memory demo data. It holds only [DemoDay] and has no reference to a repository, a database, a settings
 * store or Android, so a log made while the tour runs cannot reach the person's data: there is nothing here that writes.
 * [discard] throws everything away; the tour calls it when it ends or is skipped, and a new tour starts from [DemoDay.seed].
 */
class TourSandbox : TourLogActions {
    var day: DemoDay = DemoDay.seed()
        private set

    /** Writes since the sandbox was last reset or discarded; the panel and the tests read it. */
    var writes: Int = 0
        private set

    override fun addDemoFood(name: String, kcal: Int, proteinG: Int) {
        day = day.copy(foods = day.foods + DemoFood(name.trim().ifEmpty { "Food" }, kcal.coerceAtLeast(0), proteinG.coerceAtLeast(0)))
        writes++
    }

    override fun logWater(ml: Int) {
        day = day.copy(waterMl = day.waterMl + ml.coerceAtLeast(0))
        writes++
    }

    override fun logSet(exercise: String, kg: Double, reps: Int) {
        day = day.copy(sets = day.sets + DemoSet(exercise, kg.coerceAtLeast(0.0), reps.coerceAtLeast(0)))
        writes++
    }

    override fun logWeighIn(kg: Double) {
        day = day.copy(weighInsKg = day.weighInsKg + kg)
        writes++
    }

    /** Back to the seed: the tour ended, was skipped, or is starting again. */
    fun discard() {
        day = DemoDay.seed()
        writes = 0
    }
}
