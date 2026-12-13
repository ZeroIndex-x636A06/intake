package com.zeroindex.intake.domain.report

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What to do with a queued report after the report service answered (or did not). */
enum class SendOutcome { SENT, KEEP, DROP }

/** The pure rules for the offline queue of problem reports. The file and network work is in `data/report/`. */
object ReportQueue {
    /** 2xx: sent. 5xx, 429, 408 or no answer at all (null): keep and retry. Any other status: the service refused it, drop it. */
    fun outcome(httpStatus: Int?): SendOutcome = when {
        httpStatus == null -> SendOutcome.KEEP
        httpStatus in 200..299 -> SendOutcome.SENT
        httpStatus >= 500 || httpStatus == 429 || httpStatus == 408 -> SendOutcome.KEEP
        else -> SendOutcome.DROP
    }

    /** Reads the queue file; anything unreadable is an empty queue, never a crash. */
    fun parse(text: String?): List<JsonObject> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            Json.parseToJsonElement(text).jsonArray.map { it.jsonObject }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun render(reports: List<JsonObject>): String = JsonArray(reports).toString()

    fun id(report: JsonObject): String? = (report["reportId"] as? JsonPrimitive)?.contentOrNull

    /** Adds [report] unless one with the same reportId is already queued. */
    fun add(queue: List<JsonObject>, report: JsonObject): List<JsonObject> {
        val id = id(report)
        return if (id != null && queue.any { id(it) == id }) queue else queue + report
    }

    fun remove(queue: List<JsonObject>, reportId: String): List<JsonObject> = queue.filter { id(it) != reportId }
}
