package com.zeroindex.intake.domain.nearby

import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskProgress

/**
 * What the "Searching nearby restaurants…" notification says while the search runs, made from the same pipeline state the
 * screen reads. The bar is determinate only once the restaurants are known (done of all), never invented before that.
 */
object NearbyTaskText {
    const val TITLE = "Searching nearby restaurants…"

    fun update(state: PipelineState): StageUpdate = when (state.stage) {
        SearchStage.IDLE, SearchStage.LOCATING -> StageUpdate("Starting", TaskProgress.Indeterminate)
        SearchStage.FINDING -> StageUpdate("Finding restaurants on the map…", TaskProgress.Indeterminate)
        SearchStage.WORKING -> {
            val total = state.rows.size
            val done = state.rows.count { it.finished }
            StageUpdate(
                stage = "$done of $total restaurants checked · ${state.picks} ${if (state.picks == 1) "pick" else "picks"} so far",
                progress = TaskProgress.of(done.toLong(), total.toLong()),
                chip = "$done/$total",
            )
        }
        SearchStage.DONE, SearchStage.STOPPED, SearchStage.FAILED -> StageUpdate(NearbyPipeline.summary(state), TaskProgress.Indeterminate)
    }

    /** The line on the "finished" notification: the summary, with a nudge to open the results when there is something to see. */
    fun doneSummary(state: PipelineState): String {
        val line = NearbyPipeline.summary(state)
        return if (state.picks > 0) "$line. Tap to see them." else "$line. Tap to see why."
    }
}
