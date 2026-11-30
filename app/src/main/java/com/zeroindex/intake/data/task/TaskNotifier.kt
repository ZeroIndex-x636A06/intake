package com.zeroindex.intake.data.task

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import com.zeroindex.intake.R
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.MenuImportStages
import com.zeroindex.intake.domain.task.NotificationSpec
import com.zeroindex.intake.domain.task.StaleNotifications
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.TaskNotificationText
import com.zeroindex.intake.domain.task.TaskProgress
import com.zeroindex.intake.domain.task.TaskState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one "Background tasks" notification channel, and the notifications on it: a running task (title, stage, progress bar,
 * Cancel), then a "done" or "failed" one that replaces it (failed has Retry). On Android 16 and later a running task asks to
 * be a promoted live update (status-bar chip, lock screen); where that is off or unavailable it is the ordinary
 * notification. Without the notification permission every call is a harmless no-op and the work carries on.
 */
@SuppressLint("MissingPermission") // every notify is behind canNotify(), and failures are caught
@Singleton
class TaskNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    private val manager get() = NotificationManagerCompat.from(context)

    fun ensureChannel() {
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Background tasks", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Progress of long actions such as a menu import, an export or a download, and when they finish."
                setShowBadge(false)
            },
        )
    }

    fun runningId(taskId: String) = RUNNING_BASE + (taskId.hashCode() and 0xFFFF)
    fun finishedId(taskId: String) = FINISHED_BASE + (taskId.hashCode() and 0xFFFF)

    /** What the worker hands to the foreground service. Type "dataSync": the work moves data (files, network, the database). */
    fun foregroundInfo(task: BackgroundTask, settled: Boolean = false): ForegroundInfo {
        ensureChannel()
        // A settled task shows its failure text without a Cancel button or a progress bar (the work ends at once).
        val spec = if (settled) TaskNotificationText.forTask(task) ?: TaskNotificationText.running(task) else TaskNotificationText.running(task)
        return ForegroundInfo(
            runningId(task.id),
            build(task, spec),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    fun showRunning(task: BackgroundTask) {
        if (!canNotify()) return
        ensureChannel()
        runCatching { manager.notify(runningId(task.id), build(task, TaskNotificationText.running(task))) }
    }

    /**
     * Replaces the running notification by the done or failed one, and cancels the older finished notifications this one
     * makes out of date (see [StaleNotifications]). A cancelled task leaves nothing in the tray.
     */
    fun showFinished(task: BackgroundTask) {
        runCatching { manager.cancel(runningId(task.id)) }
        clearStale(task.kind, task.key)
        val spec = TaskNotificationText.forTask(task)
        if (spec == null || task.state == TaskState.CANCELLED || !canNotify()) return
        ensureChannel()
        runCatching { manager.notify(StaleNotifications.tag(task.kind, task.key), finishedId(task.id), build(task, spec)) }
    }

    /** A task of this kind is starting, or its result was dealt with: its earlier finished notifications are out of date. */
    fun clearStale(kind: TaskKind, key: String) {
        runCatching {
            finishedNotifications().filter { StaleNotifications.isStale(it.tag, kind, key) }.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    fun clear(taskId: String) {
        runCatching {
            manager.cancel(runningId(taskId))
            val id = finishedId(taskId)
            manager.activeNotifications.filter { it.id == id }.forEach { manager.cancel(it.tag, it.id) }
        }
    }

    private fun finishedNotifications() =
        manager.activeNotifications.filter { it.id in FINISHED_BASE until FINISHED_BASE + ID_SPAN }

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Promotion is requested only while the person has it allowed for this app; otherwise the notification is the ordinary one. */
    private fun canPromote(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        return runCatching {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).canPostPromotedNotifications()
        }.getOrDefault(false)
    }

    fun build(task: BackgroundTask, spec: NotificationSpec): Notification {
        val link = if (task.state.isFinished) task.resultLink ?: TaskLink.forRunning(task.kind, task.key) else TaskLink.forRunning(task.kind, task.key)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle(spec.title)
            .setContentText(TaskNotificationText.nonRepeating(spec, task.state.isFinished))
            .setOnlyAlertOnce(true)
            .setOngoing(spec.ongoing)
            .setAutoCancel(!spec.ongoing)
            .setCategory(if (spec.ongoing) NotificationCompat.CATEGORY_PROGRESS else NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openApp(task.id, link))
        val accent = com.zeroindex.intake.domain.theme.NotificationAccent.argb()
        accent?.let { builder.setColor(it) }
        if (spec.ongoing) {
            builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                // Android 16: a segmented bar. The stages of a menu import are its segments; everything else is one segment.
                val segments = segmentsFor(task.kind)
                val style = NotificationCompat.ProgressStyle()
                    .setProgressSegments(segments.map { NotificationCompat.ProgressStyle.Segment(it).also { seg -> accent?.let { c -> seg.setColor(c) } } })
                    .setProgressIndeterminate(spec.indeterminate)
                if (!spec.indeterminate) style.setProgress(((task.progress as? TaskProgress.Determinate)?.fraction ?: 0f).times(TaskProgress.PERMILLE).toInt())
                builder.setStyle(style)
                if (canPromote()) {
                    builder.setRequestPromotedOngoing(true)
                    spec.chip?.let { builder.setShortCriticalText(it) }
                }
            } else {
                builder.setProgress(spec.progressMax, spec.progressValue, spec.indeterminate)
            }
            builder.addAction(0, "Cancel", WorkManager.getInstance(context).createCancelPendingIntent(UUID.fromString(task.id)))
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(TaskNotificationText.nonRepeating(spec, true)))
            if (spec.showRetry) builder.addAction(0, "Retry", retryIntent(task.id, link))
            // Swiping the failure away counts as Dismiss: the empty partial file goes and the kept input is dropped (Q17-2, Q18-3).
            if (task.state == TaskState.FAILED) builder.setDeleteIntent(dismissIntent(task.id))
        }
        return builder.build()
    }

    private fun segmentsFor(kind: TaskKind): List<Int> =
        if (kind == TaskKind.MENU_IMPORT) MenuImportStages.plan.segmentLengths() else listOf(TaskProgress.PERMILLE.toInt())

    private fun openApp(taskId: String, link: String): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            putExtra(EXTRA_OPEN, link)
        } ?: Intent()
        return PendingIntent.getActivity(
            context, taskId.hashCode(), launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun retryIntent(taskId: String, link: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        taskId.hashCode(),
        Intent(context, TaskActionReceiver::class.java).setAction(TaskActionReceiver.ACTION_RETRY)
            .putExtra(TaskActionReceiver.EXTRA_TASK_ID, taskId).putExtra(TaskActionReceiver.EXTRA_LINK, link),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun dismissIntent(taskId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        taskId.hashCode() xor DISMISS_SALT,
        Intent(context, TaskActionReceiver::class.java).setAction(TaskActionReceiver.ACTION_DISMISS).putExtra(TaskActionReceiver.EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /**
     * Retry was tapped on a notification whose task was already dismissed or handled, so there is nothing to run again. The
     * stale one is replaced by a short note that opens the screen where the person can start it afresh (an activity cannot be
     * started from the receiver itself on current Android, so the note's tap does it).
     */
    fun showRetryUnavailable(taskId: String, link: String) {
        clear(taskId)
        if (!canNotify()) return
        ensureChannel()
        val note = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle("Nothing to retry")
            .setContentText("That one was already dismissed. Tap to open it and start again.")
            .setAutoCancel(true)
            .setTimeoutAfter(NOTE_TIMEOUT_MS)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openApp(taskId, link))
            .build()
        runCatching { manager.notify(finishedId(taskId), note) }
    }

    companion object {
        const val CHANNEL_ID = "background-tasks"
        private const val RUNNING_BASE = 4_000_000
        private const val FINISHED_BASE = 4_100_000
        private const val ID_SPAN = 0x10000
        private const val DISMISS_SALT = 0x5A5A
        private const val NOTE_TIMEOUT_MS = 15_000L

        /** Same extra the coach notification uses; the app reads it on launch (see IntakeApp). */
        const val EXTRA_OPEN = "intake_open"
    }
}
