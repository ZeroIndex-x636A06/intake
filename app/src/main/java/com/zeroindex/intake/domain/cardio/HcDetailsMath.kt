package com.zeroindex.intake.domain.cardio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A quantity Health Connect recorded over a span (distance in metres, energy in kcal, elevation in metres) and the app that wrote it. */
data class SpanValue(val startMs: Long, val endMs: Long, val value: Double, val origin: String?)

/** One heart-rate sample and the app that wrote it. */
data class HeartSample(val timeMs: Long, val bpm: Int, val origin: String?)

/**
 * Totals for one session window from raw Health Connect records, without counting the same effort twice.
 *
 * A phone and a watch often both write distance for one run. So the records are first narrowed to ONE origin: the session's own
 * (the app that recorded the exercise) when it wrote any, otherwise the origin with the most data in the window. A record that
 * straddles the window edge counts for the part inside it.
 */
object HcDetailsMath {

    private fun <T> narrow(items: List<T>, origin: (T) -> String?, weight: (T) -> Double, preferred: String?): List<T> {
        if (items.isEmpty()) return items
        if (preferred != null && items.any { origin(it) == preferred }) return items.filter { origin(it) == preferred }
        val best = items.groupBy(origin).maxByOrNull { (_, v) -> v.sumOf(weight) }?.key
        return items.filter { origin(it) == best }
    }

    private fun share(v: SpanValue, from: Long, to: Long): Double {
        val length = v.endMs - v.startMs
        if (length <= 0) return if (v.startMs in from until to) v.value else 0.0
        val inside = max(0L, min(v.endMs, to) - max(v.startMs, from))
        return v.value * inside / length
    }

    /** The summed quantity inside the window, or null when there are no records for it (so "no data" stays distinct from zero). */
    fun total(values: List<SpanValue>, fromMs: Long, toMs: Long, preferredOrigin: String?): Double? {
        val inside = values.filter { share(it, fromMs, toMs) > 0.0 }
        if (inside.isEmpty()) return null
        return narrow(inside, { it.origin }, { share(it, fromMs, toMs) }, preferredOrigin).sumOf { share(it, fromMs, toMs) }.takeIf { it > 0.0 }
    }

    /** Average and highest heart rate of the samples inside the window, or null when there are none. */
    fun heartRate(samples: List<HeartSample>, fromMs: Long, toMs: Long, preferredOrigin: String?): Pair<Int, Int>? {
        val inside = samples.filter { it.timeMs in fromMs..toMs && it.bpm > 0 }
        if (inside.isEmpty()) return null
        val chosen = narrow(inside, { it.origin }, { 1.0 }, preferredOrigin)
        return chosen.map { it.bpm }.average().roundToInt() to chosen.maxOf { it.bpm }
    }
}
