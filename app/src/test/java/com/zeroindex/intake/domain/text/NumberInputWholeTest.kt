package com.zeroindex.intake.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberInputWholeTest {
    @Test fun commaTextIsKeptSoThePersonSeesIt() {
        assertEquals("1,", NumberInput.wholeEdit("1", "1,"))
        assertEquals("1,5", NumberInput.wholeEdit("1,", "1,5"))
    }

    @Test fun pointTextIsKept() {
        assertEquals("6.5", NumberInput.wholeEdit("6.", "6.5"))
    }

    @Test fun decimalLookingTextIsAnErrorAndParsesToNothing() {
        for (t in listOf("1,5", "6.5", "5.", "1,")) {
            assertTrue(t, NumberInput.wholeError(t))
            assertNull(t, NumberInput.parseWhole(t))
        }
    }

    @Test fun errorGoesWhenTheSeparatorIsDeleted() {
        assertFalse(NumberInput.wholeError("15"))
        assertEquals(15, NumberInput.parseWhole("15"))
    }

    @Test fun digitsPass() {
        assertEquals("12", NumberInput.wholeEdit("1", "12"))
        assertEquals(12, NumberInput.parseWhole("12"))
        assertNull(NumberInput.parseWhole(""))
        assertFalse(NumberInput.wholeError(""))
    }

    @Test fun otherCharactersAndSecondSeparatorsAreRefused() {
        assertEquals("1", NumberInput.wholeEdit("1", "1a"))
        assertEquals("1,5", NumberInput.wholeEdit("1,5", "1,5,"))
        assertEquals("1", NumberInput.wholeEdit("1", "-1"))
    }

    @Test fun tooManyDigitsAreRefusedButASeparatorIsNotCounted() {
        assertEquals("123", NumberInput.wholeEdit("123", "1234", 3))
        assertEquals("12,", NumberInput.wholeEdit("12", "12,", 2))
    }
}
