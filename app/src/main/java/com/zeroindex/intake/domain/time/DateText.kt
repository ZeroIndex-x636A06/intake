package com.zeroindex.intake.domain.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The one date style of the app (QA Q6-7): the device locale's medium date, so a screen never mixes
 * "16 Nov 2026", "Nov 16" and "2026-11-16" for the same person. en-GB gives "16 Nov 2026", en-US "Nov 16, 2026".
 * Clock times keep their own formatters; this is for calendar dates only.
 */
object DateText {

    /** "16 Nov 2026" or "Nov 16, 2026", by [locale]. */
    fun medium(date: LocalDate, locale: Locale = Locale.getDefault()): String =
        mediumFormatters.getOrPut(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }.format(date)

    private val mediumFormatters = java.util.concurrent.ConcurrentHashMap<Locale, DateTimeFormatter>()

    /** Builds this locale's formatters (the slow ICU symbol load) so a later call on the main thread is cheap. Call off the main thread. */
    fun prewarm(locale: Locale = Locale.getDefault()) {
        val d = LocalDate.of(2026, 1, 5)
        medium(d, locale)
        mediumWithWeekday(d, locale)
    }

    /** The medium date with the weekday in front: "Mon 16 Nov 2026" or "Mon, Nov 16, 2026". */
    fun mediumWithWeekday(date: LocalDate, locale: Locale = Locale.getDefault()): String {
        return weekdayFormatter(locale).format(date)
    }

    /** DateTimeFormatter is immutable and thread-safe, so one per locale is shared (it was built per call, per day cell). */
    private val weekdayFormatters = java.util.concurrent.ConcurrentHashMap<Locale, DateTimeFormatter>()

    private fun weekdayFormatter(locale: Locale): DateTimeFormatter = weekdayFormatters.getOrPut(locale) {
        val lead = if (dayFirst(locale)) "EEE " else "EEE, "
        DateTimeFormatter.ofPattern(lead + mediumPattern(locale), locale)
    }

    fun medium(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        medium(Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate(), locale)

    fun mediumWithWeekday(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        mediumWithWeekday(Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate(), locale)

    private fun mediumPattern(locale: Locale): String =
        DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.MEDIUM, null, IsoChronology.INSTANCE, locale)

    private fun dayFirst(locale: Locale): Boolean {
        val pattern = mediumPattern(locale)
        val day = pattern.indexOf('d')
        val month = pattern.indexOf('M')
        return day in 0 until (if (month < 0) Int.MAX_VALUE else month)
    }
}
