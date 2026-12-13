package com.zeroindex.intake.domain.training

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WorkoutSlotsTest {
    private data class S(val pe: String?, val ex: String, val idx: Int)

    private val slots = listOf(SlotId("p1", "dead"), SlotId("p2", "dead"), SlotId("p3", "press"))
    private fun group(vararg sets: S) = WorkoutSlots.group(slots, sets.toList(), { it.pe }, { it.ex })

    @Test
    fun `sets of a repeated exercise stay with their own entry`() {
        val g = group(S("p1", "dead", 0), S("p2", "dead", 0), S("p2", "dead", 1))
        assertThat(g[0]).hasSize(1)
        assertThat(g[1]).hasSize(2)
        assertThat(g[2]).isEmpty()
    }

    @Test
    fun `a set that names no entry goes to the first entry of its exercise`() {
        val g = group(S(null, "dead", 0), S(null, "press", 0))
        assertThat(g[0]).hasSize(1)
        assertThat(g[1]).isEmpty()
        assertThat(g[2]).hasSize(1)
    }

    @Test
    fun `a set whose entry is gone falls back to the first entry of its exercise`() {
        val g = group(S("gone", "dead", 0))
        assertThat(g[0]).hasSize(1)
    }

    @Test
    fun `a set of an exercise that is not in the workout belongs nowhere`() {
        assertThat(WorkoutSlots.slotIndex(slots, null, "curl")).isEqualTo(-1)
    }

    @Test
    fun `entry key is the program entry, else the exercise`() {
        assertThat(SlotId("p1", "dead").key).isEqualTo("p1")
        assertThat(SlotId(null, "dead").key).isEqualTo("dead")
    }
}
