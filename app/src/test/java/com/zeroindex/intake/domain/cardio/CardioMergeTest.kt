package com.zeroindex.intake.domain.cardio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CardioMergeTest {
    private val t0 = 1_800_000_000_000L

    private val hc = HcDetails(
        type = CardioType.RUN, startMs = t0 + 60_000, endMs = t0 + 60_000 + 1_800_000,
        distanceM = 5200.0, avgHeartRate = 150, maxHeartRate = 178, activeKcal = 330.0, elevationGainM = 42.0, dataOrigin = "com.watch",
    )

    private val manual = CardioFigures(CardioType.RUN, startedAt = t0, durationSec = 1_790, distanceM = null)

    @Test fun missingFiguresAreFilledFromHealthConnectAndMarked() {
        val r = CardioMerge.merge(manual, emptySet(), hc)
        assertThat(r.figures.distanceM).isEqualTo(5200.0)
        assertThat(r.figures.avgHeartRate).isEqualTo(150)
        assertThat(r.figures.maxHeartRate).isEqualTo(178)
        assertThat(r.figures.activeKcal).isEqualTo(330.0)
        assertThat(r.figures.elevationGainM).isEqualTo(42.0)
        assertThat(r.syncedFields).containsExactly(CardioMerge.DISTANCE, CardioMerge.AVG_HR, CardioMerge.MAX_HR, CardioMerge.KCAL, CardioMerge.ELEVATION)
    }

    @Test fun thePersonsOwnFiguresTimesAndTypeAreKept() {
        val mine = CardioFigures(CardioType.WALK, startedAt = t0, durationSec = 1_790, distanceM = 4800.0, avgHeartRate = 140)
        val r = CardioMerge.merge(mine, emptySet(), hc)
        assertThat(r.figures.type).isEqualTo(CardioType.WALK)
        assertThat(r.figures.startedAt).isEqualTo(t0)
        assertThat(r.figures.durationSec).isEqualTo(1_790)
        assertThat(r.figures.distanceM).isEqualTo(4800.0)
        assertThat(r.figures.avgHeartRate).isEqualTo(140)
        // Only the gaps were filled.
        assertThat(r.figures.maxHeartRate).isEqualTo(178)
        assertThat(r.syncedFields).doesNotContain(CardioMerge.DISTANCE)
        assertThat(r.syncedFields).doesNotContain(CardioMerge.AVG_HR)
    }

    @Test fun aSecondSyncRefreshesWhatCameFromHealthConnectButNotWhatThePersonSet() {
        val first = CardioMerge.merge(CardioFigures(CardioType.RUN, t0, 1_790, avgHeartRate = 140), emptySet(), hc)
        val revised = hc.copy(distanceM = 5300.0, avgHeartRate = 155)
        val second = CardioMerge.merge(first.figures, first.syncedFields, revised)
        assertThat(second.figures.distanceM).isEqualTo(5300.0)
        // The heart rate was typed by the person, so it stays.
        assertThat(second.figures.avgHeartRate).isEqualTo(140)
    }

    @Test fun mergingTheSameDataTwiceChangesNothing() {
        val first = CardioMerge.merge(manual, emptySet(), hc)
        val second = CardioMerge.merge(first.figures, first.syncedFields, hc)
        assertThat(second).isEqualTo(first)
    }

    @Test fun healthConnectDataThatIsMissingNeverBlanksAFigure() {
        val first = CardioMerge.merge(manual, emptySet(), hc)
        val second = CardioMerge.merge(first.figures, first.syncedFields, hc.copy(distanceM = null, avgHeartRate = null))
        assertThat(second.figures.distanceM).isEqualTo(5200.0)
        assertThat(second.figures.avgHeartRate).isEqualTo(150)
    }

    @Test fun aRecordCreatedFromHealthConnectTakesItsTimesAndMarksEverything() {
        val r = CardioMerge.fromHealthConnect(hc)
        assertThat(r.figures.startedAt).isEqualTo(hc.startMs)
        assertThat(r.figures.durationSec).isEqualTo(1_800)
        assertThat(r.syncedFields).contains(CardioMerge.TIME)
        // Health Connect corrects its own times later.
        val moved = CardioMerge.merge(r.figures, r.syncedFields, hc.copy(startMs = hc.startMs + 30_000, endMs = hc.endMs + 90_000))
        assertThat(moved.figures.startedAt).isEqualTo(hc.startMs + 30_000)
        assertThat(moved.figures.durationSec).isEqualTo(1_860)
    }

    @Test fun editingATimeOrFigureStopsItBeingRefreshed() {
        val r = CardioMerge.fromHealthConnect(hc)
        val edited = r.figures.copy(startedAt = r.figures.startedAt - 600_000, durationSec = r.figures.durationSec + 600, distanceM = 5000.0)
        val synced = CardioMerge.afterEdit(r.syncedFields, r.figures, edited)
        assertThat(synced).doesNotContain(CardioMerge.TIME)
        assertThat(synced).doesNotContain(CardioMerge.DISTANCE)
        assertThat(synced).contains(CardioMerge.AVG_HR)
        val again = CardioMerge.merge(edited, synced, hc.copy(distanceM = 9000.0))
        assertThat(again.figures.distanceM).isEqualTo(5000.0)
        assertThat(again.figures.startedAt).isEqualTo(edited.startedAt)
    }

    @Test fun syncedFieldsEncodeAndDecode() {
        val set = setOf(CardioMerge.TIME, CardioMerge.KCAL)
        assertThat(CardioMerge.decode(CardioMerge.encode(set))).isEqualTo(set)
        assertThat(CardioMerge.decode(null)).isEmpty()
        assertThat(CardioMerge.decode("")).isEmpty()
    }
}
