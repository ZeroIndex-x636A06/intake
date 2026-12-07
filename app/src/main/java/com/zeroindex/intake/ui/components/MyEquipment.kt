package com.zeroindex.intake.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.zeroindex.intake.data.profile.ProfileRepository
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.data.settings.SettingsRepository
import com.zeroindex.intake.domain.goals.UserProfile
import com.zeroindex.intake.domain.training.equipment.EquipmentCheck
import com.zeroindex.intake.ui.theme.IntakeSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The person's equipment list (the profile's), for every place that offers "My equipment". No storage of its own. */
@HiltViewModel
class MyEquipmentViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    private val profileRepository: ProfileRepository,
) : ViewModel() {
    val settings: StateFlow<AppSettings> =
        settingsRepository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun update(block: (UserProfile) -> UserProfile) {
        viewModelScope.launch { profileRepository.update(block) }
    }
}

/** "Not set yet" until a list has been saved, else "12 items". The subtitle of every My equipment entry point. */
fun equipmentSummaryLine(profile: UserProfile): String =
    if (EquipmentCheck.hasBeenSet(profile.equipmentItems)) {
        val n = profile.effectiveEquipmentItems.size
        "$n ${if (n == 1) "item" else "items"} ticked"
    } else {
        "Not set yet"
    }

/**
 * "My equipment": the same checklist as Settings > Training, as a page of its own, for the Train tab and Make this a workout.
 * Changes save as they are made (the profile's equipment list). A page rather than a sheet: a sheet this long stalled its first
 * layout on the emulator.
 */
@Composable
fun MyEquipmentScreen(contentPadding: PaddingValues, modifier: Modifier = Modifier, viewModel: MyEquipmentViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val profile = settings.profile
    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = IntakeSpacing.ScreenGutter,
            end = IntakeSpacing.ScreenGutter,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 28.dp,
        ),
    ) {
        item(key = "head") {
            Text(
                "Tick what you have. Exercises that need something you have not ticked are flagged in Make this a workout and in your workout, " +
                    "and ranked lower in swaps. Bodyweight exercises are always available. The quick picks (Full gym, Home dumbbells) are in Settings > Training.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        equipmentChecklistItems(
            selected = profile.effectiveEquipmentItems,
            onChange = { items -> viewModel.update { it.withEquipmentItems(items) } },
            dumbbellMaxKg = profile.dumbbellMaxKg,
            onDumbbellMax = { kg -> viewModel.update { it.copy(dumbbellMaxKg = kg) } },
            unit = settings.weightUnit,
        )
    }
}
