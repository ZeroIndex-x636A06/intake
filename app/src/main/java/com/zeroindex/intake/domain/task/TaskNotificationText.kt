package com.zeroindex.intake.domain.task

import java.util.Locale

/** What one notification says and shows. */
data class NotificationSpec(
    val title: String,
    val text: String,
    /** True while running: the notification cannot be swiped away and carries the bar. */
    val ongoing: Boolean,
    val progressMax: Int = 0,
    val progressValue: Int = 0,
    val indeterminate: Boolean = false,
    val showCancel: Boolean = false,
    val showRetry: Boolean = false,
    /** Short text for the status-bar chip of a promoted live update ("3/8", "42%"); at most [CHIP_MAX] characters. */
    val chip: String? = null,
)

/** Words for the notification, built from a [BackgroundTask] so the text can be tested without Android. */
object TaskNotificationText {
    fun running(task: BackgroundTask): NotificationSpec {
        val determinate = task.progress as? TaskProgress.Determinate
        return NotificationSpec(
            title = task.title,
            text = task.stage.ifBlank { "Starting" },
            ongoing = true,
            progressMax = if (determinate != null) PERCENT_MAX else 0,
            progressValue = if (determinate != null) (determinate.fraction * PERCENT_MAX).toInt() else 0,
            indeterminate = determinate == null,
            showCancel = true,
            chip = chip(task),
        )
    }

    /** The line under the title, never the title again: a stage that repeats the title reads "Working" (running) or "Done". */
    fun nonRepeating(spec: NotificationSpec, finished: Boolean): String =
        if (spec.text.isBlank() || spec.text.trim().equals(spec.title.trim(), ignoreCase = true)) {
            if (finished) "Done" else "Working"
        } else {
            spec.text
        }

    /** The task's own short text, else a whole percent when the bar is determinate, else nothing. */
    fun chip(task: BackgroundTask): String? {
        task.chip?.takeIf { it.isNotBlank() && it.length <= CHIP_MAX }?.let { return it }
        val f = task.progress.fractionOrNull ?: return null
        return "${(f * PERCENT_MAX).toInt()}%"
    }

    fun done(task: BackgroundTask): NotificationSpec = NotificationSpec(
        // "Searching nearby restaurants…" is the running title; once it has finished it says so.
        title = if (task.kind == TaskKind.NEARBY_SEARCH) "Nearby search finished" else task.title,
        text = task.summary ?: "Done",
        ongoing = false,
    )

    fun failed(task: BackgroundTask): NotificationSpec = NotificationSpec(
        title = "${task.kind.label} failed",
        text = task.failure ?: "The task stopped unexpectedly.",
        ongoing = false,
        showRetry = task.retryable,
    )

    /** The spec for a task in whatever state it is in; null for a cancelled task (nothing is left in the tray). */
    fun forTask(task: BackgroundTask): NotificationSpec? = when (task.state) {
        TaskState.QUEUED, TaskState.RUNNING -> running(task)
        TaskState.DONE -> done(task)
        TaskState.FAILED -> failed(task)
        TaskState.CANCELLED -> null
    }

    /** "12.3 of 80 MB" for a download whose size is known, "12.3 MB" when it is not. */
    fun bytes(done: Long, total: Long?): String {
        fun mb(b: Long) = String.format(Locale.US, "%.1f", b / BYTES_PER_MB)
        return if (total != null && total > 0) "${mb(done)} of ${mb(total)} MB" else "${mb(done)} MB"
    }

    const val PERCENT_MAX = 100
    const val CHIP_MAX = 7
    private const val BYTES_PER_MB = 1_048_576.0
}

/**
 * Limits how often a notification is redrawn: at most once per [minIntervalMs], unless the stage text changed or the bar
 * moved by at least [minStep] (0..1). Android drops notification updates sent too fast, so an unthrottled loop would show
 * stale text. The first update and the last one ([force]) always go through.
 */
class ProgressThrottle(private val minIntervalMs: Long = 500, private val minStep: Float = 0.02f) {
    private var lastAt = Long.MIN_VALUE
    private var lastStage: String? = null
    private var lastFraction: Float? = null

    fun shouldPublish(nowMs: Long, stage: String, progress: TaskProgress, force: Boolean = false): Boolean {
        val fraction = progress.fractionOrNull
        val first = lastStage == null
        val changedStage = stage != lastStage
        val moved = fraction != null && (lastFraction == null || kotlin.math.abs(fraction - lastFraction!!) >= minStep)
        val due = lastAt == Long.MIN_VALUE || nowMs - lastAt >= minIntervalMs
        val publish = force || first || (due && (changedStage || moved)) || (changedStage && nowMs - lastAt >= MIN_STAGE_GAP_MS)
        if (publish) {
            lastAt = nowMs
            lastStage = stage
            lastFraction = fraction
        }
        return publish
    }

    private companion object {
        const val MIN_STAGE_GAP_MS = 250L
    }
}
