package com.zeroindex.intake.domain.task

import com.zeroindex.intake.domain.training.UpNextSet
import com.zeroindex.intake.domain.units.WeightText
import com.zeroindex.intake.domain.units.WeightUnit

/** Sets planned and logged for one entry of the workout (the entry, not the exercise: the same exercise can appear twice). */
data class EntryProgress(val planned: Int, val logged: Int)

/**
 * The words and numbers of the workout's live update: one plain progress bar (sets done of sets planned), a title and ONE
 * text line, the chip text, and the rest clock.
 *
 * No system chronometer is used. Samsung's One UI draws it glued onto the end of the title, so the rest countdown is written
 * into the title ("Rest · 1:26") and the service posts the notification once a second, only while a rest runs.
 */
object WorkoutLiveText {
    /** A non-breaking space: keeps "38.5 lb" and "× 6" from being split over two lines. */
    const val NBSP = "\u00A0"

    /** Sets planned for the whole workout (an entry with none still counts as one, so it shows). */
    fun max(entries: List<EntryProgress>): Int = entries.sumOf { it.planned.coerceAtLeast(1) }

    /** Sets done across the workout, never more than planned for an entry (extra sets do not push the bar past full). */
    fun progress(entries: List<EntryProgress>): Int = entries.sumOf { it.logged.coerceIn(0, it.planned.coerceAtLeast(1)) }

    /** "Set 3 of 4" for the entry in hand; the set being done is the one after the sets logged. */
    fun setLine(entry: EntryProgress): String {
        val planned = entry.planned.coerceAtLeast(1)
        return "Set ${(entry.logged + 1).coerceAtMost(planned)} of $planned"
    }

    /** "1:12" for [seconds] (a minute and more as m:ss, hours as h:mm:ss). Never "01:12". */
    fun clock(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        val h = s / 3600
        val m = s % 3600 / 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s % 60) else "%d:%02d".format(m, s % 60)
    }

    /** A title and the one line under it. They never repeat each other: see [of]. */
    data class LiveLines(val title: String, val text: String) {
        companion object {
            /** A text that repeats the title (or is empty) is replaced by [fallback]. */
            fun of(title: String, text: String, fallback: String = "In progress"): LiveLines {
                val t = if (text.isBlank() || text.trim().equals(title.trim(), ignoreCase = true)) fallback else text
                return LiveLines(title, t)
            }
        }
    }

    /** "100 kg" in [unit] (its space non-breaking), "BW" for a bodyweight exercise with nothing added, "+10 kg" with a load, or null. */
    fun loadText(weightKg: Double, bodyweight: Boolean, unit: WeightUnit): String? = when {
        bodyweight && weightKg <= 0.0 -> "BW"
        weightKg <= 0.0 -> null
        bodyweight -> "+" + WeightText.format(weightKg, unit).replace(" ", NBSP)
        else -> WeightText.format(weightKg, unit).replace(" ", NBSP)
    }

    /** "100 kg × 5", "100 kg" when the reps are open (AMRAP), "5 reps" when there is no weight; null when nothing is known. */
    fun target(next: UpNextSet, unit: WeightUnit): String? {
        val load = loadText(next.weightKg, next.bodyweight, unit)
        return when {
            load != null && next.reps != null -> "$load ×${NBSP}${next.reps}"
            load != null -> load
            next.reps != null -> "${next.reps}${NBSP}reps"
            else -> null
        }
    }

    /** "set 3 of 5" (or "set 3" when the plan size is unknown). */
    private fun setOf(setNumber: Int, planned: Int): String =
        if (planned > 0) "Set ${setNumber.coerceAtMost(planned)} of $planned" else "Set $setNumber"

    /**
     * The rest notification: "Rest · 1:26" (the clock is part of the title), and "Next: Deadlift · 100 kg × 5" under it. The set
     * position is left out of this line: the bar shows it, and the line has to fit without wrapping. A paused rest says so.
     */
    fun restLines(next: UpNextSet?, unit: WeightUnit, remainingSeconds: Int, paused: Boolean = false): LiveLines {
        val title = if (paused) "Rest paused · ${clock(remainingSeconds)}" else "Rest · ${clock(remainingSeconds)}"
        val text = if (next == null) {
            "All sets done"
        } else {
            "Next: " + listOfNotNull(next.exerciseName, target(next, unit)).joinToString(" · ")
        }
        return LiveLines.of(title, text, fallback = "Next set")
    }

    /**
     * The notification between rests: the exercise as the title, "Set 3 of 5 · 100 kg × 5" under it ("Paused · " in front while
     * the workout is paused). [next] is the plan's next set; its numbers are used only when it belongs to the exercise in hand.
     * The workout's name is not shown: One UI turns a sub text into a third line.
     */
    fun setLines(workoutName: String?, exercise: String?, entry: EntryProgress?, next: UpNextSet?, unit: WeightUnit, paused: Boolean = false): LiveLines {
        val name = workoutName?.takeIf { it.isNotBlank() }
        val title = exercise ?: name ?: "Workout"
        val text = when {
            exercise == null -> "Workout in progress"
            next != null && next.exerciseName == exercise ->
                listOfNotNull(setOf(next.setNumber, next.plannedSets.takeIf { it > 0 } ?: entry?.planned ?: 0), target(next, unit))
                    .joinToString(" · ")
            entry != null && entry.logged >= entry.planned.coerceAtLeast(1) -> "All sets done"
            entry != null -> setLine(entry)
            else -> "In progress"
        }
        return LiveLines.of(title, if (paused) "Paused · $text" else text)
    }

    /**
     * The chip (Now Bar, status bar): the rest clock "1:26" while a rest runs or is paused, else the sets done as "3/15".
     * The service re-posts it every second during a rest, so it ticks.
     */
    fun shortCriticalText(restSecondsLeft: Int?, entries: List<EntryProgress>): String? = when {
        restSecondsLeft != null && restSecondsLeft > 0 -> clock(restSecondsLeft)
        entries.isEmpty() -> null
        else -> "${progress(entries)}/${max(entries)}"
    }
}
