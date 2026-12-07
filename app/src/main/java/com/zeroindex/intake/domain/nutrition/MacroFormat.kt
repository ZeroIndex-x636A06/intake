package com.zeroindex.intake.domain.nutrition

import kotlin.math.roundToInt

/**
 * How a macro amount is written outside the Nutrition Facts label: whole grams, rounded half up, the same as the meal rows
 * on Today and the entry sheet. (The label uses FDA rounding, see [LabelFormat], and stays the only place that does.)
 */
object MacroFormat {
    /** Shown in place of a number while the amount typed is not valid, so an old figure is never left on screen. */
    const val PLACEHOLDER = "–"

    /** "27 g". [grams] must be finite. */
    fun grams(grams: Double): String = "${grams.roundToInt()} g"

    /** [grams] when [valid], otherwise [PLACEHOLDER]. */
    fun gramsOrPlaceholder(grams: Double, valid: Boolean): String = if (valid) grams(grams) else PLACEHOLDER
}
