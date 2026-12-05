package com.zeroindex.intake.domain.training

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** When a session's sets were done, in words for the muscles card: "today", "yesterday" or "on Nov 19" (Q13-11). */
object SessionDayLabel {
    fun label(startedAt: Long, nowMillis: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val day = Instant.ofEpochMilli(startedAt).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        return when (day) {
            today -> "today"
            today.minusDays(1) -> "yesterday"
            else -> "on " + DateTimeFormatter.ofPattern("MMM d", locale).format(day)
        }
    }
}
