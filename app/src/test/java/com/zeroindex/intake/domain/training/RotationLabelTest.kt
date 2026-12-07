package com.zeroindex.intake.domain.training

import org.junit.Assert.assertEquals
import org.junit.Test

class RotationLabelTest {
    @Test fun onlyThePointedDayIsNext() {
        // Pointer 3 of 4 days (Lower B), as Train and Today show it.
        assertEquals("In the rotation", RotationLabel.line(null, 0, 3, 4))
        assertEquals("Next in the rotation", RotationLabel.line(null, 3, 3, 4))
    }

    @Test fun scheduledDaysKeepTheirWeekday() {
        assertEquals("Scheduled on Monday", RotationLabel.line(1, 0, 2, 4))
        assertEquals("Scheduled on Wednesday · Next up", RotationLabel.line(3, 2, 2, 4))
    }

    @Test fun outOfRangePointerIsClampedLikeThePlan() {
        assertEquals("Next in the rotation", RotationLabel.line(null, 3, 9, 4))
    }
}
