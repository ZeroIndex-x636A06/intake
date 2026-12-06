package com.zeroindex.intake.ui.screens.plan

import com.zeroindex.intake.domain.text.Plural
import com.zeroindex.intake.ui.onboarding.tourTarget
import com.zeroindex.intake.domain.onboarding.TourIds
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.zeroindex.intake.ui.motion.AnimatedCheck
import com.zeroindex.intake.ui.motion.ExpandChevron
import com.zeroindex.intake.ui.motion.LocalReduceMotion
import com.zeroindex.intake.ui.motion.Motion
import com.zeroindex.intake.ui.motion.pressScale
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.db.entity.AllergenStatus
import com.zeroindex.intake.ui.allergen.CheckLabelChip
import com.zeroindex.intake.ui.allergen.ProvideCheckLabelTerms
import com.zeroindex.intake.ui.allergen.checkLabelReasonFor
import com.zeroindex.intake.data.db.entity.RecipeEntity
import com.zeroindex.intake.data.db.entity.RecipeOrigin
import com.zeroindex.intake.data.db.entity.ShoppingListItemEntity
import com.zeroindex.intake.data.repository.PlanImportPreview
import com.zeroindex.intake.data.repository.RecipeContent
import com.zeroindex.intake.data.repository.WeekContent
import com.zeroindex.intake.domain.model.StoreCategory
import com.zeroindex.intake.domain.nutrition.Macros
import com.zeroindex.intake.domain.plan.PlanFileParser
import com.zeroindex.intake.domain.plan.PlanMeta
import com.zeroindex.intake.domain.plan.ShoppingListBuilder
import com.zeroindex.intake.domain.units.WeightUnit
import com.zeroindex.intake.ui.components.AccentNote
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.SandNote
import com.zeroindex.intake.ui.components.SectionLine
import com.zeroindex.intake.ui.components.SubHead
import com.zeroindex.intake.ui.components.Tag
import com.zeroindex.intake.ui.screens.script.ScriptDiagnosticsSheet
import com.zeroindex.intake.ui.screens.script.ScriptMimeTypes
import com.zeroindex.intake.ui.screens.script.writeText
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IconCircleStyle
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.NumberSmall
import com.zeroindex.intake.ui.theme.intake
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The lazy item keys the tour can scroll to on the Plan screen, in the order the items are added. */
private fun PlanTourKeys(hasPlan: Boolean, hasNotice: Boolean): List<String> =
    buildList {
        add("head")
        if (hasNotice) add("notice")
        if (hasPlan) add("strip") else add("noplan")
    }

/**
 * Food > Meal plans (SPEC §9): the meal plan week by week, with import and export. Layout
 * follows the mockup's `plan()` and `parking()`. Recipes, Recipe Hunter and Plan B have their
 * own places in the Food hub.
 */
@Composable
fun PlanScreen(
    contentPadding: PaddingValues,
    onOpenSwap: () -> Unit,
    onOpenCook: (String) -> Unit,
    onOpenScriptReference: (page: String, anchor: String?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealPlanViewModel = hiltViewModel(),
    recipeLibrary: RecipeLibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val week by viewModel.viewedWeek.collectAsStateWithLifecycle()
    val current by viewModel.currentWeek.collectAsStateWithLifecycle()
    val plans by viewModel.plans.collectAsStateWithLifecycle()
    val activePlan by viewModel.activePlan.collectAsStateWithLifecycle()
    val position by viewModel.position.collectAsStateWithLifecycle()
    val length by viewModel.length.collectAsStateWithLifecycle()
    val planned by viewModel.plannedWeeks.collectAsStateWithLifecycle()
    val content by viewModel.content.collectAsStateWithLifecycle()
    val meta by viewModel.meta.collectAsStateWithLifecycle()
    val shopping by viewModel.shopping.collectAsStateWithLifecycle()
    val shoppingMarks by viewModel.shoppingMarks.collectAsStateWithLifecycle()
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val recipeVerdicts by recipeLibrary.verdicts.collectAsStateWithLifecycle()
    val recipeAvoids by recipeLibrary.avoidsAnything.collectAsStateWithLifecycle()
    val unit by viewModel.weightUnit.collectAsStateWithLifecycle()
    val eatOut by viewModel.eatOut.collectAsStateWithLifecycle()
    val hidden by viewModel.hiddenEatOutCount.collectAsStateWithLifecycle()
    val showingAll by viewModel.showingAllEatOut.collectAsStateWithLifecycle()
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val allergenPending by viewModel.allergenPending.collectAsStateWithLifecycle()
    val eatOutPending by viewModel.eatOutPending.collectAsStateWithLifecycle()
    val importState by viewModel.importState.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val checkTerms by viewModel.checkLabelTerms.collectAsStateWithLifecycle()

    var assigning by remember { mutableStateOf(false) }
    var parking by remember { mutableStateOf(false) }
    var editingProtein by remember { mutableStateOf(false) }
    var showPlans by remember { mutableStateOf(false) }
    var planForm by remember { mutableStateOf<PlanFormTarget?>(null) }
    var editingWeek by remember { mutableStateOf(false) }
    var weekMenu by remember { mutableStateOf(false) }
    var planMenu by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.startReading()
            scope.launch {
                val text = withContext(Dispatchers.IO) { readPlanFile(context, uri) }
                if (text == null) viewModel.importFailed("That file could not be read, or it is too large (the limit is 2 MB).")
                else viewModel.previewImport(text)
            }
        }
    }
    val launchImport = { picker.launch(ScriptMimeTypes) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = writeText(context, uri, viewModel.exportScript())
                viewModel.postNotice(if (ok) "Saved your plan as a script." else "That file could not be saved.")
            }
        }
    }

    ProvideCheckLabelTerms(checkTerms) {
    Box(modifier.fillMaxSize()) {
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        com.zeroindex.intake.ui.onboarding.TourScrollHook(listState, itemIndexOf = { id ->
            com.zeroindex.intake.domain.onboarding.TourScrollMap.indexOf(
                PlanTourKeys(hasPlan = activePlan != null, hasNotice = notice != null),
                com.zeroindex.intake.domain.onboarding.TourScrollMap.itemKey(id, hasPlan = activePlan != null),
            )
        })
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                // The sticky buttons below, then the floating navigation pill under them.
                bottom = 150.dp + contentPadding.calculateBottomPadding(),
                start = IntakeSpacing.ScreenGutter,
                end = IntakeSpacing.ScreenGutter,
            ),
            verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
        ) {
            item(key = "head") {
                Row(verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f)) {
                        SubHead(
                            activePlan?.name ?: "Your plan",
                            position?.label() ?: "Nothing planned yet.",
                        )
                    }
                    TextButton(onClick = { showPlans = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (plans.size > 1) "Plans (${plans.size})" else "Plans")
                    }
                    Box {
                        IconCircleButton(
                            icon = IntakeIcons.More,
                            contentDescription = "Plan options",
                            onClick = { planMenu = true },
                            modifier = Modifier.tourTarget(TourIds.PLAN_OPTIONS),
                        )
                        DropdownMenu(expanded = planMenu, onDismissRequest = { planMenu = false }) {
                            DropdownMenuItem(text = { Text("New plan") }, onClick = { planMenu = false; planForm = PlanFormTarget.New })
                            DropdownMenuItem(text = { Text("Import a plan file") }, onClick = { planMenu = false; launchImport() })
                            if (planned.isNotEmpty()) {
                                DropdownMenuItem(text = { Text("Export plan as script") }, onClick = { planMenu = false; exporter.launch("meal-plan.md") })
                            }
                            DropdownMenuItem(text = { Text("Script reference") }, onClick = { planMenu = false; onOpenScriptReference("meal-plan", null) })
                        }
                    }
                }
            }
            notice?.let { n ->
                item(key = "notice") {
                    SandNote(n)
                    TextButton(onClick = viewModel::clearNotice) { Text("Dismiss") }
                }
            }
            if (activePlan != null) {
                item(key = "strip") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.tourTarget(TourIds.PLAN_WEEK)) {
                        WeekStrip(
                            viewed = week, now = current, length = length, planned = planned,
                            onSelect = viewModel::selectWeek, onAdd = viewModel::addWeek,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (week != current) {
                                TextButton(onClick = viewModel::jumpToViewedWeek, modifier = Modifier.heightIn(min = 48.dp)) {
                                    Text("Make week $week the current week")
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Box {
                                TextButton(onClick = { weekMenu = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Week $week options") }
                                DropdownMenu(expanded = weekMenu, onDismissRequest = { weekMenu = false }) {
                                    DropdownMenuItem(text = { Text("Edit this week") }, onClick = { weekMenu = false; editingWeek = true })
                                    DropdownMenuItem(text = { Text("Duplicate this week") }, onClick = { weekMenu = false; viewModel.duplicateWeek(week) })
                                    if (week > 1) DropdownMenuItem(text = { Text("Move earlier") }, onClick = { weekMenu = false; viewModel.moveWeek(week, -1) })
                                    if (week < length) DropdownMenuItem(text = { Text("Move later") }, onClick = { weekMenu = false; viewModel.moveWeek(week, 1) })
                                    DropdownMenuItem(text = { Text("Remove this week") }, onClick = { weekMenu = false; viewModel.removeWeek(week) })
                                    DropdownMenuItem(text = { Text("Add a week at the end") }, onClick = { weekMenu = false; viewModel.addWeek() })
                                }
                            }
                        }
                    }
                }
            }

            val c = content
            if (activePlan == null) {
                item(key = "noplan") {
                    EmptyState(
                        // The tour points here when there is no plan, so its Plan step has a target for everyone.
                        modifier = Modifier.tourTarget(TourIds.PLAN_WEEK),
                        title = "No meal plan yet",
                        body = "A plan can be any length, from one week to two years, and can repeat. Make one by hand or import a file.",
                        action = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { planForm = PlanFormTarget.New },
                                    shape = IntakeShape.Button,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                ) { Text("Make a plan") }
                                LineButton(
                                    onClick = launchImport,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                ) { Text("Import a plan file") }
                            }
                        },
                    )
                }
            } else if (c == null || (c.week.mainDishName.isBlank() && c.main == null)) {
                item(key = "empty") {
                    EmptyState(
                        title = "Week $week isn't planned yet",
                        body = "Pick one of your saved recipes for this week, or import a plan file. Nothing is filled in for you.",
                        action = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { assigning = true },
                                    shape = IntakeShape.Button,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                ) { Text("Choose a recipe for week $week") }
                                LineButton(
                                    onClick = { editingWeek = true },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                ) { Text("Write it yourself") }
                                LineButton(
                                    onClick = launchImport,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                                ) { Text("Import a plan file") }
                            }
                        },
                    )
                }
            } else if (c != null) {
                item(key = "dish") {
                    DishCard(
                        content = c,
                        onEditProtein = { editingProtein = true },
                        onChange = { assigning = true },
                        onRemove = { viewModel.clearWeek(c.week.weekNumber) },
                    )
                }
                item(key = "shop") {
                    ShoppingAccordion(
                        sections = shopping,
                        marks = shoppingMarks,
                        unit = unit,
                        onCheck = viewModel::setChecked,
                        onRemove = viewModel::removeItem,
                        onAdd = viewModel::addItem,
                        onShare = { viewModel.shareText()?.let { shareText(context, it) } },
                    )
                }
                item(key = "steps") {
                    StepsAccordion(main = c.main, onOpenCook = { c.main?.let { onOpenCook(it.recipe.id) } })
                }
                item(key = "other") { OtherWaysAccordion(c) }
            }

            if (!meta.isEmpty) item(key = "every") { EveryWeekAccordion(meta) }

            // Recipes, Recipe Hunter and Plan B live in the Food hub now; "Can't eat what I
            // cooked?" below still reaches Plan B from here.
        }

        // The mockup's sticky "Log this meal" and the parking-lot button, always in reach.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(bottom = contentPadding.calculateBottomPadding())
                .padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(IntakeSpacing.RowGap),
        ) {
            content?.main?.let { main ->
                // This week's meal: Cook is the one big button, Log is its quieter partner.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onOpenCook(main.recipe.id) },
                        shape = IntakeShape.Button,
                        modifier = Modifier.weight(1f).heightIn(min = 54.dp).pressScale(),
                    ) { Text("Cook this meal") }
                    LineButton(
                        onClick = viewModel::logMeal,
                        modifier = Modifier.weight(1f).heightIn(min = 54.dp),
                    ) { Text("Log this meal") }
                }
            }
            Surface(
                color = MaterialTheme.intake.soft,
                contentColor = MaterialTheme.colorScheme.onSurface,
                shape = IntakeShape.Banner,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { parking = true },
            ) {
                Column(Modifier.padding(horizontal = IntakeSpacing.ListRowPadH, vertical = 10.dp)) {
                    Text("Can't eat what I cooked?", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Find another option nearby · works offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (assigning) {
        AssignRecipeSheet(
            weekNumber = week,
            recipes = recipes,
            initialProtein = content?.week?.proteinType.orEmpty(),
            onDismiss = { assigning = false },
            onPick = { recipe, protein -> viewModel.assign(week, recipe, protein); assigning = false },
            verdicts = recipeVerdicts,
            avoids = recipeAvoids,
        )
    }
    if (showPlans) {
        PlansSheet(
            plans = plans,
            onSwitch = { viewModel.switchPlan(it) },
            onNew = { showPlans = false; planForm = PlanFormTarget.New },
            onEdit = { showPlans = false; planForm = PlanFormTarget.Edit(it) },
            onArchive = { viewModel.archivePlan(it) },
            onDismiss = { showPlans = false },
        )
    }
    planForm?.let { target ->
        PlanFormDialog(
            initial = (target as? PlanFormTarget.Edit)?.plan,
            today = viewModel.today(),
            onSave = { name, weeks, mode, count, startDay ->
                when (target) {
                    PlanFormTarget.New -> viewModel.createPlan(name, weeks, mode, count, startDay)
                    is PlanFormTarget.Edit -> viewModel.updatePlan(target.plan, name, mode, count, startDay)
                }
                planForm = null
            },
            onDismiss = { planForm = null },
        )
    }
    if (editingWeek) {
        content?.week?.let { w ->
            WeekEditSheet(
                week = w,
                hasRecipe = content?.main != null,
                onSave = { dish, protein, note, vars -> viewModel.saveWeek(w.weekNumber, dish, protein, note, vars); editingWeek = false },
                onChooseRecipe = { editingWeek = false; assigning = true },
                onDismiss = { editingWeek = false },
            )
        } ?: run {
            // The week has no row yet: saving creates it.
            val blank = remember(week) {
                com.zeroindex.intake.data.db.entity.PlanWeekEntity(weekNumber = week, mainDishName = "", proteinType = "", createdAt = 0, updatedAt = 0)
            }
            WeekEditSheet(
                week = blank, hasRecipe = false,
                onSave = { dish, protein, note, vars -> viewModel.saveWeek(week, dish, protein, note, vars); editingWeek = false },
                onChooseRecipe = { editingWeek = false; assigning = true },
                onDismiss = { editingWeek = false },
            )
        }
    }
    if (editingProtein) {
        var text by remember { mutableStateOf(content?.week?.proteinType.orEmpty()) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { editingProtein = false },
            title = { Text("Protein type") },
            text = { OutlinedTextField(text, { text = it }, singleLine = true, label = { Text("For example Chicken") }) },
            confirmButton = {
                TextButton(onClick = { viewModel.setProtein(week, text); editingProtein = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingProtein = false }) { Text("Cancel") } },
        )
    }
    if (parking) {
        EatOutSheet(
            rows = eatOut,
            hiddenCount = hidden,
            showingAll = showingAll,
            weekLabel = content?.let { "week ${it.week.weekNumber} (${it.week.proteinType.ifBlank { "no protein set" }})" } ?: "any week",
            onToggleAll = viewModel::toggleShowAllEatOut,
            onLog = { row -> parking = false; viewModel.logEatOut(row.option) },
            onOpenSwap = { parking = false; onOpenSwap() },
            onDismiss = { parking = false },
        )
    }
    eatOutPending?.let { p ->
        com.zeroindex.intake.ui.allergen.PendingEntryAllergenSheet(
            pending = p,
            onDismiss = viewModel::dismissEatOutPending,
            onLogAnyway = viewModel::confirmEatOutPending,
        )
    }
    allergenPending?.let { p ->
        PlanAllergenSheet(p, onDismiss = viewModel::dismissAllergenPending, onLogAnyway = viewModel::confirmAllergenPending)
    }
    pending?.let { p ->
        when (p) {
            is PendingLog.Meal -> {
                val m = p.content.macros
                MacroConfirmDialog(
                    title = "Macros are incomplete",
                    explanation = if (m.isEmpty) {
                        "${p.content.recipe.name} has no nutrition data. Enter the macros for one serving."
                    } else {
                        "${m.missing.size} ingredients have no nutrition data and are not counted: " +
                            "${m.missing.take(6).joinToString()}${if (m.missing.size > 6) "…" else ""}. " +
                            "Adjust the numbers for one serving if you know them."
                    },
                    initial = m.perServing,
                    onDismiss = viewModel::dismissPending,
                    onConfirm = viewModel::confirmPending,
                )
            }
            is PendingLog.EatOut -> MacroConfirmDialog(
                title = "No estimate for this order",
                explanation = "${p.option.venueName} has no macro estimate on file. Enter your own, or log zeros.",
                initial = Macros(),
                onDismiss = viewModel::dismissPending,
                onConfirm = viewModel::confirmPending,
            )
        }
    }
    (importState.preview as? PlanImportPreview.ScriptErrors)?.let { errors ->
        ScriptDiagnosticsSheet(
            diagnostics = errors.diagnostics,
            onHowToFix = { page, anchor -> viewModel.cancelImport(); onOpenScriptReference(page, anchor) },
            onDismiss = viewModel::cancelImport,
        )
    }
    importState.preview?.takeUnless { it is PlanImportPreview.ScriptErrors }?.let { preview ->
        ImportPreviewDialog(
            preview = preview,
            onConfirm = { (preview as? PlanImportPreview.Ready)?.let { viewModel.confirmImport(it.batch) } },
            onDismiss = viewModel::cancelImport,
        )
    }
    }
}

/** The shared bounded reader (2 MB, API 29 safe); the Train tab's program import uses it too. */
internal fun readPlanFile(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        // Bounded copy instead of InputStream.readNBytes, which needs API 33.
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > PlanFileParser.MAX_BYTES) return@use null
            out.write(buffer, 0, n)
        }
        out.toByteArray().toString(Charsets.UTF_8)
    }
}.getOrNull()

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Share shopping list"))
}

/** What the plan form is doing: making a new plan, or editing one. */
internal sealed interface PlanFormTarget {
    data object New : PlanFormTarget
    data class Edit(val plan: com.zeroindex.intake.data.db.entity.MealPlanEntity) : PlanFormTarget
}

/** One chip per week, any number of them, scrolling sideways. [now] is the calendar's week; [viewed] is the one on screen. */
@Composable
private fun WeekStrip(viewed: Int, now: Int, length: Int, planned: Set<Int>, onSelect: (Int) -> Unit, onAdd: () -> Unit) {
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(viewed, length) {
        if (viewed in 1..length) listState.animateScrollToItem((viewed - 2).coerceAtLeast(0))
    }
    LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items((1..length.coerceAtLeast(1)).toList(), key = { it }) { n ->
            val selected = n == viewed
            val has = n in planned
            Surface(
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                shape = IntakeShape.Tile,
                modifier = Modifier
                    .heightIn(min = IntakeSpacing.TouchTarget)
                    .widthIn(min = 52.dp)
                    .semantics {
                        contentDescription = "Week $n, ${if (has) "planned" else "not planned"}${if (n == now) ", this week" else ""}${if (selected) ", selected" else ""}"
                    }
                    .clickable(role = Role.Tab) { onSelect(n) },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        "W$n" + (if (n == now) " ●" else "") + (if (has) "" else " ·"),
                        style = NumberSmall,
                    )
                }
            }
        }
        item(key = "add") {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = IntakeShape.Tile,
                modifier = Modifier
                    .heightIn(min = IntakeSpacing.TouchTarget)
                    .widthIn(min = 52.dp)
                    .semantics { contentDescription = "Add a week" }
                    .clickable(role = Role.Button, onClick = onAdd),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("+", style = NumberSmall)
                }
            }
        }
    }
}

@Composable
private fun DishCard(content: WeekContent, onEditProtein: () -> Unit, onChange: () -> Unit, onRemove: () -> Unit) {
    val main = content.main
    var menu by remember { mutableStateOf(false) }
    IntakeCard {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Week ${content.week.weekNumber}")
                Text(content.week.mainDishName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 2.dp))
            }
            Box {
                IconCircleButton(
                    icon = IntakeIcons.More,
                    contentDescription = "More for this week",
                    onClick = { menu = true },
                    style = IconCircleStyle.Soft,
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Edit protein type") }, onClick = { menu = false; onEditProtein() })
                    DropdownMenuItem(text = { Text("Change recipe") }, onClick = { menu = false; onChange() })
                    DropdownMenuItem(text = { Text("Remove from this week") }, onClick = { menu = false; onRemove() })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat(content.week.proteinType.ifBlank { "Not set" }, "Protein type", Modifier.weight(1f))
            Stat(main?.recipe?.servings?.toString() ?: "–", "Servings", Modifier.weight(1f))
            Stat(main?.recipe?.totalTimeMinutes?.takeIf { it > 0 }?.let { "$it min" } ?: "–", "Total", Modifier.weight(1f))
        }
        // The meal and time the plan names for this dish (script "Meal:" / "At:"); nothing when it names neither.
        val plannedSlot = com.zeroindex.intake.domain.script.MealPlacement.slotOfName(content.extras.mealSlot)
        val plannedMinute = com.zeroindex.intake.domain.script.MealPlacement.parseStored(content.extras.mealTime)
        if (plannedSlot != null || plannedMinute != null) {
            val clockText = plannedMinute?.let { com.zeroindex.intake.domain.script.MealPlacement.display(it) }
            Spacer(Modifier.height(8.dp))
            Text(
                "Planned for " + listOfNotNull(plannedSlot?.label, clockText).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (content.extras.serving.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Eyebrow(content.extras.servingTitle.ifBlank { "How to serve it" })
            Text(content.extras.serving, style = MaterialTheme.typography.bodySmall)
        }
        if (main != null) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when (main.allergenStatus) {
                    AllergenStatus.CONTAINS -> IntakeChip("Contains an allergen", tone = ChipTone.Bad)
                    AllergenStatus.MAY_CONTAIN -> IntakeChip("Check allergens", tone = ChipTone.Warn)
                    AllergenStatus.CHECK_LABEL -> CheckLabelChip(null)
                    AllergenStatus.CLEAR -> {
                        val basis = com.zeroindex.intake.domain.allergen.AllergenEvidence.recipeClearBasis(main.ingredientLineCount, main.readLineCount)
                        if (basis.isCaution) com.zeroindex.intake.ui.allergen.AllergenChip(com.zeroindex.intake.domain.swap.SwapAllergen.CHECK_LABEL, label = basis.chipText)
                        else IntakeChip(basis.chipText, tone = ChipTone.Ok, icon = IntakeIcons.Check)
                    }
                    AllergenStatus.MENTIONED_AVOIDED -> IntakeChip(MentionedAvoided.PILL)
                    AllergenStatus.UNKNOWN -> IntakeChip(com.zeroindex.intake.domain.allergen.AllergenEvidence.ClearBasis.NAME_ONLY.chipText)
                }
                if (main.macros.isEmpty) Tag("Macros: no data")
                else Text(
                    "${main.macros.perServing.kcal.roundToInt()} kcal · ${main.macros.perServing.protein.roundToInt()} g protein" +
                        if (main.macros.isComplete) " per serving" else " per serving, incomplete",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (MentionedAvoided.applies(main.allergenStatus)) {
                Spacer(Modifier.height(6.dp))
                SandNote(MentionedAvoided.note(main.allergenTerms))
            } else if (main.allergenTerms.isNotEmpty() && main.allergenStatus != AllergenStatus.CLEAR &&
                main.allergenStatus != AllergenStatus.CHECK_LABEL
            ) {
                Spacer(Modifier.height(6.dp))
                SandNote("Matched on this phone: ${main.allergenTerms.joinToString()}. Check the labels before cooking.")
            }
            if (!main.macros.isComplete && !main.macros.isEmpty) {
                Spacer(Modifier.height(6.dp))
                SandNote("Not counted, no nutrition data: ${main.macros.missing.take(5).joinToString()}${if (main.macros.missing.size > 5) "…" else ""}")
            }
        } else {
            Spacer(Modifier.height(8.dp))
            SandNote("This week has no recipe linked, so there are no steps or macros. Use ••• to change recipe.")
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.intake.soft, shape = IntakeShape.InnerCard, modifier = modifier) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = NumberSmall, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The mockup's `.accordion`: a header row that opens its body. At least 56dp tall to tap. */
@Composable
private fun Accordion(
    title: String,
    modifier: Modifier = Modifier,
    initiallyOpen: Boolean = false,
    nested: Boolean = false,
    body: @Composable () -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(initiallyOpen) }
    val inner: @Composable () -> Unit = {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.ListRowMinHeight)
                    .clickable(role = Role.Button, onClickLabel = if (open) "Collapse $title" else "Expand $title") { open = !open },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = if (nested) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                ExpandChevron(open)
            }
            Column(Modifier.animateContentSize()) {
                if (open) Column(Modifier.padding(bottom = 10.dp)) { body() }
            }
        }
    }
    if (nested) Column(modifier) { inner() } else IntakeCard(modifier) { inner() }
}

@Composable
private fun ShoppingAccordion(
    sections: com.zeroindex.intake.domain.plan.ShoppingSections,
    marks: Map<String, com.zeroindex.intake.ui.addfood.RowAllergen>,
    unit: WeightUnit,
    onCheck: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
    onAdd: (String, String, StoreCategory) -> Unit,
    onShare: () -> Unit,
) {
    Accordion("Shopping list · ${Plural.count(sections.count, "item")}") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (sections.count == 0) {
                Text("No items yet. Add one below.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            sections.sections.forEach { (category, items) ->
                Eyebrow(ShoppingListBuilder.sectionTitle(category), Modifier.padding(top = 8.dp))
                items.forEach { ShoppingRow(it, unit, marks[it.id], onCheck, onRemove) }
            }
            if (sections.pantry.isNotEmpty()) {
                Accordion("Pantry staples · ${sections.pantry.size}", nested = true) {
                    sections.pantry.forEach { ShoppingRow(it, unit, marks[it.id], onCheck, onRemove) }
                }
            }
            AddItemRow(onAdd)
            LineButton(
                onClick = onShare,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Share as text") }
        }
    }
}

@Composable
private fun ShoppingRow(
    item: ShoppingListItemEntity,
    unit: WeightUnit,
    allergen: com.zeroindex.intake.ui.addfood.RowAllergen?,
    onCheck: (String, Boolean) -> Unit,
    onRemove: (String) -> Unit,
) {
    val qty = ShoppingListBuilder.displayQuantity(item.quantity, unit)
    val haptics = LocalHapticFeedback.current
    val reduce = LocalReduceMotion.current
    val toggle = {
        haptics.performHapticFeedback(if (item.isChecked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
        onCheck(item.id, !item.isChecked)
    }
    // Checked items fade back: the strike-through and the dimmer text say "done" without a jump.
    val fade by animateFloatAsState(
        targetValue = if (item.isChecked) 0.55f else 1f,
        animationSpec = Motion.standardTween(reduce),
        label = "shoppingFade",
    )
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(48.dp)
                .toggleable(value = item.isChecked, role = Role.Checkbox, onValueChange = { toggle() })
                .semantics { contentDescription = item.name },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedCheck(
                checked = item.isChecked,
                size = 24.dp,
                fill = MaterialTheme.colorScheme.primary,
                outline = MaterialTheme.colorScheme.onSurfaceVariant,
                tick = MaterialTheme.colorScheme.onPrimary,
            )
        }
        Column(Modifier.weight(1f).graphicsLayer { alpha = fade }.clickable(onClick = toggle)) {
            Text(
                listOf(item.name, qty).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                textDecoration = if (item.isChecked) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            item.note?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // A row that matches one of the person's allergens is marked (never hidden): the local engine on the item name.
            allergen?.let { Box(Modifier.padding(top = 2.dp)) { com.zeroindex.intake.ui.addfood.RowAllergenChip(it) } }
            // Shopping is where the label gets read, so this is the most useful place for the nudge.
            if (!item.isChecked) checkLabelReasonFor(item.name)?.let { CheckLabelChip(it, Modifier.padding(top = 2.dp)) }
        }
        IconButton(
            onClick = { onRemove(item.id) },
            modifier = Modifier.size(48.dp),
        ) { Icon(IntakeIcons.Close, contentDescription = "Remove ${item.name}", modifier = Modifier.size(IconSize.Default)) }
    }
}

@Composable
private fun AddItemRow(onAdd: (String, String, StoreCategory) -> Unit) {
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(name, { name = it }, label = { Text("Add an item") }, singleLine = true, modifier = Modifier.weight(2f), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
        OutlinedTextField(qty, { qty = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(
            onClick = {
                val key = ShoppingListBuilder.normalise(name)
                onAdd(name, qty, ShoppingListBuilder.categoryOf(key))
                name = ""; qty = ""
            },
            enabled = name.isNotBlank(),
            shape = IntakeShape.Button,
            modifier = Modifier.heightIn(min = 56.dp),
        ) { Text("Add") }
    }
}

@Composable
private fun StepsAccordion(main: RecipeContent?, onOpenCook: () -> Unit) {
    val steps = main?.steps.orEmpty()
    Accordion("Step by step · ${steps.size} steps") {
        if (steps.isEmpty()) {
            Text("No steps saved for this recipe.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            steps.forEachIndexed { i, s ->
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.widthIn(min = 26.dp))
                    Text(s, style = MaterialTheme.typography.bodyMedium)
                }
            }
            TextButton(onClick = onOpenCook, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open cook mode →") }
        }
        if (main != null && main.ingredientLines.isNotEmpty()) {
            Eyebrow("Ingredients", Modifier.padding(top = 8.dp))
            main.ingredientLines.forEach { line ->
                Text(line, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 1.dp))
                checkLabelReasonFor(line)?.let { CheckLabelChip(it, Modifier.padding(bottom = 4.dp)) }
            }
        }
    }
}

@Composable
private fun OtherWaysAccordion(c: WeekContent) {
    Accordion("Other ways to eat it") {
        val any = c.extras.variations.isNotEmpty() || c.variations.isNotEmpty() || c.extras.note.isNotBlank()
        if (!any) {
            Text("Nothing added for this week.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        c.extras.variations.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
        c.variations.forEach { v ->
            Text(
                "• ${v.recipe.name}" + if (v.macros.isComplete) " · ${v.macros.perServing.kcal.roundToInt()} kcal" else "",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 3.dp),
            )
        }
        if (c.extras.note.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            SandNote(c.extras.note, title = "Note for this week")
        }
    }
}

@Composable
private fun EveryWeekAccordion(meta: PlanMeta) {
    Accordion("Every week") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (meta.intro.isNotBlank()) Text(meta.intro, style = MaterialTheme.typography.bodySmall)
            listOf(
                "Standing breakfasts" to meta.standingBreakfasts,
                "Standing snacks" to meta.standingSnacks,
                "Hidden dairy checklist" to meta.hiddenDairyChecklist,
                "Pantry: buy once" to meta.pantry,
            ).forEach { (title, list) ->
                if (list.isNotEmpty()) {
                    Eyebrow(title)
                    list.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
            if (meta.eatOutNotes.isNotBlank()) {
                Eyebrow("Eating out")
                Text(meta.eatOutNotes, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** The line under a recipe's name: kcal and protein per serving, or the servings count. Shared by the row and the card. */
private fun recipeSummary(recipe: RecipeEntity, estimatedKcal: Double?): String = listOfNotNull(
    recipe.kcalPerServing?.let { "${it.roundToInt()} kcal" }
        ?: estimatedKcal?.let { "~${it.roundToInt()} kcal" },
    recipe.proteinPerServing?.let { "${it.roundToInt()} g protein" },
    when {
        recipe.kcalPerServing != null -> "per serving"
        estimatedKcal != null -> "per serving, estimated"
        else -> null
    },
).joinToString(" · ").ifBlank { "${recipe.servings} servings" }

/** The allergen chip of a recipe row or card: today's verdict when there is one, else the stored flag. */
@Composable
private fun RecipeVerdictChip(recipe: RecipeEntity, allergen: com.zeroindex.intake.ui.addfood.RowAllergen?) {
    if (allergen != null) {
        com.zeroindex.intake.ui.addfood.RowAllergenChip(allergen)
    } else if (recipe.allergenStatus == AllergenStatus.MAY_CONTAIN) {
        IntakeChip("Check allergens", tone = ChipTone.Warn)
    } else if (recipe.allergenStatus == AllergenStatus.CHECK_LABEL) {
        CheckLabelChip(null)
    }
}

/**
 * `.rc`: a recipe card for the two-column My recipes grid. A 104 dp `soft` photo well with the verdict chip at its top right,
 * then the name and the per-serving line. The verdict is the same one [RecipeRow] shows, from the same mapper.
 */
@Composable
internal fun RecipeCard(
    recipe: RecipeEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    allergen: com.zeroindex.intake.ui.addfood.RowAllergen? = null,
    estimatedKcal: Double? = null,
) {
    IntakeCard(
        modifier = modifier.pressScale().clickable(onClick = onClick),
        shape = IntakeShape.TileLarge,
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 104.dp)
                .clip(IntakeShape.Thumb)
                .background(MaterialTheme.intake.soft),
        ) {
            com.zeroindex.intake.ui.images.RecipePhoto(recipe.imageUrl, height = 104.dp)
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) { RecipeVerdictChip(recipe, allergen) }
        }
        Column(Modifier.padding(horizontal = 6.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(recipe.name, style = MaterialTheme.typography.titleMedium)
            Text(
                recipeSummary(recipe, estimatedKcal),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (recipe.origin == RecipeOrigin.HUNTER) Tag("From the web") else if (recipe.origin == RecipeOrigin.LINK) Tag("From a link")
        }
    }
}

@Composable
internal fun RecipeRow(
    recipe: RecipeEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Today's verdict from the local engine, when the person avoids anything. Replaces the stored flag below. */
    allergen: com.zeroindex.intake.ui.addfood.RowAllergen? = null,
    /** Calories per serving estimated from the ingredient lines, when the page gave none. Shown with a "~". */
    estimatedKcal: Double? = null,
) {
    IntakeCard(modifier = modifier.pressScale().clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (recipe.imageUrl != null) {
                com.zeroindex.intake.ui.images.ThumbTile(
                    name = recipe.name, imageUrl = recipe.imageUrl, size = 52.dp, fromRecipePage = true,
                )
                Spacer(Modifier.size(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(recipe.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = recipeSummary(recipe, estimatedKcal),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (recipe.origin == RecipeOrigin.HUNTER) Tag("From the web") else if (recipe.origin == RecipeOrigin.LINK) Tag("From a link")
        }
        if (allergen != null || recipe.allergenStatus == AllergenStatus.MAY_CONTAIN || recipe.allergenStatus == AllergenStatus.CHECK_LABEL) {
            Spacer(Modifier.height(6.dp))
            RecipeVerdictChip(recipe, allergen)
        }
    }
}
