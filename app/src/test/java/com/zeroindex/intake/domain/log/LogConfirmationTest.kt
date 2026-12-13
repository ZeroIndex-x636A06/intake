package com.zeroindex.intake.domain.log

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LogConfirmationTest {
    @Test
    fun `the message names what was logged`() {
        assertThat(LogConfirmation.text("Coffee, black")).isEqualTo("Logged Coffee, black")
        assertThat(LogConfirmation.text("  Banana ")).isEqualTo("Logged Banana")
        assertThat(LogConfirmation.text("")).isEqualTo("Logged entry")
        assertThat(LogConfirmation.UNDO).isEqualTo("Undo")
    }

    @Test
    fun `a meal is named when there is one`() {
        assertThat(LogConfirmation.text("Oats", "Lunch")).isEqualTo("Logged Oats to Lunch")
        assertThat(LogConfirmation.text("Oats", " ")).isEqualTo("Logged Oats")
    }
}
