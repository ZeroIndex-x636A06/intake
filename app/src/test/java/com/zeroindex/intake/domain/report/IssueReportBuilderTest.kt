package com.zeroindex.intake.domain.report

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class IssueReportBuilderTest {
    private fun input(description: String = "The diary crashed", expected: String? = null, screen: String? = "You") = IssueReportInput(
        description = description, expected = expected, screen = screen,
        versionName = "1.2.3", versionCode = 45, buildType = "release",
        androidRelease = "14", sdkInt = 34, manufacturer = "Google", model = "Pixel 8", dateUtc = "2026-12-13",
    )

    @Test fun blankDescriptionGivesNoReport() {
        assertThat(IssueReportBuilder.build(input(description = "  \n "))).isNull()
    }

    @Test fun titleIsFirstLine() {
        assertThat(IssueReportBuilder.build(input("Crash\nmore"))!!.title).isEqualTo("Crash")
    }

    @Test fun jsonPayloadHasEveryField() {
        val j = IssueReportBuilder.build(input(), reportId = "abc")!!.toJson()
        assertThat(j.keys).containsExactly("reportId", "title", "body", "appVersion", "versionCode", "variant", "android", "sdk", "device", "screen", "date")
        assertThat(j["reportId"].toString()).isEqualTo("\"abc\"")
        assertThat(j["device"].toString()).isEqualTo("\"Google Pixel 8\"")
        assertThat(j["versionCode"].toString()).isEqualTo("45")
    }

    @Test fun reportIdsAreRandom() {
        assertThat(IssueReportBuilder.build(input())!!.reportId).isNotEqualTo(IssueReportBuilder.build(input())!!.reportId)
    }

    @Test fun bodyHasSections() {
        val r = IssueReportBuilder.build(input(description = "  Broke  ", expected = " It should save "))!!
        val body = r.body
        assertThat(body).contains("### What happened\n\nBroke\n")
        assertThat(body).contains("### What I expected\n\nIt should save\n")
        assertThat(body).contains("### Details")
        assertThat(body).contains("| App version | 1.2.3 (45) |")
        assertThat(body).contains("| Android | 14 (API 34) |")
        assertThat(body).contains("| Device | Google Pixel 8 |")
        assertThat(body).contains("| Date (UTC) | 2026-12-13 |")
        assertThat(body).contains("| Screen | You |")
    }

    @Test fun expectedSectionOmittedWhenEmpty() {
        assertThat(IssueReportBuilder.build(input(expected = "   "))!!.body).doesNotContain("What I expected")
        assertThat(IssueReportBuilder.build(input(expected = null))!!.body).doesNotContain("What I expected")
    }

    @Test fun titleUsesFirstLineAndIsCapped() {
        assertThat(IssueReportBuilder.title("First line\nsecond line")).isEqualTo("First line")
        val t = IssueReportBuilder.title("x".repeat(200))
        assertThat(t.length).isEqualTo(80)
        assertThat(t).endsWith("…")
        assertThat(IssueReportBuilder.title("y".repeat(80)).length).isEqualTo(80)
    }

    @Test fun longDescriptionIsCutToFit() {
        val r = IssueReportBuilder.build(input(description = "word ".repeat(5_000)))!!
        assertThat(r.body).contains("(cut to fit)")
        assertThat(r.body).contains("### Details")
        assertThat(r.body.length).isLessThan(4_800)
    }

    @Test fun multiByteDescriptionIsNotSplit() {
        val r = IssueReportBuilder.build(input(description = "😀".repeat(5_000)))!!
        assertThat(r.body).contains("(cut to fit)")
        assertThat(r.body).doesNotContain("\uFFFD")
        assertThat(r.body.codePointCount(0, r.body.length)).isLessThan(4_800)
    }

    @Test fun shortDescriptionIsNotCut() {
        assertThat(IssueReportBuilder.build(input())!!.body).doesNotContain("cut to fit")
    }

    @Test fun detailsFieldsAreSingleLineAndTableSafe() {
        val r = IssueReportBuilder.build(input().copy(model = "Pix|el\n9"))!!
        assertThat(r.body).contains("| Device | Google Pix/el 9 |")
    }

    @Test fun bodyHoldsOnlyExplicitInputs() {
        // A marker in every explicit field appears; nothing else (no names, emails, keys, health data) is added.
        val r = IssueReportBuilder.build(input())!!
        val allowed = listOf(
            "What happened", "What I expected", "Details", "Field", "Value", "Screen", "App version", "Build", "Android", "Device",
            "Date (UTC)", "The diary crashed", "You", "not given", "1.2.3", "45", "release", "14", "API 34", "Google", "Pixel 8", "2026-12-13",
            "Written in the Intake app and sent by the user from the app.",
        )
        var rest = r.body
        allowed.sortedByDescending { it.length }.forEach { rest = rest.replace(it, "") }
        assertThat(rest.filter { it.isLetterOrDigit() }).isEmpty()
        val lower = r.body.lowercase()
        listOf("kcal", "weight", "allerg", "@", "api key", "latitude", "calorie").forEach { assertThat(lower).doesNotContain(it) }
    }

    @Test fun dateIsUtc() {
        assertThat(IssueReportBuilder.dateUtc(0L)).isEqualTo("1970-01-01")
        assertThat(IssueReportBuilder.dateUtc(1_700_000_000_000L)).isEqualTo("2023-11-14")
    }

    @Test fun detailsSummaryNamesTheFields() {
        assertThat(IssueReportBuilder.detailsSummary(input())).isEqualTo("Intake 1.2.3 (45, release) · Google Pixel 8 · Android 14 (API 34)")
    }
}
