package com.zeroindex.intake.domain.training

import com.zeroindex.intake.domain.units.WeightText
import com.zeroindex.intake.domain.units.WeightUnit

/** The words for the records of one exercise, in the person's unit. Shared by the exercise sheet and the Training stats screen. */
object RecordText {

    data class Line(val title: String, val value: String, val detail: String? = null)

    /** Heaviest weight, best estimated 1RM, best session volume, and the bodyweight rep record: only the ones that exist. */
    fun lines(r: ExerciseRecords, unit: WeightUnit): List<Line> = buildList {
        r.heaviest?.let { add(Line(PrKind.HEAVIEST_WEIGHT.label, WeightText.format(it.weightKg, unit), "x ${it.reps}")) }
        r.bestEstimatedMax?.let {
            add(Line("Best estimated 1RM", WeightText.formatEstimate(it.estimatedKg, unit), "from ${WeightText.format(it.weightKg, unit)} x ${it.reps}"))
        }
        r.bestVolume?.let { add(Line(PrKind.BEST_VOLUME.label, "${TrainText.thousands(unit.fromKg(it.volumeKg))} ${unit.label}", "${it.sets} sets")) }
        r.bodyweightReps?.let { add(Line("Most reps, no added weight", "$it reps")) }
    }

    /** "100 lb x 5" per weight lifted, heaviest first, for the "most reps at a weight" chips. Bodyweight reads "Bodyweight x 12". */
    fun repsAtWeight(r: ExerciseRecords, unit: WeightUnit): List<String> =
        r.repRecords.sortedByDescending { it.weightKg }.map {
            val w = if (it.weightKg == 0.0) "Bodyweight" else WeightText.format(it.weightKg, unit)
            "$w x ${it.reps}"
        }

    /**
     * The chip in an exercise's header on the summary: only the session's total volume belongs to the whole exercise, so
     * "Volume PR" is all it ever says. Set-level records are on the sets ([setChipLabel]). Null when there is none (Q11-3).
     */
    fun chipLabel(kinds: List<PrKind>): String? = if (PrKind.BEST_VOLUME in kinds) "Volume PR" else null

    /** The chip on the set that set a record: what it was, so "PR" is never left to be guessed. */
    fun setChipLabel(kind: PrKind): String? = when (kind) {
        PrKind.NONE, PrKind.BEST_VOLUME -> null
        PrKind.ESTIMATED_MAX -> "Est. max PR"
        PrKind.HEAVIEST_WEIGHT -> "Weight PR"
        PrKind.REP_RECORD -> "Rep PR"
    }

    /**
     * One compact chip for a set that set several records: "Weight · Est. max PR". A single record reads as before
     * ("Weight PR"). Null when the set set none (Q13-2).
     */
    fun setChipLabel(kinds: List<PrKind>): String? {
        val set = kinds.toSet()
        // Heaviest weight first, then the estimated max, then reps: the order they read most naturally in.
        val parts = listOfNotNull(
            "Weight".takeIf { PrKind.HEAVIEST_WEIGHT in set },
            "Est. max".takeIf { PrKind.ESTIMATED_MAX in set },
            "Rep".takeIf { PrKind.REP_RECORD in set },
        )
        return if (parts.isEmpty()) null else parts.joinToString(" · ") + " PR"
    }
}
