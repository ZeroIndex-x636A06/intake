package com.zeroindex.intake.domain.task

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CookTimerLiveTest {
    private val pasta = CookTimerLine("a", "Pasta", remainingSeconds = 272, totalSeconds = 600)
    private val sauce = CookTimerLine("b", "Sauce", remainingSeconds = 90, totalSeconds = 300)

    @Test fun `nothing running has no chip text and no bar`() {
        assertThat(CookTimerLive.shortCriticalText(emptyList())).isNull()
        assertThat(CookTimerLive.bar(emptyList())).isNull()
        assertThat(CookTimerLive.title(emptyList())).isEqualTo("Cook timers")
    }

    @Test fun `one timer leads with its label and clock`() {
        assertThat(CookTimerLive.title(listOf(pasta))).isEqualTo("Pasta · 4:32")
        assertThat(CookTimerLive.text(listOf(pasta))).isEqualTo("Counting down")
        assertThat(CookTimerLive.shortCriticalText(listOf(pasta))).isEqualTo("4:32")
    }

    @Test fun `several timers are summarised soonest first`() {
        val lines = listOf(pasta, sauce)
        assertThat(CookTimerLive.ordered(lines).map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(CookTimerLive.title(lines)).isEqualTo("2 cook timers · next 1:30")
        assertThat(CookTimerLive.text(lines)).isEqualTo("Sauce 1:30 · Pasta 4:32")
        assertThat(CookTimerLive.shortCriticalText(lines)).isEqualTo("1:30")
    }

    @Test fun `the bar fills as the soonest timer runs`() {
        val bar = CookTimerLive.bar(listOf(pasta, sauce))!!
        assertThat(bar.max).isEqualTo(300)
        assertThat(bar.progress).isEqualTo(210)
    }

    @Test fun `done title names the timer`() {
        assertThat(CookTimerLive.doneTitle("Pasta")).isEqualTo("Pasta is done")
    }
}
