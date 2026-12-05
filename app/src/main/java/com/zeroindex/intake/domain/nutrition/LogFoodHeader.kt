package com.zeroindex.intake.domain.nutrition

import com.zeroindex.intake.domain.time.DateText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * What the top of Log food says about the meal. Opened for a meal the person picked (a meal's add button), the meal is in
 * the title and there is nothing to choose. Opened any other way (the + sheet, Today's Log food, a quick log) the nearest
 * meal is chosen for them: the title stays "Log food" and a quiet line says where it is going, with a way to change it.
 */
object LogFoodHeader {
    data class Header(
        val title: String,
        /** The quiet "Adding to Lunch · Change" line; null when the meal was chosen on the way in. */
        val mealLine: String?,
        /** "For Tue, Dec 1": the quiet line under a chosen meal's title when the day is not today; null otherwise. */
        val dayLine: String? = null,
    ) {
        val showsChange: Boolean get() = mealLine != null
    }

    /**
     * [atMillis] is the time the entry will be logged at; 0 (or a time on today's date) means today and adds no date.
     * On another day the date is named: in the meal line when the clock picked the meal ("Adding to Dinner on Tue, Dec 1"),
     * in [Header.dayLine] when the person chose it ("For Tue, Dec 1").
     */
    fun of(
        mealChosen: Boolean,
        mealLabel: String,
        atMillis: Long = 0L,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): Header {
        val day = dayText(atMillis, today, zone, locale)
        return if (mealChosen) {
            Header("Add to $mealLabel", null, day?.let { "For $it" })
        } else {
            Header("Log food", if (day == null) "Adding to $mealLabel" else "Adding to $mealLabel on $day")
        }
    }

    /** "Tue, Dec 1" style text for a day that is not today, or null for today (and for 0, which means now). */
    fun dayText(
        atMillis: Long,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
    ): String? {
        if (atMillis <= 0L) return null
        val date = Instant.ofEpochMilli(atMillis).atZone(zone).toLocalDate()
        return if (date == today) null else DateText.mediumWithWeekday(date, locale)
    }

    /** The part of the line that opens the meal picker. */
    const val CHANGE = "Change"
}
