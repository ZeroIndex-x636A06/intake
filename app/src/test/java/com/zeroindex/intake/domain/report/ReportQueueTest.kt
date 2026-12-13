package com.zeroindex.intake.domain.report

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Test

class ReportQueueTest {
    private fun r(id: String) = JsonObject(mapOf("reportId" to JsonPrimitive(id), "title" to JsonPrimitive("t")))

    @Test fun outcomes() {
        assertThat(ReportQueue.outcome(201)).isEqualTo(SendOutcome.SENT)
        assertThat(ReportQueue.outcome(200)).isEqualTo(SendOutcome.SENT)
        assertThat(ReportQueue.outcome(500)).isEqualTo(SendOutcome.KEEP)
        assertThat(ReportQueue.outcome(503)).isEqualTo(SendOutcome.KEEP)
        assertThat(ReportQueue.outcome(429)).isEqualTo(SendOutcome.KEEP)
        assertThat(ReportQueue.outcome(null)).isEqualTo(SendOutcome.KEEP)
        assertThat(ReportQueue.outcome(400)).isEqualTo(SendOutcome.DROP)
        assertThat(ReportQueue.outcome(401)).isEqualTo(SendOutcome.DROP)
        assertThat(ReportQueue.outcome(413)).isEqualTo(SendOutcome.DROP)
    }

    @Test fun roundTripAndDedupe() {
        val q = ReportQueue.add(ReportQueue.add(emptyList(), r("a")), r("b"))
        assertThat(ReportQueue.add(q, r("a"))).hasSize(2)
        assertThat(ReportQueue.parse(ReportQueue.render(q))).isEqualTo(q)
        assertThat(ReportQueue.remove(q, "a").map { ReportQueue.id(it) }).containsExactly("b")
    }

    @Test fun garbageIsAnEmptyQueue() {
        assertThat(ReportQueue.parse(null)).isEmpty()
        assertThat(ReportQueue.parse("")).isEmpty()
        assertThat(ReportQueue.parse("{not json")).isEmpty()
        assertThat(ReportQueue.parse("{\"a\":1}")).isEmpty()
    }
}
