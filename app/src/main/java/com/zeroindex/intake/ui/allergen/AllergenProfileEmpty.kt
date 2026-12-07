package com.zeroindex.intake.ui.allergen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.repository.AllergenRepository
import com.zeroindex.intake.domain.allergen.AllergenBadgeVisibility
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * True only when the allergen profile is known to avoid nothing. The default is false, so before the first read (and in any
 * screen outside the nav host) every badge shows as it always did: a badge is never lost to a slow read. The scan itself does
 * not look at this; it only decides whether a clear or soft badge is drawn (see [AllergenBadgeVisibility]).
 */
val LocalAllergenProfileEmpty = compositionLocal(false)

private fun compositionLocal(default: Boolean) = compositionLocalOf { default }

@HiltViewModel
class AllergenProfileEmptyViewModel @Inject constructor(allergens: AllergenRepository) : ViewModel() {
    val empty: StateFlow<Boolean> = allergens.observeOverview()
        .map { o -> o.items.none { it.avoided } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
}

/** The live value for [LocalAllergenProfileEmpty], to be provided once above the screens. */
@Composable
fun rememberAllergenProfileEmpty(viewModel: AllergenProfileEmptyViewModel = hiltViewModel()): Boolean {
    val empty by viewModel.empty.collectAsStateWithLifecycle()
    return empty
}

/** Whether to draw [badge] now: the profile's emptiness from the composition, through the domain rule. */
@Composable
fun showAllergenBadge(badge: AllergenBadgeVisibility.Badge): Boolean =
    AllergenBadgeVisibility.show(badge, LocalAllergenProfileEmpty.current)
