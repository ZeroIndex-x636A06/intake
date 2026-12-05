package com.zeroindex.intake.ui.screens.workout

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.db.entity.ProgramExerciseEntity
import com.zeroindex.intake.data.db.entity.SetLogEntity
import com.zeroindex.intake.data.repository.ExercisePrescription
import com.zeroindex.intake.domain.training.Prescription
import com.zeroindex.intake.domain.training.TrainText
import org.junit.Test

/** The owner's workout: Deadlift twice (1 x 5, then 2 x 8) among seven entries and 20 planned sets (O29-1 to O29-3). */
class ActiveWorkoutUiStateTest {
    private fun ex(id: String, name: String) = ExerciseEntity(id = id, name = name, primaryMuscle = "legs", defaultRestSec = 60, createdAt = 0, updatedAt = 0)
    private fun entry(peId: String, e: ExerciseEntity, sets: Int, reps: Int, order: Int) = ExercisePrescription(
        programExercise = ProgramExerciseEntity(
            id = peId, programDayId = "d", exerciseId = e.id, displayOrder = order, targetSets = sets,
            targetRepsMin = reps, targetRepsMax = reps, restSec = 60, createdAt = 0, updatedAt = 0,
        ),
        exercise = e,
        prescription = Prescription(0.0, sets, reps, reps, reason = ""),
        ruleError = null,
        lastSession = emptyList(),
    )

    private val dead = ex("dead", "Deadlift")
    private val program = listOf(
        entry("p1", dead, 1, 5, 0),
        entry("p2", dead, 2, 8, 1),
        entry("p3", ex("lp", "Leg press"), 4, 10, 2),
        entry("p4", ex("ghr", "Glute Ham Raise"), 3, 8, 3),
        entry("p5", ex("le", "Leg extension"), 3, 8, 4),
        entry("p6", ex("cr", "Seated calf raise"), 4, 15, 5),
        entry("p7", ex("rc", "Roman Chair Leg Raise"), 3, 10, 6),
    )

    private fun set(id: String, exerciseId: String, peId: String?, idx: Int, at: Long) = SetLogEntity(
        id = id, sessionId = "s", exerciseId = exerciseId, programExerciseId = peId, setIndex = idx,
        weightKg = 43.0, reps = 5, completedAt = at, createdAt = at, updatedAt = at,
    )

    @Test
    fun `the plan totals 20 sets and two logged sets read as set 3 of 20`() {
        val state = ActiveWorkoutUiState(
            prescriptions = program,
            loggedSets = listOf(set("a", "dead", "p1", 0, 1), set("b", "dead", "p2", 0, 2)),
        )
        assertThat(state.totalSets).isEqualTo(20)
        assertThat(state.doneSets).isEqualTo(2)
        assertThat(TrainText.setsProgress(state.doneSets, state.totalSets)).isEqualTo("set 3 of 20")
    }

    @Test
    fun `each deadlift entry keeps its own sets and the current entry follows`() {
        val state = ActiveWorkoutUiState(
            prescriptions = program,
            loggedSets = listOf(set("a", "dead", "p1", 0, 1), set("b", "dead", "p2", 0, 2), set("c", "dead", "p2", 1, 3)),
        )
        assertThat(state.setsFor(program[0]).map { it.id }).containsExactly("a")
        assertThat(state.setsFor(program[1]).map { it.id }).containsExactly("b", "c").inOrder()
        // Both deadlift entries are done: the current one is Leg press, and Up next starts there.
        assertThat(state.currentIndex).isEqualTo(2)
        assertThat(state.upNext?.exerciseName).isEqualTo("Leg press")
        assertThat(state.upNext?.setNumber).isEqualTo(1)
    }

    @Test
    fun `an entry with one set logged is not done and keeps being the current one`() {
        val state = ActiveWorkoutUiState(
            prescriptions = program,
            loggedSets = listOf(set("a", "dead", "p1", 0, 1), set("b", "dead", "p2", 0, 2)),
        )
        assertThat(state.currentIndex).isEqualTo(1)
        assertThat(state.upNext?.exerciseName).isEqualTo("Deadlift")
        assertThat(state.upNext?.setNumber).isEqualTo(2)
    }

    @Test
    fun `old sets with no entry count for the first entry of the exercise`() {
        val state = ActiveWorkoutUiState(prescriptions = program, loggedSets = listOf(set("a", "dead", null, 0, 1)))
        assertThat(state.setsFor(program[0])).hasSize(1)
        assertThat(state.setsFor(program[1])).isEmpty()
        assertThat(state.totalSets).isEqualTo(20)
    }

    @Test
    fun `extra sets are per entry`() {
        val state = ActiveWorkoutUiState(prescriptions = program, extraRows = mapOf("p2" to 1))
        assertThat(state.totalSets).isEqualTo(21)
    }
}
