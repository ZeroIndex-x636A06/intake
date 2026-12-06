package com.zeroindex.intake.domain.food

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ServingDisplayTest {

    @Test
    fun `a counted label keeps its words and weight`() {
        assertThat(ServingDisplay.line("10 Chicken McNuggets (162 g)", 162.0)).isEqualTo("10 Chicken McNuggets (162 g)")
        assertThat(ServingDisplay.line("1 cup (240 g)", 240.0)).isEqualTo("1 cup (240 g)")
    }

    @Test
    fun `servings multiply the count and the weight and say how many servings`() {
        assertThat(ServingDisplay.line("10 Chicken McNuggets (162 g)", 162.0, 2.0)).isEqualTo("20 Chicken McNuggets (324 g) · 2 servings")
        assertThat(ServingDisplay.line("1 cup (240 g)", 240.0, 1.5)).isEqualTo("1\u00BD cups (360 g) · 1.5 servings")
        assertThat(ServingDisplay.line("4 pieces", null, 2.0)).isEqualTo("8 pieces · 2 servings")
    }

    @Test
    fun `generic nouns are pluralised and product names are left alone`() {
        assertThat(ServingDisplay.line("1 slice (30 g)", 30.0, 2.0)).isEqualTo("2 slices (60 g) · 2 servings")
        assertThat(ServingDisplay.line("2 slices (60 g)", 60.0, 0.5)).isEqualTo("1 slice (30 g) · 0.5 servings")
        assertThat(ServingDisplay.line("1 packet (43 g)", 43.0, 2.0)).isEqualTo("2 packets (86 g) · 2 servings")
        assertThat(ServingDisplay.line("1 Whopper", 270.0, 2.0)).isEqualTo("2 Whopper (540 g) · 2 servings")
    }

    @Test
    fun `common units are pluralised and grams and ml are not`() {
        assertThat(ServingDisplay.line("1 breast (120 g)", 120.0, 2.0)).isEqualTo("2 breasts (240 g) · 2 servings")
        assertThat(ServingDisplay.line("1 breast (120 g)", 120.0, 0.25)).isEqualTo("\u00BC breast (30 g) · 0.25 servings")
        assertThat(ServingDisplay.line("2 pieces", null, 0.5)).isEqualTo("1 piece · 0.5 servings")
        assertThat(ServingDisplay.line("1 piece", null, 3.0)).isEqualTo("3 pieces · 3 servings")
        assertThat(ServingDisplay.line("1 cup (240 g)", 240.0, 2.0)).isEqualTo("2 cups (480 g) · 2 servings")
        assertThat(ServingDisplay.line("1 medium (118 g)", 118.0, 2.0)).isEqualTo("2 medium (236 g) · 2 servings")
        assertThat(ServingDisplay.line("2 tbsp (32 g)", 32.0, 2.0)).isEqualTo("4 tbsp (64 g) · 2 servings")
        assertThat(ServingDisplay.line("100 g", 100.0, 2.0)).isEqualTo("200 g · 2 servings")
    }

    @Test
    fun `common fractions read as fraction glyphs and under one is singular`() {
        fun breast(n: Double) = ServingDisplay.line("1 breast (120 g)", 120.0, n, showServings = false)
        assertThat(breast(0.5)).isEqualTo("\u00BD breast (60 g)")
        assertThat(breast(0.25)).isEqualTo("\u00BC breast (30 g)")
        assertThat(breast(0.75)).isEqualTo("\u00BE breast (90 g)")
        assertThat(breast(1.5)).isEqualTo("1\u00BD breasts (180 g)")
        assertThat(breast(2.0)).isEqualTo("2 breasts (240 g)")
        assertThat(breast(0.3)).isEqualTo("0.3 breast (36 g)")
        assertThat(breast(1.3)).isEqualTo("1.3 breasts (156 g)")
    }

    @Test
    fun `the meal row text leaves the serving count to the stepper`() {
        val v = EntryPortion.of(grams = 240.0, servingGrams = 120.0, servings = null, label = "1 breast (120 g)")
        assertThat(v.text).isEqualTo("2 breasts (240 g)")
        assertThat(v.quantity).isEqualTo("2")
        assertThat(EntryPortion.of(grams = 30.0, servingGrams = 120.0, servings = null, label = "1 breast (120 g)").text).isEqualTo("\u00BC breast (30 g)")
    }

    @Test
    fun `Today's row text matches the Meal screen's serving words`() {
        assertThat(EntryPortion.rowText(118.0, 118.0, null, "1 medium (118 g)")).isEqualTo("1 medium (118 g)")
        assertThat(EntryPortion.rowText(150.0, null, null, null)).isEqualTo("150 g")
        assertThat(EntryPortion.rowText(null, null, null, null)).isNull()
        assertThat(EntryPortion.labelOf("2 servings · macros estimated", 2.0, "1 cup")).isNull()
        assertThat(EntryPortion.labelOf(null, null, "1 cup")).isEqualTo("1 cup")
    }

    @Test
    fun `no count in the label means no piece count is invented`() {
        assertThat(ServingDisplay.line("Large", 162.0)).isEqualTo("1 serving (162 g)")
        assertThat(ServingDisplay.line("Large", null)).isEqualTo("1 serving")
        assertThat(ServingDisplay.line(null, null, 2.0)).isEqualTo("2 servings")
        assertThat(ServingDisplay.line("1 serving", 55.0, 2.0)).isEqualTo("2 servings (110 g)")
        assertThat(ServingDisplay.line("162 g serving", 162.0)).isEqualTo("1 serving (162 g)")
    }

    @Test
    fun `a bare weight is the weight itself`() {
        assertThat(ServingDisplay.line("100 g", 100.0)).isEqualTo("100 g")
        assertThat(ServingDisplay.line("100 g", 100.0, 1.5)).isEqualTo("150 g · 1.5 servings")
        assertThat(ServingDisplay.line("100 g", null)).isEqualTo("1 serving")
        assertThat(ServingDisplay.isMeasureOnly("100 g")).isTrue()
        assertThat(ServingDisplay.isMeasureOnly("1 cup (240 g)")).isFalse()
    }

    @Test
    fun `a row's second line joins what is known`() {
        assertThat(ServingDisplay.meta("McDonald's", "10 Chicken McNuggets (162 g)", 410)).isEqualTo("McDonald's · 10 Chicken McNuggets (162 g) · 410 kcal")
        assertThat(ServingDisplay.meta(null, "1 serving", 120)).isEqualTo("1 serving · 120 kcal")
        assertThat(ServingDisplay.meta(" ", "", null)).isEqualTo("")
    }

    @Test
    fun `the weight is written in the persons unit`() {
        val oz = ServingDisplay.Weight { "${Math.round(it / 28.35 * 10) / 10.0} oz" }
        assertThat(ServingDisplay.line("1 cup (240 g)", 240.0, 1.0, weight = oz)).isEqualTo("1 cup (8.5 oz)")
    }

    @Test
    fun `the weight falls back to the label's bracket`() {
        assertThat(ServingDisplay.servingGrams("1 cup (240 g)", null)).isEqualTo(240.0)
        assertThat(ServingDisplay.servingGrams("1 cup", null)).isNull()
        assertThat(ServingDisplay.servingGrams("1 cup (240 g)", 200.0)).isEqualTo(200.0)
        assertThat(ServingDisplay.line("1 cup (240 g)", null, 2.0)).isEqualTo("2 cups (480 g) · 2 servings")
    }

    @Test
    fun `a menu's stated weight is read from its description`() {
        assertThat(MenuServing.grams("Burgers · 162 g serving · saturated fat 5 g")).isEqualTo(162.0)
        assertThat(MenuServing.grams("162 g serving · sodium 10 mg")).isEqualTo(162.0)
        assertThat(MenuServing.grams("Burgers · Large · sodium 10 mg")).isNull()
        assertThat(MenuServing.grams("")).isNull()
    }

    @Test
    fun `stepping goes by whole servings from one up and by halves and quarters below`() {
        assertThat(ServingStep.up(1.0)).isEqualTo(2.0)
        assertThat(ServingStep.up(1.5)).isEqualTo(2.0)
        assertThat(ServingStep.up(0.25)).isEqualTo(0.5)
        assertThat(ServingStep.up(0.5)).isEqualTo(1.0)
        assertThat(ServingStep.up(0.75)).isEqualTo(1.0)
        assertThat(ServingStep.down(2.0)).isEqualTo(1.0)
        assertThat(ServingStep.down(1.5)).isEqualTo(1.0)
        assertThat(ServingStep.down(1.0)).isEqualTo(0.5)
        assertThat(ServingStep.down(0.5)).isEqualTo(0.25)
        assertThat(ServingStep.down(0.4)).isEqualTo(0.25)
    }

    @Test
    fun `stepping never reaches zero`() {
        assertThat(ServingStep.down(0.25)).isNull()
        assertThat(ServingStep.down(0.1)).isNull()
    }

    @Test
    fun `a gram entry with a known serving weight is counted in servings`() {
        val v = EntryPortion.of(grams = 324.0, servingGrams = 162.0, servings = null, label = "10 Chicken McNuggets (162 g)")
        assertThat(v.mode).isEqualTo(EntryPortion.Mode.SERVINGS_OF_GRAMS)
        assertThat(v.servings).isEqualTo(2.0)
        assertThat(v.quantity).isEqualTo("2")
        assertThat(v.text).isEqualTo("20 Chicken McNuggets (324 g)")
        assertThat(v.wholeSteps).isTrue()
        assertThat(v.canStep).isTrue()
    }

    @Test
    fun `a gram food steps by half servings`() {
        val v = EntryPortion.of(grams = 150.0, servingGrams = 100.0, servings = null, label = "100 g")
        assertThat(v.servings).isEqualTo(1.5)
        assertThat(v.wholeSteps).isFalse()
        assertThat(v.text).isEqualTo("150 g")
    }

    @Test
    fun `a menu item with a stated weight and a count of servings`() {
        val v = EntryPortion.of(grams = null, servingGrams = 162.0, servings = 1.0, label = null)
        assertThat(v.mode).isEqualTo(EntryPortion.Mode.SERVINGS_COUNT)
        assertThat(v.text).isEqualTo("1 serving (162 g)")
        assertThat(EntryPortion.of(null, 162.0, 2.0, null).text).isEqualTo("2 servings (324 g)")
        assertThat(EntryPortion.of(null, null, 1.0, null).text).isEqualTo("1 serving")
    }

    @Test
    fun `a gram entry with no serving weight steps by grams`() {
        val v = EntryPortion.of(grams = 150.0, servingGrams = null, servings = null, label = null)
        assertThat(v.mode).isEqualTo(EntryPortion.Mode.GRAMS)
        assertThat(v.text).isEqualTo("150 g")
        assertThat(v.canStep).isTrue()
    }

    @Test
    fun `an entry that never recorded a portion does not step`() {
        val v = EntryPortion.of(grams = null, servingGrams = null, servings = null, label = null)
        assertThat(v.mode).isEqualTo(EntryPortion.Mode.NONE)
        assertThat(v.canStep).isFalse()
        assertThat(v.text).isEqualTo("1 serving")
        assertThat(EntryPortion.of(null, null, null, "162 g · photo estimate").text).isEqualTo("162 g · photo estimate")
    }

    @Test
    fun `gram-based foods step by half servings`() {
        assertThat(ServingStep.up(1.0, wholeSteps = false)).isEqualTo(1.5)
        assertThat(ServingStep.up(1.2, wholeSteps = false)).isEqualTo(1.5)
        assertThat(ServingStep.down(1.5, wholeSteps = false)).isEqualTo(1.0)
        assertThat(ServingStep.down(1.2, wholeSteps = false)).isEqualTo(1.0)
        assertThat(ServingStep.down(2.0, wholeSteps = false)).isEqualTo(1.5)
        assertThat(ServingStep.down(1.0, wholeSteps = false)).isEqualTo(0.5)
    }

    @Test
    fun `the stepper says what one step is when it is not one of something`() {
        // Q24-2: oats "1/2 cup (40 g)" logged at 80 g read "1 cup (80 g)" beside a stepper at 2.
        val oats = EntryPortion.of(grams = 80.0, servingGrams = 40.0, servings = null, label = "1/2 cup (40 g)")
        assertThat(oats.text).isEqualTo("1 cup (80 g)")
        assertThat(oats.quantity).isEqualTo("2")
        assertThat(oats.stepText).isEqualTo("\u00BD cup")
        assertThat(EntryPortion.of(grams = 64.0, servingGrams = 32.0, servings = null, label = "2 tbsp (32 g)").stepText).isEqualTo("2 tbsp")
        assertThat(EntryPortion.of(grams = 324.0, servingGrams = 162.0, servings = null, label = "10 Chicken McNuggets (162 g)").stepText)
            .isEqualTo("10 Chicken McNuggets")
        assertThat(EntryPortion.of(grams = 150.0, servingGrams = 100.0, servings = null, label = "100 g").stepText).isEqualTo("100 g")
        // One of something: the count and the words already agree.
        assertThat(EntryPortion.of(grams = 118.0, servingGrams = 118.0, servings = null, label = "1 medium (118 g)").stepText).isNull()
        // No count in the label: the row says "2 servings" itself.
        assertThat(EntryPortion.of(grams = 100.0, servingGrams = 50.0, servings = null, label = "Large (50 g)").stepText).isNull()
    }

    @Test
    fun `the stepper count uses the same fractions as the row`() {
        val milk = EntryPortion.of(grams = 300.0, servingGrams = 240.0, servings = null, label = "1 cup (240 g)")
        assertThat(milk.text).isEqualTo("1\u00BC cups (300 g)")
        assertThat(milk.quantity).isEqualTo("1\u00BC")
        assertThat(EntryPortion.of(grams = 150.0, servingGrams = 100.0, servings = null, label = "100 g").quantity).isEqualTo("1\u00BD")
        assertThat(EntryPortion.of(grams = 30.0, servingGrams = 31.0, servings = null, label = "1 scoop (31 g)").quantity).isEqualTo("0.97")
    }

    @Test
    fun `a drink's logged volume reads in the display unit`() {
        val oz = com.zeroindex.intake.domain.units.VolumeUnit.US_FLUID_OUNCES
        assertThat(EntryPortion.rowText(240.0, null, null, "240 ml", volume = oz)).isEqualTo("8.1 fl oz")
        assertThat(EntryPortion.rowText(240.0, null, null, "240 ml")).isEqualTo("240 ml")
        assertThat(EntryPortion.drinkVolumeText("240 ml", oz)).isEqualTo("8.1 fl oz")
        assertThat(EntryPortion.drinkVolumeText("1 cup (240 g)", oz)).isNull()
        assertThat(EntryPortion.drinkVolumeText(null, oz)).isNull()
    }
}
