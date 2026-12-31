package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.companion.api.AdminClient
import io.github.jpbaking.smsgateway.companion.api.ApiException
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.api.NewWebhook
import io.github.jpbaking.smsgateway.companion.api.SendLimits
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AdminClientTest {
    private val phone = MockWebServer()
    private lateinit var client: AdminClient

    @Before
    fun start() {
        phone.start()
        client = AdminClient(GatewayConfig(phone.url("/").toString().trimEnd('/'), "sga-key", accessClientId = "id.access", accessClientSecret = "secret"))
    }

    @After
    fun stop() = phone.shutdown()

    private fun answer(body: String, code: Int = 200) = phone.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))

    @Test
    fun `reads the status in the documentation, and a field from later`(): Unit = runBlocking {
        answer(STATUS)
        val status = client.status()
        assertTrue(status.running)
        assertFalse(status.moving)
        assertEquals("http://192.168.1.50:8080", status.server.addresses.single().url)
        assertEquals(100, status.phone.batteryPercent)
        assertEquals(5, status.today.bySim.single().received)
        assertNull(status.update.available)

        val request = phone.takeRequest()
        assertEquals("GET /api/v1/status HTTP/1.1", request.requestLine)
        assertEquals("Bearer sga-key", request.getHeader("Authorization"))
        assertEquals("id.access", request.getHeader("CF-Access-Client-Id"))
        assertNull(request.getHeader("X-API-Key"))
    }

    @Test
    fun `knows whether the phone finds its hostnames itself`(): Unit = runBlocking {
        answer(STATUS)
        assertFalse(client.status().knowsRoutes)
        answer(
            STATUS.replace("\"backup\"],", "\"backup\", \"tunnel-routes\"],")
                .replace("\"connections\": 0", "\"connections\": 4, \"apiHostname\": \"sms.example.com\", \"adminHostname\": null"),
        )
        val status = client.status()
        assertTrue(status.knowsRoutes)
        assertEquals("sms.example.com", status.tunnel.apiHostname)
        assertNull(status.tunnel.adminHostname)
    }

    @Test
    fun `sends only the settings that change`(): Unit = runBlocking {
        answer("""{"error":"Something else."}""", 400)
        runCatching { client.change("retentionDays" to 14, "startOnBoot" to true, "tunnelHostname" to "sms.example.com") }
        val request = phone.takeRequest()
        assertEquals("PATCH /api/v1/settings HTTP/1.1", request.requestLine)
        assertEquals("""{"retentionDays":14,"startOnBoot":true,"tunnelHostname":"sms.example.com"}""", request.body.readUtf8())
    }

    @Test
    fun `changes sending limits, and says so if there are none`(): Unit = runBlocking {
        val key = """{"id":"1","name":"a","prefix":"sgw_1234","scopes":["send"],"enabled":true,"createdAt":1"""
        answer("""$key,"countries":["PH"],"maxParts":6,"ratePerMinute":10,"ratePerDay":200}""")
        val changed = client.setLimits("1", SendLimits(listOf("PH"), 6, 10, 200))
        assertEquals(listOf("PH") to 200, changed.countries to changed.ratePerDay)
        assertEquals("""{"countries":["PH"],"maxParts":6,"ratePerMinute":10,"ratePerDay":200}""", phone.takeRequest().body.readUtf8())

        // An older gateway doesn't send them.
        answer("$key}")
        val free = client.setLimits("1", SendLimits(null, 0, 0, 0))
        assertEquals(null to 0, free.countries to free.maxParts)
        assertEquals("""{"countries":null,"maxParts":0,"ratePerMinute":0,"ratePerDay":0}""", phone.takeRequest().body.readUtf8())
    }

    @Test
    fun `creates, changes and revokes API keys`(): Unit = runBlocking {
        val key = """{"id":"1","name":"a \"b\"","prefix":"sgw_1234","scopes":["send"],"enabled":true,"needsReview":false,"createdAt":1,"lastUsedAt":null,"key":"sgw_12345678"}"""
        answer(key, 201)
        val made = client.createKey("a \"b\"", listOf("send"))
        assertEquals("sgw_12345678", made.key)
        assertFalse(made.toString().contains("sgw_"))
        assertEquals("""{"name":"a \"b\"","scopes":["send"]}""", phone.takeRequest().body.readUtf8())

        answer(key)
        client.setScopes("1", listOf("send", "send:shortcode"))
        assertEquals("""{"scopes":["send","send:shortcode"]}""", phone.takeRequest().body.readUtf8())

        phone.enqueue(MockResponse().setResponseCode(204))
        client.revokeKey("1")
        assertEquals("DELETE /api/v1/keys/1 HTTP/1.1", phone.takeRequest().requestLine)
    }

    @Test
    fun `adds webhooks`(): Unit = runBlocking {
        answer("""{"id":"1","url":"https://example.com","events":["sms:received"],"headers":[],"insecure":false,"enabled":true,"createdAt":1,"createdVia":"admin","createdBy":"me","secret":"s"}""", 201)
        assertEquals("s", client.addWebhook(NewWebhook("https://example.com", listOf("sms:received"), false)).secret)
        assertEquals("""{"url":"https://example.com","events":["sms:received"],"insecure":false}""", phone.takeRequest().body.readUtf8())
    }

    @Test
    fun `says what the phone says`(): Unit = runBlocking {
        answer("""{"error":"The tunnel needs its token first."}""", 400)
        try {
            client.change("tunnel" to true)
            fail()
        } catch (e: ApiException) {
            assertEquals("The tunnel needs its token first.", e.message)
        }
    }

    @Test
    fun `deletes texts, if the phone can`(): Unit = runBlocking {
        answer(STATUS)
        try {
            client.deleteMessage("m1")
            fail()
        } catch (e: ApiException) {
            assertEquals("Deleting texts from here needs LazyDroidSMS 1.7.0 or newer on the phone. It has 1.5.0.", e.message)
        }
        phone.takeRequest()
        assertEquals(1, phone.requestCount)

        val newer = STATUS.replace("\"backup\"],", "\"backup\", \"delete-messages\"],")
        answer(newer)
        phone.enqueue(MockResponse().setResponseCode(204))
        client.deleteMessage("m1")
        phone.takeRequest()
        assertEquals("DELETE /api/v1/messages/m1 HTTP/1.1", phone.takeRequest().requestLine)

        // Already gone.
        answer(newer)
        answer("""{"error":"No such message"}""", 404)
        client.deleteMessage("m1")

        answer(newer)
        answer("""{"error":"It's still being sent."}""", 409)
        try {
            client.deleteMessage("m1")
            fail()
        } catch (e: ApiException) {
            assertEquals("It's still being sent.", e.message)
        }
    }

    @Test
    fun `an ID never becomes another address`(): Unit = runBlocking {
        // Would answer whatever is asked, so that only the client itself can refuse.
        repeat(3) { answer(STATUS.replace("\"backup\"],", "\"backup\", \"delete-messages\"],")) }
        for (id in listOf("../keys/k1", "..", ".", "", " ", "a/b", "a\\b", "..\\keys\\k1")) {
            val calls = listOf<suspend () -> Unit>(
                { client.deleteMessage(id) },
                { client.switchKey(id, true) },
                { client.setScopes(id, listOf("send")) },
                { client.regenerateKey(id) },
                { client.revokeKey(id) },
                { client.switchWebhook(id, true) },
                { client.deleteWebhook(id) },
            )
            for (call in calls) {
                try {
                    call()
                    fail(id)
                } catch (e: IOException) {
                    assertEquals("The phone gave this an ID that can't be used.", e.message)
                }
            }
        }
        assertEquals(0, phone.requestCount)
    }

    @Test
    fun `encodes what goes into an address`(): Unit = runBlocking {
        phone.enqueue(MockResponse().setResponseCode(204))
        client.revokeKey("k1?x=1#y%2F")
        assertEquals("DELETE /api/v1/keys/k1%3Fx=1%23y%252F HTTP/1.1", phone.takeRequest().requestLine)

        answer("{}", 400)
        runCatching { client.statistics("day&x=1#y") }
        assertEquals("GET /api/v1/stats?range=day%26x%3D1%23y HTTP/1.1", phone.takeRequest().requestLine)

        answer("{}", 400)
        runCatching { client.tunnelLog() }
        assertEquals("GET /api/v1/tunnel/log HTTP/1.1", phone.takeRequest().requestLine)
    }

    @Test
    fun `keeps the path of an address`(): Unit = runBlocking {
        answer(STATUS)
        AdminClient(GatewayConfig(phone.url("/phones/a").toString(), "sga-key")).status()
        assertEquals("GET /phones/a/api/v1/status HTTP/1.1", phone.takeRequest().requestLine)
    }

    @Test
    fun `helps to find the address`(): Unit = runBlocking {
        for (wrong in listOf(MockResponse().setResponseCode(404).setBody("Not here"), MockResponse().setBody("<html>Hello</html>"), MockResponse().setBody("{}"))) {
            phone.enqueue(wrong)
            try {
                client.check()
                fail()
            } catch (e: IOException) {
                assertTrue(e.message, e.message!!.startsWith("The admin page isn't at this address."))
            }
        }
        answer("""{"error":"Missing or invalid API key"}""", 401)
        try {
            client.check()
            fail()
        } catch (e: ApiException) {
            assertEquals(401, e.code)
            assertTrue(e.message!!.contains("Connect \u2192 Admin page"))
        }
    }

    private companion object {
        /** From docs/admin-api.md of LazyDroidSMS. */
        val STATUS = """
            {
              "time": 1798544543541, "version": "1.5.0", "somethingNew": {"a": 1},
              "features": ["settings", "keys", "webhooks", "stats", "tunnel-log", "update", "backup"],
              "connection": { "cloudflare": false, "access": false, "tailscale": false, "key": "my-laptop" },
              "server": { "state": "running", "problem": null, "port": 8080, "httpsPort": null,
                "addresses": [{ "from": "local", "url": "http://192.168.1.50:8080" }] },
              "phone": { "model": "Pixel 6a", "android": "17", "batteryPercent": 100, "charging": true, "batteryCelsius": 25.0 },
              "sims": [{ "subscriptionId": 1, "slot": 0, "displayName": "SIM 1", "carrierName": "Carrier", "number": null, "isDefaultSms": true }],
              "tunnel": { "state": "off", "problem": null, "connections": 0 },
              "today": { "received": 5, "sent": 2, "failed": 0, "onTheWay": 0, "bySim": [{ "slot": 0, "received": 5, "sent": 2 }] },
              "usage": { "cpuPercent": 0.5, "memoryBytes": 95200000, "phoneMemoryBytes": 5900000000, "phoneFreeMemoryBytes": 2500000000,
                "diskBytes": 51700000, "phoneDiskBytes": 118000000000, "phoneFreeDiskBytes": 60000000000 },
              "apiKeys": 1, "webhooks": 1, "listeners": 0,
              "backup": { "folder": true, "folderName": "Backups", "running": false, "lastAt": null, "lastFile": null, "problem": null },
              "update": { "activity": "idle", "percent": null, "available": null, "notesUrl": null, "alone": true, "checkedAt": null, "problem": null },
              "problems": []
            }
        """.trimIndent()
    }
}
