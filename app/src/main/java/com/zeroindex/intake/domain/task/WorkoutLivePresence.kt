package com.zeroindex.intake.domain.task

/**
 * When the workout's notification (and the foreground service that keeps it) should exist. The rule is the whole session:
 * from the moment a workout is in progress until it is finished or discarded, during sets and during rests, with the screen
 * open, minimised or the app in the background. A rest is only a different text in the same notification.
 */
object WorkoutLivePresence {
    /**
     * True while [sessionId] is a workout in progress: it exists, is not finished, and has not ended in this process
     * ([endedByGuard], from [WorkoutLiveGuard]). Anything else must show nothing and post nothing.
     */
    fun shouldShow(sessionId: String?, finished: Boolean, endedByGuard: Boolean): Boolean =
        sessionId != null && !finished && !endedByGuard

    /** After a process restart: the notification is rebuilt only for the workout still in progress in the database. */
    fun shouldRestoreAtLaunch(activeSessionId: String?, endedByGuard: Boolean, alreadyShowing: Boolean): Boolean =
        activeSessionId != null && !endedByGuard && !alreadyShowing

    /** The clock is posted once a second during a rest (running), never between rests and never while a rest is frozen. */
    fun shouldTick(restRunning: Boolean, remainingSeconds: Int): Boolean = restRunning && remainingSeconds > 0

    /** What the service does when a rest ends or is skipped. */
    enum class AfterRest { SHOW_WORKOUT, STOP }

    /** The workout notification comes back (and the service stays in the foreground) while a workout is shown; else the service stops. */
    fun afterRest(workoutShown: Boolean): AfterRest = if (workoutShown) AfterRest.SHOW_WORKOUT else AfterRest.STOP
}
