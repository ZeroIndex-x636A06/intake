@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.screens.train

import com.zeroindex.intake.ui.components.dragSafeClickable
import com.zeroindex.intake.ui.components.rememberSyncedText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.db.entity.ExerciseEntity
import com.zeroindex.intake.data.training.ExerciseFilter
import com.zeroindex.intake.data.training.ExerciseHistory
import com.zeroindex.intake.domain.training.generator.Equipment
import com.zeroindex.intake.domain.training.generator.Muscles
import com.zeroindex.intake.domain.units.WeightUnit
import com.zeroindex.intake.domain.training.ExerciseGuideIndex
import com.zeroindex.intake.ui.components.ChoiceChip
import com.zeroindex.intake.ui.components.ExerciseThumb
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.Glossary
import com.zeroindex.intake.ui.components.InfoTip
import com.zeroindex.intake.ui.components.SubHead
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.IntakeSwitch
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.components.ListDivider
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Train > Exercises: search, "My equipment" and muscle filters, thumbnails, the detail sheet, and "Add your own exercise".
 * Hiding an exercise is a soft delete and can be undone from the Hidden switch.
 */
@Composable
fun ExercisesSection(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    viewModel: ExerciseLibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var detail by remember { mutableStateOf<ExerciseEntity?>(null) }
    var form by remember { mutableStateOf<FormTarget?>(null) }
    var saving by remember { mutableStateOf(false) }
    // The library opens on what you can do with your own equipment; one tap on the chip shows everything.
    LaunchedEffect(Unit) { viewModel.setMyEquipment(true) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(IntakeSpacing.GridGap3),
    ) {
        item(key = "search") {
            val search = rememberSyncedText(state.query, viewModel::setQuery)
            OutlinedTextField(
                state = search.box,
                // The same count as the list header below (what the filters leave), not the whole catalog.
                placeholder = { Text("Search ${state.shown.size} ${if (state.showHidden) "hidden " else ""}${if (state.shown.size == 1) "exercise" else "exercises"}") },
                leadingIcon = { Icon(IntakeIcons.Search, contentDescription = null, modifier = Modifier.size(IconSize.Default)) },
                trailingIcon = {
                    if (search.box.text.isNotEmpty()) {
                        IconButton(onClick = { search.edit("") }) { Icon(IntakeIcons.Close, contentDescription = "Clear the search", modifier = Modifier.size(IconSize.Default)) }
                    }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
                shape = IntakeShape.Pill,
                colors = searchFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("My equipment", selected = state.myEquipment, onClick = { viewModel.setMyEquipment(!state.myEquipment) })
                    ChoiceChip("All muscles", selected = state.muscle == null, onClick = { viewModel.setMuscle(null) })
                    Muscles.ALL.forEach { m ->
                        ChoiceChip(Muscles.label(m), selected = state.muscle == m, onClick = { viewModel.setMuscle(if (state.muscle == m) null else m) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip("Any equipment", selected = state.equipment == null, onClick = { viewModel.setEquipment(null) })
                    (Equipment.ALL + state.equipmentOptions).distinct().forEach { e ->
                        ChoiceChip(Equipment.label(e), selected = state.equipment == e, onClick = { viewModel.setEquipment(if (state.equipment == e) null else e) })
                    }
                }
            }
        }
        item(key = "count-hidden") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${state.shown.size} ${if (state.showHidden) "hidden " else ""}${if (state.shown.size == 1) "exercise" else "exercises"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text("Show hidden", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IntakeSwitch(checked = state.showHidden, onCheckedChange = viewModel::setShowHidden, modifier = Modifier.padding(start = 8.dp))
            }
        }
        item(key = "add") {
            LineButton(onClick = { form = FormTarget.New }, modifier = Modifier.fillMaxWidth()) {
                Icon(IntakeIcons.Plus, contentDescription = null, modifier = Modifier.size(IconSize.Small))
                Spacer(Modifier.width(8.dp))
                Text("Add your own exercise", style = MaterialTheme.typography.labelLarge)
            }
        }
        if (!state.loaded) {
            // Catalog not read yet: show nothing rather than a false "No exercise matches".
        } else if (state.shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = when {
                        state.showHidden -> "Nothing is hidden."
                        state.myEquipment -> "No exercise matches with your equipment. Tap \"My equipment\" to see them all, or add it as your own."
                        else -> "No exercise matches. Clear a filter, or add it as your own."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        } else {
            exerciseRows(state.shown) { exercise -> ExerciseRow(exercise, onClick = { detail = exercise }) }
        }
        item(key = "credit") {
            Text(
                ExerciseGuideIndex.CREDIT,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    detail?.let { selected ->
        ExerciseDetailSheet(
            exerciseId = selected.id,
            onDismiss = { detail = null },
            onEdit = { detail = null; form = FormTarget.Edit(selected) },
            onHideToggle = {
                if (selected.deletedAt != null) viewModel.restore(selected.id) else viewModel.hide(selected.id)
                detail = null
            },
        )
    }
    form?.let { target ->
        ExerciseFormSheet(
            existing = (target as? FormTarget.Edit)?.exercise,
            viewModel = viewModel,
            onDismiss = { if (!saving) form = null },
            saving = saving,
            onSave = { f ->
                if (!saving) {
                    saving = true
                    val e = (target as? FormTarget.Edit)?.exercise
                    val done = { saving = false; form = null }
                    if (e == null) viewModel.add(f, onFinished = done) else viewModel.update(e, f, onFinished = done)
                }
            },
        )
    }
}

private sealed interface FormTarget {
    data object New : FormTarget
    data class Edit(val exercise: ExerciseEntity) : FormTarget
}

/** Search box, muscle chips, equipment chips and the "hidden" switch. Shared with the picker. */
@Composable
fun ExerciseFilterBar(state: ExerciseBrowseState, viewModel: ExerciseLibraryViewModel, showHiddenSwitch: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val search = rememberSyncedText(state.query, viewModel::setQuery)
        OutlinedTextField(
            state = search.box,
            label = { Text("Search exercises") },
            lineLimits = TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth(),
        )
        Eyebrow("Muscle")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            ChoiceChip("All", selected = state.muscle == null, onClick = { viewModel.setMuscle(null) })
            Muscles.ALL.forEach { m ->
                ChoiceChip(Muscles.label(m), selected = state.muscle == m, onClick = { viewModel.setMuscle(if (state.muscle == m) null else m) })
            }
        }
        Eyebrow("Equipment")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            ChoiceChip("Any", selected = state.equipment == null, onClick = { viewModel.setEquipment(null) })
            (Equipment.ALL + state.equipmentOptions).distinct().forEach { e ->
                ChoiceChip(Equipment.label(e), selected = state.equipment == e, onClick = { viewModel.setEquipment(if (state.equipment == e) null else e) })
            }
        }
        if (showHiddenSwitch) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Show hidden exercises", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                IntakeSwitch(checked = state.showHidden, onCheckedChange = viewModel::setShowHidden)
            }
        }
    }
}

/**
 * The exercise list as lazy rows that together look like one outlined card. The catalog has a few hundred lifts, each
 * with a thumbnail, so they must not all be composed at once inside a single list item.
 */
fun androidx.compose.foundation.lazy.LazyListScope.exerciseRows(
    exercises: List<ExerciseEntity>,
    row: @Composable (ExerciseEntity) -> Unit,
) {
    items(count = exercises.size, key = { "exercise-${exercises[it].id}" }) { i ->
        val square = CornerSize(0.dp)
        val shape = IntakeShape.Card.copy(
            topStart = if (i == 0) IntakeShape.Card.topStart else square,
            topEnd = if (i == 0) IntakeShape.Card.topEnd else square,
            bottomStart = if (i == exercises.lastIndex) IntakeShape.Card.bottomStart else square,
            bottomEnd = if (i == exercises.lastIndex) IntakeShape.Card.bottomEnd else square,
        )
        Surface(color = MaterialTheme.colorScheme.surface, shape = shape, modifier = Modifier.fillMaxWidth()) {
            Column {
                if (i > 0) ListDivider()
                row(exercises[i])
            }
        }
    }
}

@Composable
fun ExerciseRow(exercise: ExerciseEntity, onClick: () -> Unit, trailing: String? = null, onInfo: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .dragSafeClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExerciseThumb(exercise.id, exercise.photoPath)
        Column(Modifier.weight(1f)) {
            Text(exercise.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = buildString {
                    append(Muscles.label(exercise.primaryMuscle))
                    Equipment.describe(exercise.equipment, exercise.isBodyweight).takeIf { it.isNotEmpty() }?.let { append(" · ").append(it) }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (ExerciseFilter.isCustom(exercise)) IntakeChip("Custom", tone = ChipTone.Lime)
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onInfo != null) {
            Box(Modifier.size(48.dp).dragSafeClickable(role = Role.Button, onClick = onInfo), contentAlignment = Alignment.Center) {
                Icon(IntakeIcons.Info, contentDescription = "About ${exercise.name}: photos, muscles and how to", modifier = Modifier.size(IconSize.Default))
            }
        }
    }
}

internal fun weightText(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else ((value * 10).roundToInt() / 10.0).toString()

