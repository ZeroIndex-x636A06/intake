package com.zeroindex.intake.domain.cardio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What kind of Health Connect exercise session this is, after the exercise type was mapped (the mapping lives in the data layer). */
enum class HcKind { CARDIO, STRENGTH }

/** One exercise session read from Health Connect, reduced to what the matching rule needs. */
data class HcSessionRef(
    val hcId: String,
    val kind: HcKind,
    /** The cardio type for [HcKind.CARDIO]; ignored for strength. */
    val type: CardioType,
    val startMs: Long,
    val endMs: Long,
)

/** A cardio record already in Intake. Deleted rows are included so a deleted record is not brought back by the next sync. */
data class ExistingCardio(
    val id: String,
    val type: CardioType,
    val startMs: Long,
    val endMs: Long,
    val hcId: String?,
    val deleted: Boolean,
)

/** A strength workout already in Intake (a finished one; an unfinished one has no end and is left out by the caller). */
data class ExistingStrength(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val hcId: String?,
    val deleted: Boolean,
)

/** What a sync does with one Health Connect session. */
sealed interface CardioMatchDecision {
    /** This Health Connect id is already attached to a cardio record: refresh it (idempotent re-sync). */
    data class UpdateLinked(val cardioId: String) : CardioMatchDecision

    /** It lines up with a manual cardio record: attach the id and fill what that record is missing. */
    data class MergeInto(val cardioId: String) : CardioMatchDecision

    /** It lines up with a strength workout logged here: store the id on that workout and change nothing else. */
    data class LinkStrength(val sessionId: String) : CardioMatchDecision

    /** Nothing lines up: a new cardio record. */
    data object CreateNew : CardioMatchDecision

    /** Leave it: already linked to a strength workout, deleted here on purpose, or a strength session with no Intake workout. */
    data class Skip(val why: String) : CardioMatchDecision
}

/**
 * The "lines up" rule (pure, no Android). Two time ranges line up when either
 *
 *  - they overlap by at least [MIN_OVERLAP_OF_SHORTER] of the shorter one, or
 *  - they start within [START_WINDOW_MS] of each other and their lengths are within [LENGTH_TOLERANCE] of the longer.
 *
 * A cardio session also needs a compatible type ([CardioType.compatibleWith]). Order of decisions for one Health Connect session:
 *
 *  1. Its id is already on a record: update that one (or skip it when the record was deleted or is a strength workout).
 *  2. A strength session links only to a strength workout here (never becomes cardio), or is skipped.
 *  3. A cardio session that lines up with a record already linked to a different Health Connect session is a second recording of
 *     the same effort (phone and watch) and is skipped.
 *  4. Otherwise it merges into the best-overlapping cardio record that has no Health Connect id yet, else is created.
 */
object CardioMatching {
    const val MIN_OVERLAP_OF_SHORTER = 0.5
    const val START_WINDOW_MS = 5 * 60_000L
    const val LENGTH_TOLERANCE = 0.2

    fun overlapMs(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Long = max(0L, min(aEnd, bEnd) - max(aStart, bStart))

    /** Whether two ranges line up under the rule above. Zero-length ranges never line up. */
    fun linesUp(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Boolean {
        val a = aEnd - aStart
        val b = bEnd - bStart
        if (a <= 0 || b <= 0) return false
        val overlap = overlapMs(aStart, aEnd, bStart, bEnd)
        if (overlap >= MIN_OVERLAP_OF_SHORTER * min(a, b)) return true
        return abs(aStart - bStart) <= START_WINDOW_MS && abs(a - b) <= LENGTH_TOLERANCE * max(a, b)
    }

    /** How well two ranges coincide, 0..1, for choosing between several candidates: overlap over the longer range. */
    fun score(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Double {
        val longer = max(aEnd - aStart, bEnd - bStart)
        return if (longer <= 0) 0.0 else overlapMs(aStart, aEnd, bStart, bEnd).toDouble() / longer
    }

    fun decide(hc: HcSessionRef, cardio: List<ExistingCardio>, strength: List<ExistingStrength>): CardioMatchDecision {
        cardio.firstOrNull { it.hcId == hc.hcId }?.let {
            return if (it.deleted) CardioMatchDecision.Skip("deleted here") else CardioMatchDecision.UpdateLinked(it.id)
        }
        strength.firstOrNull { it.hcId == hc.hcId }?.let { return CardioMatchDecision.Skip("already linked to a workout") }

        if (hc.kind == HcKind.STRENGTH) {
            val best = strength
                .filter { !it.deleted && it.hcId == null && linesUp(hc.startMs, hc.endMs, it.startMs, it.endMs) }
                .maxByOrNull { score(hc.startMs, hc.endMs, it.startMs, it.endMs) }
            return if (best != null) CardioMatchDecision.LinkStrength(best.id) else CardioMatchDecision.Skip("strength session with no workout here")
        }

        // Two apps can record the same effort (a phone and a watch): the second one is not a new record, even if the first
        // was since deleted here.
        if (cardio.any { it.hcId != null && it.type.compatibleWith(hc.type) && linesUp(hc.startMs, hc.endMs, it.startMs, it.endMs) }) {
            return CardioMatchDecision.Skip("the same effort is already imported from another record")
        }

        val best = cardio
            .filter { !it.deleted && it.hcId == null && it.type.compatibleWith(hc.type) && linesUp(hc.startMs, hc.endMs, it.startMs, it.endMs) }
            .maxByOrNull { score(hc.startMs, hc.endMs, it.startMs, it.endMs) }
        return if (best != null) CardioMatchDecision.MergeInto(best.id) else CardioMatchDecision.CreateNew
    }
}

/** The measured details Health Connect holds for one session window. Any may be missing. */
data class HcDetails(
    val type: CardioType,
    val startMs: Long,
    val endMs: Long,
    val distanceM: Double?,
    val avgHeartRate: Int?,
    val maxHeartRate: Int?,
    val activeKcal: Double?,
    val elevationGainM: Double?,
    val dataOrigin: String?,
)

/** The editable figures of a cardio record, as the merge sees them. */
data class CardioFigures(
    val type: CardioType,
    val startedAt: Long,
    val durationSec: Long,
    val distanceM: Double? = null,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val activeKcal: Double? = null,
    val elevationGainM: Double? = null,
)

data class MergeResult(val figures: CardioFigures, val syncedFields: Set<String>)

/**
 * Merging Health Connect details into a record.
 *
 * The person's own entries win: a figure they typed (or that is not marked as coming from Health Connect) is never overwritten.
 * A missing figure is filled from Health Connect and marked in the record's synced-field set, so a later sync may refresh it
 * if Health Connect revises it, until the person edits that figure (then [afterEdit] drops the mark). Type, notes and, for a
 * manual record, start and length are the person's. A record created from Health Connect marks [TIME] as synced as well.
 */
object CardioMerge {
    const val TIME = "time"
    const val DISTANCE = "distance"
    const val AVG_HR = "avgHr"
    const val MAX_HR = "maxHr"
    const val KCAL = "kcal"
    const val ELEVATION = "elevation"

    fun encode(fields: Set<String>): String = fields.sorted().joinToString(",")
    fun decode(text: String?): Set<String> = text.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    /** A new record straight from Health Connect: every figure it has is marked as synced. */
    fun fromHealthConnect(hc: HcDetails): MergeResult {
        val figures = CardioFigures(
            type = hc.type,
            startedAt = hc.startMs,
            durationSec = ((hc.endMs - hc.startMs) / 1000).coerceAtLeast(0),
            distanceM = hc.distanceM,
            avgHeartRate = hc.avgHeartRate,
            maxHeartRate = hc.maxHeartRate,
            activeKcal = hc.activeKcal,
            elevationGainM = hc.elevationGainM,
        )
        return MergeResult(figures, setOf(TIME) + marks(figures))
    }

    private fun marks(f: CardioFigures): Set<String> = buildSet {
        if (f.distanceM != null) add(DISTANCE)
        if (f.avgHeartRate != null) add(AVG_HR)
        if (f.maxHeartRate != null) add(MAX_HR)
        if (f.activeKcal != null) add(KCAL)
        if (f.elevationGainM != null) add(ELEVATION)
    }

    /** Fills or refreshes [existing] from [hc]; see the object's description for what is kept. */
    fun merge(existing: CardioFigures, synced: Set<String>, hc: HcDetails): MergeResult {
        val out = synced.toMutableSet()
        fun <T> pick(mark: String, mine: T?, theirs: T?): T? = when {
            theirs == null -> mine
            mine == null -> theirs.also { out += mark }
            mark in synced -> theirs
            else -> mine
        }
        var merged = existing.copy(
            distanceM = pick(DISTANCE, existing.distanceM, hc.distanceM),
            avgHeartRate = pick(AVG_HR, existing.avgHeartRate, hc.avgHeartRate),
            maxHeartRate = pick(MAX_HR, existing.maxHeartRate, hc.maxHeartRate),
            activeKcal = pick(KCAL, existing.activeKcal, hc.activeKcal),
            elevationGainM = pick(ELEVATION, existing.elevationGainM, hc.elevationGainM),
        )
        if (TIME in synced) {
            merged = merged.copy(startedAt = hc.startMs, durationSec = ((hc.endMs - hc.startMs) / 1000).coerceAtLeast(0))
        }
        return MergeResult(merged, out)
    }

    /** After the person edits a record: every figure they changed is theirs now, so it stops being refreshed from Health Connect. */
    fun afterEdit(synced: Set<String>, before: CardioFigures, after: CardioFigures): Set<String> {
        val out = synced.toMutableSet()
        if (before.startedAt != after.startedAt || before.durationSec != after.durationSec) out -= TIME
        if (before.distanceM != after.distanceM) out -= DISTANCE
        if (before.avgHeartRate != after.avgHeartRate) out -= AVG_HR
        if (before.maxHeartRate != after.maxHeartRate) out -= MAX_HR
        if (before.activeKcal != after.activeKcal) out -= KCAL
        if (before.elevationGainM != after.elevationGainM) out -= ELEVATION
        return out
    }
}

/** One session read from Health Connect with its measured details. */
data class HcImportItem(val ref: HcSessionRef, val details: HcDetails?)

/** What to write for one Health Connect session; [CardioImportPlanner] produces them, the data layer applies them. */
sealed interface CardioImportOp {
    val hcId: String

    /** A new cardio record from Health Connect. */
    data class Create(override val hcId: String, val details: HcDetails) : CardioImportOp

    /** Refresh an already linked record (idempotent re-sync). */
    data class Update(override val hcId: String, val cardioId: String, val details: HcDetails) : CardioImportOp

    /** Attach the id to a manual record and fill its gaps. */
    data class Merge(override val hcId: String, val cardioId: String, val details: HcDetails) : CardioImportOp

    /** Store the id on a strength workout; nothing else changes. */
    data class LinkStrength(override val hcId: String, val sessionId: String) : CardioImportOp
}

/** Turns a batch of Health Connect sessions into writes, applying [CardioMatching] and keeping the batch consistent with itself. */
object CardioImportPlanner {
    fun plan(items: List<HcImportItem>, cardio: List<ExistingCardio>, strength: List<ExistingStrength>): List<CardioImportOp> {
        var cardioNow = cardio
        var strengthNow = strength
        val ops = mutableListOf<CardioImportOp>()
        for (item in items.sortedWith(compareBy({ it.ref.startMs }, { it.ref.hcId }))) {
            val ref = item.ref
            when (val d = CardioMatching.decide(ref, cardioNow, strengthNow)) {
                is CardioMatchDecision.Skip -> Unit
                is CardioMatchDecision.LinkStrength -> {
                    ops += CardioImportOp.LinkStrength(ref.hcId, d.sessionId)
                    strengthNow = strengthNow.map { if (it.id == d.sessionId) it.copy(hcId = ref.hcId) else it }
                }
                is CardioMatchDecision.UpdateLinked -> item.details?.let { ops += CardioImportOp.Update(ref.hcId, d.cardioId, it) }
                is CardioMatchDecision.MergeInto -> item.details?.let {
                    ops += CardioImportOp.Merge(ref.hcId, d.cardioId, it)
                    cardioNow = cardioNow.map { c -> if (c.id == d.cardioId) c.copy(hcId = ref.hcId) else c }
                }
                CardioMatchDecision.CreateNew -> item.details?.let {
                    ops += CardioImportOp.Create(ref.hcId, it)
                    cardioNow = cardioNow + ExistingCardio(createdId(ref.hcId), ref.type, ref.startMs, ref.endMs, ref.hcId, deleted = false)
                }
            }
        }
        return ops
    }

    /** The id of a record created from Health Connect: derived from the Health Connect id, so two devices that import it agree. */
    fun createdId(hcId: String): String = "hc-cardio-$hcId"
}
