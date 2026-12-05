package com.zeroindex.intake.domain.units

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Every unit an amount of food can be entered in: weights, volumes and the food's own count words. Pure Kotlin.
 *
 * Storage never changes: nutrition is per 100 g and an entry's amount is held in grams (millilitres for a drink, counted as
 * grams). This only converts at the edge, from what the person typed to grams, and back for display. [MeasureConverter] does it.
 */
enum class MeasureUnit(val label: String, val kind: Kind, val perUnit: Double) {
    GRAM("g", Kind.MASS, 1.0),
    KILOGRAM("kg", Kind.MASS, 1000.0),
    OUNCE("oz", Kind.MASS, 28.349523125),
    POUND("lb", Kind.MASS, 453.59237),
    MILLILITRE("ml", Kind.VOLUME, 1.0),
    LITRE("l", Kind.VOLUME, 1000.0),
    TEASPOON("tsp", Kind.VOLUME, 4.92892159375),
    TABLESPOON("tbsp", Kind.VOLUME, 14.78676478125),
    FLUID_OUNCE("fl oz", Kind.VOLUME, 29.5735295625),
    CUP("cup", Kind.VOLUME, 236.5882365),
    PIECE("piece", Kind.COUNT, 1.0),
    SERVING("serving", Kind.COUNT, 1.0),
    ;

    /** MASS: [perUnit] is grams. VOLUME: [perUnit] is millilitres. COUNT: the size comes from the food. */
    enum class Kind { MASS, VOLUME, COUNT }

    companion object {
        /** The units every picker offers, in the order they are listed. Count units follow when the food defines them. */
        val COMMON: List<MeasureUnit> = listOf(GRAM, KILOGRAM, OUNCE, POUND, MILLILITRE, LITRE, TEASPOON, TABLESPOON, FLUID_OUNCE, CUP)

        /** The picker's list: [COMMON], plus "piece" when the food has a counted serving and "serving" when it has any serving weight. */
        fun offered(hasPiece: Boolean, hasServing: Boolean): List<MeasureUnit> =
            COMMON + listOfNotNull(PIECE.takeIf { hasPiece }, SERVING.takeIf { hasServing })

        private val WORDS: Map<String, MeasureUnit> = mapOf(
            "g" to GRAM, "gr" to GRAM, "gram" to GRAM, "grams" to GRAM,
            "kg" to KILOGRAM, "kgs" to KILOGRAM, "kilogram" to KILOGRAM, "kilograms" to KILOGRAM,
            "oz" to OUNCE, "ounce" to OUNCE, "ounces" to OUNCE,
            "lb" to POUND, "lbs" to POUND, "pound" to POUND, "pounds" to POUND,
            "ml" to MILLILITRE, "milliliter" to MILLILITRE, "milliliters" to MILLILITRE, "millilitre" to MILLILITRE, "millilitres" to MILLILITRE,
            "l" to LITRE, "liter" to LITRE, "liters" to LITRE, "litre" to LITRE, "litres" to LITRE,
            "tsp" to TEASPOON, "tsps" to TEASPOON, "teaspoon" to TEASPOON, "teaspoons" to TEASPOON,
            "tbsp" to TABLESPOON, "tbs" to TABLESPOON, "tbsps" to TABLESPOON, "tablespoon" to TABLESPOON, "tablespoons" to TABLESPOON,
            "fl oz" to FLUID_OUNCE, "floz" to FLUID_OUNCE, "fl. oz" to FLUID_OUNCE, "fl. oz." to FLUID_OUNCE, "fluid ounce" to FLUID_OUNCE, "fluid ounces" to FLUID_OUNCE,
            "cup" to CUP, "cups" to CUP,
            "piece" to PIECE, "pieces" to PIECE,
            "serving" to SERVING, "servings" to SERVING,
        )

        /** Reads a unit word as written ("Tbsp", "cups", "fl oz"); null when it is not one of these units. */
        fun fromWord(word: String?): MeasureUnit? = word?.trim()?.lowercase(Locale.ROOT)?.let(WORDS::get)

        /** Reads a stored name; anything unknown is null so an older or newer backup never crashes. */
        fun fromStored(name: String?): MeasureUnit? = entries.firstOrNull { it.name == name }
    }
}

/** An amount turned into grams. [approximate] is true when a volume was converted with water's density because the food's own is not known. */
data class Measured(val grams: Double, val approximate: Boolean)

/**
 * Converts between what a person types (any [MeasureUnit]) and grams.
 *
 * Weights are exact. A volume (ml, l, tsp, tbsp, fl oz, cup) is millilitres times the food's density in g/ml. When the density is
 * not known it is water's, 1 g/ml, and the result says it is [Measured.approximate] so the screen can mark it ("about"). A count
 * unit (piece, serving) needs the grams of one piece or serving from the food, and is not offered without it.
 */
object MeasureConverter {
    const val WATER_DENSITY = 1.0

    private fun validDensity(d: Double?): Double? = d?.takeIf { it.isFinite() && it > 0.0 }

    /** Grams for [amount] of [unit]. Null when the unit needs a size the food does not have, or the amount is not a positive number. */
    fun toGrams(
        amount: Double,
        unit: MeasureUnit,
        densityGPerMl: Double? = null,
        pieceGrams: Double? = null,
        servingGrams: Double? = null,
    ): Measured? {
        if (!amount.isFinite() || amount <= 0.0) return null
        return when (unit.kind) {
            MeasureUnit.Kind.MASS -> Measured(amount * unit.perUnit, false)
            MeasureUnit.Kind.VOLUME -> {
                val d = validDensity(densityGPerMl)
                Measured(amount * unit.perUnit * (d ?: WATER_DENSITY), approximate = d == null)
            }
            MeasureUnit.Kind.COUNT -> {
                val each = (if (unit == MeasureUnit.PIECE) pieceGrams else servingGrams)?.takeIf { it.isFinite() && it > 0.0 } ?: return null
                Measured(amount * each, false)
            }
        }
    }

    /** The amount of [unit] that [grams] is, the inverse of [toGrams] (same density rule). Null when the unit needs a size that is missing. */
    fun fromGrams(
        grams: Double,
        unit: MeasureUnit,
        densityGPerMl: Double? = null,
        pieceGrams: Double? = null,
        servingGrams: Double? = null,
    ): Double? {
        if (!grams.isFinite() || grams <= 0.0) return null
        return when (unit.kind) {
            MeasureUnit.Kind.MASS -> grams / unit.perUnit
            MeasureUnit.Kind.VOLUME -> grams / (validDensity(densityGPerMl) ?: WATER_DENSITY) / unit.perUnit
            MeasureUnit.Kind.COUNT -> (if (unit == MeasureUnit.PIECE) pieceGrams else servingGrams)?.takeIf { it > 0.0 }?.let { grams / it }
        }
    }

    /** True when converting [unit] for this food rests on water's density (a volume with no known density). */
    fun isApproximate(unit: MeasureUnit, densityGPerMl: Double?): Boolean =
        unit.kind == MeasureUnit.Kind.VOLUME && validDensity(densityGPerMl) == null

    /**
     * A food's density from a serving written as a volume: "1 cup" at 240 g is 1.014 g/ml, "2 tbsp" at 32 g is 1.08. The label may
     * carry a bracket ("1 cup (240 g)") or a preparation ("1 cup, chopped"). Null when the label is not a volume or has no weight.
     */
    fun densityFromServing(label: String?, grams: Double?): Double? {
        val g = grams?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        val bare = label.orEmpty().replace(BRACKET, " ").trim()
        val m = SERVING_VOLUME.find(bare) ?: return null
        val count = parseCount(m.groupValues[1]) ?: return null
        val unit = MeasureUnit.fromWord(m.groupValues[2].trim().trimEnd(','))?.takeIf { it.kind == MeasureUnit.Kind.VOLUME } ?: return null
        val ml = count * unit.perUnit
        return (g / ml).takeIf { it.isFinite() && it in 0.05..5.0 }
    }

    /**
     * The food's density in g/ml, when it can be known: a drink is counted 1 g per ml everywhere in the app, and a food whose own
     * serving is written as a volume ("2 tbsp" at 32 g) gives its density. Null otherwise: converting a volume then uses water and says so.
     */
    fun densityOfFood(servingLabel: String?, servingGrams: Double?, isDrink: Boolean): Double? =
        if (isDrink) WATER_DENSITY else densityFromServing(servingLabel, servingGrams)

    /** Grams of one piece when the label counts things ("10 nuggets" at 162 g is 16.2 g each); null for a label with no count. */
    fun pieceGramsFromServing(count: Double?, servingGrams: Double?): Double? =
        if (count != null && count > 0.0 && servingGrams != null && servingGrams > 0.0) servingGrams / count else null

    /** The amount as it reads in the field and in a line: "2", "0.5", "1.25"; at most two decimals, no trailing zeros. */
    fun number(x: Double): String {
        val r = (x * 100.0).roundToLong() / 100.0
        return if (abs(r - r.toLong()) < 1e-9) r.toLong().toString() else r.toString()
    }

    /** "2 tbsp", "0.5 cup", "1.5 kg". The unit's label is not pluralised, as on a nutrition label. */
    fun text(amount: Double, unit: MeasureUnit): String = "${number(amount)} ${unit.label}"

    private val BRACKET = Regex("""\([^)]*\)""")
    private val SERVING_VOLUME = Regex("""^(\d+\s+\d+/\d+|\d+/\d+|\d+(?:[.,]\d+)?)\s*([A-Za-z]+\.?(?:\s*oz\.?)?)""")

    private fun parseCount(raw: String): Double? {
        val t = raw.trim().replace(',', '.')
        val parts = t.split(Regex("""\s+"""))
        if (parts.size == 2) {
            val whole = parts[0].toDoubleOrNull() ?: return null
            return whole + (parseFraction(parts[1]) ?: return null)
        }
        if ('/' in t) return parseFraction(t)
        return t.toDoubleOrNull()?.takeIf { it > 0 }
    }

    private fun parseFraction(t: String): Double? {
        val bits = t.split('/')
        if (bits.size != 2) return null
        val a = bits[0].toDoubleOrNull() ?: return null
        val b = bits[1].toDoubleOrNull() ?: return null
        return if (b > 0) a / b else null
    }
}
