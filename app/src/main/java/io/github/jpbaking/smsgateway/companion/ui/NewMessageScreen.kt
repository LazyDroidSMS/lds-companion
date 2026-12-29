package io.github.jpbaking.smsgateway.companion.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.contacts.Contact
import io.github.jpbaking.smsgateway.companion.contacts.ContactMatch
import io.github.jpbaking.smsgateway.companion.sync.Conversations
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.design.Header
import io.github.jpbaking.smsgateway.design.Muted
import io.github.jpbaking.smsgateway.design.Pose
import io.github.jpbaking.smsgateway.design.Symbol
import kotlinx.coroutines.delay

/** Pick who to text: a contact, a recent conversation, or a typed number. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewMessageScreen(app: CompanionApp, session: Session, several: Boolean, back: () -> Unit, open: (number: String) -> Unit) {
    val phone by session.phone.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val permitted by app.contacts.permitted.collectAsStateWithLifecycle()
    val messages by session.sync.messages.collectAsStateWithLifecycle()
    val known by app.contacts.known.collectAsStateWithLifecycle()
    var matches by remember { mutableStateOf<List<ContactMatch>>(emptyList()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        app.contacts.onPermissionMaybeChanged()
    }

    LaunchedEffect(query, permitted) {
        delay(150)
        matches = app.contacts.search(query)
    }

    val recent = remember(messages) {
        Conversations.group(messages, app.contacts::conversationKey).take(50)
    }
    val q = query.trim()
    val recentMatches = recent.filter { c ->
        q.isEmpty() || c.address.contains(q) || known[c.address]?.name?.contains(q, ignoreCase = true) == true
    }.take(if (q.isEmpty()) 10 else 5)
    val typedNumber = q.takeIf { it.isNotEmpty() && it.all { ch -> ch.isDigit() || ch in "+-() ." } && it.any(Char::isDigit) }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Scaffold(
        topBar = {
            Header("New conversation", if (several) "From ${phone.title}" else "To a contact or any number", Pose.MESSAGES, back = back)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("To") },
                placeholder = { Text("Name or number") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { typedNumber?.let { open(it.filter { c -> c.isDigit() || c == '+' }) } }),
                modifier = Modifier.readable().padding(horizontal = 14.dp).padding(top = 10.dp).focusRequester(focus),
            )
            if (!permitted) {
                Notice("Allow contacts to search them by name.", Symbol.PEOPLE, action = "Allow") {
                    launcher.launch(Manifest.permission.READ_CONTACTS)
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (typedNumber != null) {
                    item {
                        PickRow(
                            0, 1,
                            key = typedNumber,
                            contact = null,
                            title = "Send to ${app.contacts.format(typedNumber)}",
                            subtitle = null,
                        ) { open(typedNumber.filter { it.isDigit() || it == '+' }) }
                    }
                }
                if (recentMatches.isNotEmpty()) {
                    item { ListTitle("Recent") }
                    itemsIndexed(recentMatches, key = { _, c -> "r:" + c.key }) { i, c ->
                        val contact = known[c.address]
                        PickRow(i, recentMatches.size, c.key, contact, contact?.name ?: app.contacts.format(c.address), if (contact != null) app.contacts.format(c.address) else null) {
                            open(c.address)
                        }
                    }
                }
                if (matches.isNotEmpty()) {
                    item { ListTitle("Contacts") }
                    itemsIndexed(matches, key = { _, m -> "c:" + m.name + m.number }) { i, m ->
                        PickRow(
                            i, matches.size,
                            app.contacts.conversationKey(m.number),
                            Contact(m.name, m.photoUri),
                            m.name,
                            listOfNotNull(m.label, app.contacts.format(m.number)).joinToString(" · "),
                        ) { open(m.number) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListTitle(title: String) {
    Text(title, Modifier.readable().padding(start = 30.dp, top = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

/** Row [index] of [count] in its card. */
@Composable
private fun PickRow(index: Int, count: Int, key: String, contact: Contact?, title: String, subtitle: String?, onClick: () -> Unit) = Column(Modifier.cardRow(index, count)) {
    RowLine(index)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(key, contact)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Muted(subtitle)
        }
    }
}
