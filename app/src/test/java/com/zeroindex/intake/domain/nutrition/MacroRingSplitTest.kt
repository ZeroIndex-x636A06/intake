package com.zeroindex.intake.domain.nutrition

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.nutrition.MacroRingSplit.Macro
import org.junit.Test

class MacroRingSplitTest {

    @Test
    fun `kcal uses 4, 4 and 9 per gram`() {
        assertThat(MacroRingSplit.kcal(34.0, 84.0, 16.0)).isEqualTo(MacroRingSplit.Kcal(136, 336, 144))
    }

    @Test
    fun `kcal treats negative and non-finite grams as zero`() {
        assertThat(MacroRingSplit.kcal(-5.0, Double.NaN, Double.POSITIVE_INFINITY)).isEqualTo(MacroRingSplit.Kcal(0, 0, 0))
    }

    @Test
    fun `the mockup day splits 22, 55 and 23 and the percentages sum to 100`() {
        val s = MacroRingSplit.segments(34.0, 84.0, 16.0, 0.27f)
        assertThat(s.map { it.pct }).containsExactly(22, 55, 23).inOrder()
        assertThat(s.sumOf { it.pct }).isEqualTo(100)
    }

    @Test
    fun `rounding always sums to 100`() {
        for (p in listOf(1.0, 7.3, 33.3)) for (c in listOf(2.0, 9.9, 50.0)) for (f in listOf(0.5, 3.3, 12.0)) {
            assertThat(MacroRingSplit.segments(p, c, f, 0.5f).sumOf { it.pct }).isEqualTo(100)
        }
    }

    @Test
    fun `zero eaten gives no segments`() {
        assertThat(MacroRingSplit.segments(0.0, 0.0, 0.0, 0f)).isEmpty()
        assertThat(MacroRingSplit.segments(10.0, 10.0, 10.0, 0f)).isEmpty()
        assertThat(MacroRingSplit.segments(10.0, 10.0, 10.0, Float.NaN)).isEmpty()
    }

    @Test
    fun `segments are consecutive from the top and fill the eaten arc`() {
        val s = MacroRingSplit.segments(25.0, 25.0, 11.111, 0.5f) // 100, 100, 100 kcal: thirds
        assertThat(s.map { it.macro }).containsExactly(Macro.PROTEIN, Macro.CARBS, Macro.FAT).inOrder()
        assertThat(s[0].startDegrees).isEqualTo(0f)
        assertThat(s[1].startDegrees).isWithin(0.001f).of(s[0].startDegrees + s[0].sweepDegrees)
        assertThat(s[2].startDegrees).isWithin(0.001f).of(s[1].startDegrees + s[1].sweepDegrees)
        assertThat(s.sumOf { it.sweepDegrees.toDouble() }).isWithin(0.01).of(180.0)
    }

    @Test
    fun `midpoints sit in the middle of each segment`() {
        val s = MacroRingSplit.segments(50.0, 0.0, 0.0, 1f)
        assertThat(s).hasSize(1)
        assertThat(s[0].sweepDegrees).isWithin(0.001f).of(360f)
        assertThat(s[0].midDegrees).isWithin(0.001f).of(180f)
        val t = MacroRingSplit.segments(25.0, 25.0, 0.0, 0.5f) // half protein, half carbs, over 180 degrees
        assertThat(t[0].midDegrees).isWithin(0.001f).of(45f)
        assertThat(t[1].midDegrees).isWithin(0.001f).of(135f)
    }

    @Test
    fun `a macro with no calories is left out`() {
        val s = MacroRingSplit.segments(10.0, 0.0, 10.0, 1f)
        assertThat(s.map { it.macro }).containsExactly(Macro.PROTEIN, Macro.FAT).inOrder()
    }

    @Test
    fun `the arc fraction is clamped`() {
        assertThat(MacroRingSplit.segments(10.0, 10.0, 10.0, 3f).sumOf { it.sweepDegrees.toDouble() }).isWithin(0.01).of(360.0)
    }

    @Test
    fun `tile kcal are the grams shown times 4, 4 and 9 (Q14-4)`() {
        // Pass 14: 115 g, 230 g and 77 g read 448, 900 and 676 kcal (scaled to the eaten 2,024), which does not
        // match the arithmetic a reader does on the same tile.
        val k = MacroRingSplit.kcal(115.0, 230.0, 77.0)
        assertThat(k).isEqualTo(MacroRingSplit.Kcal(460, 920, 693))
        assertThat(MacroRingSplit.kcal(0.0, 0.0, 0.0)).isEqualTo(MacroRingSplit.Kcal(0, 0, 0))
    }

    @org.junit.Test
    fun tileKcalIsTheGramsTimesTheFactorFromUnroundedGrams() {
        // The factor is applied before any rounding: 13.4 g of carbs is 53.6 kcal, 54 (O30-2 keeps the tile as grams x factor).
        assertThat(MacroRingSplit.tileKcal(0.0, 13.4, 0.0)).isEqualTo(MacroRingSplit.Kcal(0, 54, 0))
        assertThat(MacroRingSplit.tileKcal(21.6, 0.4, 6.5)).isEqualTo(MacroRingSplit.Kcal(86, 2, 59))
        assertThat(MacroRingSplit.tileKcal(-1.0, Double.NaN, 0.0)).isEqualTo(MacroRingSplit.Kcal(0, 0, 0))
    }

    @org.junit.Test
    fun smallIntakesDoNotInflateTheTilesByRoundingGrams() {
        // Two bananas: 2.6 g protein (shown "3 g"), 0.7 g fat (shown "1 g"), 53.4 g carbs (shown "53 g").
        // From the rounded grams the tiles read 12 + 9 + 212 = 233; from the unrounded grams 10 + 6 + 214 = 230.
        val k = MacroRingSplit.tileKcal(2.6, 53.4, 0.7)
        assertThat(k).isEqualTo(MacroRingSplit.Kcal(10, 214, 6))
        val exact = 2.6 * 4 + 53.4 * 4 + 0.7 * 9
        assertThat(Math.abs((k.protein + k.carbs + k.fat) - exact)).isAtMost(1.5)
        // The rounded-grams total is further from the exact one than the unrounded-grams total.
        val fromRounded = 3 * 4 + 1 * 9 + 53 * 4
        assertThat(Math.abs(fromRounded - exact)).isGreaterThan(Math.abs((k.protein + k.carbs + k.fat) - exact))
    }

    @org.junit.Test
    fun tileNoteIsHiddenWhenTheNumbersNearlyAgree() {
        // 92 + 216 + 100 = 408 against 410 eaten.
        assertThat(MacroRingSplit.tileNote(410, MacroRingSplit.Kcal(92, 216, 100))).isNull()
        assertThat(MacroRingSplit.tileNote(0, MacroRingSplit.Kcal(0, 0, 0))).isNull()
    }

    @org.junit.Test
    fun tileNoteUsesTheLargerOfFivePercentAndFifteenKcal() {
        // Small day: 15 kcal rules (5% of 200 is only 10). 15 off is allowed, 16 is not.
        assertThat(MacroRingSplit.tileNote(200, MacroRingSplit.Kcal(50, 100, 65))).isNull()
        assertThat(MacroRingSplit.tileNote(200, MacroRingSplit.Kcal(50, 100, 66))).isNotNull()
        // Big day: 5% of 2,000 is 100. 100 off is allowed, 101 is not.
        assertThat(MacroRingSplit.tileNote(2000, MacroRingSplit.Kcal(600, 700, 600))).isNull()
        assertThat(MacroRingSplit.tileNote(2000, MacroRingSplit.Kcal(600, 700, 599))).isNotNull()
    }

    @org.junit.Test
    fun tileNoteSaysWhatTheMacrosAddUpTo() {
        assertThat(MacroRingSplit.tileNote(500, MacroRingSplit.Kcal(100, 100, 90)))
            .isEqualTo("Macros add up to 290 kcal; labels count calories slightly differently.")
    }
}
