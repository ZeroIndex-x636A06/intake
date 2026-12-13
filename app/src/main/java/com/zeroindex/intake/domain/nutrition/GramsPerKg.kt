package com.zeroindex.intake.domain.nutrition

import kotlin.math.floor

/**
 * Grams per kilogram of body weight as the plan quotes it. One rule for every screen and the Settings field: work it out
 * from the target and the weight, round half up to two decimals, show at least one (170 g at 87.0 kg is 1.954, so "1.95"),
 * and fall back to the setting only when there is no weight. Two decimals because the Settings field accepts two, so the
 * field and the lines that quote the plan can never disagree by rounding.
 */
object GramsPerKg {
    /** Half up to one decimal, kept for callers that need the number: 1.95 gives 2.0. */
    fun round1(value: Double): Double = floor(value * 10.0 + 0.5 + 1e-9) / 10.0

    /** Half up to two decimals: 1.954 gives 1.95, 1.955 gives 1.96. */
    fun round2(value: Double): Double = floor(value * 100.0 + 0.5 + 1e-9) / 100.0

    /** A figure for display and for the Settings field: "2.0", "1.9", "1.95", never "1.90". */
    fun format(perKg: Double): String {
        val s = "%.2f".format(java.util.Locale.US, round2(perKg))
        return if (s.endsWith("0")) s.dropLast(1) else s
    }

    fun text(grams: Double, weightKg: Double?, fallbackPerKg: Double): String {
        val perKg = if (weightKg != null && weightKg > 0.0) grams / weightKg else fallbackPerKg
        return format(perKg)
    }

    /** The same figure when the target may not be known yet: the setting is shown, formatted the same way. */
    fun textOrSetting(grams: Double?, weightKg: Double?, fallbackPerKg: Double): String =
        if (grams == null) format(fallbackPerKg) else text(grams, weightKg, fallbackPerKg)
}
