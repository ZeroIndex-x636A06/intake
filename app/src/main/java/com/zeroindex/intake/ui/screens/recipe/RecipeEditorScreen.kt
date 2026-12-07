@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.screens.recipe

import com.zeroindex.intake.domain.text.NumberInput
import com.zeroindex.intake.domain.food.ServingDisplay
import com.zeroindex.intake.domain.units.MeasureConverter
import com.zeroindex.intake.domain.units.MeasureUnit
import com.zeroindex.intake.domain.units.Measured
import com.zeroindex.intake.ui.components.UnitChips
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.theme.IntakeSpacing
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.repository.FoodRepository
import com.zeroindex.intake.data.repository.RecipeRepository
import com.zeroindex.intake.data.repository.RecipeSaveRequest
import com.zeroindex.intake.domain.allergen.AllergenScanResult
import com.zeroindex.intake.domain.recipe.IngredientDraft
import com.zeroindex.intake.domain.recipe.IngredientSections
import com.zeroindex.intake.domain.recipe.PageNutrition
import com.zeroindex.intake.domain.recipe.RecipeEditing
import com.zeroindex.intake.ui.allergen.CheckLabelChip
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.SandNote
import com.zeroindex.intake.ui.components.SubCopy
import com.zeroindex.intake.ui.theme.IntakeShape
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditorState(
    val loaded: Boolean = false,
    val id: String? = null,
    val name: String = "",
    val servings: String = "4",
    val minutes: String = "",
    val stepsText: String = "",
    val ingredients: List<IngredientDraft> = emptyList(),
    val scan: AllergenScanResult = AllergenScanResult.CLEAN,
    /** Per-serving numbers the recipe already carried (a page's, or typed before); kept when the ingredients cannot compute a total. */
    val carried: PageNutrition? = null,
    val sourceUrl: String? = null,
    val notes: String = "",
    val savedId: String? = null,
    val error: String? = null,
)

@HiltViewModel
class RecipeEditorViewModel @Inject constructor(
    private val recipes: RecipeRepository,
    private val foods: FoodRepository,
    settings: com.zeroindex.intake.data.settings.SettingsRepository,
) : ViewModel() {
    /** The unit a drink ingredient's volume is shown in. */
    val volumeUnit: kotlinx.coroutines.flow.StateFlow<com.zeroindex.intake.domain.units.VolumeUnit> = settings.settings
        .map { it.volumeUnit }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.zeroindex.intake.domain.units.VolumeUnit.US_FLUID_OUNCES)

    private val _state = MutableStateFlow(EditorState())
    val state: StateFlow<EditorState> = _state.asStateFlow()
    private var nextKey = 0
    private var started = false

    /** What the person edits, as it stood when the editor opened: [hasUnsavedChanges] compares against it. */
    private var baseline: List<Any?>? = null

    private fun editable(s: EditorState): List<Any?> = listOf(s.name, s.servings, s.minutes, s.stepsText, s.ingredients, s.notes)

    private fun markBaseline() { baseline = editable(_state.value) }

    /** True when the editor holds typed changes that are not saved, so leaving needs a "Discard changes?" answer. */
    fun hasUnsavedChanges(): Boolean {
        val s = _state.value
        val base = baseline ?: return false
        return s.savedId == null && editable(s) != base
    }

    fun start(recipeId: String?) {
        if (started) return
        started = true
        if (recipeId == null) {
            _state.update { it.copy(loaded = true) }
            markBaseline()
            return
        }
        viewModelScope.launch {
            val e = recipes.load(recipeId)
            if (e == null) {
                _state.update { it.copy(loaded = true, error = "That recipe is no longer there.") }
                return@launch
            }
            val r = e.recipe
            _state.update {
                EditorState(
                    loaded = true, id = r.id, name = r.name, servings = r.servings.toString(),
                    minutes = r.totalTimeMinutes.takeIf { m -> m > 0 }?.toString().orEmpty(),
                    stepsText = e.steps.joinToString("\n"),
                    ingredients = e.ingredients.also { list -> nextKey = list.size + 1 },
                    carried = r.kcalPerServing?.let { k ->
                        PageNutrition(
                            k, r.proteinPerServing, r.carbsPerServing, r.fatPerServing,
                            fiberG = r.fiberPerServing, sugarG = r.sugarPerServing,
                            sodiumMg = r.sodiumMgPerServing, saturatedFatG = r.saturatedFatPerServing,
                        )
                    },
                    sourceUrl = r.sourceUrl,
                    notes = r.notes.orEmpty(),
                )
            }
            markBaseline()
            rescan()
        }
    }

    fun setName(v: String) {
        // The "give it a name" message goes as soon as there is one.
        _state.update { it.copy(name = v, error = if (v.isNotBlank() && it.error == NAME_ERROR) null else it.error) }
        rescan()
    }
    fun setServings(v: String) = _state.update { it.copy(servings = NumberInput.integer(it.servings, v, 3)) }
    fun setMinutes(v: String) = _state.update { it.copy(minutes = NumberInput.integer(it.minutes, v, 4)) }
    fun setSteps(v: String) = _state.update { it.copy(stepsText = v) }
    fun setNotes(v: String) = _state.update { it.copy(notes = v) }

    fun newKey() = "n${nextKey++}"

    fun upsertIngredient(d: IngredientDraft) {
        _state.update { s ->
            val i = s.ingredients.indexOfFirst { it.key == d.key }
            s.copy(ingredients = if (i >= 0) s.ingredients.toMutableList().also { it[i] = d } else s.ingredients + d)
        }
        rescan()
    }

    /** Pasted lines; a "## For the Sauce" line starts a group, and [group] covers lines before any heading. */
    fun addLines(text: String, group: String? = null) {
        val drafts = RecipeEditing.draftsFromText(text, ::newKey, group)
        _state.update { it.copy(ingredients = it.ingredients + drafts) }
        rescan()
    }

    fun removeIngredient(key: String) {
        _state.update { s -> s.copy(ingredients = s.ingredients.filterNot { it.key == key }) }
        rescan()
    }

    suspend fun searchFoods(query: String): List<FoodEntity> =
        if (query.isBlank()) emptyList() else foods.search(query.trim()).first()

    /** Allergen engine over the name and every ingredient, with the normal ingredient rules. */
    private fun rescan() {
        viewModelScope.launch {
            val s = _state.value
            val scan = recipes.scan(s.name, s.ingredients)
            _state.update { it.copy(scan = scan) }
        }
    }

    fun save() {
        val s = _state.value
        if (s.name.isBlank()) {
            _state.update { it.copy(error = NAME_ERROR) }
            return
        }
        viewModelScope.launch {
            val saved = recipes.save(
                RecipeSaveRequest(
                    id = s.id, name = s.name, servings = s.servings.toIntOrNull() ?: 1,
                    totalMinutes = s.minutes.toIntOrNull() ?: 0,
                    steps = RecipeEditing.stepsFromText(s.stepsText),
                    ingredients = s.ingredients, sourceUrl = s.sourceUrl, fallbackNutrition = s.carried,
                    notes = s.notes,
                ),
            )
            _state.update { it.copy(savedId = saved.id, error = null) }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    private companion object {
        const val NAME_ERROR = "Give the recipe a name."
    }
}

/**
 * Back from the recipe editor, from the system back and the top bar alike. With typed changes that are not saved it asks
 * "Discard changes?" first (Keep editing or Discard); with none it leaves at once. Returns the back action to give the top bar.
 */
@Composable
fun rememberRecipeEditorBack(viewModel: RecipeEditorViewModel, onLeave: () -> Unit): () -> Unit {
    var asking by remember { mutableStateOf(false) }
    val back: () -> Unit = { if (viewModel.hasUnsavedChanges()) asking = true else onLeave() }
    BackHandler { back() }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Discard changes?") },
            text = { Text("This recipe has changes that are not saved.") },
            confirmButton = { TextButton(onClick = { asking = false; onLeave() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Keep editing") } },
        )
    }
    return back
}

@Composable
fun RecipeEditorScreen(
    recipeId: String?,
    contentPadding: PaddingValues,
    onDone: (savedId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RecipeEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val volumeUnit by viewModel.volumeUnit.collectAsStateWithLifecycle()
    LaunchedEffect(recipeId) { viewModel.start(recipeId) }
    LaunchedEffect(state.savedId) { state.savedId?.let(onDone) }
    var sheetFor by remember { mutableStateOf<IngredientDraft?>(null) }
    var adding by remember { mutableStateOf(false) }

    if (!state.loaded) return
    val servings = state.servings.toIntOrNull() ?: 1
    val servingsProblem = com.zeroindex.intake.domain.nutrition.QuantityLimits.recipeServingsProblem(state.servings)
    val macros = RecipeEditing.macros(state.ingredients, servings)

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(contentPadding).padding(horizontal = IntakeSpacing.ScreenGutter),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SubCopy("Add the ingredients and steps. Nothing is filled in for you.")
        OutlinedTextField(state.name, viewModel::setName, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                state.servings, viewModel::setServings, label = { Text("Servings") }, singleLine = true,
                isError = servingsProblem != null, supportingText = { if (servingsProblem != null) Text(servingsProblem) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                state.minutes, viewModel::setMinutes, label = { Text("Total minutes") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
            )
        }

        IntakeCard {
            Text("Ingredients", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            if (state.ingredients.isEmpty()) {
                Text("None yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Group headings stay between the rows, as they will read on the recipe screen.
            IngredientSections.of(state.ingredients) { it.group }.forEach { section ->
                section.label?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                }
                section.items.forEach { d ->
                    IngredientRow(d, volumeUnit, onEdit = { sheetFor = d }, onRemove = { viewModel.removeIngredient(d.key) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            LineButton(
                onClick = { adding = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Add ingredients") }
        }

        // With servings not valid there is no per-serving figure; the card says so rather than dividing by a stale count.
        if (servingsProblem == null) MacroSummary(macros, servings, state.carried) else IntakeCard {
            Text("Per serving", style = MaterialTheme.typography.titleMedium)
            Text(com.zeroindex.intake.domain.nutrition.MacroFormat.PLACEHOLDER, style = MaterialTheme.typography.bodyMedium)
        }
        AllergenChips(state.scan, ingredientLineCount = state.ingredients.size, readLineCount = state.ingredients.count { it.allergenTags.isNotBlank() })

        OutlinedTextField(
            state.stepsText, viewModel::setSteps,
            label = { Text("Steps, one per line") }, minLines = 4, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            state.notes, viewModel::setNotes,
            label = { Text("Notes (storage, swaps, tips)") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
        )

        state.error?.let { SandNote(it) }
        Button(
            onClick = viewModel::save,
            enabled = servingsProblem == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text(if (state.id == null) "Save recipe" else "Save changes") }
        Spacer(Modifier.height(24.dp))
    }

    if (adding || sheetFor != null) {
        IngredientSheet(
            initial = sheetFor,
            newKey = viewModel::newKey,
            search = viewModel::searchFoods,
            onDismiss = { adding = false; sheetFor = null },
            onSave = { viewModel.upsertIngredient(it); adding = false; sheetFor = null },
            onPasteLines = { text, group -> viewModel.addLines(text, group); adding = false; sheetFor = null },
            volume = volumeUnit,
        )
    }
}

@Composable
private fun IngredientRow(d: IngredientDraft, volume: com.zeroindex.intake.domain.units.VolumeUnit, onEdit: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onEdit), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(d.lineIn(volume), style = MaterialTheme.typography.bodyMedium)
            Text(
                (d.notCountedReason ?: "Counted in the macros") +
                    // An amount entered in another unit shows the grams the maths used ("about" when the density is not known).
                    (d.grams?.takeIf { d.enteredText != null && it > 0.0 }?.let { " · ${if (d.approximate) "about " else ""}${it.roundToInt()} g" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(
            onClick = onRemove,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Remove ${d.name}" },
        ) { Text("×") }
    }
}

/** Live per-serving macros, with the lines that are left out named rather than hidden. */
@Composable
internal fun MacroSummary(
    macros: com.zeroindex.intake.domain.plan.RecipeMacroResult,
    servings: Int,
    carried: PageNutrition?,
    carriedLabel: String = "Saved with this recipe",
) {
    IntakeCard {
        Text("Per serving", style = MaterialTheme.typography.titleMedium)
        if (macros.isEmpty) {
            if (carried?.kcal != null) {
                Text(
                    "${carried.kcal.roundToInt()} kcal · ${(carried.proteinG ?: 0.0).roundToInt()} g protein · " +
                        "${(carried.carbsG ?: 0.0).roundToInt()} g carbs · ${(carried.fatG ?: 0.0).roundToInt()} g fat",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(carriedLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    "No macros yet. Give an ingredient its grams and macros per 100 g, or pick a food from your list.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val p = macros.perServing
            Text(
                "${p.kcal.roundToInt()} kcal · ${p.protein.roundToInt()} g protein · ${p.carbs.roundToInt()} g carbs · ${p.fat.roundToInt()} g fat",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Split across $servings servings", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!macros.isComplete) {
                SandNote(
                    "Incomplete. Not counted: ${macros.missing.take(8).joinToString()}${if (macros.missing.size > 8) "…" else ""}. " +
                        "The total above is lower than the real dish until these have grams and macros per 100 g.",
                )
            }
        }
    }
}

/** The local engine's verdict for the ingredients, as chips. Never softened by anything on the page. */
@Composable
internal fun AllergenChips(scan: AllergenScanResult, ingredientLineCount: Int = 1, readLineCount: Int = 0) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            scan.contains.isNotEmpty() -> IntakeChip("Contains ${com.zeroindex.intake.domain.allergen.ChipWords.ingredientTerms(scan.contains)}", tone = ChipTone.Bad)
            scan.mayContain.isNotEmpty() -> IntakeChip("May contain ${com.zeroindex.intake.domain.allergen.ChipWords.allergenNames(scan.mayContain)}", tone = ChipTone.Warn)
            // Nothing with no ingredient data reads as passed: an empty recipe says only the name was checked.
            scan.checkLabel.isEmpty() -> {
                val basis = com.zeroindex.intake.domain.allergen.AllergenEvidence.recipeClearBasis(ingredientLineCount, readLineCount)
                if (basis.isCaution) {
                    com.zeroindex.intake.ui.allergen.AllergenChip(com.zeroindex.intake.domain.swap.SwapAllergen.CHECK_LABEL, label = basis.chipText)
                } else {
                    IntakeChip(com.zeroindex.intake.domain.allergen.AllergenEvidence.ClearBasis.LABEL_READ.chipText, tone = ChipTone.Ok, icon = com.zeroindex.intake.ui.theme.IntakeIcons.Check)
                }
            }
        }
        scan.checkLabel.distinctBy { it.matchedTerm }.take(6).forEach { CheckLabelChip(it.reason) }
        if (scan.contains.isNotEmpty() || scan.mayContain.isNotEmpty()) {
            Text(
                "Matched on this phone against your allergens. You can still save it, but it will not log without a warning.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun IngredientSheet(
    initial: IngredientDraft?,
    newKey: () -> String,
    search: suspend (String) -> List<FoodEntity>,
    onDismiss: () -> Unit,
    onSave: (IngredientDraft) -> Unit,
    onPasteLines: (String, String?) -> Unit,
    volume: com.zeroindex.intake.domain.units.VolumeUnit,
) {
    var tab by remember { mutableIntStateOf(if (initial != null && initial.foodId == null) 1 else 0) }
    // One group for whatever this sheet adds or saves; blank is no group.
    var group by remember { mutableStateOf(initial?.group.orEmpty()) }
    val groupOrNull = group.trim().takeIf { it.isNotEmpty() }
    // The sheet is as tall as the screen allows; the status bar padding keeps its top edge below the clock and icons.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), modifier = Modifier.statusBarsPadding()) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).verticalScroll(rememberScrollState())) {
            Text(if (initial == null) "Add ingredients" else "Edit ingredient", style = MaterialTheme.typography.titleMedium)
            // Scrollable, so "From my foods" is never cut to "From my" on a narrow sheet.
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                listOf("From my foods and drinks", "Type it", "Paste a list").forEachIndexed { i, label ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label, maxLines = 1, softWrap = false) })
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                group, { group = it }, label = { Text("Group (optional)") }, singleLine = true,
                supportingText = { Text("For example \"For the Sauce\". Ingredients with the same group sit together.") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            when (tab) {
                0 -> PickFood(initial, newKey, search, volume) { onSave(it.copy(group = groupOrNull)) }
                1 -> TypedIngredient(initial, newKey) { onSave(it.copy(group = groupOrNull)) }
                else -> {
                    var text by remember { mutableStateOf("") }
                    Text(
                        "One ingredient per line, like \"1 ½ cups milk\" or \"200 g chicken breast\". Weights give grams; add macros afterwards to count them. A line starting with ## is a group heading.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(text, { text = it }, minLines = 5, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Button(
                        onClick = { onPasteLines(text, groupOrNull) }, enabled = text.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                    ) { Text("Add these") }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** The amount of an ingredient typed in any unit: the number, the unit chips and what it comes to in grams (marked "about" for a volume with no known density). */
@Composable
private fun AmountInput(
    amountText: String,
    onAmount: (String) -> Unit,
    unit: MeasureUnit,
    onUnit: (MeasureUnit) -> Unit,
    options: List<MeasureUnit>,
    foodName: String?,
    measured: Measured?,
    modifier: Modifier = Modifier,
) {
    val problem = com.zeroindex.intake.domain.nutrition.QuantityLimits.amountProblem(amountText, measured?.grams)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            amountText, { onAmount(NumberInput.decimal(amountText, it, 9)) },
            label = { Text(if (foodName != null) "Amount of $foodName (${unit.label})" else "Amount (${unit.label})") },
            isError = problem != null, supportingText = problem?.let { { Text(it) } },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
        )
        UnitChips(options = options, selected = unit, onSelect = onUnit)
        measured?.let {
            Text(
                (if (it.approximate) "About " else "") + "${it.grams.roundToInt()} g" +
                    if (it.approximate) " (water's density: this food's own is not known)" else "",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PickFood(initial: IngredientDraft?, newKey: () -> String, search: suspend (String) -> List<FoodEntity>, volume: com.zeroindex.intake.domain.units.VolumeUnit, onSave: (IngredientDraft) -> Unit) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<FoodEntity>>(emptyList()) }
    var chosen by remember { mutableStateOf<FoodEntity?>(null) }
    // Any unit: the entered amount and unit are kept for display, the grams (below) are what the nutrition uses.
    var unit by remember { mutableStateOf(MeasureUnit.fromStored(initial?.enteredUnit) ?: MeasureUnit.GRAM) }
    var amountText by remember {
        mutableStateOf(
            (initial?.enteredAmount?.takeIf { initial.enteredUnit != null } ?: initial?.grams)?.let { MeasureConverter.number(it) }.orEmpty(),
        )
    }
    LaunchedEffect(query) { results = search(query) }
    OutlinedTextField(query, { query = it }, label = { Text("Search foods and drinks") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    results.take(12).forEach { f ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable {
                val chosenBefore = chosen
                chosen = f
                if (amountText.isBlank() || (chosenBefore?.id != f.id && initial == null)) {
                    // A drink is asked in the volume unit (about a cup); a food in grams, its serving.
                    val start = com.zeroindex.intake.domain.recipe.DrinkAmountDefault.start(f.drinkCategory != null, f.servingSizeGrams, volume)
                    unit = start.unit
                    amountText = MeasureConverter.number(start.amount)
                }
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.bodyMedium)
                Text("${f.kcalPer100g.roundToInt()} kcal per 100 ${if (f.drinkCategory != null) "ml" else "g"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (chosen?.id == f.id) Text("Picked", style = MaterialTheme.typography.labelMedium)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    chosen?.let { f ->
        val density = MeasureConverter.densityOfFood(f.servingLabel, f.servingSizeGrams, f.drinkCategory != null)
        val pieceGrams = MeasureConverter.pieceGramsFromServing(ServingDisplay.counted(f.servingLabel)?.count, f.servingSizeGrams)
        val options = MeasureUnit.offered(hasPiece = pieceGrams != null, hasServing = true)
        // A unit the newly picked food cannot use (piece of a food with no count) falls back to grams.
        val usable = if (unit in options) unit else MeasureUnit.GRAM
        val typed = amountText.toDoubleOrNull()
        val measured = typed?.let { MeasureConverter.toGrams(it, usable, density, pieceGrams, f.servingSizeGrams) }
        AmountInput(amountText, { amountText = it }, usable, { unit = it }, options, f.name, measured, Modifier.padding(top = 8.dp))
        Button(
            onClick = {
                onSave(
                    IngredientDraft(
                        key = initial?.key ?: newKey(), name = f.name, foodId = f.id, grams = measured?.grams,
                        kcalPer100g = f.kcalPer100g, proteinPer100g = f.proteinPer100g, carbsPer100g = f.carbsPer100g,
                        fatPer100g = f.fatPer100g, allergenTags = f.allergenTags, isDrink = f.drinkCategory != null,
                        // A gram amount stays plain grams; any other unit is kept as entered.
                        enteredAmount = typed?.takeIf { usable != MeasureUnit.GRAM }, enteredUnit = usable.name.takeIf { usable != MeasureUnit.GRAM },
                        approximate = measured?.approximate == true,
                    ),
                )
            },
            enabled = measured != null && com.zeroindex.intake.domain.nutrition.QuantityLimits.gramsProblem(measured.grams) == null,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
        ) { Text("Add") }
    }
}

@Composable
private fun TypedIngredient(initial: IngredientDraft?, newKey: () -> String, onSave: (IngredientDraft) -> Unit) {
    fun fmt(v: Double?) = v?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    // The unit chips cover every weight and volume; "as written" is only for a count word the chips do not have ("2 cloves").
    var qty by remember { mutableStateOf(if (initial?.enteredUnit == null) initial?.quantityText.orEmpty() else "") }
    var unit by remember { mutableStateOf(MeasureUnit.fromStored(initial?.enteredUnit) ?: MeasureUnit.GRAM) }
    var amountText by remember {
        mutableStateOf((initial?.enteredAmount?.takeIf { initial.enteredUnit != null } ?: initial?.grams)?.let { MeasureConverter.number(it) }.orEmpty())
    }
    var kcal by remember { mutableStateOf(fmt(initial?.kcalPer100g)) }
    var protein by remember { mutableStateOf(fmt(initial?.proteinPer100g)) }
    var carbs by remember { mutableStateOf(fmt(initial?.carbsPer100g)) }
    var fat by remember { mutableStateOf(fmt(initial?.fatPer100g)) }
    val dec = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    // No food is matched here, so a volume has no density of its own: water's is used and marked approximate.
    val typed = amountText.toDoubleOrNull()
    val measured = typed?.let { MeasureConverter.toGrams(it, unit) }
    OutlinedTextField(name, { name = it }, label = { Text("Ingredient") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    AmountInput(amountText, { amountText = it }, unit, { unit = it }, MeasureUnit.COMMON, null, measured, Modifier.padding(top = 6.dp))
    OutlinedTextField(
        qty, { qty = it }, label = { Text("Or as written, e.g. 2 cloves (optional)") }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
    )
    Text(
        "Optional: macros per 100 g. With an amount and all four, this ingredient counts in the totals.",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
    )
    // Two by two, so a label such as "Protein" never wraps in a narrow field.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        OutlinedTextField(kcal, { kcal = NumberInput.decimal(kcal, it, 9) }, label = { Text("kcal") }, singleLine = true, keyboardOptions = dec, modifier = Modifier.weight(1f))
        OutlinedTextField(protein, { protein = NumberInput.decimal(protein, it, 9) }, label = { Text("Protein (g)", maxLines = 1) }, singleLine = true, keyboardOptions = dec, modifier = Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        OutlinedTextField(carbs, { carbs = NumberInput.decimal(carbs, it, 9) }, label = { Text("Carbs (g)", maxLines = 1) }, singleLine = true, keyboardOptions = dec, modifier = Modifier.weight(1f))
        OutlinedTextField(fat, { fat = NumberInput.decimal(fat, it, 9) }, label = { Text("Fat (g)", maxLines = 1) }, singleLine = true, keyboardOptions = dec, modifier = Modifier.weight(1f))
    }
    Button(
        onClick = {
            onSave(
                IngredientDraft(
                    key = initial?.key ?: newKey(), name = name.trim(), foodId = null, quantityText = qty.trim(),
                    grams = measured?.grams, kcalPer100g = kcal.toDoubleOrNull(), proteinPer100g = protein.toDoubleOrNull(),
                    carbsPer100g = carbs.toDoubleOrNull(), fatPer100g = fat.toDoubleOrNull(),
                    enteredAmount = typed?.takeIf { unit != MeasureUnit.GRAM }, enteredUnit = unit.name.takeIf { typed != null && unit != MeasureUnit.GRAM },
                    approximate = measured?.approximate == true,
                ),
            )
        },
        enabled = name.isNotBlank() && com.zeroindex.intake.domain.nutrition.QuantityLimits.amountProblem(amountText, measured?.grams) == null &&
            (kcal.toDoubleOrNull() ?: 0.0) <= 900.0 &&
            ((protein.toDoubleOrNull() ?: 0.0) + (carbs.toDoubleOrNull() ?: 0.0) + (fat.toDoubleOrNull() ?: 0.0)) <= 100.5,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
    ) { Text(if (initial == null) "Add" else "Save") }
}
