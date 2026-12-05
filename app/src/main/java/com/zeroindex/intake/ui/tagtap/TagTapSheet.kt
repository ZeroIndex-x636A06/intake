@file:OptIn(ExperimentalMaterial3Api::class)

package com.zeroindex.intake.ui.tagtap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.heading
import com.zeroindex.intake.ui.components.DangerButton
import com.zeroindex.intake.ui.theme.IconSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zeroindex.intake.domain.model.MealSlot
import com.zeroindex.intake.domain.nfc.MacroTotal
import com.zeroindex.intake.domain.nfc.TapPrompt
import com.zeroindex.intake.domain.nfc.TapPromptRules
import com.zeroindex.intake.domain.template.TemplateLogMessage
import com.zeroindex.intake.ui.components.ChoiceChip
import com.zeroindex.intake.ui.components.IconTile
import com.zeroindex.intake.ui.components.IconTileStyle
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.intake

/**
 * The prompt a tapped meal tag raises, styled like the write sheet: a soft hero block (the meal's placeholder tile;
 * meal templates have no photo), the name, calories and macros, the first few foods, the meal chips and a Log button.
 * It scrolls, so it still fits at large text, and it is a separate window above the floating tab bar.
 */
@Composable
fun TagTapSheet(
    prompt: TapPrompt,
    onPickSlot: (MealSlot) -> Unit,
    onLog: (confirmed: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // The stock drag handle carries a "Drag handle" tooltip that stuck on screen (QA 21); the plain grabber has none.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { com.zeroindex.intake.ui.allergen.SheetGrabber() },
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(IntakeSpacing.ScreenGutter).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (prompt) {
                is TapPrompt.Loading -> {
                    Hero(loading = true)
                    Text("Looking up your meal", style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
                }
                is TapPrompt.Broken -> {
                    Hero(loading = false)
                    Text("Meal tag not found", style = MaterialTheme.typography.headlineSmall)
                    Text(prompt.message, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("OK") }
                }
                is TapPrompt.Meal -> MealContent(prompt, onPickSlot, onLog, onDismiss)
            }
        }
    }
}

@Composable
private fun Hero(loading: Boolean) {
    Surface(
        color = MaterialTheme.intake.soft,
        shape = IntakeShape.InnerCard,
        modifier = Modifier.fillMaxWidth().heightIn(min = 125.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            IconTile(IntakeIcons.Bowl, style = IconTileStyle.Ink)
            if (loading) CircularProgressIndicator(Modifier.size(64.dp), strokeWidth = 2.dp)
        }
    }
}

@Composable
private fun ColumnScope.MealContent(p: TapPrompt.Meal, onPickSlot: (MealSlot) -> Unit, onLog: (Boolean) -> Unit, onDismiss: () -> Unit) {
    var confirming by remember(p.templateId, p.conflicts) { mutableStateOf(false) }
    Hero(loading = false)
    Text("Log ${p.name}?", style = MaterialTheme.typography.headlineSmall)
    // The conflict comes first, before the figures and before any Log button, in the error colours, with words as well
    // as colour. It names the allergen and the foods.
    if (p.hasConflict) ConflictBanner(p)
    p.message?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
    Text(
        "${p.kcal} kcal",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { contentDescription = "${p.kcal} kilocalories" },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Macro("Protein", p.protein, Modifier.weight(1f))
        Macro("Carbs", p.carbs, Modifier.weight(1f))
        Macro("Fat", p.fat, Modifier.weight(1f))
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        p.items.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        TapPromptRules.moreText(p.moreCount)?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // A label check is not a conflict (nothing to confirm), but it is said before Log, not only after (Q24-5).
    p.labelNote?.let {
        Surface(color = MaterialTheme.intake.warnBg, shape = IntakeShape.InnerCard, modifier = Modifier.fillMaxWidth()) {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.intake.warn, modifier = Modifier.padding(12.dp))
        }
    }
    Text("Log to", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // A FlowRow wraps the chips onto a second line rather than cutting the last one off at the edge.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER, MealSlot.SNACK).forEach { slot ->
            ChoiceChip(TemplateLogMessage.slotLabel(slot), p.slot == slot, { onPickSlot(slot) })
        }
    }
    if (!p.hasConflict) {
        // Always enabled (a second press while the log runs is ignored by the holder, not by a disabled button).
        Button(onClick = { onLog(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (p.logging) "Logging..." else "Log")
        }
        TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
    } else {
        // Same as the standard warning sheet: the safe choice is the primary button, the danger button asks once more.
        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Don't log it") }
        DangerButton(onClick = { confirming = true }, enabled = !p.logging, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (p.logging) "Logging..." else "Log anyway")
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Log ${p.name} anyway?") },
            text = { Text(TapPromptRules.confirmText(p.name, p.conflicts)) },
            confirmButton = {
                TextButton(onClick = { confirming = false; onLog(true) }) {
                    Text("Log it anyway", color = MaterialTheme.intake.bad)
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Don't log it") } },
        )
    }
}

/** An error-coloured banner: the allergen in the headline, the foods under it. Words as well as colour. */
@Composable
private fun ConflictBanner(p: TapPrompt.Meal) {
    val hard = p.blocked
    val tone = if (hard) MaterialTheme.intake.bad else MaterialTheme.intake.warn
    val bg = if (hard) MaterialTheme.intake.badBg else MaterialTheme.intake.warnBg
    Surface(color = bg, contentColor = tone, shape = IntakeShape.Tile, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
            Icon(IntakeIcons.ShieldAlert, contentDescription = null, modifier = Modifier.size(IconSize.Default))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    TapPromptRules.bannerTitle(p.conflicts),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(TapPromptRules.bannerBody(p.conflicts), style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (hard) "Not logged yet. Choose below." else "Not logged yet. This is a possible match, not a confirmed one.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun Macro(label: String, total: MacroTotal, modifier: Modifier) {
    Surface(color = MaterialTheme.intake.soft, shape = IntakeShape.InnerCard, modifier = modifier) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(total.text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
