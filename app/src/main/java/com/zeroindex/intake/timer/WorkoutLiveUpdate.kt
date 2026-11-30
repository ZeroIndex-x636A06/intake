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
import com.zeroindex.intake.domain.theme.NotificationAccent
import com.zeroindex.intake.domain.training.UpNextSet
import com.zeroindex.intake.domain.units.WeightUnit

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
        /** The plan's next set (for the rest line), or null when every set is done. */
        val next: UpNextSet? = null,
        val weightUnit: WeightUnit = WeightUnit.KILOGRAMS,
        val startedAtMs: Long,
        val pausedMs: Long,
        /** The wall-clock time the pause began, or null when the workout is running. */
        val pausedSince: Long?,
    )

    @Volatile private var last: Snapshot? = null

    /** Sessions that ended: nothing is posted for them again, however late a state change or a rest tick arrives. */
    private val guard = com.zeroindex.intake.domain.task.WorkoutLiveGuard()

    /** A workout screen opened for [sessionId] (also a reopened one): it may post again. */
    fun begin(sessionId: String) = guard.begin(sessionId)

    /** The workout's state changed. Shows it, unless a rest is counting down (the rest notification owns the slot until it ends). */
    fun update(context: Context, snapshot: Snapshot) {
        if (guard.isEnded(snapshot.sessionId)) return
        last = snapshot
        val rest = TimerService.state.value
        if (rest.running || rest.paused) {
            // The rest owns the slot. A set was just logged, so the "next" line is new: redraw the rest with it (once per state change).
            if (rest.remainingSeconds > 0) post(context, build(context, snapshot, rest))
            return
        }
        post(context, build(context, snapshot, rest = null))
    }

    /** The workout ended or was discarded: the notification goes and [sessionId] can never post again. Safe to call twice. */
    fun clear(context: Context, sessionId: String? = null) {
        sessionId?.let(guard::end)
        last = null
        // A rest still counting down for this workout must not alert after it ended.
        TimerService.cancelPendingAlert()
        manager(context).cancel(NOTIFICATION_ID)
    }

    /** False when the rest-done alert belongs to a workout that has ended (or none is open). */
    fun restAlertAllowed(): Boolean = guard.allowsRestAlert(last?.sessionId)

    /** A rest ended or was stopped: the workout notification comes back. */
    fun restore(context: Context) {
        val snapshot = last?.takeUnless { guard.isEnded(it.sessionId) }
        if (snapshot != null) post(context, build(context, snapshot, rest = null)) else manager(context).cancel(NOTIFICATION_ID)
    }

    /** The rest countdown: same notification slot, same workout context, a countdown chronometer. */
    fun buildRest(context: Context, label: String, remainingSeconds: Int, paused: Boolean): Notification =
        build(context, last, TimerState(label = label, remainingSeconds = remainingSeconds, running = !paused, paused = paused))

    private fun build(context: Context, snapshot: Snapshot?, rest: TimerState?): Notification {
        ensureChannel(context)
        val resting = rest != null && rest.remainingSeconds > 0
        val ticking = resting && !rest!!.paused
        val entries = snapshot?.entries.orEmpty()
        val current = snapshot?.entries?.getOrNull(snapshot.currentIndex)
        val unit = snapshot?.weightUnit ?: WeightUnit.KILOGRAMS
        // The title and the line under it never say the same thing. During a rest the system chronometer shows the time, so
        // the title is just "Rest"; the exercise comes back as the title once the rest is over.
        val lines = if (resting) {
            WorkoutLiveText.restLines(snapshot?.next, unit, rest!!.remainingSeconds, chronometerShown = ticking, workoutName = snapshot?.workoutName)
        } else {
            WorkoutLiveText.setLines(snapshot?.workoutName, snapshot?.exercise, current, snapshot?.next, unit)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle(lines.title)
            .setContentText(lines.text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open(context, snapshot?.sessionId))
        val accent = NotificationAccent.argb()
        accent?.let { builder.setColor(it) }
        lines.subText?.let { builder.setSubText(it) }
        if (ticking) {
            // The countdown ticks on its own: nothing is posted each second.
            builder.setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
                .setWhen(WorkoutLiveText.restEndsAt(System.currentTimeMillis(), rest!!.remainingSeconds))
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
            // One bar, one meaning: sets done in the workout. One segment per exercise, as long as its sets.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
                builder.setStyle(
                    NotificationCompat.ProgressStyle()
                        .setProgressSegments(
                            WorkoutLiveText.segments(entries).map { len ->
                                NotificationCompat.ProgressStyle.Segment(len).also { seg -> accent?.let { seg.setColor(it) } }
                            },
                        )
                        .setProgress(WorkoutLiveText.progress(entries)),
                )
            } else {
                builder.setProgress(WorkoutLiveText.max(entries), WorkoutLiveText.progress(entries), false)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && canPromote(context)) {
            builder.setRequestPromotedOngoing(true)
            WorkoutLiveText.shortCriticalText(rest?.remainingSeconds, ticking, entries)?.let { builder.setShortCriticalText(it) }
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
