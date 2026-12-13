package com.zeroindex.intake.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zeroindex.intake.domain.theme.ThemePalettes
import com.zeroindex.intake.ui.theme.IntakeIcons
import com.zeroindex.intake.ui.theme.IntakeShape
import com.zeroindex.intake.ui.theme.IntakeSpacing
import com.zeroindex.intake.ui.theme.intake

/**
 * Settings > Appearance > Theme colour: a row of swatches (a check on the current one) and a live preview that reads the
 * theme the whole app is already wearing, so what the preview shows is what every screen shows. "Match wallpaper" appears
 * only on Android 12 and up.
 */
private class Swatch(val id: String, val label: String, val colour: Color, val onColour: Color) {
    operator fun component1() = id
    operator fun component2() = label
    operator fun component3() = colour
    operator fun component4() = onColour
}

@Composable
internal fun ThemeColourPicker(selectedId: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val dark = MaterialTheme.colorScheme.background.let { it.red + it.green + it.blue < 1.5f }
    val wallpaperOk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val selected = if (selectedId == ThemePalettes.WALLPAPER_ID && !wallpaperOk) ThemePalettes.DEFAULT_ID else selectedId
    val wallpaperAccent: Color? = if (wallpaperOk) dynamicDarkColorScheme(LocalContext.current).primary else null
    val wallpaperOn: Color? = if (wallpaperOk) dynamicDarkColorScheme(LocalContext.current).onPrimary else null
    val choices = buildList {
        ThemePalettes.all.forEach {
            val pair = if (dark) it.dark else it.light
            add(Swatch(it.id, it.label, Color(0xFF000000L or pair.accent.toLong()), Color(0xFF000000L or pair.onAccent.toLong())))
        }
        if (wallpaperAccent != null) add(Swatch(ThemePalettes.WALLPAPER_ID, "Match wallpaper", wallpaperAccent, wallpaperOn ?: Color.Black))
    }
    val currentLabel = choices.firstOrNull { it.id == selected }?.label ?: "Lime"

    Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text("Theme colour", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "The accent on buttons, the + and the selected tab. Warnings, allergens and macro colours never change.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            choices.forEach { (id, label, colour, onColour) ->
                val on = id == selected
                Surface(
                    color = colour,
                    shape = CircleShape,
                    border = if (on) BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .size(IntakeSpacing.TouchTarget + 4.dp)
                        .semantics { contentDescription = "Theme colour: $label, ${if (on) "selected" else "not selected"}" }
                        .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(id) }),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (on) {
                            // The ink that goes on this accent, so the check is readable on every swatch.
                            Icon(IntakeIcons.Check, contentDescription = null, tint = onColour, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
        Text(
            currentLabel + if (selected == ThemePalettes.WALLPAPER_ID) " (follows your wallpaper)" else "",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 8.dp),
        )
        Spacer(Modifier.height(8.dp))
        // Live preview: the accent as the app is wearing it right now.
        Surface(color = MaterialTheme.intake.soft, shape = IntakeShape.InnerCard, modifier = Modifier.fillMaxWidth().clearAndSetSemantics()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(color = MaterialTheme.intake.accent, contentColor = MaterialTheme.intake.onAccent, shape = IntakeShape.Pill) {
                    Text("Finish", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                }
                Box(Modifier.size(40.dp).background(MaterialTheme.intake.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(IntakeIcons.Plus, contentDescription = null, tint = MaterialTheme.intake.onAccent, modifier = Modifier.size(22.dp))
                }
                Text("Preview", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun Modifier.clearAndSetSemantics(): Modifier = this.semantics(mergeDescendants = true) { contentDescription = "Preview of the theme colour" }
