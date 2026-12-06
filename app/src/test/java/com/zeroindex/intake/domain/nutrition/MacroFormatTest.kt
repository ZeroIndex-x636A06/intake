package com.zeroindex.intake.domain.nutrition

import org.junit.Assert.assertEquals
import org.junit.Test

class MacroFormatTest {
    @Test fun wholeGramsLikeTodayRows() {
        assertEquals("1 g", MacroFormat.grams(1.298))
        assertEquals("27 g", MacroFormat.grams(26.9))
        assertEquals("0 g", MacroFormat.grams(0.354))
        assertEquals("2 g", MacroFormat.grams(2.4))
    }

    @Test fun placeholderWhenInvalid() {
        assertEquals("–", MacroFormat.gramsOrPlaceholder(12.0, valid = false))
        assertEquals("12 g", MacroFormat.gramsOrPlaceholder(12.0, valid = true))
    }
}
