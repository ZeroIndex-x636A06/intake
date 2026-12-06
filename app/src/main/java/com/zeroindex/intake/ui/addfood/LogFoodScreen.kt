@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.addfood

import com.zeroindex.intake.domain.text.NumberInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import com.zeroindex.intake.ui.components.ChoiceChip
import androidx.compose.foundation.text.KeyboardOptions
import com.zeroindex.intake.ui.components.rememberSyncedText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import com.zeroindex.intake.ui.allergen.badge
import com.zeroindex.intake.domain.food.ServingUnitSwitch
import androidx.compose.foundation.selection.toggleable
import com.zeroindex.intake.domain.food.ServingDisplay
import com.zeroindex.intake.domain.food.MenuServing
import com.zeroindex.intake.ui.components.FoodItemRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.data.foodref.RefFood
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.nutrition.QuickAddField
import com.zeroindex.intake.domain.nutrition.QuickAddLimits
import com.zeroindex.intake.domain.units.PortionUnit
import com.zeroindex.intake.ui.allergen.AllergenChip
import com.zeroindex.intake.ui.allergen.AllergenWarningSheet
import com.zeroindex.intake.ui.allergen.CheckLabelChip
import com.zeroindex.intake.ui.allergen.ProvideCheckLabelTerms
import com.zeroindex.intake.ui.allergen.checkLabelReasonFor
import com.zeroindex.intake.ui.barcode.BarcodeScannerView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.sp
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IconCircleStyle
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.components.ListDivider
import com.zeroindex.intake.ui.components.RowChevron
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.intake
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.images.FoodThumb
import com.zeroindex.intake.ui.images.ThumbTile
import com.zeroindex.intake.ui.motion.SkeletonList
import com.zeroindex.intake.ui.photo.PhotoEstimateFlow
import com.zeroindex.intake.ui.theme.IntakeShape
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.widthIn
import com.zeroindex.intake.data.repository.TemplateSummary
import com.zeroindex.intake.domain.food.LogFoodHome
import com.zeroindex.intake.domain.nutrition.LogFoodHeader
import com.zeroindex.intake.ui.screens.templates.MealTemplatesViewModel
import com.zeroindex.intake.domain.drinks.DrinkCategory
import com.zeroindex.intake.domain.food.ManualAllergens
import com.zeroindex.intake.domain.units.MeasureConverter
import com.zeroindex.intake.domain.units.MeasureUnit
import com.zeroindex.intake.ui.components.UnitChips
import com.zeroindex.intake.ui.screens.drinks.DrinksScreen

/** "Breakfast", "Lunch", "Dinner", "Snacks": the slot chip's words. */
internal fun slotWord(slot: MealSlot): String = when (slot) {
    MealSlot.BREAKFAST -> "Breakfast"
    MealSlot.LUNCH -> "Lunch"
    MealSlot.DINNER -> "Dinner"
    MealSlot.SNACK -> "Snacks"
    MealSlot.DRINKS -> "Drinks"
}

/**
 * Log food, a full-screen task (IA 5b, Option A): the search field with Photo (AI) and Scan beside it, and below it the lists a
 * person logs from (recent, their own foods, drinks, meal templates, recipes, Quick calories) until they type, then the results.
 * There is no tab row. Drinks are found and logged here like foods, into the same meal; "More drinks" opens the Drinks page for
 * that meal. The meal is in the title when the person picked it ("Add to Lunch"); when it was picked by the clock, a quiet line
 * says "Adding to Lunch" with a way to change it ([LogFoodHeader]). Tapping a result opens Food detail with the meal and time
 * it was opened for; the "+" on a row logs that food's own serving at once. The allergen check runs before anything is saved,
 * on every path.
 *
 * It is registered once at the root of the nav graph, so Today and Nutrition open the same screen.
 */
@Composable
fun LogFoodScreen(
    slot: MealSlot,
    mealChosen: Boolean,
    loggedAtMillis: Long,
    timeChosen: Boolean,
    initialTab: AddFoodTab,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    /** Opens Food detail for the id, for the meal chosen here. */
    onOpenFood: (foodId: String, slot: MealSlot) -> Unit,
    /** Opens the Drinks page for the meal chosen here: what is logged there goes into that meal. */
    onOpenDrinksForMeal: (MealSlot) -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddFoodViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarUp by viewModel.snackbarVisible.collectAsStateWithLifecycle()
    // Saved recipes are found here too (kept in their own view model, so the food search is untouched).
    val recipeVm: RecipeSearchViewModel = hiltViewModel()
    val recipes by recipeVm.state.collectAsStateWithLifecycle()
    // Meal templates log in one tap, through the same path as the Meal templates screen.
    val templatesVm: MealTemplatesViewModel = hiltViewModel()
    val templates by templatesVm.templates.collectAsStateWithLifecycle()
    val templateVerdicts by templatesVm.verdicts.collectAsStateWithLifecycle()
    val templateState by templatesVm.state.collectAsStateWithLifecycle()
    // The text field owns its own state (a TextFieldState): the keyboard edits it directly and nothing the view models
    // compute is ever fed back into it, so fast typing cannot lose letters (Q1-3, Q5a-3). The view models get the words
    // and debounce them; the lists below follow `queryText`, which waits for a pause in typing so a burst of keys does
    // not rebuild them per key (Q5a-4).
    val search = rememberSyncedText(
        external = null,
        onChange = { text ->
            viewModel.setQuery(text)
            recipeVm.setQuery(text)
        },
        initial = viewModel.currentQuery,
    )
    val queryText = search.settled
    LaunchedEffect(Unit) { recipeVm.setQuery(search.text) }
    var mealSlot by rememberSaveable { mutableStateOf(slot) }

    LaunchedEffect(initialTab) { viewModel.selectTab(initialTab) }
    // Scan, Photo and Quick calories sit on top of the search: back returns to it (unless Log food was opened on that mode).
    androidx.activity.compose.BackHandler(enabled = state.tab != AddFoodTab.SEARCH && state.tab != initialTab) {
        viewModel.selectTab(AddFoodTab.SEARCH)
    }

    // Adopts a USDA or Open Food Facts result into the person's foods, then opens its detail.
    val openEntity: (FoodEntity) -> Unit = { food -> onOpenFood(food.id, mealSlot) }

    ProvideCheckLabelTerms(state.checkLabelTerms) {
        Column(
            modifier
                .fillMaxSize()
                // While a snackbar is up, the last row can still be scrolled above it (it covers the "+" of the row below).
                .padding(
                    top = contentPadding.calculateTopPadding(),
                    bottom = contentPadding.calculateBottomPadding() + if (snackbarUp) com.zeroindex.intake.ui.SnackbarClearance else 0.dp,
                ),
        ) {
            // A meal the person did not pick is named in one quiet line, with a way to change it.
            val header = LogFoodHeader.of(mealChosen, slotWord(mealSlot), loggedAtMillis)
            header.mealLine?.let { line ->
                MealLine(line, mealSlot, onPick = { mealSlot = it })
            }
            // A day that is not today is named, so a past day is never logged to by mistake.
            header.dayLine?.let { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp),
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state.tab) {
                    AddFoodTab.SEARCH, AddFoodTab.MY_FOODS -> SearchTab(
                        state = state,
                        query = queryText,
                        field = search.box,
                        onClear = { search.edit("") },
                        onSearchRemote = viewModel::searchRemote,
                        onOpen = openEntity,
                        onQuickAdd = { food -> viewModel.quickAddDefault(food, mealSlot, loggedAtMillis, timeChosen) },
                        onChooseRef = { ref -> viewModel.chooseRef(ref) { food, _ -> openEntity(food) } },
                        onChooseOff = { food -> viewModel.chooseOff(food, openEntity) },
                        onLogMenu = { row -> viewModel.logMenuItem(row, mealSlot, loggedAtMillis, timeChosen) },
                        recipes = recipes,
                        onLogRecipe = { row -> recipeVm.requestLog(row, mealSlot, loggedAtMillis, timeChosen) },
                        templates = templates,
                        templateVerdicts = templateVerdicts,
                        onLogTemplate = { t -> templatesVm.logNow(t, mealSlot, loggedAtMillis, timeChosen) },
                        onOpenMoreDrinks = { onOpenDrinksForMeal(mealSlot) },
                        onOpenPhoto = { viewModel.selectTab(AddFoodTab.PHOTO) },
                        onOpenScan = { viewModel.selectTab(AddFoodTab.BARCODE) },
                        onOpenQuickAdd = { viewModel.selectTab(AddFoodTab.QUICK_ADD) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onCreate = { f ->
                            viewModel.createFood(f.name, f.brand, f.servingGrams, f.servingLabel, f.kcal, f.protein, f.carbs, f.fat, drink = f.drink, allergenKeys = f.allergenKeys, onCreated = openEntity)
                        },
                    )

                    AddFoodTab.BARCODE -> BarcodeTab(
                        state = state,
                        onBarcode = viewModel::onBarcodeScanned,
                        onRescan = viewModel::rescanBarcode,
                        onRetry = viewModel::retryBarcode,
                        onPick = openEntity,
                        onExit = { viewModel.selectTab(AddFoodTab.SEARCH) },
                        onCreateForBarcode = { barcode, f ->
                            viewModel.createFood(f.name, f.brand, f.servingGrams, f.servingLabel, f.kcal, f.protein, f.carbs, f.fat, barcode = barcode, drink = f.drink, allergenKeys = f.allergenKeys, onCreated = openEntity)
                        },
                    )

                    AddFoodTab.PHOTO -> PhotoEstimateFlow(
                        slot = mealSlot,
                        slotLabel = slotWord(mealSlot),
                        loggedAtMillis = loggedAtMillis,
                        timeChosen = timeChosen,
                        onOpenAiSettings = onOpenAiSettings,
                        onManualEntry = { viewModel.selectTab(AddFoodTab.QUICK_ADD) },
                        onDone = onBack,
                        // A label beats a guess: search for the product the photo looks like.
                        onFindProduct = { name ->
                            search.edit(name)
                            viewModel.selectTab(AddFoodTab.SEARCH)
                        },
                    )

                    AddFoodTab.QUICK_ADD -> QuickAddTab(
                        onQuickAdd = { name, kcal, protein, carbs, fat ->
                            viewModel.requestQuickAdd(
                                name = name,
                                macros = Macros(kcal = kcal, protein = protein, carbs = carbs, fat = fat),
                                slot = mealSlot,
                                requestedAt = loggedAtMillis,
                                timeChosen = timeChosen,
                                onLogged = onBack,
                            )
                        },
                    )
                }
            }
            if (com.zeroindex.intake.domain.allergen.AllergenBadgeVisibility.showCheckNote(com.zeroindex.intake.ui.allergen.LocalAllergenProfileEmpty.current)) {
                Text(
                    "Allergen check runs before saving.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 6.dp),
                )
            }
            // Opened from a meal: its items and kcal so far, Done (back to the Meal screen) and "Added ... Undo" after each add.
            MealBarHost(slot = mealSlot, onDone = onBack)
        }
    }

    PendingLogSheets(state, viewModel, recipeVm, mealSlot, loggedAtMillis, timeChosen, onQuickAddLogged = onBack)

    // A template that matches the allergen profile waits here, exactly as on the Meal templates screen.
    templateState.pending?.let { p ->
        AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(mealSlot.name),
            foodName = p.summary.template.name,
            scan = p.check.scan,
            ingredientText = p.check.allFoods.joinToString(", "),
            onDismiss = templatesVm::dismissPending,
            onLogAnyway = templatesVm::confirmPending,
        )
    }
}

/**
 * The allergen sheets for a log that is waiting on an answer: a saved recipe, then a food, quick add or menu item. Nothing is
 * written until it is answered (SPEC §7.2). Shared by Log food and My Foods and Drinks.
 */
@Composable
internal fun PendingLogSheets(
    state: AddFoodUiState,
    viewModel: AddFoodViewModel,
    recipeVm: RecipeSearchViewModel,
    mealSlot: MealSlot,
    loggedAtMillis: Long,
    timeChosen: Boolean,
    onQuickAddLogged: () -> Unit,
) {
    val pendingRecipe by recipeVm.pending.collectAsStateWithLifecycle()
    // A recipe serving that matches the allergen profile waits here, exactly as a food does.
    pendingRecipe?.let { pending ->
        AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(mealSlot.name),
            foodName = pending.name,
            scan = pending.scan,
            ingredientText = pending.ingredientText,
            onDismiss = recipeVm::dismissPending,
            onLogAnyway = { recipeVm.confirmPending(mealSlot, loggedAtMillis, timeChosen) },
        )
    }

    // SPEC §7.2: nothing is written until this is answered.
    state.pendingLog?.let { pending ->
        AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(mealSlot.name),
            foodName = pending.name,
            scan = pending.scan,
            ingredientText = pending.food?.allergenTags?.takeIf { it.isNotBlank() },
            foodDetail = pending.grams?.let { grams ->
                val food = pending.food
                if (food != null) {
                    "${state.portionUnit.format(grams)} · " +
                        "${(food.kcalPer100g * grams / 100.0).roundToInt()} kcal · " +
                        "${(food.proteinPer100g * grams / 100.0).roundToInt()} g protein"
                } else {
                    null
                }
            },
            onDismiss = viewModel::dismissPendingLog,
            onLogAnyway = { viewModel.confirmPendingLog(mealSlot, loggedAtMillis, timeChosen) { if (pending.food == null) onQuickAddLogged() } },
        )
    }
}

/** "Adding to Lunch · Change": where this goes, quiet text that opens the meal picker. Not a tab. */
@Composable
private fun MealLine(line: String, current: MealSlot, onPick: (MealSlot) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = IntakeSpacing.ScreenGutter)) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .clip(IntakeShape.Pill)
                .clickable(onClickLabel = "Change meal") { open = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$line \u00b7 ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(LogFoodHeader.CHANGE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MealSlot.MEALS.forEach { s ->
                DropdownMenuItem(
                    text = { Text(slotWord(s), fontWeight = if (s == current) androidx.compose.ui.text.font.FontWeight.SemiBold else null) },
                    onClick = { onPick(s); open = false },
                )
            }
        }
    }
}

/**
 * The allergen chip of one result row, from any source. A clear result on a packaged product that lists no
 * ingredients and no allergens is not "No allergens": the chip says the list is missing (docs/ALLERGENS.md).
 */
@Composable
internal fun RowAllergenChip(allergen: RowAllergen) {
    // With nothing avoided, the clear, "no ingredient list", soft and "checking" badges are not drawn; a warning always is.
    val badge = when {
        allergen.checking -> com.zeroindex.intake.domain.allergen.AllergenBadgeVisibility.Badge.CHECKING
        allergen.cautionClear -> com.zeroindex.intake.domain.allergen.AllergenBadgeVisibility.Badge.CLEAR_NEEDS_LABEL
        else -> allergen.verdict.badge()
    }
    if (!com.zeroindex.intake.ui.allergen.showAllergenBadge(badge)) return
    if (allergen.checking) {
        // Neutral: neither a warning nor a clear. The verdict is on its way.
        CheckingChip()
    } else if (allergen.cautionClear) {
        AllergenChip(com.zeroindex.intake.domain.swap.SwapAllergen.CHECK_LABEL, label = allergen.basis.chipText)
    } else {
        AllergenChip(allergen.verdict, allergen.detail, label = allergen.traceLabel)
    }
}

@Composable
private fun CheckingChip() {
    // Neutral and worded: "Checking…" is never blank and never green.
    IntakeChip("Checking\u2026", modifier = Modifier.semantics { contentDescription = "Checking allergens" })
}

// ---- Grouped result rows (DESIGN-V6 b.8): one card per source, built from light rows ----

private val GroupTopShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
private val GroupBottomShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)

/**
 * Draws a lazy row as one slice of its source's card: gutter on both sides, `card` fill, the group's first row rounded on top
 * and its last at the bottom. Rows stay separate lazy items (so the list stays lazy) and cost one background each.
 */
@Composable
internal fun Modifier.groupRow(index: Int, count: Int, gutter: Boolean = true): Modifier {
    val shape = when {
        count <= 1 -> IntakeShape.Card
        index == 0 -> GroupTopShape
        index == count - 1 -> GroupBottomShape
        else -> RectangleShape
    }
    val base = if (gutter) this.padding(horizontal = IntakeSpacing.ScreenGutter) else this
    return (if (shape === RectangleShape) base else base.clip(shape)).background(MaterialTheme.colorScheme.surface)
}

/** The divider above every row but the first of a group. */
@Composable
internal fun GroupDivider(index: Int) {
    if (index > 0) ListDivider()
}

/** The row's "+" (44 dp hit area, one icon, no surface). */
@Composable
private fun RowPlus(description: String, onClick: () -> Unit) {
    IconCircleButton(IntakeIcons.Plus, description, onClick, style = IconCircleStyle.Clear)
}

/**
 * Result rows. The name over its portion and energy, the allergen chip (when the person avoids anything) and a "+" that logs
 * one serving. Tapping the row opens Food detail. Light on purpose: a photo tile only when the food has a picture, no
 * surface or icon otherwise.
 */
@Composable
private fun FoodRow(
    food: FoodEntity,
    isSafe: Boolean,
    allergen: RowAllergen?,
    onOpen: (FoodEntity) -> Unit,
    onQuickAdd: ((FoodEntity) -> Unit)?,
    onToggleFavorite: ((FoodEntity) -> Unit)? = null,
    unit: PortionUnit = PortionUnit.GRAMS,
    index: Int = 0,
    count: Int = 1,
    volume: com.zeroindex.intake.domain.units.VolumeUnit = com.zeroindex.intake.domain.units.VolumeUnit.MILLILITRES,
    lastMl: Double? = null,
) {
    val isDrink = food.drinkCategory != null
    // A drink reads at the size the Drinks page uses: last logged, else its serving.
    val drinkMl = if (isDrink) com.zeroindex.intake.domain.drinks.DrinkSizes.defaultMl(lastMl, food.servingSizeGrams) else null
    val perServing = (drinkMl ?: food.servingSizeGrams) / 100.0
    Column(Modifier.groupRow(index, count)) {
        GroupDivider(index)
        // The same row the Meal screen's list uses: photo, name, "brand · serving · kcal".
        FoodItemRow(
            name = food.name,
            meta = ServingDisplay.meta(
                brand = food.brand,
                // A drink's serving is a volume in the person's unit ("1 tbsp (15 ml)"), not grams.
                serving = if (isDrink) {
                    if (lastMl != null && lastMl > 0) volume.format(lastMl) else ServingDisplay.drinkLine(food.servingLabel, food.servingSizeGrams, volume)
                }
                else ServingDisplay.line(food.servingLabel, food.servingSizeGrams, 1.0) { unit.format(it) },
                kcal = (food.kcalPer100g * perServing).roundToInt(),
            ),
            imageUrl = food.imageUrl,
            drinkCategory = food.drinkCategory,
            modifier = Modifier
                .heightIn(min = IntakeSpacing.ListRowMinHeight)
                .clickable(onClickLabel = "Open ${food.name}") { onOpen(food) }
                .padding(start = IntakeSpacing.ListRowPadH, end = 4.dp, top = 10.dp, bottom = 10.dp),
            nameTrailing = {
                // One signal: the tick is a "safe" mark, so it never sits beside a chip that says the name was the
                // only thing checked, an ingredient list is missing, or anything is flagged or still checking.
                val chipAllowsTick = allergen == null || allergen.allowsSafeTick
                // A small cup marks a drink in every list, so a drink is never mistaken for a food.
                if (isDrink) {
                    Spacer(Modifier.size(5.dp))
                    Icon(IntakeIcons.CupFilled, contentDescription = "Drink", tint = MaterialTheme.intake.water, modifier = Modifier.size(IconSize.ExtraSmall))
                }
                if (isSafe && chipAllowsTick) {
                    Spacer(Modifier.size(5.dp))
                    Icon(
                        imageVector = IntakeIcons.Check,
                        contentDescription = "Logged before with no allergen flag",
                        tint = MaterialTheme.intake.ok,
                        modifier = Modifier.size(IconSize.ExtraSmall),
                    )
                }
            },
            below = {
                if (allergen != null) {
                    Spacer(Modifier.size(4.dp))
                    RowAllergenChip(allergen)
                } else {
                    // Soft tier: shown beside the safe check too (docs/ALLERGENS.md).
                    checkLabelReasonFor(food.name)?.let { reason ->
                        Spacer(Modifier.size(4.dp))
                        CheckLabelChip(reason)
                    }
                }
            },
            trailing = {
                if (onToggleFavorite != null) {
                    IconButton(onClick = { onToggleFavorite(food) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = if (food.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = if (food.isFavorite) "Remove ${food.name} from favourites" else "Add ${food.name} to favourites",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                if (onQuickAdd != null) {
                    RowPlus(if (isDrink) (if (lastMl != null && lastMl > 0) "Add ${volume.format(lastMl)} of ${food.name}" else "Add one ${food.servingLabel} of ${food.name}") else "Log one serving of ${food.name}") { onQuickAdd(food) }
                }
            },
        )
    }
}

@Composable
private fun SearchTab(
    state: AddFoodUiState,
    /** The words the results follow (settled, not per keystroke). */
    query: String,
    field: androidx.compose.foundation.text.input.TextFieldState,
    onClear: () -> Unit,
    onSearchRemote: () -> Unit,
    onOpen: (FoodEntity) -> Unit,
    onQuickAdd: (FoodEntity) -> Unit,
    onChooseRef: (RefFood) -> Unit,
    onChooseOff: (FoodEntity) -> Unit,
    onLogMenu: (MenuRow) -> Unit,
    recipes: RecipeSearchUi,
    onLogRecipe: (RecipeRowUi) -> Unit,
    templates: List<TemplateSummary>,
    templateVerdicts: Map<String, RowAllergen>,
    onLogTemplate: (TemplateSummary) -> Unit,
    onOpenMoreDrinks: () -> Unit,
    onOpenPhoto: () -> Unit,
    onOpenScan: () -> Unit,
    onOpenQuickAdd: () -> Unit,
    onToggleFavorite: (FoodEntity) -> Unit,
    onCreate: (NewFoodForm) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    // The source filter over the result sections below (client side; the searches themselves are unchanged).
    var sourceFilter by rememberSaveable { mutableStateOf(SourceFilter.All) }
    if (creating) {
        CreateFoodForm(
            heading = "Create a food or drink",
            note = "Enter the numbers for one serving as they appear on the label.",
            initialName = field.text.toString().trim(),
            portionUnit = state.portionUnit,
            onCancel = { creating = false },
            onCreate = { form ->
                onCreate(form)
                creating = false
            },
        )
        return
    }

    // Read through derivedStateOf so only a change between empty and not empty (not every key) recomposes the icon.
    val hasText by remember(field) { androidx.compose.runtime.derivedStateOf { field.text.isNotEmpty() } }
    Column(Modifier.fillMaxSize()) {
        // The search field and, beside it, the Photo (AI) and Scan buttons: in the same row, so none can cover another.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                state = field,
                placeholder = { Text("Search", style = MaterialTheme.typography.bodyLarge, maxLines = 1) },
                leadingIcon = { Icon(IntakeIcons.Search, contentDescription = null, modifier = Modifier.size(IconSize.Default)) },
                trailingIcon = {
                    if (hasText) {
                        IconCircleButton(IntakeIcons.Close, "Clear the search", onClear, style = IconCircleStyle.Clear)
                    }
                },
                lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge,
                shape = IntakeShape.Pill,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.weight(1f),
            )
            SearchActionPill(onClickLabel = "Estimate a meal from a photo (AI)", onClick = onOpenPhoto) {
                Icon(IntakeIcons.Camera, contentDescription = "Photo estimate", modifier = Modifier.size(IconSize.Default))
                IntakeChip("AI", tone = ChipTone.Ai, small = true)
            }
            SearchActionPill(onClickLabel = "Scan a barcode", onClick = onOpenScan) {
                Icon(IntakeIcons.Scan, contentDescription = "Scan a barcode", modifier = Modifier.size(IconSize.Default))
            }
        }

        if (query.isNotBlank()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = IntakeSpacing.ScreenGutter),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceFilter.entries.forEach { f -> ChoiceChip(f.label, sourceFilter == f, { sourceFilter = f }) }
            }
        }

        if (query.isBlank()) {
            if (!state.loaded || !recipes.loaded) {
                // Not read yet: say nothing rather than "Nothing logged yet" (Q1-7).
                Box(Modifier.fillMaxSize())
                return@Column
            }
            LogFoodHomeList(
                state = state,
                recipes = recipes,
                templates = templates,
                templateVerdicts = templateVerdicts,
                onOpen = onOpen,
                onQuickAdd = onQuickAdd,
                onToggleFavorite = onToggleFavorite,
                onLogRecipe = onLogRecipe,
                onLogTemplate = onLogTemplate,
                onOpenMoreDrinks = onOpenMoreDrinks,
                onOpenQuickAdd = onOpenQuickAdd,
            )
            return@Column
        }

        val offLoading = state.offState == OffUiState.Loading
        val offResults = (state.offState as? OffUiState.Results)?.foods.orEmpty()
        val usdaApiResults = (state.searchState as? SearchState.Remote)?.results.orEmpty()
        val nothingYet = state.localResults.isEmpty() && state.refResults.isEmpty() &&
            offResults.isEmpty() && usdaApiResults.isEmpty() && state.menuRows.isEmpty() && recipes.results.isEmpty()
        // The Open Food Facts failure copy names sources only when some are on screen above it (QA Q1-23).
        val anySourceAbove = state.localResults.isNotEmpty() || state.refResults.isNotEmpty() ||
            state.menuRows.isNotEmpty() || recipes.results.isNotEmpty()

        // Results arrive above rows that are already on screen (the phone's own foods and the offline database come in
        // over the Open Food Facts section), and a lazy list stays on the row it was showing. Without this the best
        // matches end up off the top of the screen.
        val resultsState = androidx.compose.foundation.lazy.rememberLazyListState()
        androidx.compose.runtime.LaunchedEffect(query, state.localResults.size, state.refResults.size) {
            // A forced remeasure of the whole list: skipped when it is already at the top.
            if (resultsState.firstVisibleItemIndex != 0 || resultsState.firstVisibleItemScrollOffset != 0) resultsState.scrollToItem(0)
        }
        val showMine = sourceFilter == SourceFilter.All || sourceFilter == SourceFilter.Mine
        val showRecipes = sourceFilter == SourceFilter.All || sourceFilter == SourceFilter.Recipes
        val showUsda = sourceFilter == SourceFilter.All || sourceFilter == SourceFilter.Usda
        val showOff = sourceFilter == SourceFilter.All || sourceFilter == SourceFilter.Off
        // Sources in order: this phone, the offline USDA database, Open Food Facts, the USDA API.
        LazyColumn(state = resultsState, modifier = Modifier.fillMaxSize()) {
            if (showMine && state.localResults.isNotEmpty()) {
                item(key = "h-local") { SourceHeader("On this phone") }
                itemsIndexed(items = state.localResults, key = { _, it -> "l-${it.id}" }) { i, food ->
                    FoodRow(food, food.id in state.safeFoodIds, state.chipFor(food.id), onOpen, onQuickAdd, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = state.localResults.size)
                }
            }

            // Saved recipes: on this phone, one serving through the recipe logging path.
            if (showRecipes && recipes.results.isNotEmpty()) {
                item(key = "h-recipes") { RecipeSourceHeader("Recipes (saved on this phone)") }
                itemsIndexed(items = recipes.results, key = { _, it -> "rcp-${it.recipe.id}" }) { i, row -> RecipeLogRow(row, onLogRecipe, i, recipes.results.size) }
            }

            // Imported restaurant menus: on this phone, logged per serving with the item's own numbers.
            if (showMine && state.menuRows.isNotEmpty()) {
                item(key = "h-menu") { SourceHeader("Restaurant menus (imported, works offline)") }
                itemsIndexed(items = state.menuRows, key = { _, it -> "m-${it.hit.item.id}" }) { i, row ->
                    MenuItemRow(row, onLogMenu, state.portionUnit, i, state.menuRows.size)
                }
            }

            if (showUsda && state.refResults.isNotEmpty()) {
                item(key = "h-ref") { SourceHeader("Food database (USDA, works offline)") }
                itemsIndexed(items = state.refResults, key = { _, it -> "r-${it.id}" }) { i, ref ->
                    RefFoodRow(ref, state.refChipFor(ref.id), state.portionUnit, onChooseRef, i, state.refResults.size)
                }
            }

            when (if (showOff) state.offState else OffUiState.Hidden) {
                OffUiState.Hidden -> Unit
                OffUiState.Loading -> item(key = "off-loading") {
                    Column {
                        SourceHeader("Packaged foods (Open Food Facts)")
                        Text(
                            "Searching Open Food Facts...",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 4.dp),
                        )
                        SkeletonList(modifier = Modifier.padding(horizontal = IntakeSpacing.ScreenGutter), rows = 3, rowHeight = 52.dp, label = "Searching Open Food Facts")
                    }
                }
                is OffUiState.Results -> if (offResults.isNotEmpty()) {
                    item(key = "h-off") { SourceHeader("Packaged foods (Open Food Facts)") }
                    itemsIndexed(items = offResults, key = { _, it -> "o-${it.id}" }) { i, food ->
                        FoodRow(food, false, state.chipFor(food.id), onChooseOff, null, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = offResults.size)
                    }
                }
                OffUiState.Failed -> item(key = "off-failed") {
                    Column {
                        SourceHeader("Packaged foods (Open Food Facts)")
                        DegradedMessage(
                            if (anySourceAbove) "Open Food Facts could not be reached. The sources above still work."
                            else "Open Food Facts could not be reached. Check your connection and try again.",
                        )
                    }
                }
            }

            // The USDA API is an extra for people who have set a key; it is never required.
            if (showUsda && state.hasUsdaKey) {
                item(key = "usda-api") {
                    when (val search = state.searchState) {
                        SearchState.Idle -> LineButton(
                            onClick = onSearchRemote,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp).heightIn(min = IntakeSpacing.TouchTarget),
                        ) { Text("Also search USDA online (your key)") }
                        SearchState.Loading -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text("Searching USDA...", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.size(8.dp))
                            SkeletonList(rows = 3, rowHeight = 52.dp, label = "Searching USDA")
                        }
                        is SearchState.Remote -> Unit
                        SearchState.NeedsKey -> Unit
                        SearchState.NoResults -> DegradedMessage("USDA online had nothing for that.")
                        is SearchState.Failed -> DegradedMessage(search.message)
                    }
                }
                if (usdaApiResults.isNotEmpty()) {
                    item(key = "h-usda") { SourceHeader("USDA online (your key), saved to this phone") }
                    itemsIndexed(items = usdaApiResults, key = { _, it -> "u-${it.id}" }) { i, food ->
                        FoodRow(food, false, state.chipFor(food.id), onOpen, onQuickAdd, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = usdaApiResults.size)
                    }
                }
            }

            val typed = query.trim()
            val shownCount = (if (showMine) state.localResults.size + state.menuRows.size else 0) +
                (if (showRecipes) recipes.results.size else 0) +
                (if (showUsda) state.refResults.size + usdaApiResults.size else 0) +
                (if (showOff) offResults.size else 0)
            if (sourceFilter != SourceFilter.All && shownCount == 0 && !nothingYet && !(showOff && offLoading)) {
                item(key = "filter-empty") {
                    Text(
                        "Nothing matches \"$typed\" in this source. Choose All sources to see every match.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(IntakeSpacing.ScreenGutter),
                    )
                }
            }
            if (nothingYet && !offLoading) {
                item(key = "create") {
                    Column(Modifier.padding(IntakeSpacing.ScreenGutter)) {
                        Text(
                            "Nothing matches \"$typed\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = IntakeSpacing.TouchTarget)) { Text("Create a food or drink") }
                    }
                }
            } else if (!nothingYet) {
                item(key = "create-small") {
                    LineButton(
                        onClick = { creating = true },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp).heightIn(min = IntakeSpacing.TouchTarget),
                    ) { Text("Not here? Create \"$typed\"") }
                }
            }
        }
    }
}

/** The Log food source filter row (mockup v6): a client-side filter over the result sections. */
private enum class SourceFilter(val label: String) {
    All("All sources"), Mine("Mine"), Recipes("Recipes"), Usda("USDA"), Off("OFF"),
}

/** My Foods and Drinks: favourites, what was entered by hand (foods and custom drinks), and "Add a food or drink by hand". */
@Composable
internal fun MyFoodsTab(
    state: AddFoodUiState,
    /** Opens straight on the create form with "This is a drink" on (from Drinks > Add a drink that is not here). */
    startWithDrinkForm: Boolean,
    onFormClosed: () -> Unit,
    recipes: List<RecipeRowUi>,
    recipesLoaded: Boolean,
    onLogRecipe: (RecipeRowUi) -> Unit,
    onOpen: (FoodEntity) -> Unit,
    onQuickAdd: (FoodEntity) -> Unit,
    onToggleFavorite: (FoodEntity) -> Unit,
    onCreate: (NewFoodForm) -> Unit,
) {
    var creating by remember { mutableStateOf(startWithDrinkForm) }

    if (creating) {
        CreateFoodForm(
            heading = "New food or drink",
            initialDrink = startWithDrinkForm,
            note = "Enter the numbers for one serving as they appear on the label.",
            portionUnit = state.portionUnit,
            onCancel = { creating = false; onFormClosed() },
            onCreate = { form ->
                onCreate(form)
                creating = false
                onFormClosed()
            },
        )
        return
    }

    var filter by rememberSaveable { mutableStateOf("") }
    val needle = filter.trim().lowercase()
    // A word that starts with what was typed beats a match in the middle of a word ("almo" finds Almond milk before Salmon).
    // Remembered, so a recomposition that changes nothing here does not filter and rank the whole list again.
    val favorites = remember(state.favorites, needle) {
        com.zeroindex.intake.domain.food.NameMatchRank.filterAndRank(state.favorites, needle, { it.name }, { it.brand.orEmpty() })
    }
    val mine = remember(state.myFoods, state.favorites, needle) {
        val favoriteIds = state.favorites.mapTo(HashSet()) { it.id }
        com.zeroindex.intake.domain.food.NameMatchRank.filterAndRank(
            state.myFoods.filter { it.id !in favoriteIds }, needle, { it.name }, { it.brand.orEmpty() },
        )
    }
    val myRecipes = remember(recipes, needle) {
        com.zeroindex.intake.domain.food.NameMatchRank.filterAndRank(recipes, needle, { it.recipe.name })
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "add") {
            Column(Modifier.padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    label = { Text("Filter your foods and drinks") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LineButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget)) { Text("Add a food or drink by hand") }
            }
        }
        if (state.loaded && recipesLoaded && favorites.isEmpty() && mine.isEmpty() && myRecipes.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.padding(horizontal = IntakeSpacing.ScreenGutter)) {
                    EmptyState(
                        title = if (needle.isEmpty()) "Nothing here yet" else "No match",
                        body = if (needle.isEmpty()) {
                            "Foods you search for, scan or create appear here, and the ones you star."
                        } else {
                            "None of your foods or drinks match \"$filter\"."
                        },
                    )
                }
            }
        }
        if (favorites.isNotEmpty()) {
            item(key = "fav-header") { SourceHeader("Favourites") }
            itemsIndexed(items = favorites, key = { _, it -> "fav-${it.id}" }) { i, food ->
                FoodRow(food, food.id in state.safeFoodIds, state.chipFor(food.id), onOpen, onQuickAdd, onToggleFavorite, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = favorites.size)
            }
        }
        if (mine.isNotEmpty()) {
            item(key = "mine-header") { SourceHeader("My foods and drinks") }
            itemsIndexed(items = mine, key = { _, it -> "mine-${it.id}" }) { i, food ->
                FoodRow(food, food.id in state.safeFoodIds, state.chipFor(food.id), onOpen, onQuickAdd, onToggleFavorite, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = mine.size)
            }
        }
        if (myRecipes.isNotEmpty()) {
            item(key = "recipes-header") { RecipeSourceHeader("Recipes") }
            itemsIndexed(items = myRecipes, key = { _, it -> "mine-recipe-${it.recipe.id}" }) { i, row -> RecipeLogRow(row, onLogRecipe, i, myRecipes.size) }
        }
    }
}

@Composable
private fun SourceHeader(text: String) {
    Eyebrow(text = text, modifier = Modifier.padding(start = IntakeSpacing.ScreenGutter + 4.dp, top = 16.dp, bottom = 8.dp))
}

/**
 * An imported restaurant menu item: name over restaurant and the numbers for one serving, the allergen chip (when the
 * person avoids anything) and a "+" that logs one serving after the allergen check. An item with no ingredient
 * information says so instead of "No allergens".
 */
@Composable
private fun MenuItemRow(row: MenuRow, onLog: (MenuRow) -> Unit, unit: PortionUnit = PortionUnit.GRAMS, index: Int = 0, count: Int = 1) {
    val item = row.hit.item
    Column(Modifier.groupRow(index, count)) {
        GroupDivider(index)
        // The restaurant's stated serving weight when the menu gave one; never a made-up piece count.
        FoodItemRow(
            name = item.name,
            meta = ServingDisplay.meta(
                brand = item.restaurantName,
                serving = ServingDisplay.line(null, MenuServing.grams(item.description), 1.0) { unit.format(it) },
                kcal = item.kcal?.roundToInt(),
            ) + (item.proteinG?.let { " · ${it.roundToInt()} g protein" } ?: ""),
            modifier = Modifier
                .heightIn(min = IntakeSpacing.ListRowMinHeight)
                .padding(start = IntakeSpacing.ListRowPadH, end = 4.dp, top = 10.dp, bottom = 10.dp),
            below = {
                row.allergen?.let {
                    Spacer(Modifier.size(4.dp))
                    RowAllergenChip(it)
                }
            },
            trailing = { RowPlus("Log one serving of ${item.name} from ${item.restaurantName}") { onLog(row) } },
        )
    }
}

/** A bundled USDA food: name, category, and the numbers for its first listed portion. */
@Composable
private fun RefFoodRow(ref: RefFood, allergen: RowAllergen?, unit: PortionUnit, onChoose: (RefFood) -> Unit, index: Int = 0, count: Int = 1) {
    val portion = ref.defaultPortion
    Column(Modifier.groupRow(index, count)) {
        GroupDivider(index)
        // USDA foods have no photo, so no tile. The serving is USDA's own household portion, with its weight.
        FoodItemRow(
            name = ref.name,
            meta = ServingDisplay.meta(
                brand = ref.category,
                serving = com.zeroindex.intake.domain.nutrition.PortionText.withAmount(portion.label, unit.format(portion.grams)),
                kcal = ref.kcalFor(portion.grams).roundToInt(),
            ) + " · ${ref.proteinFor(portion.grams).roundToInt()} g protein",
            modifier = Modifier
                .heightIn(min = IntakeSpacing.ListRowMinHeight)
                .clickable(onClickLabel = "Choose a portion of ${ref.name}") { onChoose(ref) }
                .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = 10.dp),
            below = {
                if (allergen != null) {
                    Spacer(Modifier.size(4.dp))
                    RowAllergenChip(allergen)
                } else {
                    checkLabelReasonFor(ref.name)?.let { reason ->
                        Spacer(Modifier.size(4.dp))
                        CheckLabelChip(reason)
                    }
                }
            },
        )
    }
}

@Composable
private fun BarcodeTab(
    state: AddFoodUiState,
    onBarcode: (String) -> Unit,
    onRescan: () -> Unit,
    onRetry: (String) -> Unit,
    onPick: (FoodEntity) -> Unit,
    onExit: () -> Unit,
    onCreateForBarcode: (String?, NewFoodForm) -> Unit,
) {
    var manualFor by remember { mutableStateOf<String?>(null) }
    val pendingManual = manualFor

    if (pendingManual != null) {
        CreateFoodForm(
            heading = "Add this product",
            note = (if (pendingManual.isNotBlank()) "Barcode $pendingManual. " else "") +
                "Next time you scan this barcode it is found straight away.",
            portionUnit = state.portionUnit,
            onCancel = { manualFor = null },
            onCreate = { form ->
                onCreateForBarcode(pendingManual.takeIf { it.isNotBlank() }, form)
                manualFor = null
            },
        )
        return
    }

    when (val barcode = state.barcodeState) {
        BarcodeState.Idle, BarcodeState.Scanning -> Column(
            // Scrolls, so the manual entry stays reachable on a short screen or with the keyboard open.
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        ) {
            BarcodeScannerView(
                onBarcode = onBarcode,
                onEnterManually = { manualFor = "" },
                onExit = onExit,
            )
        }

        BarcodeState.LookingUp -> Column(Modifier.fillMaxWidth().padding(28.dp)) {
            Text("Looking that barcode up...")
            Spacer(Modifier.size(12.dp))
            SkeletonList(rows = 2, rowHeight = 56.dp, label = "Looking that barcode up")
        }

        is BarcodeState.Found -> Column(Modifier.padding(IntakeSpacing.ScreenGutter)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FoodThumb(barcode.food, size = 64.dp)
                Spacer(Modifier.size(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(barcode.food.name, style = MaterialTheme.typography.titleLarge)
                    barcode.food.brand?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (barcode.fromCache) {
                    "Already on this phone, so no lookup was needed."
                } else {
                    "From Open Food Facts, saved to this phone."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Only when nothing stronger was found: the name match is a nudge, not a verdict.
            if (!barcode.scan.hasAnything) {
                barcode.scan.checkLabel.firstOrNull()?.let {
                    Spacer(Modifier.height(8.dp))
                    CheckLabelChip(it.note)
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onPick(barcode.food) },
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget),
            ) { Text("Choose a portion") }
            LineButton(
                onClick = onRescan,
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget).padding(top = 8.dp),
            ) { Text("Scan another") }
        }

        is BarcodeState.Unknown -> Column(Modifier.padding(IntakeSpacing.ScreenGutter)) {
            Text("Not found in Open Food Facts", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = barcode.reason
                    ?: "Open Food Facts has no record for this barcode. Enter it once and it " +
                        "is yours from then on.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { manualFor = barcode.barcode },
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget),
            ) { Text("Add this product") }
            LineButton(
                onClick = onRescan,
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget).padding(top = 8.dp),
            ) { Text("Scan again") }
        }

        is BarcodeState.LookupFailed -> Column(Modifier.padding(IntakeSpacing.ScreenGutter)) {
            Text("Could not look that up", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = barcode.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onRetry(barcode.barcode) },
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget),
            ) { Text("Try again") }
            LineButton(
                onClick = { manualFor = barcode.barcode },
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget).padding(top = 8.dp),
            ) { Text("Add this product") }
            LineButton(
                onClick = onRescan,
                modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget).padding(top = 8.dp),
            ) { Text("Scan again") }
        }
    }
}

@Composable
private fun DegradedMessage(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(20.dp),
    )
}

/** SPEC §5.4: four number fields, no food record, no name required. */
@Composable
private fun QuickAddTab(onQuickAdd: (String, Double, Double, Double, Double) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    // Typing goes straight into Calories (the keyboard opens with it); a field that must be tapped first lost typed input.
    val kcalFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { kcalFocus.requestFocus() } }

    val kcalError = QuickAddLimits.problem(QuickAddField.KCAL, kcal)
    val proteinError = QuickAddLimits.problem(QuickAddField.PROTEIN, protein)
    val carbsError = QuickAddLimits.problem(QuickAddField.CARBS, carbs)
    val fatError = QuickAddLimits.problem(QuickAddField.FAT, fat)
    val anyError = listOf(kcalError, proteinError, carbsError, fatError).any { it != null }

    Column(
        modifier = Modifier.padding(IntakeSpacing.ScreenGutter).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "For when you already know the numbers. Nothing is added to your food list.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(kcal, { kcal = it }, "Calories", Modifier.weight(1f).focusRequester(kcalFocus), error = kcalError)
            NumberField(protein, { protein = it }, "Protein g", Modifier.weight(1f), error = proteinError)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(carbs, { carbs = it }, "Carbs g", Modifier.weight(1f), error = carbsError)
            NumberField(fat, { fat = it }, "Fat g", Modifier.weight(1f), error = fatError)
        }
        Button(
            onClick = {
                onQuickAdd(
                    name,
                    kcal.toDoubleOrNull() ?: 0.0,
                    protein.toDoubleOrNull() ?: 0.0,
                    carbs.toDoubleOrNull() ?: 0.0,
                    fat.toDoubleOrNull() ?: 0.0,
                )
            },
            enabled = !anyError && kcal.toDoubleOrNull()?.let { it > 0 } == true,
            modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget),
        ) { Text("Log it") }
        Spacer(Modifier.height(8.dp))
    }
}

/** Everything the create form collects: the serving in grams (millilitres for a drink), the numbers for that serving, and the optional extras. */
internal data class NewFoodForm(
    val name: String,
    val brand: String?,
    val servingGrams: Double,
    val servingLabel: String,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val drink: NewDrink? = null,
    val allergenKeys: Set<String> = emptySet(),
)

/**
 * Creates a food or a drink by hand. Marking it a drink makes the serving a volume and adds the category, caffeine and alcohol;
 * the numbers are still stored per 100 (g, or ml for a drink), so any portion in any unit works later. The serving can be typed in
 * any unit (g, oz, ml, tsp, tbsp, fl oz, cup...). Allergens are ticked by hand; ticking can only raise a warning.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CreateFoodForm(
    heading: String,
    note: String,
    onCancel: () -> Unit,
    onCreate: (NewFoodForm) -> Unit,
    initialName: String = "",
    portionUnit: PortionUnit = PortionUnit.GRAMS,
    /** Opens with "This is a drink" on (My Foods and Drinks, or a search that found only drinks). */
    initialDrink: Boolean = false,
) {
    var name by remember { mutableStateOf(initialName) }
    var brand by remember { mutableStateOf("") }
    var isDrink by remember { mutableStateOf(initialDrink) }
    var category by remember { mutableStateOf(DrinkCategory.OTHER) }
    var caffeine by remember { mutableStateOf("") }
    var abv by remember { mutableStateOf("") }
    var allergens by remember { mutableStateOf(setOf<String>()) }
    val foodDefault = if (portionUnit == PortionUnit.OUNCES) MeasureUnit.OUNCE else MeasureUnit.GRAM
    var unit by remember { mutableStateOf(foodDefault) }
    var amount by remember { mutableStateOf(if (portionUnit == PortionUnit.OUNCES) "3.5" else "100") }
    var servingLabel by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var protein by remember { mutableStateOf("") }
    var carbs by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }

    // A drink's serving is a volume, counted 1 g per ml everywhere in the app; a food in a volume uses water's density and says so.
    val measured = amount.replace(',', '.').toDoubleOrNull()?.let { MeasureConverter.toGrams(it, unit, if (isDrink) MeasureConverter.WATER_DENSITY else null) }
    val grams = measured?.grams
    val valid = name.isNotBlank() && grams != null && grams > 0 && kcal.toDoubleOrNull() != null &&
        (!isDrink || unit.kind == MeasureUnit.Kind.VOLUME)

    Column(
        modifier = Modifier.padding(IntakeSpacing.ScreenGutter).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(heading, style = MaterialTheme.typography.titleMedium)
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // A labelled switch: "This is a drink", on or off, with the reason under it.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = IntakeSpacing.ListRowMinHeight)
                .toggleable(value = isDrink, role = Role.Switch) { on ->
                    isDrink = on
                    // Move to a unit that fits: a drink is a volume, a food goes back to its weight.
                    unit = if (on) MeasureUnit.MILLILITRE else foodDefault
                    amount = if (on) "240" else if (portionUnit == PortionUnit.OUNCES) "3.5" else "100"
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("This is a drink", style = MaterialTheme.typography.titleMedium)
                Text("A drink is served by volume, shows in Drinks and counts toward water.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(checked = isDrink, onCheckedChange = null)
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = brand,
            onValueChange = { brand = it },
            label = { Text("Brand (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (isDrink) {
            Eyebrow("Kind of drink")
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DrinkCategory.entries.forEach { c -> ChoiceChip(c.label, c == category, { category = c }) }
            }
        }
        Eyebrow(if (isDrink) "Serving size" else "Serving size")
        UnitChips(
            options = if (isDrink) MeasureUnit.COMMON.filter { it.kind == MeasureUnit.Kind.VOLUME } else MeasureUnit.COMMON,
            selected = unit,
            // The amount follows the unit (240 ml is 16.23 tbsp), or resets to 1 when it cannot carry over: never "240 tbsp".
            onSelect = { next -> amount = ServingUnitSwitch.convert(amount, unit, next); unit = next },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(amount, { amount = it }, "Serving (${unit.label})", Modifier.weight(1f))
            OutlinedTextField(
                value = servingLabel,
                onValueChange = { servingLabel = it },
                label = { Text("Serving name") },
                placeholder = { Text(amount.ifBlank { "1" } + " " + unit.label) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        if (grams != null && unit.kind == MeasureUnit.Kind.VOLUME && !isDrink) {
            Text(
                "About ${grams.roundToInt()} g: a volume of a food is counted at water's density unless the food's own is known.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(kcal, { kcal = it }, "Calories", Modifier.weight(1f))
            NumberField(protein, { protein = it }, "Protein g", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField(carbs, { carbs = it }, "Carbs g", Modifier.weight(1f))
            NumberField(fat, { fat = it }, "Fat g", Modifier.weight(1f))
        }
        if (isDrink) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField(caffeine, { caffeine = it }, "Caffeine mg (optional)", Modifier.weight(1f))
                NumberField(abv, { abv = it }, "Alcohol % (optional)", Modifier.weight(1f))
            }
        }
        Eyebrow("Allergens in it (optional)")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ManualAllergens.OPTIONS.forEach { o ->
                ChoiceChip(
                    o.label, o.key in allergens,
                    { allergens = if (o.key in allergens) allergens - o.key else allergens + o.key },
                    role = Role.Checkbox,
                )
            }
        }
        Text(
            "Ticked allergens raise a warning when you log it. Leaving one unticked never says it is safe: check the label.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LineButton(onClick = onCancel, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(
                onClick = {
                    onCreate(
                        NewFoodForm(
                            name = name.trim(),
                            brand = brand.trim().ifBlank { null },
                            servingGrams = grams ?: 100.0,
                            servingLabel = servingLabel.trim().ifBlank { MeasureConverter.text(amount.replace(',', '.').toDoubleOrNull() ?: 1.0, unit) },
                            kcal = kcal.toDoubleOrNull() ?: 0.0,
                            protein = protein.toDoubleOrNull() ?: 0.0,
                            carbs = carbs.toDoubleOrNull() ?: 0.0,
                            fat = fat.toDoubleOrNull() ?: 0.0,
                            drink = if (isDrink) NewDrink(category, caffeine.toDoubleOrNull()?.takeIf { it > 0 }, abv.toDoubleOrNull()?.takeIf { it > 0 }) else null,
                            allergenKeys = allergens,
                        ),
                    )
                },
                enabled = valid,
                modifier = Modifier.weight(1f),
            ) { Text("Save") }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { next -> onValueChange(NumberInput.decimal(value, next, 9)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = error != null,
        supportingText = if (error != null) {
            { Text(error) }
        } else {
            null
        },
        modifier = modifier,
    )
}

/** A round-ended button beside the search field (Photo, Scan): `card` fill, 44 dp tall. */
@Composable
private fun SearchActionPill(onClickLabel: String, onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = IntakeShape.Pill,
        modifier = Modifier
            .heightIn(min = IntakeSpacing.TouchTarget)
            .clip(IntakeShape.Pill)
            .clickable(onClickLabel = onClickLabel, onClick = onClick),
    ) {
        Row(
            Modifier.widthIn(min = IntakeSpacing.TouchTarget).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            content = content,
        )
    }
}

/**
 * What Log food lists before anything is typed, in [LogFoodHome]'s order and only where there is something: recent foods, the
 * person's own foods, drinks (with "More drinks"), meal templates, saved recipes and "Quick calories". Each food row's "+" logs
 * one serving into the chosen meal, behind the quick-tap guard; a template's logs the whole template.
 */
@Composable
private fun LogFoodHomeList(
    state: AddFoodUiState,
    recipes: RecipeSearchUi,
    templates: List<TemplateSummary>,
    templateVerdicts: Map<String, RowAllergen>,
    onOpen: (FoodEntity) -> Unit,
    onQuickAdd: (FoodEntity) -> Unit,
    onToggleFavorite: (FoodEntity) -> Unit,
    onLogRecipe: (RecipeRowUi) -> Unit,
    onLogTemplate: (TemplateSummary) -> Unit,
    onOpenMoreDrinks: () -> Unit,
    onOpenQuickAdd: () -> Unit,
) {
    val isDrink = { f: FoodEntity -> com.zeroindex.intake.domain.drinks.DrinkRule.isStoredDrink(f.drinkCategory) }
    val recentFoods = remember(state.recents) { LogFoodHome.recentFoods(state.recents, isDrink) }
    val yours = remember(state.favorites, state.customFoods, recentFoods) {
        LogFoodHome.yourFoods(state.favorites, state.customFoods, recentFoods.mapTo(HashSet()) { it.id }, { it.id }, isDrink)
    }
    val drinks = remember(state.recents, state.favorites, state.myDrinks, state.commonDrinks) {
        LogFoodHome.drinks(state.recents, state.favorites, state.myDrinks, state.commonDrinks, { it.id }, isDrink)
    }
    val recipeRows = remember(recipes.recents, recipes.all) {
        val recentIds = recipes.recents.mapTo(HashSet()) { it.recipe.id }
        (recipes.recents + recipes.all.filter { it.recipe.id !in recentIds }).take(LogFoodHome.RECIPES_LIMIT)
    }
    val shownTemplates = remember(templates) { templates.take(LogFoodHome.TEMPLATES_LIMIT) }
    val sections = LogFoodHome.sections(recentFoods.size, yours.size, shownTemplates.size, recipeRows.size)

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        sections.forEach { section ->
            when (section) {
                LogFoodHome.Section.RECENT -> {
                    item(key = "h-recent") { SourceHeader("Recent") }
                    itemsIndexed(items = recentFoods, key = { _, it -> "recent-${it.id}" }) { i, food ->
                        FoodRow(food, food.id in state.safeFoodIds, state.chipFor(food.id), onOpen, onQuickAdd, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = recentFoods.size)
                    }
                }
                LogFoodHome.Section.YOURS -> {
                    item(key = "h-yours") { SourceHeader("Your foods") }
                    itemsIndexed(items = yours, key = { _, it -> "yours-${it.id}" }) { i, food ->
                        FoodRow(food, food.id in state.safeFoodIds, state.chipFor(food.id), onOpen, onQuickAdd, onToggleFavorite, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = yours.size)
                    }
                }
                LogFoodHome.Section.DRINKS -> {
                    item(key = "h-drinks") { SourceHeader("Drinks") }
                    itemsIndexed(items = drinks, key = { _, it -> "drink-${it.id}" }) { i, food ->
                        FoodRow(food, false, state.chipFor(food.id), onOpen, onQuickAdd, unit = state.portionUnit, volume = state.volumeUnit, lastMl = state.lastDrinkMl[food.id], index = i, count = drinks.size)
                    }
                    item(key = "more-drinks") {
                        LineButton(
                            onClick = onOpenMoreDrinks,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp).heightIn(min = IntakeSpacing.TouchTarget),
                        ) { Text("More drinks") }
                    }
                }
                LogFoodHome.Section.TEMPLATES -> {
                    item(key = "h-templates") { SourceHeader("Meal templates") }
                    itemsIndexed(items = shownTemplates, key = { _, it -> "tpl-${it.template.id}" }) { i, t ->
                        TemplateLogRow(t, templateVerdicts[t.template.id], onLogTemplate, i, shownTemplates.size)
                    }
                }
                LogFoodHome.Section.RECIPES -> {
                    item(key = "h-recipes-home") { RecipeSourceHeader("Recipes") }
                    itemsIndexed(items = recipeRows, key = { _, it -> "home-recipe-${it.recipe.id}" }) { i, row -> RecipeLogRow(row, onLogRecipe, i, recipeRows.size) }
                }
                LogFoodHome.Section.QUICK_CALORIES -> item(key = "quick-calories") {
                    Surface(
                        onClick = onOpenQuickAdd,
                        color = Color.Transparent,
                        shape = IntakeShape.Card,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 16.dp),
                    ) {
                        Row(Modifier.padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Quick calories", style = MaterialTheme.typography.titleSmall)
                                Text("Type in calories and macros", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            RowChevron()
                        }
                    }
                }
            }
        }
    }
}

/** A meal template in the lists before typing: its name over "3 items · 520 kcal", the allergen chip, and a "+" that logs all of it. */
@Composable
private fun TemplateLogRow(summary: TemplateSummary, allergen: RowAllergen?, onLog: (TemplateSummary) -> Unit, index: Int, count: Int) {
    val name = summary.template.name
    val items = summary.items.size
    Column(Modifier.groupRow(index, count)) {
        GroupDivider(index)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = IntakeSpacing.ListRowMinHeight)
                .padding(start = IntakeSpacing.ListRowPadH, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                Text(
                    "$items ${if (items == 1) "item" else "items"} \u00b7 ${summary.kcal.roundToInt()} kcal",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                allergen?.let {
                    Spacer(Modifier.size(4.dp))
                    RowAllergenChip(it)
                }
            }
            RowPlus("Log $name") { onLog(summary) }
        }
    }
}
