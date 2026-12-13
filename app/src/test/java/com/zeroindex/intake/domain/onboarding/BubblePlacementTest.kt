package com.zeroindex.intake.domain.onboarding

import com.zeroindex.intake.domain.onboarding.BubblePlacement.Side
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubblePlacementTest {

    // A 1000 x 2000 screen. The band is the free area: 200 under the top bar, 1800 above the dock.
    private val w = 1000f
    private val bandTop = 200f
    private val bandBottom = 1800f
    private val bw = 600f
    private val bh = 300f
    private val gap = 20f
    private val margin = 32f

    private fun decide(target: PxRect, bubbleHeight: Float = bh) =
        BubblePlacement.decide(target, bandTop, bandBottom, w, bw, bubbleHeight, gap, margin)

    private fun position(spot: BubblePlacement.Spot, bubbleHeight: Float = bh) =
        BubblePlacement.position(spot, w, bw, bubbleHeight, bandTop, bandBottom, gap, margin)

    private fun overlaps(p: PxPoint, target: PxRect, bubbleHeight: Float = bh) =
        p.y < target.bottom && p.y + bubbleHeight > target.top && p.x < target.right && p.x + bw > target.left

    @Test
    fun goesBelowATargetNearTheTop() {
        val t = PxRect(100f, 250f, 900f, 600f)
        val spot = decide(t)
        assertEquals(Side.BELOW, spot.side)
        assertFalse(spot.clipped)
        assertEquals(620f, position(spot).y, 0.01f)
    }

    @Test
    fun goesAboveATargetNearTheBottom() {
        val t = PxRect(100f, 1400f, 900f, 1750f)
        val spot = decide(t)
        assertEquals(Side.ABOVE, spot.side)
        assertEquals(1400f - 20f - 300f, position(spot).y, 0.01f)
    }

    @Test
    fun picksTheLargerFreeSideWhenBothFit() {
        // 700 free above, 1000 free below.
        assertEquals(Side.BELOW, decide(PxRect(100f, 900f, 900f, 1000f)).side)
        // 1000 free above, 500 below.
        assertEquals(Side.ABOVE, decide(PxRect(100f, 1200f, 900f, 1300f)).side)
    }

    @Test
    fun theBubbleNeverOverlapsTheTargetWhenASideFits() {
        for (top in 200..1500 step 50) {
            val t = PxRect(100f, top.toFloat(), 900f, top + 250f)
            val spot = decide(t)
            val p = position(spot)
            assertFalse("top=$top", overlaps(p, spot.visible))
            assertTrue("top=$top", p.y >= bandTop && p.y + bh <= bandBottom)
        }
    }

    @Test
    fun theBubbleIsCentredWithTheSameMarginsWhateverTheTargetX() {
        val expected = (w - bw) / 2f
        listOf(PxRect(0f, 300f, 120f, 400f), PxRect(880f, 300f, 1000f, 400f), PxRect(400f, 300f, 700f, 400f), PxRect(100f, 1500f, 400f, 1600f))
            .forEach { assertEquals(expected, position(decide(it)).x, 0.01f) }
    }

    @Test
    fun aTargetTooTallForEitherSideIsOutlinedDownToWhereTheBubbleStarts() {
        // 1500 tall in a 1600 band: no side has 320 free.
        val t = PxRect(60f, 200f, 940f, 1700f)
        val spot = decide(t)
        assertTrue(spot.clipped)
        assertEquals(Side.BELOW, spot.side)
        assertEquals(t.top, spot.visible.top, 0.01f)
        assertEquals(bandBottom - bh - gap, spot.visible.bottom, 0.01f)
        val p = position(spot)
        assertFalse(overlaps(p, spot.visible))
        assertEquals(bandBottom - bh, p.y, 0.01f)
    }

    @Test
    fun aClippedTargetStartingAboveTheBandIsClippedAtTheBandTop() {
        val spot = decide(PxRect(60f, 100f, 940f, 1900f))
        assertTrue(spot.clipped)
        assertEquals(bandTop, spot.visible.top, 0.01f)
    }

    @Test
    fun aTallNarrowRailGetsTheBubbleBesideIt() {
        val rail = PxRect(24f, 700f, 150f, 1300f)
        val spot = decide(rail)
        assertEquals(Side.RIGHT, spot.side)
        val p = position(spot)
        assertEquals(rail.right + 20f, p.x, 0.01f)
        assertEquals(rail.centerY - 150f, p.y, 0.01f)
        assertFalse(overlaps(p, rail))
    }

    @Test
    fun aRailOnTheRightEdgeGetsTheBubbleOnItsLeft() {
        val rail = PxRect(850f, 700f, 976f, 1300f)
        val wide = BubblePlacement.decide(rail, bandTop, bandBottom, 1600f, 500f, bh, gap, margin)
        assertEquals(Side.RIGHT, wide.side)
        val narrow = BubblePlacement.decide(rail, bandTop, bandBottom, 1000f, 500f, bh, gap, margin)
        assertEquals(Side.LEFT, narrow.side)
        val p = BubblePlacement.position(narrow, 1000f, 500f, bh, bandTop, bandBottom, gap, margin)
        assertTrue(p.x + 500f <= rail.left)
    }

    @Test
    fun theSideComesFromTheSettledSpotNotFromTheBubbleSizeAfterwards() {
        // Decided once from the settled rectangle; a later change of the bubble's height moves it but never flips the side.
        val t = PxRect(100f, 700f, 900f, 1000f)
        val spot = decide(t)
        val small = position(spot, bubbleHeight = 200f)
        val big = position(spot, bubbleHeight = 600f)
        assertEquals(spot.side, Side.BELOW)
        assertEquals(small.x, big.x, 0.01f)
        assertEquals(1020f, small.y, 0.01f)
        assertEquals(1020f, big.y, 0.01f)
    }

    // --- scrollShift ---------------------------------------------------------------------

    @Test
    fun aTargetWithRoomOnASideDoesNotMove() {
        assertEquals(0f, BubblePlacement.scrollShift(PxRect(0f, 300f, 900f, 600f), bandTop, bandBottom, bh, gap), 0.01f)
    }

    @Test
    fun aMidSizeTargetIsCentredWithItsBubbleWhenNeitherSideHasRoom() {
        // 1100 tall, 1600 band: 500 free in all, the 320 the bubble needs fits only if shifted to one side.
        val t = PxRect(0f, 480f, 900f, 1580f)
        val shift = BubblePlacement.scrollShift(t, bandTop, bandBottom, bh, gap)
        val moved = t.copy(top = t.top - shift, bottom = t.bottom - shift)
        val spot = decide(moved)
        assertFalse(spot.clipped)
        assertFalse(overlaps(position(spot), spot.visible))
    }

    @Test
    fun aTargetTooTallForItsBubbleHasItsTopAlignedToTheBand() {
        val shift = BubblePlacement.scrollShift(PxRect(0f, 500f, 900f, 2300f), bandTop, bandBottom, bh, gap)
        assertEquals(300f, shift, 0.01f)
    }

    @Test
    fun aTargetPartlyOffScreenIsBroughtIn() {
        val shift = BubblePlacement.scrollShift(PxRect(0f, 50f, 900f, 350f), bandTop, bandBottom, bh, gap)
        // Moves down (negative), by enough that the bubble fits below it.
        assertTrue(shift < 0f)
    }
}
