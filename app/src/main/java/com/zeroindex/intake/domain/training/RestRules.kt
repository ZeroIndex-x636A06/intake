package com.zeroindex.intake.domain.training

/** What the rest strip does after a +15 s or -15 s tap: the new time left and the ring's new length. */
data class RestAdjust(val remainingSeconds: Int, val totalSeconds: Int)

/** Pure rules for the rest timer: its limits, the presets, and the +15 s / -15 s maths. */
object RestRules {
    /** 0 means no timer: finishing a set starts nothing. */
    const val NO_TIMER = 0
    const val MAX_SECONDS = 900
    const val STEP_SECONDS = 15

    /** The quick choices in the rest sheet: "No timer", then the usual rests up to 15 minutes. */
    val presets: List<Int> = listOf(NO_TIMER, 30, 45, 60, 90, 120, 180, 240, 300, 600, MAX_SECONDS)

    fun clamp(seconds: Int): Int = seconds.coerceIn(NO_TIMER, MAX_SECONDS)

    /** A step up or down from [seconds] by 15 s, held to the limits. */
    fun step(seconds: Int, direction: Int): Int = clamp(seconds + direction * STEP_SECONDS)

    /** "No timer", "45 s", "1:30" or "15:00" for the sheet and the button. */
    fun label(seconds: Int): String = when {
        seconds <= NO_TIMER -> "No timer"
        seconds < 60 -> "$seconds s"
        else -> "%d:%02d".format(seconds / 60, seconds % 60)
    }

    /**
     * +15 s or -15 s on a running rest. Adding grows the ring with it (capped at 15 minutes); taking away shortens the time
     * left and leaves the ring's length alone. Going to zero or below ends the rest, which is null.
     */
    fun adjust(remainingSeconds: Int, totalSeconds: Int, deltaSeconds: Int): RestAdjust? {
        val remaining = remainingSeconds + deltaSeconds
        if (remaining <= 0) return null
        val cappedRemaining = remaining.coerceAtMost(MAX_SECONDS)
        val total = if (deltaSeconds > 0) (totalSeconds + deltaSeconds).coerceAtMost(MAX_SECONDS) else totalSeconds
        return RestAdjust(cappedRemaining, maxOf(total, cappedRemaining))
    }
}

/** The built-in tones a rest-end pattern is made of. The service maps each to a platform tone. */
enum class RestTone { BEEP, BEEP2, ALERT, PIP }

/** One tone and the silence after it. */
data class ToneStep(val tone: RestTone, val toneMillis: Int, val gapMillis: Int)

/** The short tone that can play when a rest ends. Vibration is its own older setting. */
enum class RestSound(val label: String) {
    OFF("Off"),
    BEEP("Beep"),
    DOUBLE("Double beep"),
    CHIME("Chime"),
    DING("Ding"),
    ;

    /** True for the sounds the platform plays from synthesised PCM ([BellSynth]) rather than built-in tones. */
    val isSynthesised: Boolean get() = this == DING

    /** What the service plays, in order. Empty for Off. Loud and long enough to hear over a gym. */
    fun pattern(): List<ToneStep> = when (this) {
        OFF, DING -> emptyList()
        BEEP -> List(3) { ToneStep(RestTone.BEEP, 300, 200) }
        DOUBLE -> List(2) { listOf(ToneStep(RestTone.BEEP2, 250, 120), ToneStep(RestTone.BEEP2, 250, 450)) }.flatten()
        CHIME -> listOf(
            ToneStep(RestTone.PIP, 200, 100), ToneStep(RestTone.PIP, 200, 100), ToneStep(RestTone.PIP, 200, 250),
            ToneStep(RestTone.ALERT, 700, 250), ToneStep(RestTone.ALERT, 700, 0),
        )
    }

    companion object {
        /** On by default. A person who chose Off has "OFF" stored, which is kept; only a never-saved value gets this. A stored "BEEP" is an explicit choice and stays. */
        val DEFAULT = DING

        fun fromName(name: String?): RestSound = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
