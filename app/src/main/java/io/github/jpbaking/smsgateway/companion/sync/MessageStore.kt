package io.github.jpbaking.smsgateway.companion.sync

import io.github.jpbaking.smsgateway.companion.api.Message

/**
 * Messages by id. A message that arrives again (from a reload, or as a status event) replaces the
 * copy held only if it isn't older, so a slow reload can't undo a newer status from the stream.
 */
class MessageStore {
    private val byId = LinkedHashMap<String, Message>()

    /** Deleted from here. An answer that was on its way at that time may still have them. */
    private val removed = HashSet<String>()

    @Synchronized
    fun merge(messages: Collection<Message>): Boolean {
        var changed = false
        for (m in messages) {
            if (m.id in removed) continue
            val old = byId[m.id]
            if (old == null || m.updatedAt >= old.updatedAt && m != old) {
                byId[m.id] = m
                changed = true
            }
        }
        return changed
    }

    @Synchronized
    fun remove(id: String): Boolean {
        removed += id
        return byId.remove(id) != null
    }

    /**
     * Merges [newest], the newest messages on the gateway without a gap, and drops what should be among them but isn't, because it
     * was deleted there. Only what is in [before], the ids from when the gateway was asked: later ones can be missing for being new.
     * [everything] means that the gateway has no older ones. Says how many it dropped.
     */
    @Synchronized
    fun reload(newest: List<Message>, everything: Boolean, before: Set<String>): Int {
        merge(newest)
        val there = newest.mapTo(HashSet()) { it.id }
        val oldest = newest.minOfOrNull { it.createdAt }
        val gone = byId.values.filter { it.id in before && it.id !in there && (everything || oldest != null && it.createdAt > oldest) }
        gone.forEach { byId.remove(it.id) }
        return gone.size
    }

    @Synchronized
    fun ids(): Set<String> = byId.keys.toSet()

    @Synchronized
    fun clear() {
        byId.clear()
        removed.clear()
    }

    @Synchronized
    fun snapshot(): List<Message> = byId.values.toList()

    @Synchronized
    fun size(): Int = byId.size
}
