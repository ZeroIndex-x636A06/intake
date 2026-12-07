package com.zeroindex.intake.domain.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * What one chat completion said, read leniently out of the response body. Pure and Android-free.
 *
 * @property text the answer text; empty when the model returned none.
 * @property finishReason the provider's reason for stopping ("stop", "length", "error", ...), when given.
 * @property fromReasoning true when [text] was taken from the model's reasoning fields because `content` was empty.
 * @property refusal the model's own refusal text, when it gave one instead of an answer.
 * @property error an error object the provider put inside a 200 response (on the choice), when there was one.
 */
data class ChatReply(
    val text: String,
    val finishReason: String?,
    val fromReasoning: Boolean = false,
    val refusal: String? = null,
    val error: JsonElement? = null,
) {
    /** The reply was cut off by the token limit. */
    val truncated: Boolean get() = finishReason.equals("length", ignoreCase = true)

    companion object {
        /**
         * Reads `choices[0]` of [root]. `content` may be a string, null, or an array of parts (reasoning parts are
         * skipped). When it is empty, the model's `reasoning` / `reasoning_details` text is used if it holds JSON,
         * because some reasoning models put the whole answer there. Returns null when there is no choice at all.
         */
        fun parse(root: JsonObject): ChatReply? {
            val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
            val finish = choice.str("finish_reason") ?: choice.str("native_finish_reason")
            val error = choice["error"]?.takeIf { it !is JsonNull }
            val message = choice["message"] as? JsonObject
                ?: return ChatReply("", finish, error = error)

            val content = contentText(message["content"])
            if (content.isNotBlank()) return ChatReply(content, finish, error = error)

            val reasoning = reasoningText(message)
            if (reasoning.isNotBlank() && ('{' in reasoning || '[' in reasoning)) {
                return ChatReply(reasoning, finish, fromReasoning = true, error = error)
            }
            val refusal = message.str("refusal")?.takeIf { it.isNotBlank() }
            return ChatReply("", finish, refusal = refusal, error = error)
        }

        private fun contentText(content: JsonElement?): String = when (content) {
            null, is JsonNull -> ""
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonArray -> content.joinToString("") { part ->
                when (part) {
                    is JsonPrimitive -> part.contentOrNull.orEmpty()
                    is JsonObject -> {
                        val type = part.str("type")
                        if (type != null && type != "text" && type != "output_text") "" else part.str("text").orEmpty()
                    }
                    else -> ""
                }
            }
            is JsonObject -> content.str("text").orEmpty()
        }

        private fun reasoningText(message: JsonObject): String {
            val plain = message.str("reasoning") ?: message.str("reasoning_content")
            if (!plain.isNullOrBlank()) return plain
            val details = message["reasoning_details"] as? JsonArray ?: return ""
            return details.joinToString("\n") { d ->
                (d as? JsonObject)?.let { it.str("text") ?: it.str("summary") }.orEmpty()
            }
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    }
}
