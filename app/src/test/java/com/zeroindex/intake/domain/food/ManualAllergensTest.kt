package com.zeroindex.intake.domain.food

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.allergen.AllergenAlias
import com.zeroindex.intake.domain.allergen.AllergenCatalog
import com.zeroindex.intake.domain.allergen.AllergenMatcher
import org.junit.Test

class ManualAllergensTest {

    @Test
    fun tagsAreStoredLikeASourcesStructuredTags() {
        assertThat(ManualAllergens.tags(setOf("dairy", "tree nuts"))).isEqualTo("en:dairy,en:tree-nuts")
        assertThat(ManualAllergens.tags(emptySet())).isEmpty()
        assertThat(ManualAllergens.tags(setOf("not an allergen"))).isEmpty()
    }

    @Test
    fun theTickedKeysReadBack() {
        assertThat(ManualAllergens.keysIn("en:dairy,en:tree-nuts")).containsExactly("dairy", "tree nuts")
        assertThat(ManualAllergens.keysIn("en:soy | soy milk, sugar")).containsExactly("soy")
        assertThat(ManualAllergens.keysIn("")).isEmpty()
    }

    @Test
    fun aTickedAllergenRaisesTheLocalWarningForAPersonWhoAvoidsIt() {
        val aliases: List<AllergenAlias> = AllergenCatalog.aliases()
        val scan = AllergenMatcher.scan(
            aliases = aliases,
            avoidedAllergens = setOf("dairy"),
            name = "Almondmilk creamer",
            brand = null,
            ingredients = null,
            structuredContains = ManualAllergens.tags(setOf("dairy")).split(','),
            structuredTraces = emptyList(),
        )
        assertThat(scan.contains).isNotEmpty()
    }

    @Test
    fun everyCatalogAllergenIsOffered() {
        assertThat(ManualAllergens.OPTIONS.map { it.key }).containsAtLeast("dairy", "egg", "peanuts", "soy", "sesame", "gluten")
        assertThat(ManualAllergens.OPTIONS).hasSize(AllergenCatalog.ALL.size)
    }
}
