package io.github.jpbaking.smsgateway.companion.manage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.jpbaking.smsgateway.companion.api.AdminStatus
import io.github.jpbaking.smsgateway.companion.api.TunnelStatus
import io.github.jpbaking.smsgateway.companion.ui.openHelp
import io.github.jpbaking.smsgateway.companion.ui.openUrl
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.SymbolTile
import io.github.jpbaking.smsgateway.design.Wrong
import io.github.jpbaking.smsgateway.design.bytes
import io.github.jpbaking.smsgateway.design.count
import io.github.jpbaking.smsgateway.design.many
import io.github.jpbaking.smsgateway.design.palette
import io.github.jpbaking.smsgateway.design.percent
import io.github.jpbaking.smsgateway.design.symbolSize
import io.github.jpbaking.smsgateway.design.wholeWidth
import kotlin.math.roundToInt

/** How things are. [connect] opens the page where most of what is wrong can be put right. */
@Composable
internal fun StatusCards(remote: Remote, status: AdminStatus, connect: () -> Unit) {
    Unprotected(status)
    UpdateCard(remote, status)
    Problems(status, connect)
    Today(status)
    Addresses(status)
    SimCards(status.sims, status.today.bySim, "today")
    ThePhone(status)
}

/** The admin page is on the internet, and nothing stands in front of it but its keys. */
@Composable
private fun Unprotected(status: AdminStatus) {
    if (!status.connection.cloudflare || status.connection.access) return
    val context = LocalContext.current
    Section("Anyone can open the admin page", Symbol.WARNING, tint = palette.warn) {
        Text("It's on the internet, and only its keys protect it. Put Cloudflare Access in front, which first checks who somebody is.")
        TextButton(onClick = { openHelp(context, "admin.md#protect-it-with-cloudflare-access") }) { Text("Show me how") }
    }
}

/** Only while there is an update, or one is going on. */
@Composable
private fun UpdateCard(remote: Remote, status: AdminStatus) {
    val update = status.update
    val context = LocalContext.current
    if (update.activity == "downloading" || update.activity == "installing") Box(Modifier.wholeWidth()) {
        Section("Updating LazyDroidSMS", Symbol.UPDATE) {
            Text(if (update.activity == "downloading") "Downloading\u2026" else "Installing. The phone is away for a few seconds.")
            val percent = update.percent
            if (percent == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth())
        }
    } else if (update.available != null) Box(Modifier.wholeWidth()) {
        Section("${update.available} is available", Symbol.UPDATE) {
            if (!update.alone) Muted("Somebody has to install it on the phone itself.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (update.alone) {
                    Button(enabled = !remote.busy, onClick = {
                        remote.ask(
                            "Update LazyDroidSMS on ${remote.name}?",
                            "The phone makes a backup, downloads the new version and installs it. The gateway is away for a few seconds.", "Update",
                        ) { remote.change { installUpdate() } }
                    }) { Text("Update") }
                }
                update.notesUrl?.takeIf { it.startsWith("https://") }?.let { notes -> TextButton(onClick = { openUrl(context, notes) }) { Text("What's new") } }
            }
        }
    }
}

@Composable
private fun Problems(status: AdminStatus, connect: () -> Unit) {
    if (status.problems.isEmpty()) return
    Section("Needs attention", Symbol.WARNING, tint = palette.warn) {
        for (problem in status.problems) Column {
            Text(problem.message)
            val fix = when (problem.id) {
                "tunnel-only" -> "Change who can connect"
                "no-keys" -> "Create an API key"
                "keys-to-review" -> "Review API keys"
                else -> null
            }
            if (fix != null) TextButton(onClick = connect) { Text(fix) }
        }
    }
}

@Composable
private fun Today(status: AdminStatus) = Section("Today", Symbol.TIME) {
    val today = status.today
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberTile(count(today.received.toLong()), "received", Symbol.RECEIVED, palette.received, Modifier.weight(1f))
        NumberTile(count(today.sent.toLong()), "sent", Symbol.SENT, palette.sent, Modifier.weight(1f))
        NumberTile(
            count(today.failed.toLong()), "failed",
            if (today.failed == 0) Symbol.GOOD else Symbol.FAILED,
            if (today.failed == 0) palette.good else MaterialTheme.colorScheme.error,
            Modifier.weight(1f),
        )
    }
    if (today.onTheWay > 0) Muted("${many(today.onTheWay.toLong(), "text")} still on the way.")
}

@Composable
private fun Addresses(status: AdminStatus) = Section("Reach the API at", Symbol.LINK) {
    val context = LocalContext.current
    if (!status.running) Muted("Nowhere while the server is stopped. Texts still arrive on the phone, but they aren't forwarded.")
    for (address in status.server.addresses) {
        val internet = address.from == "internet"
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SymbolTile(if (internet) Symbol.CLOUD else Symbol.NETWORK)
            Column(Modifier.weight(1f)) {
                SelectionContainer { Text(address.url, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
                Muted(if (internet) "From the internet" else "On the local network")
            }
            IconButton(onClick = { copy(context, "Address", address.url) }) {
                SymbolIcon(Symbol.COPY, Modifier.symbolSize(20.dp), "Copy the address", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (status.running && status.server.addresses.isEmpty()) Muted("Only apps on that phone can reach it.")
    if (status.tunnel.state != "off") Muted("Tunnel: ${inWords(status.tunnel)}")
}

private fun inWords(tunnel: TunnelStatus): String = when (tunnel.state) {
    "connected" -> "connected (${many(tunnel.connections.toLong(), "connection")} to Cloudflare)"
    "connecting" -> "connecting to Cloudflare\u2026"
    else -> tunnel.problem ?: tunnel.state
}

@Composable
private fun ThePhone(status: AdminStatus) = Section(status.phone.model, Symbol.PHONE, "Android ${status.phone.android}") {
    val phone = status.phone
    val usage = status.usage
    val battery = phone.batteryPercent
    if (battery != null) {
        Text(listOfNotNull("Battery $battery%", if (phone.charging == true) "charging" else null, phone.batteryCelsius?.let { "${it.roundToInt()} \u00b0C" }).joinToString(", "))
        if (battery < 20 && phone.charging != true) Wrong("The battery is almost empty.")
    }
    if ((phone.batteryCelsius ?: 0.0) >= HOT) Wrong("The battery is too hot. Put the phone somewhere cooler.")
    Muted("What the gateway needs right now:")
    val tint = MaterialTheme.colorScheme.primary
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberTile(usage.cpuPercent?.let(::percent) ?: NOTHING, "processor", Symbol.PROCESSOR, tint, Modifier.weight(1f))
        NumberTile(bytes(usage.memoryBytes), "memory", Symbol.MEMORY, tint, Modifier.weight(1f))
        NumberTile(usage.diskBytes?.let(::bytes) ?: NOTHING, "storage", Symbol.STORAGE, tint, Modifier.weight(1f))
    }
    if (usage.phoneFreeDiskBytes < LITTLE_STORAGE) Wrong("Only ${bytes(usage.phoneFreeDiskBytes)} of storage are left on the phone.")
}

private const val HOT = 45.0
private const val LITTLE_STORAGE = 1_000_000_000L
