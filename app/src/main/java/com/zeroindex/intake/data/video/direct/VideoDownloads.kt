package com.zeroindex.intake.data.video.direct

import android.content.Context
import com.zeroindex.intake.data.db.dao.VideoDao
import com.zeroindex.intake.data.db.entity.DownloadedVideoEntity
import com.zeroindex.intake.data.db.entity.newId
import com.zeroindex.intake.data.task.BackgroundTaskManager
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskState
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.videos.VideoMeta
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where one download is. */
sealed interface DownloadState {
    /** [percent] is 0 to 100, or -1 while yt-dlp has not reported yet. */
    data class Running(val percent: Float) : DownloadState
    data class Failed(val message: String) : DownloadState
}

/** What the Downloaded screen draws for one row. */
data class DownloadedVideo(val id: String, val videoId: String, val title: String, val channelTitle: String, val durationSec: Int?, val thumbnailUrl: String?, val sizeBytes: Long)

/**
 * Downloads made with yt-dlp (opt-in). Files live in `files/video_downloads` (app-private storage, never shared storage and
 * never in a backup); the `downloaded_video` row lists them. A download is a background task ([BackgroundTaskManager]):
 * it keeps going when the screen or the app is left, with a progress notification and Cancel. If Android ends the process
 * the work starts again by itself (a download is safe to repeat), and any partial file is replaced. yt-dlp reports a
 * percentage, not bytes, so that is what the bar shows. Delete removes the file first, then soft-deletes the row.
 */
@Singleton
class VideoDownloads @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: VideoDao,
    private val engine: YtDlpEngine,
    private val clock: Clock,
    private val tasks: BackgroundTaskManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dismissed = MutableStateFlow<Set<String>>(emptySet())

    /** Downloads in progress or failed, by video id: the same tasks the notification shows. */
    val active: StateFlow<Map<String, DownloadState>> = combine(tasks.observeKind(TaskKind.VIDEO_DOWNLOAD), dismissed) { list, hidden ->
        list.mapNotNull { t ->
            when {
                t.isRunning -> t.key to DownloadState.Running(t.progress.fractionOrNull?.times(100f) ?: -1f)
                t.state == TaskState.FAILED && t.id !in hidden -> t.key to DownloadState.Failed(t.failure ?: "The download failed.")
                else -> null
            }
        }.toMap()
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val directory: File get() = File(context.filesDir, "video_downloads")

    fun observe(): Flow<List<DownloadedVideo>> = kotlinx.coroutines.flow.flow {
        dao.observeDownloaded().collect { rows ->
            emit(rows.map { DownloadedVideo(it.id, it.videoId, it.title, it.channelTitle, it.durationSec, it.thumbnailUrl, it.sizeBytes) })
        }
    }

    /** The file of a finished download of [videoId], or null (no row, or the file is gone). */
    suspend fun fileFor(videoId: String): File? = withContext(Dispatchers.IO) {
        val row = dao.downloadedByVideoId(videoId) ?: return@withContext null
        File(directory, row.fileName).takeIf { it.isFile }
    }

    /** Bytes on disk for every download, for "Storage used". */
    fun usedBytes(rows: List<DownloadedVideo>): Long = rows.sumOf { it.sizeBytes }

    /** A person's tap: starts the download as a background task (one per video). */
    fun start(meta: VideoMeta) {
        tasks.start(
            TaskKind.VIDEO_DOWNLOAD, meta.id, "Downloading ${meta.title.ifBlank { "video" }}",
            mapOf(
                "title" to meta.title, "channel" to meta.channelTitle, "duration" to meta.durationSec.toString(),
                "thumb" to meta.thumbnailUrl.orEmpty(),
            ),
            replace = true,
        )
    }

    /** What the background task runs. Reports yt-dlp's percentage; returns the saved file. */
    suspend fun downloadNow(meta: VideoMeta, onProgress: (Float) -> Unit): File {
        val id = meta.id
        fileFor(id)?.let { return it }
        val file = engine.download(id, directory, processId = id, onProgress = onProgress)
        val now = clock.nowMillis()
        dao.upsertDownloaded(
            DownloadedVideoEntity(
                id = newId(), videoId = id, title = meta.title.ifBlank { "YouTube video" }, channelTitle = meta.channelTitle,
                durationSec = meta.durationSec.takeIf { it > 0 }, thumbnailUrl = meta.thumbnailUrl, fileName = file.name,
                sizeBytes = file.length(), createdAt = now, updatedAt = now,
            ),
        )
        return file
    }

    /** Stops a running download and removes what it had written. */
    fun cancel(videoId: String) {
        engine.cancel(videoId)
        scope.launch {
            tasks.observe(TaskKind.VIDEO_DOWNLOAD, videoId).first()?.takeIf { it.isRunning }?.let { tasks.cancel(it.id) }
        }
    }

    fun dismissFailure(videoId: String) {
        scope.launch {
            tasks.observe(TaskKind.VIDEO_DOWNLOAD, videoId).first()?.let { t -> dismissed.update { it + t.id } }
        }
    }

    /** Delete: the file goes first, then the row is soft-deleted. */
    suspend fun delete(id: String, videoId: String) = withContext(Dispatchers.IO) {
        val row = dao.downloadedByVideoId(videoId)
        if (row != null) runCatching { File(directory, row.fileName).delete() }
        dao.softDeleteDownloaded(id, clock.nowMillis())
    }
}
