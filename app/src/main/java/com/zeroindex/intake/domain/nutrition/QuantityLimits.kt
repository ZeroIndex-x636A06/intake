package com.zeroindex.intake.domain.nutrition

/**
 * The one check for how much of a food one log entry may hold, used by every place a quantity is typed (the entry edit
 * sheet, Food detail, the drink size sheet, custom drinks, template and recipe lines). A millilitre of drink counts as a
 * gram, so drinks use the same numbers. Pure Kotlin.
 */
object QuantityLimits {
    const val MAX_GRAMS = 5000.0

    /** Null when [grams] is an acceptable single-entry amount; otherwise the short reason to show under the field. */
    fun gramsProblem(
        grams: Double?,
        isDrink: Boolean = false,
        volume: com.zeroindex.intake.domain.units.VolumeUnit = com.zeroindex.intake.domain.units.VolumeUnit.MILLILITRES,
    ): String? = when {
        grams == null || !grams.isFinite() -> "Enter a number"
        grams <= 0.0 -> "Enter more than 0"
        grams > MAX_GRAMS -> "Up to ${if (isDrink) maxVolumeText(volume) else "5,000 g"} per entry"
        else -> null
    }

    /** The most one drink entry holds, in the field's unit and rounded down: "5,000 ml" or "169 fl oz". */
    fun maxVolumeText(volume: com.zeroindex.intake.domain.units.VolumeUnit): String =
        "%,d %s".format(kotlin.math.floor(volume.fromMl(MAX_GRAMS)).toInt(), volume.label)

    /** [gramsProblem] for typed text (a comma counts as a decimal point). Blank is "Enter a number". */
    fun gramsProblem(text: String, isDrink: Boolean = false): String? =
        gramsProblem(com.zeroindex.intake.domain.text.NumberInput.parse(text), isDrink)

    /**
     * The message for an amount typed in any unit, judged on the grams it works out to ([grams], null when the text is
     * not a usable number). A blank box has no message: the caller decides whether an amount is required.
     */
    fun amountProblem(text: String, grams: Double?): String? = if (text.isBlank()) null else gramsProblem(grams)

    fun gramsValid(grams: Double?): Boolean = gramsProblem(grams) == null

    /** A recipe's servings count, typed as whole numbers: 1 to 100. */
    fun recipeServingsProblem(text: String): String? {
        val n = text.trim().toIntOrNull() ?: return "Enter a number"
        return when {
            n <= 0 -> "Enter at least 1"
            n > MAX_RECIPE_SERVINGS -> "Up to 100 servings"
            else -> null
        }
    }

    const val MAX_RECIPE_SERVINGS = 100
}
