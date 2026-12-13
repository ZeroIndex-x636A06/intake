package com.zeroindex.intake.domain.script

import com.zeroindex.intake.domain.model.MealSlot

/**
 * Where a planned meal goes in the day: an explicit time of day, an explicit meal slot, both, or neither (then the plan
 * keeps its old behaviour and the slot is worked out from the clock when the meal is opened).
 *
 * Script forms for the value of an `At:` or `Meal:` line, in any order, either part optional:
 * `7:30`, `07:30`, `19:30`, `7:30am`, `12:15 pm`, `7pm`, `noon`, `midnight`, `lunch`, `dinner at 6:30pm`, `at 7:30`.
 */
data class MealPlacement(val minuteOfDay: Int? = null, val slot: MealSlot? = null) {
    val isEmpty: Boolean get() = minuteOfDay == null && slot == null

    /** "HH:mm" (24 h), the form stored in the plan file; empty when there is no time. */
    val timeText: String get() = minuteOfDay?.let { format(it) }.orEmpty()

    sealed interface Parsed {
        data class Ok(val placement: MealPlacement) : Parsed
        data class Bad(val reason: String) : Parsed
    }

    companion object {
        private val SLOT_WORDS = mapOf(
            "breakfast" to MealSlot.BREAKFAST,
            "lunch" to MealSlot.LUNCH,
            "dinner" to MealSlot.DINNER,
            "supper" to MealSlot.DINNER,
            "snack" to MealSlot.SNACK,
            "snacks" to MealSlot.SNACK,
        )

        private val CLOCK = Regex("""^(\d{1,2})(?::(\d{2}))?\s*(am|pm)?$""")
        private val HH_MM = Regex("""^(\d{2}):(\d{2})$""")

        /** "HH:mm" for a minute of the day. */
        fun format(minuteOfDay: Int): String = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)

        /** "7:30 AM" in the phone's own style, for showing a planned time. */
        fun display(minuteOfDay: Int): String =
            java.time.LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
                .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.getDefault()))

        /** Reads the stored "HH:mm" form back to minutes after midnight; null for blank or malformed text. */
        fun parseStored(text: String): Int? {
            val m = HH_MM.matchEntire(text.trim()) ?: return null
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            return if (h in 0..23 && min in 0..59) h * 60 + min else null
        }

        /**
         * A time of day in 24 h or 12 h form, as minutes after midnight; null when it is not a time. A bare number with no
         * colon and no am/pm ("7") is not accepted: it could be anything.
         */
        fun parseTime(text: String): Int? {
            val t = text.trim().lowercase().replace(".", "")
            when (t) {
                "noon", "midday" -> return 12 * 60
                "midnight" -> return 0
            }
            val m = CLOCK.matchEntire(t) ?: return null
            val hour = m.groupValues[1].toInt()
            val hasMinutes = m.groupValues[2].isNotEmpty()
            val minute = if (hasMinutes) m.groupValues[2].toInt() else 0
            val suffix = m.groupValues[3]
            if (minute !in 0..59) return null
            if (suffix.isEmpty()) {
                if (!hasMinutes) return null
                return if (hour in 0..23) hour * 60 + minute else null
            }
            if (hour !in 1..12) return null
            val h24 = (hour % 12) + if (suffix == "pm") 12 else 0
            return h24 * 60 + minute
        }

        /** A slot name (breakfast, lunch, dinner, supper, snack); null when it is not one. */
        fun parseSlot(text: String): MealSlot? = SLOT_WORDS[text.trim().lowercase()]

        /** The slot named by a stored enum name such as "DINNER" (plan file field); null for blank, unknown or drinks. */
        fun slotOfName(name: String): MealSlot? =
            name.trim().takeIf { it.isNotEmpty() }
                ?.let { n -> MealSlot.entries.firstOrNull { it.name.equals(n, true) && it != MealSlot.DRINKS } }

        /** Parses the value of an `At:` / `Meal:` / `Slot:` line. */
        fun parse(value: String): Parsed {
            val tokens = value.replace("@", " at ").split(Regex("""\s+""")).filter { it.isNotEmpty() }
            var minute: Int? = null
            var slot: MealSlot? = null
            var i = 0
            while (i < tokens.size) {
                val tok = tokens[i]
                val low = tok.lowercase().trimEnd(',')
                when {
                    low == "at" -> {}
                    parseSlot(low) != null -> {
                        if (slot != null) return Parsed.Bad("Two meal names in one line (\"$value\"). Give one, like \"dinner\".")
                        slot = parseSlot(low)
                    }
                    else -> {
                        // "12:15 pm": the am/pm may come as its own word.
                        var clock = low
                        val next = tokens.getOrNull(i + 1)?.lowercase()?.replace(".", "")
                        if (next == "am" || next == "pm") {
                            clock = "$low $next"
                            i++
                        }
                        val m = parseTime(clock)
                            ?: return Parsed.Bad("Expected a time like \"7:30\", \"19:30\" or \"12:15pm\", or a meal like \"lunch\", found \"$tok\".")
                        if (minute != null) return Parsed.Bad("Two times in one line (\"$value\"). Give one.")
                        minute = m
                    }
                }
                i++
            }
            if (minute == null && slot == null) {
                return Parsed.Bad("Expected a time like \"7:30\" or a meal like \"lunch\", found \"$value\".")
            }
            return Parsed.Ok(MealPlacement(minute, slot))
        }
    }
}
