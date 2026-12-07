package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MealBarTest {

    @Test
    fun `the line names the meal, the item count and the energy`() {
        assertThat(MealBar.line("Lunch", 2, 820)).isEqualTo("Lunch · 2 items · 820 kcal")
        assertThat(MealBar.line("Lunch", 1, 410)).isEqualTo("Lunch · 1 item · 410 kcal")
    }

    @Test
    fun `an empty meal says so`() {
        assertThat(MealBar.line("Snacks", 0, 0)).isEqualTo("Snacks · nothing yet")
    }

    @Test
    fun `the added line keeps short names and cuts long ones`() {
        assertThat(MealBar.added("Banana")).isEqualTo("Added Banana")
        val cut = MealBar.added("A very long product name that goes on and on", maxChars = 20)
        assertThat(cut).startsWith("Added A very long")
        assertThat(cut).endsWith("…")
        assertThat(cut.length).isAtMost("Added ".length + 20)
    }
}
