package com.zeroindex.intake.domain.log

/** The words of the snackbar after a one-tap log ("Logged Coffee" with an Undo button), the same for food, drink and quick add. */
object LogConfirmation {
    const val UNDO = "Undo"

    /** "Logged <name>" or "Logged <name> to <meal>"; a blank name reads "Logged entry". */
    fun text(name: String, meal: String? = null): String =
        "Logged ${name.trim().ifBlank { "entry" }}" + (meal?.trim()?.takeIf { it.isNotEmpty() }?.let { " to $it" } ?: "")
}
