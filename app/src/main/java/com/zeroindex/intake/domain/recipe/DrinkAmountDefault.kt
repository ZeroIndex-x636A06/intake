package com.zeroindex.intake.domain.recipe

import com.zeroindex.intake.domain.units.MeasureUnit
import com.zeroindex.intake.domain.units.VolumeUnit

/**
 * The unit and amount the ingredient picker offers first for a food it has just been given. A drink is measured by volume,
 * so it starts in the person's volume unit at about one cup (240 ml, or 8 fl oz); anything else starts at its serving in
 * grams. The amount is then stored the way any amount typed in a unit of its own is (entered amount and unit, grams from the
 * food's density).
 */
object DrinkAmountDefault {
    data class Start(val unit: MeasureUnit, val amount: Double)

    const val DEFAULT_ML = 240.0
    const val DEFAULT_FL_OZ = 8.0

    fun start(isDrink: Boolean, servingGrams: Double, volume: VolumeUnit): Start = when {
        !isDrink -> Start(MeasureUnit.GRAM, Math.round(servingGrams).toDouble())
        volume == VolumeUnit.US_FLUID_OUNCES -> Start(MeasureUnit.FLUID_OUNCE, DEFAULT_FL_OZ)
        else -> Start(MeasureUnit.MILLILITRE, DEFAULT_ML)
    }
}
