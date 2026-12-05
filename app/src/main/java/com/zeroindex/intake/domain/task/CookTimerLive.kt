package com.zeroindex.intake.domain.task

/** One running cook timer as the notification sees it (a snapshot at one moment). */
data class CookTimerLine(val id: String, val label: String, val remainingSeconds: Int, val totalSeconds: Int)

/**
 * What the cook timers' live notification says, as pure text and numbers. The soonest timer leads: it is the bar, the chip
 * text and the title; the rest are summarised under it.
 */
object CookTimerLive {
    /** Soonest first; timers ending together keep their start order. */
    fun ordered(lines: List<CookTimerLine>): List<CookTimerLine> = lines.sortedBy { it.remainingSeconds }

    /** The chip text (status bar, Now Bar): the soonest timer's clock, "4:32". Null with nothing running. */
    fun shortCriticalText(lines: List<CookTimerLine>): String? =
        ordered(lines).firstOrNull()?.let { WorkoutLiveText.clock(it.remainingSeconds) }

    fun title(lines: List<CookTimerLine>): String {
        val sorted = ordered(lines)
        val first = sorted.firstOrNull() ?: return "Cook timers"
        return if (sorted.size == 1) "${first.label} · ${WorkoutLiveText.clock(first.remainingSeconds)}"
        else "${sorted.size} cook timers · next ${WorkoutLiveText.clock(first.remainingSeconds)}"
    }

    fun text(lines: List<CookTimerLine>): String {
        val sorted = ordered(lines)
        return when {
            sorted.isEmpty() -> ""
            sorted.size == 1 -> "Counting down"
            else -> sorted.joinToString(" · ") { "${it.label} ${WorkoutLiveText.clock(it.remainingSeconds)}" }
        }
    }

    /** The soonest timer's bar: it fills as that timer runs. */
    fun bar(lines: List<CookTimerLine>): LiveBar? =
        ordered(lines).firstOrNull()?.let { WorkoutLiveBar.restBar(it.remainingSeconds, it.totalSeconds) }

    fun doneTitle(label: String): String = "$label is done"
}
