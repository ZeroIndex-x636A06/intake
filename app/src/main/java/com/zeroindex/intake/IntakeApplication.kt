package com.zeroindex.intake

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import com.zeroindex.intake.data.health.HealthSync
import com.zeroindex.intake.wear.WearBridge
import com.zeroindex.intake.work.BaselineWorker
import com.zeroindex.intake.work.SyncScheduler
import com.zeroindex.intake.work.TdeeWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltAndroidApp
class IntakeApplication : Application(), Configuration.Provider {

    /** WorkManager is initialised through Hilt so workers can inject (SPEC §8). */
    // All of these are dagger.Lazy: injecting the application must not build the database, the sync and watch services or
    // the settings store on the main thread before the first frame. Each is built on the background thread that uses it.
    @Inject lateinit var workerFactoryLazy: dagger.Lazy<HiltWorkerFactory>
    @Inject lateinit var healthSyncLazy: dagger.Lazy<HealthSync>
    @Inject lateinit var credentialsLazy: dagger.Lazy<com.zeroindex.intake.data.backup.remote.BackupCredentialStore>
    @Inject lateinit var syncSchedulerLazy: dagger.Lazy<SyncScheduler>
    @Inject lateinit var wearBridgeLazy: dagger.Lazy<WearBridge>
    @Inject lateinit var trainingLazy: dagger.Lazy<com.zeroindex.intake.data.repository.TrainingRepository>
    @Inject lateinit var interruptedTasksLazy: dagger.Lazy<com.zeroindex.intake.data.task.InterruptedTaskSweeper>
    @Inject lateinit var settingsRepositoryLazy: dagger.Lazy<com.zeroindex.intake.data.settings.SettingsRepository>
    @Inject lateinit var pauseStoreLazy: dagger.Lazy<com.zeroindex.intake.data.training.WorkoutPauseStore>

    private val workerFactory get() = workerFactoryLazy.get()
    private val interruptedTasks get() = interruptedTasksLazy.get()

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Every estimated 1RM follows the formula setting. Reading the settings once here puts it in place for code that
        // never collects settings itself (workers, the coach); the settings flow keeps it current after that.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { settingsRepositoryLazy.get().settings.first() }
        // A workout notification left over from a process that died (or a session ended elsewhere) is taken down at start.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            val training = trainingLazy.get()
            val pauseStore = pauseStoreLazy.get()
            // The settings first, so a restored notification honours the Now Bar switch.
            runCatching { settingsRepositoryLazy.get().settings.first() }
            val session = runCatching { training.activeSession() }
            val active = session.map { it?.id }
            if (active.isSuccess && com.zeroindex.intake.domain.task.WorkoutLiveTap.isStale(active.getOrNull())) {
                com.zeroindex.intake.timer.WorkoutLiveUpdate.clear(this@IntakeApplication)
            }
            // A workout still in progress when the process was (re)started: its notification and foreground service come back
            // now, not only once the workout screen is opened.
            session.getOrNull()?.let { s ->
                val name = runCatching { s.programDayId?.let { training.dayName(it) } }.getOrNull() ?: "Workout"
                com.zeroindex.intake.timer.WorkoutLiveUpdate.restoreAtLaunch(this@IntakeApplication, s.id, name, s.startedAt, pauseStore.forSession(s.id))
            }
        }
        // An export that was running when the app was force-stopped is settled now (partial file cleared, failure shown), at launch
        // and whenever an activity comes back to the front, not a minute later when WorkManager gets round to it (Q18-6).
        val sweepScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        // Fast path first: the worker's "running" marker files, no WorkManager involved (Q19-5).
        sweepScope.launch { runCatching { interruptedTasks.sweepMarkers() }; runCatching { interruptedTasks.sweep() } }
        registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: android.app.Activity) { sweepScope.launch { runCatching { interruptedTasks.sweep() } } }
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) = Unit
            override fun onActivityStarted(activity: android.app.Activity) = Unit
            override fun onActivityPaused(activity: android.app.Activity) = Unit
            override fun onActivityStopped(activity: android.app.Activity) = Unit
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: android.app.Activity) = Unit
        })
        // Warm the exercise photo index in the background, so the first exercise list or sheet does not parse it on
        // the main thread.
        Thread({ com.zeroindex.intake.ui.components.ExerciseImages.index(this) }, "exercise-index").start()
        // Build the date formatters (ICU symbol load) off the main thread, so Today's heading does not (QA 32 ANR).
        Thread({ runCatching { com.zeroindex.intake.domain.time.DateText.prewarm() } }, "date-warm").start()
        // Scheduling touches WorkManager's database and the credential store's encrypted prefs: off the main thread, so the
        // first frame is not waiting for it (a cold-start ANR on a slow device, Q17-4). All of it is idempotent.
        Thread({
            // SPEC §8: nightly recalculation. KEEP, so an existing schedule is not
            // reset on every launch.
            TdeeWorker.schedule(WorkManager.getInstance(this))
            // The weekly menu refresh is NOT scheduled here: it is an opt-in AI schedule, registered only when the
            // person turns on "Refresh saved menus weekly" in Settings → AI (MenuIngestionWorker.apply). A job
            // queued by an older version finds the switch off and does nothing.
            // Goal builder: a daily look at the baseline week; it does nothing unless one is running.
            BaselineWorker.schedule(WorkManager.getInstance(this))
            // Coach: a daily look at whether the weekly check-in is due.
            com.zeroindex.intake.work.CoachWorker.schedule(WorkManager.getInstance(this))
            // Round 3, item D: daily reminders (workout, meals, water, progress photo). A 15-minute check that does nothing
            // while every reminder is off.
            com.zeroindex.intake.work.ReminderWorker.schedule(WorkManager.getInstance(this))
            // The remote WebDAV / SFTP / SMB backup is gone. An old install may still have its nightly job queued and
            // its destination secrets stored: cancel the job and clear the secrets (idempotent, cheap).
            WorkManager.getInstance(this).cancelUniqueWork("nightly-backup")
            credentialsLazy.get().clearDestinationSecrets()
            // These three build the database, the settings store and the watch/health clients, so they run here, off the
            // main thread (cold-start audit item 10). Each only launches its own coroutines. Their coroutines first
            // collect from Room, which is also off the main thread.
            // SPEC §12: Health Connect follows local writes, debounced - never a timer.
            healthSyncLazy.get().start()
            // Amendment §3: device sync, only while paired.
            syncSchedulerLazy.get().start()
            // Amendment §2: mirror the session in progress to a paired watch.
            wearBridgeLazy.get().start()
        }, "startup-schedule").start()
    }
}
