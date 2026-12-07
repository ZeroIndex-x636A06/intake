package com.zeroindex.intake.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.zeroindex.intake.data.task.TaskInput
import com.zeroindex.intake.data.task.InterruptedTaskSweeper
import com.zeroindex.intake.data.task.TaskInputStore
import com.zeroindex.intake.data.task.TaskMemory
import com.zeroindex.intake.data.task.TaskNotifier
import com.zeroindex.intake.data.task.TaskRunners
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.ProgressThrottle
import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskCodec
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskOutcome
import com.zeroindex.intake.domain.task.TaskState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Runs one long action ([TaskRunners]) as expedited work with a foreground notification of type dataSync. Progress goes to
 * two places from the same numbers: WorkManager's progress data (every screen observes it) and the notification.
 *
 * It never returns "retry": a failure is final and a person taps Retry. If the process was ended mid-task and Android starts
 * the work again, a kind that is not safe to repeat on its own (it calls an AI model, or needed a passphrase held in memory)
 * fails cleanly with a plain sentence instead of running again; the ones that are safe ([TaskKind.resumable]) just run again.
 */
@HiltWorker
class BackgroundTaskWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val runners: TaskRunners,
    private val notifier: TaskNotifier,
    private val inputs: TaskInputStore,
    private val memory: TaskMemory,
) : CoroutineWorker(context, params) {

    private val taskId: String get() = inputData.getString(K_ID).orEmpty()

    /** Needed before Android 12 for expedited work; from 12 on it is used when the quota says run as foreground. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val input = inputs.read(taskId)
        // A task the sweeper already settled is about to return its failure at once. Its foreground notification must not
        // read "Starting" with Cancel beside the failure that is already showing (Q19-5): it says the failure instead.
        if (input != null && inputs.isSettled(taskId)) {
            return notifier.foregroundInfo(taskOf(input, TaskOutcome.Failed(InterruptedTaskSweeper.INTERRUPTED), TaskState.FAILED), settled = true)
        }
        return notifier.foregroundInfo(taskOf(input, null, TaskState.RUNNING))
    }

    override suspend fun doWork(): Result {
        val input = inputs.read(taskId)
        val kind = TaskKind.fromKey(input?.kind)
        if (input == null || kind == null) {
            return Result.failure(TaskCodec.outputMap(TaskOutcome.Failed("The task's details were lost. Start it again.", retryable = false)).toData())
        }
        if ((runAttemptCount > 0 || inputs.isSettled(taskId)) && !kind.resumable) {
            val failed = TaskOutcome.Failed(InterruptedTaskSweeper.INTERRUPTED)
            // The sweep at app start usually got here first: then the file is already cleared and the failure already shown.
            if (!inputs.isSettled(taskId)) {
                runners.forKind(kind).cleanupAfterInterruption(input)
                inputs.markSettled(taskId)
                notifier.showFinished(taskOf(input, failed, TaskState.FAILED))
            }
            return Result.failure(TaskCodec.outputMap(failed).toData())
        }
        memory.live.add(taskId)
        // The marker the sweeper reads at the next app start if this process is ended before the task finishes.
        inputs.markRunning(taskId)
        try {
            return runTask(input, kind)
        } finally {
            inputs.clearRunning(taskId)
            memory.live.remove(taskId)
        }
    }

    private suspend fun runTask(input: TaskInput, kind: TaskKind): Result {
        // A foreground notification keeps the work alive in the background. If the system will not allow one right now,
        // the work still runs and the in-app progress still shows.
        runCatching { setForeground(notifier.foregroundInfo(taskOf(input, null, TaskState.RUNNING))) }
            .onFailure { Log.w(TAG, "No foreground notification for the task: ${it.javaClass.simpleName}") }

        val throttle = ProgressThrottle()
        // The progress data is read by screens; it is written less often than the loop reports (a 500-dish match would
        // otherwise be 500 database writes).
        val dataThrottle = ProgressThrottle(minIntervalMs = 250, minStep = 0.01f)
        var last: StageUpdate? = null
        val report: (StageUpdate) -> Unit = { update ->
            last = update
            if (dataThrottle.shouldPublish(System.currentTimeMillis(), update.stage, update.progress)) {
                setProgressAsync(TaskCodec.progressMap(update).toData())
            }
            if (throttle.shouldPublish(System.currentTimeMillis(), update.stage, update.progress)) {
                notifier.showRunning(taskOf(input, null, TaskState.RUNNING, update))
            }
        }
        val outcome = try {
            runners.forKind(kind).run(taskId, input, report)
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                // A half-written result (an export file) goes too; the runner removed it already when it could.
                runCatching { runners.forKind(kind).cleanupAfterInterruption(input) }
                notifier.clear(taskId)
                inputs.delete(taskId)
            }
            throw e
        } catch (e: Throwable) {
            // Throwable: an out-of-memory Error would otherwise end the worker with no reason and no notification.
            Log.w(TAG, "Task ${kind.key} failed", e)
            runCatching { runners.forKind(kind).cleanupAfterInterruption(input) }
            val reason = if (e is OutOfMemoryError) "${kind.label} ran out of memory. Nothing was saved." else "${kind.label} could not finish. Nothing was saved."
            TaskOutcome.Failed(reason)
        }
        return finish(input, outcome, last)
    }

    private fun finish(input: TaskInput, outcome: TaskOutcome, last: StageUpdate?): Result {
        val state = if (outcome is TaskOutcome.Done) TaskState.DONE else TaskState.FAILED
        notifier.showFinished(taskOf(input, outcome, state, last))
        // A finished task's input is not needed again; a failed one keeps it so Retry can start it again.
        if (outcome is TaskOutcome.Done || (outcome as? TaskOutcome.Failed)?.retryable == false) inputs.delete(taskId)
        val data = TaskCodec.outputMap(outcome).toData()
        return if (outcome is TaskOutcome.Done) Result.success(data) else Result.failure(data)
    }

    private fun taskOf(input: TaskInput?, outcome: TaskOutcome?, state: TaskState, update: StageUpdate? = null): BackgroundTask {
        val kind = TaskKind.fromKey(input?.kind) ?: TaskKind.MENU_IMPORT
        return BackgroundTask(
            id = taskId,
            kind = kind,
            key = input?.key.orEmpty(),
            title = input?.title ?: kind.label,
            stage = update?.stage ?: "Starting",
            progress = update?.progress ?: com.zeroindex.intake.domain.task.TaskProgress.Indeterminate,
            chip = update?.chip,
            state = state,
            summary = (outcome as? TaskOutcome.Done)?.summary,
            resultLink = (outcome as? TaskOutcome.Done)?.link ?: (outcome as? TaskOutcome.Failed)?.link,
            failure = (outcome as? TaskOutcome.Failed)?.reason,
            retryable = (outcome as? TaskOutcome.Failed)?.retryable ?: false,
        )
    }

    private fun Map<String, Any>.toData(): Data = workDataOf(*map { it.key to it.value }.toTypedArray())

    companion object {
        const val K_ID = "task_id"
        private const val TAG = "BackgroundTaskWorker"
    }
}
