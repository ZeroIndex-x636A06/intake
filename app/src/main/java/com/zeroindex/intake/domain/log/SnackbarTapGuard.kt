package com.zeroindex.intake.domain.log

/**
 * Ignores one-tap log buttons for a moment after a snackbar appears. The snackbar can land over the button the person
 * was about to tap again, or a late Undo tap can miss the snackbar and hit the "+" next to it; either logs a stray row.
 */
class SnackbarTapGuard(private val windowMs: Long) {
    private var shownAtMs: Long? = null

    /** A snackbar has just appeared. */
    fun shown(nowMs: Long) {
        shownAtMs = nowMs
    }

    /** False while the snackbar is younger than the window. */
    fun accept(nowMs: Long): Boolean {
        val at = shownAtMs ?: return true
        return nowMs - at >= windowMs
    }
}
