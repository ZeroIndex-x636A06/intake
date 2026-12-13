package com.zeroindex.intake.domain.ai

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class ChatReplyTest {
    private fun parse(s: String) = ChatReply.parse(Json.parseToJsonElement(s).jsonObject)

    @Test
    fun `plain string content and finish reason`() {
        val r = parse("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"a\":1}"}}]}""")!!
        assertThat(r.text).isEqualTo("""{"a":1}""")
        assertThat(r.truncated).isFalse()
    }

    @Test
    fun `finish_reason length is truncation, in either casing`() {
        assertThat(parse("""{"choices":[{"finish_reason":"length","message":{"content":"{"}}]}""")!!.truncated).isTrue()
        assertThat(parse("""{"choices":[{"finish_reason":"LENGTH","message":{"content":"{"}}]}""")!!.truncated).isTrue()
        assertThat(parse("""{"choices":[{"native_finish_reason":"max_tokens","message":{"content":"{"}}]}""")!!.truncated).isFalse()
    }

    @Test
    fun `null and missing content give empty text`() {
        assertThat(parse("""{"choices":[{"message":{"content":null,"reasoning":"hmm"}}]}""")!!.text).isEmpty()
        assertThat(parse("""{"choices":[{"message":{"role":"assistant"}}]}""")!!.text).isEmpty()
    }

    @Test
    fun `content parts are joined and reasoning parts skipped`() {
        val r = parse("""{"choices":[{"message":{"content":[{"type":"thinking","text":"x"},{"type":"text","text":"ab"},{"type":"text","text":"cd"}]}}]}""")!!
        assertThat(r.text).isEqualTo("abcd")
    }

    @Test
    fun `reasoning that holds json is used when content is empty`() {
        val r = parse("""{"choices":[{"message":{"content":"","reasoning":"so: {\"a\":1}"}}]}""")!!
        assertThat(r.fromReasoning).isTrue()
        assertThat(r.text).contains("""{"a":1}""")
        val d = parse("""{"choices":[{"message":{"content":"","reasoning_details":[{"type":"reasoning.summary","summary":"[1,2]"}]}}]}""")!!
        assertThat(d.text).isEqualTo("[1,2]")
    }

    @Test
    fun `reasoning without json is not used as an answer`() {
        val r = parse("""{"choices":[{"message":{"content":"","reasoning":"thinking about chest day"}}]}""")!!
        assertThat(r.text).isEmpty()
        assertThat(r.fromReasoning).isFalse()
    }

    @Test
    fun `content wins over reasoning`() {
        val r = parse("""{"choices":[{"message":{"content":"{\"a\":1}","reasoning":"{\"a\":2}"}}]}""")!!
        assertThat(r.text).isEqualTo("""{"a":1}""")
        assertThat(r.fromReasoning).isFalse()
    }

    @Test
    fun `a refusal and a choice error are surfaced`() {
        assertThat(parse("""{"choices":[{"message":{"content":null,"refusal":"No."}}]}""")!!.refusal).isEqualTo("No.")
        assertThat(parse("""{"choices":[{"error":{"code":502,"message":"x"},"message":{"content":""}}]}""")!!.error).isNotNull()
    }

    @Test
    fun `no choices is null`() {
        assertThat(parse("""{"choices":[]}""")).isNull()
        assertThat(parse("""{}""")).isNull()
    }
}
