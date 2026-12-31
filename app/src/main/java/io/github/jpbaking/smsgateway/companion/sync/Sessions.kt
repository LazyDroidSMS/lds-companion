package io.github.jpbaking.smsgateway.companion.sync

import android.content.Context
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.companion.data.PhoneStore
import io.github.jpbaking.smsgateway.companion.data.Phones
import io.github.jpbaking.smsgateway.companion.data.ReadState
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Everything that belongs to one phone: its connection, its messages, and what has been read of them. Screens hold on to
 * the session they were opened for, so a text can't go out from another phone than the one they show.
 */
class Session(context: Context, phone: Phone) {
    val id: String = phone.id

    private val _phone = MutableStateFlow(phone)
    val phone: StateFlow<Phone> = _phone.asStateFlow()

    private val gateway = MutableStateFlow(phone.gateway)
    val readState = ReadState(context, phone.id)
    val sync = GatewaySync(gateway, onFirstLoad = readState::setBaselineIfUnset)

    internal fun change(phone: Phone) {
        // At another address, there may be another phone with other messages.
        if (phone.gateway.baseUrl != gateway.value.baseUrl) readState.reset()
        _phone.value = phone
        gateway.value = phone.gateway
    }
}

/** The sessions of all saved phones, by name. */
class SessionList(val all: List<Session> = emptyList(), val inUse: Session? = null) {
    /** With only one phone, nobody has to be told which one it is. */
    val several: Boolean get() = all.size > 1

    /** The ids of the phones that this app may manage. */
    val managed: Set<String> get() = all.filter { it.phone.value.admin != null }.mapTo(HashSet()) { it.id }
}

/** Keeps a [Session] for each saved phone. Every change to the phones goes through here. */
class Sessions(private val context: Context, private val store: PhoneStore) {
    private val _state = MutableStateFlow(listFor(store.phones.value, emptyList()))
    val state: StateFlow<SessionList> = _state.asStateFlow()

    val phones: Phones get() = store.phones.value

    @Synchronized
    fun update(change: (Phones) -> Phones) {
        val phones = store.update(change)
        val before = _state.value.all
        _state.value = listFor(phones, before)
        before.filter { old -> phones.all.none { it.id == old.id } }.forEach { ReadState.delete(context, it.id) }
    }

    private fun listFor(phones: Phones, before: List<Session>): SessionList {
        val all = phones.all.map { phone ->
            before.firstOrNull { it.id == phone.id }?.also { it.change(phone) } ?: Session(context, phone)
        }.sortedBy { it.phone.value.title.lowercase() }
        return SessionList(all, all.firstOrNull { it.id == phones.inUseId })
    }

    /** All phones stay connected while the app is visible, so that a new text on another one shows up too. */
    suspend fun runWhileVisible(): Nothing = coroutineScope {
        val running = HashMap<Session, Job>()
        state.collect { list ->
            (running.keys - list.all.toSet()).forEach { running.remove(it)?.cancel() }
            list.all.forEach { session -> running.getOrPut(session) { launch { session.sync.runWhileVisible() } } }
        }
    }
}
