package com.zeroindex.intake.domain.display

import org.junit.Test
import org.junit.Assert.assertEquals

class RefreshRatePolicyTest {
    private val modes = listOf(
        DisplayModeInfo(1, 1080, 2340, 60f),
        DisplayModeInfo(2, 1080, 2340, 120f),
        DisplayModeInfo(3, 1440, 3120, 60f),
        DisplayModeInfo(4, 1440, 3120, 120f),
        DisplayModeInfo(5, 1080, 2340, 90f),
    )

    @Test fun picksHighestRateAtTheSameResolution() = assertEquals(2, RefreshRatePolicy.choose(modes, 1, false))
    @Test fun keepsTheCurrentResolution() = assertEquals(4, RefreshRatePolicy.choose(modes, 3, false))
    @Test fun batterySaverMeansDefault() = assertEquals(0, RefreshRatePolicy.choose(modes, 1, true))
    @Test fun alreadyAtTheTopMeansDefault() = assertEquals(0, RefreshRatePolicy.choose(modes, 2, false))
    @Test fun unknownCurrentModeMeansDefault() = assertEquals(0, RefreshRatePolicy.choose(modes, 99, false))
    @Test fun emptyListMeansDefault() = assertEquals(0, RefreshRatePolicy.choose(emptyList(), 1, false))
}
