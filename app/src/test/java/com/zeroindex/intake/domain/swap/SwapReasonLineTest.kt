package com.zeroindex.intake.domain.swap

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.allergen.AllergenMatch
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.domain.allergen.MatchField
import com.zeroindex.intake.domain.model.AllergenMatchKind
import org.junit.Test

class SwapReasonLineTest {

    private fun hit(term: String, field: MatchField, kind: AllergenMatchKind, allergen: String = "dairy") =
        AllergenMatch(allergen = allergen, matchedTerm = term, field = field, kind = kind, note = "n")

    @Test
    fun `the same word in two cases is said once`() {
        val scan = AllergenScanResult(
            listOf(
                hit("milk", MatchField.INGREDIENTS, AllergenMatchKind.CONTAINS),
                hit("Milk", MatchField.STRUCTURED_TAG, AllergenMatchKind.CONTAINS),
            ),
        )
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, scan)).isEqualTo("Contains milk")
    }

    @Test
    fun `ingredient words are listed and a dish word in the name is not`() {
        val scan = AllergenScanResult(
            listOf(
                hit("cheese", MatchField.INGREDIENTS, AllergenMatchKind.CONTAINS),
                hit("Milk", MatchField.STRUCTURED_TAG, AllergenMatchKind.CONTAINS),
                hit("milk", MatchField.INGREDIENTS, AllergenMatchKind.CONTAINS),
                hit("cheeseburger", MatchField.NAME, AllergenMatchKind.CONTAINS),
            ),
        )
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, scan)).isEqualTo("Contains cheese and milk")
    }

    @Test
    fun `a flag from the name alone names the allergen and the dish as the reason`() {
        val scan = AllergenScanResult(listOf(hit("cheeseburger", MatchField.NAME, AllergenMatchKind.CONTAINS)))
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, scan)).isEqualTo("Contains dairy (cheeseburger usually has it)")
        val two = AllergenScanResult(
            listOf(hit("pizza", MatchField.NAME, AllergenMatchKind.CONTAINS), hit("Pizza", MatchField.NAME, AllergenMatchKind.CONTAINS), hit("creamy", MatchField.NAME, AllergenMatchKind.CONTAINS)),
        )
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, two)).isEqualTo("Contains dairy (pizza and creamy usually have it)")
    }

    @Test
    fun `a name that is the allergen word itself is not repeated as a dish`() {
        val scan = AllergenScanResult(listOf(hit("dairy", MatchField.NAME, AllergenMatchKind.CONTAINS)))
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, scan)).isEqualTo("Contains dairy")
    }

    @Test
    fun `a may-contain dish word never appears under Contains`() {
        val scan = AllergenScanResult(
            listOf(
                hit("cheese", MatchField.INGREDIENTS, AllergenMatchKind.CONTAINS),
                hit("pizza", MatchField.NAME, AllergenMatchKind.MAY_CONTAIN),
            ),
        )
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, scan)).isEqualTo("Contains cheese")
        assertThat(SwapReason.of(SwapAllergen.MAY_CONTAIN, scan)).isEqualTo("May contain dairy")
    }

    @Test
    fun `check the label lists distinct terms, and a clear scan or missing tier has no line`() {
        val scan = AllergenScanResult(
            listOf(hit("Natural flavor", MatchField.NAME, AllergenMatchKind.CHECK_LABEL), hit("natural flavor", MatchField.NAME, AllergenMatchKind.CHECK_LABEL)),
        )
        assertThat(SwapReason.of(SwapAllergen.CHECK_LABEL, scan)).isEqualTo("Check the label: Natural flavor")
        assertThat(SwapReason.of(SwapAllergen.CLEAR, scan)).isNull()
        assertThat(SwapReason.of(SwapAllergen.CONTAINS, AllergenScanResult.CLEAN)).isNull()
    }
}
