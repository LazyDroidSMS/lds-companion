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
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Panel
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.Wrong
import java.io.IOException
import java.io.Serializable
import kotlinx.coroutines.launch

/** Serializable, so that the question stays when the phone is turned, or changes between light and dark. Nothing in it is secret. */
private data class CertOffer(val fingerprint: String, val subject: String, val expires: String) : Serializable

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
        addressMissing = "Enter the gateway's URL, e.g. https://sms.example.com or http://192.168.1.50:9000",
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
        addressExample = "http://192.168.1.50:9001",
        addressDetail = "Shown in the gateway app under Connect \u2192 Admin page, where you also switch it on.",
        addressMissing = "Enter the address of the admin page, e.g. http://192.168.1.50:9001",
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
    var key by rememberSecret(start?.apiKey)
    var accessClientId by rememberSaveable { mutableStateOf(start?.accessClientId.orEmpty()) }
    var accessClientSecret by rememberSecret(start?.accessClientSecret)

    var accessExpanded by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var canSaveAnyway by remember { mutableStateOf(false) }
    var offer by rememberSaveable { mutableStateOf<CertOffer?>(null) }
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
        val accessId = sendable(accessClientId).ifEmpty { null }
        val accessSecret = sendable(accessClientSecret).ifEmpty { null }
        if ((accessId == null) != (accessSecret == null)) {
            error = "Enter both the Cloudflare Access client ID and client secret, or leave both empty."
            accessExpanded = true
            return null
        }
        val config = GatewayConfig(base, sendable(key), pin.ifEmpty { null }, accessId, accessSecret)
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
        canSaveAnyway = false
        val base = GatewayUrl.normalize(url)
        if (base == null) {
            error = kind.addressMissing
            return
        }
        url = base
        scope.launch {
            busy = true
            try {
                // First of all, so that a key only ever goes to a phone that the user has recognized. Like lds does it.
                val strange = GatewayClient.strangeCertificate(base, pin.ifEmpty { null })
                if (strange != null) {
                    offer = CertOffer(
                        Tls.fingerprint(strange),
                        strange.subjectX500Principal.name,
                        java.text.DateFormat.getDateInstance().format(strange.notAfter),
                    )
                    return@launch
                }
                val config = build() ?: return@launch
                kind.check(config)
                saveNow(config)
            } catch (e: IOException) {
                error = e.message ?: e.javaClass.simpleName
                // Without a key, there is nothing to save.
                canSaveAnyway = sendable(key).isNotEmpty()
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
        unencryptedWarning(kind, url, accessClientId, accessClientSecret)?.let { Wrong(it) }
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

    // Asked about when connecting. So there is nothing to fill in here. Last, or it would push the message and the button out of sight.
    if (pin.isNotEmpty()) Section("Certificate", Symbol.PAGE) {
        Muted("You trust the certificate that this phone has made itself, with this fingerprint:")
        Text(pin, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { pin = "" }) { Text("Stop trusting it") }
    }

    offer?.let { o ->
        AlertDialog(
            onDismissRequest = { offer = null },
            title = { Text("Trust this certificate?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pin.isNotEmpty()) Text("This isn't the certificate from last time. That's fine if somebody made a new one on the phone.")
                    Text("The phone has a certificate of its own. Trust it only if this fingerprint is the same as in the gateway app, under ${kind.certificate}.")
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

/** What to say about an address without encryption, or null if there is nothing to say. */
internal fun unencryptedWarning(kind: ConnectionKind, url: String, accessClientId: String, accessClientSecret: String): String? {
    if (GatewayUrl.normalize(url)?.let(GatewayUrl::isUnencrypted) != true) return null
    if (accessClientId.isBlank() && accessClientSecret.isBlank()) return kind.unencrypted
    return kind.unencrypted + " The Cloudflare Access client ID and secret cross the network unencrypted too."
}

/** Only what can go into the header of a request. Everything else can't be part of a key anyway, and comes from copying. */
internal fun sendable(secret: String): String = secret.filter { it in '!'..'~' }

/** A secret stays out of what Android keeps for an app in the background. So it has to be typed again after that. */
@Composable
private fun rememberSecret(start: String?) = remember { mutableStateOf(start.orEmpty()) }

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
