package com.zeroindex.intake.domain.nutrition

/**
 * What the top of Log food says about the meal. Opened for a meal the person picked (a meal's add button), the meal is in
 * the title and there is nothing to choose. Opened any other way (the + sheet, Today's Log food, a quick log) the nearest
 * meal is chosen for them: the title stays "Log food" and a quiet line says where it is going, with a way to change it.
 */
object LogFoodHeader {
    data class Header(
        val title: String,
        /** The quiet "Adding to Lunch · Change" line; null when the meal was chosen on the way in. */
        val mealLine: String?,
    ) {
        val showsChange: Boolean get() = mealLine != null
    }

    fun of(mealChosen: Boolean, mealLabel: String): Header =
        if (mealChosen) Header("Add to $mealLabel", null) else Header("Log food", "Adding to $mealLabel")

    /** The part of the line that opens the meal picker. */
    const val CHANGE = "Change"
}
