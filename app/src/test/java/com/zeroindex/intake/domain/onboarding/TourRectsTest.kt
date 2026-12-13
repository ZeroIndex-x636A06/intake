package com.zeroindex.intake.domain.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TourRectsTest {
    private val a = PxRect(0f, 100f, 100f, 200f)
    private val b = PxRect(40f, 500f, 340f, 560f)

    private fun assertRect(expected: PxRect, actual: PxRect?) {
        actual!!
        assertEquals(expected.left, actual.left, 0.001f)
        assertEquals(expected.top, actual.top, 0.001f)
        assertEquals(expected.right, actual.right, 0.001f)
        assertEquals(expected.bottom, actual.bottom, 0.001f)
    }

    @Test
    fun endsOfTheBlendAreTheTwoRectangles() {
        assertRect(a, TourRects.lerp(a, b, 0f))
        assertRect(b, TourRects.lerp(a, b, 1f))
    }

    @Test
    fun theMiddleBlendsPositionAndSizeTogether() {
        val m = TourRects.lerp(a, b, 0.5f)
        assertRect(PxRect(20f, 300f, 220f, 380f), m)
        // Width went 100 -> 300 and height 100 -> 60: both are halfway at once.
        assertEquals(200f, m.width, 0.001f)
        assertEquals(80f, m.height, 0.001f)
    }

    @Test
    fun progressOutsideZeroToOneIsClamped() {
        assertRect(a, TourRects.lerp(a, b, -0.5f))
        assertRect(b, TourRects.lerp(a, b, 1.5f))
    }

    @Test
    fun theOutlineKeepsFollowingTheLiveRectangleWhileScrolling() {
        // The target moves up 40 px between two frames at the same progress: the outline moves with it.
        val early = TourRects.displayed(a, PxRect(40f, 500f, 340f, 560f), 0.5f)!!
        val later = TourRects.displayed(a, PxRect(40f, 460f, 340f, 520f), 0.5f)!!
        assertEquals(20f, early.top - later.top, 0.001f)
    }

    @Test
    fun onceTheBlendIsDoneTheOutlineSitsExactlyOnTheLiveRectangle() {
        assertRect(b, TourRects.displayed(a, b, 1f))
    }

    @Test
    fun withNoStartingOutlineItSitsOnTheTarget() {
        assertSame(b, TourRects.displayed(null, b, 0.2f))
    }

    @Test
    fun withNoLiveRectangleItKeepsTheOldOutlineOrShowsNothing() {
        assertSame(a, TourRects.displayed(a, null, 0.7f))
        assertNull(TourRects.displayed(null, null, 0.7f))
    }

    @Test
    fun inflateGrowsEverySide() {
        assertRect(PxRect(-8f, 92f, 108f, 208f), TourRects.inflate(a, 8f))
    }

    @Test
    fun cornerNeverExceedsHalfTheShorterSide() {
        assertEquals(22f, TourRects.corner(b, 22f), 0.001f)
        assertEquals(30f, TourRects.corner(b, 60f), 0.001f)
        assertEquals(0f, TourRects.corner(PxRect(0f, 0f, 0f, 0f), 22f), 0.001f)
    }

    @Test
    fun itemKeysCoverTheScreensTheTourScrolls() {
        assertEquals("meals", TourScrollMap.itemKey(TourIds.FOOD_ADD))
        assertEquals("overview", TourScrollMap.itemKey(TourIds.FOOD_MORE))
        assertNull(TourScrollMap.itemKey(TourIds.PILL))
    }

    @Test
    fun unionHoldsEveryPart() {
        val u = TourRects.union(listOf(PxRect(10f, 100f, 200f, 160f), PxRect(20f, 300f, 220f, 600f)))!!
        assertEquals(PxRect(10f, 100f, 220f, 600f), u)
        assertEquals(PxRect(1f, 2f, 3f, 4f), TourRects.union(listOf(PxRect(1f, 2f, 3f, 4f))))
        assertNull(TourRects.union(emptyList()))
    }
}
