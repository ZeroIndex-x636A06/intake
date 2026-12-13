package com.zeroindex.intake.domain.hydration

/**
 * The size of the water a one-tap "+" logs: the first water preset the person has (the starter "Glass"), the same size
 * the quick-log sheet offers first, and 8 US fluid ounces when there is none.
 */
object WaterQuickAdd {
    /** 8 US fluid ounces in millilitres. */
    const val FALLBACK_ML = 236.5882365

    /** [waterPresetMl] are the water presets' volumes in display order; non-positive ones are skipped. */
    fun defaultMl(waterPresetMl: List<Double>): Double = waterPresetMl.firstOrNull { it > 0.0 } ?: FALLBACK_ML
}
