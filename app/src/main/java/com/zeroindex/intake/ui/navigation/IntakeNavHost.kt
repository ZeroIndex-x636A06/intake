package com.zeroindex.intake.ui.navigation

import com.zeroindex.intake.ui.onboarding.tourTarget
import com.zeroindex.intake.domain.onboarding.TourIds
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.dialog
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.zeroindex.intake.ui.motion.LocalReduceMotion
import com.zeroindex.intake.ui.motion.Motion
import com.zeroindex.intake.ui.onboarding.OnboardingScreen
import com.zeroindex.intake.ui.screens.allergen.AllergenKeywordsScreen
import com.zeroindex.intake.ui.screens.allergen.AllergensScreen
import com.zeroindex.intake.ui.screens.body.BodyMetricsScreen
import com.zeroindex.intake.ui.screens.checkin.WeeklyCheckInScreen
import com.zeroindex.intake.ui.screens.drinks.CustomDrinkScreen
import com.zeroindex.intake.ui.screens.drinks.DrinksScreen
import com.zeroindex.intake.ui.screens.fooddata.FoodDetailScreen
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.ui.addfood.AddFoodTab
import com.zeroindex.intake.ui.addfood.LogFoodScreen
import com.zeroindex.intake.ui.addfood.MyFoodsScreen
import com.zeroindex.intake.ui.addfood.slotWord
import com.zeroindex.intake.ui.screens.hub.EatingOutScreen
import com.zeroindex.intake.ui.screens.hub.defaultMealSlot
import com.zeroindex.intake.ui.screens.nutrition.NutritionActions
import com.zeroindex.intake.ui.screens.nutrition.NutritionMealScreen
import com.zeroindex.intake.ui.screens.nutrition.NutritionMoreScreen
import com.zeroindex.intake.ui.foodtab.FoodTabActions
import com.zeroindex.intake.ui.foodtab.FoodTabHost
import com.zeroindex.intake.ui.foodtab.LibraryActions
import com.zeroindex.intake.ui.screens.hub.RecipesScreen
import com.zeroindex.intake.ui.screens.menu.MenuSourcesScreen
import com.zeroindex.intake.ui.screens.more.ScriptReferenceScreen
import com.zeroindex.intake.ui.screens.performance.PerformanceScreen
import com.zeroindex.intake.ui.screens.photos.PhotoCompareScreen
import com.zeroindex.intake.ui.screens.photos.ProgressPhotosScreen
import com.zeroindex.intake.ui.screens.plan.CookModeScreen
import com.zeroindex.intake.ui.screens.plan.PlanScreen
import com.zeroindex.intake.ui.screens.plan.RecipeDetailScreen
import com.zeroindex.intake.ui.screens.plan.RecipeHunterScreen
import com.zeroindex.intake.ui.screens.profile.ProfileScreen
import com.zeroindex.intake.ui.screens.profile.YourPlanScreen
import com.zeroindex.intake.ui.screens.progress.MetricDetailScreen
import com.zeroindex.intake.ui.screens.progress.ProgressScreen
import com.zeroindex.intake.ui.screens.progress.TrainingStatsScreen
import com.zeroindex.intake.ui.screens.recipe.RecipeEditorScreen
import com.zeroindex.intake.ui.screens.recipe.RecipeEditorViewModel
import com.zeroindex.intake.ui.screens.recipe.rememberRecipeEditorBack
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.zeroindex.intake.ui.screens.recipe.RecipeImportScreen
import com.zeroindex.intake.ui.screens.settings.PrivacyScreen
import com.zeroindex.intake.ui.screens.settings.SettingsGroupScreen
import com.zeroindex.intake.ui.screens.settings.SettingsHomeScreen
import com.zeroindex.intake.ui.screens.swap.SwapSheet
import com.zeroindex.intake.ui.screens.templates.MealTemplateEditorScreen
import com.zeroindex.intake.ui.screens.templates.MealTemplatesScreen
import com.zeroindex.intake.ui.screens.shopping.ShoppingListScreen
import com.zeroindex.intake.ui.screens.today.TodayScreen
import com.zeroindex.intake.ui.screens.train.ProgramBuilderScreen
import com.zeroindex.intake.ui.screens.train.ProgramGeneratorScreen
import com.zeroindex.intake.ui.screens.train.ProgramTemplatesScreen
import com.zeroindex.intake.ui.screens.train.WorkoutHistoryScreen
import com.zeroindex.intake.ui.screens.train.CalculatorsScreen
import com.zeroindex.intake.ui.screens.train.ProgramsScreen
import com.zeroindex.intake.ui.screens.train.TrainActions
import com.zeroindex.intake.ui.screens.train.TrainRootScreen
import com.zeroindex.intake.ui.screens.videos.MakeWorkoutScreen
import com.zeroindex.intake.ui.screens.videos.VideoDetailScreen
import com.zeroindex.intake.ui.screens.workout.WorkoutSummaryScreen
import com.zeroindex.intake.ui.screens.workout.ActiveWorkoutScreen
import com.zeroindex.intake.ui.screens.you.YouScreen

/** The tab a destination belongs to, found through its nested graph; null before the graph is entered or at the root. */
fun tabOf(destination: NavDestination?): TopLevelDestination? =
    destination?.let { d ->
        TopLevelDestination.entries.firstOrNull { tab -> d.hierarchy.any { it.hasRoute(tab.graph::class) } }
    }

/** The tab root a destination is, or null when it is anything else (a pushed screen, a sheet). */
fun tabRootOf(destination: NavDestination?): TopLevelDestination? =
    destination?.let { d -> TopLevelDestination.entries.firstOrNull { d.hasRoute(it.route::class) } }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    TabPolicy.isTabSwitch(tabOf(initialState.destination), tabOf(targetState.destination)) ||
        (tabRootOf(initialState.destination) != null && tabRootOf(targetState.destination) != null)

/**
 * One nested graph per tab (each keeps its own back stack), plus the **shared screens registered once at the
 * root**: You, Settings, Allergens, Drinks, the workout flow and so on. A screen two tabs open lives there, never
 * in two graphs, so the pill never jumps tabs. See [Route] for the rule feature agents follow.
 *
 * Every pushed screen is wrapped in [PushedScreen] (top bar with a back arrow, no pill) and every tab root in
 * [TabRootScreen]. Motion: pushes slide and backs slide the reverse, tabs cross-fade ([NavSpecs]).
 */
@Composable
fun IntakeNavHost(
    navController: NavHostController,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    /** True on a first run: the welcome flow is the start destination, the tabs follow it. */
    startOnboarding: Boolean = false,
) {
    val reduce = LocalReduceMotion.current
    val start: Any = if (startOnboarding) Route.Onboarding else TabGraph.Today
    androidx.compose.runtime.CompositionLocalProvider(
        com.zeroindex.intake.ui.allergen.LocalFindSwap provides { slot: String? -> navController.navigate(Route.SwapSheet(slot)) },
        com.zeroindex.intake.ui.allergen.LocalAllergenProfileEmpty provides com.zeroindex.intake.ui.allergen.rememberAllergenProfileEmpty(),
    ) {
    NavHost(
        navController = navController,
        startDestination = start,
        modifier = modifier,
        // Every transition comes from NavTransitions.kt. Tabs cross-fade; a push slides and a back slides the
        // exact reverse. The nested tab graphs inherit these, so no graph or route overrides them.
        enterTransition = { if (isTabSwitch()) tabIn(reduce) else pushIn(reduce) },
        exitTransition = { if (isTabSwitch()) tabOut(reduce) else pushOut(reduce) },
        popEnterTransition = { if (isTabSwitch()) tabIn(reduce) else backIn(reduce) },
        popExitTransition = { if (isTabSwitch()) tabOut(reduce) else backOut(reduce) },
        // Predictive back (the Android 14+ gesture) follows the same back motion as the button.
        predictivePopEnterTransition = { _ -> backIn(reduce) },
        predictivePopExitTransition = { _ -> backOut(reduce) },
    ) {
        val back: () -> Unit = { navController.popBackStack() }
        val openScriptReference = { page: String, anchor: String? ->
            navController.navigate(Route.ScriptReference(page, anchor))
        }
        val openSettings = { group: String, focus: String? ->
            navController.navigate(Route.SettingsGroup(group, focus))
        }
        val openAi = { openSettings("ai", null) }
        // Another tab's root, with that tab's own back stack restored (the same move the pill makes).
        val openTab = { tab: TopLevelDestination ->
            navController.navigate(tab.graph) {
                // Pop to Today (not the graph's start, which is the welcome flow on a first run).
                popUpTo<Route.Today> { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            Unit
        }
        val goToToday = { openTab(TopLevelDestination.TODAY) }
        // Replaying the tour: pop every pushed screen, land on the Today root, every time (not only after a first try).
        val replayTour: () -> Unit = { com.zeroindex.intake.ui.tourNavigate(navController, com.zeroindex.intake.domain.onboarding.TourArea.TODAY) }

        // ---- Welcome flow ----
        composable<Route.Onboarding> {
            FullScreenTask {
                OnboardingScreen(
                    contentPadding = it,
                    onFinished = {
                        if (navController.previousBackStackEntry != null) {
                            // Replayed from Settings: go back to where it was opened.
                            navController.popBackStack()
                        } else {
                            navController.navigate(TabGraph.Today) { popUpTo<Route.Onboarding> { inclusive = true } }
                        }
                    },
                    onSetUp = { group -> openSettings(group, null) },
                )
            }
        }

        // ---- Today ----
        navigation<TabGraph.Today>(startDestination = Route.Today) {
            composable<Route.Today> {
                TodayScreen(
                    onGoToToday = goToToday,
                    onOpenAiSettings = openAi,
                    onOpenTrain = { openTab(TopLevelDestination.TRAIN) },
                    onResumeWorkout = { id -> navController.navigate(Route.ActiveWorkout(id)) },
                    onMakeProgram = { navController.navigate(Route.ProgramGenerator) },
                    onOpenProfile = { navController.navigate(Route.You) },
                    onBuildPlan = { navController.navigate(Route.YourPlan) },
                    onOpenCheckIn = { navController.navigate(Route.WeeklyCheckIn) },
                    onOpenBodyMetrics = { navController.navigate(Route.BodyMetrics) },
                    onOpenDrinks = { navController.navigate(Route.Drinks) },
                    onSwap = { slot -> navController.navigate(Route.SwapSheet(slot)) },
                    onOpenPlan = { openTab(TopLevelDestination.NUTRITION) },
                    onOpenSettings = { g, f -> openSettings(g, f) },
                    onLogFood = { s, at, mode, chosen -> navController.navigate(Route.LogFood(s, at, mode, mealChosen = chosen)) },
                )
            }
            // Today has no pushed screens of its own: add new Today routes above this line.
        }

        // ---- Nutrition (shown as "Food") ----
        navigation<TabGraph.Nutrition>(startDestination = Route.Nutrition) {
            val nutritionActions = NutritionActions(
                onOpenAllergens = { navController.navigate(Route.Allergens) },
                onLogFood = { mode, slot, at -> navController.navigate(Route.LogFood(slot = slot, atMillis = at, mode = mode)) },
                onAddToMeal = { slot, at -> navController.navigate(Route.LogFood(slot = slot, atMillis = at, mealChosen = true)) },
                onOpenMeal = { slot, epochDay -> navController.navigate(Route.NutritionMeal(slot, epochDay)) },
                onSwap = { slot -> navController.navigate(Route.SwapSheet(slot)) },
                onOpenMealPlans = { navController.navigate(Route.MealPlans) },
                onOpenRecipes = { navController.navigate(Route.Recipes) },
                onOpenMealTemplates = { navController.navigate(Route.MealTemplates) },
                onOpenShopping = { navController.navigate(Route.ShoppingList) },
                onOpenEatingOut = { navController.navigate(Route.EatingOut) },
                onOpenMore = { navController.navigate(Route.NutritionMore) },
                onOpenDrinks = { navController.navigate(Route.Drinks) },
            )
            composable<Route.Nutrition> {
                // The Food tab: Diary / Plan / Recipes / Library segments (the old "More" list is gone; Library replaces it).
                TabRootScreen(TopLevelDestination.NUTRITION, "Food", goToToday) { pad ->
                    FoodTabHost(
                        contentPadding = pad,
                        actions = FoodTabActions(
                            diary = nutritionActions,
                            library = LibraryActions(
                                onOpenTemplates = { navController.navigate(Route.MealTemplates) },
                                onOpenShopping = { navController.navigate(Route.ShoppingList) },
                                onOpenEatingOut = { navController.navigate(Route.EatingOut) },
                                onOpenMenus = { navController.navigate(Route.MenuSources) },
                                onOpenMyFoods = { navController.navigate(Route.MyFoods()) },
                                onOpenDrinks = { navController.navigate(Route.Drinks) },
                            ),
                            onOpenSwap = { navController.navigate(Route.SwapSheet(null)) },
                            onOpenCook = { id -> navController.navigate(Route.CookMode(id)) },
                            onOpenScriptReference = openScriptReference,
                            onOpenRecipe = { id -> navController.navigate(Route.RecipeDetail(id)) },
                            onOpenHunter = { navController.navigate(Route.RecipeHunter) },
                            onOpenImport = { navController.navigate(Route.RecipeImport) },
                            onOpenNewRecipe = { navController.navigate(Route.RecipeEditor()) },
                        ),
                    )
                }
            }
            composable<Route.NutritionMore> {
                PushedScreen("More", back) { pad -> NutritionMoreScreen(contentPadding = pad, actions = nutritionActions) }
            }
            composable<Route.MealPlans> {
                PushedScreen("Meal plans", back) { pad ->
                    PlanScreen(
                        contentPadding = pad,
                        onOpenSwap = { navController.navigate(Route.SwapSheet(null)) },
                        onOpenCook = { id -> navController.navigate(Route.CookMode(id)) },
                        onOpenScriptReference = openScriptReference,
                    )
                }
            }
            composable<Route.Recipes> {
                PushedScreen("Recipes", back) { pad ->
                    RecipesScreen(
                        contentPadding = pad,
                        onOpenRecipe = { id -> navController.navigate(Route.RecipeDetail(id)) },
                        onOpenHunter = { navController.navigate(Route.RecipeHunter) },
                        onOpenImport = { navController.navigate(Route.RecipeImport) },
                        onOpenNew = { navController.navigate(Route.RecipeEditor()) },
                    )
                }
            }
            composable<Route.RecipeHunter> {
                PushedScreen("Recipe Hunter", back) { pad ->
                    RecipeHunterScreen(
                        pad,
                        onOpenAiSettings = openAi,
                        onOpenImport = { navController.navigate(Route.RecipeImport) },
                    )
                }
            }
            composable<Route.RecipeImport> {
                PushedScreen("Import a recipe", back) { pad ->
                    RecipeImportScreen(
                        contentPadding = pad,
                        onSaved = { id ->
                            navController.navigate(Route.RecipeDetail(id)) { popUpTo<Route.RecipeImport> { inclusive = true } }
                        },
                    )
                }
            }
            composable<Route.RecipeEditor> { entry ->
                val editor: RecipeEditorViewModel = hiltViewModel()
                val editorBack = rememberRecipeEditorBack(editor) { navController.popBackStack() }
                PushedScreen("Recipe", editorBack) { pad ->
                    RecipeEditorScreen(
                        recipeId = entry.toRoute<Route.RecipeEditor>().recipeId,
                        contentPadding = pad,
                        viewModel = editor,
                        onDone = { id ->
                            navController.navigate(Route.RecipeDetail(id)) { popUpTo<Route.RecipeEditor> { inclusive = true } }
                        },
                    )
                }
            }
            composable<Route.RecipeDetail> { entry ->
                PushedScreen("Recipe", back) { pad ->
                    RecipeDetailScreen(
                        recipeId = entry.toRoute<Route.RecipeDetail>().recipeId,
                        contentPadding = pad,
                        onDeleted = { navController.popBackStack() },
                        onEdit = { id -> navController.navigate(Route.RecipeEditor(id)) },
                        onCook = { id -> navController.navigate(Route.CookMode(id)) },
                    )
                }
            }
            composable<Route.CookMode> { entry ->
                // Full screen, always dark (mockup): the dark theme, then light bar icons.
                com.zeroindex.intake.ui.theme.IntakeTheme(themeMode = com.zeroindex.intake.data.settings.ThemeMode.DARK) {
                    FullScreenTask {
                        com.zeroindex.intake.ui.screens.plan.CookModeLightIconsOnDark()
                        CookModeScreen(
                            recipeId = entry.toRoute<Route.CookMode>().recipeId,
                            contentPadding = it,
                            onClose = { navController.popBackStack() },
                        )
                    }
                }
            }
            composable<Route.EatingOut> {
                PushedScreen("Eating out", back) { pad ->
                    EatingOutScreen(
                        contentPadding = pad,
                        onOpenMenuImport = { navController.navigate(Route.MenuSources) },
                        onOpenAiSettings = { openAi() },
                        onOpenRadiusSetting = { openSettings("nutrition", "eatOutRadius") },
                    )
                }
            }
            composable<Route.MenuSources> { PushedScreen("Menu import", back) { pad -> MenuSourcesScreen(pad) } }
            composable<Route.MealTemplates> {
                PushedScreen("Meal templates", back) { pad ->
                    MealTemplatesScreen(
                        pad,
                        onNew = { navController.navigate(Route.MealTemplateEditor()) },
                        onEdit = { id -> navController.navigate(Route.MealTemplateEditor(id)) },
                    )
                }
            }
            composable<Route.MealTemplateEditor> { entry ->
                PushedScreen("Meal template", back) { pad ->
                    MealTemplateEditorScreen(
                        templateId = entry.toRoute<Route.MealTemplateEditor>().templateId,
                        contentPadding = pad,
                        onDone = { navController.popBackStack() },
                    )
                }
            }
            composable<Route.ShoppingList> {
                PushedScreen("Shopping list", back) { pad -> ShoppingListScreen(contentPadding = pad) }
            }
            composable<Route.NutritionMeal> {
                PushedScreen("Meal", back) { pad ->
                    NutritionMealScreen(
                        contentPadding = pad,
                        onDone = back,
                        // Log food for this meal and day; its bar returns here with Done, and so does back.
                        onAddFood = { slot, at, chosen -> navController.navigate(Route.LogFood(slot = slot, atMillis = at, fromMeal = true, mealChosen = true, timeChosen = chosen)) },
                        onOpenFood = { id, slot, at, chosen -> navController.navigate(Route.FoodDetail(id, slot, at, chosen)) },
                    )
                }
            }
            // Add new Nutrition routes above this line.
        }

        // ---- Train ----
        navigation<TabGraph.Train>(startDestination = Route.Train) {
            composable<Route.Train> {
                TabRootScreen(
                    TopLevelDestination.TRAIN,
                    "Train",
                    goToToday,
                    actions = {
                        IconButton(onClick = { navController.navigate(Route.TrainTools) }) {
                            Icon(Icons.Filled.Calculate, contentDescription = "Calculators")
                        }
                        IconButton(onClick = { navController.navigate(Route.Programs) }) {
                            Icon(com.zeroindex.intake.ui.theme.IntakeIcons.ListBullets, contentDescription = "Programs")
                        }
                    },
                ) { pad ->
                    TrainRootScreen(
                        contentPadding = pad,
                        actions = TrainActions(
                            onOpenSession = { id -> navController.navigate(Route.ActiveWorkout(id)) },
                            onOpenSummary = { id -> navController.navigate(Route.WorkoutSummary(id)) },
                            onOpenHistory = { navController.navigate(Route.WorkoutHistory) },
                            onOpenCardio = { id -> navController.navigate(Route.Cardio(id)) },
                            onOpenPrograms = { navController.navigate(Route.Programs) },
                            onOpenGenerator = { navController.navigate(Route.ProgramGenerator) },
                            onOpenVideo = { id -> navController.navigate(Route.VideoDetail(id)) },
                            onMakeWorkout = { id -> navController.navigate(Route.MakeWorkout(id)) },
                            onOpenEquipment = { navController.navigate(Route.MyEquipment) },
                            onOpenKeySettings = { openSettings("keys", null) },
                        ),
                    )
                }
            }
            composable<Route.Programs> {
                PushedScreen(
                    "Programs",
                    back,
                    // Script help lives in the top bar (v6), not as a row above the active program.
                    actions = {
                        IconButton(onClick = { openScriptReference("program", null) }) {
                            Icon(com.zeroindex.intake.ui.theme.IntakeIcons.Help, contentDescription = "Script help")
                        }
                    },
                ) { pad ->
                    ProgramsScreen(
                        contentPadding = pad,
                        onOpenSession = { id -> navController.navigate(Route.ActiveWorkout(id)) },
                        onOpenBuilder = { id -> navController.navigate(Route.ProgramBuilder(id)) },
                        onOpenGenerator = { navController.navigate(Route.ProgramGenerator) },
                        onOpenTemplates = { navController.navigate(Route.ProgramTemplates) },
                        onOpenVideo = { id -> navController.navigate(Route.VideoDetail(id)) },
                        onOpenScriptReference = openScriptReference,
                    )
                }
            }
            composable<Route.ProgramTemplates> {
                PushedScreen("Program templates", back) { pad ->
                    ProgramTemplatesScreen(
                        contentPadding = pad,
                        onCreated = { id ->
                            navController.navigate(Route.ProgramBuilder(id)) { popUpTo<Route.ProgramTemplates> { inclusive = true } }
                        },
                    )
                }
            }
            // Add new Train routes above this line.
        }

        // ---- Progress (shown as "Insights") ----
        navigation<TabGraph.Progress>(startDestination = Route.Progress) {
            composable<Route.Progress> {
                TabRootScreen(TopLevelDestination.PROGRESS, "Insights", goToToday) { pad ->
                    ProgressScreen(
                        contentPadding = pad,
                        onAddMeasurement = { navController.navigate(Route.BodyMetrics) },
                        onAddJumpTest = { navController.navigate(Route.Performance) },
                        onOpenTrainingStats = { navController.navigate(Route.TrainingStats) },
                        onOpenCheckIn = { navController.navigate(Route.WeeklyCheckIn) },
                        onOpenPhotos = { navController.navigate(Route.ProgressPhotos) },
                        onOpenMetricIn = { metric, range -> navController.navigate(Route.MetricDetail(metric.routeKey, range.name)) },
                    )
                }
            }
            composable<Route.MetricDetail> {
                PushedScreen("History", back) { pad -> MetricDetailScreen(pad) }
            }
            composable<Route.TrainingStats> {
                PushedScreen("Training stats", back) { pad ->
                    TrainingStatsScreen(
                        pad,
                        onOpenLog = { navController.navigate(Route.WorkoutHistory) },
                        onOpenCalculators = { navController.navigate(Route.TrainTools) },
                    )
                }
            }
            // Add new Progress routes above this line.
        }

        // ---- Shared screens: registered ONCE, here at the root. Add new shared routes above the last line. ----
        composable<Route.You> {
            PushedScreen(
                "You",
                back,
                actions = {
                    IconButton(
                        onClick = { navController.navigate(Route.Settings) },
                        modifier = Modifier.tourTarget(TourIds.YOU_SETTINGS),
                    ) {
                        Icon(com.zeroindex.intake.ui.theme.IntakeIcons.Settings, contentDescription = "Settings")
                    }
                },
            ) { pad ->
                YouScreen(
                    contentPadding = pad,
                    onEditProfile = { navController.navigate(Route.Profile) },
                    onOpenPlan = { navController.navigate(Route.YourPlan) },
                    onChangeSetting = { group, focus -> openSettings(group, focus) },
                    onOpenPhotos = { navController.navigate(Route.ProgressPhotos) },
                    onOpenCompare = { navController.navigate(Route.PhotoCompare) },
                    onReplayTour = replayTour,
                    onOpenScriptDocs = { openScriptReference("README", null) },
                    onOpenPrivacy = { navController.navigate(Route.Privacy) },
                )
            }
        }
        composable<Route.Settings> {
            PushedScreen("Settings", back) { pad ->
                SettingsHomeScreen(pad, onOpenGroup = { group, focus -> openSettings(group, focus) })
            }
        }
        composable<Route.SettingsGroup> { entry ->
            val args = entry.toRoute<Route.SettingsGroup>()
            SettingsGroupScreen(
                groupId = args.group,
                focus = args.focus,
                onBack = back,
                onOpenScriptReference = openScriptReference,
                onOpenPrivacy = { navController.navigate(Route.Privacy) },
                onOpenWelcome = { navController.navigate(Route.Onboarding) },
                onGoToToday = replayTour,
            )
        }
        composable<Route.Privacy> { PushedScreen("What leaves this phone", back) { pad -> PrivacyScreen(pad) } }
        composable<Route.Profile> {
            PushedScreen("Profile & goals", back) { pad ->
                ProfileScreen(
                    contentPadding = pad,
                    onBuildPlan = { navController.navigate(Route.YourPlan) },
                    onOpenTargetSettings = { openSettings("nutrition", null) },
                )
            }
        }
        composable<Route.YourPlan> {
            PushedScreen("Your plan", back) { pad ->
                YourPlanScreen(
                    contentPadding = pad,
                    onOpenProfile = { navController.navigate(Route.Profile) },
                    onOpenGenerator = { navController.navigate(Route.ProgramGenerator) },
                    onOpenProgram = { id -> navController.navigate(Route.ProgramBuilder(id)) },
                )
            }
        }
        composable<Route.ProgressPhotos> { PushedScreen("Progress photos", back) { pad -> ProgressPhotosScreen(pad, onCompare = { navController.navigate(Route.PhotoCompare) }) } }
        composable<Route.PhotoCompare> { PushedScreen("Compare photos", back) { pad -> PhotoCompareScreen(pad) } }
        composable<Route.ScriptReference> { entry ->
            val args = entry.toRoute<Route.ScriptReference>()
            PushedScreen("Script language", back) { pad -> ScriptReferenceScreen(args.page, args.anchor, pad) }
        }
        composable<Route.Allergens> {
            PushedScreen("Allergens", back) { pad ->
                AllergensScreen(pad, onOpenAllergen = { navController.navigate(Route.AllergenKeywords(it)) })
            }
        }
        composable<Route.AllergenKeywords> { entry ->
            PushedScreen("Keywords", back) { pad ->
                AllergenKeywordsScreen(entry.toRoute<Route.AllergenKeywords>().allergenKey, pad)
            }
        }
        composable<Route.LogFood> { entry ->
            val args = entry.toRoute<Route.LogFood>()
            val slot = args.slot?.let { n -> MealSlot.entries.firstOrNull { it.name == n } } ?: defaultMealSlot(java.time.LocalTime.now().hour)
            // The title says the meal when the person picked it; otherwise the screen offers "Change" (LogFoodHeader).
            PushedScreen(com.zeroindex.intake.domain.nutrition.LogFoodHeader.of(args.mealChosen, slotWord(slot)).title, back) { pad ->
                // Links from before Drinks and My Foods and Drinks had their own screens still land in the right place.
                if (args.mode == "DRINKS" || args.mode == "MY_FOODS") {
                    androidx.compose.runtime.LaunchedEffect(entry) {
                        if (args.mode == "DRINKS") {
                            navController.navigate(Route.Drinks) { popUpTo<Route.LogFood> { inclusive = true } }
                        } else {
                            navController.navigate(Route.MyFoods()) { popUpTo<Route.LogFood> { inclusive = true } }
                        }
                    }
                } else {
                    // The time to log at: the one the caller passed (Today's selected day), else now, fixed for this visit.
                    val at = remember(entry) { if (args.atMillis > 0) args.atMillis else System.currentTimeMillis() }
                    LogFoodScreen(
                        slot = slot,
                        mealChosen = args.mealChosen,
                        loggedAtMillis = at,
                        timeChosen = args.timeChosen,
                        initialTab = AddFoodTab.fromName(args.mode),
                        contentPadding = pad,
                        onBack = back,
                        onOpenFood = { id, chosen -> navController.navigate(Route.FoodDetail(id, chosen.name, at, args.timeChosen)) },
                        onOpenDrinksForMeal = { chosen -> navController.navigate(Route.DrinksForMeal(chosen.name, at, args.timeChosen)) },
                        onOpenAiSettings = openAi,
                    )
                }
            }
        }
        composable<Route.MyFoods> { entry ->
            val args = entry.toRoute<Route.MyFoods>()
            PushedScreen("My Foods and Drinks", back) { pad ->
                MyFoodsScreen(
                    startWithDrinkForm = args.newDrink,
                    contentPadding = pad,
                    onOpenFood = { id -> navController.navigate(Route.FoodDetail(id)) },
                )
            }
        }
        composable<Route.FoodDetail> { entry ->
            val args = entry.toRoute<Route.FoodDetail>()
            val detail: com.zeroindex.intake.ui.screens.fooddata.FoodDetailViewModel = hiltViewModel()
            val detailState by detail.uiState.collectAsStateWithLifecycle()
            PushedScreen(com.zeroindex.intake.domain.food.FoodDetailTitle.of(detailState.food?.name, detailState.food?.drinkCategory != null), back) { pad ->
                FoodDetailScreen(
                    viewModel = detail,
                    foodId = args.foodId,
                    slot = args.slot,
                    atMillis = args.atMillis,
                    timeChosen = args.timeChosen,
                    contentPadding = pad,
                    onBack = back,
                    // Logged from Log food: leave both, back to where it was opened. From Drinks or Mine: just this page.
                    onLogged = {
                        // From a meal's Log food: stay in Log food (its bar shows the add and Done goes back to the meal),
                        // also when the drink was picked on the way ("More drinks").
                        val previous = navController.previousBackStackEntry
                        val fromMeal = previous?.takeIf { it.destination.hasRoute<Route.LogFood>() }
                            ?.toRoute<Route.LogFood>()?.fromMeal == true
                        val viaMealDrinks = previous?.destination?.hasRoute<Route.DrinksForMeal>() == true &&
                            runCatching { navController.getBackStackEntry<Route.LogFood>().toRoute<Route.LogFood>().fromMeal }.getOrDefault(false)
                        if (fromMeal) {
                            navController.popBackStack()
                        } else if (viaMealDrinks) {
                            navController.popBackStack<Route.LogFood>(inclusive = false)
                        } else if (!navController.popBackStack<Route.LogFood>(inclusive = true)) {
                            navController.popBackStack()
                        }
                    },
                    onOpenFoodData = { openSettings("fooddb", null) },
                )
            }
        }
        composable<Route.Drinks> {
            // On its own: quick water and drinks with no meal.
            PushedScreen("Log a drink", back) { pad ->
                DrinksScreen(
                    pad,
                    onOpenFood = { id -> navController.navigate(Route.FoodDetail(id)) },
                    onCustomise = { id -> navController.navigate(Route.CustomDrink(id)) },
                    onCreateDrink = { navController.navigate(Route.MyFoods(newDrink = true)) },
                )
            }
        }
        composable<Route.DrinksForMeal> { entry ->
            // From a meal's Log food: the same page, and what is logged goes into that meal.
            val args = entry.toRoute<Route.DrinksForMeal>()
            val meal = MealSlot.entries.firstOrNull { it.name == args.slot }
            PushedScreen(meal?.let { "Drink for ${slotWord(it)}" } ?: "Log a drink", back) { pad ->
                DrinksScreen(
                    pad,
                    onOpenFood = { id -> navController.navigate(Route.FoodDetail(id, args.slot, args.atMillis, args.timeChosen)) },
                    onCustomise = { id -> navController.navigate(Route.CustomDrink(id)) },
                    onCreateDrink = { navController.navigate(Route.MyFoods(newDrink = true)) },
                    dayLine = com.zeroindex.intake.domain.nutrition.LogFoodHeader.dayText(args.atMillis)?.let { "For $it" },
                )
            }
        }
        composable<Route.CustomDrink> { entry ->
            PushedScreen("Customise drink", back) { pad ->
                CustomDrinkScreen(entry.toRoute<Route.CustomDrink>().foodId, pad, onDone = back)
            }
        }
        dialog<Route.SwapSheet> { entry ->
            SwapSheet(
                slot = entry.toRoute<Route.SwapSheet>().slot,
                onDismiss = back,
                onOpenAiSettings = { back(); openAi() },
                onOpenRadiusSetting = { back(); openSettings("nutrition", "eatOutRadius") },
            )
        }
        composable<Route.ActiveWorkout> {
            FullScreenTask {
                ActiveWorkoutScreen(
                    contentPadding = it,
                    // The back arrow minimises: the session keeps running and the session bar brings it back.
                    onMinimise = back,
                    onFinished = { id ->
                        navController.navigate(Route.WorkoutSummary(id)) { popUpTo<Route.ActiveWorkout> { inclusive = true } }
                    },
                )
            }
        }
        composable<Route.WorkoutSummary> {
            PushedScreen("Workout summary", back) { pad -> WorkoutSummaryScreen(
                    contentPadding = pad,
                    onDone = back,
                    onRepeat = { id -> navController.navigate(Route.ActiveWorkout(id)) { popUpTo<Route.WorkoutSummary> { inclusive = true } } },
                    onReopened = { id -> navController.navigate(Route.ActiveWorkout(id)) { popUpTo<Route.WorkoutSummary> { inclusive = true } } },
                )
            }
        }
        composable<Route.TrainTools> {
            PushedScreen("Calculators", back) { pad -> CalculatorsScreen(pad) }
        }
        composable<Route.WorkoutHistory> {
            PushedScreen("Training log", back) { pad ->
                WorkoutHistoryScreen(
                    pad,
                    onOpenSession = { id -> navController.navigate(Route.WorkoutSummary(id)) },
                    onOpenCardio = { id -> navController.navigate(Route.Cardio(id)) },
                    onLogCardio = { navController.navigate(Route.Cardio()) },
                )
            }
        }
        composable<Route.ProgramGenerator> {
            PushedScreen("Make me a program", back) { pad ->
                ProgramGeneratorScreen(
                    contentPadding = pad,
                    onSaved = { id ->
                        navController.navigate(Route.ProgramBuilder(id)) { popUpTo<Route.ProgramGenerator> { inclusive = true } }
                    },
                )
            }
        }
        composable<Route.ProgramBuilder> {
            PushedScreen("Program", back) { pad ->
                ProgramBuilderScreen(
                    pad,
                    onOpenScriptReference = openScriptReference,
                    onOpenVideo = { id, sec -> navController.navigate(Route.VideoDetail(id, sec)) },
                )
            }
        }
        composable<Route.Performance> {
            PushedScreen("Jump tests", back) { pad -> PerformanceScreen(contentPadding = pad, onSaved = {}) }
        }
        composable<Route.BodyMetrics> {
            PushedScreen("Log measurements", back) { pad ->
                BodyMetricsScreen(contentPadding = pad, onSaved = { navController.popBackStack() })
            }
        }
        composable<Route.WeeklyCheckIn> {
            PushedScreen("Weekly check-in", back) { pad -> WeeklyCheckInScreen(contentPadding = pad) }
        }
        // One video. Shared: a saved workout's "play from here" chip opens it at a second, as well as the Videos list.
        composable<Route.VideoDetail> {
            PushedScreen("Video", back) { pad ->
                VideoDetailScreen(
                    contentPadding = pad,
                    onMakeWorkout = { id -> navController.navigate(Route.MakeWorkout(id)) },
                    onOpenWorkout = { id -> navController.navigate(Route.ProgramBuilder(id)) },
                )
            }
        }
        composable<Route.MakeWorkout> {
            PushedScreen("Make this a workout", back) { pad ->
                MakeWorkoutScreen(
                    contentPadding = pad,
                    onSaved = { _, sessionId ->
                        if (sessionId != null) {
                            navController.navigate(Route.ActiveWorkout(sessionId)) { popUpTo<Route.MakeWorkout> { inclusive = true } }
                        } else {
                            navController.popBackStack()
                        }
                    },
                    onAddByHand = { id ->
                        navController.navigate(Route.ProgramBuilder(id)) { popUpTo<Route.MakeWorkout> { inclusive = true } }
                    },
                    onOpenVideoSettings = { openSettings("videos", "directVideos") },
                    onOpenEquipment = { navController.navigate(Route.MyEquipment) },
                )
            }
        }
        composable<Route.MyEquipment> {
            PushedScreen("My equipment", back) { pad -> com.zeroindex.intake.ui.components.MyEquipmentScreen(contentPadding = pad) }
        }
        composable<Route.Cardio> { entry ->
            PushedScreen(if (entry.toRoute<Route.Cardio>().cardioId == null) "Log cardio" else "Cardio session", back) { pad ->
                com.zeroindex.intake.ui.screens.cardio.CardioScreen(
                    contentPadding = pad,
                    onClose = back,
                    // The timer is a saved row: reopen the screen on it, replacing the blank form.
                    onTimerStarted = { id -> navController.navigate(Route.Cardio(id)) { popUpTo<Route.Cardio> { inclusive = true } } },
                )
            }
        }
        // Add new shared routes above this line.
    }
    }
}
