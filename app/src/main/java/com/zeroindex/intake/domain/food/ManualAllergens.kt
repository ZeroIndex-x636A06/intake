package com.zeroindex.intake.domain.food

import com.zeroindex.intake.domain.allergen.AllergenCatalog

/**
 * Allergens ticked by hand on a food or drink the person creates (a creamer that is in no database). They are stored the way a
 * source's structured allergen tags are ("en:dairy"), so the same local engine reads them as it reads Open Food Facts tags and an
 * entry that matches the person's profile is warned about before it is saved. Ticking is only ever a way to raise a warning:
 * nothing here, and no unticked box, clears one (docs/ALLERGENS.md). Pure.
 */
object ManualAllergens {

    /** The choices, in the catalog's order: the stored key and the words the person reads. */
    data class Option(val key: String, val label: String)

    val OPTIONS: List<Option> = AllergenCatalog.ALL.map { Option(it.key, it.displayName) }

    /** The structured tags for the ticked keys ("dairy", "tree nuts" give "en:dairy,en:tree-nuts"); unknown keys are dropped. */
    fun tags(keys: Collection<String>): String =
        OPTIONS.filter { it.key in keys }.joinToString(",") { "en:" + it.key.replace(' ', '-') }

    /** The ticked keys read back from stored allergen text, so an edit shows what was ticked. */
    fun keysIn(storedTags: String): Set<String> {
        val bare = storedTags.substringBefore(" | ").split(',').map { it.trim().substringAfterLast(':').replace('-', ' ') }
        return OPTIONS.map { it.key }.filter { it in bare }.toSet()
    }
}
