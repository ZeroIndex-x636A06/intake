package com.zeroindex.intake.domain.log

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import org.junit.Test
import java.time.LocalTime

class MealClockTest {
    @Test
    fun `boundaries fall on the hour`() {
        assertThat(MealClock.slotForHour(2)).isEqualTo(MealSlot.SNACK)
        assertThat(MealClock.slotForHour(4)).isEqualTo(MealSlot.BREAKFAST)
        assertThat(MealClock.slotForHour(9)).isEqualTo(MealSlot.BREAKFAST)
        assertThat(MealClock.slotForHour(10)).isEqualTo(MealSlot.LUNCH)
        assertThat(MealClock.slotForHour(14)).isEqualTo(MealSlot.LUNCH)
        assertThat(MealClock.slotForHour(15)).isEqualTo(MealSlot.DINNER)
        assertThat(MealClock.slotForHour(20)).isEqualTo(MealSlot.DINNER)
        assertThat(MealClock.slotForHour(21)).isEqualTo(MealSlot.SNACK)
        assertThat(MealClock.slotForHour(23)).isEqualTo(MealSlot.SNACK)
    }

    @Test
    fun `ten fifty one is lunch for every caller`() {
        assertThat(MealClock.slotFor(LocalTime.of(10, 51))).isEqualTo(MealSlot.LUNCH)
    }
}
