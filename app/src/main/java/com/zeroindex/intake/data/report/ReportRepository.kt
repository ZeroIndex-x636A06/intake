package com.zeroindex.intake.data.report

import android.content.Context
import androidx.work.WorkManager
import com.zeroindex.intake.BuildConfig
import com.zeroindex.intake.domain.report.IssueReport
import com.zeroindex.intake.domain.report.ReportQueue
import com.zeroindex.intake.domain.report.SendOutcome
import com.zeroindex.intake.work.ReportWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The offline queue of problem reports (a small JSON file in filesDir; no database) and the one place that posts them.
 * A report is sent only after the user taps Send; the app never builds one on its own.
 */
@Singleton
class ReportRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
) {
    private val file get() = File(context.filesDir, "report-queue.json")
    private val lock = Any()
    private val _sent = MutableStateFlow<Set<String>>(emptySet())

    /** Ids sent successfully since the app started, so the sheet can say "Sent". */
    val sent: StateFlow<Set<String>> = _sent.asStateFlow()

    val configured: Boolean get() = BuildConfig.REPORT_URL.isNotBlank()

    /** Saves [report] to the queue and asks WorkManager to send it once there is a network. */
    suspend fun submit(report: IssueReport) {
        withContext(Dispatchers.IO) { synchronized(lock) { write(ReportQueue.add(read(), report.toJson())) } }
        ReportWorker.enqueue(WorkManager.getInstance(context))
    }

    /** Posts every queued report. True when the queue is empty afterwards; false when a retry is needed. */
    suspend fun flush(): Boolean = withContext(Dispatchers.IO) {
        if (!configured) return@withContext true
        var retry = false
        for (report in synchronized(lock) { read() }) {
            val id = ReportQueue.id(report) ?: continue
            val outcome = ReportQueue.outcome(post(report))
            if (outcome == SendOutcome.KEEP) { retry = true; continue }
            synchronized(lock) { write(ReportQueue.remove(read(), id)) }
            if (outcome == SendOutcome.SENT) _sent.value = _sent.value + id
        }
        !retry
    }

    /** The HTTP status, or null when there was no answer. The key goes only in the header. */
    private fun post(report: JsonObject): Int? = try {
        val request = Request.Builder()
            .url(BuildConfig.REPORT_URL)
            .header("X-Intake-Key", BuildConfig.REPORT_KEY)
            .post(report.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(request).execute().use { it.code }
    } catch (_: Exception) {
        null
    }

    private fun read(): List<JsonObject> = ReportQueue.parse(runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull())

    private fun write(queue: List<JsonObject>) {
        runCatching { if (queue.isEmpty()) file.delete() else file.writeText(ReportQueue.render(queue)) }
    }
}
