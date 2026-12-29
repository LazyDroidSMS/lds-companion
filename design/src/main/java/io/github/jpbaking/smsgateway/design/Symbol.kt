package io.github.jpbaking.smsgateway.design

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** All icons: lines of 2 on a square of 24, with round ends. */
enum class Symbol(private val path: String) {
    WEBSITE("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18M3 12h18M12 3c-5 5-5 13 0 18M12 3c5 5 5 13 0 18"),
    STATISTICS("M4 20h16M7 16v-5M12 16V5M17 16V8"),
    LINK("M10 14a4 4 0 0 0 5.7 0l3.3-3.3A4 4 0 0 0 13.3 5L12 6.3M14 10a4 4 0 0 0-5.7 0L5 13.3a4 4 0 0 0 5.7 5.7l1.3-1.3"),
    SETTINGS("M4 7h8M18 7h2M15 4.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5M4 17h2M12 17h8M9 14.5a2.5 2.5 0 1 1 0 5 2.5 2.5 0 0 1 0-5"),
    PEOPLE("M9 4.5a3.5 3.5 0 1 1 0 7 3.5 3.5 0 0 1 0-7M2.5 20c0-3.5 2.5-5.5 6.5-5.5s6.5 2 6.5 5.5M16 5a3.3 3.3 0 0 1 0 6.3M18 15c2.3 0.7 3.5 2.5 3.5 5"),
    PERSON("M12 4.5a3.75 3.75 0 1 1 0 7.5 3.75 3.75 0 0 1 0-7.5M5 20c0-3.5 2.8-5.5 7-5.5s7 2 7 5.5"),
    PAGE("M6 3h8l4 4v14H6zM14 3v4h4M9 12h6M9 16h6"),
    PROCESSOR("M7 7h10v10H7zM10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4"),
    MEMORY("M3 7h18v9H3zM7 10.5v2M12 10.5v2M17 10.5v2M6 16v3M12 16v3M18 16v3"),
    STORAGE("M12 3.5c4.4 0 8 1.3 8 3s-3.6 3-8 3-8-1.3-8-3 3.6-3 8-3M4 6.5v11c0 1.7 3.6 3 8 3s8-1.3 8-3v-11M4 12c0 1.7 3.6 3 8 3s8-1.3 8-3"),
    ADD("M12 5v14M5 12h14"),
    COPY("M9 9h11v11H9zM5 15H4V4h11v1"),
    NETWORK("M3 9.5c5-4.5 13-4.5 18 0M6.5 13.5c3-2.7 8-2.7 11 0M12 18h0.01"),
    CLOUD("M7 18a4.5 4.5 0 0 1-0.5-9A6 6 0 0 1 18 9.5 4.3 4.3 0 0 1 17.5 18z"),
    GOOD("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18M8 12.2l2.8 2.8L16 9.5"),
    WARNING("M12 4l9.5 16h-19zM12 10v4M12 17h0.01"),
    FAILED("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18M9 9l6 6M15 9l-6 6"),
    STOP("M7 7h10v10H7z"),
    START("M8 5l11 7-11 7z"),
    REFRESH("M20 11a8 8 0 0 0-14.5-3.5L3 10M3 5v5h5M4 13a8 8 0 0 0 14.5 3.5L21 14M21 19v-5h-5"),
    SAVE("M12 15V4M7.5 8.5L12 4l4.5 4.5M5 14v6h14v-6"),
    PHONE("M7 3h10v18H7zM11 18h2"),
    TIME("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18M12 7v5l3.5 2"),
    LOOK("M20 14.5A8.5 8.5 0 0 1 9.5 4 8.5 8.5 0 1 0 20 14.5z"),
    MORE("M9 5l7 7-7 7"),
    UPDATE("M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18M12 16V8M8.5 11.5L12 8l3.5 3.5"),
    BACK("M19 12H5M11 6l-6 6 6 6"),
    POWER("M12 3v8M7 6.5a8 8 0 1 0 10 0"),
    OVERVIEW("M4 11l8-7 8 7v9H4z"),
    KEY("M8 11a4 4 0 1 1 0 8 4 4 0 0 1 0-8M11 12.2L20 4M16 7.5l3 3"),
    GUIDE("M12 6c-2-1.5-5-2-8-1.5v13c3-0.5 6 0 8 1.5 2-1.5 5-2 8-1.5v-13c-3-0.5-6 0-8 1.5M12 6v13"),
    MESSAGES("M4 5h16v11H10l-5 4v-4H4zM8 9h8M8 12h5"),
    RECEIVED("M17 7L7 17M7 9v8h8"),
    SENT("M7 17L17 7M9 7h8v8"),
    SEND("M4 5l17 7-17 7 3-7zM7 12h7"),
    TICK("M5 12.5l4.5 4.5L19 7"),
    WEBHOOK("M12 4a3.5 3.5 0 0 1 3 5.3l-3 5M8.5 7.5A3.5 3.5 0 0 1 12 4M7 13a3.5 3.5 0 1 0 3.5 4H17M15.5 14a3.5 3.5 0 1 1 0.5 6"),
    LOCK("M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3"),
    LIVE("M12 11.5v1M8 8.5a5 5 0 0 0 0 7M16 8.5a5 5 0 0 1 0 7M5 5.5a9 9 0 0 0 0 13M19 5.5a9 9 0 0 1 0 13"),
    SIM("M7 3h7l4 4v14H7zM10 12h5v5h-5z"),
    HELP("M9 9a3 3 0 1 1 4.5 2.6c-1 0.6-1.5 1.2-1.5 2.4M12 17.5h0.01M12 3a9 9 0 1 1 0 18 9 9 0 0 1 0-18"),
    DELETE("M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13M10.5 11v5M13.5 11v5"),
    ;

    val image: ImageVector by lazy {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            addPathNodes(path), stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
}

/** With words next to it, a symbol needs no [description]. */
@Composable
fun SymbolIcon(symbol: Symbol, modifier: Modifier = Modifier, description: String? = null, tint: Color = LocalContentColor.current) =
    Icon(symbol.image, description, modifier, tint)
