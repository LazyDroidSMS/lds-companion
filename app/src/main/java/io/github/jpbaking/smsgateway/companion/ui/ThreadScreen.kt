package io.github.jpbaking.smsgateway.companion.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.Message
import io.github.jpbaking.smsgateway.companion.api.Sim
import io.github.jpbaking.smsgateway.companion.manage.Dialogs
import io.github.jpbaking.smsgateway.companion.manage.Remote
import io.github.jpbaking.smsgateway.companion.sync.Conversations
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.design.Bubble
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.Symbol
import io.github.jpbaking.smsgateway.design.SymbolIcon
import io.github.jpbaking.smsgateway.design.palette
import io.github.jpbaking.smsgateway.design.symbolSize
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(app: CompanionApp, session: Session, several: Boolean, key: String, address: String, back: () -> Unit, openGateway: () -> Unit) {
    val phone by session.phone.collectAsStateWithLifecycle()
    val all by session.sync.messages.collectAsStateWithLifecycle()
    val sims by session.sync.sims.collectAsStateWithLifecycle()
    val state by session.sync.state.collectAsStateWithLifecycle()
    val hasMore by session.sync.hasMore.collectAsStateWithLifecycle()
    val known by app.contacts.known.collectAsStateWithLifecycle()
    val generation by app.contacts.generation.collectAsStateWithLifecycle()

    val messages = remember(all, key) {
        all.filter { app.contacts.conversationKey(it.phoneNumber) == key }.sortedWith(Conversations.NEWEST_FIRST)
    }
    // Reply to the number as the newest message has it; for a new conversation, as entered.
    val replyTo = messages.firstOrNull()?.phoneNumber ?: address
    val severalNumbers = remember(messages) { Conversations.severalNumbers(messages) }
    LaunchedEffect(replyTo, generation) { app.contacts.resolve(listOf(replyTo)) }
    val contact = known[replyTo]
    // Only with an admin key can the app delete texts.
    val remote = phone.admin?.let { app.remotes.of(session, it) }
    var deleting by remember { mutableStateOf<String?>(null) }

    fun askToDelete(m: Message, remote: Remote) = remote.ask(
        "Delete this text from ${phone.title}?",
        "It's deleted from the gateway for good. The phone's own messages, backups, and apps and webhooks that already got it keep their copy.",
        "Delete",
        danger = true,
    ) {
        deleting = m.id
        remote.change {
            deleteMessage(m.id)
            session.sync.remove(m.id)
        }
    }

    // Seen while open, so it no longer counts as unread.
    val newestIn = messages.firstOrNull { it.incoming }?.createdAt
    LaunchedEffect(key, newestIn) { if (newestIn != null) session.readState.markRead(key, newestIn) }

    // The SIM follows the conversation (where the newest message came in) until one is picked.
    var pickedSubscription by rememberSaveable(key) { mutableStateOf<Int?>(null) }
    val autoSim = remember(messages, sims) { Conversations.replySim(messages, sims) }
    val sim = sims.firstOrNull { it.subscriptionId == pickedSubscription } ?: autoSim

    var draft by rememberSaveable(key) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var loadingOlder by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    // Keep the newest message in view when one arrives or is sent.
    LaunchedEffect(messages.firstOrNull()?.id) {
        if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }

    fun send(body: String, using: Sim?, clearDraft: Boolean) {
        scope.launch {
            sending = true
            runCatching { session.sync.send(replyTo, body, using) }
                .onSuccess { if (clearDraft) draft = "" }
                .onFailure { snackbar.showSnackbar(it.message ?: "Couldn't send") }
            sending = false
        }
    }

    remote?.let { Dialogs(it) }

    Scaffold(
        topBar = {
            Header(
                contact?.name ?: app.contacts.format(replyTo),
                listOfNotNull(
                    app.contacts.format(replyTo).takeIf { contact != null },
                    listOfNotNull("On ${phone.title}".takeIf { several }, state.words().takeIf { state.asleep }).joinToString(". ").ifEmpty { null },
                ).joinToString("\n").ifEmpty { null },
                asleep = state.asleep,
                back = back,
                art = { Avatar(key, contact, size = 52.dp) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LinkNotice(state, openGateway)
            // Exactly as it's sent. Written nicely, two numbers could look the same.
            if (severalNumbers) Notice("The texts here have different numbers, or one written in different ways. Replies go to $replyTo.", Symbol.WARNING)
            LazyColumn(
                state = listState,
                reverseLayout = true,
                modifier = Modifier.weight(1f).readable(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
            ) {
                if (messages.isEmpty()) {
                    item { EmptyState("New conversation", "Your message goes out through the gateway.") }
                }
                itemsIndexed(messages, key = { _, m -> m.id }) { i, m ->
                    val older = messages.getOrNull(i + 1)
                    Column {
                        if (older == null || !isSameDay(older.createdAt, m.createdAt)) DaySeparator(m.createdAt)
                        Bubble(
                            m,
                            showSim = sims.size > 1,
                            sims = sims,
                            onRetry = { send(m.body, Conversations.match(m, sims) ?: sim, clearDraft = false) },
                            // Its status still changes while it's being sent.
                            onDelete = remote?.takeIf { m.status != "queued" && m.status != "sending" }?.let { { askToDelete(m, it) } },
                            busy = remote?.busy == true,
                            going = remote?.busy == true && deleting == m.id,
                        )
                    }
                }
                if (hasMore && messages.isNotEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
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
            Composer(
                // Right where the text is written, so that it doesn't go out from the wrong phone.
                hint = if (several) "Text from ${phone.title}" else "Text message",
                draft = draft,
                onDraft = { draft = it },
                sim = sim,
                sims = sims,
                autoPicked = pickedSubscription == null,
                onPickSim = { pickedSubscription = it.subscriptionId },
                canSend = draft.isNotBlank() && !sending,
                onSend = { send(draft.trim(), sim, clearDraft = true) },
            )
        }
    }
}

@Composable
private fun DaySeparator(millis: Long) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
        Text(formatDay(millis), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    m: Message,
    showSim: Boolean,
    sims: List<Sim>,
    onRetry: () -> Unit,
    /** Null if it can't be deleted from here. */
    onDelete: (() -> Unit)?,
    /** Something else is being changed on the phone, so this can't be deleted yet. */
    busy: Boolean,
    /** It's being deleted. */
    going: Boolean,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val failed = m.status == "failed"
    val bubbleColor = when {
        m.incoming -> MaterialTheme.colorScheme.surfaceContainerHighest
        failed -> MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val shape = if (m.incoming) {
        RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomEnd = 18.dp, bottomStart = 18.dp)
    }
    Column(
        Modifier.fillMaxWidth().alpha(if (going) 0.4f else 1f),
        horizontalAlignment = if (m.incoming) Alignment.Start else Alignment.End,
    ) {
        Box {
            Surface(
                color = bubbleColor,
                shape = shape,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .combinedClickable(
                        onClick = { if (failed) onRetry() },
                        onLongClickLabel = if (onDelete == null) "Copy" else "Copy or delete",
                        // With nothing to choose from, there's no need to ask.
                        onLongClick = { if (onDelete == null) copy(context, m.body) else menu = true },
                    ),
            ) {
                Text(m.body, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), style = MaterialTheme.typography.bodyLarge)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Copy") },
                    leadingIcon = { SymbolIcon(Symbol.COPY, Modifier.symbolSize(20.dp)) },
                    onClick = { menu = false; copy(context, m.body) },
                )
                if (onDelete != null) DropdownMenuItem(
                    text = { Text("Delete") },
                    leadingIcon = { SymbolIcon(Symbol.DELETE, Modifier.symbolSize(20.dp)) },
                    enabled = !busy,
                    onClick = { menu = false; onDelete() },
                )
            }
        }
        val parts = buildList {
            add(formatTime(context, m.createdAt))
            if (showSim) {
                val s = Conversations.match(m, sims)
                add(s?.let { "SIM ${it.slot + 1}" } ?: m.simSlot?.let { "SIM ${it + 1}" } ?: "")
            }
            if (!m.incoming) add(statusText(m))
        }.filter { it.isNotEmpty() }
        Row(
            Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (!m.incoming) StatusMark(m.status)
            Text(
                parts.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The same marks as in the gateway app. The words next to it say the same. */
@Composable
private fun StatusMark(status: String) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val (symbol, tint) = when (status) {
        "queued", "sending" -> Symbol.TIME to muted
        "sent" -> Symbol.TICK to muted
        "delivered" -> Symbol.GOOD to palette.good
        "failed" -> Symbol.FAILED to MaterialTheme.colorScheme.error
        else -> return
    }
    SymbolIcon(symbol, Modifier.symbolSize(15.dp), tint = tint)
}

private fun statusText(m: Message): String = when (m.status) {
    "queued" -> "Queued"
    "sending" -> "Sending…"
    "sent" -> "Sent"
    "delivered" -> "Delivered"
    "failed" -> "Not sent" + (m.error?.let { ": $it" } ?: "") + ". Tap to retry"
    else -> m.status
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Message", text))
    // Android 13+ shows its own confirmation.
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun Composer(
    hint: String,
    draft: String,
    onDraft: (String) -> Unit,
    sim: Sim?,
    sims: List<Sim>,
    autoPicked: Boolean,
    onPickSim: (Sim) -> Unit,
    canSend: Boolean,
    onSend: () -> Unit,
) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.wrapContentWidth().readable().padding(horizontal = 14.dp, vertical = 6.dp)) {
            if (sim != null) {
                var open by remember { mutableStateOf(false) }
                Box {
                    AssistChip(
                        onClick = { if (sims.size > 1) open = true },
                        label = { Text(if (sims.size > 1 && autoPicked) "${sim.label} (auto)" else sim.label) },
                        leadingIcon = { SymbolIcon(Symbol.SIM, Modifier.symbolSize(18.dp)) },
                    )
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        sims.forEach { s ->
                            DropdownMenuItem(
                                text = { Text(s.label + (s.number?.let { "\n$it" } ?: "")) },
                                onClick = { onPickSim(s); open = false },
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = draft,
                    onValueChange = onDraft,
                    placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f),
                    maxLines = 6,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(onClick = onSend, enabled = canSend) {
                    SymbolIcon(Symbol.SEND, description = "Send")
                }
            }
        }
    }
}
