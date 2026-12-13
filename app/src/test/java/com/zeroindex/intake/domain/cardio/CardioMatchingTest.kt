package com.zeroindex.intake.domain.cardio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardioMatchingTest {
    private val min = 60_000L
    private val t0 = 1_800_000_000_000L

    private fun hc(id: String, start: Long, lengthMin: Long, type: CardioType = CardioType.RUN, kind: HcKind = HcKind.CARDIO) =
        HcSessionRef(id, kind, type, start, start + lengthMin * min)

    private fun mine(id: String, start: Long, lengthMin: Long, type: CardioType = CardioType.RUN, hcId: String? = null, deleted: Boolean = false) =
        ExistingCardio(id, type, start, start + lengthMin * min, hcId, deleted)

    private fun strength(id: String, start: Long, lengthMin: Long, hcId: String? = null, deleted: Boolean = false) =
        ExistingStrength(id, start, start + lengthMin * min, hcId, deleted)

    // ---- the time rule ----

    @Test fun identicalRangesLineUp() {
        assertThat(CardioMatching.linesUp(t0, t0 + 30 * min, t0, t0 + 30 * min)).isTrue()
    }

    @Test fun halfOfTheShorterOverlappingIsEnough() {
        // 20 min run, a 60 min recording that covers 10 of those 20 minutes: exactly half of the shorter.
        assertThat(CardioMatching.linesUp(t0, t0 + 20 * min, t0 + 10 * min, t0 + 70 * min)).isTrue()
        // 9 of 20 minutes is less than half, and the starts are far apart.
        assertThat(CardioMatching.linesUp(t0, t0 + 20 * min, t0 + 11 * min, t0 + 71 * min)).isFalse()
    }

    @Test fun aShortSessionInsideALongOneLinesUpByTheShorterOne() {
        assertThat(CardioMatching.linesUp(t0, t0 + 90 * min, t0 + 30 * min, t0 + 50 * min)).isTrue()
    }

    @Test fun startingWithinFiveMinutesWithSimilarLengthLinesUpEvenWithLittleOverlapShare() {
        // The overlap is already more than half here; the start-and-length clause is the second route in.
        assertThat(CardioMatching.linesUp(t0, t0 + 40 * min, t0 + 5 * min, t0 + 45 * min)).isTrue()
    }

    @Test fun startsSixMinutesApartAndLengthsFarApartDoNotLineUp() {
        assertThat(CardioMatching.linesUp(t0, t0 + 10 * min, t0 + 9 * min, t0 + 60 * min)).isFalse()
    }

    @Test fun backToBackSessionsDoNotLineUp() {
        assertThat(CardioMatching.linesUp(t0, t0 + 30 * min, t0 + 30 * min, t0 + 60 * min)).isFalse()
        assertThat(CardioMatching.linesUp(t0, t0 + 30 * min, t0 + 31 * min, t0 + 61 * min)).isFalse()
    }

    @Test fun zeroLengthNeverLinesUp() {
        assertThat(CardioMatching.linesUp(t0, t0, t0, t0 + 30 * min)).isFalse()
    }

    // ---- type compatibility ----

    @Test fun compatibleTypes() {
        assertThat(CardioType.RUN.compatibleWith(CardioType.RUN)).isTrue()
        assertThat(CardioType.RUN.compatibleWith(CardioType.WALK)).isTrue()
        assertThat(CardioType.HIKE.compatibleWith(CardioType.WALK)).isTrue()
        assertThat(CardioType.OTHER.compatibleWith(CardioType.SWIM)).isTrue()
        assertThat(CardioType.SWIM.compatibleWith(CardioType.OTHER)).isTrue()
        assertThat(CardioType.RUN.compatibleWith(CardioType.CYCLE)).isFalse()
        assertThat(CardioType.ROW.compatibleWith(CardioType.ELLIPTICAL)).isFalse()
    }

    @Test fun anIncompatibleTypeAtTheSameTimeIsANewRecord() {
        val d = CardioMatching.decide(hc("h1", t0, 30, CardioType.CYCLE), listOf(mine("c1", t0, 30, CardioType.RUN)), emptyList())
        assertThat(d).isEqualTo(CardioMatchDecision.CreateNew)
    }

    @Test fun aManualRunMatchesAWatchWalkOfTheSameTime() {
        val d = CardioMatching.decide(hc("h1", t0, 30, CardioType.WALK), listOf(mine("c1", t0 + 2 * min, 28, CardioType.RUN)), emptyList())
        assertThat(d).isEqualTo(CardioMatchDecision.MergeInto("c1"))
    }

    // ---- decisions ----

    @Test fun noOverlapCreatesANewRecord() {
        val d = CardioMatching.decide(hc("h1", t0, 30), listOf(mine("c1", t0 + 5 * 60 * min, 30)), emptyList())
        assertThat(d).isEqualTo(CardioMatchDecision.CreateNew)
    }

    @Test fun theBestOverlapWinsWhenSeveralCandidatesLineUp() {
        val candidates = listOf(mine("loose", t0 + 20 * min, 30), mine("tight", t0 + 1 * min, 30))
        assertThat(CardioMatching.decide(hc("h1", t0, 30), candidates, emptyList())).isEqualTo(CardioMatchDecision.MergeInto("tight"))
    }

    @Test fun aRecordAlreadyLinkedToAnotherIdIsNotMergedIntoAgain() {
        // A phone and a watch recorded the same run: the second recording is not a new record.
        val d = CardioMatching.decide(hc("h2", t0, 30), listOf(mine("c1", t0, 30, hcId = "h1")), emptyList())
        assertThat(d).isInstanceOf(CardioMatchDecision.Skip::class.java)
    }

    @Test fun theSameHealthConnectIdUpdatesItsRecord() {
        val d = CardioMatching.decide(hc("h1", t0 + 90 * min, 30), listOf(mine("c1", t0, 30, hcId = "h1")), emptyList())
        assertThat(d).isEqualTo(CardioMatchDecision.UpdateLinked("c1"))
    }

    @Test fun aRecordDeletedHereIsNotBroughtBack() {
        val d = CardioMatching.decide(hc("h1", t0, 30), listOf(mine("c1", t0, 30, hcId = "h1", deleted = true)), emptyList())
        assertThat(d).isInstanceOf(CardioMatchDecision.Skip::class.java)
    }

    @Test fun aDeletedManualRecordIsNotAMatchCandidate() {
        val d = CardioMatching.decide(hc("h1", t0, 30), listOf(mine("c1", t0, 30, deleted = true)), emptyList())
        assertThat(d).isEqualTo(CardioMatchDecision.CreateNew)
    }

    // ---- strength ----

    @Test fun aStrengthSessionLinksToTheWorkoutAndNeverBecomesCardio() {
        val d = CardioMatching.decide(hc("h1", t0, 60, kind = HcKind.STRENGTH), listOf(mine("c1", t0, 60)), listOf(strength("w1", t0 + 3 * min, 55)))
        assertThat(d).isEqualTo(CardioMatchDecision.LinkStrength("w1"))
    }

    @Test fun aStrengthSessionWithNoWorkoutHereIsSkippedNotImported() {
        val d = CardioMatching.decide(hc("h1", t0, 60, kind = HcKind.STRENGTH), emptyList(), emptyList())
        assertThat(d).isInstanceOf(CardioMatchDecision.Skip::class.java)
    }

    @Test fun aLinkedStrengthWorkoutIsLeftAloneOnTheNextSync() {
        val d = CardioMatching.decide(hc("h1", t0, 60, kind = HcKind.STRENGTH), emptyList(), listOf(strength("w1", t0, 60, hcId = "h1")))
        assertThat(d).isInstanceOf(CardioMatchDecision.Skip::class.java)
    }

    @Test fun aCardioSessionDoesNotMergeIntoAStrengthWorkout() {
        val d = CardioMatching.decide(hc("h1", t0, 60), emptyList(), listOf(strength("w1", t0, 60)))
        assertThat(d).isEqualTo(CardioMatchDecision.CreateNew)
    }

    // ---- the planner and idempotent re-sync ----

    private fun details(ref: HcSessionRef, distanceM: Double? = 5000.0) = HcDetails(
        ref.type, ref.startMs, ref.endMs, distanceM, 150, 175, 320.0, 40.0, "com.watch",
    )

    @Test fun planningTheSameBatchAgainAfterApplyingItMakesNoNewRecords() {
        val a = hc("h1", t0, 30)
        val b = hc("h2", t0 + 24 * 60 * min, 45, CardioType.CYCLE)
        val items = listOf(a, b).map { HcImportItem(it, details(it)) }
        val manual = mine("c1", t0 + min, 29)

        val first = CardioImportPlanner.plan(items, listOf(manual), emptyList())
        assertThat(first.map { it::class }).containsExactly(CardioImportOp.Merge::class, CardioImportOp.Create::class)

        // Apply the plan the way the repository does, then run the same sync again.
        var cardio = listOf(manual)
        first.forEach { op ->
            cardio = when (op) {
                is CardioImportOp.Merge -> cardio.map { if (it.id == op.cardioId) it.copy(hcId = op.hcId) else it }
                is CardioImportOp.Create -> cardio + ExistingCardio(CardioImportPlanner.createdId(op.hcId), op.details.type, op.details.startMs, op.details.endMs, op.hcId, false)
                else -> cardio
            }
        }
        val second = CardioImportPlanner.plan(items, cardio, emptyList())
        assertThat(second.map { it::class }).containsExactly(CardioImportOp.Update::class, CardioImportOp.Update::class)
        assertThat(second.filterIsInstance<CardioImportOp.Create>()).isEmpty()
        assertThat((second.first() as CardioImportOp.Update).cardioId).isEqualTo("c1")
    }

    @Test fun twoRecordingsOfOneRunInOneBatchBecomeOneRecord() {
        val phone = hc("hp", t0, 30)
        val watch = hc("hw", t0 + min, 29)
        val ops = CardioImportPlanner.plan(listOf(phone, watch).map { HcImportItem(it, details(it)) }, emptyList(), emptyList())
        assertThat(ops).hasSize(1)
        assertThat(ops.single()).isInstanceOf(CardioImportOp.Create::class.java)
    }

    @Test fun aCreatedRecordHasAnIdDerivedFromTheHealthConnectId() {
        assertThat(CardioImportPlanner.createdId("abc")).isEqualTo("hc-cardio-abc")
    }

    @Test fun theStrengthLinkIsPlannedOnceAndThenSkipped() {
        val ref = hc("h1", t0, 60, kind = HcKind.STRENGTH)
        val item = HcImportItem(ref, null)
        val first = CardioImportPlanner.plan(listOf(item), emptyList(), listOf(strength("w1", t0, 60)))
        assertThat(first).containsExactly(CardioImportOp.LinkStrength("h1", "w1"))
        val second = CardioImportPlanner.plan(listOf(item), emptyList(), listOf(strength("w1", t0, 60, hcId = "h1")))
        assertThat(second).isEmpty()
    }
}
