package com.zeroindex.intake.domain.recipe

/**
 * The ingredient text the allergen sheet shows for a saved recipe. A recipe keeps picked foods and typed lines apart, and
 * its stored `ingredientsText` holds only the typed ones, so showing that text put a match from a picked food ("Milk,
 * whole") under an unrelated typed line ("10 g Spice"). This is every line, in the same words the scan read, so the term
 * is always found in the line that produced it. It only displays; it never decides or clears a warning.
 */
object RecipeAllergenEvidence {
    /** One line exactly as the scan reads it: the line, plus the food's own allergen tags. */
    fun scanText(d: IngredientDraft): String =
        listOf(d.line, d.allergenTags).filter(String::isNotBlank).joinToString(" ")

    fun lines(drafts: List<IngredientDraft>): List<String> =
        drafts.filter { it.name.isNotBlank() }.map(::scanText).filter(String::isNotBlank)

    /** All lines, one per row, or null when there are none. */
    fun text(drafts: List<IngredientDraft>): String? = lines(drafts).joinToString("\n").takeIf { it.isNotBlank() }

    /** The lines in which [term] appears (case-insensitive): the lines to list a match under. */
    fun linesWith(drafts: List<IngredientDraft>, term: String): List<String> {
        val t = term.trim().lowercase()
        return if (t.isEmpty()) emptyList() else lines(drafts).filter { it.lowercase().contains(t) }
    }
}
