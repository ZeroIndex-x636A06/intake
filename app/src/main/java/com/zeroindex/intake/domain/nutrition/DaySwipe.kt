package com.zeroindex.intake.domain.nutrition

import java.time.LocalDate
import kotlin.math.abs

/**
 * A horizontal swipe on the Diary's calorie card moves the day like the < and > arrows. Pure, so the decision is tested
 * without a screen: the swipe must be mostly horizontal and long enough, and a step never goes past today.
 */
object DaySwipe {
    enum class Direction { PREVIOUS, NEXT }

    /** The distance (dp) a swipe must travel before it changes the day. */
    const val THRESHOLD_DP = 64f

    /** A swipe counts as horizontal when its horizontal travel is at least this many times its vertical travel. */
    const val HORIZONTAL_DOMINANCE = 1.5f

    /**
     * [dx] and [dy] are the total travel of the gesture (positive dx is a swipe to the right). A swipe to the right shows the
     * earlier day, to the left the later one. Null when the gesture is too short or too vertical.
     */
    fun direction(dx: Float, dy: Float, thresholdPx: Float): Direction? {
        if (abs(dx) < thresholdPx) return null
        if (abs(dx) < abs(dy) * HORIZONTAL_DOMINANCE) return null
        return if (dx > 0) Direction.PREVIOUS else Direction.NEXT
    }

    /** The day after a swipe, or [selected] itself when the swipe is not one or would go past [today] (the arrow's limit). */
    fun target(selected: LocalDate, today: LocalDate, dx: Float, dy: Float, thresholdPx: Float): LocalDate =
        when (direction(dx, dy, thresholdPx)) {
            Direction.PREVIOUS -> NutritionDay.shift(selected, -1, today)
            Direction.NEXT -> if (NutritionDay.canGoNext(selected, today)) NutritionDay.shift(selected, 1, today) else selected
            null -> selected
        }
}
