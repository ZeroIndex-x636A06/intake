@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.zeroindex.intake.ui.screens.cardio

import androidx.lifecycle.repeatOnLifecycle
import com.zeroindex.intake.ui.components.rememberIs24Hour
import com.zeroindex.intake.domain.time.ClockLabel
import com.zeroindex.intake.domain.text.NumberInput
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.db.entity.CardioSessionEntity
import com.zeroindex.intake.data.cardio.figures
import com.zeroindex.intake.domain.cardio.CardioFigures
import com.zeroindex.intake.domain.cardio.CardioFormat
import com.zeroindex.intake.domain.cardio.CardioStart
import com.zeroindex.intake.domain.cardio.CardioType
import com.zeroindex.intake.domain.cardio.DistanceUnit
import com.zeroindex.intake.ui.components.AccentButton
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.LineButton
import com.zeroindex.intake.ui.components.rememberAppDatePickerState
import com.zeroindex.intake.ui.theme.IntakeSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/**
 * Train > Log cardio. Three states of one screen:
 *  - new: pick the type and either start the timer or fill in what you did;
 *  - timer running: the elapsed time and Stop;
 *  - a saved record: the same form to edit, with Delete.
 * Distance and pace follow the length unit in Settings (km or miles).
 */
@Composable
fun CardioScreen(
    contentPadding: PaddingValues,
    onClose: () -> Unit,
    onTimerStarted: (cardioId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CardioViewModel = hiltViewModel(),
) {
    val ui by viewModel.state.collectAsStateWithLifecycle()
    if (!ui.loaded) return
    val row = ui.row
    val unit = DistanceUnit.from(ui.settings.lengthUnit)
    val running = row != null && row.endedAt == null
    var type by remember(row?.id) { mutableStateOf(if (row == null) CardioType.RUN else CardioType.fromStored(row.type)) }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = IntakeSpacing.ScreenGutter, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (running && row != null) {
            RunningTimer(row, onStop = viewModel::stopTimer, onDiscard = { viewModel.delete(onClose) })
        } else {
            Eyebrow("Type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CardioType.entries.forEach { t ->
                    IntakeChip(
                        t.label,
                        icon = cardioIcon(t),
                        tone = if (t == type) ChipTone.Ink else ChipTone.Neutral,
                        onClick = { type = t },
                    )
                }
            }
            if (row == null) {
                AccentButton(onClick = { viewModel.startTimer(type, onTimerStarted) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Start timer")
                }
                Text(
                    "Or fill in a session you already did:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            key(row?.id, row?.endedAt == null) {
                CardioForm(
                    row = row,
                    type = type,
                    unit = unit,
                    today = viewModel.today(),
                    nowMillis = viewModel.nowMillis(),
                    zone = viewModel.zone(),
                    onSave = { figures, notes -> viewModel.save(figures, notes, onClose) },
                    onDelete = { viewModel.delete(onClose) },
                )
            }
        }
    }
}

@Composable
private fun RunningTimer(row: CardioSessionEntity, onStop: () -> Unit, onDiscard: () -> Unit) {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val elapsed by produceState(0L, row.startedAt) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                value = ((System.currentTimeMillis() - row.startedAt) / 1000).coerceAtLeast(0)
                delay(1_000)
            }
        }
    }
    var confirm by remember { mutableStateOf(false) }
    Eyebrow(CardioType.fromStored(row.type).label + " in progress")
    Text(CardioFormat.clock(elapsed), style = MaterialTheme.typography.displayMedium)
    Text(
        "Started ${ClockLabel.fromMillis(row.startedAt, ZoneId.systemDefault(), rememberIs24Hour())}. " +
            "The timer keeps counting if you leave this screen.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    AccentButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Stop and review") }
    LineButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Discard") }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Discard this timer?") },
            text = { Text("Nothing is logged.") },
            confirmButton = { TextButton(onClick = { confirm = false }) { Text("Keep going") } },
            dismissButton = {
                TextButton(
                    onClick = { confirm = false; onDiscard() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Discard") }
            },
        )
    }
}

@Composable
private fun CardioForm(
    row: CardioSessionEntity?,
    type: CardioType,
    unit: DistanceUnit,
    today: LocalDate,
    nowMillis: Long,
    zone: ZoneId,
    onSave: (CardioFigures, String?) -> Unit,
    onDelete: () -> Unit,
) {
    val figures = remember(row?.id) { row?.figures() }
    // A finished timer opens at the time it ran for; a new entry opens at "now", which the person then moves back.
    val startZoned = remember(row?.id) { figures?.startedAt?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: CardioStart.defaultStart(nowMillis, zone) }
    var date by remember { mutableStateOf(startZoned.toLocalDate()) }
    val timeState = rememberTimePickerState(
        initialHour = startZoned.hour,
        initialMinute = startZoned.minute,
        is24Hour = LocalContext.current.let { c -> remember(c) { DateFormat.is24HourFormat(c) } },
    )
    val initialSec = figures?.durationSec ?: 0L
    var hours by remember { mutableStateOf(if (initialSec >= 3600) (initialSec / 3600).toString() else "") }
    var minutes by remember { mutableStateOf(if (initialSec > 0) ((initialSec % 3600) / 60).toString() else "") }
    var seconds by remember { mutableStateOf(if (initialSec % 60 > 0) (initialSec % 60).toString() else "") }
    var distance by remember { mutableStateOf(CardioFormat.distanceInput(figures?.distanceM, unit)) }
    var avgHr by remember { mutableStateOf(figures?.avgHeartRate?.toString().orEmpty()) }
    var maxHr by remember { mutableStateOf(figures?.maxHeartRate?.toString().orEmpty()) }
    var kcal by remember { mutableStateOf(figures?.activeKcal?.let { Math.round(it).toString() }.orEmpty()) }
    var elevation by remember { mutableStateOf(CardioFormat.elevationInput(figures?.elevationGainM, unit)) }
    var notes by remember { mutableStateOf(row?.notes.orEmpty()) }
    var pickingDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val durationSec = (hours.toLongOrNull() ?: 0) * 3600 + (minutes.toLongOrNull() ?: 0) * 60 + (seconds.toLongOrNull() ?: 0)
    val startMs = CardioStart.toMillis(date, timeState.hour, timeState.minute, zone)
    val distanceM = CardioFormat.parseDistance(distance, unit)
    val problem = when {
        durationSec <= 0 -> "Enter how long it took."
        CardioStart.endsInFuture(startMs, durationSec, nowMillis) -> "That would end in the future. Move the start earlier."
        distance.isNotBlank() && distanceM == null -> "The distance is not a number."
        else -> null
    }

    Row(Modifier.fillMaxWidth()) {
        LineButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Date: " + com.zeroindex.intake.domain.time.DateText.mediumWithWeekday(date))
        }
    }
    com.zeroindex.intake.ui.components.TimeField(timeState, "Start time")

    Text("Time taken", style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(hours, { hours = NumberInput.integer(hours, it, 2) }, "Hours", Modifier.weight(1f))
        NumberField(minutes, { minutes = NumberInput.integer(minutes, it, 3) }, "Minutes", Modifier.weight(1f))
        NumberField(seconds, { seconds = NumberInput.integer(seconds, it, 2) }, "Seconds", Modifier.weight(1f))
    }

    OutlinedTextField(
        value = distance,
        onValueChange = { distance = NumberInput.decimal(distance, it, 7) },
        label = { Text("Distance (${unit.label}), optional") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
    CardioFormat.paceOrSpeed(type, distanceM, durationSec, unit)?.let {
        Text("Pace: $it", style = MaterialTheme.typography.titleMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(avgHr, { avgHr = NumberInput.integer(avgHr, it, 3) }, "Avg heart rate", Modifier.weight(1f))
        NumberField(maxHr, { maxHr = NumberInput.integer(maxHr, it, 3) }, "Max heart rate", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(kcal, { kcal = NumberInput.integer(kcal, it, 5) }, "Active kcal", Modifier.weight(1f))
        NumberField(elevation, { elevation = NumberInput.integer(elevation, it, 5) }, "Climb (${if (unit == DistanceUnit.MILES) "ft" else "m"})", Modifier.weight(1f))
    }
    OutlinedTextField(
        value = notes,
        onValueChange = { notes = it.take(2000) },
        label = { Text("Notes") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    if (row?.healthConnectId != null) {
        Text(
            "Linked to Health Connect" + (row.dataOrigin?.let { " ($it)" } ?: "") +
                ". Figures you change here are kept; blank ones fill in from Health Connect.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    AccentButton(
        onClick = {
            onSave(
                CardioFigures(
                    type = type,
                    startedAt = startMs,
                    durationSec = durationSec,
                    distanceM = distanceM,
                    avgHeartRate = avgHr.toIntOrNull()?.takeIf { it > 0 },
                    maxHeartRate = maxHr.toIntOrNull()?.takeIf { it > 0 },
                    activeKcal = kcal.toDoubleOrNull()?.takeIf { it > 0 },
                    elevationGainM = CardioFormat.parseElevation(elevation, unit),
                ),
                notes,
            )
        },
        enabled = problem == null,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (row == null) "Save session" else "Save changes") }
    if (row != null) {
        LineButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete") }
    }

    if (pickingDate) {
        val utc = ZoneId.of("UTC")
        val state = rememberAppDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(utc).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(utc).toLocalDate().isAfter(today)
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(utc).toLocalDate() }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this session?") },
            text = { Text("It is hidden from your log. If it came from Health Connect it is not brought back.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
