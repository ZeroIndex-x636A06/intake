package com.zeroindex.intake.domain.task

/** Sets planned and logged for one entry of the workout (the entry, not the exercise: the same exercise can appear twice). */
data class EntryProgress(val planned: Int, val logged: Int)

/**
 * The words and numbers of the workout's live update: a bar with one segment per entry (as long as its sets), the line
 * "Set 3 of 4", the chip text, and the rest countdown. The notification updates on state changes only; the elapsed time and
 * the rest countdown tick on their own through the notification's chronometer, so nothing posts every second.
 */
object WorkoutLiveText {
    /** One segment per entry, as long as its planned sets (at least 1, so an empty entry still shows). */
    fun segments(entries: List<EntryProgress>): List<Int> = entries.map { it.planned.coerceAtLeast(1) }

    /** Sets done across the workout, never more than planned for an entry (extra sets do not push the bar past full). */
    fun progress(entries: List<EntryProgress>): Int = entries.sumOf { it.logged.coerceIn(0, it.planned.coerceAtLeast(1)) }

    fun max(entries: List<EntryProgress>): Int = segments(entries).sum()

    /** "Set 3 of 4" for the entry in hand; the set being done is the one after the sets logged. */
    fun setLine(entry: EntryProgress): String {
        val planned = entry.planned.coerceAtLeast(1)
        return "Set ${(entry.logged + 1).coerceAtMost(planned)} of $planned"
    }

    /** "1:12" for [seconds] (a minute and more as m:ss, hours as h:mm:ss). */
    fun clock(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s % 60) else "%d:%02d".format(m, s % 60)
    }

    /** The chip: "Rest 1:12" while resting, else "3/8" sets. Short enough for a status-bar chip. */
    fun chip(restSecondsLeft: Int?, entries: List<EntryProgress>): String =
        if (restSecondsLeft != null && restSecondsLeft > 0) "Rest ${clock(restSecondsLeft)}" else "${progress(entries)}/${max(entries)}"

    /** The wall-clock time a rest that has [remainingSeconds] left ends at: what the countdown chronometer counts to. */
    fun restEndsAt(nowMs: Long, remainingSeconds: Int): Long = nowMs + remainingSeconds.coerceAtLeast(0) * 1000L

    /** The time a running elapsed chronometer counts from: the start, moved on by the time spent paused. */
    fun elapsedBase(startedAtMs: Long, pausedMs: Long): Long = startedAtMs + pausedMs.coerceAtLeast(0)

    /** The line under the title: the exercise and its set, or the rest with what comes next. */
    fun text(exercise: String?, entry: EntryProgress?, resting: Boolean, restSecondsLeft: Int?): String = when {
        resting && restSecondsLeft != null && restSecondsLeft > 0 ->
            "Rest" + (exercise?.let { " · next $it" }.orEmpty())
        exercise == null -> "Workout in progress"
        entry == null -> exercise
        else -> "$exercise · ${setLine(entry)}"
    }
}
