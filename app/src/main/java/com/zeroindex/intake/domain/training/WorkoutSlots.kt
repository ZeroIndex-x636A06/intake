package com.zeroindex.intake.domain.training

/**
 * One entry of a workout, as the live screen sees it. A program day may hold the same exercise twice (a back-off block, a
 * repeat), so what the logged sets belong to is the entry, not the exercise: [programExerciseId] names the program entry, and
 * is null for an exercise that was added or swapped in during the session (those are unique by exercise).
 */
data class SlotId(val programExerciseId: String?, val exerciseId: String) {
    /** A key that is unique per entry in one session: the program entry when there is one, else the exercise. */
    val key: String get() = programExerciseId ?: exerciseId
}

object WorkoutSlots {

    /**
     * Which entry a set belongs to. A set that names its program entry goes there. A set with no entry (logged before entries
     * were recorded, from the watch, or into an added exercise) or whose entry is gone (it was swapped out) goes to the FIRST
     * entry of that exercise. Minus one when the exercise is not in the list at all.
     */
    fun slotIndex(slots: List<SlotId>, setProgramExerciseId: String?, setExerciseId: String): Int {
        if (setProgramExerciseId != null) {
            val i = slots.indexOfFirst { it.programExerciseId == setProgramExerciseId && it.exerciseId == setExerciseId }
            if (i >= 0) return i
        }
        return slots.indexOfFirst { it.exerciseId == setExerciseId }
    }

    /** [items] grouped by the entry they belong to: one list per slot, in slot order (empty lists included). */
    fun <T> group(slots: List<SlotId>, items: List<T>, programExerciseId: (T) -> String?, exerciseId: (T) -> String): List<List<T>> {
        val out = List(slots.size) { mutableListOf<T>() }
        items.forEach { item ->
            val i = slotIndex(slots, programExerciseId(item), exerciseId(item))
            if (i >= 0) out[i] += item
        }
        return out
    }
}
