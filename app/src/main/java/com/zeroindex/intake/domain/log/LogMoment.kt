package com.zeroindex.intake.domain.log

import java.time.Instant
import java.time.ZoneId

/**
 * The time a log is stamped with. A screen that opens a log flow hands over the moment it was opened (or noon of a past
 * day being filled in). A log made for today must be stamped when the person confirms it, not when the screen opened, so
 * that entry order and the "logged at" time are true. A past day keeps its own time, and so does a time the person chose
 * on purpose (the Meal screen's "Time for new entries"). Pure Kotlin.
 */
object LogMoment {
    /**
     * @param requested the time the flow carried; 0 or less means "now".
     * @param chosen true when the person picked [requested] themselves; it is then returned unchanged, today or not.
     * @param now the moment of saving.
     * @return [requested] when it was chosen; [now] when nothing was requested or the request falls on today's date (local, in [zone]); otherwise [requested].
     */
    fun resolve(requested: Long, chosen: Boolean, now: Long, zone: ZoneId): Long {
        if (requested <= 0L) return now
        if (chosen) return requested
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = Instant.ofEpochMilli(requested).atZone(zone).toLocalDate()
        return if (day == today) now else requested
    }
}
