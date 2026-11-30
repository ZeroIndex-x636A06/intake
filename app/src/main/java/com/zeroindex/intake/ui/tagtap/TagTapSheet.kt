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
import androidx.compose.material3.Button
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
    onLog: (TapPrompt.Meal) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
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
private fun ColumnScope.MealContent(p: TapPrompt.Meal, onPickSlot: (MealSlot) -> Unit, onLog: (TapPrompt.Meal) -> Unit, onDismiss: () -> Unit) {
    Hero(loading = false)
    Text("Log ${p.name}?", style = MaterialTheme.typography.headlineSmall)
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
    // Never hidden: the warning shows before the person logs, as the old prompt did. Logging still re-checks every food.
    if (p.warn.isNotEmpty()) {
        Text(
            "Check before you log: ${p.warn.joinToString()} may contain something you avoid.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Text("Log to", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // A FlowRow wraps the chips onto a second line rather than cutting the last one off at the edge.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER, MealSlot.SNACK).forEach { slot ->
            ChoiceChip(TemplateLogMessage.slotLabel(slot), p.slot == slot, { onPickSlot(slot) })
        }
    }
    Button(onClick = { onLog(p) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Log") }
    TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Cancel") }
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
