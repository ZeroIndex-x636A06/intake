package com.zeroindex.intake.ui.screens.progress

import com.zeroindex.intake.domain.text.NumberInput
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import com.zeroindex.intake.domain.progress.WeighInEdit
import com.zeroindex.intake.domain.units.VolumeUnit
import com.zeroindex.intake.domain.units.WeightUnit
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeroindex.intake.domain.charts.ChartMath
import com.zeroindex.intake.domain.progress.DayValue
import com.zeroindex.intake.domain.progress.HistoryRange
import com.zeroindex.intake.domain.progress.InsightMetric
import com.zeroindex.intake.domain.time.DateText
import com.zeroindex.intake.ui.components.ChartPoint
import com.zeroindex.intake.ui.components.EmptyState
import com.zeroindex.intake.ui.components.Eyebrow
import com.zeroindex.intake.ui.components.IntakeCard
import com.zeroindex.intake.ui.motion.SkeletonList
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.intake
import java.time.ZoneId
import kotlin.math.roundToInt

/** How one metric reads: its unit, how a value is written, and the words for an empty history. */
private class MetricFormat(
    val unit: String,
    val value: (Double) -> String,
    val axis: (Double, Int) -> String,
    val minYSpan: Double,
    val empty: String,
    val source: String,
)

private fun formatFor(metric: InsightMetric, state: MetricDetailUiState): MetricFormat {
    val weight = state.settings.weightUnit.label
    val whole: (Double) -> String = { "%,d".format(it.roundToInt()) }
    val one: (Double) -> String = { "%.1f".format(it) }
    fun axisWhole(v: Double, @Suppress("UNUSED_PARAMETER") d: Int) = "%,d".format(v.roundToInt())
    return when (metric) {
        InsightMetric.WEIGHT -> MetricFormat(weight, one, { v, d -> "%.${d}f".format(v) }, 2.0, "No weigh-ins in this range yet.", "Weigh-ins")
        InsightMetric.STEPS -> MetricFormat("steps", whole, ::axisWhole, 1_000.0, "No step counts in this range. Steps come from Health Connect.", "Health Connect")
        InsightMetric.SLEEP -> MetricFormat("h", one, { v, d -> "%.${d}f".format(v) }, 2.0, "No sleep in this range. Sleep comes from Health Connect.", "Health Connect")
        InsightMetric.RESTING_HR -> MetricFormat("bpm", { it.roundToInt().toString() }, ::axisWhole, 6.0, "No resting heart rate in this range. It comes from Health Connect.", "Health Connect")
        InsightMetric.WATER -> MetricFormat(
            state.settings.volumeUnit.label, if (state.settings.volumeUnit == VolumeUnit.MILLILITRES) whole else one, ::axisWhole, state.settings.volumeUnit.fromMl(500.0), "No drinks logged in this range.", "Water log, drinks by how much they hydrate",
        )
        InsightMetric.CALORIES -> MetricFormat("kcal", whole, ::axisWhole, 500.0, "No meals logged in this range.", "Food diary")
        InsightMetric.PROTEIN -> MetricFormat("g", whole, ::axisWhole, 30.0, "No meals logged in this range.", "Food diary")
        InsightMetric.TRAINING_VOLUME -> MetricFormat(weight, whole, ::axisWhole, 500.0, "No working sets in this range.", "Working sets (weight x reps), warm-ups left out")
    }
}

/**
 * The history behind an Insights card: a metric chip row, a range selector (only the ranges the data reaches), a chart, the
 * average, lowest and highest day, and every day's value, newest first.
 */
@Composable
fun MetricDetailScreen(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    viewModel: MetricDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editingDay by remember { mutableStateOf<DayValue?>(null) }
    val format = formatFor(state.metric, state)
    val zone = ZoneId.systemDefault()
    val gutter = IntakeSpacing.ScreenGutter
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(
            start = gutter + contentPadding.calculateStartPadding(LayoutDirection.Ltr),
            end = gutter + contentPadding.calculateEndPadding(LayoutDirection.Ltr),
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "metrics") { MetricChips(state.metric, viewModel::selectMetric) }
        item(key = "ranges") { HistoryRangeSegments(state.range, state.availableRanges, viewModel::selectRange) }
        if (!state.loaded) {
            item(key = "loading") { SkeletonList(rows = 2, rowHeight = 150.dp, label = "Loading the history") }
            return@LazyColumn
        }
        item(key = "chart") { ChartCard(state, format, zone) }
        state.stats?.let { stats ->
            item(key = "stats") {
                IntakeCard {
                    Eyebrow("${state.metric.title} · ${state.range.caption}")
                    Spacer(Modifier.padding(top = 8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Stat("Average", format.value(stats.average), format.unit, null, Modifier.weight(1f))
                        Stat("Lowest", format.value(stats.min.value), format.unit, DateText.medium(stats.min.date), Modifier.weight(1f))
                        Stat("Highest", format.value(stats.max.value), format.unit, DateText.medium(stats.max.date), Modifier.weight(1f))
                    }
                    Text(
                        "${stats.count} ${if (stats.count == 1) "day" else "days"} with data. Source: ${format.source}.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    if (state.partialDays > 0) {
                        Text(
                            "${state.partialDays} partly logged ${if (state.partialDays == 1) "day is" else "days are"} listed below but left " +
                                "out of the chart and these figures: under half the day's calorie target, so not a real day of eating.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
        if (state.days.isNotEmpty()) {
            item(key = "list-title") { Eyebrow("Day by day", Modifier.padding(horizontal = 4.dp)) }
            items(state.days.asReversed(), key = { "day-${it.date.toEpochDay()}" }) { day ->
                DayRow(day, format, onClick = day.rowId?.let { { editingDay = day } })
            }
        }
    }
    editingDay?.let { day ->
        val id = day.rowId
        if (id != null) {
            WeighInDialog(
                date = day.date,
                value = format.value(day.value),
                unit = state.settings.weightUnit,
                onSave = { kg -> viewModel.editWeighIn(id, kg); editingDay = null },
                onDelete = { viewModel.deleteWeighIn(id); editingDay = null },
                onDismiss = { editingDay = null },
            )
        }
    }
}

/** Change or delete one weigh-in: the number is in the person's unit and stored in kg. */
@Composable
private fun WeighInDialog(
    date: java.time.LocalDate,
    value: String,
    unit: WeightUnit,
    onSave: (Double) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(value) }
    val kg = WeighInEdit.parseKg(text, unit)
    val error = com.zeroindex.intake.domain.units.BodyWeight.errorFor(text, unit)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(DateText.mediumWithWeekday(date)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = NumberInput.decimal(text, it, 9) },
                label = { Text("Weight (${unit.label})") },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { kg?.let(onSave) }, enabled = kg != null) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun MetricChips(selected: InsightMetric, onSelect: (InsightMetric) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InsightMetric.entries.forEach { metric ->
            val on = metric == selected
            Surface(
                color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.intake.soft,
                contentColor = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
                shape = IntakeShape.Pill,
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(IntakeShape.Pill)
                    .clickable(role = Role.RadioButton, onClickLabel = metric.title) { onSelect(metric) },
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                    Text(metric.title, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
    }
}

/** The same segmented control as the Insights page, with only the ranges the data reaches. */
@Composable
private fun HistoryRangeSegments(selected: HistoryRange, available: List<HistoryRange>, onSelect: (HistoryRange) -> Unit) {
    Surface(color = MaterialTheme.intake.soft, shape = IntakeShape.Pill, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            HistoryRange.entries.forEach { range ->
                val enabled = range in available
                val on = selected == range
                Surface(
                    color = if (on) MaterialTheme.colorScheme.surface else Color.Transparent,
                    contentColor = when {
                        on -> MaterialTheme.colorScheme.onSurface
                        enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    shape = IntakeShape.Pill,
                    shadowElevation = if (on) 1.dp else 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(IntakeShape.Pill)
                        .clickable(enabled = enabled, role = Role.RadioButton, onClickLabel = range.label) { onSelect(range) },
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(range.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartCard(state: MetricDetailUiState, format: MetricFormat, zone: ZoneId) {
    IntakeCard {
        Eyebrow("${state.metric.title} history")
        Spacer(Modifier.padding(top = 4.dp))
        val counted = state.days.filter { !it.partial }
        if (counted.isEmpty()) {
            EmptyState(body = format.empty)
            return@IntakeCard
        }
        fun point(d: DayValue) = ChartPoint(ChartMath.localDayStartMillis(d.date.toEpochDay(), zone).toDouble(), d.value)
        val smoothed = state.trend.size >= 2 && state.range != HistoryRange.WEEK
        InsightsTrendChart(
            raw = counted.map(::point),
            trend = if (smoothed) state.trend.map(::point) else counted.map(::point),
            description = "${state.metric.title} per day, ${state.range.caption}. " +
                (state.stats?.let { "Average ${format.value(it.average)} ${format.unit}, lowest ${format.value(it.min.value)}, highest ${format.value(it.max.value)}." } ?: ""),
            valueSuffix = format.unit,
            formatValue = format.value,
            formatY = format.axis,
            minYSpan = format.minYSpan,
            maxTicks = 5,
            dateLabels = true,
            // A missing day is a gap, not zero; the line does not bridge more than a week of nothing.
            gapDays = 7,
        )
        InsightsLegend(
            buildList {
                add(InsightsLegendEntry("Daily value", MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)))
                add(
                    InsightsLegendEntry(
                        if (smoothed) "${com.zeroindex.intake.domain.progress.MetricHistory.smoothingDays(state.range)}-day average" else "Day to day",
                        MaterialTheme.colorScheme.onSurface,
                        LegendMark.Line,
                    ),
                )
            },
            Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun Stat(label: String, value: String, unit: String, note: String?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DayRow(day: DayValue, format: MetricFormat, onClick: (() -> Unit)? = null) {
    IntakeCard(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Edit or delete", onClick = onClick) else Modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(DateText.mediumWithWeekday(day.date), style = MaterialTheme.typography.bodyMedium)
                if (day.partial) {
                    Text(
                        "Partly logged, not counted",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text("${format.value(day.value)} ${format.unit}", style = MaterialTheme.typography.titleMedium)
        }
    }
}
