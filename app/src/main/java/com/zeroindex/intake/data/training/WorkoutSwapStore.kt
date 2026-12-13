package com.zeroindex.intake.data.training

import android.content.Context
import com.zeroindex.intake.domain.training.SessionSwaps
import com.zeroindex.intake.domain.training.SlotSwap
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The swaps made in the running workout ("this workout only"), kept in this phone's preferences, not the database (no schema
 * change), so they survive the process being killed. Like [WorkoutPauseStore] it holds one workout at a time; Finish and
 * Discard forget it.
 */
@Singleton
class WorkoutSwapStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = runCatching { context.getSharedPreferences("workout_swaps", Context.MODE_PRIVATE) }.getOrNull()

    fun forSession(sessionId: String): List<SlotSwap> = runCatching {
        val p = prefs ?: return@runCatching emptyList()
        if (p.getString(KEY_SESSION, null) != sessionId) emptyList() else SessionSwaps.decode(p.getString(KEY_SWAPS, null))
    }.getOrDefault(emptyList())

    fun add(sessionId: String, swap: SlotSwap) {
        save(sessionId, forSession(sessionId) + swap)
    }

    fun clear(sessionId: String) {
        runCatching {
            val p = prefs ?: return
            if (p.getString(KEY_SESSION, null) == sessionId) p.edit().clear().apply()
        }
    }

    private fun save(sessionId: String, swaps: List<SlotSwap>) {
        runCatching {
            prefs?.edit()?.putString(KEY_SESSION, sessionId)?.putString(KEY_SWAPS, SessionSwaps.encode(swaps))?.apply()
        }
    }

    private companion object {
        const val KEY_SESSION = "session"
        const val KEY_SWAPS = "swaps"
    }
}
