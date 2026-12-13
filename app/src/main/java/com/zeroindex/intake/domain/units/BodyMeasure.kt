package com.zeroindex.intake.domain.units

import com.zeroindex.intake.domain.text.NumberInput

/** Plausible ranges for the optional body measurements on the weigh-in screen. A blank field is fine; a typo is not. */
object BodyMeasure {
    const val MIN_BODY_FAT = 3.0
    const val MAX_BODY_FAT = 60.0
    const val MIN_CM = 5.0
    const val MAX_CM = 300.0

    sealed interface Result {
        data object Blank : Result
        data class Ok(val value: Double) : Result
        data class Bad(val message: String) : Result
    }

    fun bodyFat(text: String): Result = when {
        text.isBlank() -> Result.Blank
        else -> NumberInput.parse(text)?.takeIf { it in MIN_BODY_FAT..MAX_BODY_FAT }?.let { Result.Ok(it) }
            ?: Result.Bad("Enter a body fat between ${MIN_BODY_FAT.toInt()} and ${MAX_BODY_FAT.toInt()} %")
    }

    /** A length typed in [unit]; [Result.Ok] carries the number as typed (the caller converts when saving). */
    fun length(text: String, unit: LengthUnit): Result = when {
        text.isBlank() -> Result.Blank
        else -> NumberInput.parse(text)?.takeIf { unit.toCm(it) in MIN_CM..MAX_CM }?.let { Result.Ok(it) }
            ?: Result.Bad(
                "Enter a length between ${Math.ceil(unit.fromCm(MIN_CM)).toInt()} and ${Math.floor(unit.fromCm(MAX_CM)).toInt()} ${unit.label}",
            )
    }
}
