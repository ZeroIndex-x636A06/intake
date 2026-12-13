package com.zeroindex.intake.domain.training

/**
 * Whether a "Workout in progress" card may show. The screen state can hold the last value from before the person left (a
 * workout that has since finished or been deleted); the card shows only when the live query names the same session.
 */
object RunningCardRule {
    fun confirmed(cardSessionId: String?, liveSessionId: String?): Boolean =
        cardSessionId != null && cardSessionId == liveSessionId
}
