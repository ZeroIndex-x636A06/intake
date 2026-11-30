package com.zeroindex.intake.data.task

import android.content.Context
import com.zeroindex.intake.data.backup.ImportPreview
import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskOutcome
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What a task was started with. It lives in a file under app storage, not in WorkManager's input data (which is limited to
 * a few KB and is not the place for anything private). It never holds an API key or a passphrase: the key is read from
 * encrypted storage inside the worker, the passphrase stays in memory ([TaskMemory]).
 */
@Serializable
data class TaskInput(
    val kind: String,
    val key: String,
    val title: String,
    val params: Map<String, String> = emptyMap(),
)

/** One file per task under `files/tasks`. A finished task's file is deleted; a failed one keeps its file so Retry can start it again. */
@Singleton
class TaskInputStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir get() = File(context.filesDir, "tasks").also { it.mkdirs() }

    fun write(id: String, input: TaskInput) = atomic(File(dir, "$id.json"), json.encodeToString(TaskInput.serializer(), input))

    fun read(id: String): TaskInput? = runCatching {
        File(dir, "$id.json").takeIf { it.isFile }?.let { json.decodeFromString(TaskInput.serializer(), it.readText()) }
    }.getOrNull()

    fun delete(id: String) {
        runCatching { File(dir, "$id.json").delete() }
        runCatching { File(dir, "$id.settled").delete() }
        runCatching { File(dir, "$id.running").delete() }
    }

    /** An interrupted task whose partial result was already cleared and whose failure was already shown (see [InterruptedTaskSweeper]). */
    fun markSettled(id: String) {
        runCatching { File(dir, "$id.settled").writeText("1") }
        clearRunning(id)
    }

    /**
     * The worker's own marker (Q19-5): written when a task's work begins and removed when it ends in any way (done, failed,
     * cancelled). A marker that is still there in a NEW process, for a task that is not live in memory, means the process
     * was ended in the middle of it. The sweeper reads these straight from files at app start, without waiting for WorkManager.
     */
    fun markRunning(id: String) {
        runCatching { File(dir, "$id.running").writeText("1") }
    }

    fun clearRunning(id: String) {
        runCatching { File(dir, "$id.running").delete() }
    }

    fun runningIds(): List<String> = runCatching {
        dir.listFiles { f -> f.isFile && f.name.endsWith(".running") }.orEmpty().map { it.name.removeSuffix(".running") }
    }.getOrDefault(emptyList())

    fun isSettled(id: String): Boolean = runCatching { File(dir, "$id.settled").isFile }.getOrDefault(false)

    /** A small result a screen picks up when it returns (the review notes of a menu import, the AI's workout draft). */
    fun putResult(kind: TaskKind, key: String, text: String) = atomic(File(dir, "result-${kind.key}-${safe(key)}.json"), text)

    fun result(kind: TaskKind, key: String): String? =
        runCatching { File(dir, "result-${kind.key}-${safe(key)}.json").takeIf { it.isFile }?.readText() }.getOrNull()

    fun clearResult(kind: TaskKind, key: String) {
        runCatching { File(dir, "result-${kind.key}-${safe(key)}.json").delete() }
    }

    /** Files of tasks that were never finished or dismissed are removed after two weeks. */
    fun sweep(nowMs: Long) {
        runCatching { dir.listFiles()?.filter { nowMs - it.lastModified() > TWO_WEEKS_MS }?.forEach { it.delete() } }
    }

    private fun safe(key: String) = key.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun atomic(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }

    private companion object {
        const val TWO_WEEKS_MS = 14L * 24 * 60 * 60 * 1000
    }
}

/**
 * Things that must not be written anywhere: a backup's passphrase, and the parsed backup waiting for the person's "Apply".
 * They live in memory for this process only. If Android ends the process, the task fails cleanly ("start it again")
 * and nothing was written: the apply itself is one database transaction.
 */
@Singleton
class TaskMemory @Inject constructor() {
    private val secrets = ConcurrentHashMap<String, CharArray>()

    /** Ids of the tasks this process started or is running now. A task WorkManager lists as running that is not here belongs to a process that ended. */
    val live: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile var preview: ImportPreview? = null

    fun putSecret(taskKey: String, value: CharArray) {
        secrets[taskKey] = value
    }

    /** Hands the secret over once and wipes the stored copy. */
    fun takeSecret(taskKey: String): CharArray? = secrets.remove(taskKey)

    fun hasSecret(taskKey: String): Boolean = secrets.containsKey(taskKey)

    fun clearSecret(taskKey: String) {
        secrets.remove(taskKey)?.fill('\u0000')
    }
}

/** A kind of task's work. Expected failures are returned as [TaskOutcome.Failed], not thrown. Cancellation is thrown through. */
interface TaskRunner {
    suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome

    /** Called when the task was interrupted (the process was ended) so a half-written result can be removed. Default: nothing to remove. */
    fun cleanupAfterInterruption(input: TaskInput) = Unit
}
