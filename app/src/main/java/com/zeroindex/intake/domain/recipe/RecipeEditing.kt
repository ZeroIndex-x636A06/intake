package com.zeroindex.intake.domain.recipe

import com.zeroindex.intake.domain.plan.IngredientNutrition
import com.zeroindex.intake.domain.plan.RecipeMacroResult
import com.zeroindex.intake.domain.plan.RecipeMacros
import com.zeroindex.intake.domain.plan.compute

/**
 * One ingredient in the recipe editor. It is either a food the user picked ([foodId] set, the
 * per-100g values copied from it) or free text. With [grams] and all four per-100g values it counts
 * toward the recipe's macros; otherwise it is kept as a text line and listed as incomplete.
 */
data class IngredientDraft(
    /** Stable key for the list in the UI. */
    val key: String,
    val name: String,
    val foodId: String? = null,
    /** The amount as written ("2 cups"); display only. */
    val quantityText: String = "",
    val grams: Double? = null,
    val kcalPer100g: Double? = null,
    val proteinPer100g: Double? = null,
    val carbsPer100g: Double? = null,
    val fatPer100g: Double? = null,
    /** Allergen words of a picked food, scanned together with the name. */
    val allergenTags: String = "",
    /** The group header this ingredient sits under ("For the Sauce"), or null. */
    val group: String? = null,
    /** The amount as the person entered it, with its [com.zeroindex.intake.domain.units.MeasureUnit] name; [grams] is what the maths uses. */
    val enteredAmount: Double? = null,
    val enteredUnit: String? = null,
    /** True when [grams] came from a volume with no known density, so it is water's (shown as "about"). */
    val approximate: Boolean = false,
    /** True when [foodId] is a drink (it has a drink category): a drink is measured in volume, 1 g to the ml, so it reads in ml. */
    val isDrink: Boolean = false,
) {
    /** "2 tbsp", from the entered amount and unit; null when the ingredient was entered in grams only or as text. */
    val enteredText: String?
        get() {
            val unit = com.zeroindex.intake.domain.units.MeasureUnit.fromStored(enteredUnit) ?: return null
            val amount = enteredAmount?.takeIf { it > 0.0 } ?: return null
            return com.zeroindex.intake.domain.units.MeasureConverter.text(amount, unit)
        }

    val hasNutrition: Boolean
        get() = (grams ?: 0.0) > 0.0 && kcalPer100g != null && proteinPer100g != null &&
            carbsPer100g != null && fatPer100g != null

    /**
     * Why this line is not counted in the macros, in words: names only what is actually missing ("needs grams", "needs
     * calories, protein, carbs and fat per 100 g", or both). Null when the line is counted.
     */
    val notCountedReason: String?
        get() {
            if (hasNutrition) return null
            val needsGrams = (grams ?: 0.0) <= 0.0
            val missing = buildList {
                if (kcalPer100g == null) add("calories")
                if (proteinPer100g == null) add("protein")
                if (carbsPer100g == null) add("carbs")
                if (fatPer100g == null) add("fat")
            }
            val per100 = when {
                missing.isEmpty() -> null
                missing.size == 4 -> "macros per 100 g"
                else -> missing.dropLast(1).joinToString(", ").let { if (it.isEmpty()) missing.last() else "$it and ${missing.last()}" } + " per 100 g"
            }
            val needs = listOfNotNull(if (needsGrams) "grams" else null, per100).joinToString(" and ")
            return "Not counted: needs $needs"
        }

    /** The line shown in the recipe and used for allergen scanning: "2 cups milk" or "250 g chicken". */
    val line: String
        get() = listOf(
            quantityText.ifBlank { enteredText ?: grams?.takeIf { it > 0 }?.let { "${trim(it)} ${if (isDrink) "ml" else "g"}" }.orEmpty() },
            name.trim(),
        ).filter { it.isNotBlank() }.joinToString(" ")

    /**
     * [line] as it is shown: a drink's volume in the person's unit ("16.5 fl oz Milk, whole"), the same way the diary shows a
     * drink. Any other line is as written, and so is a drink entered in a unit of its own (cups, tbsp).
     */
    fun lineIn(volume: com.zeroindex.intake.domain.units.VolumeUnit): String =
        if (isDrink) com.zeroindex.intake.domain.units.UnitText.volumeInUnit(line, volume) else line

    fun nutrition(): IngredientNutrition? =
        if (hasNutrition) IngredientNutrition(name.trim(), grams!!, kcalPer100g!!, proteinPer100g!!, carbsPer100g!!, fatPer100g!!) else null

    private fun trim(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
}

/** Live numbers for the editor. */
object RecipeEditing {
    /**
     * Per-serving macros from the ingredients that have data, plus the lines that do not (so the
     * editor can say what is not counted instead of presenting a partial total as complete).
     */
    fun macros(ingredients: List<IngredientDraft>, servings: Int): RecipeMacroResult {
        val used = ingredients.filter { it.name.isNotBlank() }
        return RecipeMacros.compute(
            known = used.mapNotNull { it.nutrition() },
            missingNames = used.filter { !it.hasNutrition }.map { it.line },
            servings = servings,
        )
    }

    /** One step per non-empty line; "1." and "Step 2:" numbering is dropped (cook mode numbers them). */
    fun stepsFromText(text: String): List<String> = com.zeroindex.intake.domain.plan.CookSteps.split(text)

    /** Ingredient lines pasted or typed one per line. Blank lines are dropped. */
    fun ingredientLines(text: String): List<String> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** A draft from a line of text: "2 cups milk" keeps its words, and a weight (g, kg, oz, lb) gives grams. */
    fun draftFromLine(key: String, line: String, group: String? = null): IngredientDraft {
        val p = IngredientLineParser.parse(line)
        // The amount and unit as written are kept (volumes too) so the editor shows "1 cup", but grams are only set for a weight:
        // a volume is never guessed here, because the food it names (and so its density) is not known until it is matched.
        val unit = com.zeroindex.intake.domain.units.MeasureUnit.fromWord(p.unit)
        val qty = p.quantity
        val keep = unit != null && qty != null && qty > 0.0
        return IngredientDraft(
            key = key, name = p.name, quantityText = p.quantityText, grams = p.grams, group = group,
            enteredAmount = if (keep) qty else null, enteredUnit = if (keep) unit!!.name else null,
        )
    }

    /** Drafts from pasted text where "## For the Sauce" lines start a group; [defaultGroup] covers lines before any header. */
    fun draftsFromText(text: String, newKey: () -> String, defaultGroup: String? = null): List<IngredientDraft> =
        IngredientSections.parseWithHeaders(text, defaultGroup).map { (group, line) -> draftFromLine(newKey(), line, group) }
}
