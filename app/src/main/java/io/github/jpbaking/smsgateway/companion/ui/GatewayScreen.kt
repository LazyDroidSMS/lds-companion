package io.github.jpbaking.smsgateway.companion.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.api.GatewayUrl
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.Page
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Wrong
import java.util.UUID

/** How to get the messages of a phone, [current] or a new one. The first thing somebody sees in a new installation. */
@Composable
fun GatewayScreen(app: CompanionApp, current: Phone?, back: () -> Unit, saved: () -> Unit, restoreBackup: () -> Unit) {
    val context = LocalContext.current
    val sessions by app.sessions.state.collectAsStateWithLifecycle()
    // What a new phone is called inside of the app. The same if somebody taps Save twice.
    val id = rememberSaveable { current?.id ?: UUID.randomUUID().toString() }
    var name by rememberSaveable { mutableStateOf(current?.name.orEmpty()) }

    fun phone(gateway: GatewayConfig) = Phone(id, name.trim().ifEmpty { null }, gateway, current?.admin)

    Page(header = {
        Header(
            current?.title ?: if (sessions.all.isEmpty()) "Connect" else "Another phone",
            "The phone with LazyDroidSMS",
            Pose.CONNECT, back = back, help = { openHelp(context, "companion.md#set-up") },
        )
    }) {
        if (app.phoneStore.lost && sessions.all.isEmpty()) Wrong("This phone can no longer read the saved connection. Enter it again, or restore a backup.")
        ConnectionForm(
            ConnectionKind.MESSAGES,
            start = current?.gateway,
            problem = { app.sessions.phones.problem(phone(it)) },
            save = { gateway -> runCatching { app.sessions.update { it.with(phone(gateway)) } }.onSuccess { saved() }.isSuccess },
            footnote = "Live updates need Connect \u2192 Event stream switched on in the gateway app. Without it, this app " +
                "refreshes every 15 seconds while it's open. Nothing is fetched while the app is closed. " +
                "It never reads or sends this phone's own SMS.",
            more = {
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
            },
            buttons = { enabled -> if (sessions.all.isEmpty()) TextButton(onClick = restoreBackup, enabled = enabled) { Text("Restore a backup") } },
        )
    }
}

/** How to manage [phone]: another address and another key than for its messages. */
@Composable
fun AdminLoginScreen(app: CompanionApp, phone: Phone, back: () -> Unit, saved: () -> Unit) {
    val context = LocalContext.current
    val start = phone.admin ?: GatewayUrl.guessAdmin(phone.gateway.baseUrl)?.let { GatewayConfig(it, "", phone.gateway.pinnedSha256) }
    Page(header = {
        Header("Manage this phone", phone.title, Pose.CONNECT, back = back, help = { openHelp(context, "companion.md#manage-a-phone") })
    }) {
        ConnectionForm(
            ConnectionKind.MANAGE, start,
            save = { admin -> runCatching { app.sessions.update { all -> all.all.firstOrNull { it.id == phone.id }?.let { all.with(it.copy(admin = admin)) } ?: all } }.onSuccess { saved() }.isSuccess },
            footnote = "With an admin key, this app can change everything that the admin page can. It's stored encrypted, and stays out of " +
                "backups. If you lose this phone, revoke the key in the gateway app under Connect \u2192 Admin page.",
        )
    }
}
