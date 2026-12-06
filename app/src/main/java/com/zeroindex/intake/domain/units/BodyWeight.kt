package com.zeroindex.intake.domain.units

import com.zeroindex.intake.domain.text.NumberInput

/**
 * What counts as a plausible human body weight, in one place. Every weigh-in entry and every calculation that derives
 * a target from weight uses this, so a typo ("5" for "150") cannot be saved or collapse the targets.
 */
object BodyWeight {
    const val MIN_KG = 20.0
    const val MAX_KG = 700.0

    fun isPlausibleKg(kg: Double?): Boolean = kg != null && kg.isFinite() && kg in MIN_KG..MAX_KG

    /** [kg] when plausible, else null: target maths treat an implausible stored weight as "no weight". */
    fun plausibleOrNull(kg: Double?): Double? = kg?.takeIf { isPlausibleKg(it) }

    /** [kg] pulled into the plausible range, for code that needs a number whatever was stored. */
    fun clamp(kg: Double): Double = if (kg.isFinite()) kg.coerceIn(MIN_KG, MAX_KG) else MIN_KG

    /** Kilograms for [text] typed in [unit] (comma or point), or null when blank, invalid or out of range. */
    fun parseKg(text: String, unit: WeightUnit): Double? =
        NumberInput.parse(text)?.let(unit::toKg)?.takeIf { isPlausibleKg(it) }

    /** "Enter a weight between 44 and 1,543 lb", the range in the person's unit. */
    fun rangeMessage(unit: WeightUnit): String {
        val lo = Math.ceil(unit.fromKg(MIN_KG)).toLong()
        val hi = Math.floor(unit.fromKg(MAX_KG)).toLong()
        return "Enter a weight between ${"%,d".format(java.util.Locale.US, lo)} and ${"%,d".format(java.util.Locale.US, hi)} ${unit.label}"
    }

    /** Why [text] cannot be saved as a weight, or null when it is fine (or still empty). */
    fun errorFor(text: String, unit: WeightUnit): String? =
        if (text.isBlank() || parseKg(text, unit) != null) null else rangeMessage(unit)
}
