package io.github.jpbaking.smsgateway.companion.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.jpbaking.smsgateway.companion.CompanionApp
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
    data class Thread(val key: String, val address: String) : Screen
    data object NewMessage : Screen
    data object Settings : Screen

    /** These three sit on top of the settings. */
    data object Gateway : Screen
    data object Backup : Screen
    data object Updates : Screen
}

private val ScreenSaver = Saver<Screen, List<String>>(
    save = {
        when (it) {
            Screen.Conversations -> arrayListOf("list")
            is Screen.Thread -> arrayListOf("thread", it.key, it.address)
            Screen.NewMessage -> arrayListOf("new")
            Screen.Settings -> arrayListOf("settings")
            Screen.Gateway -> arrayListOf("gateway")
            Screen.Backup -> arrayListOf("backup")
            Screen.Updates -> arrayListOf("updates")
        }
    },
    restore = {
        when (it.firstOrNull()) {
            "thread" -> Screen.Thread(it[1], it[2])
            "new" -> Screen.NewMessage
            "settings" -> Screen.Settings
            "gateway" -> Screen.Gateway
            "backup" -> Screen.Backup
            "updates" -> Screen.Updates
            else -> Screen.Conversations
        }
    },
)

@Composable
private fun CompanionRoot(app: CompanionApp) {
    var screen by rememberSaveable(stateSaver = ScreenSaver) {
        mutableStateOf(if (app.settings.config.value == null) Screen.Gateway else Screen.Conversations)
    }
    val home = { screen = Screen.Conversations }
    val settings = { screen = Screen.Settings }
    val gateway = { screen = Screen.Gateway }
    val inSettings = screen == Screen.Gateway || screen == Screen.Backup || screen == Screen.Updates

    BackHandler(enabled = screen != Screen.Conversations) { if (inSettings) settings() else home() }

    when (val s = screen) {
        Screen.Conversations -> ConversationListScreen(
            app,
            openThread = { key, address -> screen = Screen.Thread(key, address) },
            newMessage = { screen = Screen.NewMessage },
            openSettings = settings,
            openGateway = gateway,
            openUpdates = { screen = Screen.Updates },
        )
        is Screen.Thread -> ThreadScreen(app, s.key, s.address, back = home, openGateway = gateway)
        Screen.NewMessage -> NewMessageScreen(
            app,
            back = home,
            open = { number -> screen = Screen.Thread(app.contacts.conversationKey(number), number) },
        )
        Screen.Settings -> SettingsScreen(app, back = home, open = { screen = it })
        Screen.Gateway -> GatewayScreen(app, back = settings, saved = home, restoreBackup = { screen = Screen.Backup })
        Screen.Backup -> BackupScreen(app, back = settings)
        Screen.Updates -> UpdateScreen(app, back = settings)
    }
}
