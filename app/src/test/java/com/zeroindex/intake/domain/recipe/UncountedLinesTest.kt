package com.zeroindex.intake.domain.recipe

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UncountedLinesTest {
    @Test fun linesWithoutGramsAndMacrosAreMarkedWhenOthersCount() {
        assertThat(UncountedLines.indexes(listOf(true, false, true))).containsExactly(1)
    }

    @Test fun aRecipeWithNothingCountedMarksNothing() {
        assertThat(UncountedLines.indexes(listOf(false, false))).isEmpty()
        assertThat(UncountedLines.indexes(emptyList())).isEmpty()
    }

    @Test fun everyCountedLineMarksNothing() {
        assertThat(UncountedLines.indexes(listOf(true, true))).isEmpty()
    }

    @Test fun noteNamesTheLinesAndDoesNotPromiseAnEstimate() {
        val note = UncountedLines.note(listOf("10 g Spice"))
        assertThat(note).contains("10 g Spice")
        assertThat(note).doesNotContain("estimate")
    }
}
