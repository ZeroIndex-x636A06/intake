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

    /** Short line a whole-number field (reps) shows while its text has a "," or ".". */
    const val WHOLE_REPS_HINT = "Whole reps only"

    /**
     * The text a whole-number field (reps) keeps after an edit from [previous] to [next]. Digits with at most one "," or "." are
     * accepted as typed, so the person sees what they entered ("1,5" stays "1,5", never 15); [wholeError] then flags it and
     * [parseWhole] reads it as no number at all. Anything else (letters, a minus, a second separator, more than [maxLength] digits) is refused.
     */
    fun wholeEdit(previous: String, next: String, maxLength: Int = DEFAULT_MAX_LENGTH): String =
        if (DECIMAL.matches(next) && next.count { it.isDigit() } <= maxLength) next else previous

    /** True when [text] looks like a decimal number ("1,5", "6.5", "5."): a whole-number field must show [WHOLE_REPS_HINT]. */
    fun wholeError(text: String): Boolean = text.any { it == '.' || it == ',' }

    /** [text] as a whole number, or null when blank, decimal-looking or not only digits. Never "1,5" as 15. */
    fun parseWhole(text: String): Int? = if (wholeError(text)) null else parseInt(text)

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
