package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LogFoodHeaderTest {
    @Test
    fun `a meal that was chosen is in the title and has no selector line`() {
        val h = LogFoodHeader.of(mealChosen = true, mealLabel = "Lunch")
        assertThat(h.title).isEqualTo("Add to Lunch")
        assertThat(h.mealLine).isNull()
        assertThat(h.showsChange).isFalse()
    }

    @Test
    fun `a meal picked for the person shows a quiet line with a way to change it`() {
        val h = LogFoodHeader.of(mealChosen = false, mealLabel = "Lunch")
        assertThat(h.title).isEqualTo("Log food")
        assertThat(h.mealLine).isEqualTo("Adding to Lunch")
        assertThat(h.showsChange).isTrue()
    }
}
