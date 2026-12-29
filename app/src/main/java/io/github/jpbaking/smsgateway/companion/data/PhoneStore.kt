package io.github.jpbaking.smsgateway.companion.data

import android.content.Context
import android.content.SharedPreferences
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** The saved phones, encrypted with all that belongs to them. */
class PhoneStore(
    private val prefs: SharedPreferences,
    private val encrypt: (String) -> String = SecretBox::encrypt,
    private val decrypt: (String) -> String = SecretBox::decrypt,
) {
    constructor(context: Context) : this(context.getSharedPreferences("settings", Context.MODE_PRIVATE))

    private val json = Json { ignoreUnknownKeys = true }
    private val _phones = MutableStateFlow(read() ?: moveFirst() ?: Phones())
    val phones: StateFlow<Phones> = _phones.asStateFlow()

    /** There were phones, but Android no longer has the key to read them. */
    val lost: Boolean = _phones.value.all.isEmpty() && (prefs.contains(PHONES) || prefs.contains(OLD_URL))

    /** Fails if Android can't encrypt. Then nothing changes. */
    @Synchronized
    fun update(change: (Phones) -> Phones): Phones {
        val phones = change(_phones.value)
        prefs.edit().putString(PHONES, encrypt(json.encodeToString(phones))).apply()
        _phones.value = phones
        return phones
    }

    private fun read(): Phones? = prefs.getString(PHONES, null)?.let { text -> runCatching { json.decodeFromString<Phones>(decrypt(text)) }.getOrNull() }

    /** Up to version 1.5.1 there was only one phone, with a setting for each part of it. */
    private fun moveFirst(): Phones? {
        if (prefs.contains(PHONES)) return null
        fun secret(name: String) = prefs.getString(name, null)?.let { runCatching { decrypt(it) }.getOrNull() }?.takeIf { it.isNotBlank() }
        val url = prefs.getString(OLD_URL, null) ?: return null
        val key = secret(OLD_API_KEY) ?: return null
        val gateway = GatewayConfig(url, key, prefs.getString(OLD_PIN, null), secret(OLD_ACCESS_ID), secret(OLD_ACCESS_SECRET))
        val phones = Phones(listOf(Phone(Phone.FIRST, gateway = gateway)), Phone.FIRST)
        // If that doesn't work now, the old settings are still there for the next start.
        runCatching { encrypt(json.encodeToString(phones)) }.onSuccess { text ->
            prefs.edit().putString(PHONES, text).apply { OLD.forEach(::remove) }.apply()
        }
        return phones
    }

    private companion object {
        const val PHONES = "phones"
        const val OLD_URL = "gateway_url"
        const val OLD_API_KEY = "api_key"
        const val OLD_PIN = "pinned_cert_sha256"
        const val OLD_ACCESS_ID = "access_client_id"
        const val OLD_ACCESS_SECRET = "access_client_secret"
        val OLD = listOf(OLD_URL, OLD_API_KEY, OLD_PIN, OLD_ACCESS_ID, OLD_ACCESS_SECRET)
    }
}
