package com.zeroindex.intake.domain.onboarding

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TourSettleTest {
    @Test
    fun aPresentTargetIsNeverDropped() {
        assertFalse(TourSettle.shouldDrop(true, 60_000, 60_000))
    }

    @Test
    fun aMissingTargetIsWaitedForUntilTheTimeout() {
        assertFalse(TourSettle.shouldDrop(false, 0, 5_000))
        assertFalse(TourSettle.shouldDrop(false, TourSettle.TIMEOUT_MS - 1, 5_000))
        assertTrue(TourSettle.shouldDrop(false, TourSettle.TIMEOUT_MS, 5_000))
    }

    @Test
    fun contentStillArrivingKeepsTheStepAlivePastTheTimeout() {
        assertFalse(TourSettle.shouldDrop(false, 10_000, 100))
        assertTrue(TourSettle.shouldDrop(false, 10_000, TourSettle.QUIET_MS))
    }

    @Test
    fun theWaitIsAGenerousFewSeconds() {
        assertTrue(TourSettle.TIMEOUT_MS >= 3_000L)
    }
}
