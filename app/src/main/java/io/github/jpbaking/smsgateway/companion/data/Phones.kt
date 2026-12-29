package io.github.jpbaking.smsgateway.companion.data

import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import kotlinx.serialization.Serializable

/** A phone with LazyDroidSMS. [id] never changes, and only this app knows it. */
@Serializable
data class Phone(
    val id: String,
    /** Only if the user chose one. Everything else asks [title]. */
    val name: String? = null,
    val gateway: GatewayConfig,
    /** Its admin API, if this app may manage the phone. */
    val admin: GatewayConfig? = null,
) {
    /** What the user calls the phone, or else its address without http://. */
    val title: String get() = name ?: gateway.baseUrl.substringAfter("://")

    /** The generated one would put the key in any log that prints a phone. */
    override fun toString() = "Phone($title)"

    companion object {
        /** The phone from before there could be several. */
        const val FIRST = "first"
        const val MAX_NAME = 30
    }
}

/** All phones, and the one that the app is showing. */
@Serializable
data class Phones(val all: List<Phone> = emptyList(), val inUseId: String? = null) {
    val inUse: Phone? get() = all.firstOrNull { it.id == inUseId }

    /** A new phone is in use right away. A change to a saved one doesn't switch to it. */
    fun with(phone: Phone): Phones =
        if (all.any { it.id == phone.id }) copy(all = all.map { if (it.id == phone.id) phone else it }) else Phones(all + phone, phone.id)

    fun using(id: String): Phones = if (all.any { it.id == id }) copy(inUseId = id) else this

    /** With several phones left, the user chooses. Otherwise the next text could go out from the wrong one. */
    fun without(id: String): Phones {
        val left = all.filter { it.id != id }
        return Phones(left, if (id == inUseId) left.singleOrNull()?.id else inUseId)
    }

    /** Why [phone] can't be saved, or null if it can. */
    fun problem(phone: Phone): String? {
        if (phone.name != null && phone.name.length > Phone.MAX_NAME) return "Choose a name with up to ${Phone.MAX_NAME} characters."
        val others = all.filter { it.id != phone.id }
        others.firstOrNull { it.gateway.baseUrl == phone.gateway.baseUrl }?.let { return "You are already connected to this phone. It's ${it.title}." }
        if (others.any { it.title.equals(phone.title, ignoreCase = true) }) return "Another phone is already called ${phone.title}."
        return null
    }
}
