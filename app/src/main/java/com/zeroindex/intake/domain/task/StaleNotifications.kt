package com.zeroindex.intake.domain.task

/**
 * Which finished-task notifications a new or finished task makes out of date. A finished notification carries a tag
 * "kind|key", so the tray can be searched for the ones to cancel.
 *
 * A backup export, read and import are one-at-a-time actions, so any older finished notification of the kind goes (an
 * old "Export failed, Retry" must not outlive a later good export). Starting or finishing an import also settles the
 * review that the read left in the tray ("Backup read: ... to review"). Other kinds (one per video, per source) only
 * replace their own key.
 */
object StaleNotifications {
    private val KIND_WIDE = setOf(TaskKind.BACKUP_EXPORT, TaskKind.BACKUP_READ, TaskKind.BACKUP_APPLY)

    fun tag(kind: TaskKind, key: String) = "${kind.key}|$key"

    /** The kinds whose finished notifications this kind's start or finish replaces. */
    fun supersededBy(kind: TaskKind): List<TaskKind> =
        if (kind == TaskKind.BACKUP_APPLY) listOf(TaskKind.BACKUP_APPLY, TaskKind.BACKUP_READ) else listOf(kind)

    /** True when a finished notification with [tag] is out of date once a task of [kind] and [key] starts or finishes. */
    fun isStale(tag: String?, kind: TaskKind, key: String): Boolean {
        if (tag == null) return false
        return supersededBy(kind).any { k ->
            if (k in KIND_WIDE) tag.startsWith(k.key + "|") else tag == tag(k, key)
        }
    }
}
