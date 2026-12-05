package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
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

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 5)
    private fun noon(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun header(chosen: Boolean, at: Long) = LogFoodHeader.of(chosen, "Dinner", at, today, zone, Locale.US)

    @Test
    fun `today with the meal picked by the clock names no day`() {
        val h = header(false, noon(today))
        assertThat(h.mealLine).isEqualTo("Adding to Dinner")
        assertThat(h.dayLine).isNull()
    }

    @Test
    fun `today with a chosen meal names no day`() {
        val h = header(true, noon(today))
        assertThat(h.title).isEqualTo("Add to Dinner")
        assertThat(h.dayLine).isNull()
    }

    @Test
    fun `a past day with the meal picked by the clock is in the meal line`() {
        val h = header(false, noon(LocalDate.of(2026, 12, 1)))
        assertThat(h.title).isEqualTo("Log food")
        assertThat(h.mealLine).isEqualTo("Adding to Dinner on Tue, Dec 1, 2026")
        assertThat(h.dayLine).isNull()
        assertThat(h.showsChange).isTrue()
    }

    @Test
    fun `a past day with a chosen meal gets a quiet day line and no change`() {
        val h = header(true, noon(LocalDate.of(2026, 12, 1)))
        assertThat(h.title).isEqualTo("Add to Dinner")
        assertThat(h.mealLine).isNull()
        assertThat(h.dayLine).isEqualTo("For Tue, Dec 1, 2026")
        assertThat(h.showsChange).isFalse()
    }

    @Test
    fun `zero means now and names no day`() {
        assertThat(header(false, 0L).mealLine).isEqualTo("Adding to Dinner")
        assertThat(header(true, 0L).dayLine).isNull()
        assertThat(LogFoodHeader.dayText(0L, today, zone, Locale.US)).isNull()
    }
}
