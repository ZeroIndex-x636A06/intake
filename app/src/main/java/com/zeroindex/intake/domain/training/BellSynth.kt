package com.zeroindex.intake.domain.training

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A small deterministic bell synthesiser: a few inharmonic partials, each with an exponential decay and a fast raised-cosine
 * attack (no click). Pure Kotlin, no audio files. The platform only has to play the PCM it returns.
 */
object BellSynth {
    /** Partial ratios to the fundamental and their relative amplitudes. */
    private val RATIOS = doubleArrayOf(1.0, 2.0, 2.76)
    private val AMPLITUDES = doubleArrayOf(1.0, 0.18, 0.07)

    const val ATTACK_MS = 12
    const val FUNDAMENTAL_HZ = 990.0
    /** A perfect fourth above [FUNDAMENTAL_HZ]. */
    const val SECOND_STRIKE_HZ = 1320.0
    const val STRIKE_GAP_MS = 350
    const val DECAY_MS = 1200
    /** About 9 dB below the old 0.9, so it is kind in earbuds. */
    const val PEAK = 0.32

    /** One mono 16-bit bell strike of [durationMs] (default decays below 1% of its start at the end), peak at [peak] of full scale. */
    fun bell(
        sampleRate: Int,
        fundamentalHz: Double = FUNDAMENTAL_HZ,
        durationMs: Int = DECAY_MS,
        peak: Double = PEAK,
    ): ShortArray {
        val n = (sampleRate.toLong() * durationMs / 1000).toInt()
        val mix = strike(sampleRate, fundamentalHz, n, durationMs)
        return normalise(mix, peak)
    }

    /** "Ding-ding": two strikes [STRIKE_GAP_MS] apart, the second a fourth higher, mixed and normalised together. */
    fun ding(sampleRate: Int): ShortArray {
        val gap = (sampleRate.toLong() * STRIKE_GAP_MS / 1000).toInt()
        val n = (sampleRate.toLong() * DECAY_MS / 1000).toInt()
        val first = strike(sampleRate, FUNDAMENTAL_HZ, n, DECAY_MS)
        val second = strike(sampleRate, SECOND_STRIKE_HZ, n, DECAY_MS)
        val mix = DoubleArray(gap + n)
        for (i in 0 until n) {
            mix[i] += first[i]
            mix[gap + i] += second[i]
        }
        return normalise(mix, PEAK)
    }

    /** Length in milliseconds of [ding]. */
    const val DING_MILLIS = STRIKE_GAP_MS + DECAY_MS

    private fun strike(sampleRate: Int, f0: Double, n: Int, durationMs: Int): DoubleArray {
        val out = DoubleArray(n)
        val attack = sampleRate * ATTACK_MS / 1000.0
        // The fundamental reaches 1% at the end of durationMs; higher partials die faster, as a struck bell does.
        val tau0 = (durationMs / 1000.0) / ln(100.0)
        for (p in RATIOS.indices) {
            val f = f0 * RATIOS[p]
            if (f >= sampleRate / 2.0) continue
            val tau = tau0 / (1.0 + 0.35 * (RATIOS[p] - 1.0))
            val w = 2.0 * PI * f / sampleRate
            for (i in 0 until n) {
                val t = i.toDouble() / sampleRate
                val env = exp(-t / tau) * if (i < attack) 0.5 * (1.0 - kotlin.math.cos(PI * i / attack)) else 1.0
                out[i] += AMPLITUDES[p] * env * sin(w * i)
            }
        }
        return out
    }

    private fun normalise(mix: DoubleArray, peak: Double): ShortArray {
        var max = 0.0
        for (v in mix) max = maxOf(max, abs(v))
        val scale = if (max > 0.0) peak * Short.MAX_VALUE / max else 0.0
        return ShortArray(mix.size) { (mix[it] * scale).roundToInt().coerceIn(-32767, 32767).toShort() }
    }
}
