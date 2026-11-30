package com.zeroindex.intake.data.task

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** The "Retry" button of a failed-task notification. It is a tap, so it is an explicit start; nothing retries by itself. */
@AndroidEntryPoint
class TaskActionReceiver : BroadcastReceiver() {
    @Inject lateinit var manager: BackgroundTaskManager
    @Inject lateinit var notifier: TaskNotifier

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RETRY) return
        val id = intent.getStringExtra(EXTRA_TASK_ID) ?: return
        notifier.clear(id)
        manager.retry(id)
    }

    companion object {
        const val ACTION_RETRY = "com.zeroindex.intake.task.RETRY"
        const val EXTRA_TASK_ID = "task_id"
    }
}
