package com.zeroindex.intake.domain.nfc

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import org.junit.Test

/**
 * Every way an NFC intent can reach MainActivity on a cold start, as the pure function the activity calls, plus the
 * consumed/replay logic and the tap sheet's tap, log and allergen rules.
 */
class TapIntentPlannerTest {
    private val id = "123e4567-e89b-12d3-a456-426614174000"
    private val link = TemplateLink.uriFor(id)
    private fun uri(u: String) = RawRecord(1, "U".toByteArray(), byteArrayOf(0) + u.toByteArray())
    private fun text(t: String) = RawRecord(1, "T".toByteArray(), byteArrayOf(2, 'e'.code.toByte(), 'n'.code.toByte()) + t.toByteArray())
    private fun aar() = RawRecord(4, "android.com:pkg".toByteArray(), "com.zeroindex.intake".toByteArray())
    private val log = TapIntentPlan.Route(TagTap.LogTemplate(id))

    private fun plan(action: String?, data: String? = null, records: List<RawRecord> = emptyList(), tag: Boolean = false, consumed: Boolean = false) =
        TapIntentPlanner.plan(action, data, records, hasTag = tag, alreadyConsumed = consumed)

    // ---- the intent shapes

    @Test fun ndefDiscoveredWithData() {
        assertThat(plan(TagTapRouter.ACTION_NDEF, link, listOf(uri(link), aar()), tag = true)).isEqualTo(log)
    }

    @Test fun ndefDiscoveredWithOnlyNdefMessages() {
        assertThat(plan(TagTapRouter.ACTION_NDEF, null, listOf(uri(link), aar()), tag = true)).isEqualTo(log)
    }

    @Test fun ndefDiscoveredWithAMimeStyleForeignDataButOurRecord() {
        // The system derived the data from some other record; our link is still in the message.
        assertThat(plan(TagTapRouter.ACTION_NDEF, "https://example.com/x", listOf(uri("https://example.com/x"), uri(link), aar()))).isEqualTo(log)
    }

    @Test fun linkIsFoundEvenWhenItIsNotTheFirstRecord() {
        assertThat(plan(TagTapRouter.ACTION_NDEF, null, listOf(text("hello"), uri(link), aar()))).isEqualTo(log)
    }

    @Test fun techDiscoveredWithRecords() {
        assertThat(plan(TagTapRouter.ACTION_TECH, null, listOf(uri(link), aar()), tag = true)).isEqualTo(log)
    }

    @Test fun techDiscoveredWithOnlyTheTagReadsTheCard() {
        assertThat(plan(TagTapRouter.ACTION_TECH, null, emptyList(), tag = true)).isEqualTo(TapIntentPlan.ReadTag)
    }

    @Test fun tagDiscoveredWithOnlyTheTagReadsTheCard() {
        assertThat(plan(TagTapRouter.ACTION_TAG, null, emptyList(), tag = true)).isEqualTo(TapIntentPlan.ReadTag)
    }

    @Test fun tagDiscoveredWithRecordsRoutesThem() {
        assertThat(plan(TagTapRouter.ACTION_TAG, null, listOf(uri(link)), tag = true)).isEqualTo(log)
    }

    @Test fun tagIntentWithNothingAndNoTagIsNotOurs() {
        assertThat(plan(TagTapRouter.ACTION_TECH, null, emptyList(), tag = false))
            .isEqualTo(TapIntentPlan.Route(TagTap.NotOurs(TagTapRouter.BLANK_MESSAGE)))
    }

    @Test fun aarOnlyLaunchCarriesNothingSoNothingCanBeDone() {
        // ACTION_MAIN: the system started the launcher activity because only the application record matched. No tag data.
        assertThat(plan("android.intent.action.MAIN")).isEqualTo(TapIntentPlan.Skip)
        assertThat(plan(null)).isEqualTo(TapIntentPlan.Skip)
    }

    @Test fun foreignTagIsNotOurs() {
        assertThat(plan(TagTapRouter.ACTION_NDEF, null, listOf(uri("https://example.com"), aar())))
            .isEqualTo(TapIntentPlan.Route(TagTap.NotOurs(TagTapRouter.FOREIGN_MESSAGE)))
    }

    @Test fun badIdIsABrokenLink() {
        assertThat(plan(TagTapRouter.ACTION_NDEF, "intake://log-template/not-a-uuid")).isEqualTo(TapIntentPlan.Route(TagTap.BrokenIntakeLink))
    }

    @Test fun deepLinkView() {
        assertThat(plan(TagTapRouter.ACTION_VIEW, link)).isEqualTo(log)
    }

    // ---- consumed and replay

    @Test fun aFreshColdStartIntentIsRoutedNotSkipped() {
        // Nothing marks it consumed before it is planned: a new intent has no mark.
        assertThat(plan(TagTapRouter.ACTION_NDEF, link, consumed = false)).isEqualTo(log)
    }

    @Test fun anAnsweredIntentIsNeverRoutedTwice() {
        assertThat(plan(TagTapRouter.ACTION_NDEF, link, consumed = true)).isEqualTo(TapIntentPlan.Skip)
        assertThat(plan(TagTapRouter.ACTION_TECH, null, tag = true, consumed = true)).isEqualTo(TapIntentPlan.Skip)
    }

    @Test fun recreationBeforeTheFirstResumeStillRoutesTheTap() {
        // The first instance never answered: nothing was saved as consumed, so the second instance's intent is not marked.
        val marked = TapIntentGuard.carryOver(savedConsumed = false, intentConsumed = false)
        assertThat(plan(TagTapRouter.ACTION_NDEF, link, consumed = marked)).isEqualTo(log)
    }

    @Test fun recreationAfterTheTapWasAnsweredDoesNotReplayIt() {
        val marked = TapIntentGuard.carryOver(savedConsumed = true, intentConsumed = false)
        assertThat(plan(TagTapRouter.ACTION_NDEF, link, consumed = marked)).isEqualTo(TapIntentPlan.Skip)
    }

    // ---- the tap sheet: same tag is a no-op, another tag replaces

    private fun meal(templateId: String = id, conflicts: List<PromptConflict> = emptyList()) =
        TapPromptRules.build(templateId, PromptSource("Meal", listOf(PromptFood("A", 100.0, 100.0, 1.0, 1.0, 1.0)), emptyList(), conflicts), MealSlot.LUNCH)

    @Test fun secondTapOfTheSameTagWhileLoadingIsANoOp() {
        val h = TapPromptHolder()
        assertThat(h.tapped(id)).isTrue()
        assertThat(h.tapped(id)).isFalse()
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Loading(id))
    }

    @Test fun secondTapOfTheSameTagWhileOpenKeepsTheSheetAndSlot() {
        val h = TapPromptHolder()
        h.tapped(id)
        h.resolve(id, meal())
        h.pickSlot(MealSlot.SNACK)
        assertThat(h.tapped(id)).isFalse()
        assertThat((h.prompt.value as TapPrompt.Meal).slot).isEqualTo(MealSlot.SNACK)
    }

    @Test fun aDifferentTagReplacesTheSheetAndTheOldLookupIsDropped() {
        val h = TapPromptHolder()
        h.tapped(id)
        h.resolve(id, meal())
        assertThat(h.tapped("other")).isTrue()
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Loading("other"))
        h.resolve(id, meal())
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Loading("other"))
        h.resolve("other", meal("other"))
        assertThat((h.prompt.value as TapPrompt.Meal).templateId).isEqualTo("other")
    }

    @Test fun aBrokenSheetIsReplacedByATapOfTheSameTag() {
        val h = TapPromptHolder()
        h.show(TapPrompt.Broken("x"))
        assertThat(h.tapped(id)).isTrue()
    }

    @Test fun logWorksOnTheFirstPressAndASecondPressDoesNothing() {
        val h = TapPromptHolder()
        h.tapped(id)
        h.resolve(id, meal())
        assertThat(h.beginLog()).isNotNull()
        assertThat(h.beginLog()).isNull()
    }

    @Test fun logWithNoMealOnScreenDoesNothing() {
        val h = TapPromptHolder()
        assertThat(h.beginLog()).isNull()
        h.tapped(id)
        assertThat(h.beginLog()).isNull()
    }

    @Test fun aRefusedLogStaysInTheSheetWithItsMessageAndTheChosenSlot() {
        val h = TapPromptHolder()
        h.tapped(id)
        h.resolve(id, meal())
        h.pickSlot(MealSlot.DINNER)
        h.beginLog()
        val c = PromptConflict("Cream", listOf("dairy"), true)
        h.refused(id, meal(conflicts = listOf(c)), "changed")
        val p = h.prompt.value as TapPrompt.Meal
        assertThat(p.message).isEqualTo("changed")
        assertThat(p.conflicts).containsExactly(c)
        assertThat(p.slot).isEqualTo(MealSlot.DINNER)
        assertThat(p.logging).isFalse()
    }

    @Test fun aFailedCardReadDoesNotWipeAnOpenMeal() {
        val h = TapPromptHolder()
        h.tapped(id)
        h.resolve(id, meal())
        h.showUnlessMeal(TapPrompt.Broken("moved"))
        assertThat(h.prompt.value).isInstanceOf(TapPrompt.Meal::class.java)
        h.dismiss()
        h.showUnlessMeal(TapPrompt.Broken("moved"))
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Broken("moved"))
    }

    // ---- the allergen banner

    private val dairy = PromptConflict("Creamy Chicken Marsala", listOf("dairy"), true)

    @Test fun bannerNamesTheAllergenAndTheFood() {
        assertThat(TapPromptRules.bannerTitle(listOf(dairy))).isEqualTo("Contains dairy, which you avoid")
        assertThat(TapPromptRules.bannerBody(listOf(dairy))).isEqualTo("Creamy Chicken Marsala (dairy)")
        val m = meal(conflicts = listOf(dairy))
        assertThat(m.hasConflict).isTrue()
        assertThat(m.blocked).isTrue()
    }

    @Test fun mayContainIsWordedAsPossibleAndNotBlocked() {
        val c = PromptConflict("Pizza", listOf("dairy"), false)
        assertThat(TapPromptRules.bannerTitle(listOf(c))).isEqualTo("May contain dairy, which you avoid")
        assertThat(meal(conflicts = listOf(c)).blocked).isFalse()
    }

    @Test fun severalAllergensAreJoinedOnce() {
        val a = PromptConflict("A", listOf("dairy", "egg"), true)
        val b = PromptConflict("B", listOf("Dairy", "soy"), true)
        assertThat(TapPromptRules.allergenList(listOf(a, b))).isEqualTo("dairy, egg and soy")
    }

    @Test fun aCleanMealHasNoBannerAndNoConfirmation() {
        assertThat(meal().hasConflict).isFalse()
    }

    @Test fun confirmationCoversOnlyWhatWasShown() {
        val shown = listOf(dairy)
        assertThat(TapPromptRules.confirmationCovers(shown, listOf(dairy))).isTrue()
        assertThat(TapPromptRules.confirmationCovers(shown, emptyList())).isTrue()
        // A new food, a new allergen, or a may-contain that became a contains is not covered.
        assertThat(TapPromptRules.confirmationCovers(shown, listOf(dairy, PromptConflict("Bread", listOf("wheat"), true)))).isFalse()
        assertThat(TapPromptRules.confirmationCovers(shown, listOf(dairy.copy(allergens = listOf("dairy", "egg"))))).isFalse()
        assertThat(TapPromptRules.confirmationCovers(listOf(dairy.copy(blocks = false)), listOf(dairy))).isFalse()
    }

    @Test fun confirmTextSaysTheWarningStaysOnTheEntry() {
        val t = TapPromptRules.confirmText("Creamy Chicken Marsala", listOf(dairy))
        assertThat(t).contains("dairy")
        assertThat(t).contains("Logged despite: dairy")
    }
}
