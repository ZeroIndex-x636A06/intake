package com.zeroindex.intake.domain.training

/**
 * Which of several sets is "the best one": the heaviest, and at the same weight the one with more reps (95 x 8 beats 95 x 5).
 * Weights within 0.01 kg count as the same weight, so a lb/kg round trip does not break a tie by accident.
 */
object BestSet {
    private const val SAME_WEIGHT_KG = 0.01

    /** The best of [items] by weight, then reps, or null for none. The first such set wins an exact tie. */
    fun <T> heaviest(items: List<T>, weightKg: (T) -> Double, reps: (T) -> Int): T? {
        var best: T? = null
        for (item in items) {
            val b = best
            if (b == null) { best = item; continue }
            val dw = weightKg(item) - weightKg(b)
            if (dw > SAME_WEIGHT_KG || (dw >= -SAME_WEIGHT_KG && reps(item) > reps(b))) best = item
        }
        return best
    }
}
