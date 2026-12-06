package com.zeroindex.intake.domain.allergen

/**
 * Display-only cleanup of Open Food Facts tags in text shown to the person: "en:milk" reads "milk", "fr:lait-de-vache"
 * reads "lait de vache". The stored text and the allergen engine never see the result, so detection is unchanged.
 */
object TagDisplay {
    /** A two or three letter language code, a colon, then the tag: only at a word start, so "ratio 3:1" and times are left alone. */
    private val TAG = Regex("(?<![\\p{L}\\p{N}])[a-z]{2,3}:([\\p{L}\\p{N}][\\p{L}\\p{N}-]*)")

    fun clean(text: String): String = TAG.replace(text) { it.groupValues[1].replace('-', ' ') }
}
