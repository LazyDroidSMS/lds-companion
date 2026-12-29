package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.companion.data.Phones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhonesTest {
    private fun phone(id: String, name: String? = null, url: String = "https://$id.example.com") = Phone(id, name, GatewayConfig(url, "sgw_secret"))
    private val two = Phones().with(phone("a", "Attic")).with(phone("b"))

    @Test fun `a new phone is in use, and a change to another one doesn't switch to it`() {
        assertEquals("b", two.inUseId)
        val renamed = two.with(phone("a", "Cellar"))
        assertEquals("b", renamed.inUseId)
        assertEquals(listOf("Cellar", "b.example.com"), renamed.all.map { it.title })
        assertEquals("a", two.using("a").inUseId)
        assertEquals("b", two.using("nobody").inUseId)
    }

    @Test fun `after forgetting the one in use, somebody has to choose, unless there is only one left`() {
        val three = two.with(phone("c"))
        assertNull(three.without("c").inUseId)
        assertEquals("c", three.without("a").inUseId)
        assertEquals("a", two.without("b").inUseId)
        assertEquals(Phones(), two.without("a").without("b"))
    }

    @Test fun `phones that can't be told apart`() {
        assertNull(two.problem(phone("c", "Office")))
        assertNull(two.problem(phone("a", "attic")))
        assertTrue(two.problem(phone("c", "ATTIC"))!!.contains("already called"))
        assertTrue(two.problem(phone("c", url = "https://a.example.com"))!!.contains("It's Attic"))
        assertTrue(two.problem(phone("c", "x".repeat(31)))!!.contains("30"))
    }

    @Test fun `secrets don't end up in logs`() {
        assertFalse("$two ${phone("a").gateway}".contains("sgw_secret"))
    }
}
