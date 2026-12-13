package com.zeroindex.intake.domain.units

/** When the goal-weight field's pending text must be committed. Valid values save as typed; only a blank needs a commit. */
object GoalWeightCommit {
    /** True when a blank field should clear a saved goal (on blur or when the screen is left). Invalid text never does. */
    fun clearsOnLeave(text: String, savedKg: Double?): Boolean = text.isBlank() && savedKg != null
}
