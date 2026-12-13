package com.zeroindex.intake.domain.nutrition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuantityLimitsTest {
    @Test fun acceptsTheRange() {
        assertNull(QuantityLimits.gramsProblem(0.5))
        assertNull(QuantityLimits.gramsProblem(118.0))
        assertNull(QuantityLimits.gramsProblem(5000.0))
    }

    @Test fun rejectsZeroNegativeAndOver() {
        assertEquals("Enter more than 0", QuantityLimits.gramsProblem(0.0))
        assertEquals("Enter more than 0", QuantityLimits.gramsProblem(-3.0))
        assertEquals("Up to 5,000 g per entry", QuantityLimits.gramsProblem(5000.01))
        assertEquals("Up to 5,000 g per entry", QuantityLimits.gramsProblem(99_999_999.0))
        assertEquals("Up to 5,000 ml per entry", QuantityLimits.gramsProblem(6000.0, isDrink = true))
        assertEquals(
            "Up to 169 fl oz per entry",
            QuantityLimits.gramsProblem(6000.0, isDrink = true, volume = com.zeroindex.intake.domain.units.VolumeUnit.US_FLUID_OUNCES),
        )
    }

    @Test fun rejectsNonNumbers() {
        assertEquals("Enter a number", QuantityLimits.gramsProblem(null))
        assertEquals("Enter a number", QuantityLimits.gramsProblem(Double.NaN))
        assertEquals("Enter a number", QuantityLimits.gramsProblem(Double.POSITIVE_INFINITY))
        assertEquals("Enter a number", QuantityLimits.gramsProblem(""))
        assertEquals("Enter a number", QuantityLimits.gramsProblem("abc"))
    }

    @Test fun textAcceptsCommaDecimal() {
        assertNull(QuantityLimits.gramsProblem("12,5"))
        assertEquals("Up to 5,000 g per entry", QuantityLimits.gramsProblem("99999999"))
    }

    @Test fun recipeServings() {
        assertNull(QuantityLimits.recipeServingsProblem("4"))
        assertEquals("Enter at least 1", QuantityLimits.recipeServingsProblem("0"))
        assertEquals("Up to 100 servings", QuantityLimits.recipeServingsProblem("101"))
        assertEquals("Enter a number", QuantityLimits.recipeServingsProblem(""))
    }

    @Test fun amountProblemJudgesTheGramsAnyUnitWorksOutTo() {
        assertNull(QuantityLimits.amountProblem("", null))
        assertNull(QuantityLimits.amountProblem("100", 100.0))
        assertEquals("Up to 5,000 g per entry", QuantityLimits.amountProblem("100738087", 100738087.0))
        assertEquals("Enter more than 0", QuantityLimits.amountProblem("0", 0.0))
        assertEquals("Enter a number", QuantityLimits.amountProblem(".", null))
    }

    @Test fun commaTypedAmountKeepsItsDecimal() {
        // "99,5" is 99.5 g, never 995 g.
        assertNull(QuantityLimits.gramsProblem("99,5"))
        assertEquals(99.5, com.zeroindex.intake.domain.text.NumberInput.parse("99,5")!!, 0.0)
    }
}
