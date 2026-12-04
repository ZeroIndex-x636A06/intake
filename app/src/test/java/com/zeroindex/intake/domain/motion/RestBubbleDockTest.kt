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

    @Test fun floatingTopLeavesTheMarginUnderTheBubble() {
        assertThat(RestBubbleDock.floatingTop(viewport = 1000, bubbleHeight = 200, margin = 80)).isEqualTo(720)
    }

    @Test fun bubbleDocksFlushBelowTheLastItemAtTheEndOfTheList() {
        // List end: content padding (margin) below the slot, slot as tall as the bubble.
        val viewport = 1000; val bubble = 200; val margin = 80
        val slotTop = viewport - margin - bubble
        assertThat(RestBubbleDock.offset(slotTop, RestBubbleDock.floatingTop(viewport, bubble, margin))).isEqualTo(0)
    }

    @Test fun fallbackFillIsNearlyOpaque() {
        assertThat(RestBubbleDock.FALLBACK_ALPHA).isAtLeast(0.94f)
    }
}
