package com.zeroindex.intake.domain.nearby

import com.google.common.truth.Truth.assertThat
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.TaskNotificationText
import com.zeroindex.intake.domain.task.TaskProgress
import com.zeroindex.intake.domain.task.TaskState
import org.junit.Test

class NearbySummaryWordingTest {

    private fun row(i: Int) = RestaurantRow("r$i", "R$i", i * 100.0)

    private fun finished(menuEvents: List<PipelineEvent>, n: Int = menuEvents.size, extra: List<PipelineEvent> = emptyList()): PipelineState {
        var s = NearbyPipeline.reduce(PipelineState(), PipelineEvent.Started)
        s = NearbyPipeline.reduce(s, PipelineEvent.Located)
        s = NearbyPipeline.reduce(s, PipelineEvent.Restaurants((1..n).map(::row)))
        (menuEvents + extra).forEach { s = NearbyPipeline.reduce(s, it) }
        return s
    }

    private fun allFlagged(i: Int, items: Int) =
        PipelineEvent.Menu("r$i", MenuOrigin.CHAIN, picks = 0, items = items, flagged = items, flaggedAllergens = listOf("dairy"))

    @Test
    fun `nine menus all containing dairy say that, and the numbers add up`() {
        val s = finished((1..9).map { allFlagged(it, items = 5) })
        assertThat(s.stage).isEqualTo(SearchStage.DONE)
        assertThat(NearbyPipeline.summary(s))
            .isEqualTo("9 restaurants checked · 9 with a menu · 0 picks · 45 items contain milk or dairy")
        val box = NearbyPipeline.emptyReason(s)!!
        assertThat(box.title).isEqualTo("No safe picks nearby")
        assertThat(box.body).startsWith("All 45 items found at the 9 restaurants with a menu contain or may contain milk or dairy.")
        // The contradiction from before: it must never blame a missing menu when every restaurant had one.
        assertThat(box.body).doesNotContain("no menu")
        assertThat(box.body).doesNotContain("without AI")
        assertThat(s.rows[0].statusText).isEqualTo("all 5 items contain milk or dairy")
    }

    @Test
    fun `restaurants without a menu are named only when there are some`() {
        val s = finished(listOf(allFlagged(1, 4), PipelineEvent.NoMenu("r2", null)))
        val box = NearbyPipeline.emptyReason(s)!!
        assertThat(box.body).contains("All 4 items found at the 1 restaurant with a menu")
        assertThat(box.body).endsWith("1 of 2 had no menu that could be read without AI.")
    }

    @Test
    fun `no menu anywhere blames the menus, and only then`() {
        val s = finished(listOf(PipelineEvent.NoMenu("r1", null), PipelineEvent.NoMenu("r2", null)))
        val box = NearbyPipeline.emptyReason(s)!!
        assertThat(box.title).isEqualTo("No menus found")
        assertThat(box.body).startsWith("None of the 2 restaurants had a menu that could be read without AI.")
    }

    @Test
    fun `safe items that do not stand out are not blamed on the allergen`() {
        val s = finished(listOf(PipelineEvent.Menu("r1", MenuOrigin.CHAIN, 0, items = 6, safeOther = 6)))
        val box = NearbyPipeline.emptyReason(s)!!
        assertThat(box.title).isEqualTo("Nothing stood out as healthier")
        assertThat(box.body).startsWith("6 safe items were found")
        assertThat(s.rows[0].statusText).isEqualTo("menu read, nothing stood out as healthier")
    }

    @Test
    fun `a mix says both counts`() {
        val s = finished(listOf(PipelineEvent.Menu("r1", MenuOrigin.CHAIN, 0, items = 7, flagged = 3, safeOther = 4, flaggedAllergens = listOf("dairy", "egg"))))
        val box = NearbyPipeline.emptyReason(s)!!
        assertThat(box.body).startsWith("3 items contain or may contain milk or dairy and egg, and the 4 safe items did not stand out")
    }

    @Test
    fun `there is no empty box when there are picks, or while it is still running`() {
        val withPick = finished(listOf(PipelineEvent.Menu("r1", MenuOrigin.CHAIN, 2, items = 8, flagged = 3, safeOther = 3)))
        assertThat(NearbyPipeline.emptyReason(withPick)).isNull()
        assertThat(NearbyPipeline.summary(withPick)).isEqualTo("1 restaurants checked · 1 with a menu · 2 picks · 3 items contain your allergens")
        val running = NearbyPipeline.reduce(PipelineState(), PipelineEvent.Restaurants(listOf(row(1), row(2))))
        assertThat(NearbyPipeline.emptyReason(running)).isNull()
    }

    @Test
    fun `the place names include restaurants beyond the looked-up rows`() {
        val s = NearbyPipeline.reduce(PipelineState(), PipelineEvent.Restaurants(listOf(row(1)), placeNames = listOf("Hardee's", "R1", "Krystal")))
        assertThat(s.placeNames).containsExactly("Hardee's", "R1", "Krystal")
    }

    // ---- the background notification ----

    @Test
    fun `the notification shows restaurants checked as determinate progress`() {
        var s = NearbyPipeline.reduce(PipelineState(), PipelineEvent.Started)
        assertThat(NearbyTaskText.update(s).progress).isEqualTo(TaskProgress.Indeterminate)
        s = NearbyPipeline.reduce(s, PipelineEvent.Located)
        assertThat(NearbyTaskText.update(s).stage).isEqualTo("Finding restaurants on the map…")
        s = NearbyPipeline.reduce(s, PipelineEvent.Restaurants((1..4).map(::row)))
        s = NearbyPipeline.reduce(s, PipelineEvent.Menu("r1", MenuOrigin.CHAIN, 2))
        val u = NearbyTaskText.update(s)
        assertThat(u.stage).isEqualTo("1 of 4 restaurants checked · 2 picks so far")
        assertThat(u.progress).isEqualTo(TaskProgress.Determinate(1, 4))
        assertThat(u.chip).isEqualTo("1/4")
    }

    @Test
    fun `the task is titled while running and says finished when done, and opens the eating out screen`() {
        val running = BackgroundTask("t", TaskKind.NEARBY_SEARCH, "healthier", NearbyTaskText.TITLE, stage = "Starting", state = TaskState.RUNNING)
        assertThat(TaskNotificationText.running(running).title).isEqualTo("Searching nearby restaurants…")
        assertThat(TaskNotificationText.running(running).ongoing).isTrue()
        val done = running.copy(state = TaskState.DONE, summary = "9 restaurants checked · 9 with a menu · 3 picks. Tap to see them.")
        assertThat(TaskNotificationText.done(done).title).isEqualTo("Nearby search finished")
        assertThat(TaskNotificationText.done(done).ongoing).isFalse()
        assertThat(TaskLink.parse(TaskLink.forRunning(TaskKind.NEARBY_SEARCH, "healthier"))).isEqualTo(TaskLink.Destination.Nearby)
        assertThat(TaskKind.NEARBY_SEARCH.resumable).isFalse()
        assertThat(NearbyTaskText.doneSummary(finished(listOf(PipelineEvent.Menu("r1", MenuOrigin.CHAIN, 2))))).endsWith("Tap to see them.")
    }
}
