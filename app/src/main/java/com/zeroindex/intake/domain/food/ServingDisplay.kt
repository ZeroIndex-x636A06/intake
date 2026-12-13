package com.zeroindex.intake.domain.food

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * What a serving is, in words, for the Meal list, the Log food rows, the food page and the amount editor. Pure.
 *
 * The words come from what the source wrote (the label: Open Food Facts' `serving_size`, USDA's household serving, a typed
 * serving name, a menu's stated weight); nothing is invented. A label that carries a count and a thing ("10 Chicken
 * McNuggets (162 g)", "1 cup (240 g)") is multiplied: 2 servings read "20 Chicken McNuggets (324 g) · 2 servings". A label
 * with no count ("Large", "serving", a bare weight) never gets a piece count made up for it: "1 serving (162 g)", or just
 * "1 serving" when the weight is not known either.
 */
object ServingDisplay {

    /** Writes a weight in the person's unit ("162 g", "5.7 oz"). */
    fun interface Weight { fun text(grams: Double): String }

    val GRAMS = Weight { "${number(it, 1)} g" }

    private val BRACKET = Regex("""\(([^)]*)\)""")
    private val SPACES = Regex("""\s+""")
    private val BARE_MEASURE = Regex("""^\d+(?:[.,]\d+)?\s*(?:g|gr|grams?|ml|oz|fl\.?\s*oz)$""", RegexOption.IGNORE_CASE)
    private val COUNTED = Regex("""^(\d+(?:\.\d+)?|\d+/\d+)\s+(.+)$""")
    private val BRACKET_GRAMS = Regex("""(\d+(?:[.,]\d+)?)\s*g\b""", RegexOption.IGNORE_CASE)

    /** Generic nouns whose number can change safely; any other noun (a product name) is left as the source wrote it. */
    private val COUNTABLE = setOf(
        "piece", "slice", "cup", "packet", "pack", "bar", "can", "bottle", "glass", "cookie", "egg", "patty", "fillet", "serving",
        "sandwich", "scoop", "handful", "stick", "container", "pouch", "link", "strip", "wing", "nugget", "roll", "biscuit",
        "cracker", "chip", "sachet", "tablet", "capsule", "square", "ball", "burger", "taco", "wrap", "tin", "carton", "bag", "box",
        "breast", "thigh", "drumstick", "leg", "fruit", "slab", "pancake", "waffle", "muffin", "bun", "meatball", "sausage", "shrimp",
        "tbsp", "tsp", "oz", "g", "ml",
    )
    private val UNCHANGING = setOf("tbsp", "tsp", "oz", "g", "ml")

    /** The label's count and noun, or null when it has none ("Large", "serving", "100 g", blank). */
    data class Counted(val count: Double, val noun: String)

    private fun measureOf(label: String?): String = label.orEmpty().replace(BRACKET, " ").replace(SPACES, " ").trim()

    fun counted(label: String?): Counted? {
        val bare = measureOf(label)
        if (bare.isEmpty() || BARE_MEASURE.matches(bare)) return null
        val m = COUNTED.matchEntire(bare) ?: return null
        val count = parseCount(m.groupValues[1]) ?: return null
        val noun = m.groupValues[2].trim()
        // "serving", "162 g serving": the weight of a serving, not a count of things.
        if (noun.lowercase().trimEnd('s').endsWith("serving")) return null
        return Counted(count, noun)
    }

    /** True when the label is only a weight or volume ("100 g"): a gram-based food, stepped by half servings. */
    fun isMeasureOnly(label: String?): Boolean = BARE_MEASURE.matches(measureOf(label))

    /** What one serving weighs: the stated [grams], else the figure in the label's bracket ("(162 g)"), else null. */
    fun servingGrams(label: String?, grams: Double?): Double? {
        if (grams != null && grams.isFinite() && grams > 0.0) return grams
        val inside = BRACKET.find(label.orEmpty())?.groupValues?.get(1) ?: return null
        return BRACKET_GRAMS.find(inside)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0.0 }
    }

    /**
     * One line for [servings] servings of a food. [label] is the serving's own words, [servingGrams] its weight (null when
     * unknown). 1 serving of a counted label is "10 Chicken McNuggets (162 g)"; 2 are "20 Chicken McNuggets (324 g) · 2
     * servings". Without a count: "1 serving (162 g)", "2 servings (324 g)", "1 serving". A bare weight label is the weight
     * itself: "100 g", then "150 g · 1.5 servings".
     */
    fun line(
        label: String?,
        servingGrams: Double?,
        servings: Double = 1.0,
        showServings: Boolean = true,
        weight: Weight = GRAMS,
    ): String {
        val n = servings.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
        val unitWeight = servingGrams(label, servingGrams)
        val one = abs(n - 1.0) < 0.005
        val servingsText = "${number(n, 2)} ${if (one) "serving" else "servings"}"
        if (BARE_MEASURE.matches(measureOf(label))) {
            val w = unitWeight?.let { weight.text(it * n) } ?: return servingsText
            return if (one || !showServings) w else "$w · $servingsText"
        }
        val weightText = unitWeight?.let { " (${weight.text(it * n)})" }.orEmpty()
        val c = counted(label) ?: return "$servingsText$weightText"
        val total = c.count * n
        val words = "${countText(total)} ${noun(c.noun, total)}"
        return if (one || !showServings) "$words$weightText" else "$words$weightText · $servingsText"
    }

    /**
     * A drink's serving as a volume in the person's unit: "1 tbsp (15 ml)", or "1 tbsp (0.5 fl oz)" in fluid ounces. A drink's
     * grams are its millilitres (1 ml counts as 1 g everywhere in the app). A serving with no measure of its own reads
     * "1 serving (15 ml)".
     */
    fun drinkLine(label: String?, servingMl: Double, volume: com.zeroindex.intake.domain.units.VolumeUnit): String =
        line(spaced(label), servingMl, 1.0, weight = Weight { volume.format(it) })

    private val GLUED = Regex("""^(\d+(?:[.,]\d+)?)([A-Za-z].*)$""")

    /** A label typed without a space ("1tbsp") read as "1 tbsp". */
    fun spaced(label: String?): String? = label?.trim()?.let { GLUED.matchEntire(it)?.let { m -> "${m.groupValues[1]} ${m.groupValues[2]}" } ?: it }

    /** The second line of a food row: "McDonald's · 10 Chicken McNuggets (162 g) · 410 kcal". Parts that are not known are left out. */
    fun meta(brand: String?, serving: String?, kcal: Int?): String =
        listOfNotNull(brand?.trim()?.takeIf { it.isNotEmpty() }, serving?.trim()?.takeIf { it.isNotEmpty() }, kcal?.let { "$it kcal" })
            .joinToString(" · ")

    /**
     * What one step of the stepper is, for the caption beside it: "½ cup", "2 tbsp", "10 Chicken McNuggets", "100 g". Null when
     * one step is already "1 of something" ("1 medium") or the label has no count (the row then says "2 servings" itself):
     * there the stepper's number and the row's words agree without help.
     */
    fun stepText(label: String?, servingGrams: Double?, weight: Weight = GRAMS): String? {
        if (isMeasureOnly(label)) return servingGrams(label, servingGrams)?.let { weight.text(it) }
        val c = counted(label) ?: return null
        if (abs(c.count - 1.0) < 0.005) return null
        return "${countText(c.count)} ${noun(c.noun, c.count)}"
    }

    /** A count as it reads in a row: "2", "½", "1¼", "1½", "¾"; other fractions stay decimal ("0.3", "1.3"). */
    internal fun countText(x: Double): String {
        val whole = floor(x + 0.005).toLong().let { if (x - it < -0.005) it - 1 else it }
        val frac = x - whole
        val glyph = when {
            abs(frac - 0.25) < 0.005 -> "\u00BC"
            abs(frac - 0.5) < 0.005 -> "\u00BD"
            abs(frac - 0.75) < 0.005 -> "\u00BE"
            else -> null
        } ?: return number(x, 2)
        return if (whole == 0L) glyph else "$whole$glyph"
    }

    /** The noun for [count] of it: a generic noun is made singular or plural; a product name is left as written. */
    private fun noun(noun: String, count: Double): String {
        val last = noun.substringAfterLast(' ')
        val head = noun.substringBeforeLast(' ', missingDelimiterValue = "")
        val base = singular(last.lowercase())
        if (base !in COUNTABLE) return noun
        // One, and anything under one ("½ breast", "0.3 breast"), is singular; "1½ breasts" and up are plural.
        val wantOne = count < 1.005
        val word = if (wantOne || base in UNCHANGING) base else plural(base)
        val cased = if (last.firstOrNull()?.isUpperCase() == true) word.replaceFirstChar { it.uppercase() } else word
        return if (head.isEmpty()) cased else "$head $cased"
    }

    private fun singular(w: String): String = when {
        w in UNCHANGING -> w
        w.endsWith("ies") && w.length > 3 -> w.dropLast(3) + "y"
        w.endsWith("sses") || w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") -> w.dropLast(2)
        w.endsWith("s") && !w.endsWith("ss") && w.length > 1 -> w.dropLast(1)
        else -> w
    }

    private fun plural(w: String): String = when {
        w.endsWith("s") || w.endsWith("x") || w.endsWith("z") || w.endsWith("ch") || w.endsWith("sh") -> w + "es"
        w.length > 1 && w.endsWith("y") && w[w.length - 2] !in "aeiou" -> w.dropLast(1) + "ies"
        else -> w + "s"
    }

    private fun parseCount(raw: String): Double? {
        if ('/' in raw) {
            val (a, b) = raw.split('/').map { it.toDoubleOrNull() ?: return null }
            return if (b > 0) a / b else null
        }
        return raw.toDoubleOrNull()?.takeIf { it > 0 }
    }

    internal fun number(x: Double, places: Int): String {
        val scale = 10.0.pow(places)
        val r = (x * scale).roundToLong() / scale
        return if (r == floor(r)) r.toLong().toString() else r.toString()
    }
}

/** The weight a restaurant menu stated for an item, kept in its description as "162 g serving" (see the menu ingestor). */
object MenuServing {
    private val STATED = Regex("""(?:^|·)\s*(\d+(?:\.\d+)?)\s*g serving\b""")

    /** Grams of one serving, or null when the description states none. */
    fun grams(description: String?): Double? =
        description?.let { STATED.find(it)?.groupValues?.get(1)?.toDoubleOrNull() }?.takeIf { it > 0.0 }
}

/**
 * The − and + of a logged item, in servings. Below one serving it goes 1 → 0.5 → 0.25 and never to zero; from one up it steps by
 * 1 serving for a serving-based food and by 0.5 for a gram-based one ([wholeSteps] false), always landing on that step.
 */
object ServingStep {
    private val SMALL = doubleArrayOf(0.25, 0.5, 1.0)
    private const val EPS = 1e-9

    fun up(servings: Double, wholeSteps: Boolean = true): Double {
        if (servings < 1.0 - EPS) return SMALL.first { it > servings + EPS }
        val step = if (wholeSteps) 1.0 else 0.5
        return (floor(servings / step + EPS) + 1.0) * step
    }

    /** One step down, or null at the smallest amount (a quarter serving): remove the item instead. */
    fun down(servings: Double, wholeSteps: Boolean = true): Double? {
        if (servings <= 1.0 + EPS) return SMALL.lastOrNull { it < servings - EPS }
        val step = if (wholeSteps) 1.0 else 0.5
        val below = (ceil(servings / step - EPS) - 1.0) * step
        return below.coerceAtLeast(1.0)
    }
}

/**
 * How one logged entry reads and steps on the Meal screen. Pure: the caller hands over what the entry and its food know.
 *
 * - A gram entry whose serving weight is known is counted in servings ([Mode.SERVINGS_OF_GRAMS]): "2 servings" is twice the
 *   serving's grams, and − / + change the grams, through the repository's usual quantity edit.
 * - An entry with no grams but a recorded serving count (a menu item, a recipe) is [Mode.SERVINGS_COUNT].
 * - A gram entry with no serving weight anywhere steps by grams ([Mode.GRAMS]), as before.
 * - Anything else (a quick add, an entry made before servings were kept) shows its label and does not step ([Mode.NONE]).
 */
object EntryPortion {
    enum class Mode { SERVINGS_OF_GRAMS, SERVINGS_COUNT, GRAMS, NONE }

    data class View(
        val mode: Mode,
        /** The entry's servings now (null for [Mode.GRAMS] and [Mode.NONE]). */
        val servings: Double?,
        val servingGrams: Double?,
        /** Whole-serving steps (a serving-based food) or half-serving steps (a gram-based one). */
        val wholeSteps: Boolean,
        /** The row's serving text: "10 Chicken McNuggets (162 g)", "20 Chicken McNuggets (324 g)" (the stepper already shows the serving count). */
        val text: String,
        /** The middle of the stepper: "2", "1½", "¾", or the grams for a gram-stepped entry. Null when it cannot step. */
        val quantity: String?,
        /** What one step is, shown beside the stepper ("× ½ cup"), so "2" next to "1 cup (80 g)" reads right. See [ServingDisplay.stepText]. */
        val stepText: String? = null,
    ) {
        val canStep: Boolean get() = mode != Mode.NONE
    }

    private val COUNT_LABEL = Regex("""^\d+(\.\d+)? servings?\b""")

    /**
     * The serving's own words for an entry: what was written at log time with any "Logged despite" note removed, else the
     * food's label. A recipe's "2 servings" label is a count, not a description, so it is dropped when [servings] is kept.
     */
    fun labelOf(loggedLabel: String?, servings: Double?, foodLabel: String?): String? {
        val raw = com.zeroindex.intake.domain.allergen.AllergenOverride.stripNoteOrNull(loggedLabel)
        val countLabel = raw?.let { COUNT_LABEL.containsMatchIn(it) } == true
        return if (countLabel && servings != null) null else raw ?: foodLabel
    }

    private val DRINK_LABEL = Regex("""^(\d+(?:\.\d+)?)\s?ml$""")

    /**
     * A drink's logged volume in the person's unit, or null when [loggedLabel] is not a drink's own "240 ml" label (written by
     * the drink logger, which keeps the volume in ml). A drink logged into a meal slot is recognised by this label shape, so no
     * schema change is needed; a food whose label happens to be a bare "N ml" is a liquid and reads the same way.
     */
    fun drinkVolumeText(loggedLabel: String?, volume: com.zeroindex.intake.domain.units.VolumeUnit): String? {
        val raw = com.zeroindex.intake.domain.allergen.AllergenOverride.stripNoteOrNull(loggedLabel)?.trim() ?: return null
        val ml = DRINK_LABEL.find(raw)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
        return volume.format(ml)
    }

    /**
     * The serving text a compact row (Today's meal cards) shows for a logged entry, the same words as the Meal screen's row:
     * "1 medium (118 g)". Null when the entry kept no portion at all.
     */
    fun rowText(
        grams: Double?,
        servingGrams: Double?,
        servings: Double?,
        loggedLabel: String?,
        weight: ServingDisplay.Weight = ServingDisplay.GRAMS,
        volume: com.zeroindex.intake.domain.units.VolumeUnit = com.zeroindex.intake.domain.units.VolumeUnit.MILLILITRES,
    ): String? {
        drinkVolumeText(loggedLabel, volume)?.let { return it }
        val v = of(grams, servingGrams, servings, labelOf(loggedLabel, servings, null), weight)
        return if (v.mode == Mode.NONE) null else v.text
    }

    fun of(
        grams: Double?,
        servingGrams: Double?,
        servings: Double?,
        label: String?,
        weight: ServingDisplay.Weight = ServingDisplay.GRAMS,
    ): View {
        val g = grams?.takeIf { it.isFinite() && it > 0.0 }
        val sg = ServingDisplay.servingGrams(label, servingGrams)
        val whole = !ServingDisplay.isMeasureOnly(label)
        if (g != null && sg != null) {
            val s = g / sg
            return View(
                Mode.SERVINGS_OF_GRAMS, s, sg, whole, ServingDisplay.line(label, sg, s, showServings = false, weight = weight),
                ServingDisplay.countText(s), ServingDisplay.stepText(label, sg, weight),
            )
        }
        if (g != null) {
            val w = weight.text(g)
            return View(Mode.GRAMS, null, null, whole, w, w)
        }
        val n = servings?.takeIf { it.isFinite() && it > 0.0 }
        if (n != null) {
            return View(
                Mode.SERVINGS_COUNT, n, sg, true, ServingDisplay.line(label, servingGrams, n, showServings = false, weight = weight),
                ServingDisplay.countText(n), ServingDisplay.stepText(label, servingGrams, weight),
            )
        }
        return View(Mode.NONE, null, null, whole, label?.takeIf { it.isNotBlank() } ?: "1 serving", null)
    }
}
