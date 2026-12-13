package com.zeroindex.intake.domain.units

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalWeightCommitTest {
    @Test fun blankClearsSavedGoal() = assertTrue(GoalWeightCommit.clearsOnLeave("", 70.0))
    @Test fun blankWithNothingSavedDoesNothing() = assertFalse(GoalWeightCommit.clearsOnLeave("  ", null))
    @Test fun invalidTextNeverClears() = assertFalse(GoalWeightCommit.clearsOnLeave("9999", 70.0))
}
