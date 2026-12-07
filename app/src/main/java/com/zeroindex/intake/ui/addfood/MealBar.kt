package com.zeroindex.intake.ui.addfood

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.MealBar
import com.zeroindex.intake.domain.nutrition.MealItemFacts
import com.zeroindex.intake.domain.nutrition.MealSummary
import com.zeroindex.intake.domain.nutrition.Unlisted
import com.zeroindex.intake.domain.time.Clock
import com.zeroindex.intake.domain.time.localDateOf
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.navigation.Route
import com.zeroindex.intake.ui.screens.nutrition.NutritionMealViewModel
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the bar shows: the meal's line, and the last thing added since Log food was opened (with its Undo). */
data class MealBarUi(
    val enabled: Boolean = false,
    val line: String = "",
    val addedId: String? = null,
    val addedText: String? = null,
)

/**
 * The state behind the meal bar of Log food. It only exists for a Log food opened from the Meal screen (`fromMeal`). It reads
 * the meal's entries from the food log, so anything added, from any tab or from Food detail, shows at once; an Undo is the
 * repository's soft delete. While it lives, the snackbar "Logged ..." confirmations stay quiet (the bar says it instead).
 */
@HiltViewModel
class MealBarViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val foodLog: FoodLogRepository,
    private val messages: AppMessages,
    clock: Clock,
) : ViewModel() {

    private val route = savedStateHandle.toRoute<Route.LogFood>()
    private val enabled = route.fromMeal
    private val date = localDateOf(if (route.atMillis > 0) route.atMillis else clock.nowMillis(), clock.zone())
    private val slot = MutableStateFlow(MealSlot.entries.firstOrNull { it.name == route.slot } ?: MealSlot.BREAKFAST)
    private val dismissed = MutableStateFlow<String?>(null)

    /** Entry ids seen so far: the first read is "what was there before", every id after it is an add. */
    private var known: Set<String>? = null
    private val lastAdded = MutableStateFlow<Pair<String, String>?>(null)

    /** Held by the bar while it is on screen (see [MealBarHost]); a bar that is covered or gone lets the snackbar speak. */
    fun setBarShown(shown: Boolean) { if (enabled) messages.mealBarShown.value = shown }

    override fun onCleared() {
        if (enabled) messages.mealBarShown.value = false
    }

    val state: StateFlow<MealBarUi> = combine(slot, foodLog.observeDay(date), lastAdded, dismissed, foodLog.observeDrinkLogIds(date)) { s, rows, added, gone, drinkIds ->
        // Drinks logged for this meal are listed in Drinks, so the meal's items and kcal leave them out (DiaryGrouping).
        val mine = com.zeroindex.intake.domain.nutrition.DiaryGrouping.inMeal(rows, s, { it.mealSlot }, { it.id in drinkIds })
        val seen = known
        if (seen == null) {
            known = rows.map { it.id }.toSet()
        } else {
            val fresh = rows.filter { it.id !in seen }
            if (fresh.isNotEmpty()) {
                known = seen + fresh.map { it.id }
                fresh.maxByOrNull { it.createdAt }?.let { lastAdded.value = it.id to it.foodNameAtLog }
            }
        }
        val facts = mine.map { MealItemFacts(it.kcal, it.protein, it.carbs, it.fat, Unlisted.decodeMacros(it.unlistedNutrients)) }
        val totals = MealSummary.totals(facts)
        // An Undone (soft deleted) add is no longer in the day's rows, so its confirmation goes with it.
        val shown = added?.takeIf { (id, _) -> id != gone && rows.any { it.id == id } }
        MealBarUi(
            enabled = enabled,
            line = MealBar.line(NutritionMealViewModel.slotName(s), totals.items, totals.kcal),
            addedId = shown?.first,
            addedText = shown?.second?.let { MealBar.added(it) },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MealBarUi(enabled = enabled))

    fun setSlot(s: MealSlot) { slot.value = s }

    fun undo(id: String) {
        viewModelScope.launch { foodLog.softDelete(id) }
    }

    fun dismissAdded(id: String) { dismissed.value = id }
}

/**
 * The bar at the bottom of Log food opened from a meal: "Lunch · 2 items · 820 kcal" and Done, which goes back to the Meal
 * screen. Same card as the Meal screen's. A small "Added ..." line with Undo shows for a few seconds after each add.
 */
@Composable
fun MealBarHost(
    slot: MealSlot,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealBarViewModel = hiltViewModel(),
) {
    LaunchedEffectSlot(slot, viewModel)
    val ui by viewModel.state.collectAsStateWithLifecycle()
    if (!ui.enabled) return
    // The flag follows the bar on screen, not the ViewModel: a stuck flag would silence every later "Logged ..." snackbar.
    androidx.compose.runtime.DisposableEffect(Unit) {
        viewModel.setBarShown(true)
        onDispose { viewModel.setBarShown(false) }
    }
    ui.addedId?.let { id -> LaunchedEffect(id) { kotlinx.coroutines.delay(6_000); viewModel.dismissAdded(id) } }
    IntakeCard(modifier = modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 6.dp)) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(ui.line, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 2)
                Button(
                    onClick = onDone,
                    shape = IntakeShape.Button,
                    modifier = Modifier.heightIn(min = IntakeSpacing.TouchTarget),
                ) { Text("Done") }
            }
            ui.addedText?.let { text ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
                    TextButton(onClick = { ui.addedId?.let(viewModel::undo) }) { Text("Undo") }
                }
            }
        }
    }
}

@Composable
private fun LaunchedEffectSlot(slot: MealSlot, viewModel: MealBarViewModel) {
    LaunchedEffect(slot) { viewModel.setSlot(slot) }
}
