package com.zeroindex.intake.domain.log

import kotlinx.coroutines.CompletableDeferred

/**
 * What one log wrote, so its Undo takes back exactly that: a food row, a drink's hydration row with its linked food row
 * (a drink with nutrition), or water alone (a hydration row, no food row).
 */
data class LogUndoTarget(val foodLogId: String? = null, val hydrationId: String? = null) {
    /** The ordered soft deletes an Undo performs. Empty when the log wrote nothing. */
    fun steps(): List<Step> = buildList {
        // The hydration row first: removing it also removes its linked food row. The food row's own delete is kept as well, so
        // the pair goes even if only one of the two ids reaches the store.
        hydrationId?.let { add(Step(Kind.HYDRATION, it)) }
        foodLogId?.let { add(Step(Kind.FOOD_LOG, it)) }
    }

    enum class Kind { HYDRATION, FOOD_LOG }
    data class Step(val kind: Kind, val id: String)

    companion object {
        fun food(foodLogId: String) = LogUndoTarget(foodLogId = foodLogId)
        fun water(hydrationId: String) = LogUndoTarget(hydrationId = hydrationId)
        fun drink(hydrationId: String, foodLogId: String?) = LogUndoTarget(foodLogId, hydrationId)
    }
}

/**
 * Completed with the ids once the write has finished. An Undo that is tapped while the write is still running waits on
 * [await] and then deletes, instead of finding no id and doing nothing.
 */
class LogUndoToken {
    private val target = CompletableDeferred<LogUndoTarget>()
    fun complete(value: LogUndoTarget) { target.complete(value) }
    fun fail() { target.complete(LogUndoTarget()) }
    suspend fun await(): LogUndoTarget = target.await()
    val isReady: Boolean get() = target.isCompleted
}
