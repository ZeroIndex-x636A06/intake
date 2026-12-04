package com.zeroindex.intake.domain.task

/**
 * One shared model for every long action that runs in the background (menu import, backup export and import, video
 * downloads, captions, the AI workout draft). Pure Kotlin: the notification, the in-app progress card and the tests all
 * read the same values.
 */
enum class TaskKind(
    val key: String,
    /** Short noun phrase for titles and failure lines ("Menu import"). */
    val label: String,
    /**
     * True when the work can safely start again by itself if Android ends the process mid-task. False for anything that
     * calls an AI model (never repeated without a tap), or needs something held only in memory (a passphrase).
     */
    val resumable: Boolean,
) {
    MENU_IMPORT("menu_import", "Menu import", resumable = false),
    BACKUP_EXPORT("backup_export", "Export", resumable = false),
    BACKUP_READ("backup_read", "Reading backup", resumable = false),
    BACKUP_APPLY("backup_apply", "Importing backup", resumable = false),
    VIDEO_DOWNLOAD("video_download", "Video download", resumable = true),
    TRANSCRIPT("transcript", "Video captions", resumable = true),
    VIDEO_WORKOUT_AI("video_workout_ai", "Workout draft", resumable = false),

    /** "Find healthier options nearby": the map search and every restaurant's menu. May call AI only when the person turned it on, so never repeated by itself. */
    NEARBY_SEARCH("nearby_search", "Nearby search", resumable = false);

    companion object {
        fun fromKey(key: String?): TaskKind? = entries.firstOrNull { it.key == key }
    }
}

enum class TaskState {
    QUEUED, RUNNING, DONE, FAILED, CANCELLED;

    val isFinished: Boolean get() = this == DONE || this == FAILED || this == CANCELLED
}

/** How far a task is. Never invented: when the true fraction is unknown the progress is [Indeterminate]. */
sealed interface TaskProgress {
    data object Indeterminate : TaskProgress

    data class Determinate(val done: Long, val total: Long) : TaskProgress {
        init {
            require(total > 0) { "total must be positive" }
        }

        /** 0 to 1. */
        val fraction: Float get() = (done.toFloat() / total).coerceIn(0f, 1f)
    }

    val fractionOrNull: Float? get() = (this as? Determinate)?.fraction

    companion object {
        /** [Determinate] when [total] is known and positive, otherwise [Indeterminate]. */
        fun of(done: Long, total: Long): TaskProgress =
            if (total > 0) Determinate(done.coerceIn(0, total), total) else Indeterminate

        fun ofFraction(fraction: Float?): TaskProgress =
            if (fraction == null || fraction.isNaN()) Indeterminate else Determinate((fraction.coerceIn(0f, 1f) * PERMILLE).toLong(), PERMILLE)

        const val PERMILLE = 1000L
    }
}

/** What a task is, as the notification and the screens show it. */
data class BackgroundTask(
    val id: String,
    val kind: TaskKind,
    /** What the task is about (a source id, a video id): one running task per kind and key. */
    val key: String,
    val title: String,
    val stage: String = "",
    val progress: TaskProgress = TaskProgress.Indeterminate,
    val state: TaskState = TaskState.QUEUED,
    /** A [TaskLink] for the screen that shows the result; set when the task is done. */
    val resultLink: String? = null,
    /** "42 dishes read from Joe's Diner": set when done. */
    val summary: String? = null,
    /** Plain-language reason: set when failed. */
    val failure: String? = null,
    /** A short code the screen reads ("no_table", "wrong_passphrase"); "ok" when done. */
    val outcome: String? = null,
    val retryable: Boolean = false,
    /** A few characters for the status-bar chip ("3/8", "42%"); null when there is nothing short to say. */
    val chip: String? = null,
) {
    val isRunning: Boolean get() = state == TaskState.RUNNING || state == TaskState.QUEUED
}

/** What a runner reports when it ends. A runner never throws for an expected failure; it returns [Failed]. */
sealed interface TaskOutcome {
    data class Done(val summary: String, val link: String? = null, val outcome: String = OK) : TaskOutcome

    /** [retryable] is false when starting it again would give the same answer (the notification then has no Retry). */
    data class Failed(
        val reason: String,
        val retryable: Boolean = true,
        val outcome: String = "failed",
        val link: String? = null,
    ) : TaskOutcome

    companion object {
        const val OK = "ok"
    }
}

/** Where a notification tap or a finished task sends the person. */
object TaskLink {
    const val MENU_SOURCES = "menu"
    const val BACKUP = "backup"
    const val NEARBY = "nearby"
    private const val MENU_REVIEW = "menu-review:"
    private const val MAKE_WORKOUT = "make-workout:"
    private const val VIDEO = "video:"
    private const val WORKOUT = "workout:"

    sealed interface Destination {
        data object MenuSources : Destination
        data class MenuReview(val sourceId: String) : Destination
        data object Backup : Destination
        data object Nearby : Destination
        data class Video(val videoId: String) : Destination
        data class Workout(val sessionId: String) : Destination
        data class MakeWorkout(val videoId: String) : Destination
    }

    fun menuReview(sourceId: String) = MENU_REVIEW + sourceId
    fun makeWorkout(videoId: String) = MAKE_WORKOUT + videoId
    fun video(videoId: String) = VIDEO + videoId
    fun workout(sessionId: String) = WORKOUT + sessionId

    fun parse(link: String?): Destination? = when {
        link == null -> null
        link == MENU_SOURCES -> Destination.MenuSources
        link.startsWith(MENU_REVIEW) -> link.removePrefix(MENU_REVIEW).takeIf { it.isNotBlank() }?.let(Destination::MenuReview)
        link == BACKUP -> Destination.Backup
        link == NEARBY -> Destination.Nearby
        link.startsWith(WORKOUT) -> link.removePrefix(WORKOUT).takeIf { it.isNotBlank() }?.let(Destination::Workout)
        link.startsWith(VIDEO) -> link.removePrefix(VIDEO).takeIf { it.isNotBlank() }?.let(Destination::Video)
        link.startsWith(MAKE_WORKOUT) -> link.removePrefix(MAKE_WORKOUT).takeIf { it.isNotBlank() }?.let(Destination::MakeWorkout)
        else -> null
    }

    /** The link a running task's notification opens: the screen that shows its progress. */
    fun forRunning(kind: TaskKind, key: String): String = when (kind) {
        TaskKind.MENU_IMPORT -> MENU_SOURCES
        TaskKind.BACKUP_EXPORT, TaskKind.BACKUP_READ, TaskKind.BACKUP_APPLY -> BACKUP
        TaskKind.VIDEO_DOWNLOAD -> video(key)
        TaskKind.TRANSCRIPT, TaskKind.VIDEO_WORKOUT_AI -> makeWorkout(key)
        TaskKind.NEARBY_SEARCH -> NEARBY
    }
}
