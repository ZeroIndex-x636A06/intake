package com.zeroindex.intake.domain.hydration

import org.junit.Assert.assertEquals
import org.junit.Test

class WaterQuickAddTest {
    @Test fun firstWaterPresetWins() = assertEquals(250.0, WaterQuickAdd.defaultMl(listOf(250.0, 500.0)), 0.0)
    @Test fun noPresetsFallsBackToEightOunces() = assertEquals(236.59, WaterQuickAdd.defaultMl(emptyList()), 0.01)
    @Test fun nonPositiveSkipped() = assertEquals(500.0, WaterQuickAdd.defaultMl(listOf(0.0, -5.0, 500.0)), 0.0)
}
