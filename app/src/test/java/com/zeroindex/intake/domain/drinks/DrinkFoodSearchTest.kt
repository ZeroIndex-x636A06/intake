package com.zeroindex.intake.domain.drinks

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.FoodSource
import org.junit.Test

class DrinkFoodSearchTest {

    @Test
    fun userMadeMeansSavedOrTypedByHand() {
        assertThat(DrinkRule.isUserMade(null, FoodSource.MANUAL)).isTrue()
        assertThat(DrinkRule.isUserMade("{}", FoodSource.DATABASE)).isTrue()
        assertThat(DrinkRule.isUserMade(null, FoodSource.SEARCH)).isFalse()
    }

    @Test
    fun logFoodSearchKeepsFoodsAndDrinksAndDrinksSearchKeepsDrinksOnly() {
        assertThat(SearchScope.ALL.keeps(isDrink = true)).isTrue()
        assertThat(SearchScope.ALL.keeps(isDrink = false)).isTrue()
        assertThat(SearchScope.DRINKS.keeps(isDrink = false)).isFalse()
    }
}
