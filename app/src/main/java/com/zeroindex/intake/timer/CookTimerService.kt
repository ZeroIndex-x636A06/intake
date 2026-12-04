package com.zeroindex.intake.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zeroindex.intake.MainActivity
import com.zeroindex.intake.R
import com.zeroindex.intake.domain.notify.LivePromotion
import com.zeroindex.intake.domain.task.CookTimerLine
import com.zeroindex.intake.domain.task.CookTimerLive
import com.zeroindex.intake.domain.theme.NotificationAccent
import com.zeroindex.intake.domain.training.RestSound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * One running cook-mode timer. [endsAtElapsed] is a [SystemClock.elapsedRealtime]
 * deadline, so the remaining time is always computed from it rather than counted
 * down, and a pause of the process or a clock change cannot drift it.
 */
data class CookTimer(
    val id: String,
    val label: String,
    val totalSeconds: Int,
    val endsAtElapsed: Long,
    /** The rest-end sound chosen in Settings when this timer started; played when it ends. */
    val sound: RestSound = RestSound.DEFAULT,
) {
    fun remainingSeconds(nowElapsed: Long = SystemClock.elapsedRealtime()): Int =
        (((endsAtElapsed - nowElapsed) + 999) / 1000).toInt().coerceAtLeast(0)
}

/**
 * SPEC §9: cook-mode step timers as a foreground service, so they survive
 * leaving the app. Several can run at once, one notification lists them with a
 * live-update bar and chip text for the one ending soonest. A finished timer
 * posts its own notification, vibrates and plays the rest sound. Separate from [TimerService] (the
 * rest timer), whose short-service type is capped at about three minutes.
 */
class CookTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ticker: Job? = null
    private val ongoingLock = Any()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_ID) ?: return stopIfIdle()
                val seconds = intent.getIntExtra(EXTRA_SECONDS, 0)
                val label = intent.getStringExtra(EXTRA_LABEL).orEmpty().ifBlank { "Timer" }
                if (seconds <= 0) return stopIfIdle()
                val sound = RestSound.fromName(intent.getStringExtra(EXTRA_SOUND))
                _timers.update { list ->
                    list.filterNot { it.id == id } +
                        CookTimer(id, label, seconds, SystemClock.elapsedRealtime() + seconds * 1000L, sound)
                }
                enterForeground()
                ensureTicker()
            }
            ACTION_CANCEL -> {
                val id = intent.getStringExtra(EXTRA_ID)
                _timers.update { list -> if (id == null) emptyList() else list.filterNot { it.id == id } }
                if (_timers.value.isEmpty()) shutDown() else refreshOngoing()
            }
            ACTION_EXTEND -> {
                // "+1 min" on the notification extends the timer ending soonest (or the one named).
                val id = intent.getStringExtra(EXTRA_ID) ?: _timers.value.minByOrNull { it.endsAtElapsed }?.id
                val extra = intent.getIntExtra(EXTRA_SECONDS, EXTEND_SECONDS)
                _timers.update { list ->
                    list.map { if (it.id == id) it.copy(endsAtElapsed = it.endsAtElapsed + extra * 1000L, totalSeconds = it.totalSeconds + extra) else it }
                }
                if (_timers.value.isEmpty()) shutDown() else refreshOngoing()
            }
            else -> return stopIfIdle()
        }
        return START_NOT_STICKY
    }

    /**
     * Called when a start command arrives without anything to run. A service
     * started with startForegroundService must still enter the foreground, so
     * show the (empty-safe) notification before stopping.
     */
    private fun stopIfIdle(): Int {
        if (_timers.value.isEmpty()) {
            startForegroundCompat(buildOngoing())
            shutDown()
        }
        return START_NOT_STICKY
    }

    private fun enterForeground() = startForegroundCompat(buildOngoing())

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ONGOING_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ONGOING_ID, notification)
        }
    }

    private fun ensureTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            var shownSecond = -1
            while (isActive) {
                delay(250)
                val now = SystemClock.elapsedRealtime()
                val finished = _timers.value.filter { it.endsAtElapsed <= now }
                if (finished.isNotEmpty()) {
                    _timers.update { list -> list.filterNot { t -> finished.any { it.id == t.id } } }
                    finished.forEach { done(it) }
                    if (_timers.value.isNotEmpty()) refreshOngoing()
                    // The rest sound, on the alarm stream, once for the batch. Awaited here so stopping the service cannot cut it short.
                    finished.first().sound.takeIf { it != RestSound.OFF }?.let { RestSoundPlayer.play(this@CookTimerService, it) }
                    if (_timers.value.isEmpty()) {
                        shutDown(keepDoneNotifications = true)
                        return@launch
                    }
                    shownSecond = -1
                } else {
                    // The clock and the bar are drawn by this service (no system chronometer), so post when the soonest second changes.
                    val soonest = _timers.value.minOfOrNull { it.remainingSeconds(now) } ?: continue
                    if (soonest != shownSecond) {
                        shownSecond = soonest
                        refreshOngoing()
                    }
                }
            }
        }
    }

    private fun done(timer: CookTimer) {
        vibrate()
        // The tone comes from RestSoundPlayer (alarm volume), so the notification adds no sound of its own.
        val notification = NotificationCompat.Builder(this, DONE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle(CookTimerLive.doneTitle(timer.label))
            .setContentText("Timer finished")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .apply { NotificationAccent.argb()?.let { setColor(it) } }
            .build()
        runCatching { notificationManager().notify(DONE_BASE_ID + (timer.id.hashCode() and 0xffff), notification) }
    }

    /**
     * Posts the running-timers notification. Under [ongoingLock] and only while a timer is left: the ticker runs on another thread
     * and could otherwise re-post the notification just after the last timer was cancelled and the service stopped, leaving it
     * on screen with nothing running (QA 32).
     */
    private fun refreshOngoing() {
        synchronized(ongoingLock) {
            if (_timers.value.isEmpty()) return
            runCatching { notificationManager().notify(ONGOING_ID, buildOngoing()) }
        }
    }

    private fun shutDown(keepDoneNotifications: Boolean = true) {
        ticker?.cancel()
        synchronized(ongoingLock) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            // Explicit as well: the notification must be gone now, not when the system gets round to the service stop.
            runCatching { notificationManager().cancel(ONGOING_ID) }
            if (!keepDoneNotifications) notificationManager().cancelAll()
        }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** The live update: a ProgressStyle bar that fills as the soonest timer runs, "m:ss" as the chip text, +1 min and cancel actions. */
    private fun buildOngoing(): android.app.Notification {
        val now = SystemClock.elapsedRealtime()
        val lines = _timers.value.map { CookTimerLine(it.id, it.label, it.remainingSeconds(now), it.totalSeconds) }
        val sorted = CookTimerLive.ordered(lines)
        val builder = NotificationCompat.Builder(this, LIVE_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle(CookTimerLive.title(lines))
            .setContentText(CookTimerLive.text(lines))
            .setShowWhen(false)
            .setUsesChronometer(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp())
        NotificationAccent.argb()?.let { builder.setColor(it) }
        CookTimerLive.bar(lines)?.let {
            builder.setStyle(WorkoutLiveUpdate.progressStyle(this, it, tracker = R.drawable.ic_live_timer, end = R.drawable.ic_live_go))
        }
        if (sorted.isNotEmpty()) {
            val soonestId = sorted.first().id
            builder.addAction(0, "+1 min", extendIntent(soonestId))
            builder.addAction(0, if (sorted.size == 1) "Cancel" else "Cancel next", cancelIntent(soonestId))
            if (sorted.size > 1) builder.addAction(0, "Cancel all", cancelIntent(null))
        }
        WorkoutLiveUpdate.applyPromotion(this, builder, CookTimerLive.shortCriticalText(lines), LivePromotion.nowBarSetting)
        return builder.build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun extendIntent(id: String): PendingIntent = PendingIntent.getService(
        this, 12,
        Intent(this, CookTimerService::class.java).setAction(ACTION_EXTEND).putExtra(EXTRA_ID, id).putExtra(EXTRA_SECONDS, EXTEND_SECONDS),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // A distinct request code per target, so "Cancel next" and "Cancel all" do not overwrite each other.
    private fun cancelIntent(id: String?): PendingIntent = PendingIntent.getService(
        this, if (id == null) 11 else 13,
        Intent(this, CookTimerService::class.java).setAction(ACTION_CANCEL).apply { id?.let { putExtra(EXTRA_ID, it) } },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannels() {
        val nm = notificationManager()
        // High importance but silent, like the workout's: it appears once at the top (setOnlyAlertOnce keeps later updates quiet).
        // The old low-importance "cook_timers" channel cannot be raised, hence a new id.
        nm.createNotificationChannel(
            NotificationChannel(LIVE_CHANNEL, "Cook timers running", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The countdown while a cook-mode step timer runs."
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
        // The finished notification is silent too: the rest-end sound plays on the alarm stream from the service.
        nm.createNotificationChannel(
            NotificationChannel(DONE_CHANNEL, "Cook timer finished", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Shown when a cook-mode step timer finishes. The sound is the rest sound set in Settings > Training."
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    private fun notificationManager(): NotificationManager =
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200, 500), -1))
    }

    companion object {
        private const val LIVE_CHANNEL = "cook_timers_live"
        private const val DONE_CHANNEL = "cook_timers_done_v2"
        private const val EXTEND_SECONDS = 60
        private const val ONGOING_ID = 3101
        private const val DONE_BASE_ID = 3200
        const val ACTION_START = "com.zeroindex.intake.timer.COOK_START"
        const val ACTION_CANCEL = "com.zeroindex.intake.timer.COOK_CANCEL"
        const val ACTION_EXTEND = "com.zeroindex.intake.timer.COOK_EXTEND"
        const val EXTRA_SOUND = "sound"
        const val EXTRA_ID = "id"
        const val EXTRA_SECONDS = "seconds"
        const val EXTRA_LABEL = "label"

        private val _timers = MutableStateFlow<List<CookTimer>>(emptyList())

        /** Running timers; the UI derives remaining time from each deadline. */
        val timers: StateFlow<List<CookTimer>> = _timers.asStateFlow()

        fun start(context: Context, id: String, label: String, seconds: Int, sound: RestSound = RestSound.DEFAULT) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, CookTimerService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_ID, id)
                    .putExtra(EXTRA_LABEL, label)
                    .putExtra(EXTRA_SECONDS, seconds)
                    .putExtra(EXTRA_SOUND, sound.name),
            )
        }

        fun cancel(context: Context, id: String) {
            if (_timers.value.none { it.id == id }) return
            context.startService(
                Intent(context, CookTimerService::class.java).setAction(ACTION_CANCEL).putExtra(EXTRA_ID, id),
            )
        }
    }
}
