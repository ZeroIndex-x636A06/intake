package com.zeroindex.intake.domain.hydration

import com.zeroindex.intake.domain.allergen.AllergenOverride

/**
 * One water-card entry reduced to what grouping needs. [foodId] and [foodName] come from the linked food-log row; both
 * are null for a hydration-only entry (plain water, or an entry made before drinks joined the food database).
 */
data class WaterEntry(
    val id: String,
    val loggedAt: Long,
    val volumeMl: Double,
    val type: DrinkType,
    val foodId: String?,
    val foodName: String?,
    /** What one ml counts for toward the day's water, frozen when logged. */
    val hydrationFactor: Double = 1.0,
)

/** One row of the water card: one drink at one size, with how many were logged. [newestId] is the entry "-" removes and "+" repeats. */
data class WaterRow(val key: String, val label: String, val volumeMl: Double, val count: Int, val newestId: String, val hydrationFactor: Double = 1.0) {
    /** What the whole row adds to the day's water total: volume x count x factor. */
    val effectiveMl: Double get() = volumeMl * count * hydrationFactor
}

/**
 * Groups the water card's rows by the ACTUAL drink (its food) and size, never by the generic drink type: "Oat milk,
 * unsweetened" and "Milk, whole" are both type MILK but are different rows, with different calories and allergens.
 * An entry with no food groups by its type. The label names the drink as logged (without any "Logged despite" note).
 */
object WaterRows {
    fun group(entries: List<WaterEntry>): List<WaterRow> =
        entries.sortedBy { it.loggedAt }.groupBy { Triple(keyOf(it), it.volumeMl, it.hydrationFactor) }.map { (key, list) ->
            val newest = list.maxBy { it.loggedAt }
            WaterRow(
                key = "${key.first}|${key.second}" + if (key.third == 1.0) "" else "|${key.third}",
                label = labelOf(newest),
                volumeMl = key.second,
                count = list.size,
                newestId = newest.id,
                hydrationFactor = key.third,
            )
        }

    /**
     * "counts as 12.2" for a row whose drink hydrates more or less than its volume (milk 1.5x), so the rows add up to the card's
     * total; null for a drink that counts as exactly its volume.
     */
    fun countsAsText(row: WaterRow, unit: com.zeroindex.intake.domain.units.VolumeUnit): String? =
        if (row.hydrationFactor == 1.0) null else "counts as ${unit.formatNumber(row.effectiveMl)}"

    fun keyOf(e: WaterEntry): String = when {
        e.foodId != null -> "food:${e.foodId}"
        e.foodName != null -> "name:${AllergenOverride.stripNote(e.foodName).lowercase()}"
        else -> "type:${e.type.name}"
    }

    /**
     * The snackbar after "-": "Removed 8.1 fl oz Oat milk". When the drink counts for more or less than its volume
     * (milk 1.5x), the change to the water total is said too, so the number the card shows is never a surprise.
     */
    fun removedText(label: String, volumeText: String, effectiveText: String?): String =
        if (effectiveText == null || effectiveText == volumeText) "Removed $volumeText $label"
        else "Removed $volumeText $label (water total -$effectiveText)"

    fun labelOf(e: WaterEntry): String =
        e.foodName?.let(AllergenOverride::stripNoteOrNull) ?: e.type.label
}
