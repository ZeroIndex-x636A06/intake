package com.zeroindex.intake.domain.training

/** One swap made in the running workout: the entry that was replaced ([slotKey], see [SlotId.key]) and what took its place. */
data class SlotSwap(val slotKey: String, val newExerciseId: String)

/**
 * Swaps are "this workout only" and live in this phone's preferences while the workout runs, so they survive the app being
 * killed (a swapped-in exercise with no sets yet leaves nothing in the database to find it by).
 */
object SessionSwaps {

    /**
     * Replays [swaps], oldest first, over the entries the program day starts with. Returns the final replacement per entry
     * index (a swap of a swap collapses to the last one). A swap whose entry is not in the list, or that would put an exercise
     * that is already in the workout, is skipped.
     */
    fun collapse(slots: List<SlotId>, swaps: List<SlotSwap>): Map<Int, String> {
        val current = slots.toMutableList()
        val out = linkedMapOf<Int, String>()
        for (swap in swaps) {
            val i = current.indexOfFirst { it.key == swap.slotKey }
            if (i < 0 || current.any { it.exerciseId == swap.newExerciseId }) continue
            current[i] = SlotId(null, swap.newExerciseId)
            out[i] = swap.newExerciseId
        }
        return out
    }

    fun encode(swaps: List<SlotSwap>): String = swaps.joinToString("\n") { "${it.slotKey}\t${it.newExerciseId}" }

    fun decode(text: String?): List<SlotSwap> = text.orEmpty().lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) SlotSwap(parts[0], parts[1]) else null
    }.toList()
}
