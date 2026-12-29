package io.github.jpbaking.smsgateway.design

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the user chose. [AUTO] follows the phone. */
enum class Look(val title: String) { AUTO("Auto"), DARK("Dark"), LIGHT("Light") }

/** Remembers the [Look] on this phone. */
class LookStore(context: Context) {
    private val prefs = context.getSharedPreferences("look", Context.MODE_PRIVATE)
    private val _look = MutableStateFlow(Look.entries.firstOrNull { it.name == prefs.getString("look", null) } ?: Look.AUTO)
    val look: StateFlow<Look> = _look.asStateFlow()

    fun choose(look: Look) {
        prefs.edit { putString("look", look.name) }
        _look.value = look
    }
}

/** Sampled from the app icon: deep space navy and neon green. */
private val Dark = darkColorScheme(
    primary = Color(0xFF5CE07A),
    onPrimary = Color(0xFF00210D),
    primaryContainer = Color(0xFF0E5A2C),
    onPrimaryContainer = Color(0xFFB8FFC6),
    secondaryContainer = Color(0xFF0E5A2C),
    onSecondaryContainer = Color(0xFFB8FFC6),
    background = Color(0xFF010C27),
    onBackground = Color(0xFFE3ECFF),
    surface = Color(0xFF010C27),
    onSurface = Color(0xFFE3ECFF),
    surfaceVariant = Color(0xFF1F3A60),
    onSurfaceVariant = Color(0xFFA9B8D6),
    surfaceContainerLowest = Color(0xFF010C27),
    surfaceContainerLow = Color(0xFF071630),
    surfaceContainer = Color(0xFF071A34),
    surfaceContainerHigh = Color(0xFF132A4A),
    surfaceContainerHighest = Color(0xFF0D2140),
    outline = Color(0xFF5F7FA8),
    outlineVariant = Color(0xFF20406B),
    error = Color(0xFFFF8FA6),
    onError = Color(0xFF3D0014),
)

/** The light side of the same palette. */
private val Light = lightColorScheme(
    primary = Color(0xFF0F7A3C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F2D4),
    onPrimaryContainer = Color(0xFF06401E),
    secondaryContainer = Color(0xFFC9F2D4),
    onSecondaryContainer = Color(0xFF06401E),
    background = Color(0xFFF5F8FC),
    onBackground = Color(0xFF0A1A33),
    surface = Color(0xFFF5F8FC),
    onSurface = Color(0xFF0A1A33),
    surfaceVariant = Color(0xFFDBE5F1),
    onSurfaceVariant = Color(0xFF47597A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFEFF4FA),
    surfaceContainer = Color(0xFFEAF0F8),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    outline = Color(0xFF7F93B0),
    outlineVariant = Color(0xFFCFDBEA),
    error = Color(0xFFB3264A),
    onError = Color.White,
)

/** The colors that Material has no name for. */
@Immutable
data class Palette(
    val dark: Boolean,
    /** The header, and what is on it. */
    val head: Color, val onHead: Color, val onHeadMuted: Color, val bubble: Color, val eyes: Color,
    /** The same while the server is stopped. Grey, because nothing is happening there. */
    val asleepHead: Color, val onAsleepMuted: Color, val asleepBubble: Color, val asleepEyes: Color,
    /** For small things that are asleep, such as lines. */
    val asleep: Color,
    /** The same two everywhere, for texts that came in and went out. Checked for color blindness, and for contrast with the cards. */
    val received: Color, val sent: Color,
    /** What isn't singled out, and the empty part of a bar. */
    val rest: Color, val track: Color,
    /** Behind a symbol at the start of a row. */
    val tile: Color,
    /** Only for good and bad news, always with a symbol and a word. */
    val good: Color, val warn: Color,
)

private val DarkPalette = Palette(
    dark = true,
    head = Color(0xFF0C4A2A), onHead = Color(0xFFEAFFF0), onHeadMuted = Color(0xFFB4E6C4), bubble = Color.White, eyes = Color(0xFF0C4A2A),
    asleepHead = Color(0xFF464C59), onAsleepMuted = Color(0xFFD0D4DC), asleepBubble = Color(0xFFB7BCC8), asleepEyes = Color(0xFF30353F),
    asleep = Color(0xFF6E7687),
    received = Color(0xFF1F9FB0), sent = Color(0xFFA45CF0),
    rest = Color(0xFF5F7FA8), track = Color(0xFF1F3A60), tile = Color(0xFF17325A),
    good = Color(0xFF5CE07A), warn = Color(0xFFFBBF4A),
)

private val LightPalette = Palette(
    dark = false,
    head = Color(0xFF0F6B37), onHead = Color.White, onHeadMuted = Color(0xFFCDF3DA), bubble = Color.White, eyes = Color(0xFF0F6B37),
    asleepHead = Color(0xFF656C7A), onAsleepMuted = Color(0xFFECEEF2), asleepBubble = Color(0xFFDADDE4), asleepEyes = Color(0xFF454B57),
    asleep = Color(0xFF727A8A),
    received = Color(0xFF0E8FA3), sent = Color(0xFF8F4BE0),
    rest = Color(0xFF7F93B0), track = Color(0xFFDBE5F1), tile = Color(0xFFE9F0F8),
    good = Color(0xFF15803D), warn = Color(0xFFA16207),
)

/** LDS Companion, the companion app, has a header in the cyan of the icon, so that nobody mixes the two apps up. */
private val CompanionDarkPalette = DarkPalette.copy(head = Color(0xFF0B4F57), onHeadMuted = Color(0xFFB5E8EE), bubble = Color(0xFF6EE8F0), eyes = Color(0xFF04282D))
private val CompanionLightPalette = LightPalette.copy(head = Color(0xFF0B6470), onHeadMuted = Color(0xFFCBF1F5), bubble = Color(0xFF8FF0F6), eyes = Color(0xFF04383F))

/** Titles in the font of the website. Everything else is in the font of the phone. */
@OptIn(ExperimentalTextApi::class)
private val Titles = FontFamily(listOf(FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font(R.font.space_grotesk, it, variationSettings = FontVariation.Settings(FontVariation.weight(it.weight))) })

private val Type = Typography().run {
    copy(
        headlineSmall = headlineSmall.copy(fontFamily = Titles, fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontFamily = Titles, fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontFamily = Titles, fontWeight = FontWeight.SemiBold),
    )
}

private val LocalPalette = staticCompositionLocalOf { DarkPalette }

/** The [Palette] of the theme around it. */
val palette: Palette @Composable get() = LocalPalette.current

@Composable
fun Look.isDark(): Boolean = when (this) {
    Look.AUTO -> isSystemInDarkTheme()
    Look.DARK -> true
    Look.LIGHT -> false
}

@Composable
fun GatewayTheme(dark: Boolean, companion: Boolean = false, content: @Composable () -> Unit) {
    val colors = when {
        companion -> if (dark) CompanionDarkPalette else CompanionLightPalette
        else -> if (dark) DarkPalette else LightPalette
    }
    CompositionLocalProvider(LocalPalette provides colors) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
    }
}

/** [GatewayTheme] for a whole activity, with the bars of the system in fitting colors. */
@Composable
fun ComponentActivity.GatewayWindow(store: LookStore, companion: Boolean = false, content: @Composable () -> Unit) {
    val look by store.look.collectAsStateWithLifecycle()
    val dark = look.isDark()
    DisposableEffect(dark) {
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            // Always white symbols at the top: the header under them is dark in both looks.
            statusBarStyle = SystemBarStyle.dark(clear),
            navigationBarStyle = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear),
        )
        // What shows for a moment while the window changes its size.
        window.setBackgroundDrawable((if (dark) Dark else Light).background.toArgb().toDrawable())
        onDispose { }
    }
    GatewayTheme(dark, companion, content)
}
