package com.zeroindex.intake.domain.hydration

import org.junit.Assert.assertEquals
import org.junit.Test

class WaterRowsTest {
    private fun e(id: String, at: Long, ml: Double, type: DrinkType, foodId: String?, name: String?) = WaterEntry(id, at, ml, type, foodId, name)

    @Test fun oatMilkAndWholeMilkAreSeparateRowsEvenWithTheSameTypeAndSize() {
        val rows = WaterRows.group(
            listOf(
                e("a", 1, 240.0, DrinkType.MILK, "oat", "Oat milk, unsweetened"),
                e("b", 2, 240.0, DrinkType.MILK, "whole", "Milk, whole"),
            ),
        )
        assertEquals(listOf("Oat milk, unsweetened", "Milk, whole"), rows.map { it.label })
        assertEquals(listOf(1, 1), rows.map { it.count })
    }

    @Test fun sameFoodAndSizeGroupsAndNewestIsTheLatest() {
        val rows = WaterRows.group(
            listOf(
                e("a", 1, 240.0, DrinkType.MILK, "oat", "Oat milk, unsweetened"),
                e("c", 3, 240.0, DrinkType.MILK, "oat", "Oat milk, unsweetened"),
                e("b", 2, 240.0, DrinkType.MILK, "whole", "Milk, whole"),
            ),
        )
        assertEquals(2, rows.size)
        val oat = rows.first { it.label.startsWith("Oat") }
        assertEquals(2, oat.count)
        assertEquals("c", oat.newestId)
    }

    @Test fun differentSizesOfOneFoodAreSeparateRows() {
        val rows = WaterRows.group(listOf(e("a", 1, 240.0, DrinkType.TEA, "t", "Tea"), e("b", 2, 500.0, DrinkType.TEA, "t", "Tea")))
        assertEquals(2, rows.size)
    }

    @Test fun entriesWithoutAFoodGroupByTypeAndUseTheTypeLabel() {
        val rows = WaterRows.group(
            listOf(e("a", 1, 250.0, DrinkType.WATER, null, null), e("b", 2, 250.0, DrinkType.WATER, null, null), e("c", 3, 250.0, DrinkType.TEA, null, null)),
        )
        assertEquals(2, rows.size)
        assertEquals(DrinkType.WATER.label, rows[0].label)
        assertEquals(2, rows[0].count)
    }

    @Test fun overrideNoteIsNotPartOfTheLabelButDoesNotSplitTheGroup() {
        val rows = WaterRows.group(
            listOf(
                e("a", 1, 240.0, DrinkType.MILK, "w", "Milk, whole (Logged despite: dairy)"),
                e("b", 2, 240.0, DrinkType.MILK, "w", "Milk, whole"),
            ),
        )
        assertEquals(1, rows.size)
        assertEquals("Milk, whole", rows[0].label)
    }

    @Test fun removedTextNamesTheDrinkAndTheTotalChange() {
        assertEquals("Removed 8.1 fl oz Oat milk", WaterRows.removedText("Oat milk", "8.1 fl oz", "8.1 fl oz"))
        assertEquals("Removed 8.1 fl oz Milk, whole (water total -12.2 fl oz)", WaterRows.removedText("Milk, whole", "8.1 fl oz", "12.2 fl oz"))
    }

    @Test fun rowsThatHydrateDifferentlyShowWhatTheyCountAsAndSumToTheTotal() {
        val fl = com.zeroindex.intake.domain.units.VolumeUnit.US_FLUID_OUNCES
        val rows = WaterRows.group(
            listOf(
                WaterEntry("a", 1, 240.0, DrinkType.WATER, null, null),
                WaterEntry("b", 2, 240.0, DrinkType.MILK, "whole", "Milk, whole", 1.5),
            ),
        )
        assertEquals(null, WaterRows.countsAsText(rows[0], fl))
        assertEquals("counts as 12.2", WaterRows.countsAsText(rows[1], fl))
        assertEquals(600.0, rows.sumOf { it.effectiveMl }, 1e-9)
    }

    @Test fun sameDrinkWithDifferentFrozenFactorsStaysInSeparateRows() {
        val rows = WaterRows.group(
            listOf(
                WaterEntry("a", 1, 240.0, DrinkType.MILK, "whole", "Milk, whole", 1.5),
                WaterEntry("b", 2, 240.0, DrinkType.MILK, "whole", "Milk, whole", 1.0),
            ),
        )
        assertEquals(2, rows.size)
    }
}
