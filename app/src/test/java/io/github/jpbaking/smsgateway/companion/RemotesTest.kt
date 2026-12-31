package io.github.jpbaking.smsgateway.companion

import android.content.ContextWrapper
import android.content.SharedPreferences
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.companion.manage.Need
import io.github.jpbaking.smsgateway.companion.manage.Once
import io.github.jpbaking.smsgateway.companion.manage.Remote
import io.github.jpbaking.smsgateway.companion.manage.Remotes
import io.github.jpbaking.smsgateway.companion.sync.Session
import io.github.jpbaking.smsgateway.companion.sync.SessionList
import io.github.jpbaking.smsgateway.design.Range
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RemotesTest {
    private val login = GatewayConfig("http://127.0.0.1:1", "sga-secret")

    private fun session(id: String, admin: GatewayConfig? = login) =
        Session(NoContext, Phone(id, gateway = GatewayConfig("http://127.0.0.1:2", "sgw-secret"), admin = admin))

    private fun Remote.fill() = apply {
        once = Once("Key", "Copy it", "sgw-new")
        ask("Really?", "It's gone then", "Yes") { }
    }

    private fun assertEmpty(remote: Remote) {
        assertNull(remote.once)
        assertNull(remote.form)
        assertNull(remote.question)
    }

    @Test
    fun `a forgotten phone leaves neither its login nor what it said once`(): Unit = runBlocking {
        val remotes = Remotes(this) { 0 }
        val a = session("a")
        val old = remotes.of(a, login).fill()
        assertSame(old, remotes.of(a, login))

        remotes.evict("a")
        assertEmpty(old)
        // Asking it again and again is over too. Otherwise this would never return.
        withTimeout(5_000) { old.follow(emptySet<Need>(), Range.WEEK) }
        assertNotSame(old, remotes.of(a, login))
        remotes.evict("never seen")
    }

    @Test
    fun `only the phones that are left stay`(): Unit = runBlocking {
        val remotes = Remotes(this) { 0 }
        val a = session("a")
        val b = session("b")
        val gone = remotes.of(a, login).fill()
        val kept = remotes.of(b, login).fill()
        // Without the admin key, a phone counts as gone here, though its messages are still there.
        remotes.retainOnly(SessionList(listOf(session("a", admin = null), b)).managed)
        assertEmpty(gone)
        assertNotNull(kept.once)
        assertSame(kept, remotes.of(b, login))
        assertNotSame(gone, remotes.of(a, login))
    }

    @Test
    fun `another login takes the place of the old one`(): Unit = runBlocking {
        val remotes = Remotes(this) { 0 }
        val a = session("a")
        val old = remotes.of(a, login).fill()
        val new = login.copy(apiKey = "sga-other")
        assertEquals(new, remotes.of(a, new).login)
        assertEmpty(old)
    }

    @Test
    fun `an answer that comes after the phone was forgotten isn't kept`(): Unit = runBlocking {
        val remotes = Remotes(this) { 0 }
        val remote = remotes.of(session("a"), login)
        val answer = CompletableDeferred<String>()
        remote.change({ answer.await() }) { remote.once = Once("Key", "Copy it", it) }
        yield()
        remotes.evict("a")
        answer.complete("sgw-late")
        withTimeout(5_000) { while (remote.busy) yield() }
        assertNull(remote.once)
        assertNull(remote.problem)
    }
}

/** Only what a [Session] needs: settings that are empty. */
private object NoContext : ContextWrapper(null) {
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
            when (method.name) {
                "getAll" -> emptyMap<String, Any>()
                "getLong" -> args[1]
                else -> throw NotImplementedError(method.name)
            }
        } as SharedPreferences
}
