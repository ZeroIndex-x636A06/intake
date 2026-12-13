package com.zeroindex.intake.domain.training

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningCardRuleTest {
    @Test fun showsWhenLiveQueryAgrees() = assertTrue(RunningCardRule.confirmed("a", "a"))
    @Test fun hiddenWhenSessionFinishedOrDeletedMeanwhile() = assertFalse(RunningCardRule.confirmed("a", null))
    @Test fun hiddenWhenAnotherSessionRuns() = assertFalse(RunningCardRule.confirmed("a", "b"))
    @Test fun hiddenWithoutCard() = assertFalse(RunningCardRule.confirmed(null, null))
}
