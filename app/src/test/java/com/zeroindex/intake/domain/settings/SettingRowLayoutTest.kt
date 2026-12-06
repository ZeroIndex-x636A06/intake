package com.zeroindex.intake.domain.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingRowLayoutTest {
    @Test fun smallControlStaysBeside() = assertFalse(SettingRowLayout.stackControl(rowWidth = 350, controlWidth = 52, gap = 10))

    @Test fun wideControlStacks() = assertTrue(SettingRowLayout.stackControl(rowWidth = 350, controlWidth = 200, gap = 10))

    @Test fun borderlineStacksWhenTextWouldBeUnderShare() {
        assertTrue(SettingRowLayout.stackControl(rowWidth = 100, controlWidth = 31, gap = 10))
        assertFalse(SettingRowLayout.stackControl(rowWidth = 100, controlWidth = 30, gap = 10))
    }

    @Test fun unmeasuredRowDoesNotStack() = assertFalse(SettingRowLayout.stackControl(rowWidth = 0, controlWidth = 50))
}
