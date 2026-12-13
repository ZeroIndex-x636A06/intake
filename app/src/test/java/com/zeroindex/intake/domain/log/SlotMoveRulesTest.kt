package com.zeroindex.intake.domain.log

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import org.junit.Test

class SlotMoveRulesTest {
    @Test fun `no picker offers Drinks`() {
        MealSlot.entries.forEach { from -> assertThat(SlotMoveRules.targets(from)).doesNotContain(MealSlot.DRINKS) }
    }

    @Test fun `food cannot move or copy into Drinks`() {
        MealSlot.MEALS.forEach { assertThat(SlotMoveRules.allowed(it, MealSlot.DRINKS)).isFalse() }
    }

    @Test fun `a drink can change the meal it is with`() {
        assertThat(SlotMoveRules.targets(MealSlot.DRINKS)).containsExactlyElementsIn(MealSlot.MEALS)
        assertThat(SlotMoveRules.allowed(MealSlot.DRINKS, MealSlot.LUNCH)).isTrue()
        assertThat(SlotMoveRules.allowed(MealSlot.LUNCH, MealSlot.DINNER)).isTrue()
    }
}
