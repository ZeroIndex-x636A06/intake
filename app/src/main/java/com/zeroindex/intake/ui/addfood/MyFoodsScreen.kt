package com.zeroindex.intake.ui.addfood

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.ui.allergen.ProvideCheckLabelTerms
import com.zeroindex.intake.ui.screens.hub.defaultMealSlot

/**
 * My Foods and Drinks (Library): everything the person made, starred or scanned, with "Add a food or drink by hand". It is the
 * list that used to be a tab of Log food. A "+" on a row still logs one serving, to the meal for the time of day. [startWithDrinkForm]
 * opens the form already set to a drink (from the Drinks page's "Add a drink that is not here").
 */
@Composable
fun MyFoodsScreen(
    startWithDrinkForm: Boolean,
    contentPadding: PaddingValues,
    onOpenFood: (foodId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddFoodViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recipeVm: RecipeSearchViewModel = hiltViewModel()
    val recipes by recipeVm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.selectTab(AddFoodTab.MY_FOODS) }
    val slot = remember { defaultMealSlot(java.time.LocalTime.now().hour) }
    val at = remember { System.currentTimeMillis() }
    var createDrink by rememberSaveable { mutableStateOf(startWithDrinkForm) }
    val openEntity: (com.zeroindex.intake.data.db.entity.FoodEntity) -> Unit = { onOpenFood(it.id) }

    ProvideCheckLabelTerms(state.checkLabelTerms) {
        Box(
            modifier
                .fillMaxSize()
                .padding(top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding()),
        ) {
            MyFoodsTab(
                state = state,
                startWithDrinkForm = createDrink,
                onFormClosed = { createDrink = false },
                recipes = recipes.all,
                recipesLoaded = recipes.loaded,
                onLogRecipe = { row -> recipeVm.requestLog(row, slot, at) },
                onOpen = openEntity,
                onQuickAdd = { food -> viewModel.quickAddDefault(food, slot, at) },
                onToggleFavorite = viewModel::toggleFavorite,
                onCreate = { f ->
                    viewModel.createFood(f.name, f.brand, f.servingGrams, f.servingLabel, f.kcal, f.protein, f.carbs, f.fat, drink = f.drink, allergenKeys = f.allergenKeys, onCreated = openEntity)
                },
            )
        }
    }

    PendingLogSheets(state, viewModel, recipeVm, slot, at, timeChosen = false, onQuickAddLogged = {})
}
