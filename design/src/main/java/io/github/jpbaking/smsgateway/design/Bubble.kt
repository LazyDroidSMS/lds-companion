package io.github.jpbaking.smsgateway.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What the antenna of the bubble turns into, to show where in the app somebody is. */
enum class Pose { PLAIN, MESSAGES, STATISTICS, CONNECT, SETTINGS }

/** The speech bubble of the app icon. [asleep], it's grey, with its eyes closed. Only decoration: words next to it say the same. */
@Composable
fun Bubble(modifier: Modifier = Modifier, pose: Pose = Pose.PLAIN, asleep: Boolean = false, size: Dp = 64.dp) {
    val body = if (asleep) palette.asleepBubble else palette.bubble
    val eyes = if (asleep) palette.asleepEyes else palette.eyes
    Canvas(modifier.size(size)) {
        // Drawn on a square of 64.
        scale(this.size.width / 64f, Offset.Zero) {
            antenna(pose, body, asleep)
            drawPath(path("M20 19h24a14 14 0 0 1 0 28H31l-11 10v-10a14 14 0 0 1 0-28z"), body)
            if (asleep) {
                line("M19 32q5 5 10 0M36 32q5 5 10 0", eyes, 3.8f)
            } else {
                // It looks up at the chart.
                val y = if (pose == Pose.STATISTICS) 30.5f else 33f
                for (x in listOf(24f, 41f)) drawCircle(eyes, 4.2f, Offset(x, y))
            }
        }
    }
}

private fun DrawScope.antenna(pose: Pose, color: Color, asleep: Boolean) = when (pose) {
    Pose.PLAIN, Pose.CONNECT -> {
        line("M40 20l5-9", color, 3.5f)
        drawCircle(color, 4f, Offset(46.5f, 8.5f))
        // Asleep, it sends nothing.
        if (pose == Pose.CONNECT && !asleep) line("M38 3.5a10 10 0 0 0-1 8M55 3.5a10 10 0 0 1 1 8", color, 2.5f)
        Unit
    }
    // Somebody is typing.
    Pose.MESSAGES -> for (x in listOf(22f, 32f, 42f)) drawCircle(color, 3.2f, Offset(x, 11f))
    Pose.STATISTICS -> line("M22 15v3M33 9v9M44 4v14", color, 6f)
    Pose.SETTINGS -> {
        line("M24 4v14M40 4v14", color, 3f)
        drawCircle(color, 4.5f, Offset(24f, 12f))
        drawCircle(color, 4.5f, Offset(40f, 8f))
    }
}

private val paths = HashMap<String, Path>()

/** Only used on the main thread, so a plain map is enough. */
private fun path(data: String): Path = paths.getOrPut(data) { PathParser().parsePathString(data).toPath() }

private fun DrawScope.line(data: String, color: Color, width: Float) =
    drawPath(path(data), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
