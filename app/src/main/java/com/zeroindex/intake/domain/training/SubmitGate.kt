package com.zeroindex.intake.domain.training

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lets one save run at a time. A second [tryEnter] while the first is still running is refused, so a double tap on Save cannot
 * create two exercises. Call [leave] when the save ends, whether it worked or not.
 */
class SubmitGate {
    private val busy = AtomicBoolean(false)

    val isBusy: Boolean get() = busy.get()

    /** True if the caller may go ahead; false if a save is already running. */
    fun tryEnter(): Boolean = busy.compareAndSet(false, true)

    fun leave() { busy.set(false) }

    /** Runs [block] if no other save is running; returns null (and does nothing) otherwise. The gate is released afterwards. */
    suspend fun <T> runOnce(block: suspend () -> T): T? {
        if (!tryEnter()) return null
        return try { block() } finally { leave() }
    }
}
