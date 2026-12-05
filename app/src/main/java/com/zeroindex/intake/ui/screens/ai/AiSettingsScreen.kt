@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.zeroindex.intake.ui.screens.ai

import com.zeroindex.intake.ui.components.scrollIntoViewOnFocus
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.ErrorState
import com.zeroindex.intake.ui.components.LabeledField
import com.zeroindex.intake.ui.components.PillTone
import com.zeroindex.intake.ui.components.PrivacyTag
import com.zeroindex.intake.ui.components.StatusPill
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import com.zeroindex.intake.ui.components.sheetListScrollGuard
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.ai.AiPrivacy
import com.zeroindex.intake.domain.ai.AiTask
import com.zeroindex.intake.domain.ai.RankedModel
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.components.SectionLine
import com.zeroindex.intake.ui.components.SettingRow
import com.zeroindex.intake.ui.components.SubHead
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import com.zeroindex.intake.domain.ai.AiFeature
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.theme.IconSize
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.intake
import java.time.Duration

/**
 * The top of Settings > AI (optional): where the OpenRouter key stands and what AI does here, then the features that run
 * only when you tap. Both parts are read from what exists (the key state, [AiFeature]); nothing is added.
 */
@Composable
fun AiStatusHeader(blurb: String, onAddKey: () -> Unit, modifier: Modifier = Modifier, viewModel: AiSettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val c = MaterialTheme.intake
    val title = when {
        state.keyCheck is KeyCheck.Failed -> "Not connected"
        state.keyCheck is KeyCheck.Ok -> "Connected"
        state.hasKey -> "Key saved · not tested"
        else -> "No key · AI off"
    }
    Column(modifier.padding(bottom = IntakeSpacing.StackGap), verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap)) {
        IntakeCard(color = c.aiBg, contentColor = c.ai) {
            Row(verticalAlignment = Alignment.Top) {
                Surface(color = MaterialTheme.colorScheme.surface, contentColor = c.ai, shape = IntakeShape.Tile, modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(IntakeIcons.Sparkle, contentDescription = null, modifier = Modifier.size(IconSize.Default)) }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = c.ai)
                    Text(blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            if (!state.hasKey) {
                Spacer(Modifier.height(12.dp))
                Button(onClick = onAddKey, shape = IntakeShape.Button, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Add an OpenRouter key")
                }
            }
        }
        // Every on-tap feature the app has, read from AiFeature so the list cannot drift: the benchmark and the opt-in
        // scheduled helpers (daily insight, coach reword) have their own rows or are not features you tap.
        val onTap = AiFeature.entries.filter { it.inEstimate && !it.optInSwitch }.map { onTapName(it) }
        if (onTap.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Eyebrow("Runs only when you tap", modifier = Modifier.padding(start = IntakeSpacing.SectionSide))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    onTap.forEach { IntakeChip(it, tone = ChipTone.Ai) }
                }
            }
        }
    }
}

/** The mockup's wording for an on-tap feature where it maps cleanly; every other feature shows its own label. */
private fun onTapName(f: AiFeature): String = when (f) {
    AiFeature.PLAN_B -> "Plan B / Nearby menus"
    AiFeature.RECIPE_TRY_AI -> "Recipe import fallback"
    AiFeature.RECIPE_HUNTER -> "Recipe Hunter pages"
    else -> f.label
}

@Composable
internal fun KeyCard(state: AiSettingsUiState, onSave: (String?) -> Unit, onTest: () -> Unit) {
    var text by remember { mutableStateOf("") }
    IntakeCard(Modifier.scrollIntoViewOnFocus()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("OpenRouter", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            when {
                state.keyCheck is KeyCheck.Ok -> StatusPill("● Connected")
                state.keyCheck is KeyCheck.Failed -> StatusPill("● Not connected", tone = PillTone.Bad)
                state.hasKey -> StatusPill("Key saved · not tested", tone = PillTone.Wait)
                else -> StatusPill("No key · AI off", tone = PillTone.Wait)
            }
        }
        Text(
            text = if (state.hasKey) "Your key is saved, encrypted on this phone, and sent only to OpenRouter." else
                "Optional. Without a key every AI feature stays off and everything else works.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        LabeledField(
            label = if (state.hasKey) "Replace key" else "API key",
            value = text,
            onValueChange = { text = it.trim() },
            placeholder = "sk-or-…",
            secret = true,
        )
        Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSave(text); text = "" },
                enabled = text.isNotBlank(),
                shape = IntakeShape.Chip,
                modifier = Modifier.heightIn(min = 44.dp),
            ) { Text("Save") }
            if (state.hasKey) {
                OutlinedButton(
                    onClick = onTest,
                    enabled = state.keyCheck !is KeyCheck.Checking,
                    shape = IntakeShape.Chip,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) { Text(if (state.keyCheck is KeyCheck.Checking) "Testing…" else "Test connection", fontWeight = FontWeight.ExtraBold) }
                TextButton(onClick = { onSave(null) }) { Text("Remove key") }
            }
        }
        when (val check = state.keyCheck) {
            is KeyCheck.Ok -> Text(check.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            is KeyCheck.Failed -> ErrorState(body = check.message)
            else -> Unit
        }
    }
}

/** `.model-row`: task and per-use cost on the left, the model and a change button on the right. */
@Composable
internal fun ModelRow(row: TaskRow, onChange: () -> Unit) {
    val active = row.active
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(row.task.label, style = MaterialTheme.typography.titleSmall)
            Text(
                active?.let { "≈ ${usd(it.estimatedUsdPerUse)} / ${row.task.perUse}" } ?: "No capable model yet",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!row.isOverride) {
                row.suggestion.basis?.let {
                    Text(it.explanation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
            Text(
                active?.model?.let(::displayName) ?: "—",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 3.dp)) {
                when {
                    row.overrideMissing -> StatusPill("Your pick is gone", tone = PillTone.Bad)
                    row.isOverride -> StatusPill("Your choice", tone = PillTone.Wait)
                    row.suggestion.basis != null -> StatusPill("Suggested")
                }
                if (active?.model?.mayRetainPrompts == true) PrivacyTag("May keep prompts")
            }
            TextButton(onClick = onChange, modifier = Modifier.semantics { contentDescription = "Change model for ${row.task.label}" }) {
                Text("Change model")
            }
        }
    }
}

/** "OpenAI: GPT-6 Luna" reads as "OpenAI · GPT-6 Luna", matching the mockup. */
internal fun displayName(model: com.zeroindex.intake.domain.ai.ModelInfo): String =
    model.name.replaceFirst(": ", " · ")

private fun requirements(task: AiTask): String = buildList {
    if (task.needsImages) add("read photos")
    if (task.needsTools) add("search the web")
    add("return structured output")
    if (task.minContext >= 100_000) add("read ${task.minContext / 1000}k+ tokens")
}.joinToString(", ", prefix = "Filtered to models that can ", postfix = ".")

@Composable
internal fun BenchmarkTable(state: AiSettingsUiState) {
    if (state.benchmarks.isEmpty()) {
        EmptyState(
            title = "No benchmark results yet",
            body = "Suggestions marked \"not benchmarked\" are the cheapest capable models, not tested ones. " +
                "Run the benchmark above with your key and the results replace the guesses.",
        )
        return
    }
    IntakeCard {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Eyebrow("Task / model", modifier = Modifier.weight(1f))
            listOf("Accuracy", "JSON", "Speed", "Cost").forEach {
                Eyebrow(it, modifier = Modifier.weight(0.42f))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        state.benchmarks.sortedWith(compareBy({ it.task.ordinal }, { -it.accuracy })).forEach { s ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 36.dp)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${s.task.label.substringBefore(' ')} · ${s.modelId.substringAfter('/')}",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f),
                )
                listOf(
                    "${(s.accuracy * 100).toInt()}%",
                    "${(s.jsonValidity * 100).toInt()}%",
                    s.medianLatencyMs?.let { "%.1f s".format(it / 1000.0) } ?: "—",
                    s.costUsdPerRequest?.let(::usd) ?: "—",
                ).forEach {
                    Text(it, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.42f))
                }
            }
        }
        AiTask.entries.filter { task -> state.benchmarks.none { it.task == task } }.forEach { task ->
            Text(
                "${task.label} · not benchmarked",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
internal fun ModelPickerSheet(row: TaskRow, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val shown = row.suggestion.candidates.filter {
        query.isBlank() || it.model.id.contains(query, true) || it.model.name.contains(query, true)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(horizontal = 16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Choose for ${row.task.label}", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(IntakeIcons.Close, contentDescription = "Close") }
            }
            Text(
                "${requirements(row.task)} ${row.suggestion.candidates.size} match, most capable first, then cheapest.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    shape = IntakeShape.Field,
                    modifier = Modifier.weight(1f),
                )
                if (row.isOverride) {
                    Button(onClick = { onPick(null) }, shape = IntakeShape.Chip) { Text("Use suggested") }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp).sheetListScrollGuard()) {
                items(shown, key = { it.model.id }) { candidate ->
                    CandidateRow(
                        candidate = candidate,
                        task = row.task,
                        isSuggested = candidate.model.id == row.suggestion.suggested?.model?.id,
                        isActive = candidate.model.id == row.active?.model?.id,
                        unavailable = row.suggestion.unavailable[candidate.model.id],
                        onClick = { onPick(candidate.model.id) },
                    )
                }
            }
            Text(
                "Privacy varies by provider. Check the provider's current data-retention terms before sending a prompt.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun CandidateRow(
    candidate: RankedModel,
    task: AiTask,
    isSuggested: Boolean,
    isActive: Boolean,
    unavailable: com.zeroindex.intake.domain.ai.benchmark.ExclusionReason?,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(displayName(candidate.model), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            StatusPill(if (candidate.model.isFree) "Free" else "Paid", tone = if (candidate.model.isFree) PillTone.Ok else PillTone.Wait)
        }
        Text(
            listOfNotNull(
                "≈ ${usd(candidate.estimatedUsdPerUse)} / ${task.perUse}",
                candidate.benchmark?.let { "${(it.accuracy * 100).toInt()}% in benchmark" },
                candidate.model.id,
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (unavailable != null) {
            Text(
                if (unavailable == com.zeroindex.intake.domain.ai.benchmark.ExclusionReason.PRIVACY) {
                    "Not available with your privacy setting"
                } else {
                    "No provider accepts everything this task sends"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isSuggested) StatusPill("Suggested")
            if (candidate.model.mayRetainPrompts) PrivacyTag("May keep your prompts")
            Spacer(Modifier.weight(1f))
            if (isActive) {
                StatusPill("In use")
            } else {
                OutlinedButton(onClick = onClick, shape = IntakeShape.Chip, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Select model")
                }
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** Money at the precision a per-request price needs: "$0.0004", "$0.03". */
internal fun usd(value: Double): String = when {
    value == 0.0 -> "free"
    value < 0.001 -> "\$%.4f".format(value)
    value < 0.1 -> "\$%.3f".format(value)
    else -> "\$%.2f".format(value)
}

private fun ago(millis: Long): String {
    val d = Duration.ofMillis((System.currentTimeMillis() - millis).coerceAtLeast(0))
    return when {
        d.toMinutes() < 1 -> "just now"
        d.toHours() < 1 -> "${d.toMinutes()} min ago"
        d.toDays() < 1 -> "${d.toHours()} h ago"
        else -> "${d.toDays()} d ago"
    }
}
