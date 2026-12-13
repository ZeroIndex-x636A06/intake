@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zeroindex.intake.ui.screens.videos

import com.zeroindex.intake.domain.text.NumberInput
import androidx.compose.foundation.layout.size
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.components.IntakeSwitch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.isImeVisible
import kotlinx.coroutines.launch
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.domain.videos.DraftItem
import com.zeroindex.intake.domain.videos.DraftKind
import com.zeroindex.intake.domain.videos.DraftSource
import com.zeroindex.intake.domain.videos.YoutubeIds
import com.zeroindex.intake.ui.components.AiWaitCard
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.ErrorState
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.SandNote
import com.zeroindex.intake.ui.components.Tag
import com.zeroindex.intake.ui.screens.train.ExercisePickerSheet
import com.zeroindex.intake.ui.theme.IntakeShape

/**
 * Make this a workout (IA v5 7c). Review what was read from the video, edit anything, then save it as a My workout (and
 * start it, if you like). Nothing is saved until Save.
 */
@Composable
fun MakeWorkoutScreen(
    contentPadding: PaddingValues,
    onSaved: (programId: String, sessionId: String?) -> Unit,
    onAddByHand: (programId: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenVideoSettings: () -> Unit = {},
    onOpenEquipment: () -> Unit = {},
    viewModel: MakeWorkoutViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pickingFor by remember { mutableStateOf<Int?>(null) }
    // Cards whose Reps box holds a decimal-looking text: nothing can be saved while one does.
    val badReps = remember { androidx.compose.runtime.mutableStateMapOf<Int, Boolean>() }

    if (state.loading) {
        Box(modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    // The keyboard lifts the whole screen, the pinned bar with it, so the list is what is left above both. (The padding used to
    // sit on the list alone: the bar stayed under the keyboard's top edge and the list lost the keyboard's height as well, which
    // left no room for the field being typed in, Q13-8.)
    val imeOpen = androidx.compose.foundation.layout.WindowInsets.isImeVisible
    Column(modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding()).imePadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(state.meta?.title.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 2)
                    Text(
                        when (state.source) {
                            DraftSource.NOTHING -> "No chapters or exercise lines found."
                            else -> state.source.label + ". Check each row, change what is wrong, and turn off what is not an exercise."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(key = "equipment") {
                EquipmentCard(
                    equipmentSet = state.equipmentSet,
                    ownedCount = state.ownedItems.size,
                    flagged = state.flaggedCount,
                    onOpen = onOpenEquipment,
                )
            }
            state.error?.let { message ->
                item(key = "error") { ErrorState(body = message) }
            }
            if (!state.hasDescription && state.source == DraftSource.NOTHING) {
                item(key = "no-description") {
                    SandNote("This video was opened from a pasted link without a key, so only its title is known. Add the exercises by hand, or ask AI below.")
                }
            }

            if (state.items.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "Nothing to review yet",
                        body = "Build the list by hand, or ask AI to suggest one from the video's text.",
                    )
                }
            }
            items(state.items, key = { "draft-${it.key}" }) { item ->
                DraftCard(
                    item = item,
                    canUp = state.items.firstOrNull()?.key != item.key,
                    canDown = state.items.lastOrNull()?.key != item.key,
                    equipmentNote = state.equipmentNote(item),
                    swapName = if (state.equipmentNote(item) != null) viewModel.bestSwap(item)?.candidate?.name else null,
                    onSwapToOwned = { viewModel.swapToOwned(item.key) },
                    onKeepWithoutEquipment = { viewModel.keepWithoutEquipment(item.key) },
                    onChange = { change -> viewModel.edit(item.key, change) },
                    onRename = { viewModel.rename(item.key, it) },
                    onPick = { pickingFor = item.key },
                    onMove = { viewModel.move(item.key, it) },
                    onRemove = { viewModel.remove(item.key) },
                    onRepsInvalid = { bad -> if (bad) badReps[item.key] = true else badReps.remove(item.key) },
                )
            }
            item(key = "add") {
                OutlinedButton(onClick = viewModel::addBlank, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(IntakeIcons.Plus, contentDescription = null, modifier = Modifier.size(IconSize.Default))
                    Text("  Add an exercise")
                }
            }
            item(key = "transcript") {
                IntakeCard {
                    Text("Transcript", style = MaterialTheme.typography.titleMedium)
                    val t = state.transcript
                    when {
                        t != null -> Text(
                            when {
                                t.language == "pasted" -> "Using the transcript you pasted (${t.segments.size} lines with times)."
                                t.auto -> "Using this video's automatic captions (${t.language}, ${t.segments.size} lines). Automatic captions can mishear exercise names, so check each row."
                                else -> "Using this video's captions (${t.language}, ${t.segments.size} lines)."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        state.directOn -> {
                            Text(
                                "Reads what the video says: Intake gets the captions from YouTube, finds the exercises, " +
                                    "the sets, reps and times said, and when each one starts. The captions stay on this phone. Nothing goes to AI unless you tap Improve with AI below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                            )
                            if (state.transcriptBusy) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                    Text("Getting the captions. This can take a little while.", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                OutlinedButton(onClick = viewModel::getTranscript, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text("Get transcript")
                                }
                            }
                        }
                        else -> {
                            Text(
                                "Turn on direct playback in Settings to fetch transcripts automatically. Until then, paste the transcript below.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            TextButton(onClick = onOpenVideoSettings, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open Settings > Videos") }
                        }
                    }
                    state.transcriptNote?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item(key = "paste") {
                var pasted by remember { mutableStateOf("") }
                val pasteVisible = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
                val pasteScope = androidx.compose.runtime.rememberCoroutineScope()
                IntakeCard {
                    Text("What is in the video itself", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Intake cannot watch a video. YouTube gives apps only the title and description, so exercises that are " +
                            "only spoken or shown are not seen. To bring them in: open the video in YouTube, tap the description, " +
                            "then \"Show transcript\", copy it and paste it here (the times are kept). A typed list works too, one exercise a line.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                    )
                    OutlinedTextField(
                        value = pasted,
                        onValueChange = { pasted = it },
                        label = { Text("Transcript or exercise list") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(pasteVisible)
                            .onFocusEvent { f ->
                                // Once the keyboard has opened and the list has shrunk, bring the box into view.
                                if (f.isFocused) pasteScope.launch { kotlinx.coroutines.delay(350); pasteVisible.bringIntoView() }
                            },
                    )
                    OutlinedButton(
                        onClick = { viewModel.usePastedText(pasted) },
                        enabled = pasted.isNotBlank(),
                        shape = IntakeShape.Button,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp),
                    ) { Text("Read this text") }
                    state.pastedFound?.let { found ->
                        Text(
                            when {
                                found == 0 && state.aiAvailable -> "No exercise lines found in it. \"Improve with AI\" below can read it instead."
                                found == 0 -> "No exercise lines found in it. Lines like \"Squats 3 x 12\" or \"2:30 Lunges\" are what it looks for."
                                found == 1 -> "Found 1 exercise. Check it above."
                                else -> "Found $found exercises. Check them above."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }

            if (state.aiAvailable) {
                item(key = "ai") {
                    IntakeCard {
                        Text("Improve with AI", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Optional. Sends this video's title, chapters, description, and the transcript with its times if you fetched or pasted one (nothing else, trimmed to a budget) to your AI model, and shows the answer here for you to check. It counts towards your AI budget.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                        )
                        if (state.aiBusy) {
                            AiWaitCard(message = "Reading the video's text", startedAtMillis = state.aiStartedAt, onCancel = viewModel::cancelAi)
                        } else {
                            OutlinedButton(onClick = viewModel::improveWithAi, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Icon(IntakeIcons.Sparkle, contentDescription = null, modifier = Modifier.size(IconSize.Default))
                                Text("  Improve with AI")
                            }
                        }
                        state.aiError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
                    }
                }
            } else if (state.items.isEmpty()) {
                item(key = "ai-off") {
                    Text(
                        "AI help is off. You can turn it on in Settings > AI, or add the exercises by hand.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (state.items.isEmpty()) {
                item(key = "by-hand") {
                    TextButton(onClick = { viewModel.addByHand(onAddByHand) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Open the builder with an empty workout")
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
            Column(
                // Keeps the buttons clear of the system navigation bar.
                // With the keyboard open its inset already covers the navigation bar.
                Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp + if (imeOpen) 0.dp else contentPadding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedTextField(
                    value = state.name,
                    onValueChange = viewModel::setName,
                    label = { Text("Workout name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Only the name stays while the keyboard is open, so the list above has room (Q13-8).
                if (!imeOpen) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.save(false, onSaved) },
                        enabled = state.includedCount > 0 && !state.saving && state.name.isNotBlank() && badReps.isEmpty(),
                        shape = IntakeShape.Button,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Text("Save workout") }
                    Button(
                        onClick = { viewModel.save(true, onSaved) },
                        enabled = state.includedCount > 0 && !state.saving && state.name.isNotBlank() && !state.workoutRunning && badReps.isEmpty(),
                        shape = IntakeShape.Button,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Text("Save and start") }
                }
                if (imeOpen) {
                    // nothing: see above
                } else if (state.workoutRunning) {
                    Text(
                        "A workout is already running, so it cannot be started now. Save it and start it after.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (state.includedCount == 0) {
                    Text("Turn on at least one exercise to save.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    pickingFor?.let { key ->
        ExercisePickerSheet(
            title = "Use which exercise?",
            onPick = { id -> viewModel.pickExercise(key, id); pickingFor = null },
            onDismiss = { pickingFor = null },
        )
    }
}

@Composable
private fun DraftCard(
    item: DraftItem,
    canUp: Boolean,
    canDown: Boolean,
    equipmentNote: String?,
    swapName: String?,
    onSwapToOwned: () -> Unit,
    onKeepWithoutEquipment: () -> Unit,
    onChange: ((DraftItem) -> DraftItem) -> Unit,
    onRename: (String) -> Unit,
    onPick: () -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onRepsInvalid: (Boolean) -> Unit = {},
) {
    val timed = item.seconds != null
    IntakeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tag(item.kind.label)
            Spacer(Modifier.weight(1f))
            Text(if (item.include) "Include" else "Left out", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.padding(start = 8.dp))
            IntakeSwitch(checked = item.include, onCheckedChange = { on -> onChange { it.copy(include = on) } })
        }
        if (item.kind == DraftKind.MATCHED) {
            Text(item.exerciseName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
        } else {
            OutlinedTextField(
                value = item.exerciseName,
                onValueChange = onRename,
                label = { Text("Exercise name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        item.swappedFrom?.let { from ->
            Text("Swapped in for $from, which needs equipment you do not have.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (item.keepWithoutEquipment && item.include && item.kind == DraftKind.MATCHED) {
            Text("Kept as the video has it. Check you can do it with what you have.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (equipmentNote != null && item.include) {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(equipmentNote, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                if (swapName == null) {
                    Text("Nothing you own works the same muscles in the library.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (swapName != null) {
                        Button(onClick = onSwapToOwned, shape = IntakeShape.Button, modifier = Modifier.heightIn(min = 48.dp)) { Text("Swap to $swapName", maxLines = 2) }
                    }
                    TextButton(onClick = onKeepWithoutEquipment, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep it") }
                    TextButton(onClick = onPick, modifier = Modifier.heightIn(min = 48.dp)) { Text("Pick another") }
                }
            }
        }
        if (item.text.isNotBlank() && !item.text.equals(item.exerciseName, ignoreCase = true)) {
            Text("From: \"${item.text.take(80)}\"", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val notes = listOfNotNull(
            item.startSec?.let { "At ${YoutubeIds.clock(it)} in the video" },
            "Each side".takeIf { item.eachSide },
            "As many reps as you can".takeIf { item.amrap },
        )
        if (notes.isNotEmpty()) {
            Text(notes.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(Modifier.weight(1f), "Sets", item.sets.toString()) { v -> v.toIntOrNull()?.let { n -> onChange { it.copy(sets = n.coerceIn(1, 20)) } } }
            if (timed) {
                NumberField(Modifier.weight(1f), "Seconds", item.seconds.toString()) { v -> v.toIntOrNull()?.let { n -> onChange { it.copy(seconds = n.coerceIn(5, 3600)) } } }
            } else {
                NumberField(Modifier.weight(1f), "Reps", item.reps.toString(), onInvalid = onRepsInvalid) { v -> v.toIntOrNull()?.let { n -> onChange { it.copy(reps = n.coerceIn(1, 100)) } } }
            }
            NumberField(Modifier.weight(1f), "Rest (s)", item.restSec.toString()) { v -> v.toIntOrNull()?.let { n -> onChange { it.copy(restSec = n.coerceIn(0, 600)) } } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onPick, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (item.kind == DraftKind.MATCHED) "Use another" else "Pick from library") }
            TextButton(
                onClick = { onChange { it.copy(seconds = if (timed) null else 30, reps = if (timed) VideoDefaults.REPS else 1) } },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (timed) "Count reps" else "Timed") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { onMove(-1) }, enabled = canUp) { Icon(IntakeIcons.ChevronUp, contentDescription = "Move up", modifier = Modifier.size(IconSize.Default)) }
            IconButton(onClick = { onMove(1) }, enabled = canDown) { Icon(IntakeIcons.ChevronDown, contentDescription = "Move down", modifier = Modifier.size(IconSize.Default)) }
            IconButton(onClick = onRemove) { Icon(IntakeIcons.Close, contentDescription = "Remove this row", modifier = Modifier.size(IconSize.Default)) }
        }
    }
}

/** My equipment on this screen: a prompt until the list has been set, then what is ticked and how many rows it flags. */
@Composable
private fun EquipmentCard(equipmentSet: Boolean, ownedCount: Int, flagged: Int, onOpen: () -> Unit) {
    IntakeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("My equipment", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !equipmentSet -> "You have not said what equipment you have, so nothing is checked. Set it and exercises you cannot do are flagged here."
                        flagged == 0 -> "$ownedCount ${if (ownedCount == 1) "item" else "items"} ticked. Every exercise below works with what you have."
                        flagged == 1 -> "$ownedCount items ticked. 1 exercise needs equipment you do not have."
                        else -> "$ownedCount items ticked. $flagged exercises need equipment you do not have."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (equipmentSet) "Change" else "Set it") }
        }
    }
}

private object VideoDefaults { const val REPS = 10 }

@Composable
private fun NumberField(modifier: Modifier, label: String, value: String, onInvalid: (Boolean) -> Unit = {}, onValue: (String) -> Unit) {
    // Keeps what is typed (even an empty box) while the number is only applied when it reads as one.
    var text by remember(value) { mutableStateOf(value) }
    val isReps = label == "Reps"
    val separatorRefused = isReps && NumberInput.wholeError(text)
    androidx.compose.runtime.LaunchedEffect(separatorRefused) { onInvalid(separatorRefused) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onInvalid(false) } }
    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = if (isReps) NumberInput.wholeEdit(text, raw, 4) else NumberInput.integer(text, raw, 4)
            onValue(text)
        },
        isError = separatorRefused,
        supportingText = if (separatorRefused) ({ Text(NumberInput.WHOLE_REPS_HINT, maxLines = 1) }) else null,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
