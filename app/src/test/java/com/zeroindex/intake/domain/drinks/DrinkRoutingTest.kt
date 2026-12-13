package com.zeroindex.intake.domain.drinks

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.drinks.DrinkRouting.Path
import org.junit.Test

class DrinkRoutingTest {
    @Test
    fun `a food with a drink category takes the drink path`() {
        assertThat(DrinkRouting.pathFor(DrinkCategory.MILK.name)).isEqualTo(Path.DRINK)
        assertThat(DrinkRouting.pathFor(DrinkCategory.WATER.name)).isEqualTo(Path.DRINK)
    }

    @Test
    fun `a food with no category is a plain food`() {
        assertThat(DrinkRouting.pathFor(null)).isEqualTo(Path.FOOD)
        assertThat(DrinkRouting.pathFor("")).isEqualTo(Path.FOOD)
    }
}
