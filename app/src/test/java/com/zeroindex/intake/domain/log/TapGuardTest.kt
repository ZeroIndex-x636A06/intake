package com.zeroindex.intake.domain.log

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TapGuardTest {
    @Test fun secondTapOnSameKeyInsideWindowIsDropped() {
        val g = TapGuard(800)
        assertThat(g.accept("a", 1_000)).isTrue()
        assertThat(g.accept("a", 1_200)).isFalse()
    }

    @Test fun otherKeyOrLaterTapIsAccepted() {
        val g = TapGuard(800)
        assertThat(g.accept("a", 1_000)).isTrue()
        assertThat(g.accept("b", 1_100)).isTrue()
        assertThat(g.accept("b", 2_000)).isTrue()
    }

    @Test fun windowRestartsWhenTheWriteFinishes() {
        val g = TapGuard(1_000)
        assertThat(g.accept("a", 1_000)).isTrue()
        // The write took 1.5 s on a slow phone; the queued second tap is handled right after it.
        g.finished("a", 2_500)
        assertThat(g.accept("a", 2_600)).isFalse()
        assertThat(g.accept("a", 3_600)).isTrue()
    }

    @Test fun finishedForAnotherKeyChangesNothing() {
        val g = TapGuard(1_000)
        assertThat(g.accept("a", 1_000)).isTrue()
        g.finished("b", 5_000)
        assertThat(g.accept("a", 2_100)).isTrue()
    }
}
