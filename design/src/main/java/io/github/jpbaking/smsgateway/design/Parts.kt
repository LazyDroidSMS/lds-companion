package io.github.jpbaking.smsgateway.design

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun Modifier.symbolSize(size: Dp): Modifier = this.size(size)

/** For a number that stands alone. In the font of the text: the digits of the titles are hard to read. */
val NumberStyle: TextStyle @Composable get() = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Something that needs a look. */
@Composable
fun Wrong(text: String) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    SymbolIcon(Symbol.WARNING, Modifier.symbolSize(20.dp), tint = MaterialTheme.colorScheme.error)
    Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
}

/** One line for a menu. With very large text, it gets smaller before any of it is cut off. */
@Composable
fun FittingText(text: String, size: TextUnit, style: TextStyle = LocalTextStyle.current) =
    Text(text, style = style, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = size, stepSize = 0.5.sp))

/** A symbol on a small tile, at the start of a row. */
@Composable
fun SymbolTile(symbol: Symbol, tint: Color = MaterialTheme.colorScheme.primary) =
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(palette.tile), Alignment.Center) {
        SymbolIcon(symbol, Modifier.symbolSize(20.dp), tint = tint)
    }

/** A row with its symbol, a title and a [detail]. [end] is what somebody can do with it. */
@Composable
fun SymbolRow(symbol: Symbol, title: String, detail: String?, onClick: (() -> Unit)? = null, tint: Color = MaterialTheme.colorScheme.primary, end: @Composable () -> Unit = {}) = Row(
    (if (onClick == null) Modifier else Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)).fillMaxWidth().heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    SymbolTile(symbol, tint)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Muted(detail)
    }
    end()
}

/** The whole row is one switch, which is easier to hit and reads as one item in a screen reader. If it's not [enabled], say why in [detail]. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, detail: String? = null, enabled: Boolean = true, symbol: Symbol? = null) = Row(
    Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onCheckedChange).heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    if (symbol != null) SymbolTile(symbol)
    Column(Modifier.weight(1f)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = labelColor(enabled))
        if (detail != null) Muted(detail)
    }
    Switch(checked, onCheckedChange = null, enabled = enabled)
}

/** One of a few choices, each with an explanation. The whole row can be tapped. If it's not [enabled], say why in [detail]. */
@Composable
fun RadioOption(selected: Boolean, title: String, detail: String, enabled: Boolean = true, onSelect: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(selected, enabled, Role.RadioButton, onClick = onSelect).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    RadioButton(selected, onClick = null, enabled = enabled)
    Column {
        Text(title, color = labelColor(enabled))
        Muted(detail)
    }
}

/** Dimmed the way Material dims a control that can't be used. */
@Composable
private fun labelColor(enabled: Boolean) = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f)

/** A few short choices side by side, of which one is on. */
@Composable
fun <T> Segments(choices: List<Pair<T, String>>, selected: T, inset: Boolean = false, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(if (inset) scheme.surfaceContainerLow else scheme.surfaceContainerHighest).padding(3.dp).selectableGroup(),
    ) {
        for ((choice, text) in choices) Box(
            Modifier.weight(1f).clip(CircleShape).background(if (choice == selected) scheme.primaryContainer else Color.Transparent)
                .selectable(choice == selected, role = Role.RadioButton) { if (choice != selected) onSelect(choice) }.heightIn(min = 42.dp).padding(horizontal = 4.dp),
            Alignment.Center,
        ) {
            Text(
                text, color = if (choice == selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 14.sp, stepSize = 0.5.sp),
            )
        }
    }
}

/** Auto, dark or light. */
@Composable
fun LookRow(look: Look, choose: (Look) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    SymbolRow(Symbol.LOOK, "Look", "Auto follows the phone")
    Segments(Look.entries.map { it to it.title }, look, inset = true, onSelect = choose)
}

/** A button with a symbol, for example to add something. */
@Composable
fun SymbolButton(text: String, symbol: Symbol, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick, modifier, enabled) {
        SymbolIcon(symbol, Modifier.symbolSize(18.dp))
        Text(text, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

/** A name on the left and its number on the right. */
@Composable
fun NumberRow(name: String, number: String, detail: String?, modifier: Modifier = Modifier, link: Boolean = false, color: Color? = null) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (color != null) Box(Modifier.padding(top = 6.dp)) { Swatch(color) }
        Column(Modifier.weight(1f)) {
            Text(name, color = if (link) MaterialTheme.colorScheme.primary else Color.Unspecified)
            if (detail != null) Muted(detail)
        }
        Text(number, style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"))
    }
}

/** How something is: a symbol and a word. */
@Composable
fun StateMark(text: String, symbol: Symbol?, tint: Color = palette.good) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
    if (symbol != null) SymbolIcon(symbol, Modifier.symbolSize(16.dp), tint = tint)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = if (symbol == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
}

/** A small square that stands for a color, next to its name. */
@Composable
fun Swatch(color: Color) = Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))

/** What the colors in a bar stand for. */
@Composable
fun Legend(vararg entries: Pair<Color, String>) = FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    for ((color, name) in entries) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Swatch(color)
        Muted(name)
    }
}
