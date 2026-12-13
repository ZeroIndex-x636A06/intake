package com.zeroindex.intake.domain.nfc

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import java.time.LocalTime
import org.junit.Test

class TemplateLinkTest {

    private val id = "3f2b6c1e-8a4d-4c2e-9b1a-0d5e7f6a9c21"

    @Test
    fun `a written link parses back to the same id`() {
        assertThat(TemplateLink.parse(TemplateLink.uriFor(id))).isEqualTo(id)
    }

    @Test
    fun `anything that is not our link is ignored`() {
        assertThat(TemplateLink.parse("https://example.com/$id")).isNull()
        assertThat(TemplateLink.parse("intake://log-template/not-a-uuid")).isNull()
        assertThat(TemplateLink.parse("intake://log-template/$id/../../etc")).isNull()
        assertThat(TemplateLink.parse(null)).isNull()
    }

    @Test
    fun `trailing slash and query are tolerated`() {
        assertThat(TemplateLink.parse("intake://log-template/$id/")).isEqualTo(id)
        assertThat(TemplateLink.parse("INTAKE://LOG-TEMPLATE/$id?src=tag")).isEqualTo(id)
    }

    @Test
    fun `the current slot follows the time of day`() {
        assertThat(TemplateLink.slotFor(LocalTime.of(7, 30))).isEqualTo(MealSlot.BREAKFAST)
        assertThat(TemplateLink.slotFor(LocalTime.of(12, 5))).isEqualTo(MealSlot.LUNCH)
        assertThat(TemplateLink.slotFor(LocalTime.of(18, 45))).isEqualTo(MealSlot.DINNER)
        assertThat(TemplateLink.slotFor(LocalTime.of(22, 10))).isEqualTo(MealSlot.SNACK)
    }

    @Test
    fun `a tag tap asks first and a bad id is shown, not dropped (Q4-25)`() {
        assertThat(TemplateLink.parse("intake://log-template/not-a-real-id")).isNull()
        fun read(path: String) = listOf(java.io.File("src/main/java/com/zeroindex/intake/$path"), java.io.File("app/src/main/java/com/zeroindex/intake/$path")).first { it.isFile }.readText()
        val viewModel = read("ui/tagtap/TagTapViewModel.kt")
        val activity = read("MainActivity.kt")
        // The only call that logs is inside logNow, which only the sheet's Log button (TagTapViewModel.log) reaches.
        assertThat(Regex("templates\\.log\\(").findAll(viewModel).count()).isEqualTo(1)
        assertThat(Regex("logNow\\(").findAll(viewModel).count()).isEqualTo(2)
        // The activity never logs: a tap only raises the prompt.
        assertThat(activity).doesNotContain("templates.log(")
        assertThat(viewModel).contains("PlannedMealSlot.forTime")
        // A bad link or a deleted meal is shown in the sheet, not dropped.
        assertThat(viewModel).contains("TapPrompt.Broken(TapPromptRules.BROKEN_MESSAGE)")
        assertThat(read("domain/nfc/TapPrompt.kt")).contains("This tag does not hold a meal")
    }
}
