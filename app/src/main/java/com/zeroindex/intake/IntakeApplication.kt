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
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var healthSync: HealthSync
    @Inject lateinit var credentials: com.zeroindex.intake.data.backup.remote.BackupCredentialStore
    @Inject lateinit var syncScheduler: SyncScheduler
    @Inject lateinit var wearBridge: WearBridge
    @Inject lateinit var training: com.zeroindex.intake.data.repository.TrainingRepository
    @Inject lateinit var settingsRepository: com.zeroindex.intake.data.settings.SettingsRepository

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        // Every estimated 1RM follows the formula setting. Reading the settings once here puts it in place for code that
        // never collects settings itself (workers, the coach); the settings flow keeps it current after that.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch { settingsRepository.settings.first() }
        // A workout notification left over from a process that died (or a session ended elsewhere) is taken down at start.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            val active = runCatching { training.activeSession()?.id }
            if (active.isSuccess && com.zeroindex.intake.domain.task.WorkoutLiveTap.isStale(active.getOrNull())) {
                com.zeroindex.intake.timer.WorkoutLiveUpdate.clear(this@IntakeApplication)
            }
        }
        // Warm the exercise photo index in the background, so the first exercise list or sheet does not parse it on
        // the main thread.
        Thread({ com.zeroindex.intake.ui.components.ExerciseImages.index(this) }, "exercise-index").start()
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
            credentials.clearDestinationSecrets()
        }, "startup-schedule").start()
        // SPEC §12: Health Connect follows local writes, debounced - never a timer.
        healthSync.start()
        // Amendment §3: device sync, only while paired.
        syncScheduler.start()
        // Amendment §2: mirror the session in progress to a paired watch.
        wearBridge.start()
    }
}
