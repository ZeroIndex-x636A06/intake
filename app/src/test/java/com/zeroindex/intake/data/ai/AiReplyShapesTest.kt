package com.zeroindex.intake.data.ai

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.data.ai.video.AiVideoWorkout
import com.zeroindex.intake.data.ai.video.LenientVideoWorkoutSerializer
import com.zeroindex.intake.domain.ai.AiFeature
import com.zeroindex.intake.domain.ai.AiTrigger
import com.zeroindex.intake.domain.time.Clock
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Realistic OpenRouter responses for the "Make this a workout" call, end to end through the gateway: a reasoning
 * model that ran out of tokens, an answer in the reasoning field, content as parts, a provider error inside a 200,
 * a bare array, and counts written as text. No network: an interceptor plays OpenRouter.
 */
class AiReplyShapesTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val clock = object : Clock {
        override fun nowMillis() = 1_760_000_000_000L
        override fun zone(): ZoneId = ZoneOffset.UTC
    }
    private val sentBodies = mutableListOf<JsonObject>()
    private val schema = buildJsonObject { put("type", "object") }

    private fun gateway(env: FakeAiEnvironment, vararg bodies: String): AiGateway {
        var i = 0
        val http = OkHttpClient.Builder().addInterceptor(
            Interceptor { chain ->
                val buffer = Buffer()
                chain.request().body?.writeTo(buffer)
                sentBodies += json.parseToJsonElement(buffer.readUtf8()).jsonObject
                val body = bodies[minOf(i++, bodies.lastIndex)]
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("x")
                    .body(body.toResponseBody("application/json".toMediaType())).build()
            },
        ).build()
        return AiGateway(OpenRouterClient(http, json, "https://test.invalid/api/v1", pause = {}), env, json, clock)
    }

    private suspend fun AiGateway.workout() = structured(
        AiFeature.VIDEO_TO_WORKOUT, AiTrigger.USER_ACTION, LenientVideoWorkoutSerializer, schema, "sys",
        listOf(AiPart.Text("Title: chest")), maxTokens = 6_000,
    )

    private fun q(s: String) = json.encodeToString(String.serializer(), s)

    /** A completion whose message has [content] (null for JSON null) plus any [extra] message fields, e.g. `"reasoning":"..."`. */
    private fun message(content: String?, finish: String = "stop", extra: String? = null): String {
        val c = if (content == null) "null" else q(content)
        val more = if (extra == null) "" else ",$extra"
        return "{\"model\":\"test/m\",\"choices\":[{\"finish_reason\":\"$finish\",\"message\":{\"role\":\"assistant\",\"content\":$c$more}}]," +
            "\"usage\":{\"prompt_tokens\":100,\"completion_tokens\":50,\"cost\":0.001}}"
    }

    private val goodWorkout = """{"exercises":[{"name":"Incline press","sets":3,"reps":10,"seconds":null,"restSec":90,"startSec":42.0}]}"""

    @Test
    fun `a reasoning model that burned its tokens gets one retry with a bigger allowance`() = runBlocking<Unit> {
        val gw = gateway(
            FakeAiEnvironment(),
            message(null, finish = "length", extra = "\"reasoning\":\"thinking...\""),
            message(goodWorkout),
        )
        val out = gw.workout()
        assertThat(out.value.exercises.single().name).isEqualTo("Incline press")
        assertThat(sentBodies).hasSize(2)
        assertThat(sentBodies[0]["max_tokens"]!!.jsonPrimitive.content.toInt()).isEqualTo(6_000)
        assertThat(sentBodies[1]["max_tokens"]!!.jsonPrimitive.content.toInt()).isEqualTo(12_000)
        // The retry is a plain second ask, not a "your previous reply did not match" turn.
        assertThat(sentBodies[1]["messages"]!!.jsonArray).hasSize(sentBodies[0]["messages"]!!.jsonArray.size)
    }

    @Test
    fun `a reply cut off twice says so`() {
        val cut = message("{\"exercises\":[{\"name\":\"Press\",\"sets\":3", finish = "length")
        val e = assertThrows(AiError.BadResponse::class.java) { runBlocking { gateway(FakeAiEnvironment(), cut).workout() } }
        assertThat(e.reason).isEqualTo(BadReason.TRUNCATED)
        assertThat(e.message).contains("cut off")
        assertThat(e.message).contains("pick another model")
    }

    @Test
    fun `no text twice says the model returned none`() {
        val e = assertThrows(AiError.BadResponse::class.java) { runBlocking { gateway(FakeAiEnvironment(), message(null)).workout() } }
        assertThat(e.reason).isEqualTo(BadReason.EMPTY)
        assertThat(e.message).contains("no text")
    }

    @Test
    fun `prose twice says the format was wrong and the debug log gets the start of the reply, not the key`() {
        val env = FakeAiEnvironment()
        val e = assertThrows(AiError.BadResponse::class.java) {
            runBlocking { gateway(env, message("I could not find a workout in this video.")).workout() }
        }
        assertThat(e.reason).isEqualTo(BadReason.FORMAT)
        assertThat(e.message).contains("expected format")
        assertThat(env.debugLines.joinToString()).contains("I could not find a workout")
        assertThat(env.debugLines.joinToString()).doesNotContain("sk-or-v1")
        assertThat(env.debugLines.all { it.length <= 1_200 }).isTrue()
    }

    @Test
    fun `an answer put in the reasoning field with empty content is read`() = runBlocking<Unit> {
        val body = message("", extra = "\"reasoning\":" + q("Let me think. Final answer:\n```json\n$goodWorkout\n```"))
        assertThat(gateway(FakeAiEnvironment(), body).workout().value.exercises).hasSize(1)
    }

    @Test
    fun `reasoning_details with a null content is read`() = runBlocking<Unit> {
        val body = message(null, extra = "\"reasoning_details\":[{\"type\":\"reasoning.text\",\"text\":" + q(goodWorkout) + "}]")
        assertThat(gateway(FakeAiEnvironment(), body).workout().value.exercises).hasSize(1)
    }

    @Test
    fun `content as an array of parts is joined`() = runBlocking<Unit> {
        val half = goodWorkout.length / 2
        val body = "{\"model\":\"m\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":[" +
            "{\"type\":\"reasoning\",\"text\":\"{ not it }\"}," +
            "{\"type\":\"text\",\"text\":" + q(goodWorkout.take(half)) + "}," +
            "{\"type\":\"text\",\"text\":" + q(goodWorkout.drop(half)) + "}]}}]}"
        assertThat(gateway(FakeAiEnvironment(), body).workout().value.exercises).hasSize(1)
    }

    @Test
    fun `an error object inside a 200 is a provider error, not a bad answer`() {
        val top = """{"error":{"code":429,"message":"rate limited upstream"}}"""
        assertThrows(AiError.RateLimited::class.java) { runBlocking { gateway(FakeAiEnvironment(), top).workout() } }
        val onChoice = """{"choices":[{"finish_reason":"error","error":{"code":503,"message":"provider down"},"message":{"content":""}}]}"""
        assertThrows(AiError.Server::class.java) { runBlocking { gateway(FakeAiEnvironment(), onChoice).workout() } }
    }

    @Test
    fun `a bare fenced array with comments, trailing commas and counts written as text becomes a workout`() = runBlocking<Unit> {
        val reply = "```json\n[\n" +
            "  {\"name\": \"Incline press\", \"sets\": \"3\", \"reps\": \"8-12\", \"rest\": \"90 sec\"},  // main lift\n" +
            "  {\"name\": \"Dips\", \"sets\": 3, \"reps\": \"AMRAP\"},\n" +
            "  {\"exercise\": \"Cable fly\", \"reps\": \"3x15\",},\n" +
            "]\n```"
        val w: AiVideoWorkout = gateway(FakeAiEnvironment(), message(reply)).workout().value
        assertThat(w.exercises.map { it.name }).containsExactly("Incline press", "Dips", "Cable fly").inOrder()
        assertThat(w.exercises[0].sets).isEqualTo(3)
        assertThat(w.exercises[0].reps).isEqualTo(8)
        assertThat(w.exercises[0].restSec).isEqualTo(90)
        assertThat(w.exercises[1].reps).isEqualTo(0)
        assertThat(w.exercises[2].sets).isEqualTo(3)
        assertThat(w.exercises[2].reps).isEqualTo(15)
    }

    @Test
    fun `a structured call always leaves room for a reasoning model`() = runBlocking<Unit> {
        val gw = gateway(FakeAiEnvironment(), message("{\"exercises\":[]}"))
        gw.structured(AiFeature.DAILY_INSIGHT, AiTrigger.USER_ACTION, AiVideoWorkout.serializer(), schema, "s", listOf(AiPart.Text("x")))
        assertThat(sentBodies[0]["max_tokens"]!!.jsonPrimitive.content.toInt()).isAtLeast(AiGateway.MIN_OUTPUT_TOKENS)
        assertThat(AiGateway.MIN_OUTPUT_TOKENS).isAtLeast(2_000)
    }
}
