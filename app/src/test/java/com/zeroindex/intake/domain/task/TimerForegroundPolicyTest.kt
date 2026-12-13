package com.zeroindex.intake.domain.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerForegroundPolicyTest {
    @Test fun everyCommandThatCanBeStartedForegroundOwesStartForeground() {
        for (c in listOf(TimerCommand.HOLD, TimerCommand.START, TimerCommand.RESTART, TimerCommand.UNKNOWN)) {
            assertTrue("$c", TimerForegroundPolicy.mustEnterForeground(c))
        }
    }

    @Test fun plainStartServiceCommandsDoNot() {
        for (c in listOf(TimerCommand.RELEASE, TimerCommand.EXTEND, TimerCommand.PAUSE, TimerCommand.STOP)) {
            assertFalse("$c", TimerForegroundPolicy.mustEnterForeground(c))
        }
        assertEquals(8, TimerCommand.values().size)
    }

    @Test fun stopsOnlyWhenNothingIsHeldAndNoRestRuns() {
        assertTrue(TimerForegroundPolicy.shouldStop(holding = false, restActive = false))
        assertFalse(TimerForegroundPolicy.shouldStop(holding = true, restActive = false))
        assertFalse(TimerForegroundPolicy.shouldStop(holding = false, restActive = true))
    }

    @Test fun requestsForegroundOnlyWhenNotAlreadyThere() {
        assertTrue(TimerForegroundPolicy.shouldRequestForeground(serviceInForeground = false))
        assertFalse(TimerForegroundPolicy.shouldRequestForeground(serviceInForeground = true))
    }

    @Test fun staleRestartLetsGoAfterTheLimit() {
        assertFalse(TimerForegroundPolicy.isStaleRestart(workoutKnown = true, waitedMs = 60_000))
        assertFalse(TimerForegroundPolicy.isStaleRestart(workoutKnown = false, waitedMs = 1_000))
        assertTrue(TimerForegroundPolicy.isStaleRestart(workoutKnown = false, waitedMs = 30_000))
    }
}
