@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.zeroindex.intake.ui.theme.IntakeShape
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
 * "My equipment": the same checklist as Settings > Training, in a sheet, for the Train tab and Make this a workout. Changes
 * save as they are made (the profile's equipment list); Done only closes it.
 */
@Composable
fun MyEquipmentSheet(onDismiss: () -> Unit, viewModel: MyEquipmentViewModel = hiltViewModel()) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val profile = settings.profile
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = IntakeSpacing.ScreenGutter)
                .padding(bottom = 28.dp),
        ) {
            Text("My equipment", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Tick what you have. Exercises that need something you have not ticked are flagged in Make this a workout and in your workout, " +
                    "and ranked lower in swaps. Bodyweight exercises are always available.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            EquipmentPresetChips(profile.equipmentPreset, { p -> viewModel.update { it.withEquipmentPreset(p) } })
            EquipmentChecklist(
                selected = profile.effectiveEquipmentItems,
                onChange = { items -> viewModel.update { it.withEquipmentItems(items) } },
                dumbbellMaxKg = profile.dumbbellMaxKg,
                onDumbbellMax = { kg -> viewModel.update { it.copy(dumbbellMaxKg = kg) } },
                unit = settings.weightUnit,
            )
            Button(onClick = onDismiss, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = IntakeSpacing.TouchTarget)) {
                Text("Done", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
