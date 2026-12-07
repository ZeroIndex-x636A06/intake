package com.zeroindex.intake.domain.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NumberInputWholeTest {
    @Test fun commaIsRefusedAndFlagged() {
        val r = NumberInput.whole("1", "1,")
        assertEquals("1", r.text)
        assertTrue(r.separatorRefused)
    }

    @Test fun pointIsRefusedAndFlagged() {
        val r = NumberInput.whole("6", "6.")
        assertEquals("6", r.text)
        assertTrue(r.separatorRefused)
    }

    @Test fun digitsPassUnflagged() {
        val r = NumberInput.whole("1", "12")
        assertEquals("12", r.text)
        assertFalse(r.separatorRefused)
    }

    @Test fun lettersAreRefusedWithoutTheSeparatorFlag() {
        val r = NumberInput.whole("1", "1a")
        assertEquals("1", r.text)
        assertFalse(r.separatorRefused)
    }

    @Test fun tooLongIsNotASeparatorRefusal() {
        assertFalse(NumberInput.whole("123", "123.", 3).separatorRefused)
    }
}
