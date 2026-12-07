@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * A time of day shown as a tappable row. Tapping opens a dial picker. Nothing here is a text field, so nothing can take
 * focus or raise the keyboard when the form opens. (Material 3 `TimeInput` focuses its hour box on first composition,
 * which is why it is not used in forms.) The dial's own keyboard toggle is the person's choice and still works.
 */
@Composable
fun TimeField(
    state: TimePickerState,
    label: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24 = remember(context) { android.text.format.DateFormat.is24HourFormat(context) }
    var picking by remember { mutableStateOf(false) }
    val shown = LocalTime.of(state.hour, state.minute)
        .format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a"))
    LineButton(
        onClick = { picking = true },
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text("$label: $shown") }
    if (picking) {
        val draft = rememberTimePickerState(initialHour = state.hour, initialMinute = state.minute, is24Hour = is24)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(label) },
            text = { TimePicker(state = draft) },
            confirmButton = {
                TextButton(onClick = {
                    state.hour = draft.hour
                    state.minute = draft.minute
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        )
    }
}
