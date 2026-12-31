package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.companion.api.GatewayUrl
import io.github.jpbaking.smsgateway.companion.api.Tls
import io.github.jpbaking.smsgateway.companion.ui.ConnectionKind
import io.github.jpbaking.smsgateway.companion.ui.unencryptedWarning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayUrlTest {
    @Test
    fun `cleans up typed URLs`() {
        assertEquals("https://sms.example.com", GatewayUrl.normalize(" https://sms.example.com/ "))
        assertEquals("https://sms.example.com", GatewayUrl.normalize("https://sms.example.com/api/v1/"))
        assertEquals("https://abc.trycloudflare.com", GatewayUrl.normalize("abc.trycloudflare.com"))
        assertEquals("http://192.168.1.50:8080", GatewayUrl.normalize("192.168.1.50:8080"))
        assertEquals("https://192.168.1.50:8443", GatewayUrl.normalize("https://192.168.1.50:8443"))
        assertEquals("http://10.0.0.2:8080", GatewayUrl.normalize("10.0.0.2:8080"))
        // The usual ports for HTTPS, old and new.
        for (port in listOf(8443, 8444, 9443, 9444)) assertEquals("https://192.168.1.50:$port", GatewayUrl.normalize("192.168.1.50:$port/"))
        assertEquals("http://192.168.1.50:9000", GatewayUrl.normalize("192.168.1.50:9000"))
    }

    @Test
    fun `rejects what can't be a gateway URL`() {
        assertNull(GatewayUrl.normalize(""))
        assertNull(GatewayUrl.normalize("ftp://example.com"))
        assertNull(GatewayUrl.normalize("https://"))
    }

    @Test
    fun `plain http is flagged unless it stays on this phone`() {
        listOf("http://192.168.1.50:8080", "http://10.0.0.2", "http://sms.example.com/x", "http://[fd00::2]:8080")
            .forEach { assertTrue(it, GatewayUrl.isUnencrypted(it)) }
        listOf("https://192.168.1.50:8443", "https://sms.example.com", "http://localhost:8080", "http://127.0.0.1:8080", "http://[::1]:8080")
            .forEach { assertFalse(it, GatewayUrl.isUnencrypted(it)) }
        // A name that only starts like localhost is still another machine.
        assertTrue(GatewayUrl.isUnencrypted("http://localhost.example.com"))
    }

    @Test
    fun `fingerprints are accepted in any common form`() {
        val hex = "ab".repeat(32)
        val expected = List(32) { "AB" }.joinToString(":")
        assertEquals(expected, Tls.normalizeFingerprint(hex))
        assertEquals(expected, Tls.normalizeFingerprint(expected.lowercase()))
        assertEquals(expected, Tls.normalizeFingerprint(expected.replace(":", " ")))
        assertNull(Tls.normalizeFingerprint("AB:CD"))
        assertNull(Tls.normalizeFingerprint("zz".repeat(32)))
    }

    @Test
    fun `fingerprint format matches the gateway's`() {
        assertEquals("00:0F:A0", Tls.format(byteArrayOf(0, 15, -96)))
    }

    @Test
    fun `guesses the admin page on the local network only`() {
        assertEquals("http://192.168.1.50:8088", GatewayUrl.guessAdmin("http://192.168.1.50:8080"))
        assertEquals("https://192.168.1.50:8444", GatewayUrl.guessAdmin("https://192.168.1.50:8443"))
        assertEquals("http://localhost:8088", GatewayUrl.guessAdmin("http://localhost:8080"))
        assertEquals("http://192.168.1.50:9001", GatewayUrl.guessAdmin("http://192.168.1.50:9000"))
        assertEquals("https://192.168.1.50:9444", GatewayUrl.guessAdmin("https://192.168.1.50:9443"))
        assertEquals("http://192.168.1.50:9001", GatewayUrl.guessAdmin("http://192.168.1.50:1234"))
        assertNull(GatewayUrl.guessAdmin("https://sms.example.com"))
        assertEquals("http://192.168.1.50:8088", GatewayUrl.normalize("192.168.1.50:8088/#connect"))
    }

    @Test
    fun `only this phone itself gets http without asking`() {
        assertEquals("http://localhost", GatewayUrl.normalize("localhost"))
        assertEquals("http://localhost:9000", GatewayUrl.normalize("LocalHost:9000/"))
        assertEquals("http://localhost/x", GatewayUrl.normalize("localhost/x"))
        assertEquals("https://localhost:9443", GatewayUrl.normalize("localhost:9443"))
        assertEquals("https://localhost.example.com", GatewayUrl.normalize("localhost.example.com"))
        assertEquals("https://localhost.example.com:9000", GatewayUrl.normalize("localhost.example.com:9000"))
        assertEquals("https://localhostess.example", GatewayUrl.normalize("localhostess.example"))
        assertEquals("https://127.example.com", GatewayUrl.normalize("127.example.com"))
    }

    @Test
    fun `refuses a user name or password in an address`() {
        for (wrong in listOf("http://localhost:pass@evil.com", "localhost:pass@evil.com", "http://127.0.0.1@evil.com", "https://sms.example.com:x@evil.com/api/v1", "http://:pass@evil.com")) {
            assertNull(wrong, GatewayUrl.normalize(wrong))
        }
        // Not that the wrong part would count as the host, if one came from somewhere else.
        assertTrue(GatewayUrl.isUnencrypted("http://localhost:pass@evil.com"))
        assertTrue(GatewayUrl.isUnencrypted("http://127.0.0.1@evil.com"))
    }

    @Test
    fun `keeps the path, and nothing behind it`() {
        assertEquals("https://sms.example.com/a/b", GatewayUrl.normalize("https://sms.example.com/a/b/?x=1&y=/api/v1#z"))
        assertEquals("https://sms.example.com/a", GatewayUrl.normalize("https://sms.example.com/a/api/v1/?x=1"))
        assertEquals("http://192.168.1.50:9000", GatewayUrl.normalize("192.168.1.50:9000?x=1"))
        // A host that is called api.
        assertEquals("http://api/v1", GatewayUrl.normalize("http://api/v1"))
        assertEquals("http://[fd00::2]:9000", GatewayUrl.normalize("http://[fd00::2]:9000/"))
        assertNull(GatewayUrl.normalize("https:///sms.example.com"))
        assertNull(GatewayUrl.normalize("https://\\sms.example.com"))
    }

    @Test
    fun `only real loopback addresses stay on this phone`() {
        for (other in listOf("http://127.example.com", "http://127.0.0.1.example.com", "http://128.0.0.1", "http://127.0.0.256", "http://localhost.example.com:9000")) {
            assertTrue(other, GatewayUrl.isUnencrypted(other))
        }
        for (own in listOf("http://127.0.0.1", "http://127.255.10.99:9000", "HTTP://LOCALHOST:9000", "http://[::1]")) assertFalse(own, GatewayUrl.isUnencrypted(own))
    }

    @Test
    fun `warns about the Access credentials without encryption too`() {
        for (kind in ConnectionKind.entries) {
            assertEquals(kind.unencrypted, unencryptedWarning(kind, "http://192.168.1.50:9000", "", " "))
            for ((id, secret) in listOf("id.access" to "", "" to "secret", "id.access" to "secret")) {
                val warning = unencryptedWarning(kind, "http://192.168.1.50:9000", id, secret).orEmpty()
                assertTrue(warning, warning.startsWith(kind.unencrypted) && warning.contains("Cloudflare Access"))
            }
            assertNull(unencryptedWarning(kind, "https://sms.example.com", "id.access", "secret"))
            assertNull(unencryptedWarning(kind, "http://localhost:9000", "id.access", "secret"))
        }
    }

    @Test
    fun `refuses what no client can use`() {
        for (wrong in listOf("http://192.168.1.50:80800", "192.168.1.50:8080https://192.168.1.50:8080", "https://sms example.com")) assertNull(wrong, GatewayUrl.normalize(wrong))
    }
}
