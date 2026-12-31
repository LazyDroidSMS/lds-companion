package io.github.jpbaking.smsgateway.companion.manage

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.jpbaking.smsgateway.companion.api.AdminClient
import io.github.jpbaking.smsgateway.companion.api.AdminSettings
import io.github.jpbaking.smsgateway.companion.api.AdminStatus
import io.github.jpbaking.smsgateway.companion.api.ApiException
import io.github.jpbaking.smsgateway.companion.api.ApiKey
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.api.Statistics
import io.github.jpbaking.smsgateway.companion.api.Webhook
import io.github.jpbaking.smsgateway.companion.api.isCertificateProblem
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.design.Range
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Something to say yes or no to. [title] names the phone, as there can be several. */
internal class Question(val title: String, val text: String, val yes: String, val danger: Boolean, val change: () -> Unit)

/** Something that the phone only says once. */
internal class Once(val title: String, val advice: String, val secret: String)

/**
 * What somebody is typing into a dialog. It's kept in [Remote] and not in the screen, because Android builds the screen anew when a
 * phone is turned or folded. `rememberSaveable` would keep it too, but hands it to Android, and there are secrets among it.
 */
internal sealed interface Form

/** What only some pages need, besides the status. */
internal enum class Need { SETTINGS, KEYS, WEBHOOKS, STATISTICS }

/** The admin side of a phone, as the screens see it: what it said last, and the way to change something on it. */
@Stable
internal class Remote(
    private val session: Session,
    val login: GatewayConfig,
    private val scope: CoroutineScope,
    /** Milliseconds that only ever go up. */
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    private val client = AdminClient(login)
    val name: String get() = session.phone.value.title

    var status by mutableStateOf<AdminStatus?>(null)
        private set
    var settings by mutableStateOf<AdminSettings?>(null)
        private set
    var keys by mutableStateOf<List<ApiKey>?>(null)
        private set
    var webhooks by mutableStateOf<List<Webhook>?>(null)
        private set
    var statistics by mutableStateOf<Statistics?>(null)
        private set

    /** Why there is nothing newer. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** How old all of it is, in milliseconds. */
    var age by mutableLongStateOf(0L)
        private set

    /** Nothing goes on there as far as this app can tell. */
    val asleep: Boolean get() = problem != null || status?.running == false

    /** A change is on its way. Until it's done, there can't be another one. */
    var busy by mutableStateOf(false)
        private set

    /** Where a switch is going. It already stands there while the phone does it. */
    private var goal by mutableStateOf<Pair<String, Boolean>?>(null)

    /** Why the last change didn't work, until the user has read it. */
    var refusal by mutableStateOf<String?>(null)
    var question by mutableStateOf<Question?>(null)
    var once by mutableStateOf<Once?>(null)

    /** The dialog that is open to add or enter something. */
    var form by mutableStateOf<Form?>(null)

    private var needs: Set<Need> = emptySet()
    private var range = Range.WEEK
    private var answeredAt = clock()
    private var changes = 0

    /** This app no longer has the login. */
    private var evicted = false

    /** Stops asking the phone, and forgets what was shown or typed here. There may be secrets among it. */
    fun evict() {
        evicted = true
        wipe()
    }

    private fun wipe() {
        once = null
        form = null
        question = null
    }

    /** Asks the phone again and again for the status and what a page [needs]. */
    suspend fun follow(needs: Set<Need>, range: Range) {
        this.needs = needs
        this.range = range
        while (!evicted) {
            look()
            delay(if (problem == null && status?.moving == true) MOVING_MS else REFRESH_MS)
        }
    }

    private suspend fun look() {
        val before = changes
        try {
            coroutineScope {
                val status = async { client.status() }
                val settings = if (Need.SETTINGS in needs) async { client.settings() } else null
                val keys = if (Need.KEYS in needs) async { client.keys() } else null
                val webhooks = if (Need.WEBHOOKS in needs) async { client.webhooks() } else null
                val statistics = if (Need.STATISTICS in needs) async { client.statistics(range.name.lowercase()) } else null
                status.await()
                listOfNotNull(settings, keys, webhooks, statistics).forEach { it.await() }
                // Asked before a change, and answered after it: this would show the old state again.
                if (before != changes) return@coroutineScope
                this@Remote.status = status.await()
                settings?.let { this@Remote.settings = it.await() }
                keys?.let { this@Remote.keys = it.await() }
                webhooks?.let { this@Remote.webhooks = it.await() }
                statistics?.let { this@Remote.statistics = it.await() }
                problem = null
                answeredAt = clock()
            }
        } catch (e: IOException) {
            problem = reason(e)
            age = clock() - answeredAt
        }
    }

    /** Does [what], and then [done] if it worked. Goes on if the user leaves the screen. */
    fun <T> change(what: suspend AdminClient.() -> T, done: (T) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = client.what()
                changes++
                done(result)
                // It was already on its way. What the phone says to it is for nobody anymore.
                if (evicted) wipe() else look()
            } catch (e: IOException) {
                changes++
                refusal = reason(e)
            } finally {
                busy = false
                goal = null
            }
        }
    }

    fun change(what: suspend AdminClient.() -> Unit) = change(what) { }

    /** Like [change], for the switch with this [id]. */
    fun switch(id: String, on: Boolean, what: suspend AdminClient.() -> Unit) {
        if (busy) return
        goal = id to on
        change(what)
    }

    /** Where the switch with this [id] stands, if the phone says that it's [on]. */
    fun stands(id: String, on: Boolean): Boolean = goal?.takeIf { it.first == id }?.second ?: on

    fun ask(title: String, text: String, yes: String, danger: Boolean = false, change: () -> Unit) {
        question = Question(title, text, yes, danger, change)
    }

    /** The lines of the tunnel's log, or null without an answer. Then, [problem] says why. */
    suspend fun tunnelLog(): List<String>? = try { client.tunnelLog() } catch (_: IOException) { null }

    /** How long ago [time] was, by the phone's clock. */
    fun ago(time: Long): String = ago((status?.time ?: time) - time, "ago")

    private companion object {
        const val REFRESH_MS = 5_000L
        const val MOVING_MS = 1_500L
    }
}

private fun reason(e: IOException): String = when {
    e is ApiException -> e.message.orEmpty()
    e.isCertificateProblem() -> "The certificate of the admin page isn't the one this app trusts. If it was changed on the phone, save the connection again to compare the new one."
    else -> "The phone doesn't answer: ${e.message ?: e.javaClass.simpleName}"
}

/** "just now", or "5 minutes" followed by [after]. */
internal fun ago(millis: Long, after: String): String {
    val minutes = millis / 60_000
    val (number, unit) = when {
        minutes < 1 -> return "just now"
        minutes < 60 -> minutes to "minute"
        minutes < 2 * 24 * 60 -> minutes / 60 to "hour"
        else -> minutes / (24 * 60) to "day"
    }
    return "$number $unit${if (number == 1L) "" else "s"} $after"
}

/** Keeps one [Remote] for each phone, so that turning the screen doesn't lose what the phone only says once. */
internal class Remotes(private val scope: CoroutineScope, private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private val all = HashMap<String, Remote>()

    fun of(session: Session, login: GatewayConfig): Remote =
        all[session.id]?.takeIf { it.login == login } ?: Remote(session, login, scope, clock).also { all.put(session.id, it)?.evict() }

    /** Forgets the login of this phone, and everything that came with it. */
    fun evict(phoneId: String) {
        all.remove(phoneId)?.evict()
    }

    /** Forgets all phones but these. */
    fun retainOnly(activeIds: Set<String>) = (all.keys - activeIds).forEach(::evict)
}

/** Keeps [remote] up to date while the app is on the screen. */
@Composable
internal fun Follow(remote: Remote, needs: Set<Need>, range: Range) {
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, remote, needs, range) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { remote.follow(needs, range) } }
}
