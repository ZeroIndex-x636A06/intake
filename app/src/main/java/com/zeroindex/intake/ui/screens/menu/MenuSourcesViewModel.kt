package com.zeroindex.intake.ui.screens.menu

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.ai.AiError
import com.zeroindex.intake.data.ai.menu.MenuIngestor
import com.zeroindex.intake.data.ai.menu.MenuProgress
import com.zeroindex.intake.data.task.BackgroundTaskManager
import com.zeroindex.intake.data.task.MenuImportNotes
import com.zeroindex.intake.data.task.MenuImportRunner
import com.zeroindex.intake.domain.task.BackgroundTask
import com.zeroindex.intake.domain.task.TaskKind
import com.zeroindex.intake.domain.task.TaskState
import kotlinx.serialization.json.Json
import com.zeroindex.intake.data.ai.menu.MenuImportException
import com.zeroindex.intake.data.ai.menu.MenuNoTableException
import com.zeroindex.intake.data.ai.menu.PdfRoute
import com.zeroindex.intake.data.ai.menu.StagedItem
import com.zeroindex.intake.data.db.dao.MenuDao
import com.zeroindex.intake.data.db.entity.MenuItemEntity
import com.zeroindex.intake.data.db.entity.MenuRunStatus
import com.zeroindex.intake.data.db.entity.MenuSourceEntity
import com.zeroindex.intake.data.db.entity.MenuSourceKind
import com.zeroindex.intake.data.ai.AiGateway
import com.zeroindex.intake.domain.ai.AiTrigger
import com.zeroindex.intake.domain.menu.DownloadClassifier
import com.zeroindex.intake.data.ai.menu.MenuNutritionMerge
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.menu.NutritionPrompt
import com.zeroindex.intake.domain.time.Clock
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Review(
    val source: MenuSourceEntity,
    val items: List<StagedItem>,
    val warnings: List<String> = emptyList(),
    /** True when the items were read on this phone from the PDF's text, with no AI. */
    val readOnPhone: Boolean = false,
    /** Set for an allergen chart: shown in place of the item count. */
    val chartNote: String? = null,
)

/** Shown when pasted text cannot be read because AI is off: what to turn on, and the import that works without AI. */
private const val PASTED_TEXT_NEEDS_AI =
    "Pasted text is read by AI, and AI is off or has no key. Turn on “Use AI features” and add a key in Settings → AI, then import again. " +
        "Without AI, import a PDF with a nutrition table (read on this phone on Android 15 or later) or a link to a page that publishes its menu as data."

/** The phone's reader found no table in a PDF: [reason] says why, and the person may choose to use AI instead. */
data class AiOffer(val source: MenuSourceEntity, val reason: String)

/**
 * The phone's reader found no table in the nutrition menu the person gave (a picked PDF, or a link to one). Nothing was
 * sent anywhere. [chart] is the allergen chart it was for and [staging] the unsaved source; the person may choose AI.
 */
data class NutritionAiOffer(val chart: MenuSourceEntity, val staging: MenuSourceEntity, val reason: String)

data class MenuUiState(
    /** Where the import in flight is up to; null when none is running. */
    val running: MenuProgress? = null,
    val review: Review? = null,
    val aiOffer: AiOffer? = null,
    val error: String? = null,
    /** The link whose download was refused: the error card offers to choose the saved PDF instead. */
    val refusedSource: MenuSourceEntity? = null,
    /** An allergen chart was just saved: ask for the nutrition menu (Choose a PDF, Paste a link, Skip). */
    val nutritionPrompt: MenuSourceEntity? = null,
    /** The nutrition menu could not be read on the phone: the follow-up card offers "Read it with AI" (a tap, never automatic). */
    val nutritionAiOffer: NutritionAiOffer? = null,
    val hasKey: Boolean = false,
    val openSourceId: String? = null,
    /** The source whose "Discard import" is waiting for the confirm. */
    val confirmDiscard: MenuSourceEntity? = null,
)

@HiltViewModel
class MenuSourcesViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val menuDao: MenuDao,
    private val ingestor: MenuIngestor,
    private val gateway: AiGateway,
    private val clock: Clock,
    private val settings: SettingsRepository,
    private val allergens: com.zeroindex.intake.data.repository.AllergenRepository,
    private val tasks: BackgroundTaskManager,
    private val appMessages: com.zeroindex.intake.ui.AppMessages,
) : ViewModel() {

    val sources: StateFlow<List<MenuSourceEntity>> =
        menuDao.observeSources().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Sources that are allergen charts with no calories yet: they get the small "Add nutrition menu" action. */
    val allergenOnlyIds: StateFlow<Set<String>> =
        menuDao.observeAllergenOnlySourceIds().map { it.toSet() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    private val _state = MutableStateFlow(MenuUiState(hasKey = gateway.isConfigured()))
    val state: StateFlow<MenuUiState> = _state.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val openItems: StateFlow<List<MenuItemEntity>> = _state
        .flatMapLatest { s -> s.openSourceId?.let(menuDao::observeItemsOf) ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Today's allergen chip for each saved item of the open source, keyed by item id. Scanned again here, because the
     * verdict stored at import can be older than the person's allergen list. Empty when the person avoids nothing.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val openVerdicts: StateFlow<Map<String, com.zeroindex.intake.ui.addfood.RowAllergen>> = kotlinx.coroutines.flow.combine(
        openItems, allergens.observeAvoidedAllergens(), allergens.observeAliases(),
    ) { items, _, _ -> items }.mapLatest { items ->
        if (items.isEmpty() || allergens.avoidedAllergens().isEmpty()) {
            emptyMap()
        } else {
            val scanner = allergens.menuScanner()
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                items.associate { m ->
                    m.id to com.zeroindex.intake.ui.addfood.menuRowAllergenOf(
                        scanner(m.name, m.description, m.ingredientsText),
                        com.zeroindex.intake.domain.menu.MenuAllergenEvidence.statesNothing(m.description, m.ingredientsText),
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun add(name: String, kind: MenuSourceKind, location: String, pasted: String?) = viewModelScope.launch {
        if (kind == MenuSourceKind.PDF) {
            // Keep read access to the picked file across restarts, so the
            // weekly run can re-read it.
            runCatching {
                context.contentResolver.takePersistableUriPermission(Uri.parse(location), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val now = clock.nowMillis()
        val source = MenuSourceEntity(
            restaurantName = name.trim(),
            kind = kind,
            location = location.trim(),
            pastedText = pasted,
            createdAt = now,
            updatedAt = now,
        )
        // Not saved here: a new source is written only once its import succeeds (see run), so a refused import leaves no row.
        run(source)
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Ids of the import tasks this screen has seen running: when one of them ends, the screen shows its outcome. */
    private val tracked = HashSet<String>()
    private val handled = HashSet<String>()
    private var currentTaskId: String? = null

    /** What each running import was for, so a "no table found" answer can offer the AI step for the right source. */
    private val inFlight = HashMap<String, Pair<MenuSourceEntity, MenuSourceEntity?>>()

    init {
        // The same task the notification shows: leaving the screen or the app does not stop it, and coming back picks it up.
        viewModelScope.launch { tasks.observeKind(TaskKind.MENU_IMPORT).collect { onTasks(it) } }
        // A tap on the "done" notification: open that import's review.
        viewModelScope.launch {
            appMessages.reviewRequest.collect { id ->
                if (id != null) {
                    menuDao.source(id)?.let(::reviewStaged)
                    appMessages.reviewConsumed()
                }
            }
        }
    }

    private suspend fun onTasks(list: List<BackgroundTask>) {
        val running = list.firstOrNull { it.isRunning }
        currentTaskId = running?.id
        if (running != null) tracked += running.id
        _state.update { it.copy(running = running?.let { t -> MenuProgress(t.stage, t.progress.fractionOrNull) }) }
        list.filter { it.state.isFinished && it.id in tracked && handled.add(it.id) }.forEach { finished(it) }
    }

    private suspend fun finished(task: BackgroundTask) {
        val context = inFlight.remove(task.key)
        when (task.state) {
            TaskState.DONE -> {
                val source = menuDao.source(task.key) ?: return
                val items = ingestor.loadStaged(source)
                val notes = tasks.result(TaskKind.MENU_IMPORT, task.key)
                    ?.let { runCatching { json.decodeFromString(MenuImportNotes.serializer(), it) }.getOrNull() } ?: MenuImportNotes()
                _state.update {
                    it.copy(
                        running = null, nutritionPrompt = null, openSourceId = null,
                        review = Review(source, items, notes.warnings, notes.readOnPhone, notes.chartNote),
                    )
                }
                tasks.dismiss(task)
            }
            TaskState.FAILED -> {
                if (task.outcome == MenuImportRunner.NO_TABLE && context != null) {
                    val reason = task.failure ?: "No nutrition table was found."
                    // Nothing was sent anywhere. Say why, and let the person choose the AI path (a tap, never automatic).
                    _state.update {
                        if (context.second != null) it.copy(running = null, nutritionAiOffer = NutritionAiOffer(context.first, context.second!!, reason))
                        else it.copy(running = null, aiOffer = AiOffer(context.first, reason))
                    }
                } else {
                    val reason = task.failure ?: "The import failed. Try again, or paste the menu text."
                    val src = context?.first
                    val refused = src?.takeIf { it.kind == MenuSourceKind.URL && DownloadClassifier.offersFilePicker(reason) }
                    _state.update { it.copy(running = null, error = reason, refusedSource = refused) }
                }
                tasks.dismiss(task)
            }
            else -> _state.update { it.copy(running = null) }
        }
    }

    /**
     * Imports [source] as a background task: it keeps going when this screen or the app is left, with a progress notification
     * and Cancel, and the review is waiting when the person comes back. A tap starts it; nothing here starts one by itself.
     */
    fun run(source: MenuSourceEntity, pdfRoute: PdfRoute = PdfRoute.PHONE_ONLY) {
        // A link is tried even with AI off: a page that publishes its menu as structured data is read with no model,
        // and one that does not is refused by the gateway inside the import, with the same reason. A picked PDF is read
        // on the phone first (no model), so it only needs AI when the person chose it. Pasted text always needs the model.
        val needsModelNow = source.kind == MenuSourceKind.TEXT || (source.kind == MenuSourceKind.PDF && pdfRoute == PdfRoute.AI_ONLY)
        if (needsModelNow) {
            gateway.unavailableReason()?.let { reason ->
                _state.update { it.copy(error = if (source.kind == MenuSourceKind.TEXT) PASTED_TEXT_NEEDS_AI else reason.message) }
                return
            }
        }
        startTask(source, pdfRoute, chart = null)
    }

    private fun startTask(source: MenuSourceEntity, route: PdfRoute, chart: MenuSourceEntity?) {
        if (_state.value.running != null) return
        val key = (chart ?: source).id
        val params = buildMap {
            put(MenuImportRunner.P_SOURCE, json.encodeToString(MenuSourceEntity.serializer(), source))
            put(MenuImportRunner.P_ROUTE, route.name)
            chart?.let { put(MenuImportRunner.P_CHART, json.encodeToString(MenuSourceEntity.serializer(), it)) }
        }
        inFlight[key] = (chart ?: source) to chart?.let { source }
        _state.update { it.copy(running = MenuProgress("Starting…"), error = null, refusedSource = null, aiOffer = null, nutritionAiOffer = null) }
        tasks.start(TaskKind.MENU_IMPORT, key, "Menu import: ${(chart ?: source).restaurantName}", params, replace = true)
    }

    /** The person chose AI after the phone found no table: the same source, straight to the AI path. */
    fun readWithAi() {
        val offer = _state.value.aiOffer ?: return
        run(offer.source, PdfRoute.AI_ONLY)
    }

    fun dismissAiOffer() = _state.update { it.copy(aiOffer = null) }

    /** Stops the import in flight; the download or the request is cancelled with it and the source goes back as it was. */
    fun cancelImport() {
        currentTaskId?.let(tasks::cancel)
        _state.update { it.copy(running = null) }
    }

    fun toggle(index: Int) = _state.update { s ->
        val r = s.review ?: return@update s
        s.copy(review = r.copy(items = r.items.mapIndexed { i, it -> if (i == index) it.copy(accepted = !it.accepted) else it }))
    }

    /** Every finished import is kept for review before the screen opens, so closing it by accident loses nothing. */
    private suspend fun keepForReview(source: MenuSourceEntity, items: List<StagedItem>) {
        try {
            ingestor.persistStaged(source, items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The review still opens from memory; it just cannot be reopened later.
        }
    }

    fun commit() {
        val r = _state.value.review ?: return
        viewModelScope.launch {
            ingestor.commitStaged(r.source, r.items)
            // An allergen chart has no calories: ask for the nutrition menu, unless the person skipped it for this source.
            val skipped = r.source.id in settings.menuNutritionPromptSkipped.first()
            val prompt = NutritionPrompt.shouldPrompt(menuDao.itemsOf(r.source.id).map { it.kcal }, skipped)
            _state.update { it.copy(review = null, nutritionPrompt = if (prompt) r.source else it.nutritionPrompt) }
        }
    }

    /** Skip: dismiss the card for this source. The row keeps a small "Add nutrition menu" action. */
    fun skipNutritionPrompt() {
        val source = _state.value.nutritionPrompt ?: return
        _state.update { it.copy(nutritionAiOffer = null) }
        viewModelScope.launch { settings.skipMenuNutritionPrompt(source.id) }
        _state.update { it.copy(nutritionPrompt = null) }
    }

    /** The row action: show the card again for [source], whether or not it was skipped. */
    fun askForNutrition(source: MenuSourceEntity) = _state.update { it.copy(nutritionPrompt = source, openSourceId = null) }

    /** A nutrition PDF the person chose (the file picker). */
    fun addNutritionPdf(uri: String) = addNutrition(MenuSourceKind.PDF, uri)

    /** A link to the nutrition menu: it goes through the same download checks and refusal messages as any link. */
    fun addNutritionLink(url: String) = addNutrition(MenuSourceKind.URL, url.trim())

    /**
     * Reads the nutrition menu as a source that is never saved, then shows a review of the two files merged into the
     * chart's own source. Nothing is stored until the person accepts.
     */
    private fun addNutrition(kind: MenuSourceKind, location: String) {
        val chart = _state.value.nutritionPrompt ?: return
        val staging = chart.copy(id = com.zeroindex.intake.data.db.entity.newId(), kind = kind, location = location, pastedText = null)
        stageNutrition(chart, staging, PdfRoute.PHONE_ONLY)
    }

    /**
     * "Read it with AI" on the follow-up card: the same file or link, straight to the AI path. Only runs from this tap;
     * the model's numbers are read as the main import reads them (nothing invented, allergens can only be raised).
     */
    fun readNutritionWithAi() {
        val offer = _state.value.nutritionAiOffer ?: return
        gateway.unavailableReason()?.let { reason ->
            _state.update { it.copy(error = reason.message) }
            return
        }
        _state.update { it.copy(nutritionPrompt = offer.chart) }
        stageNutrition(offer.chart, offer.staging, PdfRoute.AI_ONLY)
    }

    fun dismissNutritionAiOffer() = _state.update { it.copy(nutritionAiOffer = null) }

    private fun stageNutrition(chart: MenuSourceEntity, staging: MenuSourceEntity, route: PdfRoute) =
        startTask(staging, route, chart = chart)

    /** Closing the review (back, a swipe, a tap outside) keeps the import: the source reads "To review" until it is decided. */
    fun closeReview() = _state.update { it.copy(review = null) }

    /** The source row's "Review import": reopens the review with every staged item. */
    fun reviewStaged(source: MenuSourceEntity) {
        viewModelScope.launch {
            val items = ingestor.loadStaged(source)
            if (items.isEmpty()) {
                ingestor.discardStaged(source)
                _state.update { it.copy(error = "The staged import is empty, so it was cleared. Import the menu again.") }
                return@launch
            }
            val chart = items.none { it.entity.kcal != null }
            _state.update {
                it.copy(
                    openSourceId = null,
                    review = Review(source, items, chartNote = if (chart) "Allergen chart: ${items.size} items, no calories or macros in this file." else null),
                )
            }
        }
    }

    /** Asks for the confirm before "Discard import". */
    fun askDiscard(source: MenuSourceEntity?) = _state.update { it.copy(confirmDiscard = source) }

    /** "Discard import", confirmed: the staged items are soft deleted. This is the only way a staged import is removed. */
    fun discardImport(source: MenuSourceEntity) = viewModelScope.launch {
        ingestor.discardStaged(source)
        _state.update { it.copy(review = null, confirmDiscard = null) }
    }

    fun open(source: MenuSourceEntity?) = _state.update { it.copy(openSourceId = source?.id) }

    fun delete(source: MenuSourceEntity) = viewModelScope.launch {
        val now = clock.nowMillis()
        ingestor.discardStaged(source)
        menuDao.softDeleteItemsOf(source.id, now)
        menuDao.softDeleteSource(source.id, now)
    }

    fun clearError() = _state.update { it.copy(error = null, refusedSource = null) }

    /**
     * The link was refused and the person saved the PDF themselves: import the picked file under the same restaurant
     * name. The refused link is removed (soft delete) because it would only be refused again.
     */
    fun replaceWithPdf(refused: MenuSourceEntity, uri: String) {
        viewModelScope.launch {
            menuDao.softDeleteItemsOf(refused.id, clock.nowMillis())
            menuDao.softDeleteSource(refused.id, clock.nowMillis())
            add(refused.restaurantName, MenuSourceKind.PDF, uri, null).join()
        }
    }
}
