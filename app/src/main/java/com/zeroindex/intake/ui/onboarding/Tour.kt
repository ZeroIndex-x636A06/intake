package com.zeroindex.intake.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zeroindex.intake.domain.onboarding.BubblePlacement
import com.zeroindex.intake.domain.onboarding.DemoDay
import com.zeroindex.intake.domain.onboarding.DemoPresets
import com.zeroindex.intake.domain.onboarding.PxRect
import com.zeroindex.intake.domain.onboarding.TourArea
import com.zeroindex.intake.domain.onboarding.TourIds
import com.zeroindex.intake.domain.onboarding.TourLogActions
import com.zeroindex.intake.domain.onboarding.TourPlan
import com.zeroindex.intake.domain.onboarding.TourRects
import com.zeroindex.intake.domain.onboarding.TourSandbox
import com.zeroindex.intake.domain.onboarding.TourScrollMap
import com.zeroindex.intake.domain.onboarding.TourSettle
import com.zeroindex.intake.domain.onboarding.TourStep
import com.zeroindex.intake.domain.onboarding.TourSteps
import com.zeroindex.intake.domain.onboarding.TryIt
import com.zeroindex.intake.ui.motion.LocalReduceMotion
import com.zeroindex.intake.ui.motion.Motion
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.intake
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min

/** What the tour needs from a scrolling list to bring one of its items on screen with a single animation. */
interface TourScroller {
    /** Scrolls by [dy] pixels in one animation (a jump when motion is reduced). Returns when it has finished. */
    suspend fun scrollBy(dy: Float)

    /** Scrolls so item [index] sits [offsetPx] from the top of the list, in one animation. */
    suspend fun scrollToItem(index: Int, offsetPx: Int)

    /** The index of the lazy item that holds target [id], or null when this list does not hold it. */
    fun indexOf(id: String): Int?
}

/**
 * A reusable coach-mark tour. Screens mark the things worth pointing at with [Modifier.tourTarget]; the [TourOverlay]
 * dims everything else, cuts a rounded spotlight around the current target (or shows a centred card for a step with no
 * target) and shows a bubble with Back, Next and Skip tour.
 *
 * The tour walks the whole app: each step has a [TourArea], and [navigator] (set by the app shell) takes the person
 * there. While it runs, nothing behind the dim layer takes a touch, and the "try it" buttons write only to a
 * [TourSandbox], which is thrown away when the tour ends. Nothing here touches a repository.
 *
 * A Today target counts as "present" when it is composed (it has reported bounds) or when its screen says so with
 * [TourTargetsPresent], which is how a lazily composed card that is scrolled away is still part of the tour.
 */
@Stable
class TourState {
    private val bounds = mutableStateMapOf<String, Rect>()
    private val declared = mutableStateMapOf<Any, Set<String>>()
    private val sandbox = TourSandbox()

    var running by mutableStateOf(false)
        private set
    var steps by mutableStateOf<List<TourStep>>(emptyList())
        private set
    var index by mutableIntStateOf(0)
        private set

    /** The demo day the "try it" panel shows. A new object after every demo write, so the panel recomposes. */
    var demo by mutableStateOf(sandbox.day)
        private set

    val currentStep: TourStep? get() = if (running) steps.getOrNull(index) else null

    /** Scrolls the list that holds the targets; set by the screen that scrolls. */
    var scroller: TourScroller? = null

    /** Takes the person to a step's screen (tab, segment host, or pushed screen); set by the app shell. */
    var navigator: ((TourArea) -> Unit)? = null

    /** Called once when the tour ends, with true when it ran to the last step. */
    var onFinished: ((completed: Boolean) -> Unit)? = null

    /** The "try it" actions: they change the demo day and nothing else. */
    val demoActions: TourLogActions = object : TourLogActions {
        override fun addDemoFood(name: String, kcal: Int, proteinG: Int) = sandbox.addDemoFood(name, kcal, proteinG).also { demo = sandbox.day }
        override fun logWater(ml: Int) = sandbox.logWater(ml).also { demo = sandbox.day }
        override fun logSet(exercise: String, kg: Double, reps: Int) = sandbox.logSet(exercise, kg, reps).also { demo = sandbox.day }
        override fun logWeighIn(kg: Double) = sandbox.logWeighIn(kg).also { demo = sandbox.day }
    }

    /** The id of every target that exists right now. */
    val available: Set<String>
        get() = bounds.keys.toSet() + declared.values.flatten()

    fun boundsOf(id: String): Rect? = bounds[id]

    private var lastActivityNanos = System.nanoTime()

    /** Milliseconds since a target last registered or moved; a screen still laying out keeps this small. */
    internal fun msSinceActivity(): Long = (System.nanoTime() - lastActivityNanos) / 1_000_000L

    internal fun register(id: String, rect: Rect) {
        if (bounds[id] != rect) {
            bounds[id] = rect
            lastActivityNanos = System.nanoTime()
        }
    }

    internal fun unregister(id: String) {
        bounds.remove(id)
    }

    internal fun declare(owner: Any, ids: Set<String>) {
        declared[owner] = ids
    }

    internal fun undeclare(owner: Any) {
        declared.remove(owner)
    }

    /** Starts the tour with a fresh demo day. Today steps whose card is missing are dropped. False when nothing can be shown. */
    fun start(all: List<TourStep> = TourSteps.full): Boolean {
        // The whole plan, never a list cut down by what happens to be laid out now: a slow first layout would drop real
        // steps. A step whose target stays absent is skipped later, after the screen has settled (see TourSettle).
        val shown = all
        if (shown.isEmpty()) return false
        sandbox.discard()
        demo = sandbox.day
        steps = shown
        index = 0
        running = true
        return true
    }

    fun next() {
        val to = TourPlan.advance(index, steps.size)
        if (to == null) finish(completed = true) else index = to
    }

    fun back() {
        index = TourPlan.previous(index)
    }

    fun skip() = finish(completed = false)

    private fun finish(completed: Boolean) {
        if (!running) return
        running = false
        steps = emptyList()
        index = 0
        // Everything tried in the tour is thrown away.
        sandbox.discard()
        demo = sandbox.day
        onFinished?.invoke(completed)
    }

    /** The current step could not be brought on screen: drop it and carry on with the rest. */
    internal fun dropCurrent() {
        if (!running) return
        val left = TourPlan.drop(steps, index)
        if (left == null) {
            finish(completed = true)
        } else {
            steps = left.steps
            index = left.index
        }
    }

    /**
     * Brings [id] into the band between [topLimit] and [bottomLimit] with one smooth scroll, centred in the band. A card
     * that is already fully inside the band does not move. A card that is not composed yet is reached with one
     * animated scroll to its item, followed by (at most) one short correction. Returns false when the target never shows.
     */
    internal suspend fun bringIntoView(id: String, topLimit: Float, bottomLimit: Float): Boolean {
        var r = bounds[id]
        if (r == null) {
            val list = scroller
            val at = list?.indexOf(id)
            if (list == null || at == null) return false
            // Aim a quarter of the band down from the top; the correction below centres it exactly.
            list.scrollToItem(at, -((bottomLimit - topLimit) * 0.25f).toInt())
            r = waitForBounds(id) ?: return false
        }
        r = settleOn(id) ?: r
        // A target inside the pinned top bar (the Settings gear) is always in view: scrolling would only move the list.
        val bar = bounds[TourIds.TOP_BAR]
        if (bar != null && r.top >= bar.top && r.bottom <= bar.bottom) return true
        val shift = TourScrollMap.shiftToCentre(r.top, r.bottom, topLimit, bottomLimit)
        if (abs(shift) > MIN_SHIFT_PX) {
            scroller?.scrollBy(shift)
            settleOn(id)
        }
        return bounds[id] != null
    }

    private suspend fun waitForBounds(id: String): Rect? {
        repeat(MAX_SETTLE_FRAMES) {
            bounds[id]?.let { return it }
            withFrameNanos { }
        }
        return bounds[id]
    }

    /**
     * Waits for a scroll to settle: [id]'s bounds must hold still for [SETTLE_FRAMES] frames in a row. Gives up after
     * [MAX_SETTLE_FRAMES] frames and returns whatever the bounds are then.
     */
    private suspend fun settleOn(id: String): Rect? {
        var last = bounds[id]
        var still = 0
        repeat(MAX_SETTLE_FRAMES) {
            withFrameNanos { }
            val now = bounds[id]
            still = if (now != null && now == last) still + 1 else 0
            last = now
            if (still >= SETTLE_FRAMES) return now
        }
        return bounds[id]
    }

    private companion object {
        /** A shift smaller than this is not worth an animation. */
        const val MIN_SHIFT_PX = 8f

        /** Frames a target must hold still before the tour trusts its position. */
        const val SETTLE_FRAMES = 3
        const val MAX_SETTLE_FRAMES = 30
    }
}

val LocalTourState = staticCompositionLocalOf<TourState?> { null }

/** Marks this element as something the tour can point at. Does nothing outside a tour host. */
fun Modifier.tourTarget(id: String): Modifier = composed {
    val tour = LocalTourState.current
    if (tour == null) {
        Modifier
    } else {
        DisposableEffect(tour, id) { onDispose { tour.unregister(id) } }
        Modifier.onGloballyPositioned { coordinates ->
            if (coordinates.isAttached) tour.register(id, coordinates.boundsInRoot())
        }
    }
}

/**
 * Says which targets this screen has even when they are not composed right now (a lazy list item
 * further down), so the tour does not drop them from its plan. Remove the id when the thing is gone.
 */
@Composable
fun TourTargetsPresent(ids: Set<String>) {
    val tour = LocalTourState.current ?: return
    val owner = remember { Any() }
    DisposableEffect(tour, ids) {
        tour.declare(owner, ids)
        onDispose { tour.undeclare(owner) }
    }
}

/**
 * Lets the tour scroll this list to reach a target, in one animation. [itemIndexOf] maps a target id to the index of the
 * lazy item that holds it (null when this list does not hold it). With reduced motion the scroll is a jump.
 */
@Composable
fun TourScrollHook(
    state: LazyListState,
    itemIndexOf: (String) -> Int? = { null },
    reduceMotion: Boolean = LocalReduceMotion.current,
) {
    val tour = LocalTourState.current ?: return
    val indexOf by androidx.compose.runtime.rememberUpdatedState(itemIndexOf)
    DisposableEffect(tour, state, reduceMotion) {
        val scroller = object : TourScroller {
            override suspend fun scrollBy(dy: Float) {
                if (reduceMotion) state.scrollBy(dy) else state.animateScrollBy(dy, Motion.standardTween(false, SCROLL_MILLIS))
            }

            override suspend fun scrollToItem(index: Int, offsetPx: Int) {
                if (reduceMotion) state.scrollToItem(index, offsetPx) else state.animateScrollToItem(index, offsetPx)
            }

            override fun indexOf(id: String): Int? = indexOf.invoke(id)
        }
        tour.scroller = scroller
        onDispose { if (tour.scroller === scroller) tour.scroller = null }
    }
}

private const val SCROLL_MILLIS = 450

private const val OUTLINE_MILLIS = SCROLL_MILLIS

/** Shown over the whole app. Put it last in the root `Box`, so it draws above the pill. */
@Composable
fun TourOverlay(tour: TourState, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    BackHandler(enabled = tour.running) { tour.skip() }

    var container by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val topInset = WindowInsets.systemBars.getTop(density).toFloat()
    val bottomInset = WindowInsets.systemBars.getBottom(density).toFloat()
    val edge = with(density) { 12.dp.toPx() }
    val pad = with(density) { 8.dp.toPx() }

    // The outline. It follows [focusId]'s live bounds on every frame, so it rides along with a scrolling list. When the step
    // changes it blends from [focusFrom] (where it was) to the live rectangle, size and position together; [progress] is that
    // blend, run at the same time as the scroll. Null [focusId] shows a centred card over the dimmed screen.
    var focusId by remember { mutableStateOf<String?>(null) }
    var focusFrom by remember { mutableStateOf<PxRect?>(null) }
    val progress = remember { Animatable(1f) }
    var shownIndex by remember { mutableIntStateOf(-1) }
    var shownArea by remember { mutableStateOf<TourArea?>(null) }

    // Read in draw and layout, never in composition: the live rectangle changes every frame during a scroll.
    val outline: () -> PxRect? = {
        val live = focusId?.let { tour.boundsOf(it) }?.let { PxRect(it.left, it.top, it.right, it.bottom) }
        TourRects.displayed(focusFrom, live, progress.value)?.let { TourRects.inflate(it, pad) }
    }
    // An outline with no earlier one to travel from fades in instead.
    val outlineAlpha: () -> Float = { if (focusFrom == null) progress.value else 1f }

    val step = tour.steps.getOrNull(tour.index)
    LaunchedEffect(tour.running, tour.index, tour.steps, container) {
        if (!tour.running) {
            shownArea = null
            focusId = null
            focusFrom = null
            return@LaunchedEffect
        }
        if (step == null || container == IntSize.Zero) return@LaunchedEffect
        // Go to the step's screen first, with the outline cleared so it never sits on the old screen's position.
        if (TourPlan.needsNavigation(shownArea, step.area)) {
            focusId = null
            focusFrom = null
            shownIndex = -1
            tour.navigator?.invoke(step.area)
            kotlinx.coroutines.delay(if (reduce) NAV_SETTLE_REDUCED_MS else NAV_SETTLE_MS)
            shownArea = step.area
        }
        val targetId = step.targetId
        if (targetId == null) {
            focusId = null
            focusFrom = null
            shownIndex = tour.index
            return@LaunchedEffect
        }
        val pill = tour.boundsOf(TourIds.PILL)
        val bottomLimit = if (pill != null && pill.width > pill.height) pill.top - edge else container.height - bottomInset - edge
        val topLimit = TourScrollMap.topLimit(topInset, tour.boundsOf(TourIds.TOP_BAR)?.bottom, edge)
        shownIndex = -1
        // Start the outline moving as soon as the target exists, at the same moment the scroll starts, so it is one
        // motion: not scroll then snap.
        val focusJob = launch {
            if (tour.boundsOf(targetId) == null) snapshotFlow { tour.boundsOf(targetId) }.first { it != null }
            focusFrom = outline()
            focusId = targetId
            if (reduce) {
                progress.snapTo(1f)
            } else {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(OUTLINE_MILLIS, easing = Motion.Standard))
            }
        }
        var ok = tour.bringIntoView(targetId, topLimit, bottomLimit)
        // A target that is not there yet may only be slow to lay out: keep looking until the screen has settled.
        var waited = 0L
        while (!(ok && tour.boundsOf(targetId) != null) &&
            !TourSettle.shouldDrop(false, waited, tour.msSinceActivity())
        ) {
            kotlinx.coroutines.delay(RETRY_MS)
            waited += RETRY_MS
            ok = tour.bringIntoView(targetId, topLimit, bottomLimit)
        }
        if (ok && tour.boundsOf(targetId) != null) {
            shownIndex = tour.index
        } else {
            // Still not there after the screen settled (no data, or the feature is hidden): skip the step.
            focusJob.cancel()
            tour.dropCurrent()
        }
    }

    AnimatedVisibility(
        visible = tour.running,
        // Plain fades in both modes: reduced motion only removes the outline's travel.
        enter = fadeIn(tween(if (reduce) Motion.DurationShort else Motion.DurationMedium)),
        exit = fadeOut(tween(if (reduce) Motion.DurationShort else Motion.DurationMedium)),
        modifier = modifier,
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { container = it }) {
            Scrim(outline, outlineAlpha)
            Bubble(
                tour = tour,
                outline = outline,
                ready = shownIndex == tour.index,
                topInset = topInset,
                bottomInset = bottomInset,
            )
        }
    }
}

private const val RETRY_MS = 150L
private const val NAV_SETTLE_MS = 450L
private const val NAV_SETTLE_REDUCED_MS = 150L

@Composable
private fun Scrim(outline: () -> PxRect?, alpha: () -> Float) {
    val density = LocalDensity.current
    val maxCorner = with(density) { 22.dp.toPx() }
    val scrim = MaterialTheme.intake.scrim
    val ring = MaterialTheme.intake.accentOnDark
    Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            // Taps on the dim area do nothing, so nothing behind the tour can be changed while it runs; the bubble's
            // buttons are the way on. The scrim is decoration for a screen reader and holds no focus.
            .pointerInput(Unit) { detectTapGestures { } }
            .clearAndSetSemantics { },
    ) {
        drawRect(scrim)
        val r = outline() ?: return@Canvas
        val a = alpha().coerceIn(0f, 1f)
        val corner = CornerRadius(TourRects.corner(r, maxCorner))
        drawRoundRect(
            color = Color.Black,
            topLeft = Offset(r.left, r.top),
            size = Size(r.width, r.height),
            cornerRadius = corner,
            alpha = a,
            blendMode = BlendMode.Clear,
        )
        drawRoundRect(
            color = ring,
            topLeft = Offset(r.left, r.top),
            size = Size(r.width, r.height),
            cornerRadius = corner,
            alpha = a,
            style = Stroke(width = 3.dp.toPx()),
        )
    }
}

@Composable
private fun Bubble(
    tour: TourState,
    outline: () -> PxRect?,
    ready: Boolean,
    topInset: Float,
    bottomInset: Float,
) {
    val density = LocalDensity.current
    val margin = with(density) { 16.dp.toPx() }
    val gap = with(density) { 16.dp.toPx() }
    val maxWidth = with(density) { 340.dp.roundToPx() }

    Layout(
        content = { BubbleCard(tour, ready) },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        // The card emits nothing once the tour has ended, but the exit animation still measures this layout.
        val card = measurables.firstOrNull()
            ?: return@Layout layout(constraints.maxWidth, constraints.maxHeight) {}
        val placeable = card.measure(
            Constraints(maxWidth = min(maxWidth, constraints.maxWidth - 2 * margin.toInt()).coerceAtLeast(0)),
        )
        val x: Int
        val y: Int
        // The card follows the same moving outline as the cut-out.
        val spot = outline()
        if (spot == null) {
            // A step with no target: the card sits in the middle of the screen over the dimmed area.
            x = ((constraints.maxWidth - placeable.width) / 2).coerceAtLeast(0)
            y = ((constraints.maxHeight - placeable.height) / 2).coerceAtLeast(topInset.toInt())
        } else {
            val at = BubblePlacement.place(
                target = spot,
                screenWidth = constraints.maxWidth.toFloat(),
                screenHeight = constraints.maxHeight.toFloat(),
                bubbleWidth = placeable.width.toFloat(),
                bubbleHeight = placeable.height.toFloat(),
                gap = gap,
                margin = margin,
                topInset = topInset,
                bottomInset = bottomInset,
            )
            x = at.x.toInt()
            y = at.y.toInt()
        }
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(x, y) }
    }
}

@Composable
private fun BubbleCard(tour: TourState, ready: Boolean) {
    val step = tour.steps.getOrNull(tour.index) ?: return
    val last = tour.index == tour.steps.lastIndex
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = IntakeShape.Card,
        shadowElevation = 8.dp,
        // Read the bubble first, before anything behind it (traversal order), without blocking focus.
        modifier = Modifier.semantics { isTraversalGroup = true; traversalIndex = -1f },
    ) {
        Column(Modifier.padding(16.dp)) {
            Crossfade(
                targetState = step,
                animationSpec = tween(Motion.DurationShort),
                label = "tour-bubble-text",
                // Announced each time the step changes.
                modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            ) { s ->
                Column {
                    Text(
                        text = "Tour, ${TourPlan.label(tour.index, tour.steps.size)}. Demo: nothing is saved.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(text = s.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(text = s.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            step.tryIt?.let { TryItPanel(it, tour.demo, tour.demoActions) }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TextButton(onClick = tour::skip, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip tour") }
                Spacer(Modifier.weight(1f))
                if (tour.index > 0) {
                    TextButton(onClick = tour::back, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
                }
                Button(
                    onClick = tour::next,
                    enabled = ready,
                    shape = IntakeShape.Button,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (last) "Done" else "Next") }
            }
        }
    }
}

private class Panel(val label: String, val summary: String, val onClick: () -> Unit)

/**
 * A small playground inside the bubble. Every button writes to the tour's demo day only; the line under it says what the
 * demo now holds. The person's real food log, water, workouts and weigh-ins are not read or written here.
 */
@Composable
private fun TryItPanel(tryIt: TryIt, demo: DemoDay, actions: TourLogActions) {
    Spacer(Modifier.height(10.dp))
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = IntakeShape.Tile,
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val panel = when (tryIt) {
                TryIt.WATER -> Panel(
                    "Log ${DemoPresets.WATER_ML} ml of water",
                    "Demo water: ${demo.waterMl} of ${demo.targetWaterMl} ml",
                ) { actions.logWater(DemoPresets.WATER_ML) }
                TryIt.FOOD -> {
                    val food = DemoPresets.foods[(demo.foods.size) % DemoPresets.foods.size]
                    Panel(
                        "Log ${food.name} (${food.kcal} kcal)",
                        "Demo food: ${demo.eatenKcal} of ${demo.targetKcal} kcal, ${demo.eatenProteinG} of ${demo.targetProteinG} g protein",
                    ) { actions.addDemoFood(food.name, food.kcal, food.proteinG) }
                }
                TryIt.SET -> {
                    val set = DemoPresets.set
                    Panel(
                        "Log a set: ${set.exercise} ${set.kg.toInt()} kg x ${set.reps}",
                        "Demo sets logged: ${demo.sets.size}",
                    ) { actions.logSet(set.exercise, set.kg, set.reps) }
                }
                TryIt.WEIGH_IN -> {
                    val kg = DemoPresets.weighIns[demo.weighInsKg.size % DemoPresets.weighIns.size]
                    Panel(
                        "Log a weigh-in of $kg kg",
                        "Demo weight: ${demo.latestWeightKg ?: 0.0} kg (${demo.weighInsKg.size} weigh-ins)",
                    ) { actions.logWeighIn(kg) }
                }
            }
            OutlinedButton(onClick = panel.onClick, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(panel.label)
            }
            Text(
                panel.summary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text("Demo only. Your real data is not touched, and this is cleared when the tour ends.", style = MaterialTheme.typography.labelSmall)
        }
    }
}
