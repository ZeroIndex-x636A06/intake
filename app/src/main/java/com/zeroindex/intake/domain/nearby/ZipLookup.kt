package com.zeroindex.intake.domain.nearby

/** How a typed zip code lookup ended, so the screen can say the true reason. */
enum class ZipLookupOutcome { FOUND, NO_CONNECTION, NOT_FOUND }

object ZipLookup {
    /** The lookup's outcome from what happened: offline, a request that never produced a reply, or a reply with no place. */
    fun outcome(online: Boolean, replied: Boolean, placeCount: Int): ZipLookupOutcome = when {
        !online || !replied -> ZipLookupOutcome.NO_CONNECTION
        placeCount > 0 -> ZipLookupOutcome.FOUND
        else -> ZipLookupOutcome.NOT_FOUND
    }

    /** The error line for a failed lookup; null when it succeeded. */
    fun message(outcome: ZipLookupOutcome): String? = when (outcome) {
        ZipLookupOutcome.FOUND -> null
        ZipLookupOutcome.NO_CONNECTION -> "No connection, so the zip code could not be looked up. Saved options still work."
        ZipLookupOutcome.NOT_FOUND -> "Could not find that zip code. Check it, or allow location."
    }

    private const val SAVED_NOTE = "Saved options still work."

    /** An error line with the "Saved options still work." note once: a line that already says it is left as it is. */
    fun withSavedNote(message: String): String =
        if (message.contains(SAVED_NOTE)) message else "$message $SAVED_NOTE"
}
