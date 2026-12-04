package com.zeroindex.intake.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeroindex.intake.domain.units.MeasureUnit

/**
 * The one unit picker: every unit offered as a chip (g, kg, oz, lb, ml, l, tsp, tbsp, fl oz, cup, and piece or serving when the
 * food defines them), so none is hidden in a menu. Used wherever an amount is typed: a food's portion, a created food's serving,
 * a recipe ingredient.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnitChips(
    options: List<MeasureUnit>,
    selected: MeasureUnit,
    onSelect: (MeasureUnit) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { u -> ChoiceChip(u.label, u == selected, { onSelect(u) }) }
    }
}
