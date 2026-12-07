package com.zeroindex.intake.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zeroindex.intake.ui.images.ThumbTile
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.intake

/**
 * The one food row: photo (only when the food has one), name, then "brand · serving · kcal" under it. The Meal screen's list and
 * every Log food result use it, so a food looks the same in both. What differs is passed in: [below] (allergen chip, the
 * stepper) sits under the text, [trailing] is the row's action ("+", a star).
 */
@Composable
fun FoodItemRow(
    name: String,
    meta: String,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    drinkCategory: String? = null,
    /** After the name (the "logged before" tick). */
    nameTrailing: (@Composable () -> Unit)? = null,
    below: (@Composable ColumnScope.() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (imageUrl != null) {
            ThumbTile(name = name, imageUrl = imageUrl, drinkCategory = drinkCategory)
            Spacer(Modifier.size(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false),
                )
                nameTrailing?.invoke()
            }
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            below?.invoke(this)
        }
        trailing?.invoke(this)
    }
}

/**
 * A compact − / quantity / + pill. Tapping the quantity opens the full amount editor. The quantity sits in a slot that keeps
 * its width for one to four characters, so the buttons do not jump as the number changes.
 */
@Composable
fun QuantityStepper(
    quantity: String,
    lessDescription: String,
    moreDescription: String,
    quantityDescription: String,
    onLess: () -> Unit,
    onMore: () -> Unit,
    onQuantity: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.intake.soft, shape = IntakeShape.Pill, modifier = modifier) {
        Row(Modifier.padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            IconCircleButton(IntakeIcons.Minus, lessDescription, onLess, style = IconCircleStyle.Clear)
            TextButton(
                onClick = onQuantity,
                contentPadding = PaddingValues(horizontal = 4.dp),
                modifier = Modifier.widthIn(min = 56.dp).semantics { contentDescription = quantityDescription },
            ) {
                Text(quantity, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false)
            }
            IconCircleButton(IntakeIcons.Plus, moreDescription, onMore, style = IconCircleStyle.Clear)
        }
    }
}
