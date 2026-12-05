package com.zeroindex.intake.domain.cardio

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Start-time arithmetic for the Log cardio form. Everything is in the zone passed in, which is the device zone. */
object CardioStart {
    const val DEFAULT_DURATION_MINUTES = 30

    /** A new session opens ending about now: [nowMillis] minus the default duration, to the minute. */
    fun defaultStart(nowMillis: Long, zone: ZoneId): ZonedDateTime {
        val start = Instant.ofEpochMilli(nowMillis - DEFAULT_DURATION_MINUTES * 60_000L).atZone(zone)
        return start.withSecond(0).withNano(0)
    }

    /** The picked local [date] and 24-hour [hour]:[minute] in [zone], as UTC epoch millis. */
    fun toMillis(date: LocalDate, hour: Int, minute: Int, zone: ZoneId): Long =
        LocalDateTime.of(date, LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))).atZone(zone).toInstant().toEpochMilli()

    /** True when a session starting at [startMillis] and lasting [durationSec] ends more than a minute after [nowMillis]. */
    fun endsInFuture(startMillis: Long, durationSec: Long, nowMillis: Long): Boolean =
        startMillis + durationSec * 1000 > nowMillis + 60_000
}
