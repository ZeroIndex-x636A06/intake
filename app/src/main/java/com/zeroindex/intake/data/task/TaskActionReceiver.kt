package com.zeroindex.intake.data.task

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zeroindex.intake.domain.task.ExportPartialFile
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskLink
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The buttons of a failed-task notification. Retry is a tap, so it is an explicit start; nothing retries by itself. Dismiss is
 * the notification being swiped away: it counts as the person's Dismiss (the kept input goes and an export's empty partial
 * file is deleted).
 */
@AndroidEntryPoint
class TaskActionReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: BackgroundTaskManager
    @Inject lateinit var notifier: TaskNotifier

    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_TASK_ID) ?: return
        when (intent.action) {
            ACTION_RETRY -> {
                notifier.clear(id)
                // The task may already have been dismissed or dealt with in the app: say so instead of doing nothing.
                if (!manager.retry(id)) notifier.showRetryUnavailable(id, intent.getStringExtra(EXTRA_LINK) ?: TaskLink.BACKUP)
            }
            ACTION_DISMISS -> {
                val pending = goAsync()
                Thread({
                    try {
                        val input = manager.discard(id)
                        if (input != null && TaskKind.fromKey(input.kind) == TaskKind.BACKUP_EXPORT) {
                            input.params[BackupExportRunner.P_URI]?.let { uri ->
                                BackupExportRunner.applyPartial(context, android.net.Uri.parse(uri), ExportPartialFile.onDismiss())
                            }
                        }
                    } finally {
                        pending.finish()
                    }
                }, "task-dismiss").start()
            }
        }
    }

    companion object {
        const val ACTION_RETRY = "com.zeroindex.intake.task.RETRY"
        const val ACTION_DISMISS = "com.zeroindex.intake.task.DISMISS"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_LINK = "link"
    }
}
