package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.companion.api.Message
import io.github.jpbaking.smsgateway.companion.sync.MessageStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageStoreTest {
    private fun msg(status: String, updatedAt: Long) = Message(
        id = "m1", direction = "out", phoneNumber = "+15551234567", body = "hi",
        status = status, createdAt = 0, updatedAt = updatedAt,
    )

    @Test
    fun `newer status replaces older`() {
        val store = MessageStore()
        assertTrue(store.merge(listOf(msg("queued", 1))))
        assertTrue(store.merge(listOf(msg("sent", 2))))
        assertEquals("sent", store.snapshot().single().status)
    }

    @Test
    fun `a stale reload doesn't undo a newer event`() {
        val store = MessageStore()
        store.merge(listOf(msg("delivered", 5)))
        assertFalse(store.merge(listOf(msg("sending", 3))))
        assertEquals("delivered", store.snapshot().single().status)
    }

    @Test
    fun `the same message again is not a change`() {
        val store = MessageStore()
        store.merge(listOf(msg("sent", 2)))
        assertFalse(store.merge(listOf(msg("sent", 2))))
    }

    private fun text(id: String, at: Long) = msg("sent", at).copy(id = id, createdAt = at)

    private fun MessageStore.held() = snapshot().map { it.id }.toSet()

    @Test
    fun `a reload drops what was deleted on the gateway`() {
        val store = MessageStore()
        store.merge(listOf(text("a", 1), text("b", 2), text("c", 3), text("d", 4)))
        // Only the newest two were asked for, so nothing is known about a. b is as old as the oldest answer.
        store.merge(listOf(text("b2", 2)))
        assertEquals(1, store.reload(listOf(text("d", 4), text("b", 2)), everything = false, store.ids()))
        assertEquals(setOf("a", "b", "b2", "d"), store.held())
        assertEquals(3, store.reload(listOf(text("d", 4)), everything = true, store.ids()))
        assertEquals(setOf("d"), store.held())
        assertEquals(1, store.reload(emptyList(), everything = true, store.ids()))
    }

    @Test
    fun `a reload keeps what came in since it was asked for`() {
        val store = MessageStore()
        store.merge(listOf(text("a", 1)))
        val before = store.ids()
        store.merge(listOf(text("b", 2)))
        assertEquals(0, store.reload(listOf(text("a", 1)), everything = true, before))
        assertEquals(setOf("a", "b"), store.held())
    }

    @Test
    fun `a slow reload doesn't bring back what was deleted here`() {
        val store = MessageStore()
        store.merge(listOf(text("a", 1), text("b", 2)))
        assertTrue(store.remove("a"))
        assertFalse(store.remove("a"))
        store.merge(listOf(text("a", 1)))
        store.reload(listOf(text("a", 1), text("b", 2)), everything = true, store.ids())
        assertEquals(setOf("b"), store.held())
    }
}
