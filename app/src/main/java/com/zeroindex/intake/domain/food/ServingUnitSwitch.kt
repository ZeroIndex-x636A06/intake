package com.zeroindex.intake.domain.food

import com.zeroindex.intake.domain.units.MeasureConverter
import com.zeroindex.intake.domain.units.MeasureUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

/**
 * What the serving amount becomes when the person changes its unit in the create form, so it never reads "240 tbsp" after a
 * switch from ml. A weight to a weight, or a volume to a volume, is converted ([MeasureConverter], so 240 ml is 16.23 tbsp).
 * Across kinds (a weight to a volume, or to a count) the amount does not carry over, so it resets to 1 of the new unit.
 */
object ServingUnitSwitch {
    fun convert(amount: String, from: MeasureUnit, to: MeasureUnit): String {
        if (from == to) return amount
        val typed = amount.replace(',', '.').toDoubleOrNull()
        if (typed == null || typed <= 0.0 || from.kind != to.kind || from.kind == MeasureUnit.Kind.COUNT) return "1"
        val grams = MeasureConverter.toGrams(typed, from, MeasureConverter.WATER_DENSITY)?.grams ?: return "1"
        val converted = MeasureConverter.fromGrams(grams, to, MeasureConverter.WATER_DENSITY) ?: return "1"
        val rounded = round(converted * 100.0) / 100.0
        if (rounded <= 0.0) return "1"
        return if (abs(rounded - round(rounded)) < 0.0001) round(rounded).toLong().toString()
        else String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
    }
}
