package com.zeroindex.intake.domain.text

/** "1 set", "2 sets": a count with its noun, so a one never reads "1 sets". */
object Plural {
    fun noun(count: Int, singular: String, plural: String = singular + "s"): String = if (count == 1) singular else plural

    fun count(count: Int, singular: String, plural: String = singular + "s"): String = "$count ${noun(count, singular, plural)}"
}
