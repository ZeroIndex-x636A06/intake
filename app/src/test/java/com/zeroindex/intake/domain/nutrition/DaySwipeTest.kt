package com.zeroindex.intake.domain.nutrition

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DaySwipeTest {
    private val today = LocalDate.of(2026, 12, 12)
    private val t = 100f

    @Test fun rightSwipeGoesBack() = assertEquals(DaySwipe.Direction.PREVIOUS, DaySwipe.direction(150f, 10f, t))
    @Test fun leftSwipeGoesForward() = assertEquals(DaySwipe.Direction.NEXT, DaySwipe.direction(-150f, 10f, t))
    @Test fun shortSwipeIgnored() = assertNull(DaySwipe.direction(60f, 0f, t))
    @Test fun verticalSwipeIgnored() = assertNull(DaySwipe.direction(120f, 150f, t))
    @Test fun diagonalButMostlyHorizontalCounts() = assertEquals(DaySwipe.Direction.NEXT, DaySwipe.direction(-180f, 100f, t))

    @Test fun backOneDay() = assertEquals(today.minusDays(1), DaySwipe.target(today, today, 200f, 0f, t))
    @Test fun forwardFromYesterday() = assertEquals(today, DaySwipe.target(today.minusDays(1), today, -200f, 0f, t))
    @Test fun neverPastToday() = assertEquals(today, DaySwipe.target(today, today, -200f, 0f, t))
    @Test fun noSwipeKeepsDay() = assertEquals(today, DaySwipe.target(today, today, 10f, 0f, t))
}
