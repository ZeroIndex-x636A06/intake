package com.zeroindex.intake.domain.allergen

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.allergen.AllergenBadgeVisibility.Badge
import org.junit.Test

class AllergenBadgeVisibilityTest {

    @Test
    fun `with nothing avoided the reassurance and label badges are hidden`() {
        listOf(Badge.CLEAR, Badge.CLEAR_NEEDS_LABEL, Badge.CHECK_LABEL, Badge.CHECKING).forEach {
            assertThat(AllergenBadgeVisibility.show(it, profileEmpty = true)).isFalse()
        }
        assertThat(AllergenBadgeVisibility.showCheckNote(profileEmpty = true)).isFalse()
    }

    @Test
    fun `with anything avoided every badge shows as before`() {
        Badge.entries.forEach { assertThat(AllergenBadgeVisibility.show(it, profileEmpty = false)).isTrue() }
        assertThat(AllergenBadgeVisibility.showCheckNote(profileEmpty = false)).isTrue()
    }

    @Test
    fun `a real warning is never hidden`() {
        assertThat(AllergenBadgeVisibility.show(Badge.CONTAINS, profileEmpty = true)).isTrue()
        assertThat(AllergenBadgeVisibility.show(Badge.MAY_CONTAIN, profileEmpty = true)).isTrue()
    }
}
