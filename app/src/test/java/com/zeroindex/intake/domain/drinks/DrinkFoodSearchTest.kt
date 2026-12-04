package com.zeroindex.intake.domain.drinks

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.FoodSource
import org.junit.Test

class DrinkFoodSearchTest {

    @Test
    fun aFoodIsAlwaysInFoodSearch() {
        assertThat(DrinkRule.inFoodSearch(null, null, FoodSource.MANUAL)).isTrue()
        assertThat(DrinkRule.inFoodSearch(null, null, FoodSource.DATABASE)).isTrue()
    }

    @Test
    fun aDrinkTypedInByHandIsFoundByFoodSearch() {
        // "Silk almondmilk creamer", made in My Foods and Drinks.
        assertThat(DrinkRule.inFoodSearch(DrinkCategory.MILK.name, null, FoodSource.MANUAL)).isTrue()
    }

    @Test
    fun aSavedMyDrinkIsFoundByFoodSearch() {
        assertThat(DrinkRule.inFoodSearch(DrinkCategory.COFFEE.name, "{\"baseFoodId\":\"f1\"}", FoodSource.DATABASE)).isTrue()
    }

    @Test
    fun aDrinkFromADatabaseStaysInTheDrinksList() {
        assertThat(DrinkRule.inFoodSearch(DrinkCategory.SODA.name, null, FoodSource.OPEN_FOOD_FACTS)).isFalse()
        assertThat(DrinkRule.inFoodSearch(DrinkCategory.WATER.name, null, FoodSource.DATABASE)).isFalse()
        assertThat(DrinkRule.inFoodSearch(DrinkCategory.COFFEE.name, null, FoodSource.BARCODE)).isFalse()
    }

    @Test
    fun userMadeMeansSavedOrTypedByHand() {
        assertThat(DrinkRule.isUserMade(null, FoodSource.MANUAL)).isTrue()
        assertThat(DrinkRule.isUserMade("{}", FoodSource.DATABASE)).isTrue()
        assertThat(DrinkRule.isUserMade(null, FoodSource.SEARCH)).isFalse()
    }
}
