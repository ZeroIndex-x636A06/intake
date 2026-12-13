package com.zeroindex.intake.domain.goals

import kotlin.math.roundToInt

/**
 * What a recorded workout adds to the day's calorie target when "Add active calories to my target" is on.
 *
 * The plan's daily burn already includes training: [EnergyModel.TRAINING_DAY_FACTOR] x calories at rest for every weekly
 * training day, spread over all seven days. Over a week that is 0.03 x 7 x days x BMR, so each planned session is already
 * covered by 0.03 x 7 x BMR (0.21 x BMR, whatever the number of days). Only the workout's net burn above that allowance is
 * added, so a workout is never counted twice and the deficit is kept.
 */
data class WorkoutTopUp(
    /** The workout's net burn from Health Connect (resting burn already taken out). */
    val workoutKcal: Int,
    /** The part of it the plan already counts for one training day. 0 when the plan has no training days. */
    val allowanceKcal: Int,
) {
    /** What goes onto the target: the burn above the allowance, never negative. */
    val addedKcal: Int get() = (workoutKcal - allowanceKcal).coerceAtLeast(0)

    /** One line for Today, or null when there was no workout. */
    val line: String?
        get() = when {
            workoutKcal <= 0 -> null
            allowanceKcal <= 0 -> "Includes +${addedKcal.grouped()} kcal from today's workout."
            addedKcal > 0 ->
                "Includes +${addedKcal.grouped()} kcal from today's workout: it burned ${workoutKcal.grouped()}, and your " +
                    "plan already counts ${allowanceKcal.grouped()} for a training day."
            else ->
                "Today's workout (${workoutKcal.grouped()} kcal) is already counted in your plan, which allows " +
                    "${allowanceKcal.grouped()} for a training day, so nothing was added."
        }

    companion object {
        val NONE = WorkoutTopUp(0, 0)

        /** The burn one planned session already has in the plan: 0.03 x 7 x calories at rest, or 0 with no training days. */
        fun allowancePerSession(bmrKcal: Double, trainingDaysPerWeek: Int): Int =
            if (trainingDaysPerWeek.coerceIn(0, 7) == 0) 0 else (EnergyModel.TRAINING_DAY_FACTOR * 7 * bmrKcal).roundToInt()

        /**
         * @param netKcal the day's net workout burn, null or 0 when nothing was recorded
         * @param bmrKcal calories at rest, or null when the profile or a weigh-in is missing; then nothing is assumed to be
         *   in the plan and the whole burn is added, as before
         */
        fun of(netKcal: Double?, bmrKcal: Double?, trainingDaysPerWeek: Int): WorkoutTopUp {
            val workout = (netKcal ?: 0.0).roundToInt().coerceAtLeast(0)
            if (workout == 0) return NONE
            val allowance = bmrKcal?.takeIf { it > 0 }?.let { allowancePerSession(it, trainingDaysPerWeek) } ?: 0
            return WorkoutTopUp(workout, allowance)
        }
    }
}
