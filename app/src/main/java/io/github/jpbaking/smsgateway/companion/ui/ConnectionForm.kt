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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.jpbaking.smsgateway.companion.api.AdminClient
import io.github.jpbaking.smsgateway.companion.api.GatewayClient
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.api.GatewayUrl
import io.github.jpbaking.smsgateway.companion.api.Tls
import io.github.jpbaking.smsgateway.companion.api.isCertificateProblem
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Panel
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.Wrong
import kotlinx.coroutines.launch

private data class CertOffer(val fingerprint: String, val subject: String, val expires: String)

/** What differs between the two connections that a phone can have. */
internal enum class ConnectionKind(
    val address: String,
    val addressExample: String,
    val addressDetail: String,
    val addressMissing: String,
    val unencrypted: String,
    val key: String,
    val keyDetail: String,
    val keyMissing: String,
    /** How the keys of the other kind start, and what to say about one. */
    val otherKey: String,
    val otherKeyProblem: String,
    /** Where the gateway app shows the certificate. */
    val certificate: String,
    /** Asks for something that needs the key. So this checks the key as well as the address. */
    val check: suspend (GatewayConfig) -> Unit,
) {
    MESSAGES(
        address = "Gateway URL",
        addressExample = "https://sms.example.com",
        addressDetail = "Shown on the gateway's Status page, or your Cloudflare Tunnel address.",
        addressMissing = "Enter the gateway's URL, e.g. https://sms.example.com or http://192.168.1.50:8080",
        unencrypted = "This address isn't encrypted (http://). Anyone on the same network can read the API key and your messages. Turn on " +
            "HTTPS in the gateway app (Connect \u2192 Server) and use the https:// address, or only use this on a network you trust.",
        key = "API key",
        keyDetail = "Give this phone its own key in the gateway app, so you can revoke it alone.",
        keyMissing = "Enter an API key. Create one in the gateway app under Connect \u2192 API keys.",
        otherKey = "sga-",
        otherKeyProblem = "This is an admin key. For messages, create an API key in the gateway app under Connect \u2192 API keys.",
        certificate = "Connect \u2192 Server \u2192 Certificate",
        check = { GatewayClient(it).sims() },
    ),
    MANAGE(
        address = "Address of the admin page",
        addressExample = "http://192.168.1.50:8088",
        addressDetail = "Shown in the gateway app under Connect \u2192 Admin page, where you also switch it on.",
        addressMissing = "Enter the address of the admin page, e.g. http://192.168.1.50:8088",
        unencrypted = "This address isn't encrypted (http://). Anyone on the same network can read the admin key, and take over the gateway " +
            "with it. Turn on HTTPS in the gateway app (Connect \u2192 Admin page), or only use this on a network you trust.",
        key = "Admin key",
        keyDetail = "Not an API key: admin keys start with sga-. Create one just for this phone under Connect \u2192 Admin page.",
        keyMissing = "Enter an admin key. Create one in the gateway app under Connect \u2192 Admin page.",
        otherKey = "sgw_",
        otherKeyProblem = "This is an API key. To manage the phone, create an admin key in the gateway app under Connect \u2192 Admin page.",
        certificate = "Connect \u2192 Admin page",
        check = { AdminClient(it).check() },
    ),
}

/**
 * The cards of a page that asks how to reach a phone. [start] is what the fields begin with, [more] goes below the key, and
 * [buttons] next to Save. Saves only what works, unless the user insists. [problem] says why something can't be saved, and [save]
 * why it didn't work.
 */
@Composable
internal fun ConnectionForm(
    kind: ConnectionKind,
    start: GatewayConfig?,
    problem: (GatewayConfig) -> String? = { null },
    save: (GatewayConfig) -> Boolean,
    footnote: String,
    more: @Composable () -> Unit = {},
    buttons: @Composable (enabled: Boolean) -> Unit = {},
) {
    var url by rememberSaveable { mutableStateOf(start?.baseUrl.orEmpty()) }
    var pin by rememberSaveable { mutableStateOf(start?.pinnedSha256.orEmpty()) }
    var key by rememberSecret(kind, start?.apiKey)
    var accessClientId by rememberSaveable { mutableStateOf(start?.accessClientId.orEmpty()) }
    var accessClientSecret by rememberSecret(kind, start?.accessClientSecret)

    var accessExpanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var canSaveAnyway by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<CertOffer?>(null) }
    val scope = rememberCoroutineScope()

    fun build(): GatewayConfig? {
        val base = GatewayUrl.normalize(url)
        if (base == null) {
            error = kind.addressMissing
            return null
        }
        if (sendable(key).isEmpty()) {
            error = kind.keyMissing
            return null
        }
        if (sendable(key).startsWith(kind.otherKey)) {
            error = kind.otherKeyProblem
            return null
        }
        val p = pin.takeIf { it.isNotBlank() }?.let {
            Tls.normalizeFingerprint(it) ?: run {
                error = "The fingerprint should be 64 hex digits (SHA-256), as the gateway shows it."
                return null
            }
        }
        val accessId = sendable(accessClientId).ifEmpty { null }
        val accessSecret = sendable(accessClientSecret).ifEmpty { null }
        if ((accessId == null) != (accessSecret == null)) {
            error = "Enter both the Cloudflare Access client ID and client secret, or leave both empty."
            accessExpanded = true
            return null
        }
        val config = GatewayConfig(base, sendable(key), p, accessId, accessSecret)
        problem(config)?.let {
            error = it
            return null
        }
        return config
    }

    fun saveNow(config: GatewayConfig) {
        if (!save(config)) error = "Android couldn't encrypt the key, so nothing was saved. Restart this phone and try again."
    }

    fun testAndSave() {
        error = null
        val config = build() ?: return
        url = config.baseUrl
        canSaveAnyway = false
        scope.launch {
            busy = true
            try {
                kind.check(config)
                saveNow(config)
            } catch (e: Exception) {
                if (e.isCertificateProblem() && config.baseUrl.startsWith("https://")) {
                    runCatching { GatewayClient.fetchCertificate(config.baseUrl) }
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

    Section("Connection", Symbol.LINK) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(kind.address) },
            placeholder = { Text(kind.addressExample) },
            supportingText = { Text(kind.addressDetail) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        if (GatewayUrl.normalize(url)?.let(GatewayUrl::isUnencrypted) == true) Wrong(kind.unencrypted)
        SecretField(key, { key = it }, kind.key, kind.keyDetail)
        more()
    }

    Section("Cloudflare Access", Symbol.LOCK, action = {
        TextButton(onClick = { accessExpanded = !accessExpanded }) { Text(if (accessExpanded) "Hide" else "Show") }
    }) {
        Muted(
            if (!accessExpanded && accessClientId.isNotBlank() && accessClientSecret.isNotBlank()) "Service token configured"
            else "Only if this address is protected by Cloudflare Access with a service token.",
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
            "Only for a gateway serving HTTPS with its own self-signed certificate. Paste the SHA-256 fingerprint from the gateway's " +
                "${kind.certificate}, or leave it empty: if the certificate isn't trusted, Save shows its fingerprint to compare and trust.",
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
            Button(onClick = ::testAndSave, enabled = !busy) { Text(if (busy) "Connecting\u2026" else "Save") }
            if (canSaveAnyway) {
                OutlinedButton(onClick = { build()?.let(::saveNow) }, enabled = !busy) { Text("Save anyway") }
            }
            buttons(!busy)
        }
        Muted(footnote)
    }

    offer?.let { o ->
        AlertDialog(
            onDismissRequest = { offer = null },
            title = { Text("Trust this certificate?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("The gateway's certificate isn't signed by a known authority. Trust it only if this fingerprint matches the one in the gateway app (${kind.certificate}).")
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

/** Only what can go into the header of a request. Everything else can't be part of a key anyway, and comes from copying. */
internal fun sendable(secret: String): String = secret.filter { it in '!'..'~' }

/** What opens a whole gateway stays out of what Android keeps for an app in the background. So it has to be typed again after that. */
@Composable
private fun rememberSecret(kind: ConnectionKind, start: String?) =
    if (kind == ConnectionKind.MANAGE) remember { mutableStateOf(start.orEmpty()) } else rememberSaveable { mutableStateOf(start.orEmpty()) }

/** A field for something that others shouldn't see over somebody's shoulder. */
@Composable
internal fun SecretField(value: String, onChange: (String) -> Unit, label: String, detail: String? = null) {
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
