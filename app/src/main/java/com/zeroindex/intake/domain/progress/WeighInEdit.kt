package com.zeroindex.intake.domain.progress

import com.zeroindex.intake.domain.units.BodyWeight
import com.zeroindex.intake.domain.units.WeightUnit

/** Turns what was typed when correcting a weigh-in into the kilograms to store. */
object WeighInEdit {
    /** Kilograms for [text] typed in [unit] (a comma counts as a point), or null when it is not a plausible body weight. */
    fun parseKg(text: String, unit: WeightUnit): Double? = BodyWeight.parseKg(text, unit)
}
