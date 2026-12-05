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
}
