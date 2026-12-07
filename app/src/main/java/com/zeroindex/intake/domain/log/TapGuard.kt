package com.zeroindex.intake.domain.log

/**
 * Drops a repeat tap on the same key within [windowMs] of the last accepted one (a fast double tap on a one-tap log button).
 * [finished] restarts the window when the work for a tap ends, so on a lagging phone, where the second tap is handled only
 * after the first write has finished, the repeat still falls inside the window.
 */
class TapGuard(private val windowMs: Long) {
    private var lastKey: String? = null
    private var lastAtMs = 0L

    @Synchronized
    fun accept(key: String, nowMs: Long): Boolean {
        if (key == lastKey && nowMs - lastAtMs < windowMs) return false
        lastKey = key
        lastAtMs = nowMs
        return true
    }

    /** The work started by an accepted tap on [key] is done: the window runs on from now. */
    @Synchronized
    fun finished(key: String, nowMs: Long) {
        if (key == lastKey) lastAtMs = maxOf(lastAtMs, nowMs)
    }
}
