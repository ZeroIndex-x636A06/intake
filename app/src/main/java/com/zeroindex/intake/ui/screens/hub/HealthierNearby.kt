package com.zeroindex.intake.ui.screens.hub

import com.zeroindex.intake.ui.components.rememberIs24Hour
import com.zeroindex.intake.domain.time.ClockLabel
import com.zeroindex.intake.ui.theme.IntakeIcons
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.AiGateway
import com.zeroindex.intake.data.ai.planb.PlanBFinder
import com.zeroindex.intake.data.ai.planb.SearchArea
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.data.weather.WeatherRepository
import com.zeroindex.intake.data.swap.SwapEntry
import com.zeroindex.intake.data.swap.SwapLogResult
import com.zeroindex.intake.data.swap.SwapRepository
import com.zeroindex.intake.data.swap.SwapSource
import com.zeroindex.intake.domain.nfc.TemplateLink
import com.zeroindex.intake.data.swap.PendingSwapWarning
import com.zeroindex.intake.domain.nearby.PipelineState
import com.zeroindex.intake.domain.nearby.SearchStage
import com.zeroindex.intake.domain.nearby.TravelRadius
import com.zeroindex.intake.domain.swap.NearbyMode
import com.zeroindex.intake.domain.swap.NearbyPicks
import com.zeroindex.intake.domain.swap.NearbyRanking
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.SandNote
import com.zeroindex.intake.ui.components.SectionLine
import com.zeroindex.intake.ui.screens.swap.NearbyCard
import com.zeroindex.intake.ui.screens.swap.NearbyState
import com.zeroindex.intake.ui.screens.swap.OptionCard
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.format.DateTimeFormatter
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

data class HealthierUiState(
    /** False until the person taps "Find healthier options nearby". Nothing is read or sent before that. */
    val open: Boolean = false,
    val loading: Boolean = false,
    /** Saved eat-out options and imported menus, healthiest first. No network. */
    val local: List<SwapEntry> = emptyList(),
    /** The AI nearby search's results, healthiest first. Empty until the person taps Search. */
    val found: List<SwapEntry> = emptyList(),
    val nearby: NearbyState = NearbyState(),
    val notice: String? = null,
    val savedKeys: Set<String> = emptySet(),
    val choosing: Boolean = false,
    val pendingWarning: PendingSwapWarning? = null,
    val zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
)

/**
 * Eating out > "Find healthier options nearby": the finder in [NearbyMode.HEALTHIER]. With no planned meal to compare
 * with, options are ranked by how healthy they are for what is left today. The restaurant menus already imported come
 * first (on this phone, no AI); the AI nearby search runs only on a tap on its own Search button. Every option goes
 * through the local allergen engine; a "contains" option is shown disabled with its reason.
 */
@HiltViewModel
class HealthierNearbyViewModel @Inject constructor(
    private val repo: SwapRepository,
    private val finder: PlanBFinder,
    private val gateway: AiGateway,
    /** Its keyless place lookup turns a typed zip code into a point for the free map search. */
    private val weather: WeatherRepository,
    private val settings: SettingsRepository,
    private val messages: AppMessages,
    private val clock: Clock,
    private val tasks: com.zeroindex.intake.data.task.BackgroundTaskManager,
    private val results: com.zeroindex.intake.data.task.NearbyResults,
) : ViewModel() {

    private val _state = MutableStateFlow(HealthierUiState(zone = clock.zone()))
    val state: StateFlow<HealthierUiState> = _state.asStateFlow()

    /** The length setting, so the nearby card speaks in miles for a user on inches (Q5b-14). */
    val lengthUnit: StateFlow<com.zeroindex.intake.domain.units.LengthUnit> = settings.settings.map { it.lengthUnit }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.zeroindex.intake.domain.units.LengthUnit.INCHES)

    /** The search runs as a background task (notification, survives leaving the screen); this screen only reads its results. */
    private var currentTask: com.zeroindex.intake.domain.task.BackgroundTask? = null

    init {
        viewModelScope.launch { results.state.collect { applySnapshot(it) } }
        viewModelScope.launch {
            tasks.observe(com.zeroindex.intake.domain.task.TaskKind.NEARBY_SEARCH, com.zeroindex.intake.data.task.NearbySearchTaskRunner.KEY).collect { currentTask = it }
        }
    }

    /** Takes what the search has so far. A search that is already running or finished when the screen opens opens the block too. */
    private fun applySnapshot(s: com.zeroindex.intake.data.task.NearbyRunSnapshot) {
        val p = s.pipeline
        if (p.stage != SearchStage.IDLE && !_state.value.open) open()
        _state.update { st ->
            if (p.stage == SearchStage.IDLE) {
                st.copy(found = s.found)
            } else {
                st.copy(
                    found = s.found,
                    nearby = st.nearby.copy(
                        pipeline = p,
                        foundAt = s.finishedAt,
                        resultCount = p.picks,
                        costUsd = p.costUsd,
                        aiPending = if (p.stage == SearchStage.DONE) s.missing.size else 0,
                        offerAiFallback = p.stage == SearchStage.FAILED && st.nearby.hasKey,
                        error = if (p.stage == SearchStage.FAILED) p.error else st.nearby.error,
                    ),
                )
            }
        }
    }

    private fun startTask(request: com.zeroindex.intake.data.nearby.NearbyRequest) {
        results.begin(request)
        tasks.start(
            com.zeroindex.intake.domain.task.TaskKind.NEARBY_SEARCH,
            com.zeroindex.intake.data.task.NearbySearchTaskRunner.KEY,
            com.zeroindex.intake.domain.nearby.NearbyTaskText.TITLE,
            com.zeroindex.intake.data.task.NearbySearchTaskRunner.params(request),
            replace = true,
        )
    }

    private fun startSearch(area: SearchArea.Coordinates) {
        if (results.state.value.running) return
        val now = _state.value.nearby
        startTask(com.zeroindex.intake.data.nearby.NearbyRequest(area, now.budget, NearbyMode.HEALTHIER, now.useAi && now.hasKey, null))
    }

    fun setUseAi(on: Boolean) = _state.update { it.copy(nearby = it.nearby.copy(useAi = on)) }

    fun stopSearch() {
        currentTask?.takeIf { it.isRunning }?.let { tasks.cancel(it.id) }
        results.stopped(clock.nowMillis())
    }

    /** The card's "Look up the rest with AI" button: batched AI calls for the restaurants still without a menu. Only runs from a tap. */
    fun lookUpRest() {
        val snap = results.state.value
        val request = snap.request ?: return
        if (snap.running || snap.missing.isEmpty() || !_state.value.nearby.hasKey) return
        results.onEvent(com.zeroindex.intake.domain.nearby.PipelineEvent.Resume(snap.missing.map { it.osmId }.toSet(), com.zeroindex.intake.data.nearby.NearbySearchRunner.AI_WAITING))
        tasks.start(
            com.zeroindex.intake.domain.task.TaskKind.NEARBY_SEARCH,
            com.zeroindex.intake.data.task.NearbySearchTaskRunner.KEY,
            com.zeroindex.intake.domain.nearby.NearbyTaskText.TITLE,
            com.zeroindex.intake.data.task.NearbySearchTaskRunner.params(request.copy(useAi = true)) + (com.zeroindex.intake.data.task.NearbySearchTaskRunner.P_CONTINUE to "1"),
            replace = true,
        )
    }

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

    /** The button: shows the healthier options from imported menus and saved options. Offline; no AI. */
    fun open() {
        if (_state.value.open) return
        _state.update { it.copy(open = true, loading = true, notice = null) }
        viewModelScope.launch {
            val budget = settings.settings.first().eatOutTravel
            val local = repo.healthierOffline()
            _state.update { it.copy(local = local, loading = false, nearby = it.nearby.copy(budget = budget)) }
            refreshPermissions()
        }
    }

    fun refreshPermissions() = _state.update {
        it.copy(nearby = it.nearby.copy(hasKey = gateway.isConfigured(), hasLocation = finder.hasLocationPermission()))
    }

    /** One location fix, rounded to about a kilometre, used for this search only. */
    fun searchNearby() {
        if (results.state.value.running) return
        _state.update { it.copy(notice = null, nearby = it.nearby.copy(error = null, errorIsAi = false, status = null)) }
        viewModelScope.launch {
            _state.update { it.copy(nearby = it.nearby.copy(pipeline = PipelineState(stage = SearchStage.LOCATING))) }
            val area = finder.currentArea()
            if (area == null) {
                _state.update { it.copy(nearby = it.nearby.copy(pipeline = PipelineState(), error = "Could not get a location fix. Try a zip code instead.")) }
                return@launch
            }
            startSearch(area)
        }
    }

    /**
     * "Use a zip code instead": the typed zip code is looked up with the keyless place search (the same service the water
     * card uses), then the free map search runs from that point, with no AI. Only the zip code is sent, once, on the tap.
     */
    fun searchPostalCode(code: String) {
        val trimmed = code.trim()
        if (trimmed.length < 3 || results.state.value.running) return
        _state.update { it.copy(notice = null, nearby = it.nearby.copy(searching = true, status = "Looking up that zip code…", error = null, errorIsAi = false)) }
        viewModelScope.launch {
            val (outcome, places) = weather.geocodeWithOutcome(trimmed)
            val place = places.firstOrNull()
            if (place == null) {
                val message = com.zeroindex.intake.domain.nearby.ZipLookup.message(outcome)
                    ?: com.zeroindex.intake.domain.nearby.ZipLookup.message(com.zeroindex.intake.domain.nearby.ZipLookupOutcome.NOT_FOUND)
                _state.update { it.copy(nearby = it.nearby.copy(searching = false, status = null, error = message)) }
                return@launch
            }
            _state.update { it.copy(nearby = it.nearby.copy(searching = false, status = null)) }
            startSearch(SearchArea.Coordinates(place.lat, place.lon))
        }
    }

    private suspend fun run(area: SearchArea) {
        val radius = TravelRadius.metersToMiles(_state.value.nearby.budget.meters.toDouble())
        _state.update { it.copy(nearby = it.nearby.copy(status = "Searching nearby menus for healthier orders and checking your allergens…")) }
        val shown = _state.value.found.mapNotNull { (it.source as? SwapSource.Found)?.option }.map { NearbyRanking.excludeLine(it.restaurant, it.order) }
        runCatching { finder.search(area, radius, NearbyMode.HEALTHIER, planned = null, exclude = shown) }
            .onSuccess { (options, cost) ->
                results.addEntries(repo.healthierFound(options))
                val ranked = results.state.value.found
                _state.update {
                    it.copy(
                        found = ranked,
                        nearby = it.nearby.copy(searching = false, status = null, foundAt = clock.nowMillis(), costUsd = (it.nearby.costUsd ?: 0.0) + cost, resultCount = ranked.count { e -> !NearbyPicks.isFlagged(e.option) }),
                    )
                }
            }
            .onFailure { e ->
                _state.update { it.copy(nearby = it.nearby.copy(searching = false, status = null, error = (e as? AiError)?.message ?: "The search failed.", errorIsAi = e is AiError)) }
            }
    }

    private fun entryOf(key: String): SwapEntry? = (_state.value.local + _state.value.found).firstOrNull { it.option.key == key }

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

    fun confirmOverride() {
        val key = _state.value.pendingWarning?.key ?: return
        _state.update { it.copy(pendingWarning = null) }
        log(key, override = true)
    }

    /** Logs the option to the meal slot for this time of day. A blocked option only gets this far as a confirmed override. */
    fun log(key: String, override: Boolean = false) {
        val entry = entryOf(key) ?: return
        if (_state.value.choosing) return
        _state.update { it.copy(choosing = true, notice = null) }
        viewModelScope.launch {
            when (val r = repo.choose(entry, TemplateLink.slotFor(java.time.LocalTime.now(clock.zone())), override)) {
                is SwapLogResult.Logged -> {
                    messages.post(AppMessage(text = r.text, actionLabel = "Undo", onAction = r.undo))
                    _state.update { it.copy(choosing = false) }
                }
                is SwapLogResult.NeedsWarning ->
                    _state.update { it.copy(choosing = false, pendingWarning = PendingSwapWarning(key, r.title, r.scan)) }
                is SwapLogResult.Blocked -> _state.update { it.copy(choosing = false, notice = "Not logged. ${r.reason}.") }
            }
        }
    }
}

/** The "Find healthier options nearby" block of the Eating out screen, as items of its list. */
@Composable
fun rememberHealthierBlock(
    onOpenAiSettings: () -> Unit,
    onOpenRadiusSetting: () -> Unit,
    viewModel: HealthierNearbyViewModel = hiltViewModel(),
): LazyListScope.() -> Unit {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var locationDenied by remember { mutableStateOf(false) }
    var flaggedOpen by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.refreshPermissions()
        locationDenied = !granted
        if (granted) viewModel.searchNearby()
    }
    state.pendingWarning?.let { p ->
        com.zeroindex.intake.ui.allergen.AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(),
            foodName = p.title, scan = p.scan,
            onDismiss = viewModel::cancelOverride, onLogAnyway = viewModel::confirmOverride,
        )
    }
    val is24 = rememberIs24Hour()
    return {
        item(key = "healthier-head") { SectionLine("Healthier options", note = "your menus first, AI only on tap") }
        if (!state.open) {
            item(key = "healthier-button") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = viewModel::open,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Icon(com.zeroindex.intake.ui.theme.IntakeIcons.MapPin, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                        Text("Find healthier options nearby")
                    }
                    Text(
                        "Ranks the restaurant menus you imported by protein for the calories, fibre, and less saturated fat, sugar and salt, for what is left today. Your allergens are checked on this phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            state.notice?.let { n -> item(key = "healthier-notice") { SandNote(n) } }
            // The nearby card sits above the menu list, so the list filling in below it never moves the card under a tap.
            item(key = "healthier-nearby-card") {
                NearbyCard(
                    nearby = state.nearby,
                    lengthUnit = viewModel.lengthUnit.collectAsStateWithLifecycle().value,
                    title = "Find healthier options nearby",
                    blurb = " Healthier orders on the menus near you, by protein for the calories, fibre, saturated fat, sugar and salt.",
                    foundTime = state.nearby.foundAt?.let { ClockLabel.fromMillis(it, state.zone, is24) },
                    locationDenied = locationDenied,
                    onUseLocation = {
                        if (state.nearby.hasLocation) viewModel.searchNearby() else launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    onPostalCode = viewModel::searchPostalCode,
                    zipAvailable = true,
                    zipIsFree = true,
                    onToggleAi = viewModel::setUseAi,
                    onStop = viewModel::stopSearch,
                    onLookUpRest = viewModel::lookUpRest,
                    onSearchWithAi = viewModel::searchWithAi,
                    onOpenAiSettings = onOpenAiSettings,
                    onOpenRadiusSetting = onOpenRadiusSetting,
                )
            }
            // Saved options and imported menus show here only for a restaurant that is actually in range: the map search tells
            // which ones those are. Before a search nothing is known to be nearby, so nothing is listed.
            val searched = state.nearby.pipeline.placeNames.isNotEmpty() || state.found.isNotEmpty()
            val nearbyNames = state.nearby.pipeline.placeNames + state.found.mapNotNull { (it.source as? SwapSource.Found)?.option?.restaurant }
            val (localSafe, localFlagged) = NearbyPicks.split(
                NearbyPicks.savedNearby(state.local, ::restaurantOf, nearbyNames),
            ) { it.option }
            val (foundSafe, foundFlagged) = NearbyPicks.split(state.found) { it.option }
            val flaggedAll = localFlagged + foundFlagged
            if (state.loading) {
                item(key = "healthier-loading") { Text("Reading your menus…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            } else if (!searched) {
                item(key = "healthier-empty") {
                    EmptyState(
                        title = "Search to see options near you",
                        body = "Your saved options and imported menus show here for the restaurants that are within reach of where you are. Use the search above.",
                    )
                }
            } else if (localSafe.isNotEmpty()) {
                item(key = "healthier-local-head") { Text("Your saved options nearby", style = MaterialTheme.typography.titleMedium) }
                items(localSafe, key = { "hl-" + it.option.key }) { e ->
                    OptionCard(
                        e.option, planned = null, choosing = state.choosing, saved = e.option.key in state.savedKeys, saveable = false,
                        onChoose = { viewModel.log(e.option.key) }, onSave = {}, chooseLabel = "Log",
                        onOverride = { viewModel.requestOverride(e.option.key) },
                    )
                }
            }
            if (foundSafe.isNotEmpty()) {
                item(key = "healthier-found-head") { Text("Found nearby", style = MaterialTheme.typography.titleMedium) }
                items(foundSafe, key = { "hf-" + it.option.key }) { e ->
                    OptionCard(
                        e.option, planned = null, choosing = state.choosing, saved = e.option.key in state.savedKeys, saveable = true,
                        onChoose = { viewModel.log(e.option.key) }, onSave = { viewModel.saveForOffline(e.option.key) }, chooseLabel = "Log",
                        onOverride = { viewModel.requestOverride(e.option.key) },
                    )
                }
            }
            if (flaggedAll.isNotEmpty()) {
                item(key = "healthier-flagged-head") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Contains your allergens", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${flaggedAll.size} ${if (flaggedAll.size == 1) "item" else "items"} shown. Not picks: you can still choose one after a warning, and the warning stays on the entry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { flaggedOpen = !flaggedOpen }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (flaggedOpen) "Hide these items" else "Show these items")
                        }
                    }
                }
                if (flaggedOpen) {
                    items(flaggedAll, key = { "hx-" + it.option.key }) { e ->
                        OptionCard(
                            e.option, planned = null, choosing = state.choosing, saved = e.option.key in state.savedKeys, saveable = false,
                            onChoose = { viewModel.log(e.option.key) }, onSave = {}, chooseLabel = "Log",
                            onOverride = { viewModel.requestOverride(e.option.key) },
                        )
                    }
                }
            }
        }
    }
}

/** The restaurant an entry is from, for telling whether it is nearby. */
private fun restaurantOf(e: SwapEntry): String = when (val src = e.source) {
    is SwapSource.EatOut -> src.option.venueName
    is SwapSource.Found -> src.option.restaurant
    else -> ""
}
