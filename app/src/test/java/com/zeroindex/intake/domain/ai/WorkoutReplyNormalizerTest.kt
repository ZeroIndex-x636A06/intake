package com.zeroindex.intake.domain.ai

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class WorkoutReplyNormalizerTest {

    private fun list(s: String): List<JsonObject> =
        WorkoutReplyNormalizer.normalize(Json.parseToJsonElement(s)).jsonObject["exercises"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun `a bare array and the usual wrapper names become exercises`() {
        assertThat(list("""[{"name":"Squat"}]""")).hasSize(1)
        assertThat(list("""{"workout":[{"name":"Squat"}]}""")).hasSize(1)
        assertThat(list("""{"workout":{"exercises":[{"name":"Squat"}]}}""")).hasSize(1)
    }

    @Test
    fun `counts written as text are read`() {
        val e = list("""[{"name":"Press","sets":"3","reps":"8-12"},{"name":"Row","sets":"4 sets","reps":"10 reps"}]""")
        assertThat(e[0]["sets"]!!.jsonPrimitive.int).isEqualTo(3)
        assertThat(e[0]["reps"]!!.jsonPrimitive.int).isEqualTo(8)
        assertThat(e[1]["sets"]!!.jsonPrimitive.int).isEqualTo(4)
        assertThat(e[1]["reps"]!!.jsonPrimitive.int).isEqualTo(10)
    }

    @Test
    fun `3x10 in either field gives sets and reps`() {
        assertThat(list("""[{"name":"A","reps":"3x10"}]""").single().let { it["sets"]!!.jsonPrimitive.int to it["reps"]!!.jsonPrimitive.int })
            .isEqualTo(3 to 10)
        assertThat(list("""[{"name":"A","sets":"4 × 8"}]""").single().let { it["sets"]!!.jsonPrimitive.int to it["reps"]!!.jsonPrimitive.int })
            .isEqualTo(4 to 8)
    }

    @Test
    fun `AMRAP and nulls fall back to the defaults, never an invented number`() {
        val e = list("""[{"name":"Dips","sets":null,"reps":"AMRAP","seconds":null}]""").single()
        assertThat(e["sets"]!!.jsonPrimitive.int).isEqualTo(1)
        assertThat(e["reps"]!!.jsonPrimitive.int).isEqualTo(0)
        assertThat(e["seconds"]).isEqualTo(JsonNull)
    }

    @Test
    fun `times accept seconds, minutes and m_ss`() {
        assertThat(WorkoutReplyNormalizer.seconds(JsonPrimitive("45 sec"))).isEqualTo(45.0)
        assertThat(WorkoutReplyNormalizer.seconds(JsonPrimitive("2 min"))).isEqualTo(120.0)
        assertThat(WorkoutReplyNormalizer.seconds(JsonPrimitive("1:30"))).isEqualTo(90.0)
        assertThat(WorkoutReplyNormalizer.seconds(JsonPrimitive("AMRAP"))).isNull()
        assertThat(WorkoutReplyNormalizer.seconds(JsonPrimitive(60))).isEqualTo(60.0)
    }

    @Test
    fun `alternate field names and unknown fields are handled and nameless rows dropped`() {
        val e = list("""[{"exercise":"Fly","rest":"60","start":"12","notes":"slow"},{"sets":3},{"name":"  "},5,"Plank"]""")
        assertThat(e.map { it["name"]!!.jsonPrimitive.content }).containsExactly("Fly", "Plank").inOrder()
        assertThat(e[0]["restSec"]!!.jsonPrimitive.int).isEqualTo(60)
        assertThat(e[0]["startSec"]!!.jsonPrimitive.content.toDouble()).isEqualTo(12.0)
        assertThat(e[0].containsKey("notes")).isFalse()
    }

    @Test
    fun `an answer with no exercises list is left alone for the parser to reject`() {
        val el = Json.parseToJsonElement("""{"foo":1}""")
        assertThat(WorkoutReplyNormalizer.normalize(el)).isEqualTo(el)
        assertThat(WorkoutReplyNormalizer.normalize(JsonArray(emptyList())).jsonObject["exercises"]!!.jsonArray).isEmpty()
    }
}
