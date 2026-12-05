package com.zeroindex.intake.domain.task

/**
 * Remembers which workout sessions have ended (finished, discarded) so that a late state change, a rest ending or a restore
 * can never post the workout's notification again after it was cancelled. A session is "begun" again only when it is
 * reopened (Undo finish).
 */
class WorkoutLiveGuard {
    private val ended = HashSet<String>()

    @Synchronized fun end(sessionId: String) { ended.add(sessionId) }

    @Synchronized fun begin(sessionId: String) { ended.remove(sessionId) }

    @Synchronized fun isEnded(sessionId: String): Boolean = sessionId in ended

    /** The rest-done alert may post only for a workout in progress: [liveSessionId] is null once the workout was cleared. */
    @Synchronized fun allowsRestAlert(liveSessionId: String?): Boolean = liveSessionId != null && liveSessionId !in ended
}

/** What tapping the workout's notification opens. */
object WorkoutLiveTap {
    /** The session to open: always the one in progress, never the id the notification carries (it may be gone). Null: open nothing. */
    fun target(activeSessionId: String?): String? = activeSessionId

    /** True when the notification on screen belongs to no session in progress, so it is cancelled. */
    fun isStale(activeSessionId: String?): Boolean = activeSessionId == null
}
