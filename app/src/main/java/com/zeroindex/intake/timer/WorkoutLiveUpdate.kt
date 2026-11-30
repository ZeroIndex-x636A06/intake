package com.zeroindex.intake.timer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zeroindex.intake.R
import com.zeroindex.intake.domain.task.EntryProgress
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.WorkoutLiveText

/**
 * The workout's notification, which is also the rest timer's notification: one notification (id [NOTIFICATION_ID]) shows the
 * workout while it runs and the countdown while a rest runs. On Android 16 and later it asks to be a promoted live update
 * (status-bar chip, lock screen); where that is off or unavailable it is the ordinary ongoing notification.
 *
 * It is posted when the workout's state changes (a set logged, an exercise picked, paused), never every second: the elapsed
 * time and the rest countdown tick on their own through the notification's chronometer.
 */
object WorkoutLiveUpdate {
    const val NOTIFICATION_ID = 3001
    const val CHANNEL_ID = "timers"

    /** What the notification shows between rests. */
    data class Snapshot(
        val sessionId: String,
        val workoutName: String,
        val exercise: String?,
        val entries: List<EntryProgress>,
        val currentIndex: Int,
        val startedAtMs: Long,
        val pausedMs: Long,
        /** The wall-clock time the pause began, or null when the workout is running. */
        val pausedSince: Long?,
    )

    @Volatile private var last: Snapshot? = null

    /** The workout's state changed. Shows it, unless a rest is counting down (the rest notification owns the slot until it ends). */
    fun update(context: Context, snapshot: Snapshot) {
        last = snapshot
        if (TimerService.state.value.let { it.running || it.paused }) return
        post(context, build(context, snapshot, rest = null))
    }

    /** The workout ended or was discarded. */
    fun clear(context: Context) {
        last = null
        manager(context).cancel(NOTIFICATION_ID)
    }

    /** A rest ended or was stopped: the workout notification comes back. */
    fun restore(context: Context) {
        last?.let { post(context, build(context, it, rest = null)) } ?: manager(context).cancel(NOTIFICATION_ID)
    }

    /** The rest countdown: same notification slot, same workout context, a countdown chronometer. */
    fun buildRest(context: Context, label: String, remainingSeconds: Int, paused: Boolean): Notification =
        build(context, last, TimerState(label = label, remainingSeconds = remainingSeconds, running = !paused, paused = paused))

    private fun build(context: Context, snapshot: Snapshot?, rest: TimerState?): Notification {
        ensureChannel(context)
        val resting = rest != null && rest.remainingSeconds > 0
        val entries = snapshot?.entries.orEmpty()
        val current = snapshot?.entries?.getOrNull(snapshot.currentIndex)
        val title = if (resting) rest!!.label else snapshot?.workoutName ?: "Workout"
        val text = if (resting) {
            WorkoutLiveText.text(snapshot?.exercise, current, resting = true, restSecondsLeft = rest!!.remainingSeconds)
        } else {
            WorkoutLiveText.text(snapshot?.exercise, current, resting = false, restSecondsLeft = null)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open(context, snapshot?.sessionId))
        if (resting && !rest!!.paused) {
            // The countdown ticks on its own: nothing is posted each second.
            builder.setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .setWhen(WorkoutLiveText.restEndsAt(System.currentTimeMillis(), rest.remainingSeconds))
            builder.addAction(0, "+30 s", service(context, TimerService.ACTION_EXTEND, 2))
            builder.addAction(0, "Skip rest", service(context, TimerService.ACTION_STOP, 1))
        } else if (resting) {
            builder.setSubText("Paused").setShowWhen(false)
            builder.addAction(0, "Skip rest", service(context, TimerService.ACTION_STOP, 1))
        } else if (snapshot != null && snapshot.pausedSince == null) {
            // Elapsed time: a chronometer counting up from the (pause-adjusted) start.
            builder.setShowWhen(true).setUsesChronometer(true).setWhen(WorkoutLiveText.elapsedBase(snapshot.startedAtMs, snapshot.pausedMs))
        } else {
            builder.setSubText("Paused").setShowWhen(false)
        }
        if (entries.isNotEmpty()) {
            val max = WorkoutLiveText.max(entries)
            val value = WorkoutLiveText.progress(entries)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                builder.setStyle(
                    NotificationCompat.ProgressStyle()
                        .setProgressSegments(WorkoutLiveText.segments(entries).map { NotificationCompat.ProgressStyle.Segment(it) })
                        .setProgress(value),
                )
            } else {
                builder.setProgress(max, value, false)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && canPromote(context)) {
            builder.setRequestPromotedOngoing(true)
            // During a rest the chip shows the ticking countdown; otherwise the sets done.
            if (!(resting && !rest!!.paused)) builder.setShortCriticalText(WorkoutLiveText.chip(null, entries).takeIf { entries.isNotEmpty() } ?: "Workout")
        }
        return builder.build()
    }

    private fun canPromote(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return false
        return runCatching { manager(context).canPostPromotedNotifications() }.getOrDefault(false)
    }

    private fun post(context: Context, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching { manager(context).notify(NOTIFICATION_ID, notification) }
    }

    private fun ensureChannel(context: Context) {
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Timers", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Rest timers and cook-mode step timers."
                setShowBadge(false)
            },
        )
    }

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** "Open" is the tap on the notification: back to the workout. Logging a set needs weight and reps, so it is not done from here. */
    private fun open(context: Context, sessionId: String?): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            sessionId?.let { putExtra("intake_open", TaskLink.workout(it)) }
        } ?: Intent()
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun service(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getService(
        context, code,
        Intent(context, TimerService::class.java).setAction(action).putExtra(TimerService.EXTRA_SECONDS, EXTEND_SECONDS),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val EXTEND_SECONDS = 30
}
