package com.zeroindex.intake.domain.text

/**
 * The one place that decides what a numeric text field accepts and what a typed number means.
 *
 * A decimal separator may be "," or "." (phone keyboards follow the locale). Nothing is stripped silently: an edit
 * that would add a second separator, a minus sign, a letter or anything else is refused as a whole and the field keeps
 * what it had. A comma is stored as a point, so every later parse works the same whichever key was used and "102,5"
 * can never become 1025.
 */
object NumberInput {
    private const val DEFAULT_MAX_LENGTH = 9

    private val DECIMAL = Regex("""^\d*[.,]?\d*$""")
    private val SIGNED = Regex("""^-\d*[.,]?\d*$""")
    private val INTEGER = Regex("""^\d*$""")

    /** The field text after an edit from [previous] to [next]: [next] (comma turned into a point) or [previous]. */
    fun decimal(previous: String, next: String, maxLength: Int = DEFAULT_MAX_LENGTH, allowNegative: Boolean = false): String {
        val ok = next.length <= maxLength && (DECIMAL.matches(next) || (allowNegative && SIGNED.matches(next)))
        return if (ok) next.replace(',', '.') else previous
    }

    /** Like [decimal] but whole numbers only: a comma or point is refused, never dropped into the number. */
    fun integer(previous: String, next: String, maxLength: Int = DEFAULT_MAX_LENGTH): String =
        if (next.length <= maxLength && INTEGER.matches(next)) next else previous

    /** The result of an edit to a whole-number field: the text to keep, and whether a decimal separator was refused. */
    data class WholeEdit(val text: String, val separatorRefused: Boolean)

    /** Short line a field shows after a separator was refused. */
    const val WHOLE_REPS_HINT = "Whole reps only"

    /**
     * [integer] that also says when the edit was refused because it added a "," or "." (so the field can explain itself instead
     * of looking like the key did nothing; the next digit then does not read as a merged number).
     */
    fun whole(previous: String, next: String, maxLength: Int = DEFAULT_MAX_LENGTH): WholeEdit {
        val kept = integer(previous, next, maxLength)
        val refused = kept == previous && next != previous && next.length <= maxLength && DECIMAL.matches(next) && next.any { it == '.' || it == ',' }
        return WholeEdit(kept, refused)
    }

    /** [text] as a number, or null when blank, not a plain number, or not finite. "1,5" and "1.5" are both 1.5. */
    fun parse(text: String): Double? {
        val t = text.trim()
        if (t.isEmpty() || !DECIMAL.matches(t) || t.none { it.isDigit() }) return null
        return t.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** [parse] that also refuses zero and anything negative. */
    fun parsePositive(text: String): Double? = parse(text)?.takeIf { it > 0.0 }

    /** [text] as a whole number, or null when blank or not only digits ("1,5" is not 15). */
    fun parseInt(text: String): Int? {
        val t = text.trim()
        return if (t.isNotEmpty() && INTEGER.matches(t)) t.toIntOrNull() else null
    }
}
