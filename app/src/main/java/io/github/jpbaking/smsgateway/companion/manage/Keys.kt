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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.ApiKey
import io.github.jpbaking.smsgateway.companion.api.SendLimits
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.HeaderSymbol
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Page
import io.github.jpbaking.smsgateway.design.Panel
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.SwitchRow
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolButton
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.SymbolRow
import io.github.jpbaking.smsgateway.design.Wrong
import io.github.jpbaking.smsgateway.design.palette
import io.github.jpbaking.smsgateway.design.symbolSize
import java.text.DateFormat
import java.util.Date

/** What a key may do, in the words of the gateway app. */
internal class Scope(val wire: String, val title: String, val detail: String)

private const val SEND = "send"
private const val SEND_SHORT_CODE = "send:shortcode"

internal val SCOPES = listOf(
    Scope(SEND, "Send messages", "Send SMS, and read the status of the messages this key sent."),
    Scope("read", "Read all messages", "Every message, including incoming ones such as one-time codes."),
    Scope("events", "Follow the event stream", "Every incoming SMS and status update, live."),
    Scope("webhooks", "Manage its own webhooks", "Forward incoming SMS and status updates to a URL."),
    Scope(SEND_SHORT_CODE, "Send to short codes", "Numbers of 6 digits or fewer, which can be premium-rate."),
)

/** [scopes] after a tap on [one]. Without "send", there is nothing that "send to short codes" could add to. */
internal fun toggled(scopes: List<String>, one: String): List<String> = when {
    one !in scopes -> scopes + one
    one == SEND -> scopes - SEND - SEND_SHORT_CODE
    else -> scopes - one
}

internal fun allowed(scopes: List<String>, one: String): Boolean = one != SEND_SHORT_CODE || SEND in scopes

/** Whether this app itself uses this key for the messages of the phone. */
private fun ApiKey.isOurs(ourKey: String) = prefix.isNotEmpty() && ourKey.startsWith(prefix)

private const val COPY_NOW = "Copy it now. It won't be shown again. If you lose it, regenerate it."

private class KeyForm : Form {
    var name by mutableStateOf("")
    var scopes by mutableStateOf(listOf(SEND, "read"))
}

/** An empty field is no limit. The gateway checks what was typed. */
private class LimitsForm(val key: ApiKey) : Form {
    var countries by mutableStateOf(key.countries.orEmpty().joinToString())
    var parts by mutableStateOf(shown(key.maxParts))
    var perMinute by mutableStateOf(shown(key.ratePerMinute))
    var perDay by mutableStateOf(shown(key.ratePerDay))

    fun limits() = SendLimits(countriesOf(countries), parts.toIntOrNull() ?: 0, perMinute.toIntOrNull() ?: 0, perDay.toIntOrNull() ?: 0)

    private fun shown(limit: Int) = if (limit == 0) "" else limit.toString()
}

/** What somebody typed, such as "ph, US". Null for nothing, which is every country. */
internal fun countriesOf(text: String): List<String>? =
    text.uppercase().split(',', ';', ' ').filter(String::isNotEmpty).distinct().ifEmpty { null }

@Composable
internal fun KeysCard(remote: Remote, keys: List<ApiKey>, session: Session, open: (String) -> Unit) = Section("API keys", Symbol.KEY) {
    val phone by session.phone.collectAsStateWithLifecycle()
    Muted("Each app or user gets its own key, with only the permissions it needs.")
    if (keys.isEmpty()) Wrong("No keys yet. The API refuses every request until you create one.")
    for (key in keys) {
        SymbolRow(
            Symbol.KEY, key.name, usedAt(remote, key) + if (key.isOurs(phone.gateway.apiKey)) "\nUsed by this app" else "",
            onClick = { open(key.id) },
            tint = if (!key.enabled) palette.asleep else if (key.needsReview) palette.warn else MaterialTheme.colorScheme.primary,
        ) { SymbolIcon(Symbol.MORE, Modifier.symbolSize(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    SymbolButton("New key", Symbol.ADD) { remote.form = KeyForm() }
    (remote.form as? KeyForm)?.let { CreateKeyDialog(remote, it) }
}

private fun usedAt(remote: Remote, key: ApiKey): String = when {
    !key.enabled -> "Off, its requests are refused"
    key.needsReview -> "To review: it may do everything"
    else -> key.lastUsedAt?.let { "Last used ${remote.ago(it)}" } ?: "Never used"
}

@Composable
private fun CreateKeyDialog(remote: Remote, form: KeyForm) {
    val scopes = form.scopes
    val close = { remote.form = null }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("New API key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(form.name, { form.name = it.take(64) }, label = { Text("Name, e.g. billing-app") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("This key may:", style = MaterialTheme.typography.titleSmall)
                for (scope in SCOPES) Row(
                    Modifier.fillMaxWidth().toggleable(scope.wire in scopes, allowed(scopes, scope.wire), Role.Checkbox) { form.scopes = toggled(scopes, scope.wire) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Checkbox(scope.wire in scopes, enabled = allowed(scopes, scope.wire), onCheckedChange = null)
                    Column {
                        Text(scope.title, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (allowed(scopes, scope.wire)) 1f else 0.38f))
                        Muted(scope.detail)
                    }
                }
                if (remote.status?.limitsKeys == true && SEND in scopes) Muted("It gets sending limits, which you can change afterwards.")
            }
        },
        confirmButton = {
            TextButton(enabled = form.name.isNotBlank() && scopes.isNotEmpty() && !remote.busy, onClick = {
                val (newName, chosen) = form.name.trim() to scopes
                remote.change({ createKey(newName, chosen) }) { made ->
                    close()
                    remote.once = Once("Key for \"${made.name}\"", COPY_NOW, made.key.orEmpty())
                }
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

private fun limitText(limit: Int) = if (limit == 0) "No limit" else "Up to $limit"

@Composable
private fun LimitRow(label: String, value: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun LimitsDialog(remote: Remote, form: LimitsForm) {
    val close = { remote.form = null }

    @Composable
    fun number(label: String, value: String, onChange: (String) -> Unit) = OutlinedTextField(
        value, { onChange(it.filter(Char::isDigit).take(6)) }, label = { Text(label) }, placeholder = { Text("No limit") }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
    )
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Sending limits") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Muted("Leave a field empty for no limit.")
                OutlinedTextField(
                    form.countries, { form.countries = it }, label = { Text("Countries, e.g. PH, US") }, placeholder = { Text("All") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                number("SMS parts per text", form.parts) { form.parts = it }
                number("Texts a minute", form.perMinute) { form.perMinute = it }
                number("Texts in 24 hours", form.perDay) { form.perDay = it }
                Muted("A long text is sent in parts, and carriers charge for each. A part has up to 160 characters, or 70 with emoji or other special characters.")
            }
        },
        confirmButton = {
            TextButton(enabled = !remote.busy, onClick = {
                val limits = form.limits()
                remote.change({ setLimits(form.key.id, limits) }) { close() }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

/** One API key: whether it's let in, what it may do, a new value for it, and its end. */
@Composable
internal fun KeyScreen(app: CompanionApp, session: Session, remote: Remote, id: String, back: () -> Unit) {
    val phone by session.phone.collectAsStateWithLifecycle()
    val keys = remote.keys
    val key = keys?.firstOrNull { it.id == id }
    // Revoked, here or somewhere else.
    LaunchedEffect(keys, key) { if (keys != null && key == null) back() }

    Page(
        header = {
            Header(
                key?.name.orEmpty(), "${remote.name}: " + if (key == null) "one moment\u2026" else usedAt(remote, key),
                asleep = remote.asleep, back = back, art = { HeaderSymbol(Symbol.KEY) },
            )
        },
        columns = true,
    ) {
        remote.problem?.let { Panel { Wrong(it) } }
        if (key == null) return@Page
        val ours = key.isOurs(phone.gateway.apiKey)
        val hooks = remote.webhooks.orEmpty().filter { it.createdVia == "api" && it.createdBy == key.name }
        // The last part of every question about the key that this app itself uses.
        val warning = if (ours) " This app uses it for the conversations of ${remote.name}." else ""

        if (key.needsReview) Section("Review this key", Symbol.WARNING, tint = palette.warn) {
            Text("It was made before permissions existed, so it has all of them. Switch off what it doesn't need.")
            TextButton(enabled = !remote.busy, onClick = { remote.change { setScopes(key.id, key.scopes) } }) { Text("Keep them as they are") }
        }

        Panel {
            SwitchRow(
                "Let it in", remote.stands("key", key.enabled),
                { on ->
                    val change = { remote.switch("key", on) { switchKey(key.id, on) } }
                    if (ours && !on) remote.ask("Switch \"${key.name}\" off?", "Its requests are refused until you switch it on again.$warning", "Switch off", danger = true, change) else change()
                },
                detail = "Off refuses its requests and pauses its webhooks, without deleting it.", symbol = Symbol.POWER,
            )
            HorizontalDivider()
            Muted("Starts with ${key.prefix}\u2026, created ${DateFormat.getDateInstance().format(Date(key.createdAt))}.")
            if (ours) Muted("This app uses it for the conversations of ${remote.name}.")
        }

        Section("What it may do", Symbol.LOCK) {
            // A newer gateway may have more of them. They stay as they are, unless somebody switches them off.
            val unknown = key.scopes.filter { one -> SCOPES.none { it.wire == one } }.map { Scope(it, it, "This app is too old to know what that is.") }
            (SCOPES + unknown).forEachIndexed { i, scope ->
                if (i > 0) HorizontalDivider()
                val on = scope.wire in key.scopes
                val next = toggled(key.scopes, scope.wire)
                SwitchRow(
                    scope.title, remote.stands(scope.wire, on), { remote.switch(scope.wire, !on) { setScopes(key.id, next) } },
                    detail = when {
                        !allowed(key.scopes, scope.wire) -> "Needs \"${SCOPES.first().title}\" first. ${scope.detail}"
                        next.isEmpty() -> "${scope.detail} A key needs at least one permission. To stop it, switch it off above."
                        else -> scope.detail
                    },
                    enabled = next.isNotEmpty() && allowed(key.scopes, scope.wire),
                )
            }
        }

        if (remote.status?.limitsKeys == true && SEND in key.scopes) Section("Sending limits", Symbol.SEND) {
            Muted("If somebody else gets hold of the key, they can't run up a big bill.")
            LimitRow("Countries", key.countries?.joinToString() ?: "All")
            LimitRow("SMS parts per text", limitText(key.maxParts))
            LimitRow("Texts a minute", limitText(key.ratePerMinute))
            LimitRow("Texts in 24 hours", limitText(key.ratePerDay))
            TextButton(enabled = !remote.busy, onClick = { remote.form = LimitsForm(key) }) { Text("Change limits") }
            (remote.form as? LimitsForm)?.takeIf { it.key.id == key.id }?.let { LimitsDialog(remote, it) }
        }

        Panel {
            SymbolRow(Symbol.REFRESH, "Regenerate", "A new value under the same name", onClick = {
                remote.ask(
                    "Regenerate \"${key.name}\"?",
                    if (ours) "The current key stops working at once. This app uses it for the conversations of ${remote.name}, and takes over the new one by itself. Any other app that has it needs the new one."
                    else "The current key stops working at once. Whatever uses it needs the new one. Its permissions and webhooks stay.",
                    "Regenerate", danger = true,
                ) {
                    remote.change({ regenerateKey(key.id) }) { made ->
                        val value = made.key.orEmpty()
                        remote.once = Once("New key for \"${made.name}\"", COPY_NOW, value)
                        if (ours && value.isNotEmpty()) app.sessions.update { all ->
                            all.all.firstOrNull { it.id == session.id }?.let { all.with(it.copy(gateway = it.gateway.copy(apiKey = value))) } ?: all
                        }
                    }
                }
            })
            HorizontalDivider()
            SymbolRow(Symbol.DELETE, "Revoke", "Deletes the key and the webhooks it registered", tint = MaterialTheme.colorScheme.error, onClick = {
                val its = when (hooks.size) {
                    0 -> ""
                    1 -> " The webhook it registered is deleted too: ${hooks.single().url}"
                    else -> " The ${hooks.size} webhooks it registered are deleted too: ${hooks.joinToString { it.url }}"
                }
                remote.ask("Revoke \"${key.name}\"?", "It stops working at once and is deleted. Messages it sent keep its name.$warning$its", "Revoke", danger = true) {
                    remote.change { revokeKey(key.id) }
                }
            })
        }
    }
}
