package com.zeroindex.intake.domain.nutrition

import kotlin.math.floor

/**
 * The share of calories from protein, carbs and fat, as whole percentages that add up to exactly 100.
 * Protein and carbs are 4 kcal per gram, fat 9. Pure.
 */
object MacroShares {

    data class Shares(val proteinPct: Int, val carbPct: Int, val fatPct: Int) {
        val total: Int get() = proteinPct + carbPct + fatPct
    }

    /**
     * The split for the given grams, or null when there are no calories to split (all zero, or nothing usable).
     * Negative and non-finite amounts count as zero. Whole percentages use largest remainders, so they sum to 100
     * and a macro with no calories stays at 0.
     */
    fun of(proteinGrams: Double, carbGrams: Double, fatGrams: Double): Shares? {
        val kcal = doubleArrayOf(
            proteinGrams.usable() * 4.0,
            carbGrams.usable() * 4.0,
            fatGrams.usable() * 9.0,
        )
        val total = kcal.sum()
        if (total <= 0.0) return null

        val exact = kcal.map { it / total * 100.0 }
        val pct = IntArray(3) { floor(exact[it]).toInt() }
        var missing = 100 - pct.sum()
        // Hand the missing points to the largest fractions first; ties go to the earlier macro.
        val order = (0..2).filter { exact[it] - floor(exact[it]) > 0.0 }
            .sortedWith(compareByDescending<Int> { exact[it] - floor(exact[it]) }.thenBy { it })
        for (i in order) {
            if (missing <= 0) break
            pct[i] += 1
            missing--
        }
        return Shares(pct[0], pct[1], pct[2])
    }

    private fun Double.usable(): Double = if (isFinite() && this > 0.0) this else 0.0
}

/**
 * Geometry for the hold-to-split calorie ring: the eaten arc cut into protein, carbs and fat by their share of calories.
 * Angles are in degrees, clockwise from 12 o'clock (0 = top). Pure.
 */
object MacroRingSplit {

    /** One coloured piece of the eaten arc. [midDegrees] is where its percentage label sits. */
    data class Segment(val macro: Macro, val pct: Int, val startDegrees: Float, val sweepDegrees: Float) {
        val midDegrees: Float get() = startDegrees + sweepDegrees / 2f
    }

    enum class Macro { PROTEIN, CARBS, FAT }

    /** Calories from each macro, in whole kcal (4, 4 and 9 kcal per gram). Negative and non-finite amounts count as zero. */
    data class Kcal(val protein: Int, val carbs: Int, val fat: Int)

    fun kcal(proteinGrams: Double, carbGrams: Double, fatGrams: Double): Kcal {
        fun Double.k(per: Double) = if (isFinite() && this > 0.0) Math.round(this * per).toInt() else 0
        return Kcal(proteinGrams.k(4.0), carbGrams.k(4.0), fatGrams.k(9.0))
    }

    /**
     * The tile figures (decision O30-2: a tile shows its grams times 4, 4 or 9, not the foods' label calories). The factor is
     * applied to the unrounded grams and only the result is rounded, so rounding a small amount of grams up (0.7 g of fat shown
     * as "1 g") cannot inflate the tile: two bananas no longer add up to 237 kcal against 210 eaten (Q18-5).
     */
    fun tileKcal(proteinGrams: Double, carbGrams: Double, fatGrams: Double): Kcal = kcal(proteinGrams, carbGrams, fatGrams)

    /**
     * The note under the tiles and the pie: why their kcal (grams times 4, 4 and 9) can differ from the eaten figure, which uses
     * the foods' own calories. Null when the two nearly agree: within 5% of what was eaten or 15 kcal, whichever is larger.
     */
    fun tileNote(eatenKcal: Int, tiles: Kcal): String? {
        val macroTotal = tiles.protein + tiles.carbs + tiles.fat
        val allowed = maxOf(NOTE_MIN_KCAL.toDouble(), eatenKcal.coerceAtLeast(0) * NOTE_FRACTION)
        if (kotlin.math.abs(macroTotal - eatenKcal) <= allowed) return null
        return "Macros add up to $macroTotal kcal; labels count calories slightly differently."
    }

    private const val NOTE_MIN_KCAL = 15
    private const val NOTE_FRACTION = 0.05

    /**
     * The segments of an eaten arc that covers [arcFraction] (0..1) of the ring, in order protein, carbs, fat, with
     * zero-share macros left out. Empty when there are no calories to split or the arc is empty.
     */
    fun segments(proteinGrams: Double, carbGrams: Double, fatGrams: Double, arcFraction: Float): List<Segment> {
        val shares = MacroShares.of(proteinGrams, carbGrams, fatGrams) ?: return emptyList()
        val arc = (if (arcFraction.isNaN()) 0f else arcFraction.coerceIn(0f, 1f)) * 360f
        if (arc <= 0f) return emptyList()
        var start = 0f
        val out = ArrayList<Segment>(3)
        listOf(Macro.PROTEIN to shares.proteinPct, Macro.CARBS to shares.carbPct, Macro.FAT to shares.fatPct).forEach { (m, pct) ->
            if (pct > 0) {
                val sweep = arc * pct / 100f
                out += Segment(m, pct, start, sweep)
                start += sweep
            }
        }
        return out
    }
}
