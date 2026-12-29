package io.github.jpbaking.smsgateway.companion

import io.github.jpbaking.smsgateway.backup.BackupException
import io.github.jpbaking.smsgateway.companion.data.CompanionBackupCodec
import io.github.jpbaking.smsgateway.companion.data.CompanionBackupSnapshot
import io.github.jpbaking.smsgateway.companion.data.GatewayConfigSnapshot
import io.github.jpbaking.smsgateway.companion.data.PhoneSnapshot
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.data.Phone
import io.github.jpbaking.smsgateway.companion.data.Phones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CompanionBackupCodecTest {
    @Test
    fun roundTripsCompanionBackupSnapshot() {
        val original = CompanionBackupSnapshot(
            gateway = GatewayConfigSnapshot(
                baseUrl = "https://sms.example.com",
                apiKey = "sgw_secret_api_key",
                pinnedSha256 = "ab".repeat(32),
                accessClientId = "id.access",
                accessClientSecret = "secret",
            ),
            readBaseline = 1_700_000_000_000L,
            readUpTo = mapOf("+15551234567" to 1_700_000_123_000L),
        )

        val decoded = CompanionBackupCodec.decode(CompanionBackupCodec.encode(original))
        assertEquals(original, decoded)
    }

    @Test
    fun readsBackupsWithOnlyOnePhone() {
        val old = """{"gateway":{"baseUrl":"https://sms.example.com","apiKey":"k","pinnedSha256":null},"readBaseline":5,"readUpTo":{"555":7}}"""
        val phone = CompanionBackupCodec.phonesIn(CompanionBackupCodec.decode(old)).single()
        assertEquals("first", phone.id)
        assertEquals("https://sms.example.com", phone.gateway.baseUrl)
        assertEquals(5L, phone.readBaseline)
        assertEquals(mapOf("555" to 7L), phone.readUpTo)
        assertEquals(emptyList<PhoneSnapshot>(), CompanionBackupCodec.phonesIn(CompanionBackupCodec.decode("{}")))
    }

    @Test
    fun refusesPhonesThatThisAppCannotHaveMade() {
        fun phone(id: String) = PhoneSnapshot(id, null, GatewayConfigSnapshot("https://$id.example.com", "k"))
        for (phones in listOf(listOf(phone("../x")), listOf(phone("a"), phone("a")))) {
            assertThrows(BackupException::class.java) { CompanionBackupCodec.phonesIn(CompanionBackupSnapshot(phones = phones)) }
        }
    }

    @Test
    fun keepsTheAdminLoginOfTheSamePhoneOnly() {
        val login = GatewayConfig("http://192.168.1.50:8088", "sga-key")
        fun saved(id: String, url: String) = Phone(id, null, GatewayConfig(url, "old"), login)
        val now = Phones(listOf(saved("a", "https://a.example.com"), saved("first", "https://b.example.com")), "a")
        val backup = listOf("a" to "https://a.example.com", "first" to "https://other.example.com", "new" to "https://c.example.com")
            .map { (id, url) -> PhoneSnapshot(id, null, GatewayConfigSnapshot(url, "k")) }
        val phones = CompanionBackupCodec.restoredPhones(backup, null, now)
        assertEquals(listOf(login, null, null), phones.all.map { it.admin })
        assertEquals(listOf("k", "k", "k"), phones.all.map { it.gateway.apiKey })
    }
}
