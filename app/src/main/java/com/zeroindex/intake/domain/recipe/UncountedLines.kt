package com.zeroindex.intake.domain.recipe

/**
 * Which ingredient lines of a saved recipe are left out of its numbers. A recipe built from foods with grams and macros
 * counts only those lines; a line typed without grams or macros per 100 g adds nothing. The recipe screen marks such a
 * line so the total is not read as the whole dish. A recipe with no counted line at all (an imported page, whose numbers
 * are the page's own, or one that is estimated from its text) has nothing to mark. Never touches allergen results.
 */
object UncountedLines {
    /** Indexes of the lines to mark, given for each line whether the recipe counts it. */
    fun indexes(counted: List<Boolean>): Set<Int> =
        if (counted.none { it }) emptySet() else counted.indices.filter { !counted[it] }.toSet()

    fun note(names: List<String>): String =
        "Not counted in the numbers above: ${names.take(8).joinToString()}${if (names.size > 8) "…" else ""}. " +
            "They have no grams or macros per 100 g, so the real dish has more than the total shows."
}
