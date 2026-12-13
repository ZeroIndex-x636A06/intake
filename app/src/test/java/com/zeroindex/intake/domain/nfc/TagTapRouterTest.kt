package com.zeroindex.intake.domain.nfc

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TagTapRouterTest {

    private val id = "123e4567-e89b-12d3-a456-426614174000"
    private fun uri(u: String) = RawRecord(1, "U".toByteArray(), byteArrayOf(0) + u.toByteArray())
    private fun aar() = RawRecord(4, "android.com:pkg".toByteArray(), "com.zeroindex.intake".toByteArray())
    private val link = TemplateLink.uriFor(id)

    @Test
    fun ndefDiscoveredWithOurLinkLogsTheTemplate() {
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_NDEF, link, emptyList())).isEqualTo(TagTap.LogTemplate(id))
    }

    @Test
    fun deepLinkViewLogsTheTemplate() {
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_VIEW, link, emptyList())).isEqualTo(TagTap.LogTemplate(id))
    }

    @Test
    fun foregroundTagIntentWithoutDataUsesTheRecords() {
        val r = TagTapRouter.route(TagTapRouter.ACTION_TAG, null, listOf(uri(link), aar()))
        assertThat(r).isEqualTo(TagTap.LogTemplate(id))
        val t = TagTapRouter.route(TagTapRouter.ACTION_TECH, null, listOf(uri(link), aar()))
        assertThat(t).isEqualTo(TagTap.LogTemplate(id))
    }

    @Test
    fun blankTagSaysSoAndLogsNothing() {
        val r = TagTapRouter.route(TagTapRouter.ACTION_TAG, null, emptyList())
        assertThat(r).isEqualTo(TagTap.NotOurs(TagTapRouter.BLANK_MESSAGE))
    }

    @Test
    fun foreignTagsAreNotOurs() {
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_NDEF, "https://example.com/x", emptyList()))
            .isEqualTo(TagTap.NotOurs(TagTapRouter.FOREIGN_MESSAGE))
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_TAG, null, listOf(uri("https://example.com"))))
            .isEqualTo(TagTap.NotOurs(TagTapRouter.FOREIGN_MESSAGE))
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_NDEF, "intake://other/abc", emptyList()))
            .isEqualTo(TagTap.NotOurs(TagTapRouter.FOREIGN_MESSAGE))
    }

    @Test
    fun brokenIdIsReportedNotLogged() {
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_NDEF, "intake://log-template/nope", emptyList()))
            .isEqualTo(TagTap.BrokenIntakeLink)
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_TAG, null, listOf(uri("intake://log-template/nope"))))
            .isEqualTo(TagTap.BrokenIntakeLink)
    }

    @Test
    fun otherIntentsAreIgnored() {
        assertThat(TagTapRouter.route("android.intent.action.MAIN", null, emptyList())).isEqualTo(TagTap.Ignore)
        assertThat(TagTapRouter.route(null, link, emptyList())).isEqualTo(TagTap.Ignore)
        // A web link from another app is not a tag.
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_VIEW, "https://example.com", emptyList())).isEqualTo(TagTap.Ignore)
    }

    @Test
    fun whatTheWriterProducesRoundTripsThroughTheParser() {
        val records = TagPayload.records(link, "com.zeroindex.intake.preview")
        assertThat(TagContents.classify(records)).isEqualTo(TagContent.IntakeLink(id))
        assertThat(TagTapRouter.route(TagTapRouter.ACTION_NDEF, null, records)).isEqualTo(TagTap.LogTemplate(id))
        // The application record names the installed package, whatever its suffix.
        assertThat(String(records[1].payload)).isEqualTo("com.zeroindex.intake.preview")
        assertThat(String(records[1].type)).isEqualTo("android.com:pkg")
        // The URI record's payload is code 0 plus the link, which is what the manifest filter sees.
        assertThat(records[0].payload[0].toInt()).isEqualTo(0)
        assertThat(String(records[0].payload, 1, records[0].payload.size - 1)).isEqualTo("intake://log-template/$id")
    }

    @Test
    fun aTagReadFromTheCardItselfRoutesLikeAnIntent() {
        assertThat(TagTapRouter.routeContent(TagContent.IntakeLink(id))).isEqualTo(TagTap.LogTemplate(id))
        assertThat(TagTapRouter.routeContent(TagContent.EmptyTag)).isEqualTo(TagTap.NotOurs(TagTapRouter.BLANK_MESSAGE))
        assertThat(TagTapRouter.routeContent(TagContent.Url("https://x"))).isEqualTo(TagTap.NotOurs(TagTapRouter.FOREIGN_MESSAGE))
    }
}
