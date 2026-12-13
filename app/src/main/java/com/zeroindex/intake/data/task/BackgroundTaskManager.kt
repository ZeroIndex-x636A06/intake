package com.zeroindex.intake.data.task

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.TaskCodec
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.WorkPhase
import com.zeroindex.intake.domain.task.WorkSnapshot
import com.zeroindex.intake.work.BackgroundTaskWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The single entry point for long actions. [start] runs one as expedited work (a foreground service of type dataSync with a
 * progress notification), and [observe] gives every screen the same live [BackgroundTask] from WorkManager, so a screen
 * that is opened again, or reached from the notification, picks the progress straight back up.
 *
 * A task only ever starts from a call here, which only happens from a person's tap. Nothing is queued by itself and nothing
 * is started again by itself (the worker never returns "retry"): Retry is another tap.
 */
@Singleton
class BackgroundTaskManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val inputs: TaskInputStore,
    val memory: TaskMemory,
    private val notifier: TaskNotifier,
) {
    private val workManager get() = WorkManager.getInstance(context)
    private val prefs = runCatching { context.getSharedPreferences("background_tasks", Context.MODE_PRIVATE) }.getOrNull()

    private val _permissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when a task starts and the person has not yet been asked for the notification permission (Android 13 and later). */
    val permissionRequests: SharedFlow<Unit> = _permissionRequests

    /**
     * Starts a task unless one of the same kind and key is already running. [secret] (a passphrase) is kept in memory only.
     * Returns the task id, or null when it was not started.
     */
    fun start(kind: TaskKind, key: String, title: String, params: Map<String, String> = emptyMap(), secret: CharArray? = null, replace: Boolean = false): String? {
        // The earlier result of this kind (a failed export with Retry, a backup waiting for review) is out of date now.
        notifier.clearStale(kind, key)
        val uuid = UUID.randomUUID()
        val id = uuid.toString()
        memory.live.add(id)
        inputs.write(id, TaskInput(kind.key, key, title, params))
        secret?.let { memory.putSecret(secretKey(kind, key), it) }
        val built = OneTimeWorkRequestBuilder<BackgroundTaskWorker>()
            .setId(uuid)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(Data.Builder().putString(BackgroundTaskWorker.K_ID, id).build())
            .apply { TaskCodec.tags(id, kind, key, title).forEach(::addTag) }
            .build()
        workManager.enqueueUniqueWork(TaskCodec.uniqueName(kind, key), if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, built)
        inputs.sweep(System.currentTimeMillis())
        askForNotificationsOnce()
        return id
    }

    /** Retry: another explicit tap. The input of a failed task is kept for exactly this. */
    fun retry(taskId: String): Boolean {
        val input = inputs.read(taskId) ?: return false
        val kind = TaskKind.fromKey(input.kind) ?: return false
        inputs.delete(taskId)
        return start(kind, input.key, input.title, input.params, replace = true) != null
    }

    fun cancel(taskId: String) {
        runCatching { workManager.cancelWorkById(UUID.fromString(taskId)) }
        inputs.delete(taskId)
    }

    /** Drops a finished task's leftovers (its kept input and result) when the person dismisses it. */
    fun dismiss(task: BackgroundTask, keepInput: Boolean = false) {
        if (!keepInput) inputs.delete(task.id)
        inputs.clearResult(task.kind, task.key)
    }

    /** True when a failed task's kept input exists, so Retry can still start it. */
    fun canRetry(taskId: String): Boolean = inputs.read(taskId) != null

    /** Whether the person already saw this finished task's result in the app (shown or dismissed). */
    fun wasHandled(taskId: String): Boolean = runCatching { prefs?.getStringSet(KEY_HANDLED, emptySet())?.contains(taskId) }.getOrNull() ?: false

    fun markHandled(taskId: String) {
        runCatching {
            val now = prefs?.getStringSet(KEY_HANDLED, emptySet()).orEmpty().toMutableList()
            now.remove(taskId); now.add(taskId)
            prefs?.edit()?.putStringSet(KEY_HANDLED, now.takeLast(50).toSet())?.apply()
        }
    }

    /** Dismissing a failed task for good: its kept input goes, and its input is returned so the caller can remove what it left behind. */
    fun discard(taskId: String): TaskInput? {
        val input = inputs.read(taskId)
        inputs.delete(taskId)
        markHandled(taskId)
        // Dismissing in the page takes the failure notification down too, so its Retry cannot be tapped on a task that is gone (Q18-3).
        notifier.clear(taskId)
        return input
    }

    /** The person dealt with a finished task's result (for example a backup review was imported or dropped). */
    fun clearNotifications(kind: TaskKind, key: String) = notifier.clearStale(kind, key)

    fun result(kind: TaskKind, key: String): String? = inputs.result(kind, key)

    fun observeAll(): Flow<List<BackgroundTask>> =
        workManager.getWorkInfosByTagFlow(TaskCodec.TAG_ALL).map { infos ->
            TaskCodec.latestPerKey(infos.mapNotNull { TaskCodec.toTask(it.toSnapshot()) })
        }.distinctUntilChanged()

    fun observe(kind: TaskKind, key: String): Flow<BackgroundTask?> =
        observeAll().map { list -> list.firstOrNull { it.kind == kind && it.key == key } }.distinctUntilChanged()

    fun observeKind(kind: TaskKind): Flow<List<BackgroundTask>> =
        observeAll().map { list -> list.filter { it.kind == kind } }.distinctUntilChanged()

    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val asked = runCatching { prefs?.getBoolean(KEY_ASKED, false) }.getOrNull() ?: false
        if (asked) return
        runCatching { prefs?.edit()?.putBoolean(KEY_ASKED, true)?.apply() }
        _permissionRequests.tryEmit(Unit)
    }

    private fun WorkInfo.toSnapshot() = WorkSnapshot(
        id = id.toString(),
        phase = when (state) {
            WorkInfo.State.ENQUEUED -> WorkPhase.ENQUEUED
            WorkInfo.State.RUNNING -> WorkPhase.RUNNING
            WorkInfo.State.SUCCEEDED -> WorkPhase.SUCCEEDED
            WorkInfo.State.FAILED -> WorkPhase.FAILED
            WorkInfo.State.BLOCKED -> WorkPhase.BLOCKED
            WorkInfo.State.CANCELLED -> WorkPhase.CANCELLED
        },
        progress = progress.keyValueMap,
        output = outputData.keyValueMap,
        tags = tags,
    )

    companion object {
        private const val KEY_HANDLED = "handled_task_ids"
        private const val KEY_ASKED = "notification_permission_asked"
        fun secretKey(kind: TaskKind, key: String) = "${kind.key}:$key"
    }
}
