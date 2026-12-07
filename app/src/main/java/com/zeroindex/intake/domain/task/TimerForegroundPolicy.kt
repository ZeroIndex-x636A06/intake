package com.zeroindex.intake.domain.task

/** The commands the timer service receives, as far as the foreground-service rule is concerned. */
enum class TimerCommand { HOLD, RELEASE, START, EXTEND, PAUSE, STOP, RESTART, UNKNOWN }

/**
 * The rule behind the "startForegroundService() did not then call startForeground()" crash (Q21-4): Android kills the app when a
 * service started with startForegroundService does not call startForeground within a few seconds, on every code path.
 * The service therefore enters the foreground FIRST, before it looks at what the command asks, for every command that can have
 * arrived through startForegroundService, and takes itself down again afterwards when nothing is left to hold.
 */
object TimerForegroundPolicy {
    /** Commands that may come from startForegroundService (or a system restart) and so owe a startForeground call at once. */
    fun mustEnterForeground(command: TimerCommand): Boolean = when (command) {
        TimerCommand.HOLD, TimerCommand.START, TimerCommand.RESTART, TimerCommand.UNKNOWN -> true
        TimerCommand.RELEASE, TimerCommand.EXTEND, TimerCommand.PAUSE, TimerCommand.STOP -> false
    }

    /** After a command is handled: the service has no reason to stay when no workout is held and no rest is running or paused. */
    fun shouldStop(holding: Boolean, restActive: Boolean): Boolean = !holding && !restActive

    /**
     * Whether a caller should send a new startForegroundService request. Not while the service is already in the foreground (the
     * notification is then updated through the notification manager); yes otherwise, even when a hold was requested earlier,
     * because that request may have been lost with a service that has since stopped.
     */
    fun shouldRequestForeground(serviceInForeground: Boolean): Boolean = !serviceInForeground

    /** A restarted service (null intent) with no workout known after [waitedMs] was left over from a dead process: it lets go. */
    fun isStaleRestart(workoutKnown: Boolean, waitedMs: Long, limitMs: Long = 30_000L): Boolean = !workoutKnown && waitedMs >= limitMs
}
