package io.github.jpbaking.smsgateway.companion.manage

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.jpbaking.smsgateway.companion.api.AdminSettings
import io.github.jpbaking.smsgateway.companion.api.AdminStatus
import io.github.jpbaking.smsgateway.companion.api.GatewayUrl
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.companion.ui.SecretField
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.RadioOption
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.StateMark
import io.github.jpbaking.smsgateway.design.SwitchRow
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolRow
import io.github.jpbaking.smsgateway.design.Wrong
import io.github.jpbaking.smsgateway.design.inset
import io.github.jpbaking.smsgateway.design.many
import io.github.jpbaking.smsgateway.design.palette
import kotlinx.coroutines.delay

/** Who gets in, and which apps do. */
@Composable
internal fun ConnectCards(remote: Remote, status: AdminStatus, session: Session, openKey: (String) -> Unit) {
    val settings = remote.settings
    val keys = remote.keys
    val webhooks = remote.webhooks
    if (settings == null || keys == null || webhooks == null) {
        if (remote.problem == null) Waiting("One moment\u2026")
        return
    }
    KeysCard(remote, keys, session, openKey)
    WebhooksCard(remote, webhooks, keys, settings)
    ServerCard(remote, status, settings)
    TunnelCard(remote, status, settings)
    RetriesCard(remote, settings)
    StreamCard(remote, status, settings)
}

/** Texts of the gateway app, by the names of the API. */
private enum class ListenMode(val wire: String, val title: String, val detail: String, val effect: String) {
    TUNNEL(
        "tunnel", "Tunnel only", "Only the Cloudflare Tunnel and apps on the phone. Nothing on its Wi-Fi can connect.",
        "Devices on the phone's Wi-Fi lose access, and HTTPS isn't served. Only the tunnel and apps on the phone can connect.",
    ),
    LOCAL(
        "local", "Local network", "Devices on the phone's Wi-Fi, Ethernet or VPN, and the tunnel. Never over mobile data.",
        "Only devices on the local network can connect, and the tunnel. Mobile data and public addresses are refused.",
    ),
    ANYWHERE(
        "anywhere", "Anywhere", "No checks. If the phone has a public address, that means the internet.",
        "Anything that can reach the phone can connect, which can include the internet. Only the API key protects it.",
    ),
}

@Composable
private fun ServerCard(remote: Remote, status: AdminStatus, settings: AdminSettings) = Section("Who can connect", Symbol.PEOPLE) {
    val restarts = if (status.running) " The server restarts for that." else ""
    Column(Modifier.selectableGroup()) {
        for (mode in ListenMode.entries) RadioOption(settings.listenMode == mode.wire, mode.title, mode.detail) {
            if (settings.listenMode != mode.wire) {
                remote.ask("Change ${remote.name} to \"${mode.title}\"?", mode.effect + restarts, "Change") { remote.change { change("listenMode" to mode.wire) } }
            }
        }
    }
    if (settings.listenMode == ListenMode.LOCAL.wire && !status.knowsRoutes) {
        SettingSwitch(
            remote, Symbol.NETWORK, "Also allow Tailscale addresses", "allowTailscale", settings.allowTailscale,
            "100.64.0.0/10. Leave it off without Tailscale: mobile carriers use the same range. It goes for the admin page too.",
        )
    }
    HorizontalDivider()
    SettingField(
        remote, "HTTP port", "${settings.port}", if (settings.tunnel) "Change it at Cloudflare too, where the tunnel leads to it." else null, number = true,
    ) { port ->
        remote.ask(
            "Move the server on ${remote.name} to port $port?",
            "Apps that use port ${settings.port} lose access until you change it there. This app may be one of them.$restarts", "Move",
        ) { remote.change { change("port" to port.toInt()) } }
    }
    Muted((if (settings.httpsEnabled) "HTTPS is on, on port ${settings.httpsPort}. " else "HTTPS is off. ") + "It needs a certificate, so you set it up on the phone.")
}

private class TokenForm : Form {
    var token by mutableStateOf("")
}

@Composable
private fun TunnelCard(remote: Remote, status: AdminStatus, settings: AdminSettings) = Section("Cloudflare Tunnel", Symbol.CLOUD) {
    val tunnel = status.tunnel
    when (tunnel.state) {
        "off" -> StateMark("Off", null)
        "connecting" -> StateMark("Connecting", Symbol.TIME)
        "connected" -> StateMark("Connected", Symbol.GOOD)
        else -> StateMark("Not connected", Symbol.WARNING, palette.warn)
    }
    tunnel.problem?.let { Wrong(it) }
    if (status.connection.cloudflare) {
        Muted("You're connected through this tunnel. To switch it off or change its token, use the phone or its local network.")
    } else {
        SwitchRow(
            "Switched on", remote.stands("tunnel", settings.tunnel),
            { on ->
                if (!on) {
                    remote.switch("tunnel", false) { change("tunnel" to false) }
                } else {
                    remote.ask(
                        "Make the API of ${remote.name} public?",
                        "Anyone on the internet who has the tunnel's address can reach the API. Requests still need an API key, so keep your keys secret.", "Switch on",
                    ) { remote.switch("tunnel", true) { change("tunnel" to true) } }
                }
            },
            "Reach the API from the internet, without opening ports.", symbol = Symbol.WEBSITE,
        )
        SymbolRow(Symbol.KEY, if (settings.hasTunnelToken) "Token saved" else "No token yet", null) {
            TextButton(onClick = { remote.form = TokenForm() }) { Text(if (settings.hasTunnelToken) "Change" else "Enter") }
        }
    }
    if (status.knowsRoutes) {
        tunnel.apiHostname?.let { SymbolRow(Symbol.WEBSITE, "https://$it", "The API") }
        tunnel.adminHostname?.let { SymbolRow(Symbol.WEBSITE, "https://$it", "The admin page") }
        if (tunnel.state == "connected" && tunnel.apiHostname == null) {
            Muted("No hostname leads to the API yet. At Cloudflare, add a published application to this tunnel, with the service URL http://localhost:${settings.port}.")
        }
    } else SettingField(
        remote, "Public hostname", settings.tunnelHostname, "The one you gave it at Cloudflare. Only used to show the address.", placeholder = "sms.example.com",
    ) { host -> remote.change { change("tunnelHostname" to host) } }
    Log(remote)
    (remote.form as? TokenForm)?.let { TokenDialog(remote, it) }
}

/** Only asks for it while it's open. */
@Composable
private fun Log(remote: Remote) {
    var open by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }) { Text(if (open) "Hide the log" else "Show the log") }
    if (!open) return
    var lines by remember(remote) { mutableStateOf<List<String>?>(null) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, remote) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                remote.tunnelLog()?.let { lines = it }
                delay(3_000)
            }
        }
    }
    // Starts with the newest lines, which are at the end.
    val scroll = rememberScrollState(Int.MAX_VALUE)
    SelectionContainer(Modifier.fillMaxWidth().inset().heightIn(max = 260.dp).verticalScroll(scroll).padding(12.dp)) {
        Text(
            lines?.joinToString("\n")?.ifEmpty { "Nothing yet." } ?: "\u2026",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        )
    }
}

@Composable
private fun TokenDialog(remote: Remote, form: TokenForm) {
    val close = { remote.form = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Tunnel token") },
        text = {
            Column {
                SecretField(form.token, { form.token = it }, "Token", "The token or the whole install command from Cloudflare")
                if (GatewayUrl.isUnencrypted(remote.login.baseUrl)) Muted("This connection isn't encrypted. On a network you don't trust, enter it on the phone.")
            }
        },
        confirmButton = {
            TextButton(enabled = form.token.isNotBlank() && !remote.busy, onClick = {
                val text = form.token
                remote.change({ change("tunnelToken" to text) }) { close() }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun RetriesCard(remote: Remote, settings: AdminSettings) = Section("Webhook retries", Symbol.REFRESH) {
    Muted("A failed webhook is tried again after 10, 20, 40 seconds and so on, and then at this interval.")
    NumberField(remote, "Retry interval in seconds", "webhookRetrySeconds", settings.webhookRetrySeconds)
    NumberField(remote, "Give up after so many hours", "webhookRetryHours", settings.webhookRetryHours)
}

@Composable
private fun StreamCard(remote: Remote, status: AdminStatus, settings: AdminSettings) = Section("Event stream", Symbol.LIVE) {
    SettingSwitch(
        remote, Symbol.LIVE, "Serve the event stream", "eventStream", settings.eventStream,
        "Apps such as this one get new texts and updates at once, over a connection that stays open.",
    )
    if (settings.eventStream) Muted("${many(status.listeners.toLong(), "app")} listening right now.")
}
