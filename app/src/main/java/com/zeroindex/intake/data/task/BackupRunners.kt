package com.zeroindex.intake.data.task

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.zeroindex.intake.data.backup.BackupService
import com.zeroindex.intake.data.backup.ImportException
import com.zeroindex.intake.data.backup.WrongPassphraseException
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.backup.ImportMessages
import com.zeroindex.intake.domain.task.BackupStages
import com.zeroindex.intake.domain.task.ExportEnd
import com.zeroindex.intake.domain.task.ExportPartialFile
import com.zeroindex.intake.domain.task.PartialFileAction
import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.TaskNotificationText
import com.zeroindex.intake.domain.task.TaskOutcome
import com.zeroindex.intake.domain.time.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Export: collect every table, optionally encrypt, write to the file the person chose. A partly written file is deleted on cancel, and emptied (kept for Retry) on a failure; the person's Dismiss deletes it. */
class BackupExportRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backup: BackupService,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val memory: TaskMemory,
) : TaskRunner {
    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val uri = Uri.parse(input.params.getValue(P_URI))
        val wantsPassphrase = input.params[P_PASSPHRASE] == "1"
        val secretKey = BackgroundTaskManager.secretKey(TaskKind.BACKUP_EXPORT, input.key)
        val passphrase = memory.takeSecret(secretKey)
        if (wantsPassphrase && (passphrase == null || passphrase.isEmpty())) {
            return TaskOutcome.Failed("The passphrase is not kept after the app closes. Start the export again and enter it.", retryable = false, link = TaskLink.BACKUP)
        }
        val encrypted = wantsPassphrase
        try {
            report(BackupStages.exportCollecting(encrypted, 0, 0))
            // Rows go from the database to the file a page at a time: the export is never held in memory.
            // The write runs on its own job so Cancel is felt at once: awaiting it is cancellable, whereas a blocking write (or the
            // key derivation of a passphrase export) would hold the cancel back for many seconds with the empty file still in the folder.
            var open: java.io.OutputStream? = null
            val writing = CoroutineScope(Dispatchers.IO).async {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")
                open = out
                out.use { stream ->
                    backup.exportTo(
                        out = stream,
                        passphrase = passphrase,
                        onTable = { done, total -> report(BackupStages.exportCollecting(encrypted, done, total)) },
                        onEncrypting = { report(BackupStages.exportEncrypting()) },
                    )
                }
            }
            val size = try {
                writing.await()
            } catch (e: CancellationException) {
                // Stop the writer (its next write fails) before the file is removed in the handler below.
                runCatching { open?.close() }
                writing.cancel()
                throw e
            }
            settings.setLastExportAt(clock.nowMillis())
            val note = if (encrypted) "Encrypted with your passphrase." else "Not encrypted: keep it somewhere private."
            return TaskOutcome.Done("Export saved (${TaskNotificationText.bytes(size, null)}). $note", TaskLink.BACKUP)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { clearPartial(uri, ExportEnd.CANCELLED, wantsPassphrase) }
            throw e
        } catch (e: Throwable) {
            // Throwable on purpose: running out of memory is an Error, and it must still remove the file and report a failure.
            withContext(NonCancellable) { clearPartial(uri, ExportEnd.FAILED, wantsPassphrase) }
            val reason = if (e is OutOfMemoryError) "The phone ran out of memory while exporting. Nothing was kept." else "Could not write the export there. Nothing was kept."
            return TaskOutcome.Failed(reason, retryable = !wantsPassphrase, link = TaskLink.BACKUP)
        } finally {
            passphrase?.fill('\u0000')
        }
    }

    /** The file the picker made is emptied (Retry reuses it) or deleted, by [ExportPartialFile]. */
    private fun clearPartial(uri: Uri, end: ExportEnd, withPassphrase: Boolean) =
        applyPartial(context, uri, ExportPartialFile.afterEnd(end, ExportPartialFile.retryOffered(withPassphrase)))

    /** The app was closed while the file was being written (or the task was stopped): the half-written export is cleared. */
    override fun cleanupAfterInterruption(input: TaskInput) {
        val uri = input.params[P_URI]?.let(Uri::parse) ?: return
        clearPartial(uri, ExportEnd.INTERRUPTED, input.params[P_PASSPHRASE] == "1")
    }

    companion object {
        const val P_URI = "uri"
        const val P_PASSPHRASE = "passphrase"

        /**
         * Deletes the document, so no 0-byte file is left. A MediaStore entry goes through the resolver; a file that cannot be
         * deleted is at least emptied.
         */
        fun deletePartial(context: Context, uri: Uri) {
            val resolver = context.contentResolver
            val deleted = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false) ||
                runCatching { resolver.delete(uri, null, null) > 0 }.getOrDefault(false)
            if (!deleted) emptyPartial(context, uri)
        }

        /** Truncates the document and keeps it, so a Retry has somewhere to write. Does nothing if the document is gone. */
        fun emptyPartial(context: Context, uri: Uri) {
            runCatching { context.contentResolver.openOutputStream(uri, "wt")?.close() }
        }

        fun applyPartial(context: Context, uri: Uri, action: PartialFileAction) = when (action) {
            PartialFileAction.DELETE -> deletePartial(context, uri)
            PartialFileAction.EMPTY -> emptyPartial(context, uri)
        }
    }
}

/** Reads and checks a backup file, then keeps the parsed result in memory for the person's review. Nothing is written to the database. */
class BackupReadRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val backup: BackupService,
    private val memory: TaskMemory,
) : TaskRunner {
    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val uri = Uri.parse(input.params.getValue(BackupExportRunner.P_URI))
        val wantsPassphrase = input.params[BackupExportRunner.P_PASSPHRASE] == "1"
        val passphrase = memory.takeSecret(BackgroundTaskManager.secretKey(TaskKind.BACKUP_READ, input.key))
        if (wantsPassphrase && passphrase == null) {
            return TaskOutcome.Failed("The passphrase is not kept after the app closes. Choose the file again and enter it.", retryable = false, outcome = NEEDS_PASSPHRASE, link = TaskLink.BACKUP)
        }
        try {
            val bytes = readAll(uri, wantsPassphrase, report) ?: return TaskOutcome.Failed("Could not read that file.", link = TaskLink.BACKUP)
            if (backup.needsPassphrase(bytes) && passphrase == null) {
                return TaskOutcome.Failed("This backup is encrypted. Enter its passphrase.", retryable = false, outcome = NEEDS_PASSPHRASE, link = TaskLink.BACKUP)
            }
            val encrypted = backup.needsPassphrase(bytes)
            val preview = backup.preview(
                bytes, passphrase,
                onUnlocking = { report(BackupStages.readUnlocking()) },
                onTable = { done, total -> report(BackupStages.readTables(encrypted, done, total)) },
            )
            memory.preview = preview
            val changes = preview.totalChanges + preview.settingsCount
            return TaskOutcome.Done("Backup read: $changes change${if (changes == 1) "" else "s"} to review before anything is imported.", TaskLink.BACKUP)
        } catch (e: WrongPassphraseException) {
            return TaskOutcome.Failed(e.message ?: ImportMessages.WRONG_PASSPHRASE, retryable = false, outcome = WRONG_PASSPHRASE, link = TaskLink.BACKUP)
        } catch (e: ImportException) {
            return TaskOutcome.Failed(e.message ?: ImportMessages.UNREADABLE, retryable = false, link = TaskLink.BACKUP)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Anything unexpected (for example an out-of-range value in a damaged file) is a plain sentence, never a crash.
            return TaskOutcome.Failed(ImportMessages.UNREADABLE, retryable = false, link = TaskLink.BACKUP)
        } finally {
            passphrase?.fill('\u0000')
        }
    }

    private suspend fun readAll(uri: Uri, encrypted: Boolean, report: (StageUpdate) -> Unit): ByteArray? = withContext(Dispatchers.IO) {
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: -1L
        val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() ?: return@withContext null
        stream.use { input ->
            val out = ByteArrayOutputStream(if (size in 1..Int.MAX_VALUE.toLong()) size.toInt() else 64 * 1024)
            val buffer = ByteArray(256 * 1024)
            var total = 0L
            while (true) {
                ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                total += n
                report(BackupStages.readFile(encrypted, total, size))
            }
            out.toByteArray()
        }
    }

    companion object {
        const val WRONG_PASSPHRASE = "wrong_passphrase"
        const val NEEDS_PASSPHRASE = "needs_passphrase"
    }
}

/** Applies the reviewed backup in one transaction. The preview is in memory: if the app was closed, it fails cleanly and nothing was changed. */
class BackupApplyRunner @Inject constructor(
    private val backup: BackupService,
    private val memory: TaskMemory,
) : TaskRunner {
    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val preview = memory.preview
            ?: return TaskOutcome.Failed("The backup is no longer loaded because the app was closed. Nothing was changed. Choose the file again.", retryable = false, link = TaskLink.BACKUP)
        val restoreSettings = input.params[P_SETTINGS] == "1"
        val settingsToo = restoreSettings && preview.settingsCount > 0
        val count = preview.totalChanges + if (settingsToo) preview.settingsCount else 0
        return try {
            report(BackupStages.applying(0, 0))
            backup.apply(preview, restoreSettings) { done, total -> report(BackupStages.applying(done, total)) }
            memory.preview = null
            TaskOutcome.Done("Imported $count change${if (count == 1) "" else "s"}.", TaskLink.BACKUP)
        } catch (e: CancellationException) {
            // The transaction rolled back: nothing was changed.
            throw e
        } catch (e: Exception) {
            TaskOutcome.Failed("Import failed; nothing was changed.", link = TaskLink.BACKUP)
        }
    }

    companion object {
        const val P_SETTINGS = "settings"
    }
}
