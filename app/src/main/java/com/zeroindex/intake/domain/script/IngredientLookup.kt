package com.zeroindex.intake.domain.script

import com.zeroindex.intake.domain.food.NameMatchRank
import com.zeroindex.intake.domain.plan.PlanFile
import com.zeroindex.intake.domain.plan.PlanFileIngredient
import com.zeroindex.intake.domain.plan.PlanFileRecipe
import com.zeroindex.intake.domain.plan.PlanFileWeek

/** Where a looked-up food came from, best first. The order is the lookup order. */
enum class LookupSource(val label: String) {
    MY_FOOD("My foods"),
    RECIPE("your recipes"),
    TEMPLATE("your meal templates"),
    DATABASE("the food database"),
}

/** A portion with its weight, e.g. "1 cup, diced" at 132 g. */
data class LookupPortion(val label: String, val grams: Double)

/**
 * A food a script ingredient can be matched to. Nutrition is per 100 g, as everywhere in Intake. A recipe or meal template
 * is stored the way the rest of the app stores one in a template: one serving counts as 100 g, so a "1" in the script is
 * one serving and its figures are the serving's.
 */
data class LookupFood(
    val name: String,
    val brand: String = "",
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val source: LookupSource,
    /** What one "unit-less" count weighs: a serving, a piece. Null when unknown. */
    val servingGrams: Double? = null,
    /** Label of that serving, such as "1 cup (240 g)"; used to read a cup or tablespoon amount against it. */
    val servingLabel: String = "",
    val portions: List<LookupPortion> = emptyList(),
    /** Free text the allergen engine should also read (the food's own allergen tags). */
    val allergenTags: String = "",
)

/**
 * Fills in the nutrition of script ingredients that name a food but give no calories or macros, from the person's own
 * foods first and then the bundled food database. Pure and deterministic: no network, no AI, same answer every time.
 *
 * What counts as "names a food but gives no figures": none of kcal, protein, carbs, fat per 100 g was written. An
 * ingredient that gives some of them is left alone (the parser already warns about it), and one that gives all four
 * keeps what it says. A filled ingredient keeps its own name and amount; only the figures, the weight (when the amount
 * is not already a weight) and a note for the allergen engine are added.
 *
 * Matching uses the food search's own rules: [NameMatchRank] for the person's foods and, for the database, the order
 * the database search returns (phrase, then word-start, then shortest name) with the same word-start test as a floor.
 * A match is "confident" when every word of the name starts a word of the food's name; a word that only appears inside
 * another word ("almo" in "Salmon") is not a match.
 */
object IngredientLookup {

    enum class Outcome { FILLED, NO_MATCH, NO_WEIGHT }

    data class Note(
        val weekNumber: Int,
        val recipeName: String,
        val index: Int,
        val name: String,
        val outcome: Outcome,
        val matched: LookupFood? = null,
    ) {
        /** The line the person reads in the preview. */
        val message: String
            get() = when (outcome) {
                Outcome.NO_MATCH -> "No match for \"$name\" — add calories or pick a food. " +
                    "Add \"per 100g: 165 kcal, 31 g protein, 0 g carbs, 4 g fat\" under it, or leave it as text."
                Outcome.NO_WEIGHT -> "Matched \"$name\" to \"${matched?.name}\" (${matched?.source?.label}), but the amount has no weight, " +
                    "so no calories were added. Add \"weight: 240 g\" under it."
                Outcome.FILLED -> "Filled \"$name\" from \"${matched?.name}\" (${matched?.source?.label})."
            }
    }

    data class Result(val file: PlanFile, val notes: List<Note>) {
        val filled: List<Note> get() = notes.filter { it.outcome == Outcome.FILLED }
        val warnings: List<Note> get() = notes.filter { it.outcome != Outcome.FILLED }
    }

    /** True for an ingredient the lookup would try: it has a name and none of the four figures. */
    fun needsLookup(i: PlanFileIngredient): Boolean =
        i.name.isNotBlank() && i.kcalPer100g == null && i.proteinPer100g == null && i.carbsPer100g == null && i.fatPer100g == null

    /** The distinct ingredient names that would be looked up, so a caller can fetch candidates once for each. */
    fun namesToLookUp(file: PlanFile): List<String> =
        file.weeks.flatMap { it.recipes }.flatMap { it.ingredients }.filter(::needsLookup).map { it.name }.distinct()

    /**
     * [personal]: the person's foods, recipes and templates, in the order they should win a tie.
     * [reference]: the database search for one query string, best match first (the repository's own search).
     */
    suspend fun fill(
        file: PlanFile,
        personal: List<LookupFood>,
        reference: suspend (String) -> List<LookupFood>,
    ): Result {
        val notes = ArrayList<Note>()
        val cache = HashMap<String, LookupFood?>()
        suspend fun match(name: String): LookupFood? {
            if (name in cache) return cache[name]
            var found: LookupFood? = null
            val variants = queries(name)
            for (q in variants) {
                found = bestPersonal(q, personal)
                if (found != null) break
            }
            if (found == null) {
                for (q in variants) {
                    found = reference(q).firstOrNull { plausible(it) && confident(it, q) }
                    if (found != null) break
                }
            }
            cache[name] = found
            return found
        }

        val weeks = file.weeks.map { w ->
            w.copy(
                recipes = w.recipes.map { r ->
                    r.copy(
                        ingredients = r.ingredients.mapIndexed { index, ing ->
                            if (!needsLookup(ing)) return@mapIndexed ing
                            val food = match(ing.name)
                            if (food == null) {
                                notes += Note(w.weekNumber, r.name, index, ing.name, Outcome.NO_MATCH)
                                return@mapIndexed ing
                            }
                            val grams = ing.grams ?: gramsFor(ing, food)
                            if (grams == null || grams <= 0.0) {
                                notes += Note(w.weekNumber, r.name, index, ing.name, Outcome.NO_WEIGHT, food)
                                return@mapIndexed ing
                            }
                            notes += Note(w.weekNumber, r.name, index, ing.name, Outcome.FILLED, food)
                            ing.copy(
                                grams = grams,
                                kcalPer100g = round1(food.kcal),
                                proteinPer100g = round1(food.protein),
                                carbsPer100g = round1(food.carbs),
                                fatPer100g = round1(food.fat),
                                // The matched food is scanned too (it can only add a warning, never clear one).
                                allergenTags = listOf(ing.allergenTags, food.name, food.allergenTags)
                                    .map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("; "),
                            )
                        },
                    )
                },
            )
        }
        return Result(file.copy(weeks = weeks), notes)
    }

    // ---- matching -----------------------------------------------------------------------------

    private val NOISE = setOf(
        "a", "an", "the", "of", "and", "or", "with", "to", "taste", "optional", "fresh", "chopped", "diced", "minced", "sliced",
        "large", "small", "medium", "ripe", "boneless", "skinless", "shredded", "grated", "packed", "extra",
    )
    private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{N}]+")

    private fun words(text: String) = text.lowercase().split(NOT_LETTER_OR_DIGIT).filter { it.isNotEmpty() }

    private fun singular(w: String): String = when {
        w.length < 4 -> w
        w.endsWith("ies") -> w.dropLast(3) + "y"
        w.endsWith("oes") -> w.dropLast(2)
        w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") -> w.dropLast(2)
        w.endsWith("ss") -> w
        w.endsWith("s") -> w.dropLast(1)
        else -> w
    }

    /**
     * The queries to try for an ingredient name, most exact first: the words as written (before the first comma, brackets
     * dropped), then without numbers, quantities-as-words and cooking noise ("chopped", "fresh"), then singular.
     */
    fun queries(name: String): List<String> {
        val head = name.substringBefore(',').replace(Regex("""\([^)]*\)"""), " ")
        val all = words(head)
        val trimmed = all.filter { it !in NOISE && !it.all(Char::isDigit) }
        val singles = trimmed.map(::singular)
        return listOf(all, trimmed, singles)
            .map { it.joinToString(" ") }
            .filter { it.isNotBlank() }
            .distinct()
    }

    private fun bestPersonal(query: String, foods: List<LookupFood>): LookupFood? {
        val q = query.lowercase()
        return foods.withIndex()
            .mapNotNull { (idx, f) ->
                if (!plausible(f)) return@mapNotNull null
                val exact = words(f.name).joinToString(" ") == q
                val tier = if (exact) -1 else (NameMatchRank.tier(f.name, f.brand, query) ?: return@mapNotNull null)
                if (tier > MAX_TIER) return@mapNotNull null
                Triple(tier, f.source.ordinal, idx) to f
            }
            .minWithOrNull(compareBy({ it.first.first }, { it.first.second }, { it.first.third }))
            ?.second
    }

    private fun confident(f: LookupFood, query: String): Boolean =
        (NameMatchRank.tier(f.name, f.brand, query) ?: Int.MAX_VALUE) <= MAX_TIER

    /** Every typed word starts a word of the name or brand; mid-word matches (tier 3) are not confident. */
    private const val MAX_TIER = 2

    /** Per 100 g figures that cannot be real (over 900 kcal, or macros over 100 g) are never used. */
    private fun plausible(f: LookupFood): Boolean =
        f.kcal in 0.0..900.0 && f.protein >= 0 && f.carbs >= 0 && f.fat >= 0 && f.protein + f.carbs + f.fat <= 100.5

    // ---- amounts ------------------------------------------------------------------------------

    private val UNIT_WORDS = mapOf(
        "cup" to listOf("cup"), "tbsp" to listOf("tbsp", "tablespoon"), "tsp" to listOf("tsp", "teaspoon"),
        "can" to listOf("can"), "packet" to listOf("packet"), "clove" to listOf("clove"),
        "bunch" to listOf("bunch"), "pinch" to listOf("pinch", "dash"), "ml" to listOf("ml"),
    )

    private fun canonicalUnit(unit: String): String? = when (unit.lowercase()) {
        "cup", "cups" -> "cup"
        "tablespoon", "tablespoons", "tbsp", "tbsps", "tbs" -> "tbsp"
        "teaspoon", "teaspoons", "tsp", "tsps" -> "tsp"
        "can", "cans" -> "can"
        "packet", "packets" -> "packet"
        "clove", "cloves" -> "clove"
        "bunch", "bunches" -> "bunch"
        "pinch", "pinches" -> "pinch"
        "ml" -> "ml"
        else -> null
    }

    /**
     * The weight of the written amount, from the matched food's own portions: a count ("4 avocados") is that many servings
     * or pieces, a cup or tablespoon uses a portion of that kind. Null when the food has no way to say (then the caller
     * warns and adds nothing, rather than guess a density).
     */
    internal fun gramsFor(ing: PlanFileIngredient, food: LookupFood): Double? {
        val q = ScriptText.quantity(ing.quantityText.ifBlank { return null } + " x") ?: return null
        val value = q.value
        val unit = q.unit?.let { canonicalUnit(it) }
        if (q.unit != null && unit == null) return null // a weight unit would already have set grams
        val per = if (unit == null) food.servingGrams ?: food.portions.firstOrNull()?.let { it.grams / leadingNumber(it.label) }
        else unitGrams(unit, food)
        return per?.let { round1(it * value) }
    }

    private fun unitGrams(unit: String, food: LookupFood): Double? {
        val words = UNIT_WORDS[unit] ?: return null
        food.portions.firstOrNull { p -> labelWords(p.label).any { it in words } }
            ?.let { return it.grams / leadingNumber(it.label) }
        val serving = food.servingGrams
        if (serving != null && labelWords(food.servingLabel).any { it in words }) return serving / leadingNumber(food.servingLabel)
        return null
    }

    private fun labelWords(label: String) = label.lowercase().split(NOT_LETTER_OR_DIGIT).filter { it.isNotEmpty() && !it.all(Char::isDigit) }

    /** The count a portion label starts with ("2 tbsp" is 2, "1/2 cup" is 0.5, "cup" is 1). */
    internal fun leadingNumber(label: String): Double {
        val t = label.trim()
        Regex("""^(\d+)\s+(\d+)/(\d+)""").find(t)?.let { return it.groupValues[1].toDouble() + it.groupValues[2].toDouble() / it.groupValues[3].toDouble() }
        Regex("""^(\d+)/(\d+)""").find(t)?.let { return it.groupValues[1].toDouble() / it.groupValues[2].toDouble() }
        Regex("""^(\d+(?:\.\d+)?)""").find(t)?.let { return it.groupValues[1].toDouble().takeIf { n -> n > 0 } ?: 1.0 }
        return 1.0
    }

    private fun round1(d: Double) = Math.round(d * 10.0) / 10.0

    // ---- warnings that depend on the filled figures --------------------------------------------

    /**
     * The "some, but not all, ingredients are complete" check, run again after the lookup, since the lookup may have
     * completed a recipe the parser had warned about. One entry per recipe: (week, recipe name, message).
     */
    fun incompleteMacros(file: PlanFile): List<Triple<Int, String, String>> =
        file.weeks.flatMap { w -> w.recipes.map { w to it } }.mapNotNull { (w, r) -> incomplete(w, r) }

    private fun incomplete(w: PlanFileWeek, r: PlanFileRecipe): Triple<Int, String, String>? {
        val counted = r.ingredients.count { it.hasNutrition }
        if (counted !in 1 until r.ingredients.size) return null
        return Triple(
            w.weekNumber, r.name,
            "\"${r.name}\": ${r.ingredients.size - counted} of ${r.ingredients.size} ingredients have no weight and nutrition, so the recipe's macros will be reported as incomplete.",
        )
    }
}
