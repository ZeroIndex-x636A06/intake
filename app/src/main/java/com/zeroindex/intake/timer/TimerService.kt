package com.zeroindex.intake.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.IBinder
import android.util.Log
import com.zeroindex.intake.BuildConfig
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.zeroindex.intake.MainActivity
import com.zeroindex.intake.R
import com.zeroindex.intake.domain.task.TimerCommand
import com.zeroindex.intake.domain.task.TimerForegroundPolicy
import com.zeroindex.intake.domain.task.WorkoutLivePresence
import com.zeroindex.intake.domain.training.RestRules
import com.zeroindex.intake.domain.training.RestSound
import com.zeroindex.intake.domain.training.RestTone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * SPEC §9 and §10: a countdown that runs as a foreground service with the
 * remaining seconds in a notification, so it survives leaving the app, with an
 * optional vibration at zero.
 *
 * Used by both the rest timer and cook mode's inline step timers.
 */
class TimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var countdown: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        serviceAlive = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = when (intent?.action) {
            null -> TimerCommand.RESTART
            ACTION_START -> TimerCommand.START
            ACTION_EXTEND -> TimerCommand.EXTEND
            ACTION_PAUSE -> TimerCommand.PAUSE
            ACTION_STOP -> TimerCommand.STOP
            ACTION_HOLD -> TimerCommand.HOLD
            ACTION_RELEASE -> TimerCommand.RELEASE
            else -> TimerCommand.UNKNOWN
        }
        // Q21-4: a startForegroundService call must be answered by startForeground on EVERY path, within seconds. So the service
        // enters the foreground before it looks at what the command asks (early returns, duplicates, stops, unknown actions),
        // and leaves again below when nothing is left to hold.
        if (TimerForegroundPolicy.mustEnterForeground(command)) ensureForeground()
        when (command) {
            TimerCommand.START -> {
                val seconds = intent!!.getIntExtra(EXTRA_SECONDS, 0)
                val label = intent.getStringExtra(EXTRA_LABEL) ?: "Rest"
                val vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true)
                val total = intent.getIntExtra(EXTRA_TOTAL, seconds).coerceAtLeast(seconds)
                val sound = RestSound.fromName(intent.getStringExtra(EXTRA_SOUND))
                if (seconds > 0) start(seconds, label, vibrate, total, sound)
            }
            TimerCommand.EXTEND -> extendRunning(intent!!.getIntExtra(EXTRA_SECONDS, 30))
            TimerCommand.PAUSE -> pauseTimer()
            TimerCommand.STOP -> stopTimer()
            TimerCommand.HOLD -> holding = true
            TimerCommand.RELEASE -> release()
            // A null intent is the system restarting the service after the process was killed while a workout was held. It is
            // already in the foreground (above); the Application's restore fills in the workout's real text, and a restart that
            // finds no workout lets go again after a while.
            TimerCommand.RESTART -> {
                holding = true
                watchStaleRestart()
            }
            TimerCommand.UNKNOWN -> Unit
        }
        val restActive = _state.value.running || _state.value.paused
        if (command != TimerCommand.RELEASE && TimerForegroundPolicy.shouldStop(holding, restActive)) shutDown()
        return if (holding) START_STICKY else START_NOT_STICKY
    }

    /** Foreground with whatever is true now (rest, else workout), at once and without ever throwing: the platform's deadline is short. */
    private fun ensureForeground() {
        val rest = _state.value
        val notification = runCatching {
            if (rest.running || rest.paused) WorkoutLiveUpdate.buildRest(this, rest.label, rest.remainingSeconds, rest.totalSeconds, rest.paused)
            else WorkoutLiveUpdate.buildCurrent(this)
        }.getOrElse { fallbackNotification() }
        enterForeground(notification)
    }

    private fun fallbackNotification() =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle("Workout in progress")
            .setOngoing(true)
            .setContentIntent(openApp())
            .build()

    private fun shutDown() {
        foregroundEntered = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        notificationManager().cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun watchStaleRestart() {
        val began = System.currentTimeMillis()
        scope.launch {
            while (isActive && holding) {
                delay(5_000)
                if (WorkoutLiveUpdate.shown()) return@launch
                if (TimerForegroundPolicy.isStaleRestart(false, System.currentTimeMillis() - began)) {
                    holding = false
                    if (!(_state.value.running || _state.value.paused)) shutDown()
                    return@launch
                }
            }
        }
    }

    /** The workout ended: nothing is held any more. Whatever rest was running is over too. */
    private fun release() {
        holding = false
        countdown?.cancel()
        synchronized(postLock) {
            tickGeneration++
            alertEpoch++
            _state.value = TimerState()
        }
        shutDown()
    }

    private fun enterForeground(notification: android.app.Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundEntered = true
        } catch (e: RuntimeException) {
            // Android 12+ refuses a foreground start from the background (and a missing permission or type refuses it too). The
            // workout's notification is then a plain one; the app must not die for it.
            foregroundEntered = false
            runCatching { notificationManager().notify(NOTIFICATION_ID, notification) }
            if (BuildConfig.DEBUG) Log.w(WorkoutLiveUpdate.LOG_TAG, "startForeground refused: $e")
        }
        if (BuildConfig.DEBUG) Log.d(WorkoutLiveUpdate.LOG_TAG, "TimerService foreground=$foregroundEntered holding=$holding")
        WorkoutLiveUpdate.logPromotion(this, notification)
    }

    /** A rest ended or was skipped: back to the workout's notification (still in the foreground), or stop when none is shown. */
    private fun afterRest() {
        val workoutShown = holding && WorkoutLiveUpdate.shown()
        when (WorkoutLivePresence.afterRest(workoutShown)) {
            WorkoutLivePresence.AfterRest.SHOW_WORKOUT -> enterForeground(WorkoutLiveUpdate.buildCurrent(this))
            WorkoutLivePresence.AfterRest.STOP -> {
                holding = false
                foregroundEntered = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                notificationManager().cancel(NOTIFICATION_ID)
            }
        }
    }

    private fun start(seconds: Int, label: String, vibrate: Boolean, total: Int = seconds, sound: RestSound = RestSound.OFF) {
        countdown?.cancel()
        _state.value = TimerState(label = label, remainingSeconds = seconds, running = true, totalSeconds = total)
        enterForeground(buildNotification(label, seconds, total))

        val epoch = alertEpoch
        val generation = synchronized(postLock) { ++tickGeneration }
        countdown = scope.launch {
            var remaining = seconds
            while (isActive && remaining > 0) {
                delay(1_000)
                remaining -= 1
                _state.value = TimerState(label, remaining, running = remaining > 0, totalSeconds = total)
                // The notification carries the clock in its title, so it is posted once a second while the rest runs. A post is
                // dropped when this countdown was replaced, paused or stopped, or the workout ended, after the tick began.
                if (remaining > 0) postTick(epoch, generation, label, remaining, total)
            }
            // A stop (finish, discard, skip) bumps the epoch on the caller's thread before its intent is even delivered, so a
            // countdown that reached zero a moment earlier cannot alert for a rest that was already ended. The workout guard
            // drops it too when the session is over.
            if (isActive && epoch == alertEpoch && WorkoutLiveUpdate.restAlertAllowed()) {
                if (vibrate) vibrate()
                // The "done" alert has its own id: it must not replace the workout's ongoing notification.
                notificationManager().notify(DONE_NOTIFICATION_ID, buildDoneNotification(label))
                _state.value = TimerState(label, 0, running = false, totalSeconds = total)
                // The workout's notification takes the slot back (still in the foreground) while the workout is open.
                afterRest()
                // The tone plays from this service (the app may be in the background) and only if the setting is not Off. It is
                // awaited here, in the service's own scope, so a stop right after the rest cannot cut it short.
                if (sound != RestSound.OFF) playTone(sound)
                if (!holding) stopSelf()
            }
        }
    }

    /** Freezes the countdown where it is (the workout was paused). The notification stays and says so. */
    private fun pauseTimer() {
        val now = _state.value
        if (!now.running) return
        countdown?.cancel()
        synchronized(postLock) {
            tickGeneration++
            _state.value = now.copy(running = false, paused = true)
            notificationManager().notify(NOTIFICATION_ID, WorkoutLiveUpdate.buildRest(this, now.label, now.remainingSeconds, now.totalSeconds, paused = true))
        }
    }

    /** "+30 s" on the notification: the rest carries on with more time (the same rule as the strip's +15 s). */
    private fun extendRunning(seconds: Int) {
        val now = _state.value
        if (!now.running && now.remainingSeconds <= 0) return
        val adjusted = RestRules.adjust(now.remainingSeconds, now.totalSeconds, seconds)
        if (adjusted == null) {
            stopTimer()
            return
        }
        start(adjusted.remainingSeconds, now.label, lastVibrate, adjusted.totalSeconds, lastSound)
    }

    private fun stopTimer() {
        countdown?.cancel()
        synchronized(postLock) {
            tickGeneration++
            alertEpoch++
            _state.value = TimerState()
        }
        // The workout's own notification takes the slot back (and the service stays in the foreground) while a workout is open.
        afterRest()
        if (!holding) stopSelf()
    }

    override fun onDestroy() {
        countdown?.cancel()
        scope.cancel()
        serviceAlive = false
        foregroundEntered = false
        super.onDestroy()
    }

    private fun postTick(epoch: Int, generation: Int, label: String, remaining: Int, total: Int) {
        synchronized(postLock) {
            if (generation != tickGeneration || epoch != alertEpoch || !WorkoutLiveUpdate.restAlertAllowed()) return
            notificationManager().notify(NOTIFICATION_ID, WorkoutLiveUpdate.buildRest(this, label, remaining, total, paused = false))
        }
    }

    private fun buildNotification(label: String, remaining: Int, total: Int) = WorkoutLiveUpdate.buildRest(this, label, remaining, total, paused = false)

    private fun buildDoneNotification(label: String) =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_intake)
            .setContentTitle("$label done")
            .setContentText("Time to go again.")
            .setAutoCancel(true)
            // The tone is played by playTone (alarm volume); the notification adds no sound of its own.
            .setSilent(true)
            .setContentIntent(openApp())
            .build()

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        this,
        1,
        Intent(this, TimerService::class.java).setAction(ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createChannel() {
        notificationManager().createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Timers",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Rest timers and cook-mode step timers."
                setShowBadge(false)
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
        vibrator.vibrate(VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /**
     * One of the built-in tone patterns (see [RestSound.pattern]) on the alarm stream at full volume, so it follows the alarm
     * volume and is heard with the screen off. Music ducks under it through a transient audio focus request. Nothing is
     * downloaded or bundled, and no failure here may reach the service.
     */
    private suspend fun playTone(sound: RestSound) {
        val steps = sound.pattern()
        if (steps.isEmpty()) return
        val audioManager = runCatching { getSystemService(Context.AUDIO_SERVICE) as AudioManager }.getOrNull()
        val focus = runCatching {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
                .also { audioManager?.requestAudioFocus(it) }
        }.getOrNull()
        val generator = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull()
        try {
            if (generator != null) {
                for (step in steps) {
                    runCatching { generator.startTone(toneConstant(step.tone), step.toneMillis) }
                    delay(step.toneMillis.toLong() + step.gapMillis)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // A tone that cannot play is not worth a crash.
        } finally {
            runCatching { generator?.release() }
            runCatching { if (focus != null) audioManager?.abandonAudioFocusRequest(focus) }
        }
    }

    private fun toneConstant(tone: RestTone): Int = when (tone) {
        RestTone.BEEP -> ToneGenerator.TONE_PROP_BEEP
        RestTone.BEEP2 -> ToneGenerator.TONE_PROP_BEEP2
        RestTone.ALERT -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
        RestTone.PIP -> ToneGenerator.TONE_SUP_PIP
    }

    companion object {
        private const val CHANNEL_ID = "timers"
        private const val NOTIFICATION_ID = 3001
        /** "Rest done": its own slot, so it never replaces the workout's ongoing notification. */
        private const val DONE_NOTIFICATION_ID = 3002
        const val ACTION_HOLD = "com.zeroindex.intake.timer.HOLD"
        const val ACTION_RELEASE = "com.zeroindex.intake.timer.RELEASE"
        const val ACTION_START = "com.zeroindex.intake.timer.START"
        const val ACTION_STOP = "com.zeroindex.intake.timer.STOP"
        const val ACTION_PAUSE = "com.zeroindex.intake.timer.PAUSE"
        const val ACTION_EXTEND = "com.zeroindex.intake.timer.EXTEND"
        const val EXTRA_SECONDS = "seconds"
        const val EXTRA_LABEL = "label"
        const val EXTRA_VIBRATE = "vibrate"
        const val EXTRA_TOTAL = "total"
        const val EXTRA_SOUND = "sound"

        /** The alert chosen when the rest last started, so a later +15 s, -15 s or resume keeps it. */
        private var lastSound: RestSound = RestSound.OFF
        private var lastVibrate: Boolean = true

        /** Bumped by every stop; a countdown only alerts if it is unchanged since it started. */
        @Volatile private var alertEpoch = 0

        /** Guards the per-second post against a stop or pause that lands while it is being built. */
        private val postLock = Any()
        private var tickGeneration = 0

        /** True while the service is asked to stay in the foreground for a workout in progress. */
        @Volatile private var holding = false

        /** True from onCreate to onDestroy; and while the service has answered a foreground start with startForeground. */
        @Volatile private var serviceAlive = false
        @Volatile private var foregroundEntered = false

        private val _state = MutableStateFlow(TimerState())

        /** True while a hold was requested and not released (so a release is only sent when something is held). */
        fun isHolding(): Boolean = holding

        /**
         * A workout is in progress: keep the foreground service up (with the workout's notification) for the whole session.
         * Returns false when Android refused to start it (the app was in the background): the caller then posts a plain
         * notification, and the next state change tries again.
         */
        fun hold(context: Context): Boolean {
            holding = true
            // Already in the foreground: the notification is updated through the notification manager, and no second
            // startForegroundService request is made (each one would have to be answered by startForeground).
            if (!TimerForegroundPolicy.shouldRequestForeground(serviceAlive && foregroundEntered)) return true
            val hold = Intent(context, TimerService::class.java).setAction(ACTION_HOLD)
            // Q21-4: startForegroundService starts a clock (about 10 s) that a busy main thread can miss (the workout screen's first
            // composition on a slow device), and missing it kills the app. A plain startService has no such deadline and is allowed
            // while the app is in front, which is when a workout starts; the service enters the foreground itself on arrival.
            // Only a refusal (the app is in the background) falls back to startForegroundService, which the service answers first thing.
            return runCatching { context.startService(hold) ?: error("service not found") }
                .recoverCatching { androidx.core.content.ContextCompat.startForegroundService(context, hold) }
                .onFailure { holding = false }
                .isSuccess
        }

        /** The workout ended (finished or discarded): the service stops and its notification goes. Sends nothing when none is held. */
        fun release(context: Context) {
            cancelPendingAlert()
            clearDoneAlert(context)
            if (!holding && !serviceAlive) return
            holding = false
            runCatching { context.startService(Intent(context, TimerService::class.java).setAction(ACTION_RELEASE)) }
            _state.value = TimerState()
        }

        /** Observed by the UI so the on-screen countdown matches the notification. */
        val state: StateFlow<TimerState> = _state.asStateFlow()

        /** Q22-1: the "rest done" alert (its own id) outlived Discard, Finish and new workouts. A new rest or the workout's end removes it. */
        fun clearDoneAlert(context: Context) {
            runCatching {
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(DONE_NOTIFICATION_ID)
            }
        }

        fun start(context: Context, seconds: Int, label: String, vibrate: Boolean, sound: RestSound = RestSound.OFF) {
            clearDoneAlert(context)
            lastSound = sound
            lastVibrate = vibrate
            context.startService(
                Intent(context, TimerService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_SECONDS, seconds)
                    .putExtra(EXTRA_LABEL, label)
                    .putExtra(EXTRA_VIBRATE, vibrate)
                    .putExtra(EXTRA_SOUND, sound.name),
            )
        }

        /**
         * "+15 s" or "-15 s" on the rest strip: the countdown carries on with [seconds] more or less. Adding grows the ring
         * with it; taking away down to zero ends the rest (see [RestRules.adjust]).
         */
        fun extend(context: Context, seconds: Int, vibrate: Boolean) {
            val now = _state.value
            if (!now.running && now.remainingSeconds <= 0) return
            val adjusted = RestRules.adjust(now.remainingSeconds, now.totalSeconds, seconds)
            if (adjusted == null) {
                stop(context)
                return
            }
            lastVibrate = vibrate
            context.startService(
                Intent(context, TimerService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_SECONDS, adjusted.remainingSeconds)
                    .putExtra(EXTRA_TOTAL, adjusted.totalSeconds)
                    .putExtra(EXTRA_LABEL, now.label)
                    .putExtra(EXTRA_VIBRATE, vibrate)
                    .putExtra(EXTRA_SOUND, lastSound.name),
            )
        }

        /** The workout was paused: freeze a running rest where it is. */
        fun pause(context: Context) {
            if (!_state.value.running) return
            context.startService(Intent(context, TimerService::class.java).setAction(ACTION_PAUSE))
        }

        /** The workout carries on: a frozen rest counts down again from where it stopped. */
        fun resume(context: Context) {
            val now = _state.value
            if (!now.paused || now.remainingSeconds <= 0) return
            context.startService(
                Intent(context, TimerService::class.java)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_SECONDS, now.remainingSeconds)
                    .putExtra(EXTRA_TOTAL, now.totalSeconds)
                    .putExtra(EXTRA_LABEL, now.label)
                    .putExtra(EXTRA_VIBRATE, lastVibrate)
                    .putExtra(EXTRA_SOUND, lastSound.name),
            )
        }

        /** Any rest in flight is over: its "done" alert must not post. Safe from any thread and without a service start. */
        fun cancelPendingAlert() { alertEpoch++ }

        fun stop(context: Context) {
            cancelPendingAlert()
            context.startService(
                Intent(context, TimerService::class.java).setAction(ACTION_STOP),
            )
        }

        fun format(seconds: Int): String {
            val m = seconds / 60
            val s = seconds % 60
            return "%d:%02d".format(m, s)
        }
    }
}

data class TimerState(
    val label: String = "",
    val remainingSeconds: Int = 0,
    val running: Boolean = false,
    /** The length of this rest, for the countdown ring. 0 when unknown. */
    val totalSeconds: Int = 0,
    /** True while the workout is paused and the rest is frozen. */
    val paused: Boolean = false,
)
