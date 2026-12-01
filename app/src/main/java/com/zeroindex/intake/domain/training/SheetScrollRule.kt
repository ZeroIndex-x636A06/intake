package com.zeroindex.intake.domain.training

/**
 * What a list inside a bottom sheet does with scroll it could not use. Pure Kotlin so the rule is tested; the Compose side is
 * `Modifier.sheetListScrollGuard()` in `ui/components/SheetScroll.kt`.
 *
 * Scroll deltas and fling velocities are signed: a negative value is the finger moving up, i.e. the list being pushed past its
 * END. Past the end there is nowhere for the scroll to go, and handing it to the sheet (or to the stretch overscroll effect
 * fed by the sheet's answer) is the likely reason a very fast fling that reached the bottom of a long picker bounced until the
 * sheet was closed. A positive value (the list pulled past its START) still goes to the sheet, so dragging down from the top
 * dismisses it.
 */
object SheetScrollRule {
    /** How much of the unused scroll or velocity [available] the list keeps for itself instead of passing to the sheet. */
    fun swallow(available: Float): Float = if (available < 0f) available else 0f
}
