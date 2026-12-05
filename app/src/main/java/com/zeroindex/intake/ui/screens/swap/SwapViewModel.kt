package com.zeroindex.intake.ui.screens.swap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.AiGateway
import com.zeroindex.intake.data.ai.planb.PlanBFinder
import com.zeroindex.intake.data.ai.planb.SearchArea
import com.zeroindex.intake.data.swap.PendingSwapWarning
import com.zeroindex.intake.data.swap.PlannedMeal
import com.zeroindex.intake.data.swap.SwapEntry
import com.zeroindex.intake.data.swap.SwapLogResult
import com.zeroindex.intake.data.swap.SwapRepository
import com.zeroindex.intake.data.swap.SwapSource
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nfc.TemplateLink
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.nearby.PipelineState
import com.zeroindex.intake.domain.nearby.TravelBudget
import com.zeroindex.intake.domain.swap.NearbyMode
import com.zeroindex.intake.domain.swap.NearbyRanking
import com.zeroindex.intake.domain.swap.SwapSection
import com.zeroindex.intake.domain.swap.SwapSections
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/** The nearby search's state. It starts idle and only ever runs on a tap. */
data class NearbyState(
    val hasKey: Boolean = false,
    val hasLocation: Boolean = false,
    /** How far to look, as a travel time (Settings > Nutrition). */
    val budget: TravelBudget = TravelBudget.DEFAULT,
    /** The card's "Use AI to find menus I can't" switch. Off at every start; never remembered. */
    val useAi: Boolean = false,
    /** The menu-by-menu search: its stage and the live list of restaurants. */
    val pipeline: PipelineState = PipelineState(),
    /** The map service failed: the card offers the AI search instead, on a tap. */
    val offerAiFallback: Boolean = false,
    /** The AI-only search (zip code, or after the map failed) is running. */
    val searching: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    /** [error] came from the AI service (a missing key, a refused call), so "Open AI settings" can help. False for a lost connection or a zip code that was not found. */
    val errorIsAi: Boolean = false,
    /** When the last search finished, UTC millis, or null if there has not been one. */
    val foundAt: Long? = null,
    val costUsd: Double? = null,
    val resultCount: Int = 0,
    /** Restaurants the search found no menu for, which "Look up the rest with AI" can still try. */
    val aiPending: Int = 0,
)

data class SwapUiState(
    val loading: Boolean = true,
    val slot: MealSlot = MealSlot.LUNCH,
    val planned: PlannedMeal? = null,
    val sections: List<SwapSection> = emptyList(),
    val nearby: NearbyState = NearbyState(),
    /** A one-line refusal ("Contains sesame") after a blocked tap; cleared on the next action. */
    val notice: String? = null,
    val choosing: Boolean = false,
    val savedKeys: Set<String> = emptySet(),
    /** The standard allergen warning sheet, while it is open. Nothing is logged until "Log it anyway". */
    val pendingWarning: PendingSwapWarning? = null,
    val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
)

/** A planned meal to compare to when nothing is planned: a typical meal, so options still sort sensibly. */
private val TYPICAL_MEAL = Macros(kcal = 600.0)

@HiltViewModel
class SwapViewModel @Inject constructor(
    private val repo: SwapRepository,
    private val finder: PlanBFinder,
    private val gateway: AiGateway,
    private val settings: SettingsRepository,
    private val messages: AppMessages,
    private val clock: Clock,
    runner: com.zeroindex.intake.data.nearby.NearbySearchRunner,
) : ViewModel() {

    private val _state = MutableStateFlow(SwapUiState(zone = clock.zone()))
    val state: StateFlow<SwapUiState> = _state.asStateFlow()

    /** The length setting, so the nearby card speaks in miles for a user on inches (Q5b-14). */
    val lengthUnit: StateFlow<com.zeroindex.intake.domain.units.LengthUnit> = settings.settings.map { it.lengthUnit }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.zeroindex.intake.domain.units.LengthUnit.INCHES)

    private val foundLock = kotlinx.coroutines.sync.Mutex()

    private val host = NearbySearchHost(
        scope = viewModelScope, runner = runner, clock = clock, mode = NearbyMode.SWAP_VS_PLANNED,
        planned = { _state.value.planned?.macros },
        read = { _state.value.nearby },
        write = { f -> _state.update { it.copy(nearby = f(it.nearby)) } },
        onEntries = { entries ->
            foundLock.withLock {
                found = NearbyRanking.mergeMore(found, entries) { it.option.key }
                publish()
            }
        },
        afterRun = {},
    )

    fun setUseAi(on: Boolean) = _state.update { it.copy(nearby = it.nearby.copy(useAi = on)) }

    fun stopSearch() = host.stop()

    /** The card's "Look up the rest with AI" button: batched AI calls for the restaurants still without a menu. */
    fun lookUpRest() = host.lookUpRest()

    /** The map service failed and the person tapped "Search with AI instead". */
    fun searchWithAi() {
        _state.update { it.copy(notice = null, nearby = it.nearby.copy(searching = true, error = null, errorIsAi = false, offerAiFallback = false, status = "Finding where you are…")) }
        viewModelScope.launch {
            val area = finder.currentArea()
            if (area == null) {
                _state.update { it.copy(nearby = it.nearby.copy(searching = false, status = null, error = "Could not get a location fix. Try a zip code instead.")) }
                return@launch
            }
            run(area)
        }
    }

    private var offline: List<SwapEntry> = emptyList()
    private var found: List<SwapEntry> = emptyList()
    private var loadedFor: String? = "\u0000"

    private var planJob: kotlinx.coroutines.Job? = null

    /**
     * Reads today's planned meal and the options on this phone. The planned meal is collected live, the same way Today
     * reads it, so the sheet waits for the plan to load and then agrees with Today. Safe to call again with the same slot.
     */
    fun load(slotName: String?) {
        if (loadedFor == slotName) return
        loadedFor = slotName
        val slot = slotName?.let { n -> MealSlot.entries.firstOrNull { it.name == n } }
            ?: TemplateLink.slotFor(java.time.LocalTime.now(clock.zone()))
        _state.update { it.copy(slot = slot, loading = true) }
        planJob?.cancel()
        planJob = viewModelScope.launch {
            val budget = settings.settings.first().eatOutTravel
            _state.update { it.copy(nearby = it.nearby.copy(budget = budget)) }
            repo.observePlanned().collect { planned ->
                offline = repo.offlineEntries(planned)
                _state.update { it.copy(planned = planned, loading = false) }
                refreshPermissions()
                publish()
            }
        }
    }

    fun refreshPermissions() = _state.update {
        it.copy(nearby = it.nearby.copy(hasKey = gateway.isConfigured(), hasLocation = finder.hasLocationPermission()))
    }

    private fun publish() = _state.update { s ->
        s.copy(sections = SwapSections.group((offline + found).map { it.option }, s.planned?.macros ?: TYPICAL_MEAL))
    }

    private fun entryOf(key: String): SwapEntry? = (offline + found).firstOrNull { it.option.key == key }

    /** "Search near me": one location fix, rounded to about a kilometre, used for this search only. */
    fun searchNearby() {
        if (host.running) return
        _state.update { it.copy(notice = null, nearby = it.nearby.copy(error = null, errorIsAi = false, status = null)) }
        viewModelScope.launch {
            _state.update { it.copy(nearby = it.nearby.copy(pipeline = PipelineState(stage = com.zeroindex.intake.domain.nearby.SearchStage.LOCATING))) }
            val area = finder.currentArea()
            if (area == null) {
                _state.update { it.copy(nearby = it.nearby.copy(pipeline = PipelineState(), error = "Could not get a location fix. Try a zip code instead.")) }
                return@launch
            }
            host.start(area)
        }
    }

    fun searchPostalCode(code: String) {
        val trimmed = code.trim()
        if (trimmed.length < 3) return
        _state.update { it.copy(notice = null, nearby = it.nearby.copy(searching = true, error = null, errorIsAi = false)) }
        viewModelScope.launch { run(SearchArea.PostalCode(trimmed)) }
    }

    private suspend fun run(area: SearchArea) {
        val radius = com.zeroindex.intake.domain.nearby.TravelRadius.metersToMiles(_state.value.nearby.budget.meters.toDouble())
        _state.update { it.copy(nearby = it.nearby.copy(status = "Searching nearby menus and checking them against your allergens…")) }
        // A repeat search sends what is already shown, so it brings different options, which are added to the list.
        val shown = found.mapNotNull { (it.source as? SwapSource.Found)?.option }.map { NearbyRanking.excludeLine(it.restaurant, it.order) }
        runCatching { finder.search(area, radius, NearbyMode.SWAP_VS_PLANNED, _state.value.planned?.macros, exclude = shown) }
            .onSuccess { (options, cost) ->
                found = NearbyRanking.mergeMore(found, options.map(repo::foundEntry)) { it.option.key }
                _state.update {
                    it.copy(nearby = it.nearby.copy(searching = false, status = null, foundAt = clock.nowMillis(), costUsd = (it.nearby.costUsd ?: 0.0) + cost, resultCount = found.size))
                }
                publish()
            }
            .onFailure { e ->
                _state.update { it.copy(nearby = it.nearby.copy(searching = false, status = null, error = (e as? AiError)?.message ?: "The search failed.", errorIsAi = e is AiError)) }
            }
    }

    /** Keeps a nearby option as a saved eat-out option (works offline from then on). */
    fun saveForOffline(key: String) {
        val src = entryOf(key)?.source as? SwapSource.Found ?: return
        viewModelScope.launch {
            repo.saveForOffline(src.option)
            _state.update { it.copy(savedKeys = it.savedKeys + key) }
        }
    }

    /** "Choose anyway" on a blocked option: opens the standard warning sheet. Nothing is logged until the person confirms it. */
    fun requestOverride(key: String) {
        val entry = entryOf(key) ?: return
        viewModelScope.launch {
            val scan = repo.warningScan(entry)
            _state.update { it.copy(pendingWarning = PendingSwapWarning(key, entry.option.title, scan), notice = null) }
        }
    }

    fun cancelOverride() = _state.update { it.copy(pendingWarning = null) }

    /** "Log it anyway" on the warning sheet: logs the item with the warning kept on the entry. */
    fun confirmOverride(onDone: () -> Unit) {
        val key = _state.value.pendingWarning?.key ?: return
        _state.update { it.copy(pendingWarning = null) }
        choose(key, onDone, override = true)
    }

    /** Logs the option in place of the planned meal, then closes the sheet. A blocked option only gets this far as a confirmed override. */
    fun choose(key: String, onDone: () -> Unit, override: Boolean = false) {
        val entry = entryOf(key) ?: return
        if (_state.value.choosing) return
        _state.update { it.copy(choosing = true, notice = null) }
        viewModelScope.launch {
            when (val r = repo.choose(entry, _state.value.slot, override)) {
                is SwapLogResult.Logged -> {
                    val planned = _state.value.planned
                    messages.post(
                        AppMessage(
                            text = r.text + (planned?.let { " instead of ${it.title}" } ?: ""),
                            actionLabel = "Undo",
                            onAction = r.undo,
                        ),
                    )
                    _state.update { it.copy(choosing = false) }
                    onDone()
                }
                is SwapLogResult.NeedsWarning ->
                    _state.update { it.copy(choosing = false, pendingWarning = PendingSwapWarning(key, r.title, r.scan)) }
                is SwapLogResult.Blocked -> _state.update { it.copy(choosing = false, notice = "Not logged. ${r.reason}.") }
            }
        }
    }
}
