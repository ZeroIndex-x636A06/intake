package com.zeroindex.intake.domain.log

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class LogMomentTest {
    private val zone = ZoneId.of("America/New_York")
    private fun ms(y: Int, m: Int, d: Int, h: Int, min: Int, s: Int = 0) =
        LocalDateTime.of(y, m, d, h, min, s).atZone(zone).toInstant().toEpochMilli()

    @Test fun todayUsesTheMomentOfSavingNotTheMomentTheScreenOpened() {
        val opened = ms(2026, 12, 6, 9, 0, 0)
        val saved = opened + 150_000
        assertEquals(saved, LogMoment.resolve(opened, false, saved, zone))
    }

    @Test fun nothingRequestedIsNow() {
        assertEquals(5_000L, LogMoment.resolve(0L, false, 5_000L, zone))
    }

    @Test fun aBackdatedDayKeepsItsNoon() {
        val noonYesterday = ms(2026, 12, 5, 12, 0)
        val now = ms(2026, 12, 6, 9, 5)
        assertEquals(noonYesterday, LogMoment.resolve(noonYesterday, false, now, zone))
    }

    @Test fun usesTheLocalDateNotUtc() {
        // 23:50 local on the 6th is already the 7th in UTC; the request and now are both local "today".
        val opened = ms(2026, 12, 6, 23, 50)
        val saved = ms(2026, 12, 6, 23, 55)
        assertEquals(saved, LogMoment.resolve(opened, false, saved, zone))
    }

    @Test fun aChosenEarlierTimeTodayIsKept() {
        val chosen = ms(2026, 12, 6, 7, 30)
        assertEquals(chosen, LogMoment.resolve(chosen, true, ms(2026, 12, 6, 9, 5), zone))
    }

    @Test fun aChosenLaterTimeTodayIsKept() {
        val chosen = ms(2026, 12, 6, 18, 45)
        assertEquals(chosen, LogMoment.resolve(chosen, true, ms(2026, 12, 6, 9, 5), zone))
    }

    @Test fun aChosenTimeOnAPastDayIsKept() {
        val chosen = ms(2026, 12, 5, 7, 30)
        assertEquals(chosen, LogMoment.resolve(chosen, true, ms(2026, 12, 6, 9, 5), zone))
    }

    @Test fun nothingRequestedIsStillNowEvenWhenFlaggedChosen() {
        assertEquals(5_000L, LogMoment.resolve(0L, true, 5_000L, zone))
    }
}
