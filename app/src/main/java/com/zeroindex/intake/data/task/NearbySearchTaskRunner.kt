package com.zeroindex.intake.data.task

import com.zeroindex.intake.data.ai.planb.SearchArea
import com.zeroindex.intake.data.nearby.NearbyRequest
import com.zeroindex.intake.data.nearby.NearbySearchRunner
import com.zeroindex.intake.data.swap.SwapEntry
import com.zeroindex.intake.data.swap.SwapRepository
import com.zeroindex.intake.domain.nearby.NearbyPipeline
import com.zeroindex.intake.domain.nearby.NearbyPlace
import com.zeroindex.intake.domain.nearby.NearbyTaskText
import com.zeroindex.intake.domain.nearby.PipelineEvent
import com.zeroindex.intake.domain.nearby.PipelineState
import com.zeroindex.intake.domain.nearby.SearchStage
import com.zeroindex.intake.domain.nearby.TravelBudget
import com.zeroindex.intake.domain.nearby.TravelMode
import com.zeroindex.intake.domain.swap.NearbyMode
import com.zeroindex.intake.domain.swap.NearbyRanking
import com.zeroindex.intake.domain.task.StageUpdate
import com.zeroindex.intake.domain.task.TaskLink
import com.zeroindex.intake.domain.task.TaskOutcome
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Everything the nearby search has so far, for whichever screen is looking. Lives in memory for this process. */
data class NearbyRunSnapshot(
    val pipeline: PipelineState = PipelineState(),
    /** Picks and a few flagged items of every restaurant, ranked: safe ones first. */
    val found: List<SwapEntry> = emptyList(),
    /** Restaurants no menu was found for, nearest first: what "Look up the rest with AI" works on. */
    val missing: List<NearbyPlace> = emptyList(),
    val request: NearbyRequest? = null,
    val finishedAt: Long? = null,
) {
    val running: Boolean get() = pipeline.running
}

/**
 * The live result of the nearby search. The search runs as a background task ([NearbySearchTaskRunner]), so it goes on when
 * the screen is left; the screen reads this and picks the list up wherever the search has got to.
 */
@Singleton
class NearbyResults @Inject constructor(private val repo: SwapRepository) {
    private val _state = MutableStateFlow(NearbyRunSnapshot())
    val state: StateFlow<NearbyRunSnapshot> = _state.asStateFlow()
    private val lock = Mutex()

    /** A new search starts: the list found so far is kept (a repeat search adds, never duplicates). */
    fun begin(request: NearbyRequest) {
        _state.update {
            it.copy(
                pipeline = NearbyPipeline.reduce(PipelineState(), PipelineEvent.Started),
                missing = emptyList(), request = request, finishedAt = null,
            )
        }
    }

    fun onEvent(e: PipelineEvent) = _state.update { it.copy(pipeline = NearbyPipeline.reduce(it.pipeline, e)) }

    /** Each restaurant's picks join the list, ranked with everything already there, as soon as its menu is in. */
    suspend fun addEntries(entries: List<SwapEntry>) = lock.withLock {
        val merged = NearbyRanking.mergeMore(_state.value.found, entries) { it.option.key }
        val ranked = repo.healthierRank(merged)
        _state.update { it.copy(found = ranked) }
    }

    fun finish(missing: List<NearbyPlace>, at: Long) = _state.update { it.copy(missing = missing, finishedAt = at) }

    /** The person pressed Stop: what is on the list stays, and it says it was stopped. */
    fun stopped(at: Long) = _state.update {
        it.copy(pipeline = NearbyPipeline.reduce(it.pipeline, PipelineEvent.Stopped), missing = emptyList(), finishedAt = at)
    }
}

/**
 * The nearby search as a background task: an ongoing "Searching nearby restaurants…" notification with progress while it
 * runs (a live update on Android 16), and a "finished" one that opens the results. The place is read on the screen, on the
 * tap, and passed in as rounded coordinates; nothing secret is in the task's input.
 */
class NearbySearchTaskRunner @Inject constructor(
    private val search: NearbySearchRunner,
    private val results: NearbyResults,
    private val clock: com.zeroindex.intake.domain.time.Clock,
) : TaskRunner {

    override suspend fun run(taskId: String, input: TaskInput, report: (StageUpdate) -> Unit): TaskOutcome {
        val onEvent: (PipelineEvent) -> Unit = { e ->
            results.onEvent(e)
            report(NearbyTaskText.update(results.state.value.pipeline))
        }
        try {
            if (input.params[P_CONTINUE] == "1") {
                val snap = results.state.value
                val request = snap.request?.copy(useAi = true)
                    ?: return TaskOutcome.Failed("There is no earlier search to continue.", retryable = false, link = TaskLink.NEARBY)
                val out = search.continueWithAi(snap.missing, request, onEvent = onEvent, onEntries = results::addEntries)
                results.finish(out.missing, clock.nowMillis())
            } else {
                val request = requestOf(input) ?: return TaskOutcome.Failed("The search place was lost. Start it again.", link = TaskLink.NEARBY)
                results.begin(request)
                report(NearbyTaskText.update(results.state.value.pipeline))
                val out = search.run(request, onEvent = onEvent, onEntries = results::addEntries)
                results.finish(out.missing, clock.nowMillis())
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { results.stopped(clock.nowMillis()) }
            throw e
        }
        val pipeline = results.state.value.pipeline
        return if (pipeline.stage == SearchStage.FAILED) {
            TaskOutcome.Failed(pipeline.error ?: "The search failed.", link = TaskLink.NEARBY)
        } else {
            TaskOutcome.Done(NearbyTaskText.doneSummary(pipeline), TaskLink.NEARBY)
        }
    }

    private fun requestOf(input: TaskInput): NearbyRequest? {
        val lat = input.params[P_LAT]?.toDoubleOrNull() ?: return null
        val lng = input.params[P_LNG]?.toDoubleOrNull() ?: return null
        val minutes = input.params[P_MINUTES]?.toIntOrNull() ?: TravelBudget.DEFAULT.minutes
        val mode = TravelMode.fromId(input.params[P_TRAVEL])
        return NearbyRequest(
            area = SearchArea.Coordinates(lat, lng),
            budget = TravelBudget(minutes, mode),
            mode = NearbyMode.HEALTHIER,
            useAi = input.params[P_USE_AI] == "1",
            planned = null,
        )
    }

    companion object {
        const val KEY = "healthier"
        const val P_LAT = "lat"
        const val P_LNG = "lng"
        const val P_MINUTES = "minutes"
        const val P_TRAVEL = "travel"
        const val P_USE_AI = "ai"
        const val P_CONTINUE = "continue"

        fun params(request: NearbyRequest): Map<String, String> = mapOf(
            P_LAT to request.area.lat.toString(),
            P_LNG to request.area.lng.toString(),
            P_MINUTES to request.budget.minutes.toString(),
            P_TRAVEL to request.budget.mode.id,
            P_USE_AI to if (request.useAi) "1" else "0",
        )
    }
}
