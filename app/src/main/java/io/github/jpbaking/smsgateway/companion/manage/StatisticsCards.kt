package io.github.jpbaking.smsgateway.companion.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jpbaking.smsgateway.companion.api.AdminSim
import io.github.jpbaking.smsgateway.companion.api.AdminStatus
import io.github.jpbaking.smsgateway.companion.api.SimTexts
import io.github.jpbaking.smsgateway.companion.api.Statistics
import io.github.jpbaking.smsgateway.companion.api.StatisticsColumn
import io.github.jpbaking.smsgateway.companion.api.Tally
import io.github.jpbaking.smsgateway.companion.api.Usage
import io.github.jpbaking.smsgateway.design.FittingText
import io.github.jpbaking.smsgateway.design.Legend
import io.github.jpbaking.smsgateway.design.Moment
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.NumberRow
import io.github.jpbaking.smsgateway.design.NumberStyle
import io.github.jpbaking.smsgateway.design.Part
import io.github.jpbaking.smsgateway.design.Range
import io.github.jpbaking.smsgateway.design.RankBar
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Segments
import io.github.jpbaking.smsgateway.design.SplitBar
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.TimeChart
import io.github.jpbaking.smsgateway.design.bytes
import io.github.jpbaking.smsgateway.design.count
import io.github.jpbaking.smsgateway.design.many
import io.github.jpbaking.smsgateway.design.palette
import io.github.jpbaking.smsgateway.design.percent
import io.github.jpbaking.smsgateway.design.symbolSize
import io.github.jpbaking.smsgateway.design.wholeWidth

// The same cards as in the gateway app, with numbers that it has already added up.

@Composable
internal fun StatisticsCards(remote: Remote, status: AdminStatus, range: Range, choose: (Range) -> Unit) {
    Box(Modifier.wholeWidth()) { Segments(Range.entries.map { it to it.title }, range, onSelect = choose) }
    // For a moment, the numbers can still be those of the range before.
    val stats = remote.statistics?.takeIf { it.range == range.name.lowercase() }
    if (stats == null) {
        if (remote.problem == null) Box(Modifier.wholeWidth()) { Waiting("Adding up\u2026") }
        return
    }
    TextsCard(stats)
    ArrivedCard(stats)
    KeysCard(stats.byKey)
    SimCards(status.sims, stats.bySim, "in ${range.title}")
    FailuresCard(stats.failures)
    UsageCard(status.usage)
    UsageOverTime(stats.columns)
    if (range != Range.DAY && stats.retentionDays in 1..<range.columns) {
        Muted("Messages are only kept for ${many(stats.retentionDays.toLong(), "day")}, so older ones aren't in these numbers.", Modifier.wholeWidth())
    }
}

private enum class Metric(val title: String, val symbol: Symbol, val all: (Statistics) -> Int, val one: (StatisticsColumn) -> Int) {
    SENT("Sent", Symbol.SENT, Statistics::sent, StatisticsColumn::sent),
    RECEIVED("Received", Symbol.RECEIVED, Statistics::received, StatisticsColumn::received),
    FAILED("Failed", Symbol.FAILED, Statistics::failed, StatisticsColumn::failed),
    PARTS("SMS parts sent", Symbol.PAGE, Statistics::parts, StatisticsColumn::parts),
}

/** Each number is also the button that shows it in the chart. */
@Composable
private fun TextsCard(stats: Statistics) = Section("Texts", Symbol.STATISTICS) {
    var metric by rememberSaveable { mutableStateOf(Metric.SENT) }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in Metric.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (one in pair) MetricTile(one, count(one.all(stats).toLong()), one == metric, Modifier.weight(1f)) { metric = one }
        }
    }
    val color = when (metric) {
        Metric.SENT -> palette.sent
        Metric.RECEIVED -> palette.received
        Metric.FAILED -> MaterialTheme.colorScheme.error
        Metric.PARTS -> palette.rest
    }
    TimeChart(metric.title, stats.columns.map { Moment(it.name, it.short, metric.one(it).toDouble()) }, whole = true, color = color) { count(it.toLong()) }
}

@Composable
private fun MetricTile(metric: Metric, number: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SymbolIcon(metric.symbol, Modifier.symbolSize(22.dp), tint = if (selected) scheme.onPrimaryContainer else scheme.primary)
            Column {
                Text(number, style = NumberStyle, maxLines = 1)
                FittingText(metric.title, 13.sp)
            }
        }
    }
}

@Composable
private fun ArrivedCard(stats: Statistics) {
    if (stats.outgoing == 0) return
    val error = MaterialTheme.colorScheme.error
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val noReport = stats.sent - stats.delivered
    Section("Did they arrive?", Symbol.SEND, many(stats.outgoing.toLong(), "text")) {
        SplitBar(
            listOf(Part(palette.good, stats.delivered.toDouble()), Part(palette.rest, noReport.toDouble()), Part(error, stats.failed.toDouble())),
            whole = stats.outgoing.toDouble(),
        )
        Outcome("Delivered", Symbol.GOOD, palette.good, stats.delivered)
        Outcome("Sent, no report", Symbol.TICK, quiet, noReport)
        Outcome("Failed", Symbol.FAILED, error, stats.failed)
        if (stats.onTheWay > 0) Outcome("On the way", Symbol.TIME, quiet, stats.onTheWay)
        if (noReport > 0) Muted("Not every carrier says when a text has arrived.")
    }
}

@Composable
private fun Outcome(name: String, symbol: Symbol, color: Color, number: Int) = Row(
    Modifier.semantics(mergeDescendants = true) { },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    SymbolIcon(symbol, Modifier.symbolSize(20.dp), tint = color)
    Text(name, Modifier.weight(1f))
    Text(count(number.toLong()), style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"))
}

@Composable
private fun KeysCard(keys: List<Tally>) {
    if (keys.isEmpty()) return
    Section("Sent by", Symbol.KEY, "API key") {
        val most = keys.maxOf(Tally::count).coerceAtLeast(1)
        for (key in keys.take(MOST_KEYS)) Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            NumberRow(key.name ?: "Unknown", count(key.count.toLong()), null)
            RankBar(key.count.toDouble() / most, palette.sent)
        }
        val others = keys.drop(MOST_KEYS)
        if (others.isNotEmpty()) NumberRow(many(others.size.toLong(), "other key"), count(others.sumOf(Tally::count).toLong()), null)
    }
}

private const val MOST_KEYS = 8

@Composable
private fun FailuresCard(failures: List<Tally>) {
    if (failures.isEmpty()) return
    Section("Why texts failed", Symbol.WARNING, tint = palette.warn) {
        for (failure in failures) NumberRow(failure.name ?: "Unknown", count(failure.count.toLong()), null)
    }
}

/** Each SIM with what went through it. [used] can also know a SIM that isn't in the phone any more. */
@Composable
internal fun SimCards(sims: List<AdminSim>, used: List<SimTexts>, period: String) = Section("SIM cards", Symbol.SIM) {
    if (sims.isEmpty()) Text("No active SIM cards found, or the app may not look for them.")
    sims.forEachIndexed { i, sim ->
        if (i > 0) HorizontalDivider()
        SimRow(
            "${sim.slot + 1}",
            sim.carrierName ?: sim.displayName ?: "SIM ${sim.slot + 1}",
            listOfNotNull(sim.number, if (sim.isDefaultSms) "used by default" else null, "simSlot ${sim.slot}", "subscriptionId ${sim.subscriptionId}").joinToString(", "),
            used.firstOrNull { it.slot == sim.slot }, period,
        )
    }
    for (gone in used.filter { one -> sims.none { it.slot == one.slot } }) {
        HorizontalDivider()
        val number = gone.slot?.let { "${it + 1}" }
        SimRow(number ?: "?", number?.let { "SIM $it" } ?: "Unknown SIM", if (number == null) "Android didn't say which one" else "Not in the phone right now", gone, period)
    }
    if (used.any { it.received + it.sent > 0 }) Legend(palette.received to "Received", palette.sent to "Sent")
}

@Composable
private fun SimRow(number: String, name: String, detail: String, used: SimTexts?, period: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // One corner is cut more than the others, like that of a SIM card.
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(9.dp, 16.dp, 9.dp, 9.dp)).background(palette.tile),
                Alignment.Center,
            ) { Text(number, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Muted(detail)
            }
        }
        val received = used?.received ?: 0
        val sent = used?.sent ?: 0
        if (received + sent > 0) SplitBar(listOf(Part(palette.received, received.toDouble()), Part(palette.sent, sent.toDouble())))
        Muted("${count(received.toLong())} received, ${count(sent.toLong())} sent $period")
    }
}

/** What the gateway needs right now, next to all the rest of the phone. */
@Composable
private fun UsageCard(usage: Usage) = Section("What the app needs", Symbol.PHONE, "Right now") {
    Need(Symbol.PROCESSOR, "Processor", usage.cpuPercent?.let(::percent) ?: "Measuring\u2026")
    SplitBar(listOf(Part(MaterialTheme.colorScheme.primary, usage.cpuPercent ?: 0.0)), whole = 100.0)
    Need(Symbol.MEMORY, "Memory", "${bytes(usage.memoryBytes)} of ${bytes(usage.phoneMemoryBytes)}")
    Shares(usage.memoryBytes, usage.phoneMemoryBytes, usage.phoneFreeMemoryBytes)
    usage.diskBytes?.let { disk ->
        Need(Symbol.STORAGE, "Storage", "${bytes(disk)} of ${bytes(usage.phoneDiskBytes)}")
        Shares(disk, usage.phoneDiskBytes, usage.phoneFreeDiskBytes)
    }
    Legend(MaterialTheme.colorScheme.primary to "LazyDroidSMS", palette.rest to "Everything else", palette.track to "Free")
}

@Composable
private fun Need(symbol: Symbol, name: String, number: String) = Row(
    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    SymbolIcon(symbol, Modifier.symbolSize(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(name, Modifier.weight(1f))
    Text(number, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Shares(app: Long, whole: Long, free: Long) = SplitBar(
    listOf(Part(MaterialTheme.colorScheme.primary, app.toDouble()), Part(palette.rest, (whole - free - app).coerceAtLeast(0).toDouble())),
    whole.toDouble(),
)

private enum class Resource(val title: String, val of: (StatisticsColumn) -> Double?) {
    PROCESSOR("Processor", StatisticsColumn::cpuPercent),
    MEMORY("Memory", StatisticsColumn::memoryBytes),
    STORAGE("Storage", StatisticsColumn::diskBytes),
}

@Composable
private fun UsageOverTime(columns: List<StatisticsColumn>) = Section("What it needed over time", Symbol.TIME) {
    var resource by rememberSaveable { mutableStateOf(Resource.PROCESSOR) }
    if (columns.all { it.memoryBytes == null }) {
        Muted("Nothing yet. While the server runs, this is measured every 5 minutes.")
        return@Section
    }
    Segments(Resource.entries.map { it to it.title }, resource, inset = true) { resource = it }
    TimeChart(
        resource.title, columns.map { Moment(it.name, it.short, resource.of(it)) },
        whole = false, color = MaterialTheme.colorScheme.primary, line = true,
    ) { if (resource == Resource.PROCESSOR) percent(it) else bytes(it.toLong()) }
    Muted("On average. Measured every 5 minutes while the server runs.")
}
