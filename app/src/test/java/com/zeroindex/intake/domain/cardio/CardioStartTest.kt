package com.zeroindex.intake.domain.cardio

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardioStartTest {
    private val zone = ZoneId.of("America/Chicago")

    @Test
    fun defaultStartIsThirtyMinutesBeforeNowInTheLocalZone() {
        val now = ZonedDateTime.of(2026, 12, 4, 15, 29, 40, 0, zone).toInstant().toEpochMilli()
        val start = CardioStart.defaultStart(now, zone)
        assertThat(start.hour).isEqualTo(14)
        assertThat(start.minute).isEqualTo(59)
        assertThat(start.toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 4))
    }

    @Test
    fun defaultStartCrossesMidnightBackwards() {
        val now = ZonedDateTime.of(2026, 12, 4, 0, 10, 0, 0, zone).toInstant().toEpochMilli()
        val start = CardioStart.defaultStart(now, zone)
        assertThat(start.toLocalDate()).isEqualTo(LocalDate.of(2026, 12, 3))
        assertThat(start.hour).isEqualTo(23)
        assertThat(start.minute).isEqualTo(40)
    }

    @Test
    fun toMillisUsesTheGivenZoneNotUtc() {
        val ms = CardioStart.toMillis(LocalDate.of(2026, 12, 4), 15, 30, zone)
        assertThat(ms).isEqualTo(ZonedDateTime.of(2026, 12, 4, 15, 30, 0, 0, zone).toInstant().toEpochMilli())
        assertThat(java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.of("UTC")).hour).isEqualTo(21)
    }

    @Test
    fun defaultSessionOfDefaultLengthIsNotInTheFuture() {
        val now = ZonedDateTime.of(2026, 12, 4, 15, 29, 0, 0, zone).toInstant().toEpochMilli()
        val start = CardioStart.defaultStart(now, zone).toInstant().toEpochMilli()
        assertThat(CardioStart.endsInFuture(start, CardioStart.DEFAULT_DURATION_MINUTES * 60L, now)).isFalse()
        assertThat(CardioStart.endsInFuture(start, 3600, now)).isTrue()
    }
}
