@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.screens.drinks

import com.zeroindex.intake.ui.components.rememberIs24Hour
import com.zeroindex.intake.domain.time.ClockLabel
import com.zeroindex.intake.domain.text.NumberInput
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.db.entity.FoodEntity
import com.zeroindex.intake.domain.drinks.DrinkCategory
import com.zeroindex.intake.domain.drinks.DrinkSize
import com.zeroindex.intake.domain.drinks.DrinkSizes
import com.zeroindex.intake.domain.units.VolumeUnit
import com.zeroindex.intake.ui.addfood.RowAllergen
import com.zeroindex.intake.ui.addfood.RowAllergenChip
import com.zeroindex.intake.ui.allergen.AllergenWarningSheet
import com.zeroindex.intake.ui.components.ChoiceChip
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.SectionLine
import com.zeroindex.intake.ui.screens.today.components.icon
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxHeight
import com.zeroindex.intake.ui.addfood.GroupDivider
import com.zeroindex.intake.ui.addfood.groupRow
import com.zeroindex.intake.ui.components.AccentButton
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.HeroCard
import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IconCircleStyle
import com.zeroindex.intake.ui.components.IconTile
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.components.heroMuted
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.NumberSmall
import com.zeroindex.intake.ui.theme.intake
import com.zeroindex.intake.ui.theme.WaterAccent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The Drinks page, one calm list: today's total against the water target in a compact strip; one search field (over
 * every source Log food uses: this phone, the offline USDA database, Open Food Facts, the USDA API; drinks only);
 * category chips that filter the list; "My drinks" and "Recent" as quick-tap cards (a tap logs the last size, a long
 * press opens the options); the drinks; and today's drinks with a remove. Choosing a drink opens one bottom sheet with
 * the size chips plus a custom amount, then Customise and Log. A drink is a food: logging writes the water entry and the
 * food-log entry (Drinks slot) together, and the allergen check runs first. Settings for all of it (target, sizes, drink
 * values, units) live in Settings > Water and drinks, never here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrinksScreen(
    contentPadding: PaddingValues,
    onOpenFood: (String) -> Unit,
    /** Opens the customise screen for this drink (or edits it, for a saved "My drink"). */
    onCustomise: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Words carried over from Log food ("coke"), so the search starts with them. */
    initialQuery: String = "",
    /** Opens the form that makes a drink that is in no database (a creamer): Log food's My Foods and Drinks. Null hides the button. */
    onCreateDrink: (() -> Unit)? = null,
    /** "For Tue, Dec 1" when the drink is for a meal on a day that is not today; null otherwise. */
    dayLine: String? = null,
    viewModel: DrinksViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarUp by viewModel.snackbarVisible.collectAsStateWithLifecycle()
    val unit = state.volumeUnit
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    LaunchedEffect(query) { viewModel.setQuery(query) }
    val search = state.search
    val listState = rememberLazyListState()

    val selected = state.selected
    val sizes = remember(unit, state.presets) { DrinkSizes.buttons(unit, state.presets.map { DrinkSize(DrinkSizes.presetLabel(it.name, unit.format(it.volumeMl)), it.volumeMl) }) }
    val is24 = rememberIs24Hour()
    val cat = state.category

    // The quick cards follow the category chip: a drink of another category is hidden, not removed.
    fun inCategory(f: FoodEntity) = cat == null || f.drinkCategory == cat.name
    val mine = state.myDrinks.filter { inCategory(it.food) }
    val mineIds = state.myDrinks.map { it.food.id }.toSet()
    val recent = state.recent.filter { inCategory(it.row.food) && it.row.food.id !in mineIds }
    val lastSizes = state.recent.associate { it.row.food.id to it.lastMl }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            // While a snackbar is up, the last row can still be scrolled above it.
            bottom = contentPadding.calculateBottomPadding() + 24.dp + if (snackbarUp) com.zeroindex.intake.ui.SnackbarClearance else 0.dp,
            start = IntakeSpacing.ScreenGutter,
            end = IntakeSpacing.ScreenGutter,
        ),
        verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
    ) {
        dayLine?.let { line ->
            item(key = "day-line") { Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        item(key = "summary") { SummaryStrip(state, unit) }

        // The quick sizes, always in view: one tap adds that much plain water (the same flow as any drink below).
        if (query.isBlank()) {
            item(key = "quick-sizes") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add water", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = IntakeSpacing.SectionSide))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sizes.forEach { s -> SizeButton(s.label) { viewModel.addWater(s.ml) } }
                    }
                }
            }
        }

        item(key = "search") {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search drinks", style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(IntakeIcons.Search, contentDescription = null, modifier = Modifier.size(IconSize.Default)) },
                trailingIcon = { if (query.isNotEmpty()) IconCircleButton(IntakeIcons.Close, "Clear the search", { query = "" }, style = IconCircleStyle.Clear) },
                singleLine = true,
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
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (query.isBlank()) {
            item(key = "categories") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("All", cat == null, { viewModel.selectCategory(null) })
                    DrinkCategory.entries.forEach { c -> ChoiceChip(c.label, c == cat, { viewModel.selectCategory(c) }) }
                }
            }

            if (mine.isNotEmpty()) {
                item(key = "my") { QuickRow("My drinks", mine.map { QuickItem(it.food, DrinkSizes.defaultMl(lastSizes[it.food.id], it.food.servingSizeGrams), it.allergen) }, unit, viewModel::log, viewModel::select) }
            }
            if (recent.isNotEmpty()) {
                item(key = "recent") { QuickRow("Recent", recent.map { QuickItem(it.row.food, it.lastMl, it.row.allergen) }, unit, viewModel::log, viewModel::select) }
            }
            if (mine.isNotEmpty() || recent.isNotEmpty()) {
                item(key = "hint") {
                    Text("Tap to log the last size. Press and hold for options.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // day is null until the first read: say nothing then, not "No drinks yet".
            item(key = "browse-head") { Text("Browse", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = IntakeSpacing.SectionSide)) }
            if (state.day != null && state.drinks.isEmpty()) {
                item(key = "none") {
                    EmptyState(
                        title = if (cat == null) "No drinks yet" else "No ${cat.label.lowercase()} drinks yet",
                        body = "Drinks you find with the search, or scan, land in their category here.",
                    )
                }
            } else {
                itemsIndexed(state.drinks, key = { _, it -> "cat-${it.food.id}" }) { i, row ->
                    DrinkRow(
                        food = row.food,
                        allergen = row.allergen,
                        selected = row.food.id == selected?.id,
                        onSelect = { viewModel.select(row.food.id) },
                        onInfo = { onOpenFood(row.food.id) },
                        index = i,
                        count = state.drinks.size,
                        unit = unit,
                        lastMl = lastSizes[row.food.id],
                    )
                }
            }
            if (onCreateDrink != null) {
                item(key = "create-drink") {
                    LineButton(onClick = onCreateDrink, modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget)) { Text("Add a drink that is not here") }
                }
            }
        } else {
            fun isChosen(row: DrinkSearchRow) = state.selectedFromSearch && selected != null &&
                (row.food.id == selected.id || (row.food.barcode != null && row.food.barcode == selected.barcode))
            val section: androidx.compose.foundation.lazy.LazyListScope.(String, List<DrinkSearchRow>) -> Unit = { title, rows ->
                if (rows.isNotEmpty()) {
                    item(key = "h-$title") { SectionLine(title) }
                    itemsIndexed(rows, key = { _, it -> it.key }) { i, row ->
                        DrinkRow(
                            index = i,
                            count = rows.size,
                            food = row.food,
                            allergen = row.allergen,
                            selected = isChosen(row),
                            onSelect = { viewModel.choose(row) },
                            // The nutrition label is for a drink that is on the phone already.
                            onInfo = if (row.origin == DrinkOrigin.MINE || row.origin == DrinkOrigin.USDA_ONLINE) ({ onOpenFood(row.food.id) }) else null,
                            unit = unit,
                            lastMl = lastSizes[row.food.id],
                        )
                    }
                }
            }
            section("ON THIS PHONE", search.mine)
            section("FOOD DATABASE (USDA, WORKS OFFLINE)", search.usda)
            when (search.offStatus) {
                OffDrinksStatus.HIDDEN -> Unit
                OffDrinksStatus.LOADING -> item(key = "off-loading") {
                    Text("Searching Open Food Facts for drinks…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OffDrinksStatus.DONE -> section("PACKAGED DRINKS (OPEN FOOD FACTS)", search.off)
                OffDrinksStatus.FAILED -> item(key = "off-failed") {
                    val above = search.mine.isNotEmpty() || search.usda.isNotEmpty()
                    Text(
                        if (above) "Open Food Facts could not be reached. The sources above still work." else "Open Food Facts could not be reached. Check your connection and try again.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (search.hasUsdaKey) {
                item(key = "usda-online") {
                    when (val s = search.onlineStatus) {
                        OnlineDrinksStatus.Idle -> LineButton(onClick = viewModel::searchUsdaOnline, modifier = Modifier.fillMaxWidth()) { Text("Also search USDA online (your key)") }
                        OnlineDrinksStatus.Loading -> Text("Searching USDA…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OnlineDrinksStatus.Done -> Unit
                        OnlineDrinksStatus.Nothing -> Text("USDA online had no drinks for that.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        is OnlineDrinksStatus.Failed -> Text(s.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                section("USDA ONLINE (YOUR KEY), SAVED TO THIS PHONE", search.online)
            }
            // The words on screen have been searched (not still waiting on the debounce) and nothing is a drink.
            if (search.query.trim() == query.trim() && search.isEmpty && search.offStatus != OffDrinksStatus.LOADING) {
                item(key = "search-none") {
                    EmptyState(
                        title = "No drink matches",
                        body = "Only drinks are listed here. Foods, soups and sauces are in Search.",
                    )
                    if (onCreateDrink != null) {
                        LineButton(onClick = onCreateDrink, modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget)) { Text("Add \"${query.trim()}\" as a drink") }
                    }
                }
            }
        }

        item(key = "today-head") { SectionLine("LOGGED TODAY", note = if (state.entries.isEmpty()) null else "${state.entries.size} drink${if (state.entries.size == 1) "" else "s"}") }
        if (state.day == null) {
            // Not read yet.
        } else if (state.entries.isEmpty()) {
            item(key = "today-none") { Text("Nothing logged yet today.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            itemsIndexed(state.entries, key = { _, it -> it.log.id }) { i, e ->
                Column(Modifier.groupRow(i, state.entries.size, gutter = false)) {
                    GroupDivider(i)
                    Row(Modifier.padding(start = IntakeSpacing.ListRowPadH, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(e.log.drinkType.icon(), contentDescription = null, tint = MaterialTheme.intake.water, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                buildString {
                                    append(unit.format(e.log.volumeMl))
                                    append(" · ").append(ClockLabel.fromMillis(e.log.loggedAt, ZoneId.systemDefault(), is24))
                                    e.kcal?.let { append(" · ${it.roundToInt()} kcal") }
                                    if (e.log.caffeineMg >= 1) append(" · ${e.log.caffeineMg.roundToInt()} mg caffeine")
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconCircleButton(IntakeIcons.Close, "Remove ${e.name}, ${unit.format(e.log.volumeMl)}", { viewModel.remove(e.log.id) }, style = IconCircleStyle.Soft)
                    }
                }
            }
        }
    }

    if (selected != null) {
        val allergen = (state.myDrinks.map { it.food.id to it.allergen } + state.recent.map { it.row.food.id to it.row.allergen } +
            state.drinks.map { it.food.id to it.allergen } + (search.mine + search.usda + search.off + search.online).map { it.food.id to it.allergen })
            .firstOrNull { it.first == selected.id }?.second
        DrinkSheet(
            drink = selected,
            allergen = allergen,
            unit = unit,
            sizes = sizes,
            startMl = DrinkSizes.defaultMl(lastSizes[selected.id], selected.servingSizeGrams, sizes.first().ml),
            onDismiss = viewModel::clearSelection,
            onCustomise = { id -> viewModel.clearSelection(); onCustomise(id) },
            onDelete = { viewModel.deleteMyDrink(selected); viewModel.clearSelection() },
            onLog = { ml -> viewModel.log(selected, ml); viewModel.clearSelection() },
        )
    }

    state.pending?.let { p ->
        AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(),
            foodName = p.food.name,
            scan = p.scan,
            ingredientText = p.food.allergenTags.takeIf { it.isNotBlank() },
            foodDetail = "${unit.format(p.ml)} · ${(p.food.kcalPer100g * p.ml / 100.0).roundToInt()} kcal",
            onDismiss = viewModel::dismissPending,
            onLogAnyway = viewModel::confirmPending,
        )
    }
}

private fun kcalOf(food: FoodEntity, ml: Double): Int = (food.kcalPer100g * ml / 100.0).roundToInt()

/** Today against the target in one compact strip, with the day's caffeine, sugar, calories and alcohol on one line under it. */
@Composable
private fun SummaryStrip(state: DrinksUiState, unit: VolumeUnit) {
    val day = state.day
    HeroCard {
        if (day == null) {
            Text("Reading today's drinks…", style = MaterialTheme.typography.titleMedium)
        } else {
            Eyebrow("Logged today", color = heroMuted())
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
                HeroStat(unit.formatNumber(day.consumedMl), "of ${unit.format(day.target.totalMl)}", Modifier.weight(1.4f))
                HeroStat("${day.totals.caffeineMg.roundToInt()} mg", "caffeine", Modifier.weight(1f))
                HeroStat("${state.sugarG.roundToInt()} g", "sugar", Modifier.weight(1f))
            }
            LinearProgressIndicator(
                progress = { day.progress.coerceIn(0f, 1f) },
                color = MaterialTheme.intake.water,
                trackColor = MaterialTheme.intake.onHero.copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp).heightIn(min = 8.dp),
            )
            Text(
                "${(day.progress * 100).roundToInt().coerceAtLeast(0)}% · ${state.kcal.roundToInt()} kcal · " +
                    "%.1f".format(java.util.Locale.US, day.totals.standardDrinks).removeSuffix(".0") + " std alcohol",
                style = MaterialTheme.typography.bodyMedium,
                color = heroMuted(),
                modifier = Modifier.padding(top = 8.dp),
            )
            day.notes.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = heroMuted(), modifier = Modifier.padding(top = 2.dp)) }
        }
    }
}

@Composable
private fun HeroStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, style = NumberSmall.copy(fontSize = 22.sp, color = MaterialTheme.intake.onHero), maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = heroMuted(), maxLines = 1)
    }
}

/** A quick card: the drink, its last size and the same allergen chip the list rows and Mine show (one wording everywhere). */
private data class QuickItem(val food: FoodEntity, val ml: Double, val allergen: RowAllergen? = null)

/** A short label over a row of quick-tap cards: one tap logs the card's size, a long press opens the options. */
@Composable
private fun QuickRow(
    title: String,
    items: List<QuickItem>,
    unit: VolumeUnit,
    onLog: (FoodEntity, Double) -> Unit,
    onOptions: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = IntakeSpacing.SectionSide))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { QuickCard(it, unit, onLog = { onLog(it.food, it.ml) }, onOptions = { onOptions(it.food.id) }) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickCard(item: QuickItem, unit: VolumeUnit, onLog: () -> Unit, onOptions: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surface,
        shape = IntakeShape.Card,
        modifier = Modifier
            .widthIn(min = 156.dp, max = 240.dp)
            .heightIn(min = 64.dp)
            .combinedClickable(onClick = onLog, onLongClick = onOptions, onClickLabel = "Log ${unit.format(item.ml)} of ${item.food.name}", onLongClickLabel = "Options"),
    ) {
        Column(Modifier.padding(IntakeSpacing.CardPadTile), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            IconTile(if (item.food.drinkCategory == DrinkCategory.WATER.name) IntakeIcons.Drop else IntakeIcons.Mug, Modifier.padding(bottom = 8.dp), small = true)
            Text(item.food.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                "${unit.format(item.ml)} · ${kcalOf(item.food, item.ml)} kcal",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.allergen?.let { a -> Box(Modifier.padding(top = 4.dp)) { RowAllergenChip(a) } }
        }
    }
}

/** One drink, from the list or the search. Drinks are liquids: its numbers read per 100 ml, whatever the source. */
@Composable
private fun DrinkRow(food: FoodEntity, allergen: RowAllergen?, selected: Boolean, onSelect: () -> Unit, onInfo: (() -> Unit)?, index: Int = 0, count: Int = 1, unit: VolumeUnit = VolumeUnit.MILLILITRES, lastMl: Double? = null) {
    val f = food
    Column(Modifier.groupRow(index, count, gutter = false)) {
        GroupDivider(index)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = IntakeSpacing.ListRowMinHeight)
                .selectable(selected = selected, role = Role.Button, onClick = onSelect)
                .padding(start = IntakeSpacing.ListRowPadH, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The same leading icon the Logged today rows use, so a drink reads the same wherever it is listed.
            Icon(
                if (f.drinkCategory == DrinkCategory.WATER.name) IntakeIcons.Drop else IntakeIcons.Mug, contentDescription = null,
                tint = MaterialTheme.intake.water, modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(f.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                // "brand · 8 fl oz · 120 kcal": one serving, in the person's unit, like a food row in Search.
                val ml = DrinkSizes.defaultMl(lastMl, f.servingSizeGrams)
                Text(
                    buildString {
                        f.brand?.takeIf { it.isNotBlank() }?.let { append("$it · ") }
                        append(unit.format(ml)).append(" · ").append("${kcalOf(f, ml)} kcal")
                        val caffeine = (f.caffeineMgPer100ml ?: 0.0) * ml / 100.0
                        if (caffeine >= 1) append(" · ${caffeine.roundToInt()} mg caffeine")
                        if (f.sugarPer100g * ml / 100.0 >= 0.5) append(" · ${(f.sugarPer100g * ml / 100.0).roundToInt()} g sugar")
                        if ((f.abvPercent ?: 0.0) > 0) append(" · ${f.abvPercent!!.roundToInt()}% alcohol")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                allergen?.let { a -> Box(Modifier.padding(top = 4.dp)) { RowAllergenChip(a) } }
            }
            if (onInfo != null) {
                IconCircleButton(IntakeIcons.Info, "Nutrition label for ${f.name}", onInfo, style = IconCircleStyle.Clear)
            }
        }
    }
}

/**
 * The one sheet a chosen drink opens: its size chips plus a custom amount, then Customise (Edit for a saved drink) and Log.
 * What the chosen size comes to (calories, sugar, caffeine) is shown above the buttons.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrinkSheet(
    drink: FoodEntity,
    allergen: RowAllergen?,
    unit: VolumeUnit,
    sizes: List<DrinkSize>,
    startMl: Double,
    onDismiss: () -> Unit,
    onCustomise: (String) -> Unit,
    onDelete: () -> Unit,
    onLog: (Double) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var ml by remember(drink.id) { mutableStateOf(startMl) }
    var custom by remember(drink.id) { mutableStateOf(false) }
    var text by remember(drink.id) { mutableStateOf("") }
    val saved = drink.customDrink != null
    // A custom amount is checked as millilitres (one entry holds up to 5,000); a quick size is always fine.
    val customProblem = if (custom) com.zeroindex.intake.domain.nutrition.QuantityLimits.gramsProblem(
        text.replace(',', '.').toDoubleOrNull()?.let { v -> if (v <= 0.0) 0.0 else DrinkSizes.toMl(unit, v) }, isDrink = true, volume = unit,
    ) else null
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = IntakeSpacing.ScreenGutter).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(drink.name, style = MaterialTheme.typography.headlineSmall)
            allergen?.let { RowAllergenChip(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sizes.forEach { s -> ChoiceChip(s.label, !custom && abs(ml - s.ml) < 1.0, { custom = false; ml = s.ml }) }
                ChoiceChip("Custom amount", custom, { custom = true })
            }
            if (custom) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v ->
                        text = NumberInput.decimal(text, v, 7)
                        text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }?.let { ml = DrinkSizes.toMl(unit, it) }
                    },
                    label = { Text("Amount (${unit.label})") },
                    isError = customProblem != null && text.isNotEmpty(),
                    supportingText = { if (customProblem != null && text.isNotEmpty()) Text(customProblem) },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = IntakeShape.Field,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                if (customProblem != null) com.zeroindex.intake.domain.nutrition.MacroFormat.PLACEHOLDER else buildString {
                    append(unit.format(ml)).append(" · ").append(kcalOf(drink, ml)).append(" kcal")
                    if (drink.sugarPer100g * ml / 100.0 >= 0.5) append(" · ${(drink.sugarPer100g * ml / 100.0).roundToInt()} g sugar")
                    val caffeine = (drink.caffeineMgPer100ml ?: 0.0) * ml / 100.0
                    if (caffeine >= 1) append(" · ${caffeine.roundToInt()} mg caffeine")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                com.zeroindex.intake.ui.components.SoftButton(onClick = { onCustomise(drink.id) }, modifier = Modifier.weight(1f)) { Text(if (saved) "Edit" else "Customise") }
                Button(onClick = { onLog(ml) }, enabled = ml > 0 && customProblem == null, modifier = Modifier.weight(1f).heightIn(min = IntakeSpacing.TouchTarget)) { Text("Log") }
            }
            if (saved || drink.source == com.zeroindex.intake.domain.model.FoodSource.MANUAL) {
                com.zeroindex.intake.ui.components.GhostButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) { Text("Delete this drink", color = MaterialTheme.intake.bad) }
            }
        }
    }
}

/** One quick size: a pill with a drop and the amount ("8 fl oz glass"); one tap adds that much water. */
@Composable
private fun SizeButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = IntakeShape.Pill,
        modifier = Modifier.heightIn(min = IntakeSpacing.TouchTarget),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(IntakeIcons.Drop, contentDescription = null, tint = MaterialTheme.intake.water, modifier = Modifier.size(IconSize.Small))
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}
