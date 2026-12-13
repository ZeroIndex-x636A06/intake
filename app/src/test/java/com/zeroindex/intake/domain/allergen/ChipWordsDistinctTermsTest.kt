package com.zeroindex.intake.domain.allergen

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ChipWordsDistinctTermsTest {

    @Test
    fun `a term inside a longer matched term is not listed twice`() {
        // Q24-6: "Contains milk and whole milk".
        assertThat(ChipWords.distinctTerms(listOf("milk", "whole milk"))).containsExactly("whole milk")
        assertThat(ChipWords.distinctTerms(listOf("whole milk", "Milk"))).containsExactly("whole milk")
    }

    @Test
    fun `different words stay`() {
        assertThat(ChipWords.distinctTerms(listOf("milk", "whey protein"))).containsExactly("milk", "whey protein").inOrder()
        assertThat(ChipWords.distinctTerms(listOf("butter", "buttermilk"))).containsExactly("butter", "buttermilk").inOrder()
    }

    @Test
    fun `duplicates and blanks go`() {
        assertThat(ChipWords.distinctTerms(listOf("milk", "Milk", " ", "cheese"))).containsExactly("milk", "cheese").inOrder()
    }
}
