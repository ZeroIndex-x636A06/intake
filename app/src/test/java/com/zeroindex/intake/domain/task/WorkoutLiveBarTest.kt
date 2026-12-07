package com.zeroindex.intake.domain.task

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.training.RestRules
import com.zeroindex.intake.domain.training.UpNextSet
import org.junit.Test

class WorkoutLiveBarTest {
    @Test fun `set bar has one segment per planned set with the logged ones done`() {
        val bar = WorkoutLiveBar.setBar(EntryProgress(planned = 4, logged = 1))!!
        assertThat(bar.segments.map { it.done }).containsExactly(true, false, false, false).inOrder()
        assertThat(bar.segments.map { it.length }.toSet()).containsExactly(WorkoutLiveBar.SET_UNIT)
        assertThat(bar.max).isEqualTo(40)
        assertThat(bar.progress).isEqualTo(10)
    }

    @Test fun `set bar edge cases`() {
        assertThat(WorkoutLiveBar.setBar(null)).isNull()
        // No plan still shows one segment; extra sets never push past full.
        assertThat(WorkoutLiveBar.setBar(EntryProgress(0, 0))!!.segments).hasSize(1)
        val over = WorkoutLiveBar.setBar(EntryProgress(3, 5))!!
        assertThat(over.segments.all { it.done }).isTrue()
        assertThat(over.progress).isEqualTo(over.max)
        // Too many sets: one undivided piece, still filled in proportion.
        val many = WorkoutLiveBar.setBar(EntryProgress(20, 5))!!
        assertThat(many.segments).hasSize(1)
        assertThat(many.progress.toFloat() / many.max).isWithin(0.001f).of(0.25f)
    }

    @Test fun `rest bar fills as time passes`() {
        val start = WorkoutLiveBar.restBar(90, 90)
        assertThat(start.progress).isEqualTo(0)
        assertThat(start.max).isEqualTo(90)
        assertThat(start.segments).containsExactly(BarSegment(90, false))
        assertThat(WorkoutLiveBar.restBar(30, 90).segments).containsExactly(BarSegment(60, true), BarSegment(30, false)).inOrder()
        assertThat(WorkoutLiveBar.restBar(0, 90).segments).containsExactly(BarSegment(90, true))
        assertThat(WorkoutLiveBar.restBar(45, 90).progress).isEqualTo(45)
        assertThat(WorkoutLiveBar.restFraction(45, 90)).isWithin(0.001f).of(0.5f)
        assertThat(WorkoutLiveBar.restFraction(0, 90)).isEqualTo(1f)
    }

    @Test fun `a 120 s rest fills as it counts down`() {
        assertThat(WorkoutLiveBar.restBar(90, 120).progress).isEqualTo(30)
        assertThat(WorkoutLiveBar.restBar(60, 120).progress).isEqualTo(60)
        assertThat(WorkoutLiveBar.restBar(0, 120).progress).isEqualTo(120)
        assertThat(WorkoutLiveBar.restBar(0, 120).max).isEqualTo(120)
    }

    @Test fun `minus 15 and plus 30 keep the bar inside its total`() {
        val minus = RestRules.adjust(60, 120, -15)!!
        assertThat(WorkoutLiveBar.restBar(minus.remainingSeconds, minus.totalSeconds).progress).isEqualTo(75)
        val plus = RestRules.adjust(60, 120, 30)!!
        assertThat(plus.totalSeconds).isEqualTo(150)
        val bar = WorkoutLiveBar.restBar(plus.remainingSeconds, plus.totalSeconds)
        assertThat(bar.progress).isEqualTo(60)
        assertThat(bar.progress).isAtMost(bar.max)
    }

    @Test fun `rest bar copes with an unknown total and with extra time`() {
        assertThat(WorkoutLiveBar.restBar(30, 0).progress).isEqualTo(0)
        // +30 s on a rest: the caller passes the grown total, so the bar drops back a little instead of overflowing.
        assertThat(WorkoutLiveBar.restFraction(100, 120)).isLessThan(WorkoutLiveBar.restFraction(70, 90))
        assertThat(WorkoutLiveBar.restBar(-5, 60).progress).isEqualTo(60)
        assertThat(WorkoutLiveBar.restBar(0, 0).max).isEqualTo(1)
    }

    @Test fun `exercise label counts from one and hides for a single exercise`() {
        assertThat(WorkoutLiveBar.exerciseLabel(2, 6)).isEqualTo("Exercise 3 of 6")
        assertThat(WorkoutLiveBar.exerciseLabel(9, 6)).isEqualTo("Exercise 6 of 6")
        assertThat(WorkoutLiveBar.exerciseLabel(0, 1)).isNull()
        assertThat(WorkoutLiveBar.exerciseLabel(0, 0)).isNull()
    }

    private fun next(
        name: String = "Bench press", set: Int = 2, kg: Double = 80.0, reps: Int? = 6, bw: Boolean = false, planned: Int = 4,
        id: String = "ex1", pe: String? = "pe1",
    ) = UpNextSet(name, set, kg, reps, bw, planned, id, pe)

    @Test fun `planned set is the next set of the exercise in hand`() {
        val p = WorkoutLiveActions.plannedSet(next(), "Bench press", paused = false, resting = false)!!
        assertThat(p).isEqualTo(PlannedSet("ex1", "pe1", setIndex = 1, weightKg = 80.0, reps = 6))
    }

    @Test fun `planned set is not offered when it could be wrong`() {
        val n = next()
        assertThat(WorkoutLiveActions.plannedSet(null, "Bench press", false, false)).isNull()
        assertThat(WorkoutLiveActions.plannedSet(n, "Squat", false, false)).isNull()
        assertThat(WorkoutLiveActions.plannedSet(n, "Bench press", paused = true, resting = false)).isNull()
        assertThat(WorkoutLiveActions.plannedSet(n, "Bench press", paused = false, resting = true)).isNull()
        assertThat(WorkoutLiveActions.plannedSet(next(reps = null), "Bench press", false, false)).isNull()
        assertThat(WorkoutLiveActions.plannedSet(next(kg = 0.0), "Bench press", false, false)).isNull()
        assertThat(WorkoutLiveActions.plannedSet(next(id = ""), "Bench press", false, false)).isNull()
    }

    @Test fun `bodyweight set logs with no added load`() {
        val p = WorkoutLiveActions.plannedSet(next(name = "Pull-up", kg = 0.0, bw = true, reps = 8), "Pull-up", false, false)!!
        assertThat(p.weightKg).isEqualTo(0.0)
        assertThat(p.reps).isEqualTo(8)
    }

    @Test fun `a stale tap logs nothing`() {
        val now = WorkoutLiveActions.plannedSet(next(set = 3), "Bench press", false, false)
        val old = WorkoutLiveActions.plannedSet(next(set = 2), "Bench press", false, false)!!
        assertThat(WorkoutLiveActions.stillCurrent(old, now)).isFalse()
        assertThat(WorkoutLiveActions.stillCurrent(now!!, now)).isTrue()
        assertThat(WorkoutLiveActions.stillCurrent(old, null)).isFalse()
    }

    @Test fun `advance counts the set and moves the next one on`() {
        val entries = listOf(EntryProgress(4, 1), EntryProgress(3, 0))
        val (after, nextSet) = WorkoutLiveActions.advance(entries, 0, next(set = 2))
        assertThat(after[0].logged).isEqualTo(2)
        assertThat(after[1].logged).isEqualTo(0)
        assertThat(nextSet!!.setNumber).isEqualTo(3)
        // The last set of the exercise: the next one is not known here.
        assertThat(WorkoutLiveActions.advance(entries, 0, next(set = 4)).second).isNull()
    }

    @Test fun `gate lets a set be claimed once until the notification moves on`() {
        val gate = LiveLogGate()
        val a = PlannedSet("e", null, 1, 80.0, 6)
        val b = PlannedSet("e", null, 2, 80.0, 6)
        assertThat(gate.claim(a)).isTrue()
        assertThat(gate.claim(a)).isFalse()
        gate.shown(a)
        assertThat(gate.claim(a)).isFalse()
        gate.shown(b)
        assertThat(gate.claim(a)).isTrue()
    }
}
