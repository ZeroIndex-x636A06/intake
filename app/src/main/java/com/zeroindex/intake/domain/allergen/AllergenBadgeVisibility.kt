package com.zeroindex.intake.domain.allergen

/**
 * Which allergen badges are worth showing. With nothing in the allergen profile, a badge that only reports the check came out
 * fine ("Fits your allergens"), says an ingredient list is missing ("No ingredient list: check the label") or is the soft
 * "Check the label" tier is noise, so those are hidden. The check itself still runs everywhere it ran before, and a real
 * warning (Contains, May contain) is never hidden, whatever the profile says. With anything in the profile, every badge shows
 * exactly as before (docs/ALLERGENS.md).
 */
object AllergenBadgeVisibility {

    enum class Badge {
        /** "Fits your allergens". */
        CLEAR,

        /** "No ingredient list: check the label" and its siblings: a clear result that read no label. */
        CLEAR_NEEDS_LABEL,

        /** The soft "Check the label" tier. */
        CHECK_LABEL,

        /** "Checking…" while the verdict is on its way. */
        CHECKING,

        /** "May contain …". */
        MAY_CONTAIN,

        /** "Contains …". */
        CONTAINS,
    }

    /**
     * [profileEmpty] is true only when the profile is known to avoid nothing. Unknown (not read yet) is not empty, so a badge
     * is never lost to a slow first read.
     */
    fun show(badge: Badge, profileEmpty: Boolean): Boolean = when (badge) {
        Badge.MAY_CONTAIN, Badge.CONTAINS -> true
        Badge.CLEAR, Badge.CLEAR_NEEDS_LABEL, Badge.CHECK_LABEL, Badge.CHECKING -> !profileEmpty
    }

    /** "Allergen check runs before saving." only means something when there is something to check against. */
    fun showCheckNote(profileEmpty: Boolean): Boolean = !profileEmpty
}
