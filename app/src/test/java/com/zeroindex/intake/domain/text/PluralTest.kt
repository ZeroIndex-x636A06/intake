package com.zeroindex.intake.domain.text

import org.junit.Assert.assertEquals
import org.junit.Test

class PluralTest {
    @Test fun oneIsSingular() = assertEquals("1 weigh-in", Plural.count(1, "weigh-in"))
    @Test fun zeroAndManyArePlural() {
        assertEquals("0 sets", Plural.count(0, "set"))
        assertEquals("3 sets", Plural.count(3, "set"))
    }
    @Test fun irregular() = assertEquals("2 entries", Plural.count(2, "entry", "entries"))
}
