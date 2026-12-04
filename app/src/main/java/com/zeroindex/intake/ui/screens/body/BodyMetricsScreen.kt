package com.zeroindex.intake.ui.screens.body

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.zeroindex.intake.ui.components.FormRow
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.LabeledField
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.zeroindex.intake.domain.photos.PhotoAngle
import com.zeroindex.intake.ui.components.ChoiceChip
import com.zeroindex.intake.ui.components.SandNote
import com.zeroindex.intake.ui.components.SoftButton
import com.zeroindex.intake.ui.screens.photos.rememberPhotoSource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BodyMetricsScreen(
    contentPadding: PaddingValues,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BodyMetricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val weightUnit = state.settings.weightUnit
    val lengthUnit = state.settings.lengthUnit

    var weight by remember { mutableStateOf("") }
    var bodyFat by remember { mutableStateOf("") }
    var waist by remember { mutableStateOf("") }
    var chest by remember { mutableStateOf("") }
    var arm by remember { mutableStateOf("") }
    var thigh by remember { mutableStateOf("") }
    var hip by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    var photoAngle by remember { mutableStateOf(PhotoAngle.FRONT) }
    val photoError by viewModel.photoError.collectAsStateWithLifecycle()
    val source = rememberPhotoSource(viewModel::captureFile) { photo = it; viewModel.clearPhotoError() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
    ) {
        Text(
            // SPEC §3.5: entered in the display unit, stored in kilograms.
            text = "Entered in ${weightUnit.label} and ${lengthUnit.label}; stored in " +
                "kilograms and centimetres so the unit setting can change later without " +
                "touching your history.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        IntakeCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Num(weight, { weight = it }, "Weight (${weightUnit.label})", Modifier.fillMaxWidth())
                Num(bodyFat, { bodyFat = it }, "Body fat % (optional)", Modifier.fillMaxWidth())
            }
        }

        IntakeCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Measurements (optional)", style = MaterialTheme.typography.titleLarge)
                FormRow(
                    left = { m -> Num(waist, { waist = it }, "Waist (${lengthUnit.label})", m) },
                    right = { m -> Num(chest, { chest = it }, "Chest (${lengthUnit.label})", m) },
                )
                FormRow(
                    left = { m -> Num(arm, { arm = it }, "Arm (${lengthUnit.label})", m) },
                    right = { m -> Num(thigh, { thigh = it }, "Thigh (${lengthUnit.label})", m) },
                )
                Num(hip, { hip = it }, "Hip (${lengthUnit.label})", Modifier.fillMaxWidth())
            }
        }

        IntakeCard {
            LabeledField(label = "Notes", value = notes, onValueChange = { notes = it })
        }

        IntakeCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add progress photo (optional)", style = MaterialTheme.typography.titleLarge)
                if (photo == null) {
                    Text(
                        "Saved with this weigh-in on this phone only, in Progress photos.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton(onClick = source.takePhoto, modifier = Modifier.weight(1f)) { Text("Camera") }
                        SoftButton(onClick = source.pickFromGallery, modifier = Modifier.weight(1f)) { Text("Gallery") }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(
                            model = photo, contentDescription = "Progress photo to save", contentScale = ContentScale.Crop,
                            modifier = Modifier.size(width = 60.dp, height = 80.dp).clip(IntakeShape.Thumb),
                        )
                        Column(Modifier.weight(1f)) {
                            Text("Photo will be saved with this weigh-in.", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { photo = null }) { Text("Remove photo") }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PhotoAngle.entries.forEach { a -> ChoiceChip(a.label, a == photoAngle, { photoAngle = a }) }
                    }
                }
                if (photoError) SandNote("That picture could not be read. Remove it or choose another; nothing was saved.")
            }
        }

        Button(
            onClick = {
                viewModel.save(
                    displayWeight = weight.toDoubleOrNull() ?: return@Button,
                    bodyFatPercent = bodyFat.toDoubleOrNull(),
                    displayWaist = waist.toDoubleOrNull(),
                    displayChest = chest.toDoubleOrNull(),
                    displayArm = arm.toDoubleOrNull(),
                    displayThigh = thigh.toDoubleOrNull(),
                    displayHip = hip.toDoubleOrNull(),
                    notes = notes.ifBlank { null },
                    photoUri = photo,
                    photoAngle = photoAngle,
                    onSaved = onSaved,
                )
            },
            enabled = weight.toDoubleOrNull()?.let { it > 0 } == true,
            shape = IntakeShape.Button,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Log weight") }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Num(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    LabeledField(
        label = label,
        value = value,
        onValueChange = { next -> onValueChange(next.filter { it.isDigit() || it == '.' }) },
        keyboardType = KeyboardType.Decimal,
        modifier = modifier,
    )
}
