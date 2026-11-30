package com.zeroindex.intake.domain.task

import com.zeroindex.intake.domain.training.UpNextSet
import com.zeroindex.intake.domain.units.WeightText
import com.zeroindex.intake.domain.units.WeightUnit

/** Sets planned and logged for one entry of the workout (the entry, not the exercise: the same exercise can appear twice). */
data class EntryProgress(val planned: Int, val logged: Int)

/**
 * The words and numbers of the workout's live update: a bar with one segment per entry (as long as its sets), the lines
 * under the title, the chip text, and the rest countdown. The notification updates on state changes only; the elapsed time and
 * the rest countdown tick on their own through the notification's chronometer, so nothing posts every second.
 */
object WorkoutLiveText {
    /** One segment per entry, as long as its planned sets (at least 1, so an empty entry still shows). */
    fun segments(entries: List<EntryProgress>): List<Int> = entries.map { it.planned.coerceAtLeast(1) }

    /** Sets done across the workout, never more than planned for an entry (extra sets do not push the bar past full). */
    fun progress(entries: List<EntryProgress>): Int = entries.sumOf { it.logged.coerceIn(0, it.planned.coerceAtLeast(1)) }

    fun max(entries: List<EntryProgress>): Int = segments(entries).sum()

    /** Sets done in each entry, clamped the same way: how much of each segment is filled. */
    fun completedPerEntry(entries: List<EntryProgress>): List<Int> = entries.map { it.logged.coerceIn(0, it.planned.coerceAtLeast(1)) }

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

    /** The wall-clock time a rest that has [remainingSeconds] left ends at: what the countdown chronometer counts to. */
    fun restEndsAt(nowMs: Long, remainingSeconds: Int): Long = nowMs + remainingSeconds.coerceAtLeast(0) * 1000L

    /** The time a running elapsed chronometer counts from: the start, moved on by the time spent paused. */
    fun elapsedBase(startedAtMs: Long, pausedMs: Long): Long = startedAtMs + pausedMs.coerceAtLeast(0)

    /** A title, the line under it and an optional sub text. They never repeat each other: see [of]. */
    data class LiveLines(val title: String, val text: String, val subText: String? = null) {
        companion object {
            /** A text that repeats the title (or is empty) is replaced by [fallback]; a sub text that repeats either is dropped. */
            fun of(title: String, text: String, subText: String? = null, fallback: String = "In progress"): LiveLines {
                val t = if (text.isBlank() || text.trim().equals(title.trim(), ignoreCase = true)) fallback else text
                val sub = subText?.takeIf {
                    it.isNotBlank() && !it.trim().equals(title.trim(), true) && !it.trim().equals(t.trim(), true)
                }
                return LiveLines(title, t, sub)
            }
        }
    }

    /** "100 kg" in [unit], "BW" for a bodyweight exercise with nothing added, "+10 kg" with a load, or null when no weight is known. */
    fun loadText(weightKg: Double, bodyweight: Boolean, unit: WeightUnit): String? = when {
        bodyweight && weightKg <= 0.0 -> "BW"
        weightKg <= 0.0 -> null
        bodyweight -> "+" + WeightText.format(weightKg, unit)
        else -> WeightText.format(weightKg, unit)
    }

    /** "100 kg × 5", "100 kg" when the reps are open (AMRAP), "5 reps" when there is no weight; null when nothing is known. */
    fun target(next: UpNextSet, unit: WeightUnit): String? {
        val load = loadText(next.weightKg, next.bodyweight, unit)
        return when {
            load != null && next.reps != null -> "$load × ${next.reps}"
            load != null -> load
            next.reps != null -> "${next.reps} reps"
            else -> null
        }
    }

    /** "set 3 of 5" (or "set 3" when the plan size is unknown). */
    private fun setOf(setNumber: Int, planned: Int): String =
        if (planned > 0) "set ${setNumber.coerceAtMost(planned)} of $planned" else "set $setNumber"

    /**
     * The rest notification. The title is just "Rest" while the system chronometer shows the countdown (it adds the time itself);
     * where the chronometer is not shown (a paused rest) the time goes in the title instead. The text says what comes next, in
     * [unit]: "Next: Deadlift · set 3 of 5 · 100 kg × 5".
     */
    fun restLines(next: UpNextSet?, unit: WeightUnit, remainingSeconds: Int, chronometerShown: Boolean, workoutName: String? = null): LiveLines {
        val title = if (chronometerShown) "Rest" else "Rest · ${clock(remainingSeconds)}"
        val text = if (next == null) {
            "All sets done"
        } else {
            "Next: " + listOfNotNull(next.exerciseName, setOf(next.setNumber, next.plannedSets), target(next, unit)).joinToString(" · ")
        }
        return LiveLines.of(title, text, workoutName, fallback = "Next set")
    }

    /**
     * The notification between rests: the exercise as the title, "Set 3 of 5 · 100 kg × 5" under it. [next] is the plan's
     * next set; its numbers are used only when it belongs to the exercise in hand. A finished exercise says so.
     */
    fun setLines(workoutName: String?, exercise: String?, entry: EntryProgress?, next: UpNextSet?, unit: WeightUnit): LiveLines {
        val name = workoutName?.takeIf { it.isNotBlank() }
        val title = exercise ?: name ?: "Workout"
        val text = when {
            exercise == null -> "Workout in progress"
            next != null && next.exerciseName == exercise ->
                listOfNotNull(setOf(next.setNumber, next.plannedSets.takeIf { it > 0 } ?: entry?.planned ?: 0), target(next, unit))
                    .joinToString(" · ").replaceFirstChar { it.uppercase() }
            entry != null && entry.logged >= entry.planned.coerceAtLeast(1) -> "All sets done"
            entry != null -> setLine(entry)
            else -> "In progress"
        }
        return LiveLines.of(title, text, name)
    }

    /**
     * The chip (Now Bar, status bar): a frozen rest as "0:48", else the sets done as "3/15". Null while a rest ticks, because
     * the notification's own chronometer is the chip then, and a text set once would freeze while the clock moves.
     */
    fun shortCriticalText(restSecondsLeft: Int?, restTicking: Boolean, entries: List<EntryProgress>): String? = when {
        restSecondsLeft != null && restSecondsLeft > 0 -> if (restTicking) null else clock(restSecondsLeft)
        entries.isEmpty() -> null
        else -> "${progress(entries)}/${max(entries)}"
    }
}
