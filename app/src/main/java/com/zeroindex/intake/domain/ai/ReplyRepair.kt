package com.zeroindex.intake.domain.ai

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** The result of reading a model's reply against a schema. */
sealed interface ReplyDecode<out T> {
    data class Ok<T>(val value: T) : ReplyDecode<T>

    /** [error] is short and safe to hand back to a model in a repair prompt; it is never shown to the user. */
    data class Invalid(val error: String) : ReplyDecode<Nothing>
}

/**
 * Reads what a model says into a typed value, forgiving the harmless ways models stray from "JSON only":
 * a markdown fence around the object, a sentence before or after it, comments, a trailing comma, and a bare
 * array where the schema wants an object holding one list. Anything that is still not valid after that is
 * reported as [ReplyDecode.Invalid], never guessed at.
 *
 * Pure and Android-free, shared by the gateway and the benchmark so "parsed" means the same in both.
 */
object ReplyRepair {

    private const val MAX_ERROR = 300

    /** A byte order mark some models put first; built from its code so no literal U+FEFF is in the source. */
    private val BOM: String = 0xFEFF.toChar().toString()

    private val probe = Json { isLenient = true }

    /**
     * The JSON value in [content] (an object or an array) with fences, surrounding prose, comments and trailing
     * commas removed, or null when there is no complete one (for example a reply cut off by the token limit).
     * When the text holds several balanced candidates (a model thinking aloud with a small `{...}` before its
     * answer), the largest one that parses wins.
     */
    fun extractJson(content: String): String? {
        val text = stripFence(content.replace(BOM, "")).trim()
        val candidates = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '{' || c == '[') {
                val end = matchingClose(text, i)
                // An opener that never closes means the reply was cut off: what follows is part of it, not a candidate.
                if (end == null) break
                candidates += removeTrailingCommas(stripComments(text.substring(i, end + 1)))
                i = end + 1
                continue
            }
            i++
        }
        if (candidates.isEmpty()) return null
        val valid = candidates.filter { runCatching { probe.parseToJsonElement(it) }.isSuccess }
        // Longest wins; on a tie an object beats an array.
        return valid.ifEmpty { candidates }.maxWithOrNull(compareBy<String>({ it.length }, { it.startsWith("{") }))
    }

    fun <T> decode(json: Json, serializer: KSerializer<T>, content: String): ReplyDecode<T> {
        val text = extractJson(content)
            ?: return ReplyDecode.Invalid(
                if ('{' in content || '[' in content) "the JSON was cut off or unbalanced" else "there was no JSON object in the reply",
            )
        val lenient = Json(from = json) {
            isLenient = true
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
        return try {
            var element = lenient.parseToJsonElement(text)
            // A bare array where the schema wants an object holding one list: wrap it.
            val d = serializer.descriptor
            if (element is JsonArray && d.kind == StructureKind.CLASS && d.elementsCount == 1 &&
                d.getElementDescriptor(0).kind == StructureKind.LIST
            ) {
                element = JsonObject(mapOf(d.getElementName(0) to element))
            }
            ReplyDecode.Ok(lenient.decodeFromJsonElement(serializer, element))
        } catch (e: SerializationException) {
            ReplyDecode.Invalid(clean(e.message))
        } catch (e: IllegalArgumentException) {
            ReplyDecode.Invalid(clean(e.message))
        }
    }

    /** The text inside the first ``` fence when there is one (and a brace inside it), otherwise the input. */
    private fun stripFence(s: String): String {
        val open = s.indexOf("```")
        if (open < 0) return s
        val bodyStart = s.indexOf('\n', open).let { if (it < 0) open + 3 else it + 1 }
        val close = s.indexOf("```", bodyStart)
        val inside = if (close < 0) s.substring(bodyStart) else s.substring(bodyStart, close)
        return if ('{' in inside || '[' in inside) inside else s
    }

    /** Index of the bracket closing the one at [start] (`{` or `[`), skipping strings and escapes; null if never closed. */
    private fun matchingClose(s: String, start: Int): Int? {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until s.length) {
            val c = s[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '{', '[' -> depth++
                '}', ']' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return null
    }

    /** Removes `// line` and `/* block */` comments outside strings. */
    private fun stripComments(s: String): String {
        if ('/' !in s) return s
        val out = StringBuilder(s.length)
        var inString = false
        var escaped = false
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (inString) {
                out.append(c)
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                i++
            } else if (c == '"') {
                inString = true
                out.append(c)
                i++
            } else if (c == '/' && i + 1 < s.length && s[i + 1] == '/') {
                while (i < s.length && s[i] != '\n') i++
            } else if (c == '/' && i + 1 < s.length && s[i + 1] == '*') {
                val close = s.indexOf("*/", i + 2)
                i = if (close < 0) s.length else close + 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    /** Drops a comma that is followed only by whitespace and a closing brace or bracket, outside strings. */
    private fun removeTrailingCommas(s: String): String {
        val out = StringBuilder(s.length)
        var inString = false
        var escaped = false
        for (i in s.indices) {
            val c = s[i]
            if (inString) {
                out.append(c)
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            if (c == '"') {
                inString = true
                out.append(c)
            } else if (c == ',') {
                var j = i + 1
                while (j < s.length && s[j].isWhitespace()) j++
                val trailing = j < s.length && (s[j] == '}' || s[j] == ']')
                if (!trailing) out.append(c)
            } else {
                out.append(c)
            }
        }
        return out.toString()
    }

    private fun clean(message: String?): String =
        (message ?: "the reply did not match the schema").lineSequence().first().take(MAX_ERROR)
}
