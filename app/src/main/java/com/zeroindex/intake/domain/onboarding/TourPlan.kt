package com.zeroindex.intake.domain.onboarding

/** Ids shared by the screens that mark a target and the steps that point at it. */
object TourIds {
    const val RING = "ring"
    const val ADD_FOOD = "add-food"
    const val WATER = "water"
    const val WORKOUT = "workout"
    const val PILL = "pill"
    const val COACH = "coach"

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
    LOG_FOOD(TourTab.FOOD, pushed = true),
    DRINKS(TourTab.FOOD, pushed = true),
    EATING_OUT(TourTab.FOOD, pushed = true),
    TRAIN_WORKOUT(TourTab.TRAIN, trainSection = 0),
    TRAIN_EXERCISES(TourTab.TRAIN, trainSection = 1),
    TRAIN_VIDEOS(TourTab.TRAIN, trainSection = 2),

    /** "During a workout": explained on the Workout section; a real session is never started by the tour. */
    TRAIN_ACTIVE(TourTab.TRAIN, trainSection = 0),
    INSIGHTS(TourTab.INSIGHTS),
    YOU(null, pushed = true),
    SETTINGS(null, pushed = true),
}

/** A "try it" the bubble offers on a step. It only ever writes to the [TourSandbox], never to the person's data. */
enum class TryIt { WATER, FOOD, SET, WEIGH_IN }

/**
 * One step. [targetId] null means a centred card over the area (nothing is spotlighted). A step with a target that cannot
 * be found falls back to a centred card too, except on Today where it is dropped (its cards are optional).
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
            "Tap a drink size to log water. Tap the card for more. Try it below: it is a demo and nothing is saved.",
            tryIt = TryIt.WATER,
        ),
        TourStep(TourArea.TODAY, TourIds.WORKOUT, "Your workout", "Your baseline week or today's workout shows up here."),
        TourStep(TourArea.TODAY, TourIds.COACH, "One thing today", "One thing to do today. A small suggestion that changes with your week."),
        TourStep(
            TourArea.TODAY, TourIds.PILL, "Moving around",
            "Today, Food, Train, Insights. Tap one. The + in the middle logs food, water, weight and more. Your profile and Settings are behind the circle at the top right.",
        ),
        // --- Food ---
        TourStep(
            TourArea.FOOD_DIARY, null, "Food: Diary",
            "Everything you ate, meal by meal, with calories, protein and allergen warnings. Swipe or tap a day to look back.",
        ),
        TourStep(
            TourArea.FOOD_PLAN, null, "Food: Plan",
            "Your meal plan for the week. Import one, build one, swap a meal, or log a planned meal in one tap.",
        ),
        TourStep(
            TourArea.FOOD_RECIPES, null, "Food: Recipes",
            "Your recipes with live macros and allergen checks. Add your own, import from a web page, or open Cook mode.",
        ),
        TourStep(
            TourArea.FOOD_LIBRARY, null, "Food: Library",
            "Meal templates, your shopping list, saved menus, eating out, and your own foods and drinks.",
        ),
        TourStep(
            TourArea.LOG_FOOD, null, "Log food",
            "Search the food database, scan a barcode, snap a photo, or type quick calories. Allergen warnings show before you log. Try a log below: it is a demo.",
            tryIt = TryIt.FOOD,
        ),
        TourStep(
            TourArea.DRINKS, null, "Drinks",
            "Water, coffee, juice and more, with sizes. Drinks count toward your water and your calories.",
        ),
        TourStep(
            TourArea.EATING_OUT, null, "Eating out",
            "Find places nearby and pick items that fit what is left today. Menus you import stay on this phone.",
        ),
        // --- Train ---
        TourStep(
            TourArea.TRAIN_WORKOUT, null, "Train: Workout",
            "Start today's workout from your program, or begin an empty one. Programs and the calculators are in the top bar.",
        ),
        TourStep(
            TourArea.TRAIN_EXERCISES, null, "Train: Exercises",
            "Every exercise with the muscles it works, your history and your best sets. Filter by what equipment you have.",
        ),
        TourStep(
            TourArea.TRAIN_VIDEOS, null, "Train: Videos",
            "Workout videos you can watch, or turn into a workout. Turning one into a workout uses AI only if you tap it.",
        ),
        TourStep(
            TourArea.TRAIN_ACTIVE, null, "During a workout",
            "Each exercise lists its sets. Enter weight and reps, then tap Log set; the rest timer starts on its own. Try a set below: it is a demo.",
            tryIt = TryIt.SET,
        ),
        // --- Insights ---
        TourStep(
            TourArea.INSIGHTS, null, "Insights",
            "Weight trend, calories, protein and training volume over time. Weigh in a few mornings a week and your trend appears. Try a weigh-in below: it is a demo.",
            tryIt = TryIt.WEIGH_IN,
        ),
        // --- You and Settings ---
        TourStep(
            TourArea.YOU, null, "You",
            "Your profile, goals, backups and help. Replay this tour or run setup again from here, any time.",
        ),
        TourStep(
            TourArea.SETTINGS, null, "Settings",
            "Units, reminders, allergens, Health Connect, sync and AI. Everything is off or local until you turn it on. Search at the top finds any setting.",
        ),
    )

    /** The Today part only, for tests and for a "just Today" replay. */
    val today: List<TourStep> = full.filter { it.area == TourArea.TODAY }
}

object TourPlan {
    /**
     * Drops Today steps whose card is not on screen (the water card can be switched off, the coach card can be absent),
     * keeping the order. Steps on other screens always stay: they use a centred card when they have no target.
     */
    fun filter(steps: List<TourStep>, availableTargets: Set<String>): List<TourStep> =
        steps.filter { it.area != TourArea.TODAY || it.targetId == null || it.targetId in availableTargets }

    /** The next index, or null when the tour has run out of steps. */
    fun advance(index: Int, size: Int): Int? = (index + 1).takeIf { it < size }

    /** The previous index, never below the first step. */
    fun previous(index: Int): Int = (index - 1).coerceAtLeast(0)

    /** "2 of 5" for the bubble. */
    fun label(index: Int, size: Int): String = "${index + 1} of $size"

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
