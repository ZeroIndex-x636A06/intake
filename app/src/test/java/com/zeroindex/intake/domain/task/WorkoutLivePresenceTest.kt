package com.zeroindex.intake.domain.task

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WorkoutLivePresenceTest {
    @Test
    fun `shown for the whole session, not only during a rest`() {
        assertThat(WorkoutLivePresence.shouldShow("s1", finished = false, endedByGuard = false)).isTrue()
    }

    @Test
    fun `not shown without a session, once finished, or once the guard ended it`() {
        assertThat(WorkoutLivePresence.shouldShow(null, finished = false, endedByGuard = false)).isFalse()
        assertThat(WorkoutLivePresence.shouldShow("s1", finished = true, endedByGuard = false)).isFalse()
        assertThat(WorkoutLivePresence.shouldShow("s1", finished = false, endedByGuard = true)).isFalse()
    }

    @Test
    fun `guard end then begin (undo finish) allows it again`() {
        val guard = WorkoutLiveGuard()
        guard.end("s1")
        assertThat(WorkoutLivePresence.shouldShow("s1", false, guard.isEnded("s1"))).isFalse()
        guard.begin("s1")
        assertThat(WorkoutLivePresence.shouldShow("s1", false, guard.isEnded("s1"))).isTrue()
    }

    @Test
    fun `restore at launch only for the workout in progress and not twice`() {
        assertThat(WorkoutLivePresence.shouldRestoreAtLaunch("s1", endedByGuard = false, alreadyShowing = false)).isTrue()
        assertThat(WorkoutLivePresence.shouldRestoreAtLaunch(null, false, false)).isFalse()
        assertThat(WorkoutLivePresence.shouldRestoreAtLaunch("s1", true, false)).isFalse()
        assertThat(WorkoutLivePresence.shouldRestoreAtLaunch("s1", false, true)).isFalse()
    }

    @Test
    fun `the clock ticks only while a rest runs`() {
        assertThat(WorkoutLivePresence.shouldTick(restRunning = true, remainingSeconds = 30)).isTrue()
        assertThat(WorkoutLivePresence.shouldTick(restRunning = true, remainingSeconds = 0)).isFalse()
        assertThat(WorkoutLivePresence.shouldTick(restRunning = false, remainingSeconds = 30)).isFalse()
    }

    @Test
    fun `a rest ending hands the slot back to the workout while one is shown`() {
        assertThat(WorkoutLivePresence.afterRest(true)).isEqualTo(WorkoutLivePresence.AfterRest.SHOW_WORKOUT)
        assertThat(WorkoutLivePresence.afterRest(false)).isEqualTo(WorkoutLivePresence.AfterRest.STOP)
    }
}
