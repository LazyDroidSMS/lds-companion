package io.github.jpbaking.smsgateway.companion.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.jpbaking.smsgateway.companion.contacts.Contact
import io.github.jpbaking.smsgateway.companion.sync.LinkState
import io.github.jpbaking.smsgateway.design.Bubble
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.palette
import io.github.jpbaking.smsgateway.design.symbolSize
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val avatarColors = listOf(
    Color(0xFF3B1B66), Color(0xFF0E5A2C), Color(0xFF0B4F57), Color(0xFF5A2E0E),
    Color(0xFF5A0E3B), Color(0xFF1B3B66), Color(0xFF4A4A0E), Color(0xFF2E0E5A),
)

/** A contact's photo, or their initial on a colour picked from [key], or a person icon. */
@Composable
fun Avatar(key: String, contact: Contact?, size: Dp = 44.dp) {
    val context = LocalContext.current
    val photo by produceState<ImageBitmap?>(null, contact?.photoUri) {
        value = contact?.photoUri?.let { loadPhoto(context, it) }
    }
    val bg = avatarColors[Math.floorMod(key.hashCode(), avatarColors.size)]
    Box(
        Modifier.size(size).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        val p = photo
        val initial = contact?.name?.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()
        when {
            p != null -> Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
            initial != null -> Text(initial.toString(), style = MaterialTheme.typography.titleMedium, color = Color.White)
            else -> SymbolIcon(Symbol.PERSON, Modifier.symbolSize(size * 0.55f), tint = Color.White)
        }
    }
}

private suspend fun loadPhoto(context: Context, uri: String): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
    }.getOrNull()
}

private fun zoned(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())

private fun pattern(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton))

fun formatTime(context: Context, millis: Long): String =
    DateFormat.getTimeFormat(context).format(java.util.Date(millis))

/** For the conversation list: the time today, the weekday this week, else the date. */
fun formatShort(context: Context, millis: Long): String {
    val then = zoned(millis)
    val today = LocalDate.now()
    val days = ChronoUnit.DAYS.between(then.toLocalDate(), today)
    return when {
        days <= 0L -> formatTime(context, millis)
        days < 7L -> then.format(pattern("EEE"))
        then.year == today.year -> then.format(pattern("MMMd"))
        else -> then.format(pattern("yMMMd"))
    }
}

/** For the day separators in a conversation. */
fun formatDay(millis: Long): String {
    val day = zoned(millis).toLocalDate()
    val today = LocalDate.now()
    return when {
        day == today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        day.year == today.year -> zoned(millis).format(pattern("EEEEMMMMd"))
        else -> zoned(millis).format(pattern("yMMMMd"))
    }
}

fun isSameDay(a: Long, b: Long): Boolean = zoned(a).toLocalDate() == zoned(b).toLocalDate()

/** What the header says about the connection. */
fun LinkState.words(): String = when (this) {
    LinkState.NotConfigured -> "Not set up yet"
    LinkState.Connecting -> "Connecting…"
    LinkState.Live -> "Connected to the gateway"
    LinkState.Polling -> "Connected, without live updates"
    is LinkState.Offline -> "Not connected to the gateway"
}

/** Whether headers are grey: nothing comes in, and nothing can go out. */
val LinkState.asleep: Boolean get() = this is LinkState.Offline || this == LinkState.NotConfigured

/** Under the header: says when the app isn't live, and what to do about it. */
@Composable
fun LinkNotice(state: LinkState, openGateway: () -> Unit) {
    when (state) {
        LinkState.Live, LinkState.NotConfigured -> Unit
        LinkState.Connecting -> LinearProgressIndicator(Modifier.fillMaxWidth())
        LinkState.Polling -> Notice(
            "No live updates, so this refreshes every 15 seconds. In the gateway app, turn on " +
                "Connect → Event stream, and give this phone's API key the \"Follow the event stream\" permission.",
            Symbol.LIVE,
        )
        is LinkState.Offline -> Notice(
            text = when {
                state.authFailed -> "The gateway didn't accept the API key."
                state.certProblem -> "The gateway's certificate isn't trusted."
                else -> "Can't reach the gateway: ${state.message}. Retrying…"
            },
            symbol = Symbol.WARNING,
            error = true,
            action = if (state.authFailed || state.certProblem) "Settings" else null,
            onAction = openGateway,
        )
    }
}

/** A small card above a list, with something to know or to do. */
@Composable
fun Notice(text: String, symbol: Symbol, error: Boolean = false, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.readable().padding(horizontal = 14.dp).padding(top = 12.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).heightIn(min = 48.dp)
            .padding(start = 16.dp, end = if (action == null) 16.dp else 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SymbolIcon(symbol, Modifier.symbolSize(20.dp), tint = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Text(text, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** Lines of full width would be hard to read on a tablet or an unfolded phone. */
fun Modifier.readable(): Modifier = widthIn(max = 720.dp).fillMaxWidth()

/** Row [index] of [count] rows that look like one card together. A real card would have to be built as a whole, however long the list is. */
@Composable
fun Modifier.cardRow(index: Int, count: Int): Modifier {
    val top = if (index == 0) 20.dp else 0.dp
    val bottom = if (index == count - 1) 20.dp else 0.dp
    return readable().padding(horizontal = 14.dp).clip(RoundedCornerShape(top, top, bottom, bottom)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
}

/** The line between two of them. */
@Composable
fun RowLine(index: Int) {
    if (index > 0) HorizontalDivider(Modifier.padding(start = 76.dp, end = 16.dp))
}

@Composable
fun EmptyState(title: String, body: String? = null, modifier: Modifier = Modifier, asleep: Boolean = false) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // On a head of its own color, as the bubble is too light for a light background.
        Box(Modifier.size(96.dp).clip(CircleShape).background(if (asleep) palette.asleepHead else palette.head), Alignment.Center) {
            Bubble(pose = Pose.MESSAGES, asleep = asleep)
        }
        Spacer(Modifier.size(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.size(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}
