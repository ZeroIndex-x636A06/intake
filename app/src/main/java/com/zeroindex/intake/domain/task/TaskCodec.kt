package com.zeroindex.intake.domain.task

/** The platform's work states, without importing the platform: the data layer copies a WorkInfo into a [WorkSnapshot]. */
enum class WorkPhase { ENQUEUED, RUNNING, SUCCEEDED, FAILED, CANCELLED, BLOCKED }

data class WorkSnapshot(
    val id: String,
    val phase: WorkPhase,
    val progress: Map<String, Any?>,
    val output: Map<String, Any?>,
    val tags: Set<String>,
)

/**
 * How a [BackgroundTask] travels through WorkManager: identity in tags, live progress in the progress data, the end result
 * in the output data. Nothing secret is ever put in any of them (a passphrase or an API key stays in memory or in
 * encrypted storage and is read inside the worker).
 */
object TaskCodec {
    const val TAG_ALL = "bgtask"
    private const val TAG_ID = "id:"
    private const val TAG_KIND = "kind:"
    private const val TAG_KEY = "key:"
    private const val TAG_TITLE = "title:"

    const val P_STAGE = "p.stage"
    const val P_DONE = "p.done"
    const val P_TOTAL = "p.total"
    const val P_CHIP = "p.chip"

    const val O_STATE = "o.state"
    const val O_SUMMARY = "o.summary"
    const val O_REASON = "o.reason"
    const val O_LINK = "o.link"
    const val O_OUTCOME = "o.outcome"
    const val O_RETRY = "o.retry"
    private const val STATE_DONE = "done"
    private const val STATE_FAILED = "failed"

    fun tags(id: String, kind: TaskKind, key: String, title: String): Set<String> =
        setOf(TAG_ALL, TAG_ID + id, TAG_KIND + kind.key, TAG_KEY + key, TAG_TITLE + title)

    fun uniqueName(kind: TaskKind, key: String) = "bgtask:${kind.key}:$key"

    fun progressMap(update: StageUpdate): Map<String, Any> {
        val p = update.progress
        return mapOf(
            P_STAGE to update.stage,
            P_DONE to ((p as? TaskProgress.Determinate)?.done ?: 0L),
            P_TOTAL to ((p as? TaskProgress.Determinate)?.total ?: 0L),
            P_CHIP to (update.chip ?: ""),
        )
    }

    fun outputMap(outcome: TaskOutcome): Map<String, Any> = when (outcome) {
        is TaskOutcome.Done -> buildMap {
            put(O_STATE, STATE_DONE)
            put(O_SUMMARY, outcome.summary)
            put(O_OUTCOME, outcome.outcome)
            outcome.link?.let { put(O_LINK, it) }
        }
        is TaskOutcome.Failed -> buildMap {
            put(O_STATE, STATE_FAILED)
            put(O_REASON, outcome.reason)
            put(O_OUTCOME, outcome.outcome)
            put(O_RETRY, outcome.retryable)
            outcome.link?.let { put(O_LINK, it) }
        }
    }

    /** The task a snapshot describes, or null when it is not one of ours. */
    fun toTask(s: WorkSnapshot): BackgroundTask? {
        if (TAG_ALL !in s.tags) return null
        val kind = TaskKind.fromKey(s.tags.valueOf(TAG_KIND)) ?: return null
        val key = s.tags.valueOf(TAG_KEY) ?: return null
        val title = s.tags.valueOf(TAG_TITLE) ?: kind.label
        val id = s.tags.valueOf(TAG_ID) ?: s.id
        val base = BackgroundTask(id = id, kind = kind, key = key, title = title)
        return when (s.phase) {
            WorkPhase.ENQUEUED, WorkPhase.BLOCKED -> base.copy(state = TaskState.QUEUED, stage = "Waiting to start")
            WorkPhase.RUNNING -> base.copy(
                state = TaskState.RUNNING,
                stage = (s.progress[P_STAGE] as? String).orEmpty().ifBlank { "Starting" },
                progress = TaskProgress.of((s.progress[P_DONE] as? Number)?.toLong() ?: 0L, (s.progress[P_TOTAL] as? Number)?.toLong() ?: 0L),
                chip = (s.progress[P_CHIP] as? String)?.takeIf { it.isNotBlank() },
            )
            WorkPhase.SUCCEEDED -> base.copy(
                state = TaskState.DONE,
                summary = s.output[O_SUMMARY] as? String,
                resultLink = s.output[O_LINK] as? String,
                outcome = (s.output[O_OUTCOME] as? String) ?: TaskOutcome.OK,
                progress = TaskProgress.of(TaskProgress.PERMILLE, TaskProgress.PERMILLE),
            )
            WorkPhase.FAILED -> base.copy(
                state = TaskState.FAILED,
                failure = (s.output[O_REASON] as? String) ?: "The task stopped unexpectedly.",
                resultLink = s.output[O_LINK] as? String,
                outcome = (s.output[O_OUTCOME] as? String) ?: "failed",
                retryable = (s.output[O_RETRY] as? Boolean) ?: true,
            )
            WorkPhase.CANCELLED -> base.copy(state = TaskState.CANCELLED)
        }
    }

    /**
     * One task per kind and key: a running one wins over a finished one; among finished ones the later in the list wins
     * (WorkManager lists a replaced run before its replacement).
     */
    fun latestPerKey(tasks: List<BackgroundTask>): List<BackgroundTask> =
        tasks.groupBy { it.kind to it.key }.map { (_, group) -> group.lastOrNull { it.isRunning } ?: group.last() }

    private fun Set<String>.valueOf(prefix: String): String? = firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)
}
