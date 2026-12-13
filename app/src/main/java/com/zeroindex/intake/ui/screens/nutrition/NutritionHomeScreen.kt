package com.zeroindex.intake.ui.screens.nutrition

import com.zeroindex.intake.ui.onboarding.tourTarget
import com.zeroindex.intake.domain.onboarding.TourIds
import com.zeroindex.intake.domain.units.KcalFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.FreeBreakfast
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.db.entity.AllergenStatus
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nutrition.DashRow
import com.zeroindex.intake.domain.nutrition.DashboardModel
import com.zeroindex.intake.domain.nutrition.MacroRingSplit
import com.zeroindex.intake.domain.nutrition.MacroShares
import com.zeroindex.intake.domain.nutrition.NutritionDashboard
import com.zeroindex.intake.domain.nutrition.RingLabelLayout
import com.zeroindex.intake.domain.onboarding.TipKey
import com.zeroindex.intake.domain.swap.SwapAllergen
import com.zeroindex.intake.ui.screens.plan.PlanAllergenSheet
import com.zeroindex.intake.ui.allergen.AllergenStrip
import com.zeroindex.intake.ui.components.AnimatedBar
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.GhostButton
import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IconCircleStyle
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.ListCard
import com.zeroindex.intake.ui.components.ListDivider
import com.zeroindex.intake.ui.components.SectionLine
import com.zeroindex.intake.ui.components.SoftButton
import com.zeroindex.intake.ui.components.rememberSweepFraction
import com.zeroindex.intake.ui.motion.MoreDetail
import com.zeroindex.intake.ui.onboarding.TabTip
import com.zeroindex.intake.ui.onboarding.TabTipCopy
import com.zeroindex.intake.ui.screens.today.NextMealUi
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.NumberSmall
import com.zeroindex.intake.ui.theme.intake
import kotlin.math.roundToInt

/** Where each control on the Nutrition tab leads. Each is a different screen; nothing here configures anything. */
class NutritionActions(
    val onOpenAllergens: () -> Unit,
    /**
     * Opens Log food on the named mode (an `AddFoodTab` name) for the meal slot named (a `MealSlot` name), stamped at
     * [atMillis]: the chosen day's time, so logging from a past day lands on that day.
     */
    val onLogFood: (mode: String, slot: String, atMillis: Long) -> Unit,
    /** A meal row's add button: Log food for that meal, which the person picked. Defaults to [onLogFood] on Search. */
    val onAddToMeal: (slot: String, atMillis: Long) -> Unit = { slot, at -> onLogFood("SEARCH", slot, at) },
    /** Opens the per-meal screen for a `MealSlot` name on a local day (`LocalDate.toEpochDay`). */
    val onOpenMeal: (slot: String, epochDay: Long) -> Unit,
    val onSwap: (slot: String?) -> Unit,
    val onOpenMealPlans: () -> Unit,
    val onOpenRecipes: () -> Unit,
    val onOpenMealTemplates: () -> Unit,
    /** The shopping list built from chosen recipes and meal templates (works with no meal plan). */
    val onOpenShopping: () -> Unit,
    val onOpenEatingOut: () -> Unit,
    /** The pushed "More" list: Plan, Recipes, Meals, Eating out and Drinks. */
    val onOpenMore: () -> Unit,
    /** The Drinks screen, for the Drinks card's "+": a drink with no meal. */
    val onOpenDrinks: () -> Unit = {},
)

/**
 * The Nutrition tab root (round 3, "Nutrition tab v3"): the compact allergen chip; the overview card (calorie ring with a
 * hold-to-split button, macro cards, fibre, saturated fat, sugar and salt or sodium, and "More nutrients"), where a value
 * no logged food listed reads "not listed" and never 0; the Meals card (Breakfast, Lunch, Dinner and Snacks, each
 * with a "+" that opens Log food with Search, Scan and Photo); (the old More row is gone: Plan, Recipes and Library are segments of the Food tab). The content clears the
 * status bar and the pill through [contentPadding].
 */
@Composable
fun NutritionHomeScreen(
    contentPadding: PaddingValues,
    actions: NutritionActions,
    modifier: Modifier = Modifier,
    viewModel: NutritionHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasHistory by viewModel.hasHistory.collectAsStateWithLifecycle()
    val allergenPending by viewModel.allergenPending.collectAsStateWithLifecycle()
    allergenPending?.let { PlanAllergenSheet(it, onDismiss = viewModel::dismissAllergenPending, onLogAnyway = viewModel::confirmAllergenPending) }
    val slot = viewModel.currentSlot()
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var editingDrink by remember { mutableStateOf<com.zeroindex.intake.data.db.entity.FoodLogEntity?>(null) }
    editingDrink?.let { entry ->
        com.zeroindex.intake.ui.screens.today.LogEntryActionsSheet(
            entry = entry,
            onDismiss = { editingDrink = null },
            onDelete = { viewModel.deleteEntry(entry); editingDrink = null },
            onQuantityChange = { ml -> viewModel.updateEntryQuantity(entry, ml); editingDrink = null },
            onMoveToSlot = { slot -> viewModel.moveEntry(entry, slot); editingDrink = null },
            onCopyToSlot = { },
            isDrink = true,
        )
    }

    if (pickingDate) {
        DayPickerDialog(
            date = state.date,
            today = state.today,
            onPick = { viewModel.showPickerDate(it); pickingDate = false },
            onDismiss = { pickingDate = false },
        )
    }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The tour scrolls straight to a part of the diary: the item keys below, in the order the items are added.
    com.zeroindex.intake.ui.onboarding.TourScrollHook(listState, itemIndexOf = { id ->
        com.zeroindex.intake.domain.onboarding.TourScrollMap.indexOf(DiaryItemKeys, com.zeroindex.intake.domain.onboarding.TourScrollMap.itemKey(id))
    })
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
            start = IntakeSpacing.ScreenGutter,
            end = IntakeSpacing.ScreenGutter,
        ),
        verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
    ) {
        item(key = "day") {
            DaySwitcher(
                label = state.dateLabel,
                date = state.date,
                isToday = state.isToday,
                canGoNext = state.canGoNext,
                onPrevious = viewModel::showPreviousDay,
                onNext = viewModel::showNextDay,
                onToday = viewModel::showToday,
                onPick = { pickingDate = true },
                modifier = Modifier.tourTarget(TourIds.FOOD_DAY),
            )
        }

        // The strip reads its own state a moment after the screen opens; its room is kept so nothing below jumps.
        item(key = "strip") {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) { AllergenStrip(onClick = actions.onOpenAllergens, compact = true) }
        }

        item(key = "overview") {
            val thresholdPx = with(LocalDensity.current) { com.zeroindex.intake.domain.nutrition.DaySwipe.THRESHOLD_DP.dp.toPx() }
            OverviewCard(
                state.dashboard, state.ready, state.hydration, state.settings.volumeUnit, state.isToday,
                onSwipeDay = { dx -> viewModel.swipeDay(dx, 0f, thresholdPx) },
            )
        }

        item(key = "tip") {
            TabTip(
                key = TipKey.FOOD,
                body = TabTipCopy.FOOD,
                actionLabel = "Log food",
                onAction = { actions.onLogFood("SEARCH", slot.name, viewModel.loggingMillis(slot)) },
                hasHistory = hasHistory,
            )
        }

        item(key = "meals") {
            MealsCard(
                state = state,
                actions = actions,
                onLogIt = viewModel::logNextMeal,
                onOpenMeal = { actions.onOpenMeal(it.name, state.date.toEpochDay()) },
                onAddFood = { actions.onAddToMeal(it.name, viewModel.loggingMillis(it)) },
            )
        }

        // Water is its own section, styled like the meal rows: "+" logs a glass, a tap opens the Drinks page.
        item(key = "water") {
            WaterSection(state = state, onAdd = viewModel::logGlassOfWater, onOpen = actions.onOpenDrinks)
        }

        // Drinks are not a meal: their own water-tinted card under the meals, each drink with the meal it was had with.
        item(key = "drinks") {
            DrinksCard(state = state, onAdd = actions.onOpenDrinks, onOpen = { editingDrink = it })
        }
    }
}

/** The lazy item keys of the diary, in order, for the tour's scroll. */
private val DiaryItemKeys = listOf("day", "strip", "overview", "tip", "meals", "water", "drinks")

// ---- Overview card ----

/** Room kept for the overview card while its day is read: the ring box plus the macro tiles under it. */
private val OverviewPlaceholderHeight = 400.dp
private val RingSize = 124.dp

/** The largest font scale the text inside the ring follows; the ring itself does not grow. */
private const val RingTextMaxFontScale = 1.1f
private val RingStroke = 13.dp
/** The ring's gap to its percentage labels, and the room the box keeps for them on each side (a "100%" label, the gap, a margin). */
private val RingLabelGap = 6.dp
private val RingLabelRoomX = 30.dp
private val RingLabelRoomY = 20.dp
/** The ring plus the room its percentage labels need outside it, so they never reach the text beside it. */
private val RingBoxWidth = RingSize + RingLabelRoomX * 2
private val RingBoxHeight = RingSize + RingLabelRoomY * 2

@Composable
private fun OverviewCard(
    model: DashboardModel?,
    ready: Boolean,
    hydration: com.zeroindex.intake.data.repository.HydrationDay?,
    unit: com.zeroindex.intake.domain.units.VolumeUnit,
    isToday: Boolean,
    onSwipeDay: (dx: Float) -> Unit,
) {
    // A horizontal swipe on the card moves the day like the arrows. Drag detection waits for the touch slop and gives way to
    // a vertical scroll or a child's tap, so the page still scrolls and the pie button and More nutrients still work.
    val swipe = Modifier.pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { total = 0f },
            onDragEnd = { onSwipeDay(total); total = 0f },
            onHorizontalDrag = { _, dx -> total += dx },
        )
    }
    IntakeCard(modifier = Modifier.tourTarget(TourIds.FOOD_RING).then(swipe)) {
        if (model == null || !ready) {
            // About as tall as the loaded card (ring, macro tiles), so the cards below do not jump when it fills.
            Box(Modifier.fillMaxWidth().height(OverviewPlaceholderHeight)) {
                Text(if (isToday) "Reading today…" else "Reading that day…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@IntakeCard
        }
        var held by remember { mutableStateOf(false) }
        val grams = model.macros.associate { it.id to (it.value ?: 0.0) }
        val protein = grams["protein"] ?: 0.0
        val carbs = grams["carbs"] ?: 0.0
        val fat = grams["fat"] ?: 0.0
        val shares = MacroShares.of(protein, carbs, fat)
        // Holding with nothing eaten shows nothing extra.
        val showSplit = held && shares != null

        Box(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CalorieRingView(model, showSplit, protein, carbs, fat)
            Column(Modifier.weight(1f).padding(end = IntakeSpacing.TouchTarget), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${KcalFormat.format(model.calories.eaten)} eaten", style = MaterialTheme.typography.titleLarge)
                model.calories.target?.let {
                    Text("of ${KcalFormat.format(it)} kcal", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SplitButton(held = held, onHeld = { held = it }, modifier = Modifier.align(Alignment.TopEnd))
        }

        MacroCards(model, showSplit, shares)

        Spacer(Modifier.height(4.dp))
        ListDivider()
        Spacer(Modifier.height(2.dp))
        // Fiber, saturated fat, sugar and salt or sodium: reference limits where a limit exists, "not listed" when unknown.
        model.others.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { row -> Box(Modifier.weight(1f)) { SmallBar(row) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        model.notes.forEach {
            Text("$it (that total is a floor).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        MoreDetail(title = "More nutrients", modifier = Modifier.tourTarget(TourIds.FOOD_MORE)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                val t = hydration?.totals
                Text("Drinks", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ValueLine("Caffeine", t?.let { "${it.caffeineMg.roundToInt()} mg" } ?: "not listed")
                ValueLine("Alcohol", t?.let { "%.1f".format(java.util.Locale.US, it.standardDrinks).removeSuffix(".0") + " standard drinks" } ?: "not listed")
                hydration?.let {
                    ValueLine("Water", "${unit.format(it.consumedMl)} of ${unit.format(it.target.totalMl)}")
                    AnimatedBar(it.progress.coerceIn(0f, 1f), MaterialTheme.intake.protein, MaterialTheme.intake.soft, height = 6.dp)
                }
                Text(
                    "Fiber, saturated fat, sugar and sodium use common reference limits.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * The pie-chart icon button in the card's top-right corner. Pressed and held it reports `true` through [onHeld]; released
 * it reports `false`. A screen reader's activation toggles it instead, since it cannot hold.
 */
@Composable
private fun SplitButton(held: Boolean, onHeld: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Surface(
        color = if (held) MaterialTheme.colorScheme.primary else MaterialTheme.intake.soft,
        contentColor = if (held) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        shape = androidx.compose.foundation.shape.CircleShape,
        modifier = modifier
            .size(IntakeSpacing.TouchTarget)
            .semantics {
                contentDescription = "Show macro split"
                onClick(label = if (held) "Hide macro split" else "Show macro split") { onHeld(!held); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onHeld(true)
                    try {
                        tryAwaitRelease()
                    } finally {
                        onHeld(false)
                    }
                })
            },
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(IntakeIcons.PieChart, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
private fun CalorieRingView(model: DashboardModel, showSplit: Boolean, protein: Double, carbs: Double, fat: Double) {
    val c = model.calories
    val sweep by rememberSweepFraction(c.fraction)
    val track = MaterialTheme.intake.soft
    // Over target the progress turns orange rather than red (b.7).
    val color = if (c.over) MaterialTheme.intake.carb else MaterialTheme.colorScheme.primary
    val big = when {
        c.left == null -> KcalFormat.format(c.eaten)
        c.over -> KcalFormat.format(-c.left)
        else -> KcalFormat.format(c.left)
    }
    val small = when {
        c.left == null -> "kcal eaten"
        c.over -> "kcal over"
        else -> "kcal left"
    }
    val segments = if (showSplit) MacroRingSplit.segments(protein, carbs, fat, sweep) else emptyList()
    val colors = mapOf(MacroRingSplit.Macro.PROTEIN to MaterialTheme.intake.protein, MacroRingSplit.Macro.CARBS to MaterialTheme.intake.carb, MacroRingSplit.Macro.FAT to MaterialTheme.intake.fat)
    Box(
        Modifier.size(RingBoxWidth, RingBoxHeight).semantics { contentDescription = "$big $small" + (c.target?.let { ", of ${KcalFormat.format(it)}, ${KcalFormat.format(c.eaten)} eaten" } ?: "") },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(RingSize)) {
            val stroke = RingStroke.toPx()
            val topLeft = Offset(stroke / 2, stroke / 2)
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            if (segments.isNotEmpty()) {
                segments.forEach {
                    drawArc(colors.getValue(it.macro), -90f + it.startDegrees, it.sweepDegrees, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
                }
            } else if (sweep > 0f) {
                drawArc(color, -90f, 360f * sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        // Each percentage sits just outside the ring, at the middle of its segment. The label is measured and placed so
        // its nearest edge is RingLabelGap clear of the ring's outer edge (RingLabelLayout), then nudged outward if it
        // would touch another label.
        if (segments.isNotEmpty()) {
            val measurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val style = MaterialTheme.typography.labelMedium
            val texts = segments.map { "${it.pct}%" }
            val sizes = texts.map {
                val px = measurer.measure(it, style, maxLines = 1, softWrap = false).size
                with(density) { RingLabelLayout.Size(px.width.toDp().value.toDouble(), px.height.toDp().value.toDouble()) }
            }
            val placed = RingLabelLayout.place(segments.map { it.midDegrees }, sizes, RingSize.value / 2.0, RingLabelGap.value.toDouble())
            segments.forEachIndexed { i, seg ->
                Text(
                    texts[i],
                    style = style,
                    color = colors.getValue(seg.macro),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.offset(x = placed[i].centerX.dp, y = placed[i].centerY.dp),
                )
            }
        }
        // The ring's inner circle is a fixed size, so the text inside it grows with the font setting only up to what fits
        // (Q11-2: "kcal left" touched the ring at 1.5x).
        val density = LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            LocalDensity provides androidx.compose.ui.unit.Density(density.density, minOf(density.fontScale, RingTextMaxFontScale)),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(RingSize - RingStroke * 2)) {
                Text(big, style = NumberSmall, maxLines = 1, softWrap = false)
                Text(small, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun MacroCards(model: DashboardModel, showSplit: Boolean, shares: MacroShares.Shares?) {
    val c = MaterialTheme.intake
    // Protein, carbs, fat everywhere (the model, the ring split, the Meal screen and these cards).
    val g = model.macros.map { it.value ?: 0.0 }
    // The grams times 4, 4 and 9 (Q14-4, O30-2), from the unrounded grams (Q18-5). The eaten total uses the foods' own kcal and
    // can differ by fibre, alcohol and rounding, so the tiles are not scaled to it; the note under them says so.
    val kcal = MacroRingSplit.tileKcal(g[0], g[1], g[2])
    val kcalById = mapOf("protein" to kcal.protein, "carbs" to kcal.carbs, "fat" to kcal.fat)
    val colorById = mapOf("protein" to c.protein, "carbs" to c.carb, "fat" to c.fat)
    val pctById = shares?.let { mapOf("protein" to it.proteinPct, "carbs" to it.carbPct, "fat" to it.fatPct) }
    val ordered = listOf("protein", "carbs", "fat").mapNotNull { id -> model.macros.firstOrNull { it.id == id } }
    Column {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ordered.forEach { row ->
            Surface(color = c.soft, shape = IntakeShape.InnerCard, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
                    Text(row.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    // The value and its target sit on two lines so neither is ever cut, at any width or font size.
                    Text("${row.value?.roundToInt() ?: 0} g", style = NumberSmall.copy(fontSize = 20.sp), maxLines = 1, softWrap = false)
                    Text("of ${row.target?.roundToInt() ?: "—"} g", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    Spacer(Modifier.height(6.dp))
                    AnimatedBar(row.fraction, colorById.getValue(row.id), MaterialTheme.colorScheme.surface, height = 8.dp)
                    Spacer(Modifier.height(5.dp))
                    Text("${KcalFormat.format(kcalById.getValue(row.id))} kcal", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (showSplit && pctById != null) {
                        Text("${pctById.getValue(row.id)}% of kcal", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = colorById.getValue(row.id))
                    }
                }
            }
        }
    }
    // Only when the macro calories and the eaten figure really differ (within 5% or 15 kcal they agree, and nothing is said).
    MacroRingSplit.tileNote(model.calories.eaten, kcal)?.let { note ->
        Text(
            note,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    }
}

@Composable
private fun ValueLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SmallBar(row: DashRow) {
    val c = MaterialTheme.intake
    val barColor = when (row.id) {
        "fiber", "fibre" -> c.protein
        "sugar" -> c.fat
        else -> c.carb
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(row.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            val listed = row.listed
            Text(
                NutritionDashboard.valueText(row),
                style = if (listed) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                color = if (listed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        AnimatedBar(row.fraction, barColor, c.soft, height = 6.dp)
    }
}

// ---- Meals card ----

@Composable
private fun MealsCard(
    state: NutritionHomeState,
    actions: NutritionActions,
    onLogIt: (NextMealUi) -> Unit,
    onOpenMeal: (MealSlot) -> Unit,
    onAddFood: (MealSlot) -> Unit,
) {
    Column {
        SectionLine("Meals")
        ListCard {
            Column {
                state.slots.filter { it.slot != MealSlot.DRINKS }.forEachIndexed { index, row ->
                    val planned = state.next?.takeIf { it.slot == row.slot && !row.logged }
                    if (index > 0) ListDivider()
                    MealRow(
                        icon = MealIcons.of(row.slot),
                        name = slotLabel(row.slot),
                        kcal = if (row.logged) "${KcalFormat.format(row.kcal)} kcal" else null,
                        planned = planned != null,
                        // The row opens the per-meal screen; the "+" goes straight to Log food for that meal and day.
                        onClick = { onOpenMeal(row.slot) },
                        onAdd = { onAddFood(row.slot) },
                        showAdd = true,
                        addDescription = "Log food for ${slotLabel(row.slot).lowercase()}",
                        addModifier = if (index == 0) Modifier.tourTarget(TourIds.FOOD_ADD) else Modifier,
                    ) {
                        when {
                            row.logged -> Text(foodsLine(row.foods), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            planned != null -> PlannedLine(planned, actions, onLogIt)
                            // Before the first read every row would say "Nothing yet": show nothing instead (Q1-7, Q5a-6).
                            !state.ready -> Unit
                            else -> Text("Nothing yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** The day's drinks as their own card, styled like Today's Drinks card: water tint, a cup, each drink once. */
@Composable
private fun DrinksCard(state: NutritionHomeState, onAdd: () -> Unit, onOpen: (com.zeroindex.intake.data.db.entity.FoodLogEntity) -> Unit) {
    val water = MaterialTheme.intake.water
    val tint = water.copy(alpha = 0.14f).compositeOver(MaterialTheme.colorScheme.surface)
    val entries = state.drinkEntries
    val kcal = entries.sumOf { it.kcal.roundToInt() }
    IntakeCard(
        color = tint,
        contentPadding = PaddingValues(horizontal = IntakeSpacing.ListRowPadH, vertical = IntakeSpacing.ListRowPadV),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget), verticalAlignment = Alignment.CenterVertically) {
                Icon(IntakeIcons.CupFilled, contentDescription = null, tint = water, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Drinks", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
                if (entries.isNotEmpty()) Text("${KcalFormat.format(kcal.toDouble())} kcal", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                IconCircleButton(IntakeIcons.Plus, "Log a drink", onAdd, style = IconCircleStyle.Soft)
            }
            if (entries.isEmpty()) {
                if (state.ready) Text("Nothing yet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                entries.forEach { e ->
                    Column(
                        Modifier.fillMaxWidth().clickable(onClickLabel = "Show actions for ${e.foodNameAtLog}") { onOpen(e) }
                            .heightIn(min = IntakeSpacing.TouchTarget).padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(e.foodNameAtLog + ((com.zeroindex.intake.domain.food.EntryPortion.drinkVolumeText(e.servingLabelAtLog, state.settings.volumeUnit) ?: e.servingLabelAtLog)?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            listOfNotNull(state.drinkLabels[e.id], "${KcalFormat.format(e.kcal)} kcal").joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlannedLine(next: NextMealUi, actions: NutritionActions, onLogIt: (NextMealUi) -> Unit) {
    val complete = next.content.macros.isComplete
    Text(
        "Planned${next.timeLabel()?.let { " $it" }.orEmpty()}: ${next.content.recipe.name}",
        style = MaterialTheme.typography.bodyMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        if (complete) {
            // Log it is the ink primary button.
            Button(
                onClick = { onLogIt(next) },
                contentPadding = SmallButtonPadding,
                modifier = Modifier.heightIn(min = IntakeSpacing.TouchTarget),
            ) { Text("Log it", style = MaterialTheme.typography.labelMedium) }
            SoftButton(onClick = actions.onOpenMealPlans, small = true) { Text("Open plan", style = MaterialTheme.typography.labelMedium) }
        } else {
            Button(
                onClick = actions.onOpenMealPlans,
                contentPadding = SmallButtonPadding,
                modifier = Modifier.heightIn(min = IntakeSpacing.TouchTarget),
            ) { Text("Open plan", style = MaterialTheme.typography.labelMedium) }
        }
        GhostButton(onClick = { actions.onSwap(next.slot.name) }) { Text("Swap", style = MaterialTheme.typography.labelMedium) }
    }
    val verdict = when (next.content.allergenStatus) {
        AllergenStatus.CONTAINS -> SwapAllergen.CONTAINS
        AllergenStatus.MAY_CONTAIN -> SwapAllergen.MAY_CONTAIN
        AllergenStatus.CHECK_LABEL, AllergenStatus.UNKNOWN -> SwapAllergen.CHECK_LABEL
        else -> SwapAllergen.CLEAR
    }
    if (verdict != SwapAllergen.CLEAR) {
        Box(Modifier.padding(top = 6.dp)) { com.zeroindex.intake.ui.addfood.RowAllergenChip(com.zeroindex.intake.ui.addfood.RowAllergen(verdict, next.content.allergenTerms.distinct().joinToString(", ").ifBlank { null })) }
    }
}

private val SmallButtonPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)

/**
 * `.li` meal row: name and kcal on one line, the entries (or the planned dish and its actions) below, a 44 dp soft "+" at the
 * right when the slot is empty.
 */
@Composable
private fun MealRow(
    icon: ImageVector,
    name: String,
    kcal: String?,
    planned: Boolean,
    onClick: () -> Unit,
    onAdd: () -> Unit,
    showAdd: Boolean,
    addDescription: String,
    addModifier: Modifier = Modifier,
    detail: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = IntakeSpacing.ListRowMinHeight)
            .clickable(onClick = onClick)
            .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = IntakeSpacing.ListRowPadV),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(IntakeSpacing.IconGap),
    ) {
        RowIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                if (planned) IntakeChip("Planned", tone = ChipTone.Lime)
            }
            detail()
        }
        if (kcal != null) Text(kcal, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
        if (showAdd) IconCircleButton(IntakeIcons.Plus, addDescription, onAdd, modifier = addModifier, style = IconCircleStyle.Soft)
    }
}

/** The monochrome icon of a meal or water row: [RowIconSize] glyph on a light neutral circle. */
@Composable
private fun RowIcon(icon: ImageVector) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant, shape = androidx.compose.foundation.shape.CircleShape, modifier = Modifier.size(RowIconCircle)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, modifier = Modifier.size(RowIconSize)) }
    }
}

private val RowIconCircle = 40.dp
private val RowIconSize = 22.dp

private object MealIcons {
    fun of(slot: MealSlot): ImageVector = when (slot) {
        MealSlot.BREAKFAST -> Icons.Outlined.FreeBreakfast
        MealSlot.LUNCH -> Icons.Outlined.LunchDining
        MealSlot.DINNER -> Icons.Outlined.DinnerDining
        MealSlot.SNACK -> Icons.Outlined.Cookie
        MealSlot.DRINKS -> Icons.Outlined.LocalCafe
    }
}

/** The Water section: a heading and one meal-style row (drop icon, today's progress, a "+" that logs a glass). */
@Composable
private fun WaterSection(state: NutritionHomeState, onAdd: () -> Unit, onOpen: () -> Unit) {
    val unit = state.settings.volumeUnit
    val h = state.hydration
    Column {
        SectionLine("Water")
        ListCard {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = IntakeSpacing.ListRowMinHeight)
                    .clickable(onClickLabel = "Open drinks", onClick = onOpen)
                    .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = IntakeSpacing.ListRowPadV),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(IntakeSpacing.IconGap),
            ) {
                RowIcon(Icons.Outlined.WaterDrop)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Water", style = MaterialTheme.typography.titleMedium)
                    if (h != null) {
                        Text("${unit.formatNumber(h.consumedMl)} of ${unit.format(h.target.totalMl)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconCircleButton(IntakeIcons.Plus, "Add a glass of water", onAdd, style = IconCircleStyle.Soft)
            }
        }
    }
}

private fun slotLabel(slot: MealSlot): String = when (slot) {
    MealSlot.BREAKFAST -> "Breakfast"
    MealSlot.LUNCH -> "Lunch"
    MealSlot.DINNER -> "Dinner"
    MealSlot.SNACK -> "Snacks"
    MealSlot.DRINKS -> "Drinks"
}

/** "Oatmeal, banana" for the first two foods, then "+N" for the rest; the Text ellipsises anything still too long. */
internal fun foodsLine(foods: List<String>): String {
    val shown = foods.distinct().take(2).joinToString(", ")
    val rest = foods.distinct().size - 2
    return if (rest > 0) "$shown +$rest" else shown
}
