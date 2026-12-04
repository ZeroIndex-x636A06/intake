package com.zeroindex.intake.domain.swap

import com.zeroindex.intake.domain.allergen.AllergenMatch
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.domain.allergen.ChipWords
import com.zeroindex.intake.domain.allergen.MatchField

/**
 * The one warning line on a swap or nearby option ("Contains cheese and milk"). Wording only: the verdict is decided by
 * the local allergen engine and is never changed here.
 *
 * - Terms are deduplicated without regard to case, and a term that is only part of a longer one is dropped.
 * - A word found only in the item's own name is a dish keyword, not an ingredient: it is never listed as one. The line
 *   names the allergen and says why: "Contains dairy (cheeseburger usually has it)".
 * - Each tier uses only its own hits, so a "may contain" dish word never shows up under "Contains".
 */
object SwapReason {

    /** The reason line for [verdict] from [scan], or null when the scan has no hit in that tier (the caller then falls back). */
    fun of(verdict: SwapAllergen, scan: AllergenScanResult): String? = when (verdict) {
        SwapAllergen.CLEAR -> null
        SwapAllergen.CONTAINS -> containsLine(scan.contains)
        SwapAllergen.MAY_CONTAIN -> scan.mayContain.takeIf { it.isNotEmpty() }?.let { "May contain ${ChipWords.allergenNames(it)}" }
        SwapAllergen.CHECK_LABEL -> ChipWords.distinctTerms(scan.checkLabel.map { it.matchedTerm }).takeIf { it.isNotEmpty() }?.let { "Check the label: ${list(it)}" }
    }

    private fun containsLine(hits: List<AllergenMatch>): String? {
        if (hits.isEmpty()) return null
        val ingredient = ChipWords.distinctTerms(hits.filter { it.field != MatchField.NAME }.map { it.matchedTerm.trim().lowercase() })
        if (ingredient.isNotEmpty()) return "Contains ${list(ingredient)}"
        val allergens = ChipWords.allergenNames(hits)
        if (allergens.isEmpty()) return "Contains an allergen you avoid"
        val keys = hits.map { it.allergen.trim().lowercase() }.toSet()
        val dishes = ChipWords.distinctTerms(hits.map { it.matchedTerm }).filter { it.lowercase() !in keys }.take(2)
        if (dishes.isEmpty()) return "Contains $allergens"
        return "Contains $allergens (${list(dishes)} usually ${if (dishes.size == 1) "has" else "have"} it)"
    }

    private fun list(terms: List<String>): String = when (terms.size) {
        0 -> ""
        1 -> terms[0]
        else -> terms.dropLast(1).joinToString(", ") + " and " + terms.last()
    }
}
