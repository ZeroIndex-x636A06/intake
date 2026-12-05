package com.zeroindex.intake.data.task

import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.video.AiWorkoutExercise
import com.zeroindex.intake.data.ai.video.VideoWorkoutAi
import com.zeroindex.intake.data.video.direct.TranscriptRepository
import com.zeroindex.intake.data.video.direct.TranscriptResult
import com.zeroindex.intake.data.video.direct.VideoDownloads
import com.zeroindex.intake.data.video.direct.YtDlpEngine
import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.TaskOutcome
import com.zeroindex.intake.domain.task.TaskProgress
import com.zeroindex.intake.domain.videos.ChapterParser
import com.zeroindex.intake.domain.videos.Transcript
import com.zeroindex.intake.domain.videos.VideoMeta
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A yt-dlp download. The bar is yt-dlp's own percentage; a cancel stops it and removes the partial file. */
class VideoDownloadRunner @Inject constructor(
    private val downloads: VideoDownloads,
    private val engine: YtDlpEngine,
) : TaskRunner {
    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val meta = VideoMeta(
            id = input.key,
            title = input.params["title"].orEmpty(),
            channelTitle = input.params["channel"].orEmpty(),
            durationSec = input.params["duration"]?.toIntOrNull() ?: 0,
            thumbnailUrl = input.params["thumb"]?.takeIf { it.isNotBlank() },
        )
        report(StageUpdate("Starting the download", TaskProgress.Indeterminate))
        return try {
            downloads.downloadNow(meta) { percent ->
                report(StageUpdate("Downloading: ${percent.toInt()}%", TaskProgress.ofFraction(percent / 100f)))
            }
            TaskOutcome.Done("Downloaded ${meta.title.ifBlank { "the video" }}. It plays offline.", TaskLink.video(input.key))
        } catch (e: CancellationException) {
            engine.cancel(input.key)
            throw e
        } catch (e: Exception) {
            TaskOutcome.Failed(e.message ?: "The download failed.", link = TaskLink.video(input.key))
        }
    }
}

/** "Get transcript": yt-dlp captions, kept on the phone by [TranscriptRepository]; the screen reads them from there. No AI. */
class TranscriptRunner @Inject constructor(
    private val transcripts: TranscriptRepository,
) : TaskRunner {
    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        report(StageUpdate("Fetching the captions", TaskProgress.Indeterminate))
        val link = TaskLink.makeWorkout(input.key)
        return when (val r = transcripts.fetch(input.key)) {
            is TranscriptResult.Found -> TaskOutcome.Done("Captions ready: ${r.transcript.segments.size} lines.", link)
            TranscriptResult.NotEnabled -> TaskOutcome.Failed("Turn on direct playback in Settings to fetch transcripts automatically.", retryable = false, outcome = NOT_ENABLED, link = link)
            TranscriptResult.NoCaptions -> TaskOutcome.Failed("This video has no captions in English or your language. You can paste a transcript below.", retryable = false, outcome = NO_CAPTIONS, link = link)
            is TranscriptResult.Failed -> TaskOutcome.Failed(r.message, link = link)
        }
    }

    companion object {
        const val NOT_ENABLED = "not_enabled"
        const val NO_CAPTIONS = "no_captions"
    }
}

/**
 * "Improve with AI" on a video's workout draft: one request through the AI gateway, started by that tap only (never queued or
 * repeated by itself). The answer is kept as a small result the screen picks up; nothing is saved to a workout until the
 * person saves it.
 */
class VideoWorkoutAiRunner @Inject constructor(
    private val ai: VideoWorkoutAi,
    private val store: TaskInputStore,
) : TaskRunner {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val meta = VideoMeta(
            id = input.key,
            title = input.params["title"].orEmpty(),
            description = input.params["description"].orEmpty(),
            durationSec = input.params["duration"]?.toIntOrNull() ?: 0,
        )
        val transcript = input.params["transcript"]?.let { runCatching { json.decodeFromString(Transcript.serializer(), it) }.getOrNull() }
        val link = TaskLink.makeWorkout(input.key)
        report(StageUpdate("Reading the video's text", TaskProgress.Indeterminate))
        return try {
            val result = ai.improve(meta, ChapterParser.chapters(meta.description), transcript)
            if (result.isEmpty()) {
                TaskOutcome.Failed("AI did not find a workout in this video's title and description.", retryable = false, outcome = EMPTY, link = link)
            } else {
                store.putResult(TaskKind.VIDEO_WORKOUT_AI, input.key, json.encodeToString(ListSerializer(AiWorkoutExercise.serializer()), result))
                TaskOutcome.Done("Workout draft ready: ${result.size} exercises. Open it to review.", link)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiError) {
            TaskOutcome.Failed(e.message ?: "AI could not read the video text. Nothing was changed.", link = link)
        } catch (e: Exception) {
            TaskOutcome.Failed("AI could not read the video text. Nothing was changed.", link = link)
        }
    }

    companion object {
        const val EMPTY = "empty"
    }
}

/** Picks the runner for a kind. */
class TaskRunners @Inject constructor(
    private val menu: MenuImportRunner,
    private val export: BackupExportRunner,
    private val read: BackupReadRunner,
    private val apply: BackupApplyRunner,
    private val download: VideoDownloadRunner,
    private val transcript: TranscriptRunner,
    private val workoutAi: VideoWorkoutAiRunner,
    private val nearby: NearbySearchTaskRunner,
) {
    fun forKind(kind: TaskKind): TaskRunner = when (kind) {
        TaskKind.MENU_IMPORT -> menu
        TaskKind.BACKUP_EXPORT -> export
        TaskKind.BACKUP_READ -> read
        TaskKind.BACKUP_APPLY -> apply
        TaskKind.VIDEO_DOWNLOAD -> download
        TaskKind.TRANSCRIPT -> transcript
        TaskKind.VIDEO_WORKOUT_AI -> workoutAi
        TaskKind.NEARBY_SEARCH -> nearby
    }
}
