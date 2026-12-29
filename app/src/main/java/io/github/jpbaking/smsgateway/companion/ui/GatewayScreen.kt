package io.github.jpbaking.smsgateway.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.GatewayClient
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.api.GatewayUrl
import io.github.jpbaking.smsgateway.companion.api.Tls
import io.github.jpbaking.smsgateway.companion.api.isCertificateProblem
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Page
import io.github.jpbaking.smsgateway.design.Panel
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.Wrong
import java.util.UUID
import kotlinx.coroutines.launch

private data class CertOffer(val fingerprint: String, val subject: String, val expires: String)

/** How to reach a phone, [current] or a new one. The first thing somebody sees in a new installation. */
@Composable
fun GatewayScreen(app: CompanionApp, current: Phone?, back: () -> Unit, saved: () -> Unit, forgotten: () -> Unit, restoreBackup: () -> Unit) {
    val context = LocalContext.current
    val sessions by app.sessions.state.collectAsStateWithLifecycle()
    val before = current?.gateway
    // What a new phone is called inside of the app. The same if somebody taps Save twice.
    val id = rememberSaveable { current?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(current?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(before?.baseUrl.orEmpty()) }
    var apiKey by rememberSaveable { mutableStateOf(before?.apiKey.orEmpty()) }
    var pin by rememberSaveable { mutableStateOf(before?.pinnedSha256.orEmpty()) }
    var accessClientId by rememberSaveable { mutableStateOf(before?.accessClientId.orEmpty()) }
    var accessClientSecret by rememberSaveable { mutableStateOf(before?.accessClientSecret.orEmpty()) }

    var accessExpanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var canSaveAnyway by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<CertOffer?>(null) }
    val scope = rememberCoroutineScope()

    fun buildPhone(): Phone? {
        val base = GatewayUrl.normalize(url)
        if (base == null) {
            error = "Enter the gateway's URL, e.g. https://sms.example.com or http://192.168.1.50:8080"
            return null
        }
        if (apiKey.isBlank()) {
            error = "Enter an API key. Create one in the gateway app under Connect → API keys."
            return null
        }
        val p = pin.takeIf { it.isNotBlank() }?.let {
            Tls.normalizeFingerprint(it) ?: run {
                error = "The fingerprint should be 64 hex digits (SHA-256), as the gateway shows it."
                return null
            }
        }
        val accessId = accessClientId.trim().takeIf { it.isNotEmpty() }
        val accessSecret = accessClientSecret.trim().takeIf { it.isNotEmpty() }
        if ((accessId == null) != (accessSecret == null)) {
            error = "Enter both the Cloudflare Access client ID and client secret, or leave both empty."
            accessExpanded = true
            return null
        }
        val phone = Phone(id, name.trim().ifEmpty { null }, GatewayConfig(base, apiKey.trim(), p, accessId, accessSecret))
        app.sessions.phones.problem(phone)?.let {
            error = it
            return null
        }
        return phone
    }

    fun save(phone: Phone) {
        runCatching { app.sessions.update { it.with(phone) } }
            .onSuccess { saved() }
            .onFailure { error = "Android couldn't encrypt the key, so nothing was saved. Restart this phone and try again." }
    }

    fun testAndSave() {
        val phone = buildPhone() ?: return
        val cfg = phone.gateway
        url = cfg.baseUrl
        error = null
        canSaveAnyway = false
        scope.launch {
            busy = true
            try {
                val client = GatewayClient(cfg)
                client.sims() // Needs the key, so this checks the key as well as the address.
                save(phone)
            } catch (e: Exception) {
                if (e.isCertificateProblem() && cfg.baseUrl.startsWith("https://")) {
                    runCatching { GatewayClient.fetchCertificate(cfg.baseUrl) }
                        .onSuccess { cert ->
                            offer = CertOffer(
                                Tls.fingerprint(cert),
                                cert.subjectX500Principal.name,
                                java.text.DateFormat.getDateInstance().format(cert.notAfter),
                            )
                        }
                        .onFailure { error = "The certificate isn't trusted, and couldn't be read: ${it.message}" }
                } else {
                    error = e.message ?: e.javaClass.simpleName
                    canSaveAnyway = true
                }
            } finally {
                busy = false
            }
        }
    }

    Page(header = {
        Header(
            current?.title ?: if (sessions.all.isEmpty()) "Connect" else "Another phone",
            "The phone with LazyDroidSMS",
            Pose.CONNECT, back = back, help = { openHelp(context, "companion.md#set-up") },
        )
    }) {
        if (app.phoneStore.lost && sessions.all.isEmpty()) Wrong("This phone can no longer read the saved connection. Enter it again, or restore a backup.")
        Section("Connection", Symbol.LINK) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Gateway URL") },
                placeholder = { Text("https://sms.example.com") },
                supportingText = { Text("Shown on the gateway's Status page, or your Cloudflare Tunnel address.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            if (GatewayUrl.normalize(url)?.let(GatewayUrl::isUnencrypted) == true) {
                Wrong(
                    "This address isn't encrypted (http://). Anyone on the same network can read the API key " +
                        "and your messages. Turn on HTTPS in the gateway app (Connect → Server) and use the " +
                        "https:// address, or only use this on a network you trust.",
                )
            }
            SecretField(apiKey, { apiKey = it }, "API key", "Give this phone its own key in the gateway app, so you can revoke it alone.")
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(Phone.MAX_NAME) },
                label = { Text("Name, if you like") },
                placeholder = { Text("Office") },
                supportingText = { Text("What this app calls the phone. It helps to tell several apart.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Section("Cloudflare Access", Symbol.LOCK, action = {
            TextButton(onClick = { accessExpanded = !accessExpanded }) { Text(if (accessExpanded) "Hide" else "Show") }
        }) {
            Muted(
                if (!accessExpanded && accessClientId.isNotBlank() && accessClientSecret.isNotBlank()) "Service token configured"
                else "Only if the gateway's URL is protected by Cloudflare Access with a service token.",
            )
            if (accessExpanded) {
                OutlinedTextField(
                    value = accessClientId,
                    onValueChange = { accessClientId = it },
                    label = { Text("Client ID") },
                    placeholder = { Text("xxxxxxxx.access") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SecretField(accessClientSecret, { accessClientSecret = it }, "Client secret")
                if (accessClientId.isNotBlank() || accessClientSecret.isNotBlank()) {
                    TextButton(onClick = {
                        accessClientId = ""
                        accessClientSecret = ""
                    }) { Text("Clear service token") }
                }
            }
        }

        Section("Self-signed certificate", Symbol.PAGE) {
            Muted(
                "Only for a gateway serving HTTPS with its own self-signed certificate. Paste the SHA-256 " +
                    "fingerprint from the gateway's Connect → Server → Certificate, or leave it empty: if " +
                    "the certificate isn't trusted, Save shows its fingerprint to compare and trust.",
            )
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text("Trusted fingerprint (SHA-256)") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth(),
            )
            if (pin.isNotBlank()) {
                TextButton(onClick = { pin = "" }) { Text("Stop trusting it") }
            }
        }

        Panel {
            error?.let { Wrong(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = ::testAndSave, enabled = !busy) { Text(if (busy) "Connecting…" else "Save") }
                if (canSaveAnyway) {
                    OutlinedButton(onClick = { buildPhone()?.let(::save) }, enabled = !busy) { Text("Save anyway") }
                }
                if (sessions.all.isEmpty()) {
                    TextButton(onClick = restoreBackup, enabled = !busy) { Text("Restore a backup") }
                }
            }
            Muted(
                "For live updates, turn on Connect → Event stream in the gateway app. Without it, this app " +
                    "refreshes every 15 seconds while it's open. Nothing is fetched while the app is closed. " +
                    "It never reads or sends this phone's own SMS.",
            )
        }
        if (current != null) {
            Panel { TextButton(onClick = { forgetting = true }, enabled = !busy) { Text("Forget this phone", color = MaterialTheme.colorScheme.error) } }
        }
    }

    if (current != null && forgetting) {
        AlertDialog(
            onDismissRequest = { forgetting = false },
            title = { Text("Forget ${current.title}?") },
            text = {
                Text(
                    "Its conversations disappear from this app. They stay on the gateway phone. The API key still works: to end " +
                        "that, revoke it there under Connect → API keys.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    forgetting = false
                    app.sessions.update { it.without(current.id) }
                    forgotten()
                }) { Text("Forget", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { forgetting = false }) { Text("Cancel") } },
        )
    }

    offer?.let { o ->
        AlertDialog(
            onDismissRequest = { offer = null },
            title = { Text("Trust this certificate?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("The gateway's certificate isn't signed by a known authority. Trust it only if this fingerprint matches the one in the gateway app (Connect → Server → Certificate).")
                    Text(o.fingerprint, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    Text("${o.subject}\nValid until ${o.expires}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pin = o.fingerprint
                    offer = null
                    testAndSave()
                }) { Text("Trust") }
            },
            dismissButton = { TextButton(onClick = { offer = null }) { Text("Cancel") } },
        )
    }
}

/** A field for something that others shouldn't see over somebody's shoulder. */
@Composable
private fun SecretField(value: String, onChange: (String) -> Unit, label: String, detail: String? = null) {
    var show by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        supportingText = detail?.let { { Text(it) } },
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } },
        modifier = Modifier.fillMaxWidth(),
    )
}
