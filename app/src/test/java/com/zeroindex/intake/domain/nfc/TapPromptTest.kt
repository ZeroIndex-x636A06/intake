package com.zeroindex.intake.domain.nfc

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.model.MealSlot
import org.junit.Test

class TapPromptTest {
    private fun food(name: String, grams: Double = 100.0, protein: Boolean = true) = PromptFood(
        name = name, grams = grams, kcalPer100g = 200.0, proteinPer100g = 10.0, carbsPer100g = 20.0, fatPer100g = 5.0,
        proteinListed = protein,
    )

    @Test fun totalsScaleByGrams() {
        val p = TapPromptRules.build("id", PromptSource("Oats", listOf(food("Oats", 50.0), food("Milk", 150.0)), emptyList()), MealSlot.BREAKFAST)
        assertThat(p.kcal).isEqualTo(400)
        assertThat(p.protein.text).isEqualTo("20 g")
        assertThat(p.carbs.text).isEqualTo("40 g")
        assertThat(p.fat.text).isEqualTo("10 g")
        assertThat(p.slot).isEqualTo(MealSlot.BREAKFAST)
    }

    @Test fun unlistedMacroIsNotZero() {
        val all = TapPromptRules.build("id", PromptSource("X", listOf(food("A", protein = false)), emptyList()), MealSlot.LUNCH)
        assertThat(all.protein.text).isEqualTo("not listed")
        val some = TapPromptRules.build("id", PromptSource("X", listOf(food("A"), food("B", protein = false)), emptyList()), MealSlot.LUNCH)
        assertThat(some.protein.text).isEqualTo("10 g+")
    }

    @Test fun nonFiniteFiguresDoNotBreakTotals() {
        val bad = food("A").copy(kcalPer100g = Double.NaN)
        assertThat(TapPromptRules.build("id", PromptSource("X", listOf(bad), emptyList()), MealSlot.LUNCH).kcal).isEqualTo(0)
    }

    @Test fun itemPreviewShowsFirstFewThenMore() {
        assertThat(TapPromptRules.preview(listOf("a", "b", "c", "d"))).isEqualTo(listOf("a", "b", "c", "d") to 0)
        assertThat(TapPromptRules.preview(listOf("a", "b", "c", "d", "e", "f"))).isEqualTo(listOf("a", "b", "c") to 3)
        assertThat(TapPromptRules.moreText(3)).isEqualTo("+3 more")
        assertThat(TapPromptRules.moreText(0)).isNull()
    }

    @Test fun warningsAreCarriedThrough() {
        val p = TapPromptRules.build("id", PromptSource("X", listOf(food("Almond milk")), listOf("Almond milk")), MealSlot.LUNCH)
        assertThat(p.warn).containsExactly("Almond milk")
    }

    // The pending-tap logic: a tap that arrives before the UI collects is kept until it is answered.

    @Test fun tapBeforeUiIsCollectedIsStillThere() {
        val h = TapPromptHolder()
        h.show(TapPrompt.Loading("t1"))
        // The UI starts collecting only now (cold start): the value is current, not a missed event.
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Loading("t1"))
    }

    @Test fun lookupResultReplacesLoadingForSameTap() {
        val h = TapPromptHolder()
        h.show(TapPrompt.Loading("t1"))
        val meal = TapPromptRules.build("t1", PromptSource("X", listOf(food("A")), emptyList()), MealSlot.DINNER)
        h.resolve("t1", meal)
        assertThat(h.prompt.value).isEqualTo(meal)
    }

    @Test fun dismissedPromptIsNotBroughtBackByASlowLookup() {
        val h = TapPromptHolder()
        h.show(TapPrompt.Loading("t1"))
        h.dismiss()
        h.resolve("t1", TapPrompt.Broken("gone"))
        assertThat(h.prompt.value).isNull()
    }

    @Test fun staleLookupDoesNotOverwriteANewerTap() {
        val h = TapPromptHolder()
        h.show(TapPrompt.Loading("t1"))
        h.show(TapPrompt.Loading("t2"))
        h.resolve("t1", TapPrompt.Broken("gone"))
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Loading("t2"))
    }

    @Test fun pickingASlotKeepsTheMealAndIgnoresOtherStates() {
        val h = TapPromptHolder()
        val meal = TapPromptRules.build("t1", PromptSource("X", listOf(food("A")), emptyList()), MealSlot.LUNCH)
        h.show(meal)
        h.pickSlot(MealSlot.SNACK)
        assertThat((h.prompt.value as TapPrompt.Meal).slot).isEqualTo(MealSlot.SNACK)
        h.show(TapPrompt.Broken("x"))
        h.pickSlot(MealSlot.SNACK)
        assertThat(h.prompt.value).isEqualTo(TapPrompt.Broken("x"))
    }

    @Test fun brokenLinkShowsTheMessage() {
        val h = TapPromptHolder()
        h.show(TapPrompt.Broken(TapPromptRules.BROKEN_MESSAGE))
        assertThat((h.prompt.value as TapPrompt.Broken).message).isEqualTo(TapPromptRules.BROKEN_MESSAGE)
    }

    @Test fun intentGuardHandlesFreshAndSkipsReplays() {
        assertThat(TapIntentGuard.shouldHandle(recreatedFromSavedState = false, alreadyConsumed = false)).isTrue()
        assertThat(TapIntentGuard.shouldHandle(recreatedFromSavedState = true, alreadyConsumed = false)).isFalse()
        assertThat(TapIntentGuard.shouldHandle(recreatedFromSavedState = false, alreadyConsumed = true)).isFalse()
    }
}
