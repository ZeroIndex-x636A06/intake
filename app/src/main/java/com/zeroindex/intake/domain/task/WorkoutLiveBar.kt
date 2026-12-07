package com.zeroindex.intake.domain.task

import com.zeroindex.intake.domain.training.UpNextSet

/** One piece of the live update's bar. [done] pieces are drawn in the theme colour, the others muted. */
data class BarSegment(val length: Int, val done: Boolean)

/** The bar as plain numbers: pieces that add up to the bar's maximum, and how far it is filled. No Android types. */
data class LiveBar(val segments: List<BarSegment>, val progress: Int) {
    val max: Int get() = segments.sumOf { it.length }
}

/**
 * What the workout's live update draws in its single bar. A promoted update has exactly one bar, so the bar means one thing at
 * a time: the time left of a rest while a rest runs, the sets of the exercise in hand between rests.
 */
object WorkoutLiveBar {
    /** The length of one set's segment. Only the proportions matter. */
    const val SET_UNIT = 10

    /** More sets than this would draw slivers: the bar is then one undivided piece. */
    const val MAX_SEGMENTS = 16

    /** One segment per planned set of [entry], the logged ones done. Null when there is no entry (no exercise picked yet). */
    fun setBar(entry: EntryProgress?): LiveBar? {
        entry ?: return null
        val planned = entry.planned.coerceAtLeast(1)
        val logged = entry.logged.coerceIn(0, planned)
        if (planned > MAX_SEGMENTS) {
            return LiveBar(listOf(BarSegment(planned * SET_UNIT, done = false)), logged * SET_UNIT)
        }
        return LiveBar(List(planned) { BarSegment(SET_UNIT, done = it < logged) }, logged * SET_UNIT)
    }

    /**
     * The rest bar, as long as the rest: the time gone by is one done piece and the time left one muted piece (an empty piece is
     * left out, a segment needs a length). [totalSeconds] is 0 when the length is unknown: the bar then counts from the time
     * left (empty). It never fills past full or runs backwards.
     */
    fun restBar(remainingSeconds: Int, totalSeconds: Int): LiveBar {
        val remaining = remainingSeconds.coerceAtLeast(0)
        val total = maxOf(totalSeconds, remaining, 1)
        val elapsed = (total - remaining).coerceIn(0, total)
        val pieces = listOfNotNull(
            BarSegment(elapsed, done = true).takeIf { elapsed > 0 },
            BarSegment(total - elapsed, done = false).takeIf { total - elapsed > 0 },
        )
        return LiveBar(pieces, elapsed)
    }

    /** How full the rest is, 0 to 1 (for tests and for a plain-bar fallback). */
    fun restFraction(remainingSeconds: Int, totalSeconds: Int): Float {
        val bar = restBar(remainingSeconds, totalSeconds)
        return bar.progress.toFloat() / bar.max
    }

    /** "Exercise 3 of 6", or null for a one-exercise workout (nothing to count). */
    fun exerciseLabel(currentIndex: Int, exerciseCount: Int): String? {
        if (exerciseCount <= 1) return null
        return "Exercise ${(currentIndex + 1).coerceIn(1, exerciseCount)} of $exerciseCount"
    }
}

/** The set that the notification's "Log set" button logs, with everything the repository call needs. */
data class PlannedSet(
    val exerciseId: String,
    val programExerciseId: String?,
    val setIndex: Int,
    val weightKg: Double,
    val reps: Int,
)

/**
 * Which set "Log set" logs, and whether the button is offered at all. The numbers are the plan's (what the set row in the app
 * starts with), so a tap logs exactly what the notification shows.
 */
object WorkoutLiveActions {
    /**
     * The planned set for the button, or null when it must not be offered: no next set; the next set belongs to another
     * exercise than the one in hand; its reps are open (AMRAP) or its weight unknown, so there is nothing true to log; the
     * workout is paused; or a rest is running (the rest buttons are shown then).
     */
    fun plannedSet(next: UpNextSet?, currentExerciseName: String?, paused: Boolean, resting: Boolean): PlannedSet? {
        if (next == null || paused || resting) return null
        if (next.exerciseId.isBlank() || next.exerciseName != currentExerciseName) return null
        val reps = next.reps?.takeIf { it > 0 } ?: return null
        // A weighted exercise with no known weight is not guessed at. A bodyweight one logs its added load, 0 for none.
        if (!next.bodyweight && next.weightKg <= 0.0) return null
        return PlannedSet(next.exerciseId, next.programExerciseId, next.setIndex, next.weightKg.coerceAtLeast(0.0), reps)
    }

    /** True when a tap carrying [tapped] still matches the set the notification is about ([plannedNow]): a stale button logs nothing. */
    fun stillCurrent(tapped: PlannedSet, plannedNow: PlannedSet?): Boolean = plannedNow != null && tapped == plannedNow

    /**
     * The workout as it stands once [logged] is done, for a notification that is redrawn before the screen (which normally
     * follows the database) has caught up, or when no screen is open. The next set of the same exercise carries the same
     * plan numbers; when the exercise is finished the next one is not known here and is left null.
     */
    fun advance(entries: List<EntryProgress>, currentIndex: Int, next: UpNextSet?): Pair<List<EntryProgress>, UpNextSet?> {
        val updated = entries.mapIndexed { i, e -> if (i == currentIndex) e.copy(logged = e.logged + 1) else e }
        val after = next?.takeIf { it.plannedSets > 0 && it.setNumber < it.plannedSets }?.let { it.copy(setNumber = it.setNumber + 1) }
        return updated to after
    }
}

/**
 * Remembers the set a "Log set" tap has already claimed, so a double tap (or a second tap before the notification was redrawn)
 * logs it once. The claim is dropped when the notification moves on to a different set.
 */
class LiveLogGate {
    private var claimed: PlannedSet? = null

    /** True the first time [set] is claimed; false for a repeat of the same set. */
    @Synchronized fun claim(set: PlannedSet): Boolean {
        if (claimed == set) return false
        claimed = set
        return true
    }

    /** The notification now shows [current] (null: no set to log). A claim for any other set is forgotten, so a deleted set can be logged again. */
    @Synchronized fun shown(current: PlannedSet?) {
        if (claimed != null && claimed != current) claimed = null
    }
}
