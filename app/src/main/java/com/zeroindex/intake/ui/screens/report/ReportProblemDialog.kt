package com.zeroindex.intake.ui.screens.report

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zeroindex.intake.BuildConfig
import androidx.compose.runtime.collectAsState
import androidx.hilt.navigation.compose.hiltViewModel
import com.zeroindex.intake.domain.report.IssueReport
import com.zeroindex.intake.domain.report.IssueReportBuilder
import com.zeroindex.intake.domain.report.IssueReportInput

/**
 * "Report a problem": the user types what went wrong and taps Send. The report is queued on the phone and posted to the
 * developer's report service when there is a network. [screen] names where the dialog was opened ("You", "Settings").
 */
@Composable
fun ReportProblemDialog(screen: String, onDismiss: () -> Unit, viewModel: ReportProblemViewModel = hiltViewModel()) {
    val context = LocalContext.current
    var what by rememberSaveable { mutableStateOf("") }
    var expected by rememberSaveable { mutableStateOf("") }
    var savedId by rememberSaveable { mutableStateOf<String?>(null) }
    var copied by rememberSaveable { mutableStateOf(false) }
    val sent by viewModel.sent.collectAsState()
    val configured = viewModel.configured
    val base = remember(screen) {
        IssueReportInput(
            description = "", screen = screen,
            versionName = BuildConfig.VERSION_NAME, versionCode = BuildConfig.VERSION_CODE.toLong(), buildType = BuildConfig.BUILD_TYPE,
            androidRelease = Build.VERSION.RELEASE.orEmpty(), sdkInt = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER.orEmpty(), model = Build.MODEL.orEmpty(),
            dateUtc = IssueReportBuilder.dateUtc(System.currentTimeMillis()),
        )
    }
    val report = IssueReportBuilder.build(base.copy(description = what, expected = expected))
    val submitted = savedId != null
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report a problem") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!configured) Text("Reporting isn't set up in this build.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(
                    value = what, onValueChange = { what = it }, enabled = !submitted,
                    label = { Text("What went wrong?") },
                    minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = expected, onValueChange = { expected = it }, enabled = !submitted,
                    label = { Text("What did you expect? (optional)") },
                    minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Details added: " + IssueReportBuilder.detailsSummary(base) + ", the screen name and today's date.",
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
                Text(
                    "Sent to the Intake developer so they can fix it. Nothing about your food, body or health is included.",
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
                val status = when {
                    savedId != null && savedId in sent -> "Sent. Thank you."
                    submitted -> "Report saved. It will be sent when you're online."
                    copied -> "Report copied."
                    else -> null
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            when {
                submitted -> TextButton(onClick = onDismiss) { Text("Done") }
                configured -> TextButton(enabled = report != null, onClick = {
                    report?.let { viewModel.submit(it); savedId = it.reportId }
                }) { Text("Send") }
                else -> TextButton(enabled = report != null, onClick = {
                    report?.let { copy(context, it.clipboardText()); copied = true }
                }) { Text("Copy report") }
            }
        },
        dismissButton = { if (!submitted) TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Intake report", text))
}
