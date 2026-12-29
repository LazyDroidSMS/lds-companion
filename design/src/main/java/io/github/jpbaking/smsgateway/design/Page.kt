package io.github.jpbaking.smsgateway.design

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The colored top of a screen: where somebody is, how things are, and the bubble. It's grey while the server is [asleep].
 * With [back], it has an arrow, and with [help], a question mark. [buttons] stand below the words. [art] can take the bubble's place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Header(
    title: String,
    detail: String?,
    pose: Pose = Pose.PLAIN,
    asleep: Boolean = false,
    back: (() -> Unit)? = null,
    help: (() -> Unit)? = null,
    buttons: (@Composable () -> Unit)? = null,
    art: (@Composable () -> Unit)? = null,
) {
    val colors = palette
    val ground = if (asleep) colors.asleepHead else colors.head
    val head = LocalHead.current
    SideEffect { head?.value = ground }
    Box(Modifier.fillMaxWidth().background(ground).windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
        CompositionLocalProvider(LocalContentColor provides if (asleep) Color.White else colors.onHead) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(start = if (back == null) 20.dp else 4.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (back != null) IconButton(onClick = back) { SymbolIcon(Symbol.BACK, description = "Back") }
                Column(Modifier.weight(1f).padding(end = 4.dp)) {
                    Text(
                        title, Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (detail != null) Text(
                        detail, style = MaterialTheme.typography.bodyMedium, color = if (asleep) colors.onAsleepMuted else colors.onHeadMuted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (buttons != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
                }
                if (help != null) IconButton(onClick = help) {
                    SymbolIcon(Symbol.HELP, description = "Help", tint = if (asleep) colors.onAsleepMuted else colors.onHeadMuted)
                }
                if (art != null) art() else Bubble(pose = pose, asleep = asleep)
            }
        }
    }
}

/** A button on a [Header]. The [main] one stands out, even from the grey of a sleeping one. */
@Composable
fun HeaderButton(text: String, symbol: Symbol, main: Boolean = false, enabled: Boolean = true, after: Boolean = false, onClick: () -> Unit) {
    val dark = palette.dark
    val colors = when {
        !main -> ButtonDefaults.buttonColors(Color.White.copy(alpha = 0.16f), Color.White, Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.6f))
        dark -> ButtonDefaults.buttonColors(disabledContainerColor = Color.White.copy(alpha = 0.10f), disabledContentColor = Color.White.copy(alpha = 0.6f))
        else -> ButtonDefaults.buttonColors(Color.White, Color(0xFF06401E), Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.7f))
    }
    Button(onClick, enabled = enabled, colors = colors, contentPadding = PaddingValues(start = 14.dp, end = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!after) SymbolIcon(symbol, Modifier.symbolSize(18.dp))
            Text(text, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (after) SymbolIcon(symbol, Modifier.symbolSize(18.dp))
        }
    }
}

/**
 * A scrolling page of cards under its [header]. With [columns], the cards stand next to each other
 * where there is room for two, as on an unfolded phone.
 */
@Composable
fun Page(
    header: @Composable () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    columns: Boolean = false,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = header,
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Lines of full width would be hard to read on a tablet or an unfolded phone.
            Cards(Modifier.widthIn(max = if (columns) 1100.dp else 720.dp).fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp), columns, content)
        }
    }
}

/** On a [Page] with columns: a card that can't just go to the shorter side. */
internal object Whole : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?) = this@Whole
}

/** On a [Page] with columns: takes the whole width, and everything after it starts below. */
fun Modifier.wholeWidth(): Modifier = this then Whole

/** Below each other, or in two columns that are about as high as each other. */
@Composable
private fun Cards(modifier: Modifier, columns: Boolean, content: @Composable () -> Unit) {
    val places = remember { Places() }
    Layout(content, modifier) { measurables, constraints ->
        val gap = 12.dp.roundToPx()
        val two = columns && constraints.maxWidth >= 620.dp.roundToPx()
        val width = if (two) (constraints.maxWidth - gap) / 2 else constraints.maxWidth
        val whole = measurables.map { !two || it.parentData == Whole }
        val placeables = measurables.mapIndexed { i, one ->
            one.measure(if (whole[i]) Constraints(maxWidth = constraints.maxWidth) else Constraints(minWidth = width, maxWidth = width))
        }
        val height = places.find(placeables.map { it.height }, whole, gap)
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, placeable -> placeable.placeRelative(places.sides[i] * (width + gap), places.tops[i]) }
        }
    }
}

/** Which card stands on which side, and how far down. */
internal class Places {
    private var whole: List<Boolean> = emptyList()
    var sides = IntArray(0)
        private set
    var tops = IntArray(0)
        private set

    /** Returns the height of all. As long as the cards are the same, each keeps its side, or they would jump across while one grows. */
    fun find(heights: List<Int>, whole: List<Boolean>, gap: Int): Int {
        val same = whole == this.whole
        if (!same) sides = IntArray(whole.size)
        this.whole = whole
        tops = IntArray(whole.size)
        val columns = intArrayOf(0, 0)
        for (i in whole.indices) {
            if (!same) sides[i] = if (!whole[i] && columns[1] < columns[0]) 1 else 0
            if (whole[i]) columns.fill(columns.max())
            val side = sides[i]
            tops[i] = columns[side]
            // What is empty for now takes no gap either.
            if (heights[i] > 0) columns[side] += heights[i] + gap
            if (whole[i]) columns.fill(columns.max())
        }
        return (columns.max() - gap).coerceAtLeast(0)
    }
}

/** A card with a title and its symbol. [end] is a short remark next to the title, and [action] a button there. */
@Composable
fun Section(
    title: String, symbol: Symbol? = null, end: String? = null, action: (@Composable () -> Unit)? = null,
    tint: Color = MaterialTheme.colorScheme.primary, onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Panel(onClick) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (symbol != null) SymbolIcon(symbol, Modifier.symbolSize(20.dp), tint = tint)
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        if (end != null) Muted(end)
        action?.invoke()
    }
    content()
}

/** The plain card that everything stands on. */
@Composable
fun Panel(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val inside = @Composable { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content) }
    if (onClick == null) Card(Modifier.fillMaxWidth(), shape) { inside() }
    else Card(onClick, Modifier.fillMaxWidth(), shape = shape) { inside() }
}

/** Something set into a card. */
@Composable
fun Modifier.inset(corner: Dp = 14.dp): Modifier = clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceContainerLow)

/** The [symbol] of a page, in place of the bubble on its [Header]. */
@Composable
fun HeaderSymbol(symbol: Symbol) =
    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.14f)), Alignment.Center) {
        SymbolIcon(symbol, Modifier.symbolSize(26.dp), tint = Color.White)
    }

/** The same frame as a [Page], for a long list that brings its own scrolling. It has to respect the padding it gets. */
@Composable
fun ListPage(header: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) = Scaffold(topBar = header, content = content)
