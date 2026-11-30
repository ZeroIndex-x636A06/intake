package com.zeroindex.intake.data.task

import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Finds a task that was running when the app was force-stopped, as soon as the app is opened again, instead of waiting for
 * WorkManager to start the work again (about a minute later, during which the half-written export file kept growing).
 * The partial result is cleared and the "interrupted" failure is shown at once. The worker, when it does run again, finds the
 * task settled and does not repeat any of it. Tasks that are safe to repeat on their own are left to WorkManager.
 */
@Singleton
class InterruptedTaskSweeper @Inject constructor(
    private val manager: BackgroundTaskManager,
    private val runners: TaskRunners,
    private val notifier: TaskNotifier,
    private val inputs: TaskInputStore,
) {
    suspend fun sweep() {
        val tasks = runCatching { manager.observeAll().first() }.getOrNull() ?: return
        for (t in tasks) {
            if (t.kind.resumable || t.state.isFinished || t.id in manager.memory.live || inputs.isSettled(t.id)) continue
            val input = inputs.read(t.id) ?: continue
            runCatching { runners.forKind(t.kind).cleanupAfterInterruption(input) }
            inputs.markSettled(t.id)
            notifier.showFinished(
                t.copy(
                    state = TaskState.FAILED,
                    failure = INTERRUPTED,
                    retryable = true,
                    resultLink = null,
                ),
            )
        }
    }

    companion object {
        const val INTERRUPTED = "It was interrupted when the app was closed. Nothing was saved. Tap Retry to run it again."
    }
}
