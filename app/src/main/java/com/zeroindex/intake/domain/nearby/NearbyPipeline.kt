package com.zeroindex.intake.domain.nearby

/** Where a restaurant's menu came from, shown on its row. */
enum class MenuOrigin(val label: String) {
    SAVED("your saved menu"),
    CHAIN("the chain's own page"),
    WEBSITE("the restaurant's website"),
    AI_PAGE("found with AI"),
    AI_ESTIMATE("an AI estimate, not published nutrition"),
}

enum class RowPhase { WAITING, LOOKING, READING, DONE, NO_MENU }

/** One restaurant in the live list. */
data class RestaurantRow(
    val key: String,
    val name: String,
    val distanceM: Double,
    val phase: RowPhase = RowPhase.WAITING,
    /** Healthier picks shown from this restaurant. */
    val picks: Int = 0,
    val origin: MenuOrigin? = null,
    /** Why there is no menu, or what step it is on. */
    val note: String? = null,
    /** Items the menu gave, how many of them contain or may contain an allergen of the person, and how many safe ones did not stand out. */
    val items: Int = 0,
    val flagged: Int = 0,
    val safeOther: Int = 0,
    /** The allergens (profile keys) the flagged items matched. */
    val flaggedAllergens: List<String> = emptyList(),
) {
    val finished: Boolean get() = phase == RowPhase.DONE || phase == RowPhase.NO_MENU

    /** The words on the row. */
    val statusText: String
        get() = when (phase) {
            RowPhase.WAITING -> "waiting"
            RowPhase.LOOKING -> note ?: "looking for menu…"
            RowPhase.READING -> "reading menu…"
            RowPhase.DONE -> when {
                picks == 1 -> "1 healthier pick"
                picks > 1 -> "$picks healthier picks"
                flagged > 0 && safeOther == 0 -> "all $flagged ${if (flagged == 1) "item contains" else "items contain"} ${NearbyPipeline.allergenPhrase(flaggedAllergens)}"
                flagged == 0 && safeOther > 0 -> "menu read, nothing stood out as healthier"
                else -> "menu read, no picks that fit"
            }
            RowPhase.NO_MENU -> "no menu found"
        }
}

enum class SearchStage { IDLE, LOCATING, FINDING, WORKING, DONE, STOPPED, FAILED }

data class PipelineState(
    val stage: SearchStage = SearchStage.IDLE,
    val rows: List<RestaurantRow> = emptyList(),
    val error: String? = null,
    /** AI lookups used in this search, and what the ones that report a cost spent. */
    val aiLookups: Int = 0,
    val costUsd: Double = 0.0,
    val allPlaceNames: List<String> = emptyList(),
) {
    val running: Boolean get() = stage == SearchStage.LOCATING || stage == SearchStage.FINDING || stage == SearchStage.WORKING
    val picks: Int get() = rows.sumOf { it.picks }
    val withMenu: Int get() = rows.count { it.phase == RowPhase.DONE }
    val withoutMenu: Int get() = rows.count { it.phase == RowPhase.NO_MENU }

    /** How many items are flagged for the person's allergens, and how many safe ones did not stand out, over every menu read. */
    val flagged: Int get() = rows.sumOf { it.flagged }
    val safeOther: Int get() = rows.sumOf { it.safeOther }
    val flaggedAllergens: List<String> get() = rows.flatMap { it.flaggedAllergens }.distinct()

    /** Every restaurant the map found in range (not only the ones looked up), for telling which saved options are nearby. */
    val placeNames: List<String> get() = (allPlaceNames + rows.map { it.name }).distinct()
}

sealed interface PipelineEvent {
    data object Started : PipelineEvent
    data object Located : PipelineEvent
    data class Failed(val message: String) : PipelineEvent
    data class Restaurants(val rows: List<RestaurantRow>, val placeNames: List<String> = emptyList()) : PipelineEvent
    data class Phase(val key: String, val phase: RowPhase, val note: String? = null) : PipelineEvent
    data class Menu(
        val key: String,
        val origin: MenuOrigin,
        val picks: Int,
        val items: Int = 0,
        val flagged: Int = 0,
        val safeOther: Int = 0,
        val flaggedAllergens: List<String> = emptyList(),
    ) : PipelineEvent
    data class NoMenu(val key: String, val note: String?) : PipelineEvent
    data class AiUsed(val costUsd: Double) : PipelineEvent
    /** The person tapped "Look up the rest with AI": these restaurants go back to looking, and the search is running again. */
    data class Resume(val keys: Set<String>, val note: String?) : PipelineEvent
    data object Stopped : PipelineEvent
}

/**
 * The search as a state machine, pure so it can be tested. The data layer feeds it events from up to two restaurants at
 * a time; each event is applied on its own, so order between restaurants does not matter. A restaurant only moves
 * forward (waiting, looking, reading, then done or no menu), and nothing changes after the person stops the search or it
 * has failed, so a late result from a call that was already in flight cannot reopen a stopped list.
 */
object NearbyPipeline {

    /** At most this many restaurants are worked on at once. */
    const val CONCURRENCY = 2

    /** At most this many restaurants are looked up in one search, nearest first, so a big city does not run for an hour. */
    const val MAX_RESTAURANTS = 30

    /** At most this many batched AI calls (of [NearbyAiBatch.BATCH_SIZE] restaurants each) in one search or one "Look up the rest" tap. */
    const val MAX_AI_LOOKUPS = NearbyAiBatch.MAX_BATCHES

    fun reduce(state: PipelineState, event: PipelineEvent): PipelineState {
        if (state.stage == SearchStage.STOPPED || state.stage == SearchStage.FAILED) return state
        return when (event) {
            PipelineEvent.Started -> PipelineState(stage = SearchStage.LOCATING)
            PipelineEvent.Located -> state.copy(stage = SearchStage.FINDING)
            is PipelineEvent.Failed -> state.copy(stage = SearchStage.FAILED, error = event.message)
            is PipelineEvent.Restaurants ->
                if (event.rows.isEmpty()) state.copy(stage = SearchStage.DONE, rows = emptyList(), allPlaceNames = event.placeNames)
                else state.copy(stage = SearchStage.WORKING, rows = event.rows, allPlaceNames = event.placeNames)
            is PipelineEvent.Phase -> update(state, event.key) { r ->
                if (r.finished || event.phase.ordinal < r.phase.ordinal) r else r.copy(phase = event.phase, note = event.note ?: r.note)
            }
            is PipelineEvent.Menu -> update(state, event.key) { it.copy(phase = RowPhase.DONE, picks = event.picks, origin = event.origin, note = null, items = event.items, flagged = event.flagged, safeOther = event.safeOther, flaggedAllergens = event.flaggedAllergens) }
            is PipelineEvent.NoMenu -> update(state, event.key) { it.copy(phase = RowPhase.NO_MENU, note = event.note) }
            is PipelineEvent.AiUsed -> state.copy(aiLookups = state.aiLookups + 1, costUsd = state.costUsd + event.costUsd)
            is PipelineEvent.Resume -> state.copy(
                stage = SearchStage.WORKING,
                rows = state.rows.map { if (it.key in event.keys) it.copy(phase = RowPhase.LOOKING, note = event.note) else it },
            )
            PipelineEvent.Stopped -> state.copy(stage = SearchStage.STOPPED)
        }
    }

    private fun update(state: PipelineState, key: String, change: (RestaurantRow) -> RestaurantRow): PipelineState {
        val rows = state.rows.map { if (it.key == key) change(it) else it }
        val done = rows.isNotEmpty() && rows.all { it.finished }
        return state.copy(rows = rows, stage = if (done) SearchStage.DONE else state.stage)
    }

    fun initialRows(places: List<NearbyPlace>): List<RestaurantRow> =
        places.take(MAX_RESTAURANTS).map { RestaurantRow(it.osmId, it.displayName, it.distanceM) }

    /** One line for the top of the list. */
    fun summary(state: PipelineState): String = when (state.stage) {
        SearchStage.IDLE -> ""
        SearchStage.LOCATING -> "Finding where you are…"
        SearchStage.FINDING -> "Finding restaurants on the map…"
        SearchStage.WORKING -> "${state.rows.count { it.finished }} of ${state.rows.size} restaurants checked · ${state.picks} picks so far"
        SearchStage.DONE ->
            if (state.rows.isEmpty()) "No restaurants found in range."
            else "${state.rows.size} restaurants checked · ${state.withMenu} with a menu · ${state.picks} picks" +
                if (state.flagged > 0) " · ${state.flagged} ${if (state.flagged == 1) "item contains" else "items contain"} ${allergenPhrase(state.flaggedAllergens)}" else ""
        SearchStage.STOPPED -> "Stopped. ${state.rows.count { it.finished }} of ${state.rows.size} restaurants were checked · ${state.picks} picks"
        SearchStage.FAILED -> state.error ?: "The search failed."
    }

    /** "milk or dairy" style words for the allergens (profile keys) a menu's items matched; "your allergens" when not known. */
    fun allergenPhrase(keys: List<String>): String {
        val names = keys.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct().map { if (it == "dairy") "milk or dairy" else it }
        return when (names.size) {
            0 -> "your allergens"
            1 -> names[0]
            else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
    }

    /** The box under a finished search that found no pick: a title and the one true reason, so the numbers above always add up. */
    data class EmptyReason(val title: String, val body: String)

    fun emptyReason(state: PipelineState): EmptyReason? {
        if (state.stage != SearchStage.DONE || state.rows.isEmpty() || state.picks > 0) return null
        val n = state.rows.size
        val withMenu = state.withMenu
        val flagged = state.flagged
        val other = state.safeOther
        val allergens = allergenPhrase(state.flaggedAllergens)
        val items = if (flagged == 1) "item" else "items"
        return when {
            withMenu == 0 -> EmptyReason(
                "No menus found",
                "None of the $n restaurants had a menu that could be read without AI. " +
                    "Turn on the AI switch above, or import a menu in Menu import.",
            )
            flagged > 0 && other == 0 -> EmptyReason(
                "No safe picks nearby",
                "All $flagged $items found at the $withMenu ${if (withMenu == 1) "restaurant" else "restaurants"} with a menu " +
                    "contain or may contain $allergens. A few are listed below under \"Contains your allergens\" " +
                    "and can still be chosen after a warning." + noMenuTail(state),
            )
            flagged == 0 && other > 0 -> EmptyReason(
                "Nothing stood out as healthier",
                "$other safe ${if (other == 1) "item was" else "items were"} found, but none stood out as healthier for what is left today." + noMenuTail(state),
            )
            flagged == 0 -> EmptyReason(
                "No items to rank",
                "The menus read had no items with calories and protein to compare." + noMenuTail(state),
            )
            else -> EmptyReason(
                "No picks that fit",
                "$flagged $items contain or may contain $allergens, and the $other safe " +
                    "${if (other == 1) "item" else "items"} did not stand out as healthier for what is left today." + noMenuTail(state),
            )
        }
    }

    private fun noMenuTail(state: PipelineState): String =
        if (state.withoutMenu > 0) " ${state.withoutMenu} of ${state.rows.size} had no menu that could be read without AI." else ""
}
