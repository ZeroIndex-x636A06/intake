package com.zeroindex.intake.domain.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Makes a model's workout answer fit the strict shape the app reads, without guessing at anything that is not
 * there: a bare array becomes `{"exercises": [...]}`, a count or time written as text ("3x10", "8-12", "30 sec",
 * "AMRAP") becomes a number or is dropped, alternate field names are accepted, and nulls become the defaults.
 * Pure and Android-free.
 */
object WorkoutReplyNormalizer {

    private val NxM = Regex("""(\d+)\s*[x×*]\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val FIRST_NUMBER = Regex("""\d+(?:\.\d+)?""")
    private val MIN_SEC = Regex("""^\s*(\d+):(\d{2})\s*$""")
    private val MINUTES = Regex("""min""", RegexOption.IGNORE_CASE)

    fun normalize(element: JsonElement): JsonElement {
        val list: JsonArray = when (element) {
            is JsonArray -> element
            is JsonObject -> listOf("exercises", "workout", "items", "plan").firstNotNullOfOrNull { key ->
                when (val v = element[key]) {
                    is JsonArray -> v
                    is JsonObject -> v["exercises"] as? JsonArray
                    else -> null
                }
            } ?: return element
            else -> return element
        }
        return JsonObject(mapOf("exercises" to JsonArray(list.mapNotNull(::exercise))))
    }

    private fun exercise(e: JsonElement): JsonObject? {
        if (e is JsonPrimitive) {
            return e.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }?.let { JsonObject(mapOf("name" to JsonPrimitive(it))) }
        }
        val o = e as? JsonObject ?: return null
        val name = (o["name"] ?: o["exercise"] ?: o["title"]).text()?.trim().orEmpty()
        if (name.isBlank()) return null

        var sets = count(o["sets"])
        var reps = count(o["reps"])
        // "3x10" in the reps (or sets) field carries both numbers.
        val combined = listOf(o["reps"], o["sets"]).firstNotNullOfOrNull { f -> f.text()?.let { NxM.find(it) } }
        if (combined != null) {
            sets = combined.groupValues[1].toIntOrNull()
            reps = combined.groupValues[2].toIntOrNull()
        }
        val seconds = seconds(o["seconds"] ?: o["duration"] ?: o["durationSec"] ?: o["work"])
        val rest = seconds(o["restSec"] ?: o["rest"] ?: o["rest_sec"] ?: o["restSeconds"])
        val start = seconds(o["startSec"] ?: o["start"] ?: o["start_sec"] ?: o["startSeconds"])

        return JsonObject(
            mapOf(
                "name" to JsonPrimitive(name),
                "sets" to JsonPrimitive((sets ?: 1).coerceAtLeast(1)),
                "reps" to JsonPrimitive((reps ?: 0).coerceAtLeast(0)),
                "seconds" to (seconds?.let { JsonPrimitive(it.toInt()) } ?: JsonNull),
                "restSec" to (rest?.let { JsonPrimitive(it.toInt()) } ?: JsonNull),
                "startSec" to (start?.let { JsonPrimitive(it) } ?: JsonNull),
            ),
        )
    }

    /** A whole count from a number or text; a range takes its lower end; "AMRAP" and the like give null. */
    internal fun count(e: JsonElement?): Int? = e.text()?.let { FIRST_NUMBER.find(it)?.value?.toDoubleOrNull()?.toInt() }

    /** Seconds from a number or text such as "45", "45 sec" or "1:30"; null when there is no number. */
    internal fun seconds(e: JsonElement?): Double? {
        val t = e.text() ?: return null
        MIN_SEC.find(t)?.let { return it.groupValues[1].toDouble() * 60 + it.groupValues[2].toDouble() }
        val n = FIRST_NUMBER.find(t)?.value?.toDoubleOrNull() ?: return null
        return if (MINUTES.containsMatchIn(t)) n * 60 else n
    }

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
}
