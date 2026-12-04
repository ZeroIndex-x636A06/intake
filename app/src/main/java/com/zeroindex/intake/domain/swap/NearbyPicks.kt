package com.zeroindex.intake.domain.swap

import com.zeroindex.intake.domain.nearby.NameMatch

/** One restaurant's items split into what is offered as a pick and what is set aside because it is flagged. */
data class PickSelection<T>(
    /** Safe items that stand out as healthier for what is left today, best first (at most [NearbyPicks.MAX_PICKS]). */
    val picks: List<T>,
    /** A few of the flagged items, best first, for the secondary "Contains your allergens" section. */
    val flagged: List<T>,
    /** How many items the menu gave in all. */
    val itemsRead: Int,
    /** How many of them are flagged ("contains" or "may contain"), including ones not kept in [flagged]. */
    val flaggedTotal: Int,
    /** Safe items that did not stand out as healthier. */
    val safeOther: Int,
    /** The allergens (profile keys) the flagged items matched, in the order met. */
    val flaggedAllergens: List<String>,
)

/**
 * Which nearby items are picks. A pick has no allergen hit ("contains" or "may contain") and stands out as healthier for
 * what is left today. Everything with a hit goes into a separate, secondary group: still choosable behind the warning,
 * never cleared, and never mixed in with the picks. Pure wording and ordering: the verdict itself comes from the local
 * allergen engine and is only read here.
 */
object NearbyPicks {
    const val MAX_PICKS = 5
    const val MAX_FLAGGED = 3

    /** "Contains" and "may contain" are flagged; "check the label" and clear are not. */
    fun isFlagged(option: SwapOption): Boolean =
        option.allergen == SwapAllergen.CONTAINS || option.allergen == SwapAllergen.MAY_CONTAIN

    /**
     * Splits [scored] (every item of one menu, already scored by the healthier ranking: `reason` set when the item stands
     * out, `score` set) into picks and flagged items.
     */
    fun <T> select(scored: List<T>, option: (T) -> SwapOption, maxPicks: Int = MAX_PICKS, maxFlagged: Int = MAX_FLAGGED): PickSelection<T> {
        val (flagged, safe) = scored.partition { isFlagged(option(it)) }
        val (standout, other) = safe.partition { option(it).reason != null }
        val byHealth = compareByDescending<T> { option(it).score ?: 0.0 }.thenBy { option(it).title.lowercase() }
        return PickSelection(
            picks = standout.sortedWith(byHealth).take(maxPicks),
            flagged = flagged.sortedWith(byHealth).take(maxFlagged),
            itemsRead = scored.size,
            flaggedTotal = flagged.size,
            safeOther = other.size,
            flaggedAllergens = flagged.flatMap { option(it).matchedAllergens }.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct(),
        )
    }

    /** The found list split for the screen: picks first, flagged second. Order inside each group is kept. */
    fun <T> split(entries: List<T>, option: (T) -> SwapOption): Pair<List<T>, List<T>> =
        entries.partition { !isFlagged(option(it)) }

    /**
     * Saved eat-out options and imported menus are shown under "nearby" only for a restaurant that is actually in range:
     * its name matches one of the [nearbyNames] the map search found within the travel radius. With no search yet
     * ([nearbyNames] empty) nothing is nearby.
     */
    fun <T> savedNearby(entries: List<T>, restaurantOf: (T) -> String, nearbyNames: Collection<String>): List<T> {
        if (nearbyNames.isEmpty()) return emptyList()
        return entries.filter { e ->
            val name = restaurantOf(e)
            name.isNotBlank() && nearbyNames.any { NameMatch.same(name, it) }
        }
    }
}
