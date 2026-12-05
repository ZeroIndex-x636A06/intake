package com.zeroindex.intake.domain.units

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MeasureConverterTest {

    @Test
    fun weightsAreExact() {
        assertThat(MeasureConverter.toGrams(2.0, MeasureUnit.KILOGRAM)).isEqualTo(Measured(2000.0, false))
        assertThat(MeasureConverter.toGrams(1.0, MeasureUnit.POUND)!!.grams).isWithin(1e-9).of(453.59237)
        assertThat(MeasureConverter.toGrams(4.0, MeasureUnit.OUNCE)!!.grams).isWithin(1e-9).of(113.3980925)
        assertThat(MeasureConverter.toGrams(4.0, MeasureUnit.OUNCE)!!.approximate).isFalse()
    }

    @Test
    fun volumesUseTheFoodsDensityWhenKnown() {
        // Honey: about 1.42 g/ml. 1 tbsp = 14.787 ml.
        val m = MeasureConverter.toGrams(1.0, MeasureUnit.TABLESPOON, densityGPerMl = 1.42)!!
        assertThat(m.grams).isWithin(0.01).of(21.0)
        assertThat(m.approximate).isFalse()
    }

    @Test
    fun volumesWithNoDensityUseWaterAndAreMarkedApproximate() {
        val tsp = MeasureConverter.toGrams(1.0, MeasureUnit.TEASPOON)!!
        assertThat(tsp.grams).isWithin(1e-9).of(4.92892159375)
        assertThat(tsp.approximate).isTrue()
        assertThat(MeasureConverter.toGrams(250.0, MeasureUnit.MILLILITRE)!!.grams).isEqualTo(250.0)
        assertThat(MeasureConverter.toGrams(1.0, MeasureUnit.LITRE)!!.grams).isEqualTo(1000.0)
        assertThat(MeasureConverter.toGrams(1.0, MeasureUnit.CUP)!!.grams).isWithin(1e-6).of(236.5882365)
        assertThat(MeasureConverter.toGrams(8.0, MeasureUnit.FLUID_OUNCE)!!.grams).isWithin(1e-6).of(236.5882365)
    }

    @Test
    fun aNonsenseDensityFallsBackToWater() {
        assertThat(MeasureConverter.toGrams(100.0, MeasureUnit.MILLILITRE, densityGPerMl = 0.0)!!.approximate).isTrue()
        assertThat(MeasureConverter.toGrams(100.0, MeasureUnit.MILLILITRE, densityGPerMl = Double.NaN)!!.grams).isEqualTo(100.0)
        assertThat(MeasureConverter.isApproximate(MeasureUnit.CUP, null)).isTrue()
        assertThat(MeasureConverter.isApproximate(MeasureUnit.CUP, 0.9)).isFalse()
        assertThat(MeasureConverter.isApproximate(MeasureUnit.GRAM, null)).isFalse()
    }

    @Test
    fun countUnitsNeedTheFoodsOwnSize() {
        assertThat(MeasureConverter.toGrams(3.0, MeasureUnit.PIECE)).isNull()
        assertThat(MeasureConverter.toGrams(3.0, MeasureUnit.PIECE, pieceGrams = 16.2)!!.grams).isWithin(1e-9).of(48.6)
        assertThat(MeasureConverter.toGrams(2.0, MeasureUnit.SERVING, servingGrams = 162.0)!!.grams).isEqualTo(324.0)
        assertThat(MeasureConverter.toGrams(2.0, MeasureUnit.SERVING)).isNull()
    }

    @Test
    fun badAmountsGiveNothing() {
        assertThat(MeasureConverter.toGrams(0.0, MeasureUnit.GRAM)).isNull()
        assertThat(MeasureConverter.toGrams(-1.0, MeasureUnit.GRAM)).isNull()
        assertThat(MeasureConverter.toGrams(Double.NaN, MeasureUnit.GRAM)).isNull()
    }

    @Test
    fun fromGramsIsTheInverse() {
        for (u in MeasureUnit.COMMON) {
            val g = MeasureConverter.toGrams(3.5, u, densityGPerMl = 0.93)!!.grams
            assertThat(MeasureConverter.fromGrams(g, u, densityGPerMl = 0.93)!!).isWithin(1e-9).of(3.5)
        }
        assertThat(MeasureConverter.fromGrams(324.0, MeasureUnit.SERVING, servingGrams = 162.0)).isEqualTo(2.0)
        assertThat(MeasureConverter.fromGrams(324.0, MeasureUnit.PIECE)).isNull()
    }

    @Test
    fun densityComesFromAServingWrittenAsAVolume() {
        assertThat(MeasureConverter.densityFromServing("1 cup", 240.0)!!).isWithin(0.001).of(240.0 / 236.5882365)
        assertThat(MeasureConverter.densityFromServing("2 tbsp", 32.0)!!).isWithin(0.001).of(32.0 / (2 * 14.78676478125))
        assertThat(MeasureConverter.densityFromServing("1 cup (240 g)", 240.0)).isNotNull()
        assertThat(MeasureConverter.densityFromServing("1 1/2 cups, chopped", 180.0)).isNotNull()
        assertThat(MeasureConverter.densityFromServing("1 fl oz", 30.0)!!).isWithin(0.001).of(30.0 / 29.5735295625)
    }

    @Test
    fun noDensityFromALabelThatIsNotAVolume() {
        assertThat(MeasureConverter.densityFromServing("1 medium", 118.0)).isNull()
        assertThat(MeasureConverter.densityFromServing("10 nuggets", 162.0)).isNull()
        assertThat(MeasureConverter.densityFromServing("100 g", 100.0)).isNull()
        assertThat(MeasureConverter.densityFromServing("1 cup", null)).isNull()
        // An absurd density (a "cup" that weighs 5 g) is a bad label, not a density.
        assertThat(MeasureConverter.densityFromServing("1 cup", 5.0)).isNull()
    }

    @Test
    fun pieceWeightIsTheServingOverTheCount() {
        assertThat(MeasureConverter.pieceGramsFromServing(10.0, 162.0)!!).isWithin(1e-9).of(16.2)
        assertThat(MeasureConverter.pieceGramsFromServing(null, 162.0)).isNull()
    }

    @Test
    fun unitWordsAreReadAsWritten() {
        assertThat(MeasureUnit.fromWord("Tbsp")).isEqualTo(MeasureUnit.TABLESPOON)
        assertThat(MeasureUnit.fromWord("cups")).isEqualTo(MeasureUnit.CUP)
        assertThat(MeasureUnit.fromWord("fl oz")).isEqualTo(MeasureUnit.FLUID_OUNCE)
        assertThat(MeasureUnit.fromWord("teaspoons")).isEqualTo(MeasureUnit.TEASPOON)
        assertThat(MeasureUnit.fromWord("clove")).isNull()
        assertThat(MeasureUnit.fromStored("CUP")).isEqualTo(MeasureUnit.CUP)
        assertThat(MeasureUnit.fromStored("nonsense")).isNull()
    }

    @Test
    fun theCommonListHasEveryUnitAskedFor() {
        assertThat(MeasureUnit.COMMON.map { it.label })
            .containsExactly("g", "kg", "oz", "lb", "ml", "l", "tsp", "tbsp", "fl oz", "cup").inOrder()
        assertThat(MeasureUnit.offered(hasPiece = true, hasServing = true).takeLast(2).map { it.label }).containsExactly("piece", "serving").inOrder()
        assertThat(MeasureUnit.offered(hasPiece = false, hasServing = false)).isEqualTo(MeasureUnit.COMMON)
    }

    @Test
    fun amountsReadWithoutTrailingZeros() {
        assertThat(MeasureConverter.text(2.0, MeasureUnit.TABLESPOON)).isEqualTo("2 tbsp")
        assertThat(MeasureConverter.text(0.5, MeasureUnit.CUP)).isEqualTo("0.5 cup")
        assertThat(MeasureConverter.number(1.2345)).isEqualTo("1.23")
    }
}
