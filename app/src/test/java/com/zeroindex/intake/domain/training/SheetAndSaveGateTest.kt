package com.zeroindex.intake.domain.training

import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.training.ExerciseFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetAndSaveGateTest {

    @Test fun listKeepsScrollPushedPastItsEnd() {
        assertEquals(-40f, SheetScrollRule.swallow(-40f), 0f)
        assertEquals(-3000f, SheetScrollRule.swallow(-3000f), 0f)
    }

    @Test fun listLetsTheSheetHaveScrollPulledPastItsStart() {
        assertEquals(0f, SheetScrollRule.swallow(25f), 0f)
        assertEquals(0f, SheetScrollRule.swallow(0f), 0f)
    }

    @Test fun gateRefusesASecondSaveUntilTheFirstEnds() {
        val gate = SubmitGate()
        assertTrue(gate.tryEnter())
        assertTrue(gate.isBusy)
        assertFalse(gate.tryEnter())
        gate.leave()
        assertFalse(gate.isBusy)
        assertTrue(gate.tryEnter())
    }

    @Test fun runOnceRunsOneBlockAndIgnoresTheDoubleTap() = runBlocking {
        val gate = SubmitGate()
        var runs = 0
        val release = CompletableDeferred<Unit>()
        val first = async { gate.runOnce { runs++; release.await(); "saved" } }
        yield()
        val second = gate.runOnce { runs++; "again" }
        assertNull(second)
        release.complete(Unit)
        assertEquals("saved", first.await())
        assertEquals(1, runs)
        assertEquals("next", gate.runOnce { "next" })
    }

    @Test fun runOnceReleasesTheGateWhenTheSaveFails() = runBlocking {
        val gate = SubmitGate()
        runCatching { gate.runOnce { error("disk full") } }
        assertFalse(gate.isBusy)
        assertEquals("ok", gate.runOnce { "ok" })
    }

    private fun ex(name: String, muscle: String = "chest", equipment: String = "") =
        ExerciseEntity(name = name, primaryMuscle = muscle, equipment = equipment, createdAt = 0, updatedAt = 0)

    @Test fun filterSortsByNameIgnoringCaseAndMatchesEveryWord() {
        val list = listOf(ex("bench press", equipment = "barbell"), ex("Arnold press", "shoulders", "dumbbell"), ex("Cable fly", equipment = "cable"))
        assertEquals(listOf("Arnold press", "bench press", "Cable fly"), ExerciseFilter.apply(list, "", null, null).map { it.name })
        assertEquals(listOf("bench press"), ExerciseFilter.apply(list, "PRESS barbell", null, null).map { it.name })
        assertEquals(listOf("Arnold press"), ExerciseFilter.apply(list, "", "shoulders", null).map { it.name })
        assertEquals(listOf("Cable fly"), ExerciseFilter.apply(list, "chest", null, "cable").map { it.name })
        assertTrue(ExerciseFilter.apply(list, "zzz", null, null).isEmpty())
    }
}
