package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MacroSplitRuleTest {
    @Test
    fun `a 2 kcal coffee has no split, a snack does`() {
        assertThat(MacroSplitRule.worthShowing(2.0)).isFalse()
        assertThat(MacroSplitRule.worthShowing(19.9)).isFalse()
        assertThat(MacroSplitRule.worthShowing(20.0)).isTrue()
        assertThat(MacroSplitRule.worthShowing(300.0)).isTrue()
    }
}
