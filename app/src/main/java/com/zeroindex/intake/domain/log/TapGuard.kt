package com.zeroindex.intake.domain.log

/** Drops a repeat tap on the same key within [windowMs] of the last accepted one (a fast double tap on a one-tap log button). */
class TapGuard(private val windowMs: Long) {
    private var lastKey: String? = null
    private var lastAtMs = 0L

    fun accept(key: String, nowMs: Long): Boolean {
        if (key == lastKey && nowMs - lastAtMs < windowMs) return false
        lastKey = key
        lastAtMs = nowMs
        return true
    }
}
