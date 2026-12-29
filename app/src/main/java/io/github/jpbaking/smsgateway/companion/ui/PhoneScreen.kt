package io.github.jpbaking.smsgateway.companion.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.data.Phones
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.HeaderSymbol
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Page
import io.github.jpbaking.smsgateway.design.Panel
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolRow

/** What this app can do with one phone, and how it's connected. */
@Composable
fun PhoneScreen(app: CompanionApp, session: Session, back: () -> Unit, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val phone by session.phone.collectAsStateWithLifecycle()
    val state by session.sync.state.collectAsStateWithLifecycle()
    val admin = phone.admin
    /** What to ask before doing it. */
    var ending by remember { mutableStateOf<Ending?>(null) }

    Page(
        header = {
            Header(
                phone.title, state.words(), asleep = state.asleep, back = back,
                help = { openHelp(context, "companion.md#several-phones") }, art = { HeaderSymbol(Symbol.PHONE) },
            )
        },
        columns = true,
    ) {
        Section("Messages", Symbol.MESSAGES) {
            PageRow(Symbol.LINK, "Name and connection", phone.gateway.baseUrl) { open(Screen.Gateway(phone.id)) }
        }
        Section("Manage", Symbol.SETTINGS) {
            if (admin == null) {
                Muted("See how the gateway is doing, and change its settings, API keys and webhooks from here. It works through the admin page of LazyDroidSMS 1.5.0 or newer.")
                PageRow(Symbol.KEY, "Set it up", "With an admin key from that phone") { open(Screen.AdminLogin(phone.id)) }
            } else {
                PageRow(Symbol.OVERVIEW, "Manage this phone", "Status, statistics, access and settings") { open(Screen.Manage(phone.id)) }
                PageRow(Symbol.LINK, "Connection", admin.baseUrl) { open(Screen.AdminLogin(phone.id)) }
                HorizontalDivider()
                SymbolRow(Symbol.LOCK, "Stop managing it here", "Forgets the admin key", onClick = { ending = Ending.MANAGING })
            }
        }
        Panel {
            SymbolRow(Symbol.DELETE, "Forget this phone", "With its conversations in this app", onClick = { ending = Ending.ALL }, tint = MaterialTheme.colorScheme.error)
        }
    }

    ending?.let { what ->
        AlertDialog(
            onDismissRequest = { ending = null },
            title = { Text(if (what == Ending.ALL) "Forget ${phone.title}?" else "Stop managing ${phone.title}?") },
            text = {
                Text(
                    when {
                        what == Ending.MANAGING -> "This app forgets the admin key. The conversations stay. $REVOKE_ADMIN"
                        admin != null -> "Its conversations disappear from this app. They stay on the gateway phone. $REVOKE_API $REVOKE_ADMIN"
                        else -> "Its conversations disappear from this app. They stay on the gateway phone. $REVOKE_API"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    ending = null
                    app.sessions.update { it.after(what, phone.id) }
                    if (what == Ending.ALL) back()
                }) { Text(if (what == Ending.ALL) "Forget" else "Stop", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { ending = null }) { Text("Cancel") } },
        )
    }
}

private enum class Ending { MANAGING, ALL }

private fun Phones.after(what: Ending, id: String): Phones = when (what) {
    Ending.ALL -> without(id)
    Ending.MANAGING -> all.firstOrNull { it.id == id }?.let { with(it.copy(admin = null)) } ?: this
}

private const val REVOKE_API = "The API key still works: to end that, revoke it there under Connect \u2192 API keys."
private const val REVOKE_ADMIN = "The admin key still works too, until you revoke it there under Connect \u2192 Admin page."
