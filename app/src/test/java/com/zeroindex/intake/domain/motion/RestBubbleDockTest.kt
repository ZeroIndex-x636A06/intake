package com.zeroindex.intake.domain.motion

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RestBubbleDockTest {
    @Test fun floatsWhileTheEndSlotIsBelowTheFloatingPlace() {
        assertThat(RestBubbleDock.offset(slotTop = 900, floatingTop = 700)).isEqualTo(0)
        assertThat(RestBubbleDock.offset(slotTop = 700, floatingTop = 700)).isEqualTo(0)
    }

    @Test fun followsTheSlotOnceItIsHigher() {
        assertThat(RestBubbleDock.offset(slotTop = 500, floatingTop = 700)).isEqualTo(-200)
    }

    @Test fun isContinuousAcrossTheSwitch() {
        assertThat(RestBubbleDock.offset(699, 700) - RestBubbleDock.offset(701, 700)).isEqualTo(-1)
    }
}
