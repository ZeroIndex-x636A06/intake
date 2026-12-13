package com.zeroindex.intake.domain.training

import com.google.common.truth.Truth.assertThat
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import org.junit.Test

/** Q13-2 (a set can carry several record kinds) and Q13-11 (the muscles card names the session's day). */
class PassThirteenRecordTextTest {
    @Test fun `a set with several records shows them in one chip`() {
        assertThat(RecordText.setChipLabel(listOf(PrKind.ESTIMATED_MAX, PrKind.HEAVIEST_WEIGHT))).isEqualTo("Weight · Est. max PR")
        assertThat(RecordText.setChipLabel(listOf(PrKind.HEAVIEST_WEIGHT))).isEqualTo("Weight PR")
        assertThat(RecordText.setChipLabel(listOf(PrKind.REP_RECORD, PrKind.ESTIMATED_MAX))).isEqualTo("Est. max · Rep PR")
        assertThat(RecordText.setChipLabel(emptyList())).isNull()
        assertThat(RecordText.setChipLabel(listOf(PrKind.BEST_VOLUME))).isNull()
    }

    private val zone = ZoneId.of("UTC")
    private fun at(m: Int, d: Int, h: Int = 10) = ZonedDateTime.of(2026, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun `the day label says today, yesterday or the date`() {
        val now = at(11, 24, 14)
        assertThat(SessionDayLabel.label(at(11, 24, 8), now, zone, Locale.US)).isEqualTo("today")
        assertThat(SessionDayLabel.label(at(11, 23), now, zone, Locale.US)).isEqualTo("yesterday")
        assertThat(SessionDayLabel.label(at(11, 19), now, zone, Locale.US)).isEqualTo("on Nov 19")
    }
}
