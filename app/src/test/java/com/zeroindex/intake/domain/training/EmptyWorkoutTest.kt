package com.zeroindex.intake.domain.training

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyWorkoutTest {
    @Test fun noSetsIsDiscarded() = assertTrue(EmptyWorkout.discardOnDone(0))
    @Test fun withSetsIsKept() = assertFalse(EmptyWorkout.discardOnDone(3))
}
