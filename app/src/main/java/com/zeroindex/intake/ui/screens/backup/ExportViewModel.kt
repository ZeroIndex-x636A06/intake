package com.zeroindex.intake.ui.screens.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.zeroindex.intake.data.task.BackgroundTaskManager
import com.zeroindex.intake.data.task.BackupApplyRunner
import com.zeroindex.intake.data.task.BackupExportRunner
import com.zeroindex.intake.data.task.BackupReadRunner
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.ExportPartialFile
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.backup.BackupService
import com.zeroindex.intake.data.backup.ImportException
import com.zeroindex.intake.data.backup.ImportPreview
import com.zeroindex.intake.data.backup.WrongPassphraseException
import com.zeroindex.intake.data.photos.ProgressPhotoRepository
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.backup.ImportMessages
import com.zeroindex.intake.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImportStage {
    data object Idle : ImportStage
    data class NeedsPassphrase(val uri: Uri, val wrong: Boolean = false) : ImportStage

    /** Reading, unlocking or applying a backup in the background; [fraction] is null while the true share is unknown. */
    data class Working(val label: String, val fraction: Float? = null) : ImportStage

    /** [restoreSettings]: whether the listed setting differences are applied. Nothing else touches settings. */
    data class Review(val preview: ImportPreview, val restoreSettings: Boolean = true) : ImportStage
}

/**
 * Local export and import (Settings > Sync and export): everything as one JSON file, optionally encrypted with a
 * passphrase typed for that file, three CSV spreadsheets, and an optional zip of the progress photos. Old `.intake`
 * files from the removed remote backups still import: the decrypt path in [BackupService] is unchanged.
 */
@HiltViewModel
class ExportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val backupService: BackupService,
    private val photos: ProgressPhotoRepository,
    private val clock: Clock,
    private val tasks: BackgroundTaskManager,
) : ViewModel() {

    val lastExportAt: StateFlow<Long?> = settingsRepository.settings.map { it.lastExportAtMillis }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val includePhotos: StateFlow<Boolean> = settingsRepository.settings.map { it.exportIncludePhotos }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val message = MutableStateFlow<String?>(null)

    /** The failed export that "Retry" runs again (its input is kept for that), or null when the message has no retry. */
    val retryExportId = MutableStateFlow<String?>(null)
    val import = MutableStateFlow<ImportStage>(ImportStage.Idle)

    fun setIncludePhotos(on: Boolean) {
        viewModelScope.launch {
            settingsRepository.setExportIncludePhotos(on)
            message.value = if (on) "Saved: progress photos are included in the export." else "Saved: progress photos are left out of the export."
        }
    }

    /** The export in the background (the same task the notification shows), or null when none is running. */
    val exportTask = MutableStateFlow<BackgroundTask?>(null)

    private val tracked = HashSet<String>()
    private val handled = HashSet<String>()
    private var hideWorking = false
    private var readTaskId: String? = null
    private var pendingUri: Uri? = null

    init {
        viewModelScope.launch {
            tasks.observeKind(TaskKind.BACKUP_EXPORT).collect { list ->
                val t = list.firstOrNull()
                exportTask.value = t?.takeIf { it.isRunning }
                if (t != null && t.isRunning && tracked.add(t.id)) {
                    // A new export started (here or from a notification's Retry): the earlier result no longer applies.
                    message.value = null
                    retryExportId.value = null
                }
                // A task that failed in an earlier process (the app was force-stopped) is shown too, unless it was already dealt with.
                val seenHere = t != null && t.id in tracked
                val unseenFailure = t != null && t.state == TaskState.FAILED && !seenHere && !tasks.wasHandled(t.id)
                if (t != null && t.state.isFinished && (seenHere || unseenFailure) && handled.add(t.id)) {
                    message.value = if (t.state == TaskState.DONE) t.summary else if (t.state == TaskState.FAILED) t.failure else null
                    if (t.state == TaskState.FAILED && t.retryable && tasks.canRetry(t.id)) {
                        // Its input stays so Retry can run it again; the file stays (emptied) for the same reason.
                        retryExportId.value = t.id
                        if (seenHere) tasks.dismiss(t, keepInput = true)
                    } else {
                        retryExportId.value = null
                        tasks.markHandled(t.id)
                        tasks.dismiss(t)
                    }
                }
            }
        }
        viewModelScope.launch {
            tasks.observeKind(TaskKind.BACKUP_READ).collect { list -> list.firstOrNull()?.let { onImportTask(it) } }
        }
        viewModelScope.launch {
            tasks.observeKind(TaskKind.BACKUP_APPLY).collect { list -> list.firstOrNull()?.let { onImportTask(it) } }
        }
    }

    /** Both import steps report here: running shows progress, a finished read opens the review, a finished apply says what changed. */
    private fun onImportTask(t: BackgroundTask) {
        if (t.isRunning) {
            tracked += t.id
            readTaskId = t.id
            if (!hideWorking) import.value = ImportStage.Working(t.stage, t.progress.fractionOrNull)
            return
        }
        if (t.id !in tracked || !handled.add(t.id)) return
        hideWorking = false
        when {
            t.state == TaskState.CANCELLED -> import.value = ImportStage.Idle
            t.kind == TaskKind.BACKUP_READ && t.state == TaskState.DONE -> {
                val preview = tasks.memory.preview
                if (preview == null) {
                    import.value = ImportStage.Idle
                    message.value = "The backup is no longer loaded. Choose the file again."
                } else {
                    import.value = ImportStage.Review(preview)
                }
            }
            t.outcome == BackupReadRunner.WRONG_PASSPHRASE || t.outcome == BackupReadRunner.NEEDS_PASSPHRASE ->
                import.value = pendingUri?.let { ImportStage.NeedsPassphrase(it, wrong = t.outcome == BackupReadRunner.WRONG_PASSPHRASE) } ?: ImportStage.Idle
            else -> {
                import.value = ImportStage.Idle
                message.value = if (t.state == TaskState.DONE) t.summary else t.failure
            }
        }
        tasks.dismiss(t)
    }

    fun exportTo(uri: Uri, passphrase: String) {
        // The picked file stays writable for the background task even if the app is closed and reopened meanwhile.
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        val withPass = passphrase.isNotEmpty()
        // The earlier result ("Export saved ... Not encrypted", or a failure) says nothing about this export.
        message.value = null
        retryExportId.value = null
        tasks.start(
            TaskKind.BACKUP_EXPORT, "export", "Export",
            mapOf(BackupExportRunner.P_URI to uri.toString(), BackupExportRunner.P_PASSPHRASE to if (withPass) "1" else "0"),
            secret = passphrase.takeIf { withPass }?.toCharArray(),
            replace = true,
        )
    }

    /** "Retry" under a failed export's message: another explicit tap, never automatic. */
    fun retryExport() {
        val id = retryExportId.value ?: return
        retryExportId.value = null
        message.value = null
        tasks.markHandled(id)
        if (!tasks.retry(id)) message.value = "That export can no longer be repeated here. Start it again."
    }

    fun cancelExport() {
        exportTask.value?.let { tasks.cancel(it.id) }
    }

    fun csvTo(uri: Uri, kind: CsvKind) = viewModelScope.launch {
        val ok = runCatching {
            val bytes = when (kind) {
                CsvKind.FOOD -> backupService.foodLogCsv()
                CsvKind.WORKOUTS -> backupService.workoutCsv()
                CsvKind.BODY -> backupService.bodyMetricCsv()
            }
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("no stream") }
        }.isSuccess
        message.value = if (ok) "${kind.label} CSV saved." else "Could not write the CSV there."
    }

    /** The photo files as a zip. The JSON export carries photo metadata only; this is the opt-in file carrier. */
    fun photosTo(uri: Uri) = viewModelScope.launch {
        val count = runCatching {
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { photos.writeZip(it) } ?: error("no stream") }
        }.getOrNull()
        message.value = if (count == null) "Could not write the photos there." else "Saved $count photo${if (count == 1) "" else "s"} to a zip."
    }

    fun importFrom(uri: Uri) = viewModelScope.launch {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        pendingUri = uri
        // Only the first bytes: enough to tell whether the file is encrypted. The whole file is read by the background task.
        val header = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(HEADER_BYTES)
                    val n = stream.read(buffer)
                    buffer.copyOf(maxOf(n, 0))
                }
            }.getOrNull()
        }
        if (header == null) {
            message.value = "Could not read that file."
            return@launch
        }
        if (backupService.needsPassphrase(header)) import.value = ImportStage.NeedsPassphrase(uri) else startRead(uri, null)
    }

    fun unlockImport(passphrase: String) {
        val stage = import.value as? ImportStage.NeedsPassphrase ?: return
        startRead(stage.uri, passphrase.toCharArray())
    }

    private fun startRead(uri: Uri, passphrase: CharArray?) {
        hideWorking = false
        pendingUri = uri
        import.value = ImportStage.Working("Starting")
        tasks.start(
            TaskKind.BACKUP_READ, "import", "Reading backup",
            mapOf(BackupExportRunner.P_URI to uri.toString(), BackupExportRunner.P_PASSPHRASE to if (passphrase != null) "1" else "0"),
            secret = passphrase, replace = true,
        )
    }

    fun applyImport() {
        val stage = import.value as? ImportStage.Review ?: return
        val settingsToo = stage.restoreSettings && stage.preview.settingsCount > 0
        hideWorking = false
        import.value = ImportStage.Working("Starting")
        tasks.start(
            TaskKind.BACKUP_APPLY, "import", "Importing backup",
            mapOf(BackupApplyRunner.P_SETTINGS to if (settingsToo) "1" else "0"), replace = true,
        )
    }

    /** "Keep going in the background": the dialog closes; the task, its notification and the result carry on. */
    fun hideProgress() {
        hideWorking = true
        import.value = ImportStage.Idle
    }

    /** Stops the reading or the importing in flight. An import in a transaction that is stopped changes nothing. */
    fun cancelWork() {
        readTaskId?.let(tasks::cancel)
        tasks.clearNotifications(TaskKind.BACKUP_READ, "import")
        hideWorking = false
        import.value = ImportStage.Idle
    }

    fun setRestoreSettings(on: Boolean) {
        val stage = import.value as? ImportStage.Review ?: return
        import.value = stage.copy(restoreSettings = on)
    }

    fun cancelImport() {
        tasks.memory.preview = null
        // The "Backup read ... to review" notification is out of date once the review is dropped.
        tasks.clearNotifications(TaskKind.BACKUP_READ, "import")
        import.value = ImportStage.Idle
    }
    fun clearMessage() {
        message.value = null
        // Dismissing a failure instead of retrying: the emptied file is deleted, so no 0-byte file stays in the person's folder.
        val failedId = retryExportId.value
        retryExportId.value = null
        if (failedId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val uri = tasks.discard(failedId)?.params?.get(BackupExportRunner.P_URI)?.let(Uri::parse) ?: return@launch
                BackupExportRunner.applyPartial(context, uri, ExportPartialFile.onDismiss())
            }
        }
    }
}

private const val HEADER_BYTES = 64

enum class CsvKind(val label: String, val fileStem: String) {
    FOOD("Food log", "food-log"),
    WORKOUTS("Workouts", "workouts"),
    BODY("Body metrics", "body-metrics"),
}
