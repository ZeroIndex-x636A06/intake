package com.zeroindex.intake.domain.nearby

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ZipLookupTest {
    @Test fun offlineIsNoConnectionNotNotFound() {
        val o = ZipLookup.outcome(online = false, replied = false, placeCount = 0)
        assertThat(o).isEqualTo(ZipLookupOutcome.NO_CONNECTION)
        assertThat(ZipLookup.message(o)).startsWith("No connection")
        assertThat(ZipLookup.message(o)).doesNotContain("Could not find")
    }

    @Test fun requestThatNeverRepliedIsNoConnection() {
        assertThat(ZipLookup.outcome(online = true, replied = false, placeCount = 0)).isEqualTo(ZipLookupOutcome.NO_CONNECTION)
    }

    @Test fun emptyReplyIsNotFound() {
        val o = ZipLookup.outcome(online = true, replied = true, placeCount = 0)
        assertThat(o).isEqualTo(ZipLookupOutcome.NOT_FOUND)
        assertThat(ZipLookup.message(o)).startsWith("Could not find that zip code")
    }

    @Test fun placeIsFoundWithNoMessage() {
        val o = ZipLookup.outcome(online = true, replied = true, placeCount = 1)
        assertThat(o).isEqualTo(ZipLookupOutcome.FOUND)
        assertThat(ZipLookup.message(o)).isNull()
    }

    @Test
    fun `the saved options note is said once`() {
        val offline = ZipLookup.message(ZipLookupOutcome.NO_CONNECTION)!!
        assertThat(ZipLookup.withSavedNote(offline).split("Saved options still work.").size - 1).isEqualTo(1)
        assertThat(ZipLookup.withSavedNote("Could not get a location fix.")).isEqualTo("Could not get a location fix. Saved options still work.")
    }
}
