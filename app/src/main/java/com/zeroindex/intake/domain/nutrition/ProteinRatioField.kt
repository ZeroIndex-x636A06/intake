package com.zeroindex.intake.domain.nutrition

/**
 * What the Settings > Food protein "g per kg" row shows. The stored ratio is only an input: automatic targets are worked
 * out from it, and typing calories by hand splits them with it. A hand-set protein target does not use it, so showing it
 * beside "1.95 g per kg" quoted from the target on Settings and You would be two numbers for one thing.
 *
 * - Targets by hand with a known target and weight: read-only, the effective ratio ([GramsPerKg.text]).
 * - Otherwise: the editable stored ratio; when automatic targets give a different effective ratio (lean-mass basis,
 *   floors), a note says what the target works out to.
 */
sealed interface ProteinRatioField {
    /** Not editable: the ratio the hand-set target works out to. */
    data class FromTarget(val perKgText: String) : ProteinRatioField

    /** Editable stored ratio, with an optional note quoting the effective ratio when it differs. */
    data class Editable(val note: String?) : ProteinRatioField

    companion object {
        fun decide(autoTargets: Boolean, proteinG: Int?, weightKg: Double?, storedPerKg: Double): ProteinRatioField {
            val known = proteinG != null && weightKg != null && weightKg > 0.0
            if (!known) return Editable(null)
            val effective = GramsPerKg.text(proteinG!!.toDouble(), weightKg, storedPerKg)
            if (!autoTargets) return FromTarget(effective)
            val stored = GramsPerKg.format(storedPerKg)
            return Editable(if (effective != stored) "Your target works out to $effective g per kg." else null)
        }
    }
}
