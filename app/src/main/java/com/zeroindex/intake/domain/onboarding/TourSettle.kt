package com.zeroindex.intake.domain.onboarding

/**
 * When the tour may decide that a step's target is really absent. A slow first layout (a replay, a cold start) can leave a
 * card unregistered for a few seconds, so absence is never decided from one look.
 */
object TourSettle {
    /** How long a missing target is waited for, counted from when the step's screen was reached. */
    const val TIMEOUT_MS = 3_000L

    /** How long nothing new may have registered with the tour (a card laid out, a list loaded) before giving up. */
    const val QUIET_MS = 800L

    /**
     * True when the step should be dropped: its target is still missing, the full [timeoutMs] has passed, and the screen has
     * been quiet for [quietMs] (no new targets or moved bounds), so content that is still arriving keeps the step alive.
     */
    fun shouldDrop(
        targetPresent: Boolean,
        waitedMs: Long,
        msSinceLastActivity: Long,
        timeoutMs: Long = TIMEOUT_MS,
        quietMs: Long = QUIET_MS,
    ): Boolean = !targetPresent && waitedMs >= timeoutMs && msSinceLastActivity >= quietMs
}
