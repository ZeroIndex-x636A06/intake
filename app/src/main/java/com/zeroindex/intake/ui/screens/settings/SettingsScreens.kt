package com.zeroindex.intake.ui.screens.settings

import androidx.compose.foundation.layout.imePadding
import com.zeroindex.intake.domain.units.format
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.data.settings.AppSettings
import com.zeroindex.intake.domain.settings.SettingSpec
import com.zeroindex.intake.domain.settings.SettingVisibility
import com.zeroindex.intake.domain.settings.SettingsGroup
import com.zeroindex.intake.domain.settings.SettingsRegistry
import com.zeroindex.intake.ui.navigation.PushedScreen
import com.zeroindex.intake.ui.screens.ai.AiStatusHeader
import com.zeroindex.intake.ui.screens.health.HealthStatusHeader
import com.zeroindex.intake.domain.settings.SettingsSection
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.ChipTone
import com.zeroindex.intake.ui.components.IconTile
import com.zeroindex.intake.ui.components.IntakeChip
import com.zeroindex.intake.ui.components.ListCard
import com.zeroindex.intake.ui.components.ListDivider
import com.zeroindex.intake.ui.components.RowChevron
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.intake

private fun SettingsGroup.icon(): ImageVector = when (this) {
    SettingsGroup.APPEARANCE -> IntakeIcons.Theme
    SettingsGroup.NUTRITION -> IntakeIcons.ForkKnife
    SettingsGroup.WATER -> IntakeIcons.Drop
    SettingsGroup.TRAINING -> IntakeIcons.Dumbbell
    SettingsGroup.HEALTH -> IntakeIcons.Heart
    SettingsGroup.FOOD_DB -> IntakeIcons.Database
    SettingsGroup.VIDEOS -> IntakeIcons.Video
    SettingsGroup.REMINDERS -> IntakeIcons.Bell
    SettingsGroup.SYNC -> IntakeIcons.Sync
    SettingsGroup.AI -> IntakeIcons.Sparkle
    SettingsGroup.KEYS -> IntakeIcons.Key
    SettingsGroup.ABOUT -> IntakeIcons.Help
}

/** The small status chip at the right of a group row, where the live settings have one to show. */
private fun groupChip(group: SettingsGroup, s: AppSettings, hasOpenRouter: Boolean, hasYoutube: Boolean, hasUsda: Boolean): String? = when (group) {
    SettingsGroup.REMINDERS -> listOf(s.coachNotify, s.photoReminderWeeks > 0, s.workoutReminderOn, s.mealReminderOn, s.waterReminderOn)
        .count { it }.takeIf { it > 0 }?.let { "$it on" }
    SettingsGroup.AI -> if (s.aiEnabled) "On" else "Off"
    SettingsGroup.KEYS -> "${listOf(hasOpenRouter, hasUsda, hasYoutube).count { it }} of 3"
    else -> null
}

/** The one-line summary under a group's name on the Settings home, from the live settings. */
internal fun groupSummary(
    group: SettingsGroup, s: AppSettings, hasOpenRouter: Boolean, hasYoutube: Boolean, hasUsda: Boolean,
    proteinG: Int? = null, weightKg: Double? = null,
): String = when (group) {
    SettingsGroup.APPEARANCE -> "${s.weightUnit.label} · ${s.lengthUnit.label} · ${s.volumeUnit.label} · ${s.portionUnit.label} · ${s.themeMode.name.lowercase().replaceFirstChar(Char::uppercase)} · ${if (s.themeColour == com.zeroindex.intake.domain.theme.ThemePalettes.WALLPAPER_ID) "Wallpaper" else com.zeroindex.intake.domain.theme.ThemePalettes.byId(s.themeColour).label}"
    SettingsGroup.NUTRITION -> (if (s.autoCalculateTargets) "Auto targets" else "Targets by hand") + " · ${com.zeroindex.intake.domain.nutrition.GramsPerKg.textOrSetting(proteinG?.toDouble(), weightKg, s.proteinGramsPerKg)} g protein per kg"
    SettingsGroup.WATER -> (s.hydrationBaseMl?.let { s.volumeUnit.format(it) } ?: "Target from your weight") + if (s.hydrationDynamic) " · adjusts daily" else ""
    SettingsGroup.TRAINING -> "${s.defaultRestSec / 60}:${"%02d".format(s.defaultRestSec % 60)} rest · ${s.weightUnit.format(s.barWeightKg)} bar"
    SettingsGroup.HEALTH -> "Read and write switches per record type"
    SettingsGroup.FOOD_DB -> "Open Food Facts and offline USDA"
    SettingsGroup.VIDEOS -> (if (s.onlyWorkouts) "Workouts only" else "Everything") + if (hasYoutube) " · key set" else " · no key"
    SettingsGroup.REMINDERS -> (if (s.coachNotify) "Check-in on" else "Check-in off") +
        (if (s.photoReminderWeeks > 0) " · photo ${s.photoReminderWeeks} wk" else "") +
        listOfNotNull(
            "workout".takeIf { s.workoutReminderOn },
            "meals".takeIf { s.mealReminderOn },
            "water".takeIf { s.waterReminderOn },
        ).let { if (it.isEmpty()) "" else " · " + it.joinToString(", ") }
    SettingsGroup.SYNC -> if (s.sync.paired) "Paired" else "Not paired · export to a file"
    SettingsGroup.AI -> if (s.aiEnabled) (if (hasOpenRouter) "On · \$${"%.0f".format(s.aiMonthlyBudgetUsd)} cap" else "On · no key") else "Off"
    SettingsGroup.KEYS -> listOf("OpenRouter" to hasOpenRouter, "USDA" to hasUsda, "YouTube" to hasYoutube).filter { it.second }.joinToString(" · ") { it.first }.ifEmpty { "No keys saved" }
    SettingsGroup.ABOUT -> "Tour, scripts help, privacy, credits"
}

/** Settings home: a search field, then the twelve groups under four section headings. It holds only settings. */
@Composable
fun SettingsHomeScreen(
    contentPadding: PaddingValues,
    onOpenGroup: (group: String, focus: String?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val profile = state.settings.profile
    val nowBarAvailable = remember { nowBarAvailable() }
    // Only rows this profile and phone draw: a result must open onto a row that is there.
    val results = remember(query, profile.phase, profile.carbCycling) {
        SettingsRegistry.search(query).filter { SettingVisibility.shown(it.id, profile.phase, profile.carbCycling, nowBarAvailable) }
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth().imePadding(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = IntakeSpacing.ScreenGutter, end = IntakeSpacing.ScreenGutter,
        ),
        verticalArrangement = Arrangement.spacedBy(IntakeSpacing.StackGap),
    ) {
        item(key = "search") {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { Icon(IntakeIcons.Search, contentDescription = null) },
                placeholder = { Text("Search settings") },
                shape = IntakeShape.Pill,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!state.loaded) {
            // Nothing is drawn for the groups until the stored settings are read: defaults would read as real choices (Q19-1).
        } else if (query.isNotBlank()) {
            if (results.isEmpty()) {
                item(key = "none") { Text("No setting matches \"$query\".", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            item(key = "results") {
                if (results.isNotEmpty()) ListCard {
                    Column {
                        results.forEachIndexed { index, spec ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = IntakeSpacing.ListRowMinHeight)
                                    .clickable(role = Role.Button) { onOpenGroup(spec.group.id, spec.id) }
                                    .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = 10.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(spec.label, style = MaterialTheme.typography.titleSmall)
                                Text(spec.group.title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (index != results.lastIndex) ListDivider()
                        }
                    }
                }
            }
        } else {
            SettingsSection.entries.forEach { section ->
                item(key = "head-" + section.name) {
                    Eyebrow(section.title, modifier = Modifier.padding(start = IntakeSpacing.SectionSide, top = 6.dp))
                }
                item(key = "section-" + section.name) {
                    ListCard {
                        Column {
                            section.groups.forEachIndexed { index, group ->
                                GroupRow(
                                    group = group,
                                    summary = groupSummary(group, state.settings, state.keys.hasOpenRouterKey, state.keys.hasYoutubeKey, state.keys.hasUsdaKey, state.currentProteinG, state.latestWeightKg),
                                    chip = groupChip(group, state.settings, state.keys.hasOpenRouterKey, state.keys.hasYoutubeKey, state.keys.hasUsdaKey),
                                    onClick = { onOpenGroup(group.id, null) },
                                )
                                if (index != section.groups.lastIndex) ListDivider()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(group: SettingsGroup, summary: String, chip: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = IntakeSpacing.ListRowMinHeight)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = IntakeSpacing.ListRowPadV),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (group == SettingsGroup.AI) {
            // Every AI label wears the ai colours.
            Surface(color = MaterialTheme.intake.aiBg, contentColor = MaterialTheme.intake.ai, shape = IntakeShape.IconSmall, modifier = Modifier.size(32.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(group.icon(), contentDescription = null, modifier = Modifier.size(18.dp)) }
            }
        } else {
            IconTile(group.icon(), small = true)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(group.title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chip != null) {
            Spacer(Modifier.width(8.dp))
            IntakeChip(chip, tone = if (chip == "On" && group == SettingsGroup.AI) ChipTone.Ai else ChipTone.Neutral)
        } else {
            RowChevron()
        }
    }
}

/**
 * One Settings group page: the controls the inventory lists for it, in order, switches and fields and sliders as
 * listed, then a collapsed "Advanced" section for the rarely used ones. [focus] (a control id) scrolls to that control
 * and opens Advanced if it is in there.
 */
@Composable
fun SettingsGroupScreen(
    groupId: String,
    focus: String?,
    onBack: () -> Unit,
    onOpenScriptReference: (String, String?) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenWelcome: () -> Unit,
    onGoToToday: () -> Unit,
) {
    val opened = SettingsGroup.byId(groupId) ?: SettingsGroup.APPEARANCE
    // A link inside a page to another group (AI > API keys) swaps the page in place; Back returns to the page it came from.
    var shown by remember(groupId) { mutableStateOf<SettingsGroup?>(null) }
    val group = shown ?: opened
    androidx.activity.compose.BackHandler(enabled = shown != null) { shown = null }
    val nav = remember(onOpenScriptReference, onOpenPrivacy, onOpenWelcome, onGoToToday) {
        SettingsNav(onOpenScriptReference, onOpenPrivacy, onOpenWelcome, onGoToToday)
    }
    PushedScreen(group.title, { if (shown != null) shown = null else onBack() }) { pad ->
        GroupContent(group, if (shown == null) focus else null, nav, pad, onOpenGroup = { shown = it })
    }
}

@Composable
private fun GroupContent(group: SettingsGroup, focus: String?, nav: SettingsNav, pad: PaddingValues, onOpenGroup: (SettingsGroup) -> Unit) {
    // Only the rows this profile draws: the Advanced count must match what opens (a Cut has no contest or reverse row).
    val uiState = hiltViewModel<SettingsViewModel>().uiState.collectAsStateWithLifecycle().value
    if (!uiState.loaded) {
        // Q19-1: only the blurb until the stored settings are read; the controls would show defaults as if they were chosen.
        Column(Modifier.fillMaxWidth().padding(top = pad.calculateTopPadding() + 4.dp, start = 16.dp, end = 16.dp)) {
            Text(group.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val profile = uiState.settings.profile
    val nowBarAvailable = remember { nowBarAvailable() }
    val shownRows = remember(group, profile.phase, profile.carbCycling) {
        SettingsRegistry.inGroup(group).filter { SettingVisibility.shown(it.id, profile.phase, profile.carbCycling, nowBarAvailable) }
    }
    val main = remember(shownRows) { shownRows.filter { !it.advanced } }
    val advanced = remember(shownRows) { shownRows.filter { it.advanced } }
    var showAdvanced by rememberSaveable(group.id) { mutableStateOf(focus != null && advanced.any { it.id == focus }) }
    val listState = rememberLazyListState()
    // Header items before the controls: the blurb (and the Health status block).
    val headerCount = if (group == SettingsGroup.HEALTH) 2 else 1
    LaunchedEffect(focus) {
        if (focus == null) return@LaunchedEffect
        val i = main.indexOfFirst { it.id == focus }
        val j = advanced.indexOfFirst { it.id == focus }
        val index = when {
            i >= 0 -> headerCount + i
            // After the main rows: a gap, the Advanced toggle, a gap (only drawn when it is open), then the advanced rows.
            j >= 0 -> headerCount + main.size + 3 + j
            else -> null
        }
        if (index != null) listState.animateScrollToItem(index)
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth().imePadding(),
        contentPadding = PaddingValues(
            top = pad.calculateTopPadding() + 4.dp,
            bottom = pad.calculateBottomPadding() + 24.dp,
            start = 16.dp, end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        if (group == SettingsGroup.AI) item(key = "blurb") { AiStatusHeader(group.blurb, onAddKey = { onOpenGroup(SettingsGroup.KEYS) }) } else item(key = "blurb") {
            Text(group.blurb, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = IntakeSpacing.StackGap))
        }
        if (group == SettingsGroup.HEALTH) item(key = "health-status") { HealthStatusHeader() }
        itemsIndexed(main, key = { _, s -> "m-" + s.id }) { i, spec -> Control(spec, nav, rowShape(main, i)) }
        if (advanced.isNotEmpty()) {
            item(key = "advanced-gap") { Spacer(Modifier.height(IntakeSpacing.StackGap)) }
            item(key = "advanced-toggle") {
                ListCard(Modifier.clickable(role = Role.Button) { showAdvanced = !showAdvanced }) {
                    Row(
                        Modifier.heightIn(min = IntakeSpacing.ListRowMinHeight).padding(horizontal = IntakeSpacing.ListRowPadH),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Advanced", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("${advanced.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            if (showAdvanced) IntakeIcons.ChevronUp else IntakeIcons.ChevronDown,
                            contentDescription = if (showAdvanced) "Collapse" else "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (showAdvanced) {
                item(key = "advanced-gap-2") { Spacer(Modifier.height(IntakeSpacing.StackGap)) }
                itemsIndexed(advanced, key = { _, s -> "a-" + s.id }) { i, spec -> Control(spec, nav, rowShape(advanced, i)) }
            }
        }
        if (group == SettingsGroup.ABOUT) {
            item(key = "report-gap") { Spacer(Modifier.height(IntakeSpacing.StackGap)) }
            item(key = "report-problem") {
                var open by remember { mutableStateOf(false) }
                ListCard {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = IntakeSpacing.ListRowMinHeight).clickable(role = Role.Button) { open = true }
                            .padding(horizontal = IntakeSpacing.ListRowPadH, vertical = IntakeSpacing.ListRowPadV),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Report a problem", style = MaterialTheme.typography.titleSmall)
                            Text("Tell the developer what went wrong. It is sent only when you tap Send.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        RowChevron()
                    }
                }
                if (open) com.zeroindex.intake.ui.screens.report.ReportProblemDialog(screen = "Settings", onDismiss = { open = false })
            }
        }
    }
}

/** Controls that draw their own white card (the AI cards, the sync and export blocks, the OpenRouter key card). */
private fun drawsOwnCard(spec: SettingSpec): Boolean =
    spec.group == SettingsGroup.AI || spec.id == "syncServer" || spec.id == "exportPass" || spec.id == "key.openrouter"

/**
 * The plain rows of a page read as white list cards: round the top of the first row of a run and the bottom of its last.
 * A control that draws its own card ends the run.
 */
private fun rowShape(rows: List<SettingSpec>, index: Int): Shape {
    val square = CornerSize(0.dp)
    val card = IntakeShape.Card
    val top = index == 0 || drawsOwnCard(rows[index - 1])
    val bottom = index == rows.lastIndex || drawsOwnCard(rows[index + 1])
    return when {
        top && bottom -> card
        top -> card.copy(bottomStart = square, bottomEnd = square)
        bottom -> card.copy(topStart = square, topEnd = square)
        else -> RectangleShape
    }
}

@Composable
private fun Control(spec: SettingSpec, nav: SettingsNav, shape: Shape) {
    if (drawsOwnCard(spec)) {
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { SettingControl(spec, nav) }
        return
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.padding(horizontal = IntakeSpacing.ListRowPadH)) { SettingControl(spec, nav) }
    }
}

/** The Samsung Now Bar switch exists only in a build that carries the workaround, on a Samsung phone. */
internal fun nowBarAvailable(): Boolean =
    com.zeroindex.intake.BuildConfig.SAMSUNG_NOW_BAR_BYPASS && com.zeroindex.intake.timer.WorkoutLiveUpdate.isSamsung()
