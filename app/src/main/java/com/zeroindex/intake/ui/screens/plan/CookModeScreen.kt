package com.zeroindex.intake.ui.screens.plan

import androidx.lifecycle.repeatOnLifecycle
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.db.dao.RecipeDao
import com.zeroindex.intake.data.db.entity.RecipeEntity
import com.zeroindex.intake.data.recipe.RecipeNutritionEstimator
import com.zeroindex.intake.data.repository.FoodLogRepository
import com.zeroindex.intake.data.repository.IngredientView
import com.zeroindex.intake.data.repository.RecipeLogger
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.recipe.IngredientScaling
import com.zeroindex.intake.ui.AppMessage
import com.zeroindex.intake.ui.AppMessages
import com.zeroindex.intake.ui.addfood.PendingRecipeLog
import com.zeroindex.intake.ui.allergen.AllergenWarningSheet
import com.zeroindex.intake.ui.screens.today.SlotPickerSheet
import com.zeroindex.intake.data.repository.RecipeRepository
import com.zeroindex.intake.domain.recipe.IngredientSections
import com.zeroindex.intake.domain.plan.CookSteps
import com.zeroindex.intake.domain.plan.StepTimer
import com.zeroindex.intake.timer.CookTimer
import com.zeroindex.intake.timer.CookTimerService
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.SandNote
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import com.zeroindex.intake.ui.components.AccentButton
import com.zeroindex.intake.ui.components.GhostButton
import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.SoftButton
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.NumberSmall
import com.zeroindex.intake.ui.theme.intake
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class CookModeViewModel @Inject constructor(
    private val recipeDao: RecipeDao,
    private val recipes: RecipeRepository,
    private val logger: RecipeLogger,
    private val estimator: RecipeNutritionEstimator,
    private val foodLog: FoodLogRepository,
    private val messages: AppMessages,
    private val settings: com.zeroindex.intake.data.settings.SettingsRepository,
) : ViewModel() {
    /** The rest-end sound from Settings, played when a cook timer finishes. */
    val restSound: StateFlow<com.zeroindex.intake.domain.training.RestSound> = settings.settings
        .map { it.restEndSound }
        .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.zeroindex.intake.domain.training.RestSound.DEFAULT)
    private val _ingredients = MutableStateFlow<List<IngredientView>>(emptyList())
    val ingredients: StateFlow<List<IngredientView>> = _ingredients.asStateFlow()
    private val _recipe = MutableStateFlow<RecipeEntity?>(null)
    val recipe: StateFlow<RecipeEntity?> = _recipe.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _pending = MutableStateFlow<PendingRecipeLog?>(null)
    val pending: StateFlow<PendingRecipeLog?> = _pending.asStateFlow()

    /**
     * "Done cooking, log a serving": the same recipe logging path as the recipe screen and Log food. The allergen scan
     * runs first and a match waits behind the warning sheet. [onLogged] runs once a serving is saved.
     */
    fun requestLog(slot: MealSlot, onLogged: () -> Unit) {
        val recipe = _recipe.value ?: return
        viewModelScope.launch {
            val scan = logger.scan(recipe)
            if (scan.hasAnything) {
                _pending.value = PendingRecipeLog(recipe.id, recipe.name, scan, logger.evidenceText(recipe))
            } else if (logNow(recipe, slot)) {
                onLogged()
            }
        }
    }

    fun confirmPending(slot: MealSlot, onLogged: () -> Unit) {
        val recipe = _recipe.value ?: return
        val note = _pending.value?.let { com.zeroindex.intake.domain.allergen.AllergenOverride.noteFor(it.scan) }
        _pending.value = null
        viewModelScope.launch { if (logNow(recipe, slot, note)) onLogged() }
    }

    fun dismissPending() { _pending.value = null }

    private suspend fun logNow(recipe: RecipeEntity, slot: MealSlot, overrideNote: String? = null): Boolean {
        // Protein, carbs or fat the recipe lacks come from the on-phone estimate when there is one, as on its own screen.
        val missing = recipe.kcalPerServing == null || recipe.proteinPerServing == null ||
            recipe.carbsPerServing == null || recipe.fatPerServing == null
        val lines = _ingredients.value
        val estimate = if (missing && lines.isNotEmpty()) {
            runCatching { estimator.estimateView(lines, recipe.servings).perServing }.getOrNull()
        } else {
            null
        }
        val logged = logger.logServings(recipe, slot, estimate)
        val entry = if (logged != null && overrideNote != null) foodLog.markOverridden(logged, overrideNote) else logged
        if (entry == null) {
            messages.post(AppMessage("${recipe.name} has no calories listed, so a serving was not logged."))
            return false
        }
        messages.post(AppMessage("Logged ${recipe.name} to ${slot.label}", "Undo") { foodLog.softDelete(entry.id) })
        return true
    }

    fun load(recipeId: String) {
        viewModelScope.launch {
            _recipe.value = recipeDao.findById(recipeId)
            _ingredients.value = runCatching { recipes.view(recipeId, settings.settings.first().volumeUnit)?.ingredients.orEmpty() }.getOrDefault(emptyList())
            _loaded.value = true
        }
    }
}

/**
 * Cook mode (SPEC §9): full screen, screen kept awake, one step at a time in
 * large type, swipe between steps. Used with greasy hands, so every control is
 * at least 72dp and nothing needs precision.
 */
@Composable
fun CookModeScreen(
    recipeId: String,
    contentPadding: PaddingValues,
    onClose: () -> Unit,
    viewModel: CookModeViewModel = hiltViewModel(),
) {
    LaunchedEffect(recipeId) { viewModel.load(recipeId) }
    val recipe by viewModel.recipe.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val ingredients by viewModel.ingredients.collectAsStateWithLifecycle()
    val restSound by viewModel.restSound.collectAsStateWithLifecycle()

    // The screen stays on only while cook mode is showing.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val steps = remember(recipe) { recipe?.let { CookSteps.split(it.instructions) }.orEmpty() }
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    var finished by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var pickedSlot by remember { mutableStateOf(MealSlot.DINNER) }
    // Cook mode is a dark surface drawn outside any Surface, so LocalContentColor would stay the default near-black: set it to the
    // dark theme's on-surface so every Text without an explicit colour (the step text, "INGREDIENTS") reads on the dark ground.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface,
    ) {
    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        if (recipe == null || steps.isEmpty()) {
            Column(Modifier.padding(IntakeSpacing.ScreenGutter), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    if (!loaded) "Loading…" else "No steps to cook from",
                    style = MaterialTheme.typography.headlineMedium,
                )
                if (loaded) Text("This recipe has no saved steps.", style = MaterialTheme.typography.bodyLarge)
                BigButton("Close", onClose, Modifier.fillMaxWidth(), primary = true)
            }
        } else {
            CookPager(recipe!!, steps, ingredients, restSound, onClose, onFinished = { finished = true })
        }
    }
    }

    if (finished && recipe != null) {
        AlertDialog(
            onDismissRequest = { finished = false },
            title = { Text("Done cooking") },
            text = { Text("Log a serving of ${recipe!!.name}? You can change the amount later on Today.") },
            confirmButton = { TextButton(onClick = { finished = false; picking = true }) { Text("Log a serving") } },
            dismissButton = { TextButton(onClick = onClose) { Text("Close without logging") } },
        )
    }
    if (picking) {
        SlotPickerSheet(
            title = "Log a serving to",
            onDismiss = { picking = false },
            onPick = { slot ->
                picking = false
                pickedSlot = slot
                viewModel.requestLog(slot, onClose)
            },
            slots = MealSlot.MEALS,
        )
    }
    pending?.let { p ->
        AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(pickedSlot.name),
            foodName = p.name,
            scan = p.scan,
            ingredientText = p.ingredientText,
            onDismiss = viewModel::dismissPending,
            onLogAnyway = { viewModel.confirmPending(pickedSlot, onClose) },
        )
    }
}

@Composable
private fun CookPager(
    recipe: RecipeEntity,
    steps: List<String>,
    ingredients: List<IngredientView>,
    restSound: com.zeroindex.intake.domain.training.RestSound,
    onClose: () -> Unit,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    // The checklist is scaled to the servings chosen here (the recipe's own servings to start); ticks survive rotation.
    var servings by rememberSaveable(recipe.id) { mutableStateOf(recipe.servings.coerceAtLeast(1)) }
    var ticked by rememberSaveable(recipe.id) { mutableStateOf(setOf<String>()) }
    var checklistOpen by rememberSaveable(recipe.id) { mutableStateOf(true) }
    val factor = IngredientScaling.factor(servings, recipe.servings)
    val pager = rememberPagerState(pageCount = { steps.size })
    val scope = rememberCoroutineScope()
    val timers by CookTimerService.timers.collectAsStateWithLifecycle()
    var notificationsDenied by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf<Triple<String, String, Int>?>(null) }

    // Remaining time comes from each timer's deadline; this only repaints it.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { while (true) { now = SystemClock.elapsedRealtime(); delay(250) } } }

    // A timer seen running that is no longer in the service has finished or been cancelled.
    val seen = remember { mutableMapOf<String, CookTimer>() }
    val finished = remember { mutableStateOf(setOf<String>()) }
    timers.forEach { seen[it.id] = it }
    seen.values.toList().forEach { t ->
        if (timers.none { it.id == t.id }) {
            if (t.endsAtElapsed <= now + 1000) finished.value = finished.value + t.id
            seen.remove(t.id)
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsDenied = !granted
        // The timer runs either way; only the notification is lost.
        waiting?.let { (id, label, seconds) -> CookTimerService.start(context, id, label, seconds, restSound) }
        waiting = null
    }
    fun startTimer(id: String, label: String, seconds: Int) {
        finished.value = finished.value - id
        val needsAsk = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAsk && !notificationsDenied) {
            waiting = Triple(id, label, seconds)
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            if (needsAsk) notificationsDenied = true
            CookTimerService.start(context, id, label, seconds, restSound)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = IntakeSpacing.ScreenGutter), verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // The 44 dp circle is what shows; the touch target around it stays 72 dp (this screen's rule for every control).
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(72.dp).semantics { contentDescription = "Close cook mode" },
            ) {
                Surface(color = MaterialTheme.intake.soft, contentColor = MaterialTheme.colorScheme.onSurface, shape = CircleShape, modifier = Modifier.size(IntakeSpacing.TouchTarget)) {
                    Box(contentAlignment = Alignment.Center) { Icon(IntakeIcons.Close, contentDescription = null, modifier = Modifier.size(IconSize.Default)) }
                }
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Eyebrow("Step ${pager.currentPage + 1} of ${steps.size}")
                Text("Screen stays awake", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // One segment per step (a hairline progress), the steps done so far in ink and the rest in `line`.
        if (steps.size <= 16) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                steps.indices.forEach { i ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(6.dp)
                            .background(
                                if (i <= pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            ),
                    )
                }
            }
        } else {
            LinearProgressIndicator(
                progress = { (pager.currentPage + 1) / steps.size.toFloat() },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
        if (notificationsDenied) {
            SandNote("Notifications are off, so timers only show here and will not chime when you leave the app.")
        }

        if (ingredients.isNotEmpty()) {
            Checklist(
                ingredients = ingredients,
                factor = factor,
                servings = servings,
                onServings = { servings = it.coerceIn(1, 99) },
                ticked = ticked,
                onToggle = { key -> ticked = if (key in ticked) ticked - key else ticked + key },
                open = checklistOpen,
                onOpen = { checklistOpen = it },
            )
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
            val text = steps[page]
            val durations = remember(text) { CookSteps.durations(text) }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Eyebrow(recipe.name)
                Text(text, style = MaterialTheme.typography.headlineLarge.copy(lineHeight = 40.sp))
                durations.forEachIndexed { i, d ->
                    val id = "${recipe.id}:$page:$i"
                    TimerChip(
                        step = d,
                        timer = timers.firstOrNull { it.id == id },
                        done = id in finished.value,
                        now = now,
                        onStart = { startTimer(id, "Step ${page + 1} · ${recipe.name}", d.seconds) },
                        onCancel = { CookTimerService.cancel(context, id) },
                    )
                }
                if (steps.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Swipe left or right to move between steps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (steps.size > 1) {
                BigButton("←", { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } },
                    Modifier.size(width = 88.dp, height = 72.dp), description = "Previous step")
            }
            if (pager.currentPage == steps.lastIndex) {
                BigButton("Done cooking", onFinished, Modifier.weight(1f), primary = true)
            } else {
                BigButton("Next step", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.weight(1f), primary = true)
            }
        }
    }
}

/**
 * The ingredient checklist at the top of cook mode: scaled to the servings chosen (IngredientScaling), grouped as the
 * recipe groups them, each line ticked off as it goes in. It scrolls inside a limited height and can be folded away so
 * the step below gets the screen.
 */
@Composable
private fun Checklist(
    ingredients: List<IngredientView>,
    factor: Double,
    servings: Int,
    onServings: (Int) -> Unit,
    ticked: Set<String>,
    onToggle: (String) -> Unit,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
) {
    IntakeCard(modifier = Modifier.fillMaxWidth()) {
        // The eyebrow has its own line: sharing one with the stepper left it a few dp and broke "INGREDIENTS" mid-word.
        Eyebrow("Ingredients · ${ticked.size} of ${ingredients.size} ready")
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Surface(color = MaterialTheme.intake.soft, shape = IntakeShape.Pill) {
                Row(Modifier.padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconCircleButton(IntakeIcons.Minus, "Fewer servings", onClick = { onServings(servings - 1) })
                    Text(
                        "$servings ${if (servings == 1) "serving" else "servings"}",
                        style = NumberSmall,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    IconCircleButton(IntakeIcons.Plus, "More servings", onClick = { onServings(servings + 1) })
                }
            }
            GhostButton(onClick = { onOpen(!open) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (open) "Hide" else "Show") }
        }
        if (open) {
            val listScroll = rememberScrollState()
            Column(
                Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(listScroll),
            ) {
                // Group headers stay, so "butter" under the chicken and "butter" under the sauce are not confused.
                IngredientSections.of(ingredients) { it.group }.forEach { section ->
                    section.label?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
                    }
                    section.items.forEach { line ->
                        val done = line.key in ticked
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(value = done, role = Role.Checkbox, onValueChange = { onToggle(line.key) }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = done, onCheckedChange = null)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                // The same per-ingredient allergen marker as the recipe screen.
                                ingredientTaggedText(IngredientScaling.scaleLine(line.text, factor), line.tag),
                                fontSize = 20.sp,
                                lineHeight = 26.sp,
                                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                            )
                        }
                    }
                }
            }
            // The list is cut off at its height: say so while there is more below, so no row looks like the last one. The hint's
            // line is always reserved and only its text fades: removing it at the bottom shrank the card by a line, which
            // pulled everything under the checklist upwards (the "pop" at the end of the list).
            val hintAlpha = if (listScroll.canScrollForward) 1f else 0f
            Text(
                "More ingredients below",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp).graphicsLayer { alpha = hintAlpha },
            )
        }
    }
}

@Composable
private fun TimerChip(step: StepTimer, timer: CookTimer?, done: Boolean, now: Long, onStart: () -> Unit, onCancel: () -> Unit) {
    val running = timer != null
    val label = when {
        running -> "⏱ ${CookSteps.formatClock(timer!!.remainingSeconds(now))} · tap to cancel"
        done -> "✓ ${CookSteps.formatShort(step.seconds)} timer finished · tap to run again"
        else -> "⏱ Start ${CookSteps.formatShort(step.seconds)} timer"
    }
    val modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
    // The running timer is the lime one; a timer yet to start is a quiet `soft` pill.
    if (running) {
        AccentButton(onClick = onCancel, modifier = modifier) {
            Text(label, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    } else {
        SoftButton(onClick = onStart, modifier = modifier) {
            Text(label, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BigButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    description: String? = null,
) {
    val m = modifier.heightIn(min = 72.dp).let { if (description != null) it.semantics { contentDescription = description } else it }
    if (primary) {
        AccentButton(onClick = onClick, modifier = m) { Text(label, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
    } else {
        SoftButton(onClick = onClick, modifier = m) { Text(label, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
    }
}


/** Cook mode is always dark, so the status and navigation bar icons must be light for as long as it shows; restored on leaving. */
@Composable
fun CookModeLightIconsOnDark() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        val wasStatus = controller?.isAppearanceLightStatusBars
        val wasNav = controller?.isAppearanceLightNavigationBars
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            if (wasStatus != null) controller.isAppearanceLightStatusBars = wasStatus
            if (wasNav != null) controller.isAppearanceLightNavigationBars = wasNav
        }
    }
}
