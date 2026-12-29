package io.github.jpbaking.smsgateway.companion.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.manage.ManageScreen
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.design.GatewayWindow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CompanionApp
        setContent {
            GatewayWindow(app.look, companion = true) { CompanionRoot(app) }
        }
    }

    override fun onResume() {
        super.onResume()
        // The contacts permission can be changed in system settings while the app is away.
        (application as CompanionApp).contacts.onPermissionMaybeChanged()
    }
}

/** Where the app is. Each screen except the conversation list sits on top of it. */
sealed interface Screen {
    data object Conversations : Screen

    /** [phone] is the ID of the one it was opened for, so that it never becomes a conversation of another phone. */
    data class Thread(val phone: String, val key: String, val address: String) : Screen
    data class NewMessage(val phone: String) : Screen
    data object Settings : Screen

    /** What there is about one phone, on top of the settings. */
    data class Phone(val phone: String) : Screen

    /** Without a [phone], it's for a new one. */
    data class Gateway(val phone: String?) : Screen
    data class AdminLogin(val phone: String) : Screen
    data class Manage(val phone: String) : Screen
    data object Backup : Screen
    data object Updates : Screen
}

private val ScreenSaver = Saver<Screen, List<String>>(
    save = {
        when (it) {
            Screen.Conversations -> arrayListOf("list")
            is Screen.Thread -> arrayListOf("thread", it.phone, it.key, it.address)
            is Screen.NewMessage -> arrayListOf("new", it.phone)
            Screen.Settings -> arrayListOf("settings")
            is Screen.Gateway -> ArrayList(listOfNotNull("gateway", it.phone))
            is Screen.Phone -> arrayListOf("phone", it.phone)
            is Screen.AdminLogin -> arrayListOf("admin", it.phone)
            is Screen.Manage -> arrayListOf("manage", it.phone)
            Screen.Backup -> arrayListOf("backup")
            Screen.Updates -> arrayListOf("updates")
        }
    },
    restore = {
        when (it.firstOrNull()) {
            "thread" -> Screen.Thread(it[1], it[2], it[3])
            "new" -> Screen.NewMessage(it[1])
            "settings" -> Screen.Settings
            "gateway" -> Screen.Gateway(it.getOrNull(1))
            "phone" -> Screen.Phone(it[1])
            "admin" -> Screen.AdminLogin(it[1])
            "manage" -> Screen.Manage(it[1])
            "backup" -> Screen.Backup
            "updates" -> Screen.Updates
            else -> Screen.Conversations
        }
    },
)

@Composable
private fun CompanionRoot(app: CompanionApp) {
    val sessions by app.sessions.state.collectAsStateWithLifecycle()
    var screen by rememberSaveable(stateSaver = ScreenSaver) {
        mutableStateOf(if (sessions.all.isEmpty()) Screen.Gateway(null) else Screen.Conversations)
    }
    val home = { screen = Screen.Conversations }
    val settings = { screen = Screen.Settings }
    fun phone(id: String) { screen = Screen.Phone(id) }

    /** The screen below this one. */
    fun back() {
        when (val s = screen) {
            is Screen.Gateway -> if (s.phone == null) settings() else phone(s.phone)
            is Screen.AdminLogin -> phone(s.phone)
            is Screen.Manage -> phone(s.phone)
            is Screen.Phone, Screen.Backup, Screen.Updates -> settings()
            else -> home()
        }
    }

    BackHandler(enabled = screen != Screen.Conversations, onBack = ::back)

    /** Shows [content] for the phone with this ID, or goes back if it has been forgotten in the meantime. */
    @Composable
    fun ForPhone(id: String, content: @Composable (Session) -> Unit) {
        val session = sessions.all.firstOrNull { it.id == id }
        if (session == null) LaunchedEffect(id) { home() } else key(id) { content(session) }
    }

    when (val s = screen) {
        Screen.Conversations -> ConversationListScreen(
            app, sessions,
            openThread = { phone, key, address -> screen = Screen.Thread(phone, key, address) },
            newMessage = { screen = Screen.NewMessage(it) },
            openSettings = settings,
            openGateway = { screen = Screen.Gateway(it) },
            openUpdates = { screen = Screen.Updates },
        )
        is Screen.Thread -> ForPhone(s.phone) {
            ThreadScreen(app, it, sessions.several, s.key, s.address, back = home, openGateway = { screen = Screen.Gateway(s.phone) })
        }
        is Screen.NewMessage -> ForPhone(s.phone) {
            NewMessageScreen(
                app, it, sessions.several,
                back = home,
                open = { number -> screen = Screen.Thread(s.phone, app.contacts.conversationKey(number), number) },
            )
        }
        Screen.Settings -> SettingsScreen(app, sessions, back = home, open = { screen = it })
        is Screen.Gateway -> key(s.phone) {
            GatewayScreen(
                app, remember(sessions, s.phone) { app.sessions.phones.all.firstOrNull { it.id == s.phone } },
                back = ::back,
                // A new phone is there to be used. Whoever changes one goes back to where it was.
                saved = if (s.phone == null) home else ::back,
                restoreBackup = { screen = Screen.Backup },
            )
        }
        is Screen.Phone -> ForPhone(s.phone) { PhoneScreen(app, it, back = settings, open = { next -> screen = next }) }
        is Screen.AdminLogin -> ForPhone(s.phone) { session ->
            val phone by session.phone.collectAsStateWithLifecycle()
            AdminLoginScreen(app, phone, back = ::back, saved = { screen = Screen.Manage(s.phone) })
        }
        is Screen.Manage -> ForPhone(s.phone) { ManageScreen(app, it, back = ::back, edit = { screen = Screen.AdminLogin(s.phone) }) }
        Screen.Backup -> BackupScreen(app, back = settings)
        Screen.Updates -> UpdateScreen(app, back = settings)
    }
}
