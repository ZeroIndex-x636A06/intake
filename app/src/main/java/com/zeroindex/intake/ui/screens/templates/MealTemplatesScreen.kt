@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.screens.templates

import com.zeroindex.intake.ui.components.IconCircleButton
import com.zeroindex.intake.ui.components.IconCircleStyle
import com.zeroindex.intake.ui.components.IconTile
import com.zeroindex.intake.ui.components.IconTileStyle
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.theme.intake
import com.zeroindex.intake.domain.time.DateText
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.nfc.NfcAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.ErrorState
import com.zeroindex.intake.ui.components.SectionLine
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.repository.TemplateSummary
import com.zeroindex.intake.nfc.TagWriteResult
import com.zeroindex.intake.ui.screens.today.SlotPickerSheet
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun MealTemplatesScreen(
    contentPadding: PaddingValues,
    /** Opens the editor for a new template. Needs no meal plan. */
    onNew: () -> Unit,
    onEdit: (templateId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MealTemplatesViewModel = hiltViewModel(),
) {
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val verdicts by viewModel.verdicts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val nfc = remember { NfcAdapter.getDefaultAdapter(context) }
    var logging by remember { mutableStateOf<TemplateSummary?>(null) }
    var deleting by remember { mutableStateOf<TemplateSummary?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = IntakeSpacing.ScreenGutter,
            end = IntakeSpacing.ScreenGutter,
        ),
        verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
    ) {
        // The top bar already says "Meal templates"; this line says what the screen is for, with no second heading.
        item(key = "head") {
            // The top bar already says "Meal templates": the page does not repeat it a second and third time.
            Text(
                "Meals you eat often, saved so one tap logs them. Make one here, or save a meal you logged on Today. No meal plan needed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item(key = "new") {
            Button(
                onClick = onNew,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("New meal template") }
        }
        item(key = "list-head") { SectionLine("Saved", note = "${templates.size} saved") }
        if (templates.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    title = "No meal templates yet",
                    body = "Tap \"New meal template\" to build one from foods and recipes. Or, on Today, log a meal once, then choose \"Save as meal template\" on it.",
                )
            }
        } else {
            items(items = templates, key = { "t-${it.template.id}" }) { t ->
                TemplateRow(
                    t = t,
                    allergen = verdicts[t.template.id],
                    written = t.template.nfcWrittenAt?.let { DateText.medium(it) },
                    canWrite = nfc != null,
                    onLog = { logging = t },
                    onWrite = { viewModel.startWrite(t) },
                    onEdit = { onEdit(t.template.id) },
                    onDelete = { deleting = t },
                )
            }
        }
    }

    logging?.let { t ->
        SlotPickerSheet(
            title = "Log ${t.template.name} to",
            onDismiss = { logging = null },
            onPick = { slot -> viewModel.logNow(t, slot); logging = null },
            // A template is food: Drinks is not a slot to log it to (Q5a-9).
            slots = com.zeroindex.intake.domain.model.MealSlot.MEALS,
        )
    }
    state.pending?.let { p ->
        com.zeroindex.intake.ui.allergen.AllergenWarningSheet(
            onFindSwap = com.zeroindex.intake.ui.allergen.rememberFindSwap(),
            foodName = p.summary.template.name,
            scan = p.check.scan,
            ingredientText = p.check.allFoods.joinToString(", "),
            onDismiss = viewModel::dismissPending,
            onLogAnyway = viewModel::confirmPending,
        )
    }
    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this meal template?") },
            text = { Text("\"${t.template.name}\" leaves your list. Meals you already logged from it stay logged. A tag written for it stops logging anything.") },
            confirmButton = { TextButton(onClick = { viewModel.delete(t); deleting = null }) { Text("Delete", color = MaterialTheme.intake.bad) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep it") } },
        )
    }
    state.writingFor?.let { t -> WriteSheet(t, state.write, nfc, viewModel) }
}

@Composable
private fun TemplateRow(
    t: TemplateSummary,
    allergen: com.zeroindex.intake.ui.addfood.RowAllergen?,
    written: String?,
    canWrite: Boolean,
    onLog: () -> Unit,
    onWrite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    IntakeCard(
        modifier = Modifier.clickable(onClickLabel = "Log ${t.template.name} now", onClick = onLog),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = IntakeSpacing.CardPad, top = 12.dp, bottom = 12.dp, end = 8.dp),
    ) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(IntakeIcons.Bowl, style = if (written != null) IconTileStyle.Ink else IconTileStyle.Soft)
        Spacer(Modifier.width(IntakeSpacing.IconGap))
        Column(Modifier.weight(1f)) {
            Text(t.template.name, style = MaterialTheme.typography.titleSmall)
            Text(
                "${t.totals.kcal.safeRound()} kcal · ${t.totals.proteinText} · " +
                    (written?.let { "NFC tag written $it" } ?: "No NFC tag"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // The verdict is shown before the one-tap log, from the local engine over every food in the template.
            allergen?.let { Box(Modifier.padding(top = 4.dp)) { com.zeroindex.intake.ui.addfood.RowAllergenChip(it) } }
        }
        Box {
            IconCircleButton(IntakeIcons.More, "More for ${t.template.name}", onClick = { menu = true }, style = IconCircleStyle.Soft)
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Log now") }, onClick = { menu = false; onLog() })
                DropdownMenuItem(text = { Text("Edit") }, onClick = { menu = false; onEdit() })
                if (canWrite) {
                    DropdownMenuItem(
                        text = { Text(if (written != null) "Write to another NFC tag" else "Write to an NFC tag (optional)") },
                        onClick = { menu = false; onWrite() },
                    )
                }
                DropdownMenuItem(text = { Text("Delete template") }, onClick = { menu = false; onDelete() })
            }
        }
    }
    }
}

@Composable
private fun WriteSheet(t: TemplateSummary, write: WriteState, nfc: NfcAdapter?, viewModel: MealTemplatesViewModel) {
    val activity = LocalContext.current.findActivity()
    // Reader mode while the sheet is open: tags go to the writer, not to
    // the normal dispatch that would log the meal.
    // Once the tag is written the sheet lets go of reader mode: the next tap of that tag is a normal tap, which
    // opens the log prompt, instead of being swallowed by the writer.
    val writing = !(write is WriteState.Done && write.result is TagWriteResult.Written)
    DisposableEffect(activity, nfc, writing) {
        if (writing && activity != null && nfc != null) {
            nfc.enableReaderMode(
                activity,
                { tag -> viewModel.onTag(tag, activity.packageName) },
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
                    NfcAdapter.FLAG_READER_NFC_V,
                null,
            )
        }
        onDispose { if (writing && activity != null && nfc != null) nfc.disableReaderMode(activity) }
    }
    ModalBottomSheet(onDismissRequest = viewModel::stopWrite, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(IntakeSpacing.ScreenGutter).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Write “${t.template.name}”", style = MaterialTheme.typography.headlineSmall)
            Surface(
                color = MaterialTheme.intake.soft,
                shape = IntakeShape.InnerCard,
                modifier = Modifier.fillMaxWidth().heightIn(min = 125.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(95.dp)
                            .border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (write == WriteState.Waiting && nfc?.isEnabled != false) {
                            CircularProgressIndicator(Modifier.size(95.dp), strokeWidth = 2.dp)
                        }
                        Icon(IntakeIcons.Signal, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            when (write) {
                WriteState.Waiting -> {
                    Text(
                        "Hold the back of your phone near a writable NFC tag.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "A brand-new card is set up for NFC the first time it is written, and that setup can't be undone. The meal link itself can be rewritten any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (nfc?.isEnabled == false) {
                        ErrorState(body = "NFC is switched off in system settings. Turn it on, then hold the tag near the phone.")
                    }
                }
                is WriteState.Confirm -> {
                    Text(write.message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                    Button(
                        onClick = viewModel::confirmOverwrite,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text("Overwrite") }
                    TextButton(onClick = viewModel::cancelOverwrite) { Text("Cancel") }
                }
                is WriteState.Armed -> {
                    Text(
                        "Hold the same card against the phone again to write “${t.template.name}”.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = viewModel::cancelOverwrite) { Text("Cancel") }
                }
                is WriteState.AlreadyHas -> {
                    IntakeChip(write.message, tone = ChipTone.Ok)
                }
                is WriteState.Done -> {
                    when (val r = write.result) {
                        is TagWriteResult.Written -> IntakeChip("Tag written · tapping it now logs ${t.template.name}", tone = ChipTone.Ok)
                        TagWriteResult.ReadOnly -> ErrorState(title = "Couldn't write", body = "This tag is read-only. Use a blank, writable tag such as an NTAG213 sticker.")
                        is TagWriteResult.TooSmall -> ErrorState(title = "Couldn't write", body = "This tag holds ${r.available} bytes and this needs ${r.needed}. Try a larger NFC tag.")
                        is TagWriteResult.Unsupported -> ErrorState(title = "Couldn't write", body = r.detail)
                        is TagWriteResult.Failed -> ErrorState(title = "Couldn't write", body = "${r.reason} Try again or use a different tag.")
                    }
                    if (write.result !is TagWriteResult.Written) {
                        Button(
                            onClick = { viewModel.startWrite(t) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) { Text("Start writing again") }
                    }
                }
            }
            TextButton(onClick = viewModel::stopWrite) { Text("Close") }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** A food with a missing or broken energy value must not take the whole screen down: NaN rounds to 0. */
private fun Double.safeRound(): Int = if (isFinite()) roundToInt() else 0
