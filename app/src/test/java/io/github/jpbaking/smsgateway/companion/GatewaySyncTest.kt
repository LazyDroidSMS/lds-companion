package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.sync.GatewaySync
import io.github.jpbaking.smsgateway.companion.sync.LinkState
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Runs [GatewaySync] against a fake gateway. */
class GatewaySyncTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    private fun message(id: String, status: String, updatedAt: Long, direction: String = "out") =
        """{"id":"$id","direction":"$direction","phoneNumber":"+15551234567","body":"hi","subscriptionId":1,"simSlot":0,""" +
            """"status":"$status","parts":1,"partsSent":0,"partsDelivered":0,"error":null,"createdAt":1,"updatedAt":$updatedAt}"""

    private val stored = CopyOnWriteArrayList(listOf("m1"))

    /** The page that [request] asks for. The newest message is the first in [stored]. */
    private fun page(request: RecordedRequest): String {
        val offset = request.requestUrl!!.queryParameter("offset")!!.toInt()
        val all = stored.toList()
        val items = all.withIndex().drop(offset).take(GatewaySync.PAGE).joinToString(",") { (i, id) ->
            message(id, "sending", 2).replace("\"createdAt\":1,", "\"createdAt\":${all.size - i},")
        }
        return """{"items":[$items],"limit":500,"offset":$offset}"""
    }

    private var eventsResponse: () -> MockResponse = { MockResponse().setResponseCode(404) }

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                if (request.getHeader("X-API-Key") != "k") return MockResponse().setResponseCode(401).setBody("""{"error":"Invalid API key"}""")
                val path = request.path.orEmpty()
                return when {
                    path == "/api/v1/sims" -> MockResponse().setBody(
                        """[{"subscriptionId":1,"slot":0,"displayName":"Work","carrierName":"Globe","number":null,"isDefaultSms":true}]""",
                    )
                    path.startsWith("/api/v1/messages") -> MockResponse().setBody(page(request))
                    path == "/api/v1/events" -> eventsResponse()
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun sync(key: String = "k") =
        GatewaySync(MutableStateFlow(GatewayConfig(server.url("/").toString().trimEnd('/'), key, null))) {}

    @Test
    fun `loads history when the stream opens, then applies events`() = runBlocking {
        eventsResponse = {
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "retry: 5000\n\n" +
                        "id: 7\nevent: sms:sent\ndata: {\"id\":\"e1\",\"event\":\"sms:sent\",\"message\":${message("m1", "sent", 3)}}\n\n" +
                        ": ping\n\n",
                )
        }
        val sync = sync()
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        withTimeout(5_000) { sync.messages.first { list -> list.any { it.id == "m1" && it.status == "sent" } } }
        assertEquals(1, sync.sims.value.size)
        assertTrue(sync.loaded.value)
        job.cancelAndJoin()
    }

    @Test
    fun `reconnects with the last event id`() = runBlocking {
        eventsResponse = {
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody("id: 41\nevent: sms:delivered\ndata: {\"message\":${message("m1", "delivered", 9)}}\n\n")
        }
        val sync = sync()
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        // The body ends, so the stream closes and the app reconnects 5 s later.
        withTimeout(10_000) {
            while (requests.count { it.path == "/api/v1/events" } < 2) kotlinx.coroutines.delay(100)
        }
        job.cancelAndJoin()
        val second = requests.filter { it.path == "/api/v1/events" }[1]
        assertEquals("41", second.getHeader("Last-Event-ID"))
    }

    @Test
    fun `drops what was deleted on the gateway, from older pages too`() = runBlocking {
        stored.clear()
        stored += (1..1200).map { "m$it" }
        val stream = java.util.concurrent.LinkedBlockingQueue<MockResponse>()
        fun answer(body: String) = MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body)
        stream += answer("retry: 5000\n\nid: 7\nevent: sms:sent\ndata: {}\n\n")
        eventsResponse = { stream.poll() ?: answer(": ping\n\n") }
        val sync = sync()
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        withTimeout(5_000) { sync.messages.first { it.size == 500 } }
        sync.loadOlder()
        assertEquals(1000, sync.messages.value.size)

        // One of them is gone from the second page, and the app learns it when it comes back.
        stored.remove("m700")
        stream += answer("id: 8\nevent: resync\ndata: {\"lastEventId\":7}\n\n")
        withTimeout(10_000) { sync.messages.first { list -> list.none { it.id == "m700" } } }
        assertEquals((1..1001).map { "m$it" } - "m700", sync.messages.value.sortedByDescending { it.createdAt }.map { it.id })

        // Nothing is left out after that.
        sync.remove("m1")
        stored.remove("m1")
        sync.loadOlder()
        assertEquals(1198, sync.messages.value.size)
        assertTrue(!sync.hasMore.value)
        job.cancelAndJoin()
    }

    @Test
    fun `falls back to polling while the stream is off`() = runBlocking {
        val sync = sync()
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        withTimeout(5_000) { sync.state.first { it == LinkState.Polling } }
        assertEquals(listOf("m1"), sync.messages.value.map { it.id })
        job.cancelAndJoin()
    }

    @Test
    fun `falls back to polling when the key may not follow the stream`() = runBlocking {
        eventsResponse = {
            MockResponse().setResponseCode(403).setBody("""{"error":"needs the 'events' scope","scope":"events"}""")
        }
        val sync = sync()
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        withTimeout(5_000) { sync.state.first { it == LinkState.Polling } }
        assertEquals(listOf("m1"), sync.messages.value.map { it.id })
        job.cancelAndJoin()
    }

    @Test
    fun `reports a rejected API key`() = runBlocking {
        val sync = sync(key = "wrong")
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        val state = withTimeout(5_000) { sync.state.first { it is LinkState.Offline } } as LinkState.Offline
        assertTrue(state.authFailed)
        job.cancelAndJoin()
    }

    @Test
    fun `stays offline while it tries again`() = runBlocking {
        val sync = sync(key = "wrong")
        val seen = CopyOnWriteArrayList<LinkState>()
        val watch = launch(Dispatchers.Unconfined) { sync.state.collect { seen += it } }
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        withTimeout(10_000) {
            while (requests.count { it.path == "/api/v1/events" } < 2) kotlinx.coroutines.delay(100)
        }
        job.cancelAndJoin()
        watch.cancelAndJoin()
        val offline = seen.indexOfFirst { it is LinkState.Offline }
        assertTrue(offline >= 0)
        assertTrue("$seen", seen.drop(offline).all { it is LinkState.Offline })
    }

    @Test
    fun `reports a Cloudflare Access refusal as offline instead of polling`() = runBlocking {
        eventsResponse = {
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "text/html; charset=UTF-8")
                .setBody("<html><body>Access denied</body></html>")
        }
        val sync = sync()
        val job = launch(Dispatchers.Default) { sync.runWhileVisible() }
        val state = withTimeout(5_000) { sync.state.first { it is LinkState.Offline } } as LinkState.Offline
        assertTrue(state.message.contains("Cloudflare Access"))
        job.cancelAndJoin()
    }
}
