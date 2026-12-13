package com.zeroindex.intake.domain.training

/**
 * The small line under a day on the program Edit screen. "Next" is decided by the program's stored pointer
 * (currentDayIndex), the same one Train and Today use through [WorkoutSchedule.planFor], never by a day merely having no weekday.
 */
object RotationLabel {
    fun line(weekday: Int?, listIndex: Int, rotationIndex: Int, dayCount: Int): String {
        val isNext = dayCount > 0 && listIndex == rotationIndex.coerceIn(0, dayCount - 1)
        val base = weekday?.let { "Scheduled on ${WorkoutSchedule.weekdayName(it)}" } ?: "In the rotation"
        return when {
            !isNext -> base
            weekday == null -> "Next in the rotation"
            else -> "$base · Next up"
        }
    }
}
