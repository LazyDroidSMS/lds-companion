package io.github.jpbaking.smsgateway.companion

import android.content.SharedPreferences
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.companion.data.PhoneStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PhoneStoreTest {
    private val prefs = MapPreferences()
    private fun encrypt(text: String) = "secret:" + text.reversed()
    private fun decrypt(text: String) = text.removePrefix("secret:").also { require(it != text) }.reversed()
    private fun store() = PhoneStore(prefs, ::encrypt, ::decrypt)

    private fun oldSettings() = prefs.edit()
        .putString("gateway_url", "https://sms.example.com").putString("api_key", encrypt("sgw_1")).putString("pinned_cert_sha256", "AB")
        .putString("access_client_id", encrypt("id")).putString("access_client_secret", encrypt("hush")).apply()

    @Test fun `the phone from before there could be several is still there`() {
        oldSettings()
        val wanted = Phone(Phone.FIRST, null, GatewayConfig("https://sms.example.com", "sgw_1", "AB", "id", "hush"))
        val store = store()
        assertEquals(wanted, store.phones.value.inUse)
        assertEquals(setOf("phones"), prefs.all.keys)
        assertFalse(prefs.all.values.toString().contains("sgw_1"))
        assertEquals(wanted, store().phones.value.inUse)
        assertFalse(store.lost)
    }

    @Test fun `if it can't be encrypted, the old settings stay for the next start`() {
        oldSettings()
        val before = prefs.all.toMap()
        val store = PhoneStore(prefs, { error("no key") }, ::decrypt)
        assertEquals("sgw_1", store.phones.value.inUse?.gateway?.apiKey)
        assertEquals(before, prefs.all)
        try {
            store.update { it.without(Phone.FIRST) }
            fail()
        } catch (_: IllegalStateException) {
        }
        assertEquals(1, store.phones.value.all.size)
    }

    @Test fun `says so if Android has lost the key`() {
        store().update { it.with(Phone("a", null, GatewayConfig("https://a.example.com", "k"))) }
        val store = PhoneStore(prefs, ::encrypt) { error("lost") }
        assertTrue(store.lost)
        assertTrue(store.phones.value.all.isEmpty())
        store.update { it.with(Phone("b", null, GatewayConfig("https://b.example.com", "k"))) }
        assertEquals("b", store().phones.value.inUseId)
    }
}

/** Only what a [PhoneStore] needs, without Android. */
private class MapPreferences : SharedPreferences {
    private val values = HashMap<String, Any?>()
    override fun getAll(): Map<String, *> = values
    override fun getString(key: String, default: String?) = values[key] as String? ?: default
    override fun contains(key: String) = key in values
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = ArrayList<() -> Unit>()
        override fun putString(key: String, value: String?) = apply { changes += { values[key] = value } }
        override fun remove(key: String) = apply { changes += { values.remove(key) } }
        override fun apply() = changes.forEach { it() }
        override fun commit() = true.also { apply() }
        override fun clear() = throw NotImplementedError()
        override fun putStringSet(key: String, value: Set<String>?) = throw NotImplementedError()
        override fun putInt(key: String, value: Int) = throw NotImplementedError()
        override fun putLong(key: String, value: Long) = throw NotImplementedError()
        override fun putFloat(key: String, value: Float) = throw NotImplementedError()
        override fun putBoolean(key: String, value: Boolean) = throw NotImplementedError()
    }
    override fun getStringSet(key: String, default: Set<String>?) = throw NotImplementedError()
    override fun getInt(key: String, default: Int) = throw NotImplementedError()
    override fun getLong(key: String, default: Long) = throw NotImplementedError()
    override fun getFloat(key: String, default: Float) = throw NotImplementedError()
    override fun getBoolean(key: String, default: Boolean) = throw NotImplementedError()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
}
