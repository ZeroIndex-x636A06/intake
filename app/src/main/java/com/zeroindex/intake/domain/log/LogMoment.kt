package com.zeroindex.intake.domain.log

import java.time.Instant
import java.time.ZoneId

/**
 * The time a log is stamped with. A screen that opens a log flow hands over the moment it was opened (or noon of a past
 * day being filled in). A log made for today must be stamped when the person confirms it, not when the screen opened, so
 * that entry order and the "logged at" time are true. A past day keeps its own time. Pure Kotlin.
 */
object LogMoment {
    /**
     * @param requested the time the flow carried; 0 or less means "now".
     * @param now the moment of saving.
     * @return [now] when nothing was requested or the request falls on today's date (local, in [zone]); otherwise [requested].
     */
    fun resolve(requested: Long, now: Long, zone: ZoneId): Long {
        if (requested <= 0L) return now
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(requested).atZone(zone).toLocalDate()
        return if (day == today) now else requested
    }
}
