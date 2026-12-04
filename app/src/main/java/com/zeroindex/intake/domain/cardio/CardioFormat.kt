package com.zeroindex.intake.domain.cardio

import com.zeroindex.intake.domain.units.LengthUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Distance is stored in metres and shown in km or miles, following the length unit in Settings (centimetres means km). */
enum class DistanceUnit(val label: String, val metresPer: Double) {
    KM("km", 1000.0),
    MILES("mi", 1609.344),
    ;

    fun fromMetres(metres: Double): Double = metres / metresPer
    fun toMetres(value: Double): Double = value * metresPer

    companion object {
        fun from(length: LengthUnit): DistanceUnit = if (length == LengthUnit.INCHES) MILES else KM
    }
}

/** Plain-text figures for cardio. Everything here is a pure function of stored values (metres, seconds). */
object CardioFormat {
    private const val METRES_PER_FOOT = 0.3048

    /** Seconds per [unit] of distance, or null when there is no distance or time. */
    fun secondsPerUnit(distanceM: Double?, durationSec: Long, unit: DistanceUnit): Double? {
        if (distanceM == null || distanceM <= 0.0 || durationSec <= 0) return null
        return durationSec / unit.fromMetres(distanceM)
    }

    /** Average speed in km/h or mph, or null. */
    fun speed(distanceM: Double?, durationSec: Long, unit: DistanceUnit): Double? {
        if (distanceM == null || distanceM <= 0.0 || durationSec <= 0) return null
        return unit.fromMetres(distanceM) / (durationSec / 3600.0)
    }

    /** "5.20 km" / "13.1 mi": two decimals under 10, one above; null when there is no distance. */
    fun distance(distanceM: Double?, unit: DistanceUnit): String? {
        if (distanceM == null || distanceM <= 0.0) return null
        val v = unit.fromMetres(distanceM)
        return String.format(Locale.US, if (v < 10) "%.2f" else "%.1f", v) + " " + unit.label
    }

    /** "m:ss" under an hour, "h:mm:ss" from an hour. */
    fun clock(totalSec: Long): String {
        val s = totalSec.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
    }

    /** "42 min", "1 h 05 min": for a list row. */
    fun duration(totalSec: Long): String {
        val minutes = (totalSec.coerceAtLeast(0) / 60.0).roundToInt()
        return if (minutes < 60) "$minutes min" else String.format(Locale.US, "%d h %02d min", minutes / 60, minutes % 60)
    }

    /** "5:30 /km" from seconds per unit. */
    fun pace(secPerUnit: Double, unitLabel: String): String {
        val total = secPerUnit.roundToInt()
        return String.format(Locale.US, "%d:%02d /%s", total / 60, total % 60, unitLabel)
    }

    /**
     * The one pace-or-speed line for a record, by what is natural for the type: min/km or min/mi for runs, walks and hikes,
     * km/h or mph for cycling, min per 100 m for swimming (100 yd in miles), min per 500 m for rowing. Null when the type has
     * no pace, or there is no distance.
     */
    fun paceOrSpeed(type: CardioType, distanceM: Double?, durationSec: Long, unit: DistanceUnit): String? {
        if (distanceM == null || distanceM <= 0.0 || durationSec <= 0) return null
        return when (type.paceStyle) {
            PaceStyle.PER_DISTANCE -> secondsPerUnit(distanceM, durationSec, unit)?.let { pace(it, unit.label) }
            PaceStyle.SPEED -> speed(distanceM, durationSec, unit)?.let { String.format(Locale.US, "%.1f %s", it, if (unit == DistanceUnit.KM) "km/h" else "mph") }
            PaceStyle.PER_100M -> {
                val per = if (unit == DistanceUnit.MILES) 100 * 0.9144 else 100.0
                pace(durationSec / distanceM * per, if (unit == DistanceUnit.MILES) "100 yd" else "100 m")
            }
            PaceStyle.PER_500M -> pace(durationSec / distanceM * 500.0, "500 m")
            PaceStyle.NONE -> null
        }
    }

    /** Elevation gain, stored in metres, shown in metres (km) or feet (miles). */
    fun elevation(metres: Double?, unit: DistanceUnit): String? {
        if (metres == null || metres <= 0.0) return null
        return if (unit == DistanceUnit.MILES) "${(metres / METRES_PER_FOOT).roundToInt()} ft" else "${metres.roundToInt()} m"
    }

    /** Parses a typed distance ("5", "5.2", "5,2") in [unit] to metres; null for blank or not a positive number. */
    fun parseDistance(text: String, unit: DistanceUnit): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }?.let { unit.toMetres(it) }

    /** Parses typed elevation gain in metres (km) or feet (miles) to metres. */
    fun parseElevation(text: String, unit: DistanceUnit): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
            ?.let { if (unit == DistanceUnit.MILES) it * METRES_PER_FOOT else it }

    /** The elevation figure to put in an edit field. */
    fun elevationInput(metres: Double?, unit: DistanceUnit): String =
        metres?.takeIf { it > 0 }?.let { (if (unit == DistanceUnit.MILES) it / METRES_PER_FOOT else it).roundToInt().toString() }.orEmpty()

    /** The distance figure to put in an edit field. */
    fun distanceInput(metres: Double?, unit: DistanceUnit): String =
        metres?.takeIf { it > 0 }?.let { String.format(Locale.US, "%.2f", unit.fromMetres(it)).trimEnd('0').trimEnd('.') }.orEmpty()
}
