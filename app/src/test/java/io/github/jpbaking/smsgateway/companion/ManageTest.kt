package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.companion.manage.ago
import io.github.jpbaking.smsgateway.companion.manage.allowed
import io.github.jpbaking.smsgateway.companion.manage.toggled
import io.github.jpbaking.smsgateway.companion.ui.sendable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManageTest {
    @Test
    fun `short codes go with sending`() {
        assertEquals(listOf("send", "read"), toggled(listOf("send"), "read"))
        assertEquals(listOf("read"), toggled(listOf("send", "read", "send:shortcode"), "send"))
        assertEquals(listOf("send", "from-later"), toggled(listOf("send", "read", "from-later"), "read"))
        assertFalse(allowed(listOf("read"), "send:shortcode"))
        assertTrue(allowed(listOf("send"), "send:shortcode"))
    }

    @Test
    fun `says how long ago something was`() {
        val minute = 60_000L
        assertEquals("just now", ago(-5, "ago"))
        assertEquals("1 minute ago", ago(minute, "ago"))
        assertEquals("47 hours ago", ago(47 * 60 * minute, "ago"))
        assertEquals("2 days ago", ago(48 * 60 * minute, "ago"))
    }

    @Test
    fun `keeps only what a header can have`() {
        assertEquals("sga-7k3m-ab", sendable(" sga-7k3m-\u200Bab\n"))
        assertEquals("", sendable(" \u2026"))
    }
}
