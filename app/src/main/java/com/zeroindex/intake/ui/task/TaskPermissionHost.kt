package com.zeroindex.intake.ui.task

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.zeroindex.intake.data.task.BackgroundTaskManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharedFlow

@HiltViewModel
class TaskPermissionViewModel @Inject constructor(manager: BackgroundTaskManager) : ViewModel() {
    /** Emits once, when a long task first starts and the notification permission has not been asked for. */
    val requests: SharedFlow<Unit> = manager.permissionRequests
}

/**
 * Asks for the notification permission (Android 13 and later) at the moment a long task first starts, with a short reason.
 * The task is already running: if the answer is no, it still finishes and the in-app progress still shows.
 */
@Composable
fun TaskPermissionHost(viewModel: TaskPermissionViewModel = hiltViewModel()) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(viewModel) { viewModel.requests.collect { asking = true } }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Show progress in a notification?") },
            text = {
                Text(
                    "Long actions like a menu import, an export or a download keep running when you leave the app. " +
                        "A notification can show how far they are and tell you when they finish. " +
                        "Without it they still run, and the progress still shows inside the app.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Allow notifications") }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Not now") } },
        )
    }
}
