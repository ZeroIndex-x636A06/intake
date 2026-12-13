package com.zeroindex.intake.domain.onboarding

import com.zeroindex.intake.domain.units.UnitConverter
import com.zeroindex.intake.domain.units.VolumeUnit
import com.zeroindex.intake.domain.units.WeightUnit
import java.util.Locale
import kotlin.math.floor

/**
 * The tour's demo wording in the person's display units. Demo values are stored in ml and kg like everything else; this only
 * picks round numbers to show: 250 ml or 8 fl oz of water, 60 kg or 135 lb on the bar.
 */
object TourUnits {
    /** What one demo water tap logs: 250 ml, or 8 fl oz (237 ml). */
    fun waterPresetMl(unit: VolumeUnit): Int = when (unit) {
        VolumeUnit.MILLILITRES -> DemoPresets.WATER_ML
        VolumeUnit.US_FLUID_OUNCES -> UnitConverter.round(unit.toMl(8.0), 0).toInt()
    }

    /** "250 ml" or "8 fl oz": whole numbers only, half up. */
    fun water(ml: Int, unit: VolumeUnit): String = "${waterNumber(ml, unit)} ${unit.label}"

    /** "500 of 2500 ml" or "17 of 85 fl oz". */
    fun waterProgress(ml: Int, targetMl: Int, unit: VolumeUnit): String =
        "${waterNumber(ml, unit)} of ${waterNumber(targetMl, unit)} ${unit.label}"

    private fun waterNumber(ml: Int, unit: VolumeUnit): String = when (unit) {
        VolumeUnit.MILLILITRES -> ml.toString()
        VolumeUnit.US_FLUID_OUNCES -> floor(unit.fromMl(ml.toDouble()) + 0.5).toInt().toString()
    }

    /** The weight on the bar in kg: 60 kg, or 135 lb converted. */
    fun setKg(unit: WeightUnit): Double = when (unit) {
        WeightUnit.KILOGRAMS -> DemoPresets.set.kg
        WeightUnit.POUNDS -> unit.toKg(135.0)
    }

    /** "60 kg" or "135 lb" for a demo set. */
    fun setWeight(kg: Double, unit: WeightUnit): String = "${floor(unit.fromKg(kg) + 0.5).toInt()} ${unit.label}"

    /** "75.4 kg" or "166.2 lb" for a demo weigh-in: one decimal. */
    fun bodyWeight(kg: Double, unit: WeightUnit): String =
        String.format(Locale.US, "%.1f %s", unit.fromKg(kg), unit.label)
}
