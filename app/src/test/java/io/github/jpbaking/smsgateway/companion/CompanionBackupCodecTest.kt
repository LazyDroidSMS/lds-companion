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

    private val good = GatewayConfigSnapshot("https://sms.example.com", "sgw_1", "AB".repeat(32), "id.access", "secret")

    private fun restore(vararg phones: PhoneSnapshot) = CompanionBackupCodec.phonesIn(CompanionBackupSnapshot(phones = phones.toList()))

    @Test
    fun cleansUpWhatItRestores() {
        val phone = restore(PhoneSnapshot("a", "Office", good.copy(baseUrl = "https://SMS.example.com/api/v1/?x=1", pinnedSha256 = "ab".repeat(32)))).single()
        assertEquals(PhoneSnapshot("a", "Office", good.copy(pinnedSha256 = List(32) { "AB" }.joinToString(":"))), phone)
        // Nothing but the address and the key is needed.
        val least = PhoneSnapshot("a", null, GatewayConfigSnapshot("http://192.168.1.50:9000", "k"))
        assertEquals(listOf(least), restore(least))
    }

    @Test
    fun refusesConnectionsThatNobodyCouldHaveEntered() {
        val wrong = listOf(
            good.copy(baseUrl = ""),
            good.copy(baseUrl = "ftp://sms.example.com"),
            good.copy(baseUrl = "https://sms example.com"),
            good.copy(baseUrl = "http://localhost:pass@evil.com"),
            good.copy(apiKey = ""),
            good.copy(apiKey = " "),
            good.copy(apiKey = "sgw_1\r\nX-Other: 1"),
            good.copy(apiKey = "sgw_\u00e9"),
            good.copy(accessClientId = "id\r\nX-Other: 1"),
            good.copy(accessClientSecret = "secret\n"),
            good.copy(pinnedSha256 = "AB:CD"),
            good.copy(pinnedSha256 = "zz".repeat(32)),
        )
        for (gateway in wrong) {
            assertThrows("$gateway", BackupException::class.java) { restore(PhoneSnapshot("a", null, gateway)) }
            // The same for a backup from before there could be several phones.
            assertThrows("$gateway", BackupException::class.java) { CompanionBackupCodec.phonesIn(CompanionBackupSnapshot(gateway = gateway)) }
        }
    }

    @Test
    fun refusesTooManyReadStates() {
        fun phone(count: Int) = PhoneSnapshot("a", null, good, readUpTo = (1..count).associate { "$it" to 1L })
        assertEquals(10_000, restore(phone(10_000)).single().readUpTo.size)
        assertThrows(BackupException::class.java) { restore(phone(10_001)) }
    }

    @Test
    fun refusesPhonesThatCannotBeToldApart() {
        val other = good.copy(baseUrl = "https://other.example.com")
        assertEquals(2, restore(PhoneSnapshot("a", "Office", good), PhoneSnapshot("b", "Home", other)).size)
        assertThrows(BackupException::class.java) { restore(PhoneSnapshot("a", "Office", good), PhoneSnapshot("b", "office", other)) }
        assertThrows(BackupException::class.java) { restore(PhoneSnapshot("a", "Office", good), PhoneSnapshot("b", "Home", good.copy(baseUrl = "https://SMS.example.com/"))) }
        assertThrows(BackupException::class.java) { restore(PhoneSnapshot("a", "x".repeat(Phone.MAX_NAME + 1), good)) }
    }

    @Test
    fun keepsTheAdminLoginOfAnAddressThatIsOnlyWrittenDifferently() {
        val login = GatewayConfig("http://192.168.1.50:9001", "sga-key")
        val now = Phones(listOf(Phone("a", null, GatewayConfig("https://SMS.example.com:443", "old"), login)), "a")
        assertEquals(login, CompanionBackupCodec.restoredPhones(restore(PhoneSnapshot("a", null, good)), "a", now).inUse?.admin)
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
