@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.screens.workout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import com.zeroindex.intake.ui.components.sheetListScrollGuard
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.repository.ExercisePrescription
import com.zeroindex.intake.domain.motion.MotionRules
import com.zeroindex.intake.domain.training.RankedSwap
import com.zeroindex.intake.domain.training.RestRules
import com.zeroindex.intake.domain.training.UpNext
import com.zeroindex.intake.domain.training.WorkoutClock
import com.zeroindex.intake.domain.training.RepTarget
import com.zeroindex.intake.domain.training.TrainText
import com.zeroindex.intake.timer.TimerService
import com.zeroindex.intake.ui.components.AccentNote
import com.zeroindex.intake.ui.components.ChoiceChip
import com.zeroindex.intake.ui.components.ExerciseThumb
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.PlateVisual
import com.zeroindex.intake.ui.components.Tag
import com.zeroindex.intake.ui.motion.RestRing
import com.zeroindex.intake.ui.screens.train.ExerciseDetailSheet
import com.zeroindex.intake.ui.screens.train.ExercisePickerSheet
import com.zeroindex.intake.domain.training.history.ForgottenWorkoutPolicy
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.zeroindex.intake.ui.components.AccentButton
import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IconCircleStyle
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.components.ListCard
import com.zeroindex.intake.ui.components.ListDivider
import com.zeroindex.intake.ui.components.SoftButton
import com.zeroindex.intake.ui.components.heroMuted
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.SpaceGrotesk
import com.zeroindex.intake.ui.theme.intake
import kotlinx.coroutines.delay
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import com.zeroindex.intake.domain.motion.RestBubbleDock
import com.zeroindex.intake.ui.motion.LocalReduceMotion

/**
 * The active workout (IA v5 6e, the `a-workout` frame): header with the clock, sets done and Finish; a rest strip with a
 * countdown ring; the exercise in hand as a card of set rows with a Previous column; Up next below. The back arrow
 * minimises the session (the session bar on the tab roots brings it back), Finish opens the summary.
 */
@Composable
fun ActiveWorkoutScreen(
    contentPadding: PaddingValues,
    onMinimise: () -> Unit,
    onFinished: (sessionId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ActiveWorkoutViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val timer by TimerService.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var picking by remember { mutableStateOf(false) }
    var detailFor by remember { mutableStateOf<String?>(null) }
    var swapFor by remember { mutableStateOf<String?>(null) }
    var plateSheetFor by remember { mutableStateOf<Pair<Double, String>?>(null) }
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var restSheetFor by remember { mutableStateOf<String?>(null) }

    // Clock: trained time, which stops while the workout is paused (the pause lives in memory and preferences, not the database).
    val startedAt = state.session?.startedAt
    val pause = state.pause
    val paused = pause?.isPaused == true
    // Read only inside the header's clock lambda, so the one-second tick recomposes the header and not the whole screen: the
    // list of exercises below (thumbnails, set rows) used to be redone every second (Q9-4).
    val elapsedState = produceState(0L, startedAt, pause) {
        // Wall clock readings only drive the display; the saved start is re-anchored once through the view model.
        var reanchored = false
        var shownStart = startedAt
        while (startedAt != null) {
            val now = System.currentTimeMillis()
            // The clock was set back past the start: count from now rather than sit at 0:00 until it catches up (Q8-10).
            // The display moves at once; the saved start follows (once).
            val anchor = WorkoutClock.reanchoredStart(startedAt, now)
            if (anchor != startedAt) {
                shownStart = anchor
                if (!reanchored) { reanchored = true; viewModel.reanchorClock(now) }
            }
            val next = WorkoutClock.trainedMs(shownStart ?: startedAt, pause, now)
            // Whole seconds only: a state write that changes nothing visible is skipped.
            if (next / 1000 != value / 1000 || value == 0L) value = next
            delay(1_000)
        }
    }

    // "Still training?": a workout with no activity for the threshold (Settings > Training) offers to end at the last set.
    var keepGoingAt by remember { mutableStateOf<Long?>(null) }
    val nowTick by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(30_000)
        }
    }
    val forgotten = state.session?.takeIf { !state.loading && it.finishedAt == null }?.let { session ->
        val last = state.loggedSets.maxByOrNull { it.completedAt }
        ForgottenWorkoutPolicy.check(
            startedAt = session.startedAt,
            lastSetAt = last?.completedAt,
            lastSetRestSec = last?.restTakenSec,
            keepGoingAt = keepGoingAt,
            now = nowTick,
            thresholdMillis = ForgottenWorkoutPolicy.thresholdMillis(state.settings.idleFinishHours),
        )
    }

    // The screen stays on while a workout is open, unless the person turned that off in Settings > Training.
    val view = LocalView.current
    DisposableEffect(state.settings.keepScreenAwake) {
        view.keepScreenOn = state.settings.keepScreenAwake
        onDispose { view.keepScreenOn = false }
    }

    // A short light pulse when a rest runs out (only if the setting is on). Skipping or ending a rest by hand does not pulse.
    var lastRemaining by remember { mutableIntStateOf(0) }
    var pulse by remember { mutableStateOf(false) }
    LaunchedEffect(timer.remainingSeconds, timer.totalSeconds) {
        if (state.settings.restEndFlash && lastRemaining > 0 && timer.remainingSeconds == 0 && timer.totalSeconds > 0) {
            pulse = true
            delay(450)
            pulse = false
        }
        lastRemaining = timer.remainingSeconds
    }
    val pulseAlpha by animateFloatAsState(if (pulse) 0.35f else 0f, tween(if (pulse) 80 else 350), label = "rest-end-pulse")

    val setPaused = { value: Boolean ->
        viewModel.setPaused(value)
        if (value) TimerService.pause(context) else TimerService.resume(context)
    }

    val finishNow = {
        TimerService.stop(context)
        viewModel.finish(onFinished)
        Unit
    }

    Box(modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
            .imePadding(),
    ) {
        WorkoutHeader(
            title = state.title,
            clock = { TrainText.clock(elapsedState.value) },
            progress = TrainText.setsProgress(state.doneSets, state.totalSets),
            paused = paused,
            onTogglePause = { setPaused(!paused) },
            onMinimise = onMinimise,
            onFinish = { confirmFinish = true },
        )
        LiveUpdateHint(samsungNowBar = state.settings.samsungNowBar)
        // The rest bubble floats over the list (frosted, the list is its blur source) and docks at the list's end. While a
        // rest shows, the list ends in a spacer the height of the bubble, so nothing is ever hidden behind it.
        // While the keyboard is open for a set row the bubble steps aside: it would hide the row being edited (Q7-8).
        val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val restShown = (timer.running || timer.remainingSeconds > 0) && !keyboardOpen
        val haze = rememberHazeState()
        val listState = rememberLazyListState()
        val density = LocalDensity.current
        var bubbleHeightPx by remember { mutableIntStateOf(0) }
        val bubbleMargin = contentPadding.calculateBottomPadding() + RestBubbleGap
        if (state.loading) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
          Box(Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().hazeSource(haze),
                contentPadding = PaddingValues(
                    start = IntakeSpacing.ScreenGutter,
                    end = IntakeSpacing.ScreenGutter,
                    top = 8.dp,
                    bottom = contentPadding.calculateBottomPadding() + if (restShown) RestBubbleGap else 32.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
            ) {
                val current = state.current
                if (current == null) {
                    item(key = "empty") {
                        AccentNote(
                            lead = "Empty workout",
                            body = "Pick the exercises as you go and log your sets. Everything still counts towards your history and weekly volume.",
                            container = MaterialTheme.intake.soft,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    item(key = "add-first") {
                        Button(
                            onClick = { picking = true },
                            shape = IntakeShape.Button,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) { Text("Add an exercise", style = MaterialTheme.typography.labelLarge) }
                    }
                } else {
                    item(key = "card-${state.slotKey(current)}") {
                        ExerciseSetsCard(
                            item = current,
                            state = state,
                            canMoveUp = state.currentIndex > 0,
                            canMoveDown = state.currentIndex < state.prescriptions.lastIndex,
                            onOpenDetail = { detailFor = current.exercise.id },
                            onSwap = { swapFor = state.slotKey(current) },
                            onMove = { delta -> viewModel.move(state.currentIndex, delta) },
                            onAddSet = { viewModel.addSet(state.slotKey(current)) },
                            onShowPlates = { kg, label -> plateSheetFor = kg to label },
                            onLogSet = { setIndex, weightKg, reps, isFailure, rpe ->
                                // Logging a set carries a paused workout on.
                                if (paused) setPaused(false)
                                viewModel.logSet(
                                    exerciseId = current.exercise.id,
                                    programExerciseId = current.programExercise?.id,
                                    setIndex = setIndex,
                                    weightKg = weightKg,
                                    reps = reps,
                                    rpe = rpe,
                                    isWarmup = false,
                                    isFailure = isFailure,
                                    restTakenSec = null,
                                )
                                // SPEC §10: rest starts when a set is done. "No timer" (0 seconds) starts nothing.
                                val restSeconds = RestRules.clamp(state.restSecFor(current))
                                if (restSeconds > RestRules.NO_TIMER) {
                                    TimerService.start(
                                        context = context,
                                        seconds = restSeconds,
                                        label = "Rest · ${current.exercise.name}",
                                        vibrate = state.settings.restTimerVibrate,
                                        sound = state.settings.restEndSound,
                                    )
                                } else {
                                    TimerService.stop(context)
                                }
                            },
                            onUndoSet = viewModel::deleteSet,
                            onSetEffort = viewModel::setEffort,
                            restSec = state.restSecFor(current),
                            onOpenRest = { restSheetFor = state.slotKey(current) },
                        )
                    }
                    // Every entry of the workout is listed, the one in hand marked, and the count is the number of entries: the
                    // same exercise twice is two rows (each with its own sets).
                    val entries = state.prescriptions.withIndex().toList()
                    if (entries.size > 1) {
                        item(key = "next-head") {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                                Text("Up next", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                Text(
                                    "${entries.size} ${if (entries.size == 1) "exercise" else "exercises"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        item(key = "next-list") {
                            ListCard {
                                entries.forEachIndexed { n, (index, p) ->
                                    if (n > 0) ListDivider()
                                    UpNextRow(p, state, isCurrent = index == state.currentIndex, onClick = { viewModel.pick(index) })
                                }
                            }
                        }
                    }
                    item(key = "add-more") {
                        LineButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(IntakeIcons.Plus, contentDescription = null, modifier = Modifier.size(IconSize.Small))
                            Spacer(Modifier.width(6.dp))
                            Text("Add exercise", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (state.totalSets > 0 && state.doneSets >= state.totalSets) {
                        item(key = "all-done") {
                            AccentButton(onClick = { confirmFinish = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Finish workout", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                // Where the bubble docks: an empty slot as tall as the bubble, after everything else in the list.
                if (restShown && bubbleHeightPx > 0) {
                    item(key = RestDockKey) { Spacer(Modifier.height(with(density) { bubbleHeightPx.toDp() })) }
                }
            }
            val reduce = LocalReduceMotion.current
            // Floats at the bottom of the list; once the list is scrolled far enough that its end slot would be higher, the
            // bubble follows the slot, so at the very end it sits in the list under "Add exercise". Continuous, no jump.
            val dockOffset = remember(listState, bubbleHeightPx, bubbleMargin) {
                derivedStateOf {
                    val info = listState.layoutInfo
                    val slot = info.visibleItemsInfo.lastOrNull { it.key == RestDockKey }
                    if (slot == null) {
                        0
                    } else {
                        val viewport = info.viewportEndOffset - info.viewportStartOffset
                        val floatingTop = RestBubbleDock.floatingTop(viewport, bubbleHeightPx, with(density) { bubbleMargin.roundToPx() })
                        RestBubbleDock.offset(slotTop = slot.offset - info.viewportStartOffset, floatingTop = floatingTop)
                    }
                }
            }
            RestBubbleHost(
                visible = restShown,
                enter = if (reduce) EnterTransition.None else fadeIn() + slideInVertically { it / 2 },
                exit = if (reduce) ExitTransition.None else fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter).offset { IntOffset(0, dockOffset.value) },
            ) {
                RestStrip(
                    remaining = timer.remainingSeconds,
                    total = timer.totalSeconds,
                    glideTo = MotionRules.restRingTarget(timer.remainingSeconds, timer.totalSeconds, timer.running, timer.paused),
                    label = timer.label.ifBlank { "Rest" },
                    paused = timer.paused,
                    upNext = state.upNext?.let { next ->
                        val unit = state.settings.weightUnit
                        val weight = when {
                            next.weightKg > 0 -> com.zeroindex.intake.domain.units.WeightText.format(next.weightKg, unit).let { if (next.bodyweight) "+$it" else it }
                            next.bodyweight -> com.zeroindex.intake.domain.training.SetRowText.BODYWEIGHT
                            else -> ""
                        }
                        UpNext.text(next, weight)
                    },
                    onAdd = { TimerService.extend(context, RestRules.STEP_SECONDS, state.settings.restTimerVibrate) },
                    onSubtract = { TimerService.extend(context, -RestRules.STEP_SECONDS, state.settings.restTimerVibrate) },
                    onSkip = { TimerService.stop(context) },
                    hazeState = haze,
                    modifier = Modifier
                        .padding(bottom = bubbleMargin)
                        .onSizeChanged { size ->
                            // onSizeChanged sits after the bottom padding in this chain, so size is already the bubble itself,
                            // without the margin under it. (Subtracting the margin again left the slot too short and the bubble
                            // overlapped "Add exercise" by exactly the margin.)
                            val h = size.height
                            if (h > 0 && h != bubbleHeightPx) bubbleHeightPx = h
                        },
                )
            }
          }
        }
    }
    if (pulseAlpha > 0f) {
        Box(Modifier.fillMaxSize().alpha(pulseAlpha).background(MaterialTheme.intake.accent))
    }
    }

    detailFor?.let { id -> ExerciseDetailSheet(exerciseId = id, onDismiss = { detailFor = null }) }
    restSheetFor?.let { id ->
        val p = state.prescriptions.firstOrNull { state.slotKey(it) == id }
        if (p != null) {
            RestSheet(
                exerciseName = p.exercise.name,
                seconds = state.restSecFor(p),
                onChange = { viewModel.setRest(id, it) },
                onDismiss = { restSheetFor = null },
            )
        }
    }
    if (picking) {
        ExercisePickerSheet(
            title = "Add an exercise",
            onPick = { id -> viewModel.addExercise(id); picking = false },
            onDismiss = { picking = false },
        )
    }
    swapFor?.let { id ->
        val swapping = state.prescriptions.firstOrNull { state.slotKey(it) == id }
        SwapSheet(
            exerciseName = swapping?.exercise?.name.orEmpty(),
            load = { swapping?.let { viewModel.swapOptions(it.exercise.id) }.orEmpty() },
            onPick = { newId -> viewModel.swap(id, newId); swapFor = null },
            onDismiss = { swapFor = null },
        )
    }
    plateSheetFor?.let { (kg, label) ->
        val load = state.plateLoad(kg)
        ModalBottomSheet(onDismissRequest = { plateSheetFor = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = IntakeSpacing.ScreenGutter).padding(bottom = 28.dp)) {
                PlateVisual(
                    title = "Plates · $label total",
                    perSide = load.perSide,
                    description = "Per side: ${com.zeroindex.intake.domain.training.PlateCalculator.describe(load, state.settings.weightUnit)}",
                )
            }
        }
    }
    if (confirmFinish) {
        FinishDialog(
            doneSets = state.doneSets,
            hasWorkingSets = state.hasWorkingSets,
            onFinish = { confirmFinish = false; finishNow() },
            onKeepGoing = { confirmFinish = false },
            onDiscard = {
                confirmFinish = false
                // Nothing was logged, and "Nothing logged yet · discard this workout" was the question: discarding loses
                // nothing, so it is not asked a second time about sets that do not exist (Q24-7).
                if (state.doneSets == 0) {
                    TimerService.stop(context)
                    viewModel.discard(onMinimise)
                } else {
                    confirmDiscard = true
                }
            },
        )
    }
    if (forgotten != null && !confirmFinish && !confirmDiscard) {
        StillTrainingDialog(
            idleSince = forgotten.idleSince,
            finishAt = forgotten.finishAt,
            now = nowTick,
            onFinish = {
                TimerService.stop(context)
                viewModel.finishAt(forgotten.finishAt, onFinished)
            },
            onKeepGoing = { keepGoingAt = System.currentTimeMillis() },
            onDiscard = {
                keepGoingAt = System.currentTimeMillis()
                if (state.doneSets == 0) {
                    TimerService.stop(context)
                    viewModel.discard(onMinimise)
                } else {
                    confirmDiscard = true
                }
            },
        )
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this workout?") },
            text = { Text("The sets you logged in it are hidden and will not count towards your history or your weekly volume.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    TimerService.stop(context)
                    viewModel.discard(onMinimise)
                }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep going") } },
        )
    }
}

/**
 * "Still training?" after a long quiet stretch. Finish ends the workout at the last set and its rest, never at the moment you
 * answer, so the length stays honest; nothing is thrown away.
 */
@Composable
private fun StillTrainingDialog(
    idleSince: Long,
    finishAt: Long?,
    now: Long,
    onFinish: () -> Unit,
    onKeepGoing: () -> Unit,
    onDiscard: () -> Unit,
) {
    val is24 = android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    fun clockOf(millis: Long) = com.zeroindex.intake.domain.time.ClockLabel.fromMillis(millis, java.time.ZoneId.systemDefault(), is24)
    val hours = ((now - idleSince) / 3_600_000L).toInt().coerceAtLeast(1)
    AlertDialog(
        onDismissRequest = onKeepGoing,
        title = { Text("Still training?") },
        text = {
            Text(
                if (finishAt != null) {
                    "Nothing has been logged for about $hours ${if (hours == 1) "hour" else "hours"}. Your last set was at ${clockOf(idleSince)}. " +
                        "Finish this workout at ${clockOf(finishAt)}, or keep going."
                } else {
                    "No set has been logged in this workout for about $hours ${if (hours == 1) "hour" else "hours"}. Keep going, or discard it."
                },
            )
        },
        confirmButton = {
            if (finishAt != null) TextButton(onClick = onFinish) { Text("Finish at ${clockOf(finishAt)}") }
            else TextButton(onClick = onKeepGoing) { Text("Keep going") }
        },
        dismissButton = {
            if (finishAt != null) TextButton(onClick = onKeepGoing) { Text("Keep going") }
            else TextButton(onClick = onDiscard) { Text("Discard", color = MaterialTheme.colorScheme.error) }
        },
    )
}

/** Finish is a choice, not a tap you can regret: finish, keep going, or throw the session away. */
@Composable
private fun FinishDialog(
    doneSets: Int,
    hasWorkingSets: Boolean,
    onFinish: () -> Unit,
    onKeepGoing: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeepGoing,
        title = { Text(if (hasWorkingSets) "Finish workout?" else "Nothing logged yet") },
        text = {
            Column {
                Text(
                    if (hasWorkingSets) {
                        "You logged $doneSets ${if (doneSets == 1) "set" else "sets"}. Finishing opens your summary."
                    } else {
                        "You have not logged a set. Keep going, or discard this workout."
                    },
                )
                // Destructive and on its own line, away from the safe buttons in the dialog's button row.
                TextButton(
                    onClick = onDiscard,
                    modifier = Modifier.padding(top = 16.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Discard workout") }
            }
        },
        confirmButton = {
            if (hasWorkingSets) TextButton(onClick = onFinish) { Text("Finish workout") } else TextButton(onClick = onKeepGoing) { Text("Keep going") }
        },
        dismissButton = {
            if (hasWorkingSets) TextButton(onClick = onKeepGoing) { Text("Keep going") }
        },
    )
}

/** The mockup's top bar: minimise, the day with the clock under it, pause, and a lime Finish pill. */
@Composable
private fun WorkoutHeader(
    title: String,
    clock: () -> String,
    progress: String,
    paused: Boolean,
    onTogglePause: () -> Unit,
    onMinimise: () -> Unit,
    onFinish: () -> Unit,
) {
    val clock = clock()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconCircleButton(IntakeIcons.ChevronDown, "Minimise the workout. It keeps running.", onMinimise)
        Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground)
            Text(
                if (paused) "$clock · Paused · $progress" else "$clock · $progress",
                // Large text steps down a size and may take a second line, so "set 1 of 5" is never cut off (Q18-4).
                style = (if (LocalDensity.current.fontScale > 1.25f) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium)
                    .copy(fontFamily = SpaceGrotesk, fontFeatureSettings = "tnum"),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (paused) MaterialTheme.intake.warn else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { contentDescription = (if (paused) "Paused at $clock" else "Elapsed $clock") + ", $progress" },
            )
        }
        IconButton(
            onClick = onTogglePause,
            modifier = Modifier.size(IntakeSpacing.TouchTarget).semantics {
                contentDescription = if (paused) "Resume the workout clock" else "Pause the workout clock and rest timer"
            },
        ) {
            if (paused) Icon(IntakeIcons.Play, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(IconSize.Default)) else PauseGlyph()
        }
        AccentButton(onClick = onFinish, small = true) { Text("Finish", style = MaterialTheme.typography.labelLarge) }
    }
}

/**
 * Android 16 and later: says where Live Updates stand on this phone, and links to the system's "Live notifications" page
 * for the app when the person can turn them on there. Nothing shows when it is supported. Re-checked every time the app
 * comes back to the front. Debug builds (not preview or release) add one grey diagnostic line.
 */
@Composable
private fun LiveUpdateHint(samsungNowBar: Boolean) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val wl = com.zeroindex.intake.timer.WorkoutLiveUpdate
    var support by remember { mutableStateOf(com.zeroindex.intake.domain.notify.LiveSupport.SUPPORTED) }
    var diagnostic by remember { mutableStateOf<String?>(null) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val currentSamsungNowBar = androidx.compose.runtime.rememberUpdatedState(samsungNowBar)
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                support = wl.liveSupport(context)
                if (com.zeroindex.intake.BuildConfig.BUILD_TYPE == "debug") diagnostic = wl.diagnosticLine(context, currentSamsungNowBar.value)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    val message = when (support) {
        com.zeroindex.intake.domain.notify.LiveSupport.SUPPORTED -> null
        com.zeroindex.intake.domain.notify.LiveSupport.OFF_IN_SETTINGS ->
            "Live notifications are off for Intake, so the workout will not show on the lock screen or status bar chip."
        com.zeroindex.intake.domain.notify.LiveSupport.BELOW_ANDROID_16 -> "Live updates need Android 16. The workout notification still works."
        // Without the bypass nothing promotes Intake on Samsung (the Public edition, or the switch off): stay silent.
        com.zeroindex.intake.domain.notify.LiveSupport.NEEDS_ONE_UI_8_5 -> if (!com.zeroindex.intake.domain.notify.LivePromotion.addSamsungExtras(com.zeroindex.intake.BuildConfig.SAMSUNG_NOW_BAR_BYPASS, samsungNowBar, true)) null else {
            val v = wl.oneUiVersion()?.let { com.zeroindex.intake.domain.notify.LivePromotion.oneUiLabel(it) } ?: "version"
            "This phone's One UI $v keeps the Now Bar and the status-bar pill to Samsung's chosen apps. " +
                "One UI 8.5 or later shows Intake's workout there. The notification itself still works."
        }
    }
    if (message == null && diagnostic == null) return
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = IntakeSpacing.ScreenGutter)) {
        if (message != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (support == com.zeroindex.intake.domain.notify.LiveSupport.OFF_IN_SETTINGS) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(wl.promotionSettingsIntent(context)) }
                    }) { Text("Turn on") }
                }
            }
        }
        diagnostic?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Two rounded bars: the pause glyph, which the icon set does not have. */
@Composable
private fun PauseGlyph() {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(2) { Box(Modifier.size(width = 4.dp, height = 16.dp).clip(IntakeShape.Pill).background(MaterialTheme.colorScheme.onBackground)) }
    }
}

/** Rest, a frosted bubble floating at the bottom while it runs (docking at the list's end): a ring that empties, the time, -15 s, +15 s and Skip, and the next set below. */
@Composable
private fun RestStrip(
    remaining: Int,
    total: Int,
    glideTo: Float,
    label: String,
    paused: Boolean,
    upNext: String?,
    onAdd: () -> Unit,
    onSubtract: () -> Unit,
    onSkip: () -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val onHero = MaterialTheme.intake.onHero
    val hero = MaterialTheme.intake.hero
    // A frosted bubble: the hero colour, translucent over the blurred list. Below API 31 there is no blur, so the fallback is a
    // denser translucent fill that keeps the text legible.
    Surface(
        color = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = onHero,
        shape = IntakeShape.Card,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = IntakeSpacing.ScreenGutter)
            .shadow(8.dp, IntakeShape.Card, ambientColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.25f), spotColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.25f))
            .clip(IntakeShape.Card)
            .hazeEffect(
                state = hazeState,
                style = HazeStyle(
                    backgroundColor = hero,
                    tint = HazeTint(hero.copy(alpha = 0.74f)),
                    blurRadius = 24.dp,
                    noiseFactor = 0.04f,
                    fallbackTint = HazeTint(hero.copy(alpha = RestBubbleDock.FALLBACK_ALPHA)),
                ),
            ),
    ) {
        // At large text the step and Skip buttons drop to their own row, so nothing is squeezed or cut (Q18-4).
        val stacked = LocalDensity.current.fontScale >= 1.3f
        val buttons: @Composable () -> Unit = {
            RestStepButton("-15 s", onSubtract)
            RestStepButton("+15 s", onAdd)
            AccentButton(onClick = onSkip, small = true) { Text("Skip", style = MaterialTheme.typography.labelLarge) }
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RestRing(
                    remainingFraction = MotionRules.restRemainingFraction(remaining, total),
                    glideTo = glideTo,
                    size = 48.dp,
                    stroke = 5.dp,
                    color = MaterialTheme.intake.accent,
                    track = onHero.copy(alpha = 0.14f),
                    description = "$label, ${TimerService.format(remaining)} left" + if (paused) ", paused" else "",
                ) {}
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(TimerService.format(remaining), style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"), color = onHero)
                    Text(if (paused) "Paused" else label, style = MaterialTheme.typography.labelSmall, color = heroMuted(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (!stacked) buttons()
            }
            if (stacked) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) { buttons() }
            }
            if (upNext != null) {
                Text(
                    "Up next: $upNext",
                    style = MaterialTheme.typography.bodySmall,
                    color = heroMuted(),
                    // The weight and reps matter: the line wraps rather than cutting them off.
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** A 44 dp round `onHero` 14% button of the rest strip. */
@Composable
private fun RestStepButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.intake.onHero.copy(alpha = 0.14f),
        contentColor = MaterialTheme.intake.onHero,
        shape = IntakeShape.Pill,
        // At least a touch target, growing with the text instead of cutting the "s" or the "+" off.
        modifier = Modifier.defaultMinSize(minWidth = IntakeSpacing.TouchTarget, minHeight = IntakeSpacing.TouchTarget),
    ) {
        Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
    }
}

/**
 * The rest for one exercise, for this workout only: a "No timer" choice and the usual times as chips, with a 15 s stepper up
 * to 15 minutes. The program is not changed. Choosing takes effect from the next set you log.
 */
@Composable
private fun RestSheet(exerciseName: String, seconds: Int, onChange: (Int) -> Unit, onDismiss: () -> Unit) {
    // Fully expanded from the start (Q7-4): the default opens a tall sheet at half the screen height, which cut off the bottom of
    // this one (the Done button) whatever padding was added. The column scrolls when the content is taller than the screen.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = IntakeSpacing.ScreenGutter).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Rest after $exerciseName", style = MaterialTheme.typography.headlineSmall)
            Text(
                "This workout only: your program keeps its own rest. It applies from the next set you log.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                LineButton(onClick = { onChange(RestRules.step(seconds, -1)) }, enabled = seconds > RestRules.NO_TIMER) { Text("-15 s", style = MaterialTheme.typography.labelLarge) }
                Text(
                    RestRules.label(seconds),
                    style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.width(150.dp).padding(horizontal = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                LineButton(onClick = { onChange(RestRules.step(seconds, 1)) }, enabled = seconds < RestRules.MAX_SECONDS) { Text("+15 s", style = MaterialTheme.typography.labelLarge) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RestRules.presets.forEach { preset ->
                    ChoiceChip(RestRules.label(preset), seconds == preset, { onChange(preset) })
                }
            }
            Button(onClick = onDismiss, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.TouchTarget)) { Text("Done", style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun UpNextRow(p: ExercisePrescription, state: ActiveWorkoutUiState, isCurrent: Boolean, onClick: () -> Unit) {
    val done = state.setsFor(p).count { !it.isWarmup }
    val planned = maxOf((p.prescription?.sets ?: 0) + (state.extraRows[state.slotKey(p)] ?: 0), done)
    val finished = planned > 0 && done >= planned
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clickable(role = Role.Button, onClickLabel = "Work on ${p.exercise.name}", onClick = onClick)
            .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ExerciseThumb(p.exercise.id, p.exercise.photoPath, size = 48.dp)
        Column(Modifier.weight(1f)) {
            Text(p.exercise.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = when {
                    finished -> TrainText.doneLine(done, planned)
                    done > 0 -> "${TrainText.doneLine(done, planned)} · ${prescriptionText(p)}"
                    else -> prescriptionText(p)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isCurrent) {
            Tag("Now")
        } else if (finished) {
            Icon(IntakeIcons.Check, contentDescription = "Done", tint = MaterialTheme.intake.ok, modifier = Modifier.size(IconSize.Default))
        } else {
            Icon(IntakeIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(IconSize.Default))
        }
    }
}

private fun prescriptionText(p: ExercisePrescription): String {
    val pr = p.prescription ?: return "Pick a weight"
    return TrainText.prescription(pr.sets, pr.repsMin, pr.repsMax)
}

/** The sheet behind "Swap exercise": alternatives for the same muscles, ones you can do with your equipment first. */
@Composable
private fun SwapSheet(
    exerciseName: String,
    load: suspend () -> List<RankedSwap>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var options by remember { mutableStateOf<List<RankedSwap>?>(null) }
    LaunchedEffect(Unit) { options = load() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = IntakeSpacing.ScreenGutter).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Swap $exerciseName", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Same muscles first, then what you own. This workout only: your program is not changed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            val list = options
            when {
                list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> Text(
                    "Nothing else in the library works the same muscles. Add your own exercise from the exercise picker.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                else -> LazyColumn(Modifier.heightIn(max = 460.dp).sheetListScrollGuard()) {
                    items(list.size) { i ->
                        val r = list[i]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 64.dp)
                                .clickable(role = Role.Button, onClickLabel = "Swap in ${r.candidate.name}", onClick = { onPick(r.candidate.id) })
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(IntakeIcons.Swap, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(IconSize.Default))
                            Column(Modifier.weight(1f)) {
                                Text(r.candidate.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    buildString {
                                        append(r.candidate.primaryMuscle.replaceFirstChar { it.uppercase() })
                                        if (r.candidate.equipment.isNotBlank()) append(" · ").append(r.candidate.equipment.replaceFirstChar { it.uppercase() })
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!r.ownsEquipment) Tag("Not in your equipment")
                        }
                        ListDivider()
                    }
                }
            }
        }
    }
}

/** The card of the exercise in hand: name and thumbnail, the prescription, the set rows, plates, Add set. */
@Composable
private fun ExerciseSetsCard(
    item: ExercisePrescription,
    state: ActiveWorkoutUiState,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onOpenDetail: () -> Unit,
    onSwap: () -> Unit,
    onMove: (Int) -> Unit,
    onAddSet: () -> Unit,
    onShowPlates: (kg: Double, label: String) -> Unit,
    onLogSet: (setIndex: Int, weightKg: Double, reps: Int, isFailure: Boolean, rpe: Double?) -> Unit,
    onUndoSet: (String) -> Unit,
    onSetEffort: (setId: String, rpe: Double?) -> Unit,
    restSec: Int,
    onOpenRest: () -> Unit,
) {
    val unit = state.settings.weightUnit
    val prescription = item.prescription
    var menu by remember { mutableStateOf(false) }

    IntakeCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(role = Role.Button, onClickLabel = "Show how to do ${item.exercise.name}", onClick = onOpenDetail),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExerciseThumb(item.exercise.id, item.exercise.photoPath, size = 56.dp)
                Column(Modifier.weight(1f)) {
                    // Whole words (Q9-2): at large text the "Form" label gives up its words, so the name keeps a usable width,
                    // and what still does not fit ends in an ellipsis rather than breaking a word in half.
                    Text(
                        item.exercise.name,
                        style = MaterialTheme.typography.titleMedium.copy(hyphens = androidx.compose.ui.text.style.Hyphens.None),
                        color = MaterialTheme.colorScheme.onSurface,
                        // Wraps by whole words; three lines is the limit before an ellipsis (Q18-4: "Barbell Bench Pr...").
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            if (item.exercise.equipment.isNotBlank()) append(item.exercise.equipment.replaceFirstChar { it.uppercase() }).append(" · ")
                            append(muscleLine(item))
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SoftButton(onClick = onOpenDetail, small = true) {
                // Icon only: the name needs the width more than the word does (Q18-4).
                Icon(IntakeIcons.Play, contentDescription = "Show how to do ${item.exercise.name}", modifier = Modifier.size(IconSize.Small))
            }
            Box {
                IconCircleButton(IntakeIcons.More, "More for ${item.exercise.name}", { menu = true }, style = IconCircleStyle.Soft)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Swap exercise") }, onClick = { menu = false; onSwap() })
                    if (canMoveUp) DropdownMenuItem(text = { Text("Move earlier") }, onClick = { menu = false; onMove(-1) })
                    if (canMoveDown) DropdownMenuItem(text = { Text("Move later") }, onClick = { menu = false; onMove(1) })
                }
            }
        }

        state.equipmentNote(item)?.let { note ->
            // Not in the person's equipment (My equipment): said plainly, with the swap sheet one tap away.
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Not in your equipment",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f).semantics { contentDescription = note },
                )
                SoftButton(onClick = onSwap, small = true) {
                    Icon(IntakeIcons.Swap, contentDescription = null, modifier = Modifier.size(IconSize.Small))
                    Spacer(Modifier.width(4.dp))
                    Text("Swap", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item.programExercise?.notes?.takeIf { it.isNotBlank() }?.let { note ->
            Spacer(Modifier.height(6.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (item.ruleError != null) {
            // SPEC §10: a malformed rule shows a validation error, and the session carries on regardless.
            Spacer(Modifier.height(8.dp))
            Text(
                text = "That exercise's progression rule could not run: ${item.ruleError} Log by hand and fix the rule in the builder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        } else if (prescription != null) {
            Spacer(Modifier.height(8.dp))
            val amrap = RepTarget.isAmrap(prescription.repsMin, prescription.repsMax)
            Text(
                text = buildString {
                    append(TrainText.prescription(prescription.sets, prescription.repsMin, prescription.repsMax))
                    if (prescription.weightKg > 0) append(" · ").append(com.zeroindex.intake.domain.units.WeightText.format(prescription.weightKg, unit))
                    if (amrap) append(" · ").append(RepTarget.AMRAP_LABEL)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(com.zeroindex.intake.domain.units.WeightText.inUnit(prescription.reason, unit), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(6.dp))
        SoftButton(onClick = onOpenRest, small = true) {
            Icon(IntakeIcons.Timer, contentDescription = null, modifier = Modifier.size(IconSize.Small))
            Spacer(Modifier.width(6.dp))
            Text(if (restSec > 0) "Rest ${RestRules.label(restSec)}" else "No rest timer", style = MaterialTheme.typography.labelMedium)
        }

        Spacer(Modifier.height(12.dp))
        SetRowsBlock(item = item, state = state, onLogSet = onLogSet, onUndoSet = onUndoSet, onSetEffort = onSetEffort, onShowPlates = onShowPlates, onAddSet = onAddSet)
    }
}

private fun muscleLine(item: ExercisePrescription): String {
    val main = item.exercise.primaryMuscle
    val also = item.exercise.secondaryMuscles.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return (listOf(main) + also).joinToString(", ")
}


private const val RestDockKey = "rest-dock"
private val RestBubbleGap = 8.dp

/** A plain wrapper so [AnimatedVisibility] resolves to the top-level one inside the screen's Column and Box scopes. */
@Composable
private fun RestBubbleHost(
    visible: Boolean,
    enter: EnterTransition,
    exit: ExitTransition,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = enter, exit = exit, modifier = modifier) { content() }
}
