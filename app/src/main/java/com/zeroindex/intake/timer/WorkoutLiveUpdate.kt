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
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zeroindex.intake.BuildConfig
import com.zeroindex.intake.R
import androidx.core.graphics.drawable.IconCompat
import com.zeroindex.intake.domain.notify.LivePromotion
import com.zeroindex.intake.domain.notify.LiveSupport
import com.zeroindex.intake.domain.task.EntryProgress
import com.zeroindex.intake.domain.task.LiveBar
import com.zeroindex.intake.domain.task.LiveLogGate
import com.zeroindex.intake.domain.task.PlannedSet
import com.zeroindex.intake.domain.task.WorkoutLiveActions
import com.zeroindex.intake.domain.task.WorkoutLiveBar
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.WorkoutLivePresence
import com.zeroindex.intake.domain.task.WorkoutLiveText
import com.zeroindex.intake.domain.theme.NotificationAccent
import com.zeroindex.intake.domain.training.RestRules
import com.zeroindex.intake.domain.training.RestSound
import com.zeroindex.intake.domain.training.UpNextSet
import com.zeroindex.intake.domain.units.WeightUnit

/**
 * The workout's notification, which is also the rest timer's notification: one notification (id [NOTIFICATION_ID]) shows the
 * workout while it runs and the countdown while a rest runs. On Android 16 and later it asks to be a promoted live update
 * (status-bar chip, lock screen); where that is off or unavailable it is the ordinary ongoing notification.
 *
 * It is posted when the workout's state changes (a set logged, an exercise picked, paused), and once a second by the
 * [TimerService] while a rest counts down (the clock is written into the title; no system chronometer). Nothing posts per second
 * between rests. The [TimerService] is held in the foreground for the whole session (see [TimerService.hold]), so the
 * notification is a foreground-service notification from start to finish or discard, not only during a rest.
 */
object WorkoutLiveUpdate {
    const val NOTIFICATION_ID = 3001
    /**
     * The workout and rest notification's own channel: high importance so it appears once at the top of the shade (it never
     * makes a sound or vibrates; [setOnlyAlertOnce] keeps later updates quiet). A channel's importance cannot be raised once
     * created, hence a new id. The old "timers" channel still carries the rest-done notification (3002).
     */
    const val CHANNEL_ID = "workout_live"
    const val LOG_TAG = "IntakeLive"

    /** What the notification shows between rests. */
    data class Snapshot(
        val sessionId: String,
        val workoutName: String,
        val exercise: String?,
        /** The exercise in hand and the person's own photo of it (for the picture), when known. */
        val exerciseId: String? = null,
        val exercisePhotoPath: String? = null,
        /** The rest after a set of this exercise, and how it ends: what "Log set" starts, as the in-app log does. */
        val restSeconds: Int = 0,
        val restVibrate: Boolean = true,
        val restSound: RestSound = RestSound.OFF,
        /** Settings > Training > "Show workout in the Now Bar" (Samsung, Personal edition). Read on every post, so a change applies at once. */
        val samsungNowBar: Boolean = LivePromotion.nowBarSetting,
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

    /** Stops a second tap on "Log set" from logging the same set twice. */
    private val logGate = LiveLogGate()

    /** A workout screen opened for [sessionId] (also a reopened one): it may post again. */
    fun begin(sessionId: String) = guard.begin(sessionId)

    /** The workout's state changed. Shows it, unless a rest is counting down (the rest notification owns the slot until it ends). */
    fun update(context: Context, snapshot: Snapshot) {
        if (guard.isEnded(snapshot.sessionId)) return
        last = snapshot
        // The service keeps the notification up for the whole session (rest or no rest). Refused (app in the background): the
        // plain post below still shows it, and the next state change asks again.
        TimerService.hold(context)
        logGate.shown(plannedSetOf(snapshot, resting = false))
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
        TimerService.release(context)
        manager(context).cancel(NOTIFICATION_ID)
    }

    /** False when the rest-done alert belongs to a workout that has ended (or none is open). */
    fun restAlertAllowed(): Boolean = guard.allowsRestAlert(last?.sessionId)

    /** True while a workout (not ended) is known to this process: its notification belongs on screen. */
    fun shown(): Boolean = last?.let { WorkoutLivePresence.shouldShow(it.sessionId, finished = false, endedByGuard = guard.isEnded(it.sessionId)) } == true

    /** The workout's notification as it stands between rests: what the service shows when it enters the foreground and after a rest. */
    fun buildCurrent(context: Context): Notification {
        val snapshot = last?.takeUnless { guard.isEnded(it.sessionId) }
        return build(context, snapshot, rest = null)
    }

    /**
     * The app process started while [sessionId] is still in progress (it was killed, or the phone restarted): the notification
     * and its service come back at once with the workout's name; the workout screen refines it as soon as it is open. Does nothing
     * when this process already knows a workout or the session ended here.
     */
    fun restoreAtLaunch(
        context: Context,
        sessionId: String,
        workoutName: String,
        startedAtMs: Long,
        pause: com.zeroindex.intake.domain.training.WorkoutPause? = null,
    ) {
        if (!WorkoutLivePresence.shouldRestoreAtLaunch(sessionId, guard.isEnded(sessionId), alreadyShowing = last != null)) return
        // The stored pause, so a workout that was paused when the process died says "Paused" until the screen refines it.
        val own = pause?.takeIf { it.sessionId == sessionId }
        val placeholder = Snapshot(
            sessionId = sessionId, workoutName = workoutName, exercise = null, entries = emptyList(), currentIndex = 0,
            startedAtMs = startedAtMs, pausedMs = own?.pausedMs ?: 0L, pausedSince = own?.pausedSince,
        )
        update(context, placeholder)
    }

    /** True when the system lets this app post promoted ("Live") notifications (Android 16 and later, and the person has them on). */
    fun canPostPromoted(context: Context): Boolean = canPromote(context)

    /** One UI's version from the system property (80500 is 8.5), or null off Samsung or when unreadable. */
    fun oneUiVersion(): Int? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        LivePromotion.oneUiVersion(cls.getMethod("get", String::class.java).invoke(null, "ro.build.version.oneui") as? String)
    }.getOrNull()

    fun isSamsung(): Boolean = LivePromotion.isSamsung(Build.MANUFACTURER, Build.BRAND)

    /** Where this phone stands on Live Updates, for what the workout screen says. */
    fun liveSupport(context: Context): LiveSupport =
        LivePromotion.support(Build.VERSION.SDK_INT, isSamsung(), oneUiVersion(), canPromote(context))

    /** Debug and preview builds: the last workout notification seen posted with FLAG_PROMOTED_ONGOING (null: none seen yet). */
    @Volatile var lastPromoted: Boolean? = null
        private set

    /** One line for the workout screen in preview builds, so the state can be read off the phone. */
    fun diagnosticLine(context: Context, samsungNowBar: Boolean = last?.samsungNowBar ?: LivePromotion.nowBarSetting): String {
        val oneUi = oneUiVersion()?.let { "One UI ${LivePromotion.oneUiLabel(it)}" } ?: "One UI n/a"
        val allowed = if (canPromote(context)) "yes" else "no"
        val bypass = if (LivePromotion.addSamsungExtras(BuildConfig.SAMSUNG_NOW_BAR_BYPASS, samsungNowBar, isSamsung())) "on" else "off"
        val promoted = when (lastPromoted) { true -> "yes"; false -> "no"; null -> "not yet" }
        return "Live update check: $oneUi \u00B7 allowed by Android: $allowed \u00B7 Samsung bypass: $bypass \u00B7 last workout promoted: $promoted"
    }

    /** True on a device that has the "Live notifications" setting at all (Android 16+). */
    fun promotionSettingsExist(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    /** The system's "Live notifications" page for this app (Android 16+). Falls back to the app's notification settings. */
    fun promotionSettingsIntent(context: Context): Intent {
        val action = if (promotionSettingsExist()) Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS else Settings.ACTION_APP_NOTIFICATION_SETTINGS
        return Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private var lastLogged = ""
    private var lastLoggedAt = 0L

    /**
     * Debug and preview builds only: one line saying whether Android thinks this notification can be promoted, whether this app may
     * post promoted notifications, and whether the posted notification actually carries FLAG_PROMOTED_ONGOING. No personal data.
     * Check with `adb logcat -s IntakeLive`. Repeats only when something changed, or every 30 s.
     */
    fun logPromotion(context: Context, notification: Notification) {
        if (!BuildConfig.DEBUG) return
        runCatching {
            val api36 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA
            val manager = manager(context)
            val promotable = if (api36) notification.hasPromotableCharacteristics() else null
            val allowed = if (api36) manager.canPostPromotedNotifications() else null
            val posted = manager.activeNotifications.firstOrNull { it.id == NOTIFICATION_ID }?.notification
            val flagged = if (api36 && posted != null) (posted.flags and Notification.FLAG_PROMOTED_ONGOING) != 0 else null
            if (flagged != null) lastPromoted = flagged
            val oneUi = oneUiVersion()
            val line = "api=${Build.VERSION.SDK_INT} manufacturer=${Build.MANUFACTURER} oneUi=$oneUi " +
                "support=${LivePromotion.support(Build.VERSION.SDK_INT, isSamsung(), oneUi, allowed == true)} hasPromotableCharacteristics=$promotable canPostPromotedNotifications=$allowed " +
                "postedFlagPromotedOngoing=$flagged requested=${notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, false)} " +
                "ongoing=${notification.flags and Notification.FLAG_ONGOING_EVENT != 0} foregroundService=${TimerService.isHolding()} " +
                "channelImportance=${manager.getNotificationChannel(CHANNEL_ID)?.importance}"
            val now = System.currentTimeMillis()
            if (line != lastLogged || now - lastLoggedAt > 30_000) {
                lastLogged = line
                lastLoggedAt = now
                Log.d(LOG_TAG, line)
            }
        }
    }

    /** The set "Log set" would log for [snapshot] right now, or null when the button is not offered. */
    private fun plannedSetOf(snapshot: Snapshot?, resting: Boolean): PlannedSet? {
        snapshot ?: return null
        return WorkoutLiveActions.plannedSet(snapshot.next, snapshot.exercise, paused = snapshot.pausedSince != null, resting = resting)
    }

    /**
     * A "Log set" tap arrived carrying [tapped]. Returns the snapshot to log for, or null when nothing may be logged: the workout
     * has ended or is another one, the button was stale (the notification has moved on), a rest is running, or the same tap
     * was already taken. The caller logs through the repository and then calls [afterLogged].
     */
    fun claimLogSet(sessionId: String, tapped: PlannedSet): Snapshot? {
        val snapshot = last ?: return null
        if (snapshot.sessionId != sessionId || guard.isEnded(sessionId)) return null
        val rest = TimerService.state.value
        val resting = rest.running || rest.paused
        if (!WorkoutLiveActions.stillCurrent(tapped, plannedSetOf(snapshot, resting))) return null
        return if (logGate.claim(tapped)) snapshot else null
    }

    /**
     * [snapshot]'s planned set was logged from the notification. Redraws the workout with that set counted (the screen, when it
     * is open, follows the database and posts the true state right after), then starts the rest as the in-app log does.
     */
    fun afterLogged(context: Context, snapshot: Snapshot) {
        if (guard.isEnded(snapshot.sessionId)) return
        val (entries, next) = WorkoutLiveActions.advance(snapshot.entries, snapshot.currentIndex, snapshot.next)
        val advanced = snapshot.copy(entries = entries, next = next)
        last = advanced
        val seconds = RestRules.clamp(snapshot.restSeconds)
        if (seconds > RestRules.NO_TIMER) {
            TimerService.start(
                context = context,
                seconds = seconds,
                label = "Rest \u00B7 ${snapshot.exercise.orEmpty()}",
                vibrate = snapshot.restVibrate,
                sound = snapshot.restSound,
            )
        } else {
            TimerService.stop(context)
            post(context, build(context, advanced, rest = null))
        }
    }

    /** The rest countdown: same notification slot, same workout context, the clock in the title. */
    fun buildRest(context: Context, label: String, remainingSeconds: Int, totalSeconds: Int, paused: Boolean): Notification =
        build(
            context, last,
            TimerState(label = label, remainingSeconds = remainingSeconds, running = !paused, paused = paused, totalSeconds = totalSeconds),
        )

    private fun build(context: Context, snapshot: Snapshot?, rest: TimerState?): Notification {
        ensureChannel(context)
        val resting = rest != null && rest.remainingSeconds > 0
        val paused = if (resting) rest!!.paused else snapshot?.pausedSince != null
        val entries = snapshot?.entries.orEmpty()
        val current = snapshot?.entries?.getOrNull(snapshot.currentIndex)
        val unit = snapshot?.weightUnit ?: WeightUnit.KILOGRAMS
        // Two lines of content, no sub text and no system chronometer (One UI glues it onto the title). The rest clock is in the
        // title and the service posts once a second while a rest runs; between rests nothing ticks and nothing is posted.
        val lines = if (resting) {
            WorkoutLiveText.restLines(snapshot?.next, unit, rest!!.remainingSeconds, paused)
        } else {
            WorkoutLiveText.setLines(snapshot?.workoutName, snapshot?.exercise, current, snapshot?.next, unit, paused)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle(lines.title)
            .setContentText(lines.text)
            .setShowWhen(false)
            .setUsesChronometer(false)
            // Pops up once, when first posted, then stays at the top; every later post is the same id updated in place.
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setContentIntent(open(context, snapshot?.sessionId))
        NotificationAccent.argb()?.let { builder.setColor(it) }

        // The picture: the exercise in hand between sets, the next exercise during a rest. A local photo only, from a cache.
        val pictureOf = if (resting) snapshot?.next else null
        val pictureId = pictureOf?.exerciseId?.takeIf { it.isNotBlank() } ?: snapshot?.exerciseId
        val picturePath = if (pictureOf != null) pictureOf.photoPath else snapshot?.exercisePhotoPath
        LiveExerciseImage.get(context, pictureId, picturePath)?.let { builder.setLargeIcon(it) }

        if (resting) {
            // The rest's own time is the bar: it fills as the rest runs (the service re-posts once a second). Before Android 16 the
            // compat style turns this into the plain bar (max = rest length, progress = time gone by).
            val bar = WorkoutLiveBar.restBar(rest!!.remainingSeconds, rest.totalSeconds)
            builder.setStyle(progressStyle(context, bar, tracker = R.drawable.ic_live_timer, end = R.drawable.ic_live_go))
            if (!paused) {
                builder.addAction(0, "\u221215 s", service(context, TimerService.ACTION_EXTEND, 3, -REDUCE_SECONDS))
                builder.addAction(0, "+30 s", service(context, TimerService.ACTION_EXTEND, 2, EXTEND_SECONDS))
            }
            builder.addAction(0, "Skip rest", service(context, TimerService.ACTION_STOP, 1, EXTEND_SECONDS))
        } else {
            // Between rests: a segment per set of this exercise, done ones in the theme colour. The exercise's place in the
            // workout ("Exercise 3 of 6") is the label, because a promoted update can only carry one bar.
            val bar = WorkoutLiveBar.setBar(current)
            if (bar != null) {
                builder.setStyle(progressStyle(context, bar, tracker = R.drawable.ic_live_dumbbell, end = null))
            } else if (entries.isNotEmpty()) {
                builder.setProgress(WorkoutLiveText.max(entries), WorkoutLiveText.progress(entries), false)
            }
            WorkoutLiveBar.exerciseLabel(snapshot?.currentIndex ?: 0, entries.size)?.let { builder.setSubText(it) }
            plannedSetOf(snapshot, resting = false)?.let { planned ->
                builder.addAction(0, "Log set", logSetIntent(context, snapshot!!.sessionId, planned))
            }
        }
        applyPromotion(context, builder, WorkoutLiveText.shortCriticalText(rest?.remainingSeconds, entries), snapshot?.samsungNowBar ?: LivePromotion.nowBarSetting)
        return builder.build()
    }

    /**
     * Asks for a promoted live update (Android 16+) with the chip's short text, and adds Samsung's extras when the build, the
     * Now Bar setting and the phone all allow it. Shared with the cook timers' notification.
     */
    internal fun applyPromotion(context: Context, builder: NotificationCompat.Builder, shortCriticalText: String?, samsungNowBar: Boolean) {
        if (!LivePromotion.requestsPromotion(Build.VERSION.SDK_INT)) return
        // Always ask: an unpromoted request is just an ordinary ongoing notification, and some phones report
        // canPostPromotedNotifications() false even where promotion works.
        builder.setRequestPromotedOngoing(true)
        shortCriticalText?.let { builder.setShortCriticalText(it) }
        if (LivePromotion.addSamsungExtras(BuildConfig.SAMSUNG_NOW_BAR_BYPASS, samsungNowBar, isSamsung())) {
            val samsung = LivePromotion.samsungExtras(Build.MANUFACTURER, Build.BRAND, context.packageName)
            builder.addExtras(Bundle().apply { samsung.forEach { (k, v) -> if (v is Boolean) putBoolean(k, v) else putString(k, v.toString()) } })
        }
    }

    /** One compat ProgressStyle bar: explicit segment colours, a tracker glyph at the fill, an optional end glyph. */
    internal fun progressStyle(context: Context, bar: LiveBar, tracker: Int, end: Int?): NotificationCompat.ProgressStyle {
        val accent = NotificationAccent.argb() ?: DEFAULT_ACCENT
        val style = NotificationCompat.ProgressStyle()
            .setStyledByProgress(false)
            .setProgressSegments(bar.segments.map { NotificationCompat.ProgressStyle.Segment(it.length).setColor(if (it.done) accent else MUTED) })
            .setProgress(bar.progress)
            .setProgressTrackerIcon(IconCompat.createWithResource(context, tracker))
        if (end != null) style.setProgressEndIcon(IconCompat.createWithResource(context, end))
        return style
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
        logPromotion(context, notification)
    }

    fun ensureChannel(context: Context) {
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Workout in progress", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Your workout and rest timer while you train. It appears once at the top, then stays there."
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
    }

    private fun manager(context: Context) = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** The tap on the notification: back to the workout in progress. ("Log set" is its own button, see [logSetIntent].) */
    private fun open(context: Context, sessionId: String?): PendingIntent {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            sessionId?.let { putExtra("intake_open", TaskLink.workout(it)) }
        } ?: Intent()
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** A button that talks to the timer service. Each [code] is its own PendingIntent, so the buttons do not overwrite each other. */
    private fun service(context: Context, action: String, code: Int, seconds: Int): PendingIntent = PendingIntent.getService(
        context, code,
        Intent(context, TimerService::class.java).setAction(action).putExtra(TimerService.EXTRA_SECONDS, seconds),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** "Log set": carries the set it was drawn for, so a stale button (the notification moved on) logs nothing. */
    private fun logSetIntent(context: Context, sessionId: String, set: PlannedSet): PendingIntent = PendingIntent.getBroadcast(
        context, 4,
        Intent(context, WorkoutLiveActionReceiver::class.java)
            .setAction(WorkoutLiveActionReceiver.ACTION_LOG_SET)
            .putExtra(WorkoutLiveActionReceiver.EXTRA_SESSION, sessionId)
            .putExtra(WorkoutLiveActionReceiver.EXTRA_EXERCISE, set.exerciseId)
            .putExtra(WorkoutLiveActionReceiver.EXTRA_PROGRAM_EXERCISE, set.programExerciseId)
            .putExtra(WorkoutLiveActionReceiver.EXTRA_SET_INDEX, set.setIndex)
            .putExtra(WorkoutLiveActionReceiver.EXTRA_WEIGHT_KG, set.weightKg)
            .putExtra(WorkoutLiveActionReceiver.EXTRA_REPS, set.reps),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private const val EXTEND_SECONDS = 30
    private const val REDUCE_SECONDS = 15

    /** Segment colours: the theme colour when it is fixed (a lime default for "Match wallpaper"), and a neutral grey for what is left. */
    private const val DEFAULT_ACCENT = 0xFF8FB800.toInt()
    private const val MUTED = 0xFF8A8F98.toInt()
}
