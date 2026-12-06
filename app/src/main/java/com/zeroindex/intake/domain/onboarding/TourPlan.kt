package com.zeroindex.intake.domain.onboarding

/** Ids shared by the screens that mark a target and the steps that point at it. */
object TourIds {
    const val RING = "ring"
    const val ADD_FOOD = "add-food"
    const val WATER = "water"
    const val WORKOUT = "workout"
    const val PILL = "pill"
    const val COACH = "coach"

    // Food tab
    const val FOOD_TABS = "food-tabs"
    const val FOOD_DAY = "food-day"
    const val FOOD_RING = "food-ring"
    const val FOOD_MORE = "food-more"
    const val FOOD_ADD = "food-add"
    const val PLAN_WEEK = "plan-week"
    const val PLAN_OPTIONS = "plan-options"
    const val RECIPE_HUNTER = "recipe-hunter"
    const val RECIPE_MINE = "recipe-mine"
    const val LIB_TEMPLATES = "lib-templates"
    const val LIB_EATING_OUT = "lib-eating-out"
    const val LIB_FOODS = "lib-foods"

    // Train tab
    const val TRAIN_TODAY = "train-today"
    const val TRAIN_OTHER = "train-other"
    const val TRAIN_CARDIO = "train-cardio"
    const val TRAIN_TABS = "train-tabs"

    // Insights
    const val INSIGHTS_DAYS = "insights-days"
    const val INSIGHTS_METRIC = "insights-metric"

    // You
    const val YOU_HEADER = "you-header"
    const val YOU_SETTINGS = "you-settings"

    /** The pinned top bar. Not a tour step: its bottom edge is where a scrolled target may start. */
    const val TOP_BAR = "top-bar"
}

/** The four tabs of the pill. Kept free of Android types; the app maps each to its navigation graph. */
enum class TourTab { TODAY, FOOD, TRAIN, INSIGHTS }

/**
 * Where a tour step lives. The app navigates here before the step is shown.
 *
 * [tab] is the tab to be on (for a pushed screen, the tab it is opened from; null means "stay where you are").
 * [pushed] is true for a screen opened on top of a tab. [foodSegment] and [trainSection] pick the segment inside the
 * Food and Train tabs.
 */
enum class TourArea(
    val tab: TourTab?,
    val pushed: Boolean = false,
    val foodSegment: Int? = null,
    val trainSection: Int? = null,
) {
    TODAY(TourTab.TODAY),
    FOOD_DIARY(TourTab.FOOD, foodSegment = 0),
    FOOD_PLAN(TourTab.FOOD, foodSegment = 1),
    FOOD_RECIPES(TourTab.FOOD, foodSegment = 2),
    FOOD_LIBRARY(TourTab.FOOD, foodSegment = 3),
    TRAIN_WORKOUT(TourTab.TRAIN, trainSection = 0),
    TRAIN_EXERCISES(TourTab.TRAIN, trainSection = 1),
    INSIGHTS(TourTab.INSIGHTS),
    YOU(null, pushed = true),
}

/** A "try it" the bubble offers on a step. It only ever writes to the [TourSandbox], never to the person's data. */
enum class TryIt { WATER, FOOD, SET, WEIGH_IN }

/**
 * One step. [targetId] null means a centred card over the area (nothing is spotlighted). Every step names a target that
 * is always on screen, whatever the person's data (see [TourAlwaysPresent]); a step whose target still never shows after
 * the screen has settled is dropped as a safety net.
 */
data class TourStep(
    val area: TourArea,
    val targetId: String?,
    val title: String,
    val text: String,
    val tryIt: TryIt? = null,
)

/** The whole tour, in order: Today, Food, Train, Insights, You. Each tab's steps are contiguous. */
object TourSteps {
    val full: List<TourStep> = listOf(
        // --- Today ---
        TourStep(TourArea.TODAY, TourIds.RING, "Today", "Calories and protein left today. The ring fills as you log."),
        TourStep(TourArea.TODAY, TourIds.ADD_FOOD, "Log a meal", "Tap here to log a meal. Search, scan a barcode, or pick something you ate before."),
        TourStep(
            TourArea.TODAY, TourIds.WATER, "Water",
            "Tap Log a different drink to add water, or use + and - on a drink you already logged. Tap the card for more. Try it below: it is a demo and nothing is saved.",
            tryIt = TryIt.WATER,
        ),
        TourStep(TourArea.TODAY, TourIds.WORKOUT, "Your workout", "Your baseline week or today's workout shows up here."),
        TourStep(TourArea.TODAY, TourIds.COACH, "Next up", "Your next planned meal, today's workout and one small suggestion that changes with your week."),
        TourStep(
            TourArea.TODAY, TourIds.PILL, "Moving around",
            "Today, Food, Train, Insights. Tap one. The + in the middle logs food, water, weight and more. Your profile and Settings are behind the circle at the top right.",
        ),
        // --- Food ---
        TourStep(
            TourArea.FOOD_DIARY, TourIds.FOOD_TABS, "Food",
            "Four parts: Diary, Plan, Recipes and Library. Tap a name to switch.",
        ),
        TourStep(
            TourArea.FOOD_DIARY, TourIds.FOOD_DAY, "Diary: pick a day",
            "Use the arrows to look back a day. Tap the date to jump to any day. Tap Today to come back.",
        ),
        TourStep(
            TourArea.FOOD_DIARY, TourIds.FOOD_RING, "Diary: your day",
            "The ring shows calories left, with protein, carbs and fat below. Press and hold the pie button to see the split.",
        ),
        TourStep(
            TourArea.FOOD_DIARY, TourIds.FOOD_MORE, "Diary: more nutrients",
            "Tap More nutrients to see caffeine, alcohol and water.",
        ),
        TourStep(
            TourArea.FOOD_DIARY, TourIds.FOOD_ADD, "Diary: add food",
            "Tap + on a meal to log food for it. Tap the meal itself to see what is in it. Try a log below: it is a demo.",
            tryIt = TryIt.FOOD,
        ),
        TourStep(
            TourArea.FOOD_PLAN, TourIds.PLAN_WEEK, "Plan: your meals",
            "This is your meal plan. With one, pick a week, tap a day to see its meals and log a planned meal in one tap. Without one, make a plan or import a file here.",
        ),
        TourStep(
            TourArea.FOOD_PLAN, TourIds.PLAN_OPTIONS, "Plan: options",
            "Tap the three dots to start a new plan or import one. Plans lists the plans you have.",
        ),
        TourStep(
            TourArea.FOOD_RECIPES, TourIds.RECIPE_HUNTER, "Recipes: Recipe Hunter",
            "Tap to find recipes that fit your macros and allergens. It uses AI only when you ask.",
        ),
        TourStep(
            TourArea.FOOD_RECIPES, TourIds.RECIPE_MINE, "Recipes: yours",
            "Your saved recipes live here, with the first one below. Tap a recipe to open it, cook it, or log a serving.",
        ),
        TourStep(
            TourArea.FOOD_LIBRARY, TourIds.LIB_TEMPLATES, "Library: meal templates",
            "Save a meal you eat often and log it in one tap.",
        ),
        TourStep(
            TourArea.FOOD_LIBRARY, TourIds.LIB_EATING_OUT, "Library: eating out",
            "Find places nearby and pick items that fit what is left today.",
        ),
        TourStep(
            TourArea.FOOD_LIBRARY, TourIds.LIB_FOODS, "Library: foods and drinks",
            "My Foods and Drinks is where you add your own. Drinks has water, coffee and more, with sizes.",
        ),
        // --- Train ---
        TourStep(
            TourArea.TRAIN_WORKOUT, TourIds.TRAIN_TODAY, "Train: today",
            "Tap Start to begin today's workout. In a workout, type weight and reps, then tap Log set. Try a set below: it is a demo.",
            tryIt = TryIt.SET,
        ),
        TourStep(
            TourArea.TRAIN_WORKOUT, TourIds.TRAIN_OTHER, "Train: other ways to start",
            "No plan today? Start an empty workout, pick a day from a program, or reuse one you saved.",
        ),
        TourStep(
            TourArea.TRAIN_WORKOUT, TourIds.TRAIN_CARDIO, "Train: cardio",
            "Log a run, ride or swim with a timer, or add one after the fact.",
        ),
        TourStep(
            TourArea.TRAIN_EXERCISES, TourIds.TRAIN_TABS, "Train: exercises and videos",
            "Exercises lists every move with your history and best sets. Videos turns a workout video into a session.",
        ),
        // --- Insights ---
        TourStep(
            TourArea.INSIGHTS, TourIds.INSIGHTS_DAYS, "Insights: food diary days",
            "Each dot is a day. Filled means you logged food. Tap the tile to see more.",
        ),
        TourStep(
            TourArea.INSIGHTS, TourIds.INSIGHTS_METRIC, "Insights: your trends",
            "Tap any card to open its history. Weigh in a few mornings a week and your trend appears. Try a weigh-in below: it is a demo.",
            tryIt = TryIt.WEIGH_IN,
        ),
        // --- You ---
        TourStep(
            TourArea.YOU, TourIds.YOU_HEADER, "You",
            "This is your profile: name, basics and goals. Tap the card to edit it. A photo you add below shows in the circle at the top right. Replay this tour from here any time.",
        ),
        TourStep(
            TourArea.YOU, TourIds.YOU_SETTINGS, "Settings",
            "The gear opens Settings: units and theme, food, water, training, reminders, sync and AI. Search at the top finds any setting.",
        ),
    )

    /** The Today part only, for tests and for a "just Today" replay. */
    val today: List<TourStep> = full.filter { it.area == TourArea.TODAY }
}

/**
 * The targets each screen always registers, whatever the person's data or settings: a screen that has nothing to show for
 * one (no meal plan, no recipes) puts the id on its empty-state card instead. The step count the bubble shows is then
 * the same for everyone. The test `everyStepNamesATargetItsScreenAlwaysRegisters` holds the steps to this list.
 */
object TourAlwaysPresent {
    val byArea: Map<TourArea, Set<String>> = mapOf(
        // The water and Next up cards are shown for the length of the tour even when switched off in Settings.
        TourArea.TODAY to setOf(TourIds.RING, TourIds.ADD_FOOD, TourIds.WATER, TourIds.WORKOUT, TourIds.COACH, TourIds.PILL),
        TourArea.FOOD_DIARY to setOf(TourIds.FOOD_TABS, TourIds.FOOD_DAY, TourIds.FOOD_RING, TourIds.FOOD_MORE, TourIds.FOOD_ADD),
        // The week strip with a plan, the "No meal plan yet" card without one.
        TourArea.FOOD_PLAN to setOf(TourIds.PLAN_WEEK, TourIds.PLAN_OPTIONS),
        // The My recipes heading, plus the first recipe card or the "No recipes yet" card.
        TourArea.FOOD_RECIPES to setOf(TourIds.RECIPE_HUNTER, TourIds.RECIPE_MINE),
        TourArea.FOOD_LIBRARY to setOf(TourIds.LIB_TEMPLATES, TourIds.LIB_EATING_OUT, TourIds.LIB_FOODS),
        TourArea.TRAIN_WORKOUT to setOf(TourIds.TRAIN_TODAY, TourIds.TRAIN_OTHER, TourIds.TRAIN_CARDIO),
        TourArea.TRAIN_EXERCISES to setOf(TourIds.TRAIN_TABS),
        TourArea.INSIGHTS to setOf(TourIds.INSIGHTS_DAYS, TourIds.INSIGHTS_METRIC),
        TourArea.YOU to setOf(TourIds.YOU_HEADER, TourIds.YOU_SETTINGS),
    )

    fun isAlwaysPresent(step: TourStep): Boolean = step.targetId == null || step.targetId in byArea[step.area].orEmpty()
}

object TourPlan {
    /**
     * Drops Today steps whose card is not on screen (the water card can be switched off, the coach card can be absent),
     * keeping the order. Steps on other screens always stay: they use a centred card when they have no target.
     */
    fun filter(steps: List<TourStep>, availableTargets: Set<String>): List<TourStep> =
        steps.filter { it.area != TourArea.TODAY || it.targetId == null || it.targetId in availableTargets }

    /** The plan after a step was dropped: [index] is the step to show now. */
    data class Dropped(val steps: List<TourStep>, val index: Int)

    /**
     * Removes the step at [index] (its target is not on screen: no data, or the feature is hidden). The step that followed it
     * becomes current. Null when nothing is left to show, either because no steps remain or because the dropped step was the
     * last one, so the tour is over.
     */
    fun drop(steps: List<TourStep>, index: Int): Dropped? {
        val rest = steps.filterIndexed { i, _ -> i != index }
        if (index !in steps.indices || index > rest.lastIndex) return null
        return Dropped(rest, index)
    }

    /** The next index, or null when the tour has run out of steps. */
    fun advance(index: Int, size: Int): Int? = (index + 1).takeIf { it < size }

    /** The previous index, never below the first step. */
    fun previous(index: Int): Int = (index - 1).coerceAtLeast(0)

    /** "2 of 5" for the bubble. */
    fun label(index: Int, size: Int): String = "${index + 1} of $size"

    /**
     * "4 of 26" with a total that never changes. [positions] holds each remaining step's place in the plan the tour started
     * with, so a step dropped for a missing target leaves a gap in the numbers instead of shrinking the total.
     */
    fun stableLabel(positions: List<Int>, index: Int, total: Int): String =
        "${(positions.getOrNull(index) ?: index) + 1} of $total"

    /** [positions] without the entry at [index], to go with [drop]. */
    fun dropPosition(positions: List<Int>, index: Int): List<Int> = positions.filterIndexed { i, _ -> i != index }

    /** True when the tab changes between two steps, so the app has to navigate before showing the next one. */
    fun needsNavigation(from: TourArea?, to: TourArea): Boolean =
        from == null || from != to

    /** The tabs the steps visit, in order of first visit. A tour that bounces between tabs would be a bug. */
    fun tabsVisited(steps: List<TourStep>): List<TourTab> =
        steps.mapNotNull { it.area.tab }.fold(mutableListOf<TourTab>()) { acc, tab -> if (acc.lastOrNull() != tab) acc.add(tab); acc }

    /** The areas the steps visit, as a set, for the "every main area is covered" check. */
    fun areas(steps: List<TourStep>): Set<TourArea> = steps.map { it.area }.toSet()
}

/**
 * Which lazy-list item key holds each Today target, so the tour can scroll a card that is not composed yet straight to it
 * with one animated scroll instead of feeling its way in steps.
 */
object TourScrollMap {
    fun todayKey(targetId: String, hasBaseline: Boolean): String? = when (targetId) {
        TourIds.RING, TourIds.ADD_FOOD -> "calories"
        TourIds.WATER -> "water"
        TourIds.COACH -> "next-up"
        TourIds.WORKOUT -> if (hasBaseline) "baseline" else "next-up"
        else -> null
    }

    /**
     * The lazy item key that holds each target on the Food, Train, Insights and You screens. A screen passes its own ordered
     * list of keys to [indexOf], so an id its list does not hold gives null.
     */
    fun itemKey(targetId: String, hasPlan: Boolean = true): String? = when (targetId) {
        TourIds.FOOD_DAY -> "day"
        TourIds.FOOD_RING, TourIds.FOOD_MORE -> "overview"
        TourIds.FOOD_ADD -> "meals"
        TourIds.PLAN_OPTIONS -> "head"
        TourIds.PLAN_WEEK -> if (hasPlan) "strip" else "noplan"
        TourIds.RECIPE_HUNTER -> "hunter"
        TourIds.RECIPE_MINE -> "mine-head"
        TourIds.TRAIN_TODAY -> "today"
        TourIds.TRAIN_OTHER, TourIds.TRAIN_CARDIO -> "other"
        TourIds.INSIGHTS_DAYS -> "bento"
        TourIds.INSIGHTS_METRIC -> "weight"
        TourIds.YOU_HEADER -> "header"
        else -> null
    }

    /**
     * The y below which a scrolled target must sit: under the status bar and, when the screen has a pinned top bar, under its
     * bottom edge, plus [gap]. Without the bar bound the status bar alone counts.
     */
    fun topLimit(statusInset: Float, topBarBottom: Float?, gap: Float): Float =
        maxOf(statusInset, topBarBottom ?: 0f) + gap

    /** The index of the item with [key] in the ordered [keys], or null when it is not in the list. */
    fun indexOf(keys: List<String>, key: String?): Int? = key?.let(keys::indexOf)?.takeIf { it >= 0 }

    /**
     * The vertical shift that puts a target in the middle of the band between [top] and [bottom]. A target taller than the
     * band is aligned to the top instead. Zero when it already sits fully inside the band, so a visible card never moves.
     */
    fun shiftToCentre(targetTop: Float, targetBottom: Float, top: Float, bottom: Float): Float {
        val band = bottom - top
        val height = targetBottom - targetTop
        if (height >= band) return targetTop - top
        if (targetTop >= top && targetBottom <= bottom) return 0f
        return (targetTop + targetBottom) / 2f - (top + bottom) / 2f
    }
}
