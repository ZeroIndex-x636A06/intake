package com.zeroindex.intake.domain.report

import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The only things a problem report may contain. Nothing is read from the database, settings or the environment here:
 * the builder uses these fields and nothing else, so a food log, weight, allergy or key cannot end up in a report.
 */
data class IssueReportInput(
    val description: String,
    val expected: String? = null,
    val screen: String? = null,
    val versionName: String,
    val versionCode: Long,
    val buildType: String,
    val androidRelease: String,
    val sdkInt: Int,
    val manufacturer: String,
    val model: String,
    /** UTC date, yyyy-MM-dd. */
    val dateUtc: String,
)

/**
 * A finished report, ready to queue and send. [reportId] is random, so a resend never makes a second issue.
 * Every field is one of the explicit inputs; see [IssueReportInput].
 */
data class IssueReport(
    val reportId: String,
    val title: String,
    val body: String,
    val appVersion: String,
    val versionCode: Long,
    val variant: String,
    val android: String,
    val sdk: Int,
    val device: String,
    val screen: String,
    val date: String,
) {
    /** The JSON payload the report service receives. */
    fun toJson(): JsonObject = JsonObject(
        linkedMapOf(
            "reportId" to JsonPrimitive(reportId),
            "title" to JsonPrimitive(title),
            "body" to JsonPrimitive(body),
            "appVersion" to JsonPrimitive(appVersion),
            "versionCode" to JsonPrimitive(versionCode),
            "variant" to JsonPrimitive(variant),
            "android" to JsonPrimitive(android),
            "sdk" to JsonPrimitive(sdk),
            "device" to JsonPrimitive(device),
            "screen" to JsonPrimitive(screen),
            "date" to JsonPrimitive(date),
        ),
    )

    /** The text to copy when reporting is not set up in this build. */
    fun clipboardText(): String = "$title\n\n$body"
}

object IssueReportBuilder {
    const val MAX_TITLE_LENGTH = 80
    const val MAX_DESCRIPTION = 4_000
    const val CUT_NOTE = "(cut to fit)"
    private const val ELLIPSIS = "\u2026"
    private const val MAX_FIELD = 100
    private const val MAX_EXPECTED = 1_000

    /** UTC date text for [epochMillis]. */
    fun dateUtc(epochMillis: Long): String =
        DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(epochMillis).atZone(ZoneOffset.UTC))

    /** The one-line list of technical details shown to the user before they send. */
    fun detailsSummary(input: IssueReportInput): String =
        "Intake ${clean(input.versionName)} (${input.versionCode}, ${clean(input.buildType)}) · " +
            "${clean(input.manufacturer)} ${clean(input.model)} · Android ${clean(input.androidRelease)} (API ${input.sdkInt})"

    /** Null when the description is blank. */
    fun build(input: IssueReportInput, reportId: String = UUID.randomUUID().toString()): IssueReport? {
        val description = input.description.trim()
        if (description.isEmpty()) return null
        val expected = input.expected?.trim()?.takeIf { it.isNotEmpty() }?.let { truncate(it, MAX_EXPECTED, withNote = false) }
        val shown = if (description.codePointCount(0, description.length) > MAX_DESCRIPTION) cut(description, MAX_DESCRIPTION) else description
        return IssueReport(
            reportId = reportId, title = title(description), body = body(shown, expected, input),
            appVersion = clean(input.versionName), versionCode = input.versionCode, variant = clean(input.buildType),
            android = clean(input.androidRelease), sdk = input.sdkInt,
            device = clean(input.manufacturer) + " " + clean(input.model),
            screen = clean(input.screen?.takeIf { it.isNotBlank() } ?: "not given"), date = clean(input.dateUtc),
        )
    }

    private fun cut(text: String, codePoints: Int): String {
        val end = text.offsetByCodePoints(0, codePoints)
        return text.substring(0, end).trimEnd() + " " + CUT_NOTE
    }

    private fun truncate(text: String, maxCodePoints: Int, withNote: Boolean): String {
        if (text.codePointCount(0, text.length) <= maxCodePoints) return text
        return if (withNote) cut(text, maxCodePoints) else text.substring(0, text.offsetByCodePoints(0, maxCodePoints)).trimEnd() + ELLIPSIS
    }

    /**  the first line of [description], at most [MAX_TITLE_LENGTH] characters with an ellipsis. */
    fun title(description: String): String {
        val first = description.trim().lineSequence().first().trim()
        val prefix = ""
        val room = MAX_TITLE_LENGTH - prefix.length
        val count = first.codePointCount(0, first.length)
        if (count <= room) return prefix + first
        val end = first.offsetByCodePoints(0, room - 1)
        return prefix + first.substring(0, end).trimEnd() + ELLIPSIS
    }

    private fun body(description: String, expected: String?, i: IssueReportInput): String = buildString {
        append("### What happened\n\n").append(description).append("\n\n")
        if (expected != null) append("### What I expected\n\n").append(expected).append("\n\n")
        append("### Details\n\n")
        append("| Field | Value |\n| --- | --- |\n")
        append("| Screen | ").append(clean(i.screen?.takeIf { it.isNotBlank() } ?: "not given")).append(" |\n")
        append("| App version | ").append(clean(i.versionName)).append(" (").append(i.versionCode).append(") |\n")
        append("| Build | ").append(clean(i.buildType)).append(" |\n")
        append("| Android | ").append(clean(i.androidRelease)).append(" (API ").append(i.sdkInt).append(") |\n")
        append("| Device | ").append(clean(i.manufacturer)).append(' ').append(clean(i.model)).append(" |\n")
        append("| Date (UTC) | ").append(clean(i.dateUtc)).append(" |\n")
        append("\n_Written in the Intake app and sent by the user from the app._\n")
    }

    /** One line, no table-breaking pipes, bounded. */
    private fun clean(value: String): String {
        val one = value.replace(Regex("\\s+"), " ").replace("|", "/").trim()
        return truncate(one, MAX_FIELD, withNote = false)
    }
}
