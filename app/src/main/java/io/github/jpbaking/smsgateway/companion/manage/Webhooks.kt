package io.github.jpbaking.smsgateway.companion.manage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.jpbaking.smsgateway.companion.api.AdminSettings
import io.github.jpbaking.smsgateway.companion.api.ApiKey
import io.github.jpbaking.smsgateway.companion.api.NewWebhook
import io.github.jpbaking.smsgateway.companion.api.Webhook
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.SwitchRow
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolButton
import io.github.jpbaking.smsgateway.design.Wrong

private val EVENTS = listOf("sms:received", "sms:sent", "sms:delivered", "sms:failed")

private class WebhookForm : Form {
    var url by mutableStateOf("")
    var events by mutableStateOf(EVENTS)
    var insecure by mutableStateOf(false)
}

@Composable
internal fun WebhooksCard(remote: Remote, webhooks: List<Webhook>, keys: List<ApiKey>, settings: AdminSettings) = Section("Webhooks", Symbol.WEBHOOK) {
    Muted("Each one gets incoming texts and status updates at its URL.")
    if (webhooks.isEmpty()) Text("None yet. Incoming texts and updates aren't sent anywhere.")
    for (hook in webhooks) {
        HorizontalDivider()
        SwitchRow(
            hook.url, remote.stands(hook.id, hook.enabled), { on -> remote.switch(hook.id, on) { switchWebhook(hook.id, on) } },
            hook.events.joinToString(", "), symbol = Symbol.WEBHOOK,
        )
        if (hook.insecure) Wrong("Its certificate is not checked: anyone on the way there could receive what is sent to it.")
        if (hook.createdVia == "api" && keys.any { it.name == hook.createdBy && !it.enabled }) Wrong("Paused, because its API key is off.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Muted(origin(hook) + if (hook.headers.isEmpty()) "" else ". Headers: ${hook.headers.joinToString { it.key }}", Modifier.weight(1f))
            TextButton(onClick = {
                remote.ask(
                    "Delete this webhook of ${remote.name}?",
                    "${hook.url}\n\nNothing more is sent to it, and what still waits for another try is dropped.", "Delete", danger = true,
                ) { remote.change { deleteWebhook(hook.id) } }
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
    }
    SymbolButton("Add webhook", Symbol.ADD) { remote.form = WebhookForm() }
    HorizontalDivider()
    SettingSwitch(
        remote, Symbol.LOCK, "API keys can't change webhooks", "webhooksPhoneOnly", settings.webhooksPhoneOnly,
        "Then only the phone and whoever manages it can add or remove them.",
    )
    (remote.form as? WebhookForm)?.let { AddWebhookDialog(remote, it) }
}

private fun origin(hook: Webhook): String = when (hook.createdVia) {
    "phone" -> "Added on the phone"
    "admin" -> "Added with admin key \"${hook.createdBy}\""
    "api" -> "Added by API key \"${hook.createdBy}\""
    else -> "Added through the API"
}

@Composable
private fun AddWebhookDialog(remote: Remote, form: WebhookForm) {
    val events = form.events
    val close = { remote.form = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Add a webhook") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    form.url, { form.url = it.trim() }, label = { Text("URL") }, placeholder = { Text("https://example.com/sms") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth(),
                )
                Text("Send it:", style = MaterialTheme.typography.titleSmall)
                for (event in EVENTS) CheckRow(event, null, event in events) { on -> form.events = EVENTS.filter { if (it == event) on else it in events } }
                HorizontalDivider()
                CheckRow("Don't check its certificate", "Only for a test server with a certificate of its own.", form.insecure) { form.insecure = it }
            }
        },
        confirmButton = {
            TextButton(enabled = form.url.isNotEmpty() && events.isNotEmpty() && !remote.busy, onClick = {
                val new = NewWebhook(form.url, events, form.insecure)
                remote.change({ addWebhook(new) }) { made ->
                    close()
                    made.secret?.let {
                        remote.once = Once("Signing secret", "Copy it to the receiver, which can check with it that a delivery comes from this phone. It won't be shown again.", it)
                    }
                }
            }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
private fun CheckRow(label: String, detail: String?, checked: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = change).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Checkbox(checked, onCheckedChange = null)
    Column {
        Text(label, color = MaterialTheme.colorScheme.onSurface)
        if (detail != null) Muted(detail)
    }
}
