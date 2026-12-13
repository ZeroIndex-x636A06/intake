package com.zeroindex.intake.domain.swap

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.allergen.AllergenMatch
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.domain.allergen.MatchField
import com.zeroindex.intake.domain.model.AllergenMatchKind
import com.zeroindex.intake.domain.nutrition.Macros
import org.junit.Test

class NearbyPicksTest {

    private fun option(
        key: String,
        allergen: SwapAllergen = SwapAllergen.CLEAR,
        reason: String? = "High protein for the calories",
        score: Double = 0.5,
        allergens: List<String> = emptyList(),
    ) = SwapOption(
        key = key, title = key, subtitle = null, kind = SwapKind.NEARBY, macros = Macros(kcal = 400.0, protein = 30.0),
        estimate = true, allergen = allergen, reason = reason, score = score, matchedAllergens = allergens,
    )

    @Test
    fun `picks are safe standout items, best first, and flagged ones never become picks`() {
        val items = listOf(
            option("contains", SwapAllergen.CONTAINS, score = 0.99, allergens = listOf("dairy")),
            option("may", SwapAllergen.MAY_CONTAIN, score = 0.95, allergens = listOf("dairy")),
            option("ok-low", score = 0.4),
            option("ok-high", score = 0.8),
            option("check", SwapAllergen.CHECK_LABEL, score = 0.6),
        )
        val sel = NearbyPicks.select(items, option = { it })
        assertThat(sel.picks.map { it.key }).containsExactly("ok-high", "check", "ok-low").inOrder()
        assertThat(sel.flagged.map { it.key }).containsExactly("contains", "may").inOrder()
        assertThat(sel.flaggedTotal).isEqualTo(2)
        assertThat(sel.itemsRead).isEqualTo(5)
    }

    @Test
    fun `a safe item that stands out for nothing is counted, not shown as a pick`() {
        val items = listOf(option("plain", reason = null), option("star"), option("hit", SwapAllergen.CONTAINS))
        val sel = NearbyPicks.select(items, option = { it })
        assertThat(sel.picks.map { it.key }).containsExactly("star")
        assertThat(sel.safeOther).isEqualTo(1)
        assertThat(sel.flaggedTotal).isEqualTo(1)
    }

    @Test
    fun `when everything contains the allergen there are no picks and the counts say so`() {
        val items = (1..40).map { option("i$it", SwapAllergen.CONTAINS, allergens = listOf("dairy", "Dairy")) }
        val sel = NearbyPicks.select(items, option = { it })
        assertThat(sel.picks).isEmpty()
        assertThat(sel.flaggedTotal).isEqualTo(40)
        assertThat(sel.safeOther).isEqualTo(0)
        assertThat(sel.flagged).hasSize(NearbyPicks.MAX_FLAGGED)
        assertThat(sel.flaggedAllergens).containsExactly("dairy")
    }

    @Test
    fun `at most five picks per restaurant`() {
        val sel = NearbyPicks.select((1..9).map { option("i$it", score = it / 10.0) }, option = { it })
        assertThat(sel.picks).hasSize(NearbyPicks.MAX_PICKS)
        assertThat(sel.picks.first().key).isEqualTo("i9")
    }

    @Test
    fun `the ordering puts every flagged option after every safe one`() {
        val ordered = NearbyRanking.orderHealthier(
            listOf(
                option("may", SwapAllergen.MAY_CONTAIN, score = 0.99),
                option("safe", score = 0.1),
                option("contains", SwapAllergen.CONTAINS, score = 0.98),
            ),
        )
        assertThat(ordered.map { it.key }).containsExactly("safe", "may", "contains").inOrder()
    }

    @Test
    fun `split keeps order and separates flagged from safe`() {
        val (safe, flagged) = NearbyPicks.split(
            listOf(option("a"), option("b", SwapAllergen.MAY_CONTAIN), option("c", SwapAllergen.CHECK_LABEL), option("d", SwapAllergen.CONTAINS)),
        ) { it }
        assertThat(safe.map { it.key }).containsExactly("a", "c").inOrder()
        assertThat(flagged.map { it.key }).containsExactly("b", "d").inOrder()
    }

    // ---- saved options only where they are actually nearby ----

    private data class Saved(val venue: String)

    @Test
    fun `a saved option shows only when its restaurant is among the nearby ones`() {
        val saved = listOf(Saved("Hardee's"), Saved("Chipotle"), Saved("Pizza Hut"))
        val nearby = listOf("Hardee's Restaurant", "McDonald's", "Pizza Hut")
        assertThat(NearbyPicks.savedNearby(saved, { it.venue }, nearby).map { it.venue }).containsExactly("Hardee's", "Pizza Hut").inOrder()
    }

    @Test
    fun `with no search yet nothing is nearby, and a blank restaurant never matches`() {
        val saved = listOf(Saved("Hardee's"), Saved(""))
        assertThat(NearbyPicks.savedNearby(saved, { it.venue }, emptyList())).isEmpty()
        assertThat(NearbyPicks.savedNearby(saved, { it.venue }, listOf("", "Hardee's"))).containsExactly(Saved("Hardee's"))
    }

    @Test
    fun `names are compared ignoring case, accents and punctuation`() {
        val saved = listOf(Saved("CAFE du monde"), Saved("Joe's Diner"))
        val nearby = listOf("Café du Monde", "Joes Diner")
        assertThat(NearbyPicks.savedNearby(saved, { it.venue }, nearby)).hasSize(2)
    }

    @Suppress("unused")
    private fun scan(kind: AllergenMatchKind) =
        AllergenScanResult(listOf(AllergenMatch("dairy", "milk", MatchField.INGREDIENTS, kind, "n")))
}
