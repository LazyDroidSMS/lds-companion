package io.github.jpbaking.smsgateway.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailDefaults
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The color of the [Header] on the screen, for what stands next to it. */
internal val LocalHead = staticCompositionLocalOf<MutableState<Color?>?> { null }

/** The menu of an app and the section it shows: at the bottom, or at the side where there is more room, as on an unfolded phone. */
@Composable
fun Menu(sections: List<Pair<Symbol, String>>, selected: Int, onSelect: (Int) -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val wide = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp
    val head = remember { mutableStateOf<Color?>(null) }
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (!wide) NavigationBar {
                sections.forEachIndexed { i, (symbol, title) ->
                    NavigationBarItem(i == selected, { onSelect(i) }, { SymbolIcon(symbol) }, label = { FittingText(title, 12.sp) })
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (wide) {
                val width = remember { mutableStateOf(80.dp) }
                Column {
                    // The clock is white, for the header. So the header's color goes on above the menu.
                    Box(Modifier.width(width.value).windowInsetsTopHeight(WindowInsets.statusBars).background(head.value ?: palette.head))
                    NavigationRail(
                        Modifier.consumeWindowInsets(WindowInsets.statusBars).onSizeChanged { width.value = with(density) { it.width.toDp() } },
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        sections.forEachIndexed { i, (symbol, title) ->
                            NavigationRailItem(i == selected, { onSelect(i) }, { SymbolIcon(symbol) }, label = { FittingText(title, 12.sp) })
                        }
                    }
                }
            }
            // The menu only takes the side. The page itself has to stay clear of the status bar and the taskbar.
            Box(if (wide) Modifier.weight(1f).consumeWindowInsets(NavigationRailDefaults.windowInsets.only(WindowInsetsSides.Horizontal)) else Modifier.weight(1f)) {
                CompositionLocalProvider(LocalHead provides head, content = content)
            }
        }
    }
}
