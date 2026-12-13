package com.zeroindex.intake.domain.training.equipment

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.training.SwapCandidate
import org.junit.Test

class EquipmentCheckTest {
    private fun owned(vararg i: EquipmentItem) = i.map { it.id }.toSet()

    // The owner: no leg machines, but a lat pulldown, plates and a barbell with a rack.
    private val mine = owned(
        EquipmentItem.LAT_PULLDOWN, EquipmentItem.BARBELL_OLYMPIC, EquipmentItem.PLATES, EquipmentItem.POWER_RACK,
        EquipmentItem.FLAT_BENCH, EquipmentItem.DUMBBELLS_ADJUSTABLE,
    )

    @Test
    fun `a leg press is missing without the machine and the note says so`() {
        assertThat(EquipmentCheck.missing("Leg press", "machine", mine)).containsExactly("Leg press")
        assertThat(EquipmentCheck.note("Leg press", "machine", mine)).isEqualTo("Needs a leg press, not in your equipment")
        assertThat(EquipmentCheck.isMissing("Leg extension", "machine", mine)).isTrue()
        assertThat(EquipmentCheck.isMissing("Seated calf raise", "machine", mine)).isTrue()
    }

    @Test
    fun `a lat pulldown is fine with the machine or with a cable stack`() {
        assertThat(EquipmentCheck.isMissing("Lat pulldown", "cable", mine)).isFalse()
        assertThat(EquipmentCheck.isMissing("Lat pulldown", "cable", owned(EquipmentItem.CABLE_STACK))).isFalse()
        assertThat(EquipmentCheck.isMissing("Lat pulldown", "machine", owned(EquipmentItem.CABLE_STACK))).isFalse()
        assertThat(EquipmentCheck.isMissing("Lat pulldown", "cable", owned(EquipmentItem.LEG_PRESS))).isTrue()
    }

    @Test
    fun `a cable stack covers cable exercises`() {
        assertThat(EquipmentCheck.isMissing("Cable fly", "cable", owned(EquipmentItem.CABLE_STACK))).isFalse()
        assertThat(EquipmentCheck.isMissing("Cable fly", "cable", mine)).isTrue()
    }

    @Test
    fun `adjustable dumbbells cover dumbbell work and a rack of any kind covers a squat`() {
        assertThat(EquipmentCheck.isMissing("Dumbbell curl", "dumbbell", owned(EquipmentItem.DUMBBELLS_ADJUSTABLE))).isFalse()
        assertThat(EquipmentCheck.isMissing("Dumbbell curl", "dumbbell", owned(EquipmentItem.DUMBBELLS_FIXED))).isFalse()
        val bar = owned(EquipmentItem.BARBELL_OLYMPIC, EquipmentItem.PLATES)
        assertThat(EquipmentCheck.isMissing("Back squat", "barbell", bar)).isTrue()
        assertThat(EquipmentCheck.isMissing("Back squat", "barbell", bar + EquipmentItem.POWER_RACK.id)).isFalse()
        assertThat(EquipmentCheck.isMissing("Back squat", "barbell", bar + EquipmentItem.SQUAT_STAND.id)).isFalse()
        assertThat(EquipmentCheck.isMissing("Deadlift", "barbell", bar)).isFalse()
    }

    @Test
    fun `bodyweight and unnamed equipment are never flagged`() {
        val nothing = emptySet<String>()
        assertThat(EquipmentCheck.isMissing("Push-up", "bodyweight", nothing)).isFalse()
        assertThat(EquipmentCheck.isMissing("Glute Ham Raise", "", nothing)).isFalse()
        assertThat(EquipmentCheck.isMissing("Roman Chair Leg Raise", "bodyweight", nothing)).isFalse()
        assertThat(EquipmentCheck.isMissing("Mystery lift", "unicycle", nothing)).isFalse()
        assertThat(EquipmentCheck.note("Push-up", "bodyweight", nothing)).isNull()
    }

    @Test
    fun `an unknown machine is not flagged even with no machines ticked`() {
        assertThat(EquipmentCheck.isMissing("Some strange machine", "machine", mine)).isFalse()
    }

    @Test
    fun `equipment counts as set only once a list is saved`() {
        assertThat(EquipmentCheck.hasBeenSet(null)).isFalse()
        assertThat(EquipmentCheck.hasBeenSet(emptySet())).isTrue()
        assertThat(EquipmentCheck.hasBeenSet(mine)).isTrue()
    }

    private fun c(id: String, name: String, muscle: String, kind: String, vararg helpers: String) =
        SwapCandidate(id, name, muscle, helpers.toList(), kind)

    @Test
    fun `the best swap for a leg press is an owned exercise for the same muscles, never one that is missing`() {
        val legPress = c("lp", "Leg press", "quads", "machine", "glutes")
        val candidates = listOf(
            legPress,
            c("hack", "Hack squat", "quads", "machine", "glutes"),
            c("ext", "Leg extension", "quads", "machine"),
            c("goblet", "Goblet squat", "quads", "dumbbell", "glutes"),
            c("curl", "Dumbbell curl", "biceps", "dumbbell"),
        )
        val kinds = setOf("barbell", "dumbbell", "cable", "bodyweight")
        val best = EquipmentCheck.bestOwnedSwap(legPress, candidates, kinds, mine)
        assertThat(best?.candidate?.id).isEqualTo("goblet")
        assertThat(best?.ownsEquipment).isTrue()
    }

    @Test
    fun `no swap when nothing owned works the same muscles and exercises already in the workout are skipped`() {
        val legPress = c("lp", "Leg press", "quads", "machine")
        val candidates = listOf(legPress, c("hack", "Hack squat", "quads", "machine"), c("goblet", "Goblet squat", "quads", "dumbbell"))
        assertThat(EquipmentCheck.bestOwnedSwap(legPress, candidates, setOf("dumbbell"), mine, excludeIds = setOf("goblet"))).isNull()
    }
}
