package com.zeroindex.intake.domain.allergen

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TagDisplayTest {
    @Test fun `language prefixes are dropped`() {
        assertThat(TagDisplay.clean("en:milk")).isEqualTo("milk")
        assertThat(TagDisplay.clean("Espresso, en:milk, fr:lait-de-vache")).isEqualTo("Espresso, milk, lait de vache")
        assertThat(TagDisplay.clean("en:tree-nuts,en:soybeans")).isEqualTo("tree nuts,soybeans")
    }

    @Test fun `ordinary text is untouched`() {
        assertThat(TagDisplay.clean("Whole milk, sugar. Ratio 3:1 at 10:30")).isEqualTo("Whole milk, sugar. Ratio 3:1 at 10:30")
        assertThat(TagDisplay.clean("Contains: milk")).isEqualTo("Contains: milk")
    }
}
