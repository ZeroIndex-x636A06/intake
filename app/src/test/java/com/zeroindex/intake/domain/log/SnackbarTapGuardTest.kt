package com.zeroindex.intake.domain.log

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SnackbarTapGuardTest {
    @Test fun tapsAreAcceptedWhenNoSnackbarWasShown() {
        assertThat(SnackbarTapGuard(600).accept(1_000)).isTrue()
    }

    @Test fun tapsInsideTheWindowAfterASnackbarAreIgnored() {
        val g = SnackbarTapGuard(600)
        g.shown(1_000)
        assertThat(g.accept(1_100)).isFalse()
        assertThat(g.accept(1_599)).isFalse()
    }

    @Test fun tapsAfterTheWindowAreAccepted() {
        val g = SnackbarTapGuard(600)
        g.shown(1_000)
        assertThat(g.accept(1_600)).isTrue()
    }

    @Test fun aNewerSnackbarRestartsTheWindow() {
        val g = SnackbarTapGuard(600)
        g.shown(1_000)
        g.shown(2_000)
        assertThat(g.accept(2_300)).isFalse()
        assertThat(g.accept(2_600)).isTrue()
    }
}
