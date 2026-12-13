package com.zeroindex.intake.domain.training.equipment

import com.zeroindex.intake.domain.training.RankedSwap
import com.zeroindex.intake.domain.training.SwapCandidate
import com.zeroindex.intake.domain.training.SwapRanking

/**
 * Whether the person has what an exercise needs, for the places that flag a lift they cannot do (Make this a workout, the
 * active workout). It reads [EquipmentRequirements], which already holds the equivalences (a cable stack stands in for a lat
 * pulldown or a seated row, adjustable dumbbells for dumbbells, a power rack, squat stand or Smith machine for a rack, a
 * pull-up bar or power rack for pull-ups). Three rules keep it honest:
 *  - bodyweight work and exercises that name no equipment need nothing, so they are never flagged;
 *  - an exercise whose equipment is not known (an unknown kind, or "some machine" with no named machine) is never flagged;
 *  - when the person has never set their equipment, nothing is flagged ([hasBeenSet]).
 */
object EquipmentCheck {
    /** A requirement group offering more than this many items is "some machine": too vague to call anything missing. */
    private const val VAGUE_GROUP = 4

    /** Equipment counts as set once a list has been saved in the profile (the default profile has none saved). */
    fun hasBeenSet(savedItems: Set<String>?): Boolean = savedItems != null

    /** What is missing for [name] (a library kind such as "machine"), one entry per unmet need; empty when nothing is missing. */
    fun missing(name: String, kind: String, ownedItems: Set<String>): List<String> {
        val groups = EquipmentRequirements.forExercise(name, kind).filter { it.size <= VAGUE_GROUP }
        return groups.filter { group -> group.none { it.id in ownedItems } }.map { group -> group.joinToString(" or ") { it.label } }
    }

    /** True when [name] needs something that is not in [ownedItems]. */
    fun isMissing(name: String, kind: String, ownedItems: Set<String>): Boolean = missing(name, kind, ownedItems).isNotEmpty()

    /** "Needs a leg press, not in your equipment", or null when nothing is missing. */
    fun note(name: String, kind: String, ownedItems: Set<String>): String? {
        val gaps = missing(name, kind, ownedItems).ifEmpty { return null }
        return "Needs ${gaps.joinToString(" and ") { withArticle(it) }}, not in your equipment"
    }

    private fun withArticle(label: String): String {
        // "Leg press" reads "a leg press"; "EZ bar" keeps its capitals; a list of options ("A or B") gets one article.
        val lower = if (label.length > 1 && label[1].isUpperCase()) label else label.replaceFirstChar { it.lowercase() }
        val article = if (lower.first().lowercaseChar() in "aeiou") "an" else "a"
        return "$article $lower"
    }

    /**
     * The best alternative for [current] that the person owns: the same muscles first, via [SwapRanking], and only among
     * exercises they can do. Null when none is. [excludeIds] are exercises already in the workout.
     */
    fun bestOwnedSwap(
        current: SwapCandidate,
        candidates: List<SwapCandidate>,
        ownedKinds: Set<String>,
        ownedItems: Set<String>,
        excludeIds: Set<String> = emptySet(),
    ): RankedSwap? = SwapRanking.rank(current, candidates, ownedKinds, excludeIds, ownedItems)
        .firstOrNull { it.ownsEquipment && !isMissing(it.candidate.name, it.candidate.equipment, ownedItems) }
}
