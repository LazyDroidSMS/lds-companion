package io.github.jpbaking.smsgateway.companion.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.BuildConfig
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.sync.SessionList
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.LookRow
import io.github.jpbaking.smsgateway.design.Page
import io.github.jpbaking.smsgateway.design.Panel
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.SymbolRow

/** The connection comes first, as everything else depends on it. */
@Composable
fun SettingsScreen(app: CompanionApp, sessions: SessionList, back: () -> Unit, open: (Screen) -> Unit) {
    val context = LocalContext.current
    val look by app.look.look.collectAsStateWithLifecycle()

    Page(
        header = { Header("Settings", "Version ${BuildConfig.VERSION_NAME}", Pose.SETTINGS, back = back) },
        columns = true,
    ) {
        Section("Phones", Symbol.LINK) {
            sessions.all.forEach { session ->
                key(session.id) {
                    val phone by session.phone.collectAsStateWithLifecycle()
                    val state by session.sync.state.collectAsStateWithLifecycle()
                    val address = phone.gateway.baseUrl.takeIf { phone.name != null }
                    PageRow(Symbol.PHONE, phone.title, listOfNotNull(address, state.words()).joinToString("\n")) { open(Screen.Gateway(phone.id)) }
                }
            }
            if (sessions.all.isEmpty()) {
                PageRow(Symbol.ADD, "Connect to a phone", "Enter its address and an API key") { open(Screen.Gateway(null)) }
            } else {
                PageRow(Symbol.ADD, "Connect to another phone", "Each one has its own conversations") { open(Screen.Gateway(null)) }
            }
        }
        Panel { LookRow(look, app.look::choose) }
        Panel {
            PageRow(Symbol.SAVE, "Backup & restore", "Save or restore the settings") { open(Screen.Backup) }
            PageRow(Symbol.UPDATE, "Updates", "New versions of this app") { open(Screen.Updates) }
        }
        Panel {
            SymbolRow(Symbol.GUIDE, "User guide", "How this app works", onClick = { openHelp(context, "companion.md") })
            SymbolRow(Symbol.HELP, "Troubleshooting", "What messages mean, and what to do", onClick = { openHelp(context, "companion.md#troubleshooting") })
        }
    }
}

/** A row that opens a page. */
@Composable
private fun PageRow(symbol: Symbol, title: String, detail: String, onClick: () -> Unit) =
    SymbolRow(symbol, title, detail, onClick = onClick) { SymbolIcon(Symbol.MORE, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
