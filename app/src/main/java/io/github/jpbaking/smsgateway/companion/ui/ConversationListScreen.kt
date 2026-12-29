package io.github.jpbaking.smsgateway.companion.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.sync.Conversation
import io.github.jpbaking.smsgateway.companion.sync.Conversations
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.companion.sync.SessionList
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.HeaderButton
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.symbolSize
import kotlinx.coroutines.launch

/** The conversations of the phone in use. With several phones, one tap leads to those of another one. */
@Composable
fun ConversationListScreen(
    app: CompanionApp,
    sessions: SessionList,
    openThread: (phone: String, key: String, address: String) -> Unit,
    newMessage: (phone: String) -> Unit,
    openSettings: () -> Unit,
    openGateway: (phone: String?) -> Unit,
    openUpdates: () -> Unit,
) {
    val session = sessions.inUse
    var askedContacts by rememberSaveable { mutableStateOf(false) }
    if (session == null) {
        NoPhone(app, sessions, openSettings) { openGateway(null) }
    } else {
        // So that nothing of one phone stays on the screen of another, not even how far it was scrolled.
        key(session.id) {
            Conversations(
                app, sessions, session,
                askContacts = !askedContacts,
                onContactsAsked = { askedContacts = true },
                openThread = { key, address -> openThread(session.id, key, address) },
                newMessage = { newMessage(session.id) },
                openSettings = openSettings,
                openGateway = { openGateway(session.id) },
                openUpdates = openUpdates,
            )
        }
    }
}

/** Before the first phone, or after the one in use was forgotten and there are several others. */
@Composable
private fun NoPhone(app: CompanionApp, sessions: SessionList, openSettings: () -> Unit, connect: () -> Unit) = Scaffold(
    topBar = {
        Header(
            "Messages", if (sessions.all.isEmpty()) "Not set up yet" else "No phone is in use", Pose.MESSAGES, asleep = true,
            buttons = { HeaderButton("Settings", Symbol.SETTINGS, onClick = openSettings) },
        )
    },
) { padding ->
    Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
        PhoneSwitch(app, sessions)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (sessions.all.isEmpty()) {
                    EmptyState("Connect to your gateway", "Enter the gateway's URL and an API key.", asleep = true)
                    Button(onClick = connect) { Text("Connect") }
                } else {
                    EmptyState("Choose a phone", "Tap one above to see its conversations.", asleep = true)
                }
            }
        }
    }
}

/** All phones next to each other, with how much is new on each. Not there with only one. */
@Composable
private fun PhoneSwitch(app: CompanionApp, sessions: SessionList) {
    if (!sessions.several && sessions.inUse != null) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(top = 8.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sessions.all.forEach { session ->
            key(session.id) {
                val phone by session.phone.collectAsStateWithLifecycle()
                val state by session.sync.state.collectAsStateWithLifecycle()
                val unread = unreadOn(app, session)
                val used = session == sessions.inUse
                FilterChip(
                    selected = used,
                    onClick = { if (!used) app.sessions.update { it.using(session.id) } },
                    label = { Text(phone.title, maxLines = 1) },
                    shape = CircleShape,
                    leadingIcon = {
                        SymbolIcon(
                            if (state.asleep) Symbol.WARNING else Symbol.PHONE, Modifier.symbolSize(18.dp),
                            description = if (state.asleep) "Not connected" else null,
                        )
                    },
                    trailingIcon = if (unread == 0) null else ({ UnreadMark(unread) }),
                )
            }
        }
    }
}

@Composable
private fun unreadOn(app: CompanionApp, session: Session): Int {
    val messages by session.sync.messages.collectAsStateWithLifecycle()
    val readUpTo by session.readState.readUpTo.collectAsStateWithLifecycle()
    val baseline by session.readState.baseline.collectAsStateWithLifecycle()
    return remember(messages, readUpTo, baseline) {
        messages.count { it.incoming && it.createdAt > maxOf(baseline, readUpTo[app.contacts.conversationKey(it.phoneNumber)] ?: 0L) }
    }
}

@Composable
private fun UnreadMark(count: Int) = Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
    val words = if (count == 1) "1 new text" else "$count new texts"
    Text(
        if (count > 99) "99+" else count.toString(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp).semantics { contentDescription = words },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Conversations(
    app: CompanionApp,
    sessions: SessionList,
    session: Session,
    askContacts: Boolean,
    onContactsAsked: () -> Unit,
    openThread: (key: String, address: String) -> Unit,
    newMessage: () -> Unit,
    openSettings: () -> Unit,
    openGateway: () -> Unit,
    openUpdates: () -> Unit,
) {
    val phone by session.phone.collectAsStateWithLifecycle()
    val messages by session.sync.messages.collectAsStateWithLifecycle()
    val state by session.sync.state.collectAsStateWithLifecycle()
    val loaded by session.sync.loaded.collectAsStateWithLifecycle()
    val hasMore by session.sync.hasMore.collectAsStateWithLifecycle()
    val known by app.contacts.known.collectAsStateWithLifecycle()
    val permitted by app.contacts.permitted.collectAsStateWithLifecycle()
    val generation by app.contacts.generation.collectAsStateWithLifecycle()
    val readUpTo by session.readState.readUpTo.collectAsStateWithLifecycle()
    val baseline by session.readState.baseline.collectAsStateWithLifecycle()

    val conversations = remember(messages) { Conversations.group(messages, app.contacts::conversationKey) }
    LaunchedEffect(conversations, permitted, generation) {
        app.contacts.resolve(conversations.map { it.address })
    }

    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var refreshing by remember { mutableStateOf(false) }
    var loadingOlder by remember { mutableStateOf(false) }
    val contactsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        app.contacts.onPermissionMaybeChanged()
    }
    // Ask once, the first time the list is shown; a banner offers it again after a "no".
    LaunchedEffect(Unit) {
        if (!permitted && askContacts) {
            onContactsAsked()
            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
        }
    }

    Scaffold(
        topBar = {
            Header(if (sessions.several) phone.title else "Messages", state.words(), Pose.MESSAGES, asleep = state.asleep, buttons = {
                HeaderButton("Start chat", Symbol.ADD, main = true, onClick = newMessage)
                HeaderButton("Settings", Symbol.SETTINGS, onClick = openSettings)
            })
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).consumeWindowInsets(padding), horizontalAlignment = Alignment.CenterHorizontally) {
            PhoneSwitch(app, sessions)
            LinkNotice(state, openGateway)
            UpdateNotice(app, openUpdates)
            if (!permitted) {
                Notice(
                    "Allow contacts to see names instead of numbers.",
                    Symbol.PEOPLE,
                    action = "Allow",
                    onAction = { contactsLauncher.launch(Manifest.permission.READ_CONTACTS) },
                )
            }
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        runCatching { session.sync.refresh() }
                            .onFailure { snackbar.showSnackbar(it.message ?: "Couldn't refresh") }
                        refreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    conversations.isEmpty() -> LazyColumn(Modifier.fillMaxSize()) {
                        item { EmptyState("No messages yet", "Texts the gateway sends and receives show up here.") }
                    }
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = padding.calculateBottomPadding() + 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        itemsIndexed(conversations, key = { _, c -> c.key }) { i, c ->
                            val readTo = maxOf(baseline, readUpTo[c.key] ?: 0L)
                            Column(Modifier.cardRow(i, conversations.size)) {
                                RowLine(i)
                                ConversationRow(app, c, known[c.address], Conversations.unreadCount(c, readTo)) {
                                    openThread(c.key, c.address)
                                }
                            }
                        }
                        if (hasMore) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                    OutlinedButton(
                                        enabled = !loadingOlder,
                                        onClick = {
                                            scope.launch {
                                                loadingOlder = true
                                                runCatching { session.sync.loadOlder() }
                                                    .onFailure { snackbar.showSnackbar(it.message ?: "Couldn't load") }
                                                loadingOlder = false
                                            }
                                        },
                                    ) { Text(if (loadingOlder) "Loading…" else "Load older messages") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(
    app: CompanionApp,
    c: Conversation,
    contact: io.github.jpbaking.smsgateway.companion.contacts.Contact?,
    unread: Int,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val latest = c.latest
    val bold = unread > 0
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(c.key, contact)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    contact?.name ?: app.contacts.format(c.address),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    formatShort(context, latest.createdAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val prefix = when {
                    latest.incoming -> ""
                    latest.status == "failed" -> "Not sent: "
                    else -> "You: "
                }
                Text(
                    prefix + latest.body.replace('\n', ' '),
                    style = MaterialTheme.typography.bodyMedium,
                    color = when {
                        latest.status == "failed" -> MaterialTheme.colorScheme.error
                        bold -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (unread > 0) UnreadMark(unread)
            }
        }
    }
}
