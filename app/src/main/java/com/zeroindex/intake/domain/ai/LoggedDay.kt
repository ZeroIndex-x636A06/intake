package com.zeroindex.intake.domain.ai

/**
 * When is a day's food diary complete enough to be read as what the person ate?
 *
 * Any day with some food is "a day with food logged", but a single coffee creamer is not a day of eating, and averaging it in
 * makes the daily insight claim the person ate 192 kcal a day. The rule:
 *
 * - With a calorie target: the day is complete at or above [COMPLETE_SHARE] (50%) of the BASE target (the target without the
 *   day's added activity calories, so the rule does not move with the step count).
 * - Without a target: the day is complete with at least [MIN_MEAL_SLOTS] (2) different meal slots logged.
 *
 * Averages and "short of target" runs are worked out over complete days only. Partly logged days are reported separately and
 * never treated as intake.
 */
object LoggedDay {
    const val COMPLETE_SHARE = 0.5
    const val MIN_MEAL_SLOTS = 2

    /** True when [kcal] is something logged at all (more than zero). */
    fun hasFood(kcal: Double?): Boolean = kcal != null && kcal > 0.0

    fun isComplete(kcal: Double?, mealSlots: Int, baseKcalTarget: Int?): Boolean {
        if (kcal == null || !hasFood(kcal)) return false
        return if (baseKcalTarget != null && baseKcalTarget > 0) {
            kcal >= baseKcalTarget * COMPLETE_SHARE
        } else {
            mealSlots >= MIN_MEAL_SLOTS
        }
    }
}
