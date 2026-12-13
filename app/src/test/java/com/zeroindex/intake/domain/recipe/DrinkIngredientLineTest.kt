package com.zeroindex.intake.domain.recipe

import com.zeroindex.intake.domain.units.VolumeUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class DrinkIngredientLineTest {
    private fun milk(isDrink: Boolean, unit: String? = null, amount: Double? = null) =
        IngredientDraft(key = "k", name = "Milk, whole", grams = 488.0, isDrink = isDrink, enteredUnit = unit, enteredAmount = amount)

    @Test fun drinkReadsInTheVolumeUnit() {
        assertEquals("16.5 fl oz Milk, whole", milk(true).lineIn(VolumeUnit.US_FLUID_OUNCES))
        assertEquals("488 ml Milk, whole", milk(true).lineIn(VolumeUnit.MILLILITRES))
    }

    @Test fun foodStaysInGrams() {
        assertEquals("488 g Milk, whole", milk(false).lineIn(VolumeUnit.US_FLUID_OUNCES))
    }

    @Test fun drinkEnteredInCupsKeepsItsOwnUnit() {
        assertEquals("2 cup Milk, whole", milk(true, "CUP", 2.0).lineIn(VolumeUnit.US_FLUID_OUNCES))
    }
}
