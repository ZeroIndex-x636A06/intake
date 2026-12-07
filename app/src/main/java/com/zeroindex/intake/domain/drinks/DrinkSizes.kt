package com.zeroindex.intake.domain.drinks

import com.zeroindex.intake.domain.units.VolumeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** One quick size button on the Drinks page: a label ("12 fl oz can") and the volume it logs. */
data class DrinkSize(val label: String, val ml: Double)

/**
 * The quick size buttons. The volume unit in Settings picks the default set (US: a glass, a can and two bottles;
 * metric: 250, 330, 500, 750 ml). Sizes the person has added in Settings > Water and drinks > Quick sizes join them
 * when they are not the same amount, so the list they edit there is the list they see here. "Custom size" is added
 * by the screen.
 */
object DrinkSizes {

    fun defaults(unit: VolumeUnit): List<DrinkSize> = when (unit) {
        VolumeUnit.US_FLUID_OUNCES -> listOf(
            DrinkSize("8 fl oz glass", VolumeUnit.US_FLUID_OUNCES.toMl(8.0)),
            DrinkSize("12 fl oz can", VolumeUnit.US_FLUID_OUNCES.toMl(12.0)),
            DrinkSize("16.9 fl oz bottle", 500.0),
            DrinkSize("20 fl oz bottle", VolumeUnit.US_FLUID_OUNCES.toMl(20.0)),
        )
        VolumeUnit.MILLILITRES -> listOf(
            DrinkSize("250 ml", 250.0),
            DrinkSize("330 ml", 330.0),
            DrinkSize("500 ml", 500.0),
            DrinkSize("750 ml", 750.0),
        )
    }

    /** A saved quick size's button text, named as in Settings ("Shaker 24 fl oz"); a blank name leaves just the amount. */
    fun presetLabel(name: String, formattedVolume: String): String =
        if (name.isBlank()) formattedVolume else "${name.trim()} $formattedVolume"

    /** The defaults plus any saved quick size whose volume is not already there (within 2 ml), smallest first. */
    fun buttons(unit: VolumeUnit, saved: List<DrinkSize>): List<DrinkSize> {
        val out = defaults(unit).toMutableList()
        saved.filter { it.ml > 0 }.forEach { s ->
            if (out.none { abs(it.ml - s.ml) < 2.0 }) out += s
        }
        return out.sortedBy { it.ml }
    }

    /**
     * The size a drink is shown and quick-logged at, on Log food and on the Drinks page alike: the size it was last logged at,
     * else its serving, else [fallbackMl].
     */
    fun defaultMl(lastMl: Double?, servingMl: Double?, fallbackMl: Double = 250.0): Double =
        lastMl?.takeIf { it > 0 } ?: servingMl?.takeIf { it > 0 } ?: fallbackMl

    /** Rounds a typed amount in the person's unit to whole millilitres of stored volume (so 12 fl oz is 355 ml). */
    fun toMl(unit: VolumeUnit, typed: Double): Double = unit.toMl(typed).roundToInt().toDouble().coerceAtLeast(1.0)
}
