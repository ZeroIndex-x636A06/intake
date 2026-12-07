package com.zeroindex.intake.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "time was chosen" flag defaults to false on every log route, and survives the hop from Log food to Food detail. */
class TimeChosenRouteTest {
    @Test fun defaultsToFalse() {
        assertFalse(Route.LogFood().timeChosen)
        assertFalse(Route.FoodDetail("f").timeChosen)
        assertFalse(Route.DrinksForMeal("LUNCH").timeChosen)
    }

    @Test fun forwardedUnchangedFromLogFood() {
        val log = Route.LogFood(slot = "BREAKFAST", atMillis = 1_000L, fromMeal = true, mealChosen = true, timeChosen = true)
        val detail = Route.FoodDetail("f", log.slot, log.atMillis, log.timeChosen)
        val drinks = Route.DrinksForMeal(log.slot!!, log.atMillis, log.timeChosen)
        assertTrue(detail.timeChosen)
        assertTrue(drinks.timeChosen)
        assertEquals(1_000L, detail.atMillis)
    }
}
