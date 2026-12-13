@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.screens.train

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.theme.IntakeSpacing
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import com.zeroindex.intake.ui.components.sheetListScrollGuard
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.ui.theme.IntakeShape

/**
 * Pick one exercise from the library, with search and muscle/equipment filters, or add a new one
 * on the spot. Used by the program builder and by freestyle workouts. [onPick] gets the exercise id.
 */
@Composable
fun ExercisePickerSheet(
    title: String = "Pick an exercise",
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    viewModel: ExerciseLibraryViewModel = hiltViewModel(key = "exercise-picker"),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // Q15-3: the search field's keyboard and the few hundred thumbnail rows used to compete with the sheet's open animation
    // (an ANR was seen on the emulator inside the IME inset animation). Nothing here takes focus by itself, and the list is
    // composed only once the sheet has settled; until then a light placeholder keeps its height. A mitigation, not proven on a phone.
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(sheetState) {
        // The sheet's open animation can stall on a slow device (seen: 35 s of spinner), and waiting for it alone
        // left the list hidden until some other recomposition. Cap the wait: the list shows once the sheet has
        // settled or after a short grace period, whichever comes first.
        withTimeoutOrNull(600) { snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded } }
        delay(120)
        settled = true
    }
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.clearFocus(force = true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxHeight(0.92f).padding(horizontal = IntakeSpacing.ScreenGutter),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            ExerciseFilterBar(state, viewModel, showHiddenSwitch = false)
            if (!settled || !state.loaded) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else LazyColumn(Modifier.weight(1f).fillMaxWidth().sheetListScrollGuard(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
                if (state.shown.isEmpty()) {
                    item {
                        Text(
                            "No exercise matches. Use \"Add your own exercise\" below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                } else {
                    exerciseRows(state.shown) { e -> ExerciseRow(e, onClick = { onPick(e.id) }, onInfo = { info = e.id }) }
                }
                item {
                    LineButton(
                        onClick = { adding = true },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp),
                    ) { Text("Add your own exercise") }
                }
            }
        }
    }
    info?.let { id -> ExerciseDetailSheet(exerciseId = id, onDismiss = { info = null }) }
    if (adding) {
        ExerciseFormSheet(
            existing = null,
            viewModel = viewModel,
            initialName = state.query,
            onDismiss = { if (!saving) adding = false },
            saving = saving,
            onSave = { form ->
                // The form stays open, with the Save button busy, until the exercise exists; then the picker hands it on.
                // A second tap while it saves does nothing.
                if (!saving) {
                    saving = true
                    viewModel.add(form, onFinished = { saving = false }) { created ->
                        adding = false
                        onPick(created.id)
                    }
                }
            },
        )
    }
}
