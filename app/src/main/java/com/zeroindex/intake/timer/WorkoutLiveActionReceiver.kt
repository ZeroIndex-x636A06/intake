package com.zeroindex.intake.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zeroindex.intake.data.repository.TrainingRepository
import com.zeroindex.intake.domain.task.PlannedSet
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The "Log set" button of the workout's live update. It logs the planned set (the weight and reps the notification shows)
 * through [TrainingRepository.logSet], the call the workout screen uses, then starts the rest the same way the screen does.
 *
 * Nothing is logged unless the tap still matches the set the notification is about, the workout is still in progress and
 * the same tap was not already taken (see [WorkoutLiveUpdate.claimLogSet]). No network and no AI are involved.
 */
@AndroidEntryPoint
class WorkoutLiveActionReceiver : BroadcastReceiver() {
    @Inject lateinit var training: TrainingRepository

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_LOG_SET) return
        val sessionId = intent.getStringExtra(EXTRA_SESSION) ?: return
        val tapped = PlannedSet(
            exerciseId = intent.getStringExtra(EXTRA_EXERCISE) ?: return,
            programExerciseId = intent.getStringExtra(EXTRA_PROGRAM_EXERCISE),
            setIndex = intent.getIntExtra(EXTRA_SET_INDEX, -1).takeIf { it >= 0 } ?: return,
            weightKg = intent.getDoubleExtra(EXTRA_WEIGHT_KG, -1.0).takeIf { it >= 0.0 } ?: return,
            reps = intent.getIntExtra(EXTRA_REPS, 0).takeIf { it > 0 } ?: return,
        )
        val app = context.applicationContext
        val snapshot = WorkoutLiveUpdate.claimLogSet(sessionId, tapped) ?: return
        val pending = goAsync()
        scope.launch {
            try {
                training.logSet(
                    sessionId = sessionId,
                    exerciseId = tapped.exerciseId,
                    programExerciseId = tapped.programExerciseId,
                    setIndex = tapped.setIndex,
                    weightKg = tapped.weightKg,
                    reps = tapped.reps,
                    rpe = null,
                    isWarmup = false,
                    isFailure = false,
                    restTakenSec = null,
                )
                WorkoutLiveUpdate.afterLogged(app, snapshot)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_LOG_SET = "com.zeroindex.intake.timer.LOG_SET"
        const val EXTRA_SESSION = "session"
        const val EXTRA_EXERCISE = "exercise"
        const val EXTRA_PROGRAM_EXERCISE = "program_exercise"
        const val EXTRA_SET_INDEX = "set_index"
        const val EXTRA_WEIGHT_KG = "weight_kg"
        const val EXTRA_REPS = "reps"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
