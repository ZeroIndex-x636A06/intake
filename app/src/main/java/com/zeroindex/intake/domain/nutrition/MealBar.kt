package com.zeroindex.intake.domain.nutrition

import com.zeroindex.intake.domain.units.KcalFormat

/** The words of the bar that sits at the bottom of Log food while it is open for a meal. */
object MealBar {

    /** "Lunch · 2 items · 820 kcal"; an empty meal reads "Lunch · nothing yet". */
    fun line(mealName: String, items: Int, kcal: Int): String =
        if (items <= 0) "$mealName · nothing yet"
        else "$mealName · $items ${if (items == 1) "item" else "items"} · ${KcalFormat.format(kcal)} kcal"

    /** "Added Chicken McNuggets": the small confirmation under the bar's line. Long names are cut so the line stays one line. */
    fun added(name: String, maxChars: Int = 32): String {
        val n = name.trim()
        return "Added " + if (n.length <= maxChars) n else n.take(maxChars - 1).trimEnd() + "…"
    }
}
