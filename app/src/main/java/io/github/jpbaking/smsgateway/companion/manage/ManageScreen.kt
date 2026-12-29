package io.github.jpbaking.smsgateway.companion.manage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.AdminStatus
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.companion.ui.openHelp
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.HeaderButton
import io.github.jpbaking.smsgateway.design.Menu
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Page
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Range
import io.github.jpbaking.smsgateway.design.Section
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.many
import io.github.jpbaking.smsgateway.design.palette
import io.github.jpbaking.smsgateway.design.wholeWidth

/** The same four pages as in the gateway app and on its admin page. */
internal enum class Tab(val title: String, val symbol: Symbol, val pose: Pose, val needs: Set<Need>) {
    STATUS("Status", Symbol.OVERVIEW, Pose.PLAIN, emptySet()),
    STATISTICS("Statistics", Symbol.STATISTICS, Pose.STATISTICS, setOf(Need.STATISTICS)),
    CONNECT("Connect", Symbol.LINK, Pose.CONNECT, setOf(Need.SETTINGS, Need.KEYS, Need.WEBHOOKS)),
    SETTINGS("Settings", Symbol.SETTINGS, Pose.SETTINGS, setOf(Need.SETTINGS)),
}

/** The admin side of a phone. [edit] opens how it's connected. */
@Composable
internal fun ManageScreen(app: CompanionApp, session: Session, back: () -> Unit, edit: () -> Unit) {
    val phone by session.phone.collectAsStateWithLifecycle()
    // Without a login, there is nothing to show. The page before this one has the way to one.
    val login = phone.admin ?: return
    val remote = app.remotes.of(session, login)
    var tab by rememberSaveable { mutableStateOf(Tab.STATUS) }
    var range by rememberSaveable { mutableStateOf(Range.WEEK) }
    /** The ID of the API key that is open, on top of [Tab.CONNECT]. */
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = openKey != null) { openKey = null }

    Follow(remote, tab.needs, range)

    Menu(Tab.entries.map { it.symbol to it.title }, tab.ordinal, { openKey = null; tab = Tab.entries[it] }) {
        val key = openKey
        if (key != null) {
            KeyScreen(app, session, remote, key) { openKey = null }
        } else {
            key(tab) {
                Page(header = { ManageHeader(remote, tab, back) }, columns = true) {
                    val status = remote.status
                    NoAnswer(remote, edit)
                    when {
                        status == null -> if (remote.problem == null) Waiting("Asking ${phone.title}\u2026")
                        tab == Tab.STATUS -> StatusCards(remote, status) { tab = Tab.CONNECT }
                        tab == Tab.STATISTICS -> StatisticsCards(remote, status, range) { range = it }
                        tab == Tab.CONNECT -> ConnectCards(remote, status, session) { openKey = it }
                        tab == Tab.SETTINGS -> SettingCards(remote, status)
                    }
                }
            }
        }
    }
    Dialogs(remote)
}

@Composable
internal fun Waiting(text: String) {
    Muted(text)
    LinearProgressIndicator(Modifier.fillMaxWidth())
}

/** Everything below it is from before that. */
@Composable
private fun NoAnswer(remote: Remote, edit: () -> Unit) {
    val problem = remote.problem ?: return
    Box(Modifier.wholeWidth()) {
        Section("No connection", Symbol.WARNING, tint = palette.warn) {
            Text(problem)
            Muted(if (remote.status == null) "Trying again every few seconds." else "What is below is from ${if (remote.age < 60_000) "a few seconds ago" else ago(remote.age, "ago")}.")
            OutlinedButton(onClick = edit) { Text("Change address or key") }
        }
    }
}

/** Says on every page which phone this is. */
@Composable
private fun ManageHeader(remote: Remote, tab: Tab, back: () -> Unit) {
    val context = LocalContext.current
    val status = remote.status
    val detail = when {
        remote.problem != null -> "Doesn't answer"
        status == null -> "Connecting\u2026"
        else -> when (tab) {
            Tab.STATUS -> reach(status)
            Tab.STATISTICS -> remote.statistics?.let { all ->
                "${many((all.received + all.outgoing).toLong(), "text")} in the last ${Range.entries.first { it.name.lowercase() == all.range }.title}"
            } ?: "Adding up\u2026"
            Tab.CONNECT -> "${many(status.apiKeys.toLong(), "API key")}, ${many(status.webhooks.toLong(), "webhook")}"
            Tab.SETTINGS -> "LazyDroidSMS ${status.version}"
        }
    }
    Header(
        if (tab == Tab.STATUS) remote.name else tab.title,
        if (tab == Tab.STATUS) detail else "${remote.name}: $detail",
        tab.pose, asleep = remote.asleep, back = back, help = { openHelp(context, "companion.md#manage-a-phone") },
        buttons = if (tab == Tab.STATUS && status != null && remote.problem == null) ({ StartStop(remote, status) }) else null,
    )
}

private fun reach(status: AdminStatus): String {
    if (status.server.state == "failed") return "The server couldn't start"
    if (!status.running) return "The server is stopped"
    val from = status.server.addresses.map { it.from }.toSet()
    return "Running. " + when {
        "internet" in from && "local" in from -> "Reachable from the internet and the local network"
        "internet" in from -> "Reachable from the internet"
        "local" in from -> "Reachable from the local network"
        else -> "Only apps on that phone can reach it"
    }
}

@Composable
private fun StartStop(remote: Remote, status: AdminStatus) {
    if (status.running) {
        HeaderButton("Stop", Symbol.STOP, enabled = !remote.busy) {
            remote.ask(
                "Stop the server on ${remote.name}?",
                "The API stops answering, also for the conversations in this app, and new texts are no longer forwarded to webhooks until " +
                    "somebody starts it again. You can do that from here.",
                "Stop", danger = true,
            ) { remote.change { stop() } }
        }
    } else {
        HeaderButton("Start", Symbol.START, main = true, enabled = !remote.busy) {
            remote.change({ start() }) { after -> if (!after.running) remote.refusal = after.server.problem ?: "The server hasn't started yet." }
        }
    }
}
