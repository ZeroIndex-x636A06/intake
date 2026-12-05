package com.zeroindex.intake.domain.units

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The one way a kcal figure is written on screen: grouped thousands in the device locale ("2,393"), never "2393"
 * (QA Q1-19). Every kcal display goes through here so the rings, cards and labels agree.
 */
object KcalFormat {
    /**
     * One NumberFormat per thread and locale, not one per call (it was built 33 places on every recomposition, on the main
     * thread at cold start). NumberFormat is not thread-safe, so each thread has its own; the locale is checked on every call
     * so a language change is picked up.
     */
    private class Cached(val locale: Locale, val format: NumberFormat)

    private val perThread = ThreadLocal<Cached?>()

    fun format(kcal: Int): String {
        val locale = Locale.getDefault()
        val cached = perThread.get()?.takeIf { it.locale == locale }
            ?: Cached(locale, NumberFormat.getIntegerInstance(locale)).also { perThread.set(it) }
        return cached.format.format(kcal)
    }

    fun format(kcal: Double): String = format(kcal.roundToInt())
}
