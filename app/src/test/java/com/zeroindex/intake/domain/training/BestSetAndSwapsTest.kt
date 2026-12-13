package com.zeroindex.intake.domain.training

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BestSetAndSwapsTest {
    private data class S(val w: Double, val r: Int)
    private fun best(vararg s: S) = BestSet.heaviest(s.toList(), { it.w }, { it.r })

    @Test
    fun `same weight more reps is the best set`() {
        assertThat(best(S(43.09, 5), S(43.09, 8), S(43.09, 8))).isEqualTo(S(43.09, 8))
        assertThat(best(S(43.09, 8), S(43.09, 5))).isEqualTo(S(43.09, 8))
    }

    @Test
    fun `heavier weight still beats more reps`() {
        assertThat(best(S(60.0, 3), S(50.0, 12))).isEqualTo(S(60.0, 3))
    }

    @Test
    fun `nearly equal weights tie on reps and empty is null`() {
        assertThat(best(S(43.090, 5), S(43.094, 8))).isEqualTo(S(43.094, 8))
        assertThat(best()).isNull()
    }

    private val slots = listOf(SlotId("p1", "dead"), SlotId("p2", "press"), SlotId("p3", "row"))

    @Test
    fun `a swap is replayed onto the entry it replaced`() {
        val out = SessionSwaps.collapse(slots, listOf(SlotSwap("p2", "squat")))
        assertThat(out).containsExactly(1, "squat")
    }

    @Test
    fun `a swap of a swap collapses to the last exercise`() {
        val out = SessionSwaps.collapse(slots, listOf(SlotSwap("p2", "squat"), SlotSwap("squat", "lunge")))
        assertThat(out).containsExactly(1, "lunge")
    }

    @Test
    fun `swaps for missing entries or exercises already present are skipped`() {
        val out = SessionSwaps.collapse(slots, listOf(SlotSwap("gone", "squat"), SlotSwap("p1", "row")))
        assertThat(out).isEmpty()
    }

    @Test
    fun `swaps survive encode and decode`() {
        val swaps = listOf(SlotSwap("p2", "squat"), SlotSwap("squat", "lunge"))
        assertThat(SessionSwaps.decode(SessionSwaps.encode(swaps))).isEqualTo(swaps)
        assertThat(SessionSwaps.decode(null)).isEmpty()
        assertThat(SessionSwaps.decode("junk")).isEmpty()
    }
}
