package com.zeroindex.intake.domain.progress

import com.zeroindex.intake.domain.units.WeightUnit

/** Turns what was typed when correcting a weigh-in into the kilograms to store. */
object WeighInEdit {
    private const val MIN_KG = 20.0
    private const val MAX_KG = 700.0

    /** Kilograms for [text] typed in [unit] (a comma counts as a point), or null when it is not a plausible body weight. */
    fun parseKg(text: String, unit: WeightUnit): Double? {
        val typed = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
        val kg = unit.toKg(typed)
        return kg.takeIf { it.isFinite() && it in MIN_KG..MAX_KG }
    }
}
