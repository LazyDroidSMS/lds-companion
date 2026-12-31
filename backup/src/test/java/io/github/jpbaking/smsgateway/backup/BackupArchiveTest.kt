package io.github.jpbaking.smsgateway.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupArchiveTest {
    @Test
    fun roundTripsGatewayArchive() {
        val manifest = BackupManifest(
            app = BackupAppTag.GATEWAY,
            appVersion = "1.0.0",
            createdAtMs = 1_700_000_000_000L,
            reason = "manual",
            summary = "12 messages, 2 webhooks, 1 API key",
        )
        val dataJson = """{"port":8080,"messages":[]}"""

        val zipBytes = BackupArchive.toZipBytes(manifest, dataJson)
        val parsed = BackupArchive.readZipBytes(zipBytes, BackupAppTag.GATEWAY)

        assertEquals(manifest, parsed.manifest)
        assertEquals(dataJson, parsed.dataJson)
    }

    @Test
    fun rejectsArchiveFromWrongApp() {
        val manifest = BackupManifest(
            app = BackupAppTag.GATEWAY,
            appVersion = "1.0.0",
            createdAtMs = 1_700_000_000_000L,
        )
        val zipBytes = BackupArchive.toZipBytes(manifest, "{}")

        var rejected = false
        try {
            BackupArchive.readZipBytes(zipBytes, BackupAppTag.COMPANION)
        } catch (e: BackupException) {
            rejected = e.message?.contains("LazyDroidSMS") == true
        }
        assertTrue(rejected)
    }

    @Test
    fun rejectsNewerUnsupportedFormatVersion() {
        val manifest = BackupManifest(
            formatVersion = BackupManifest.CURRENT_FORMAT_VERSION + 1,
            app = BackupAppTag.COMPANION,
            appVersion = "2.0.0",
            createdAtMs = 1_700_000_000_000L,
        )
        val zipBytes = BackupArchive.toZipBytes(manifest, "{}")

        var rejected = false
        try {
            BackupArchive.readZipBytes(zipBytes, BackupAppTag.COMPANION)
        } catch (e: BackupException) {
            rejected = e.message?.contains("newer than this app supports") == true
        }
        assertTrue(rejected)
    }

    private val goodManifest = """{"app":"gateway","appVersion":"1.0.0","createdAtMs":1}"""

    /**
     * A zip with these entries in this order. [ZipOutputStream] refuses to write a name twice, so
     * names are written with a unique suffix of the same length and patched afterwards.
     */
    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        val placeholders = entries.mapIndexed { i, (name, _) -> i.toString().padStart(name.length, '#') }
        ZipOutputStream(out).use { zip ->
            entries.forEachIndexed { i, (_, bytes) ->
                zip.putNextEntry(ZipEntry(placeholders[i]))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        // ISO-8859-1 maps every byte to one character and back.
        var raw = out.toByteArray().toString(Charsets.ISO_8859_1)
        entries.forEachIndexed { i, (name, _) -> raw = raw.replace(placeholders[i], name) }
        return raw.toByteArray(Charsets.ISO_8859_1)
    }

    private fun refusal(vararg entries: Pair<String, ByteArray>): String =
        assertThrows(BackupException::class.java) {
            BackupArchive.readZipBytes(zipOf(*entries), BackupAppTag.GATEWAY)
        }.message.orEmpty()

    @Test
    fun rejectsDuplicateEntries() {
        val manifest = "manifest.json" to goodManifest.toByteArray()
        val data = "data.json" to "{}".toByteArray()
        assertEquals("{}", BackupArchive.readZipBytes(zipOf(manifest, data), BackupAppTag.GATEWAY).dataJson)

        assertTrue(refusal(manifest, data, manifest).contains("more than one manifest.json"))
        assertTrue(refusal(manifest, data, data).contains("more than one data.json"))
    }

    @Test
    fun rejectsTooManyEntries() {
        val needed = arrayOf("manifest.json" to goodManifest.toByteArray(), "data.json" to "{}".toByteArray())
        fun extras(count: Int) = Array(count) { "extra-$it.txt" to ByteArray(0) }

        val full = zipOf(*needed, *extras(BackupArchive.MAX_ENTRIES - 2))
        assertEquals("{}", BackupArchive.readZipBytes(full, BackupAppTag.GATEWAY).dataJson)
        assertTrue(refusal(*needed, *extras(BackupArchive.MAX_ENTRIES - 1)).contains("more than 16 entries"))
    }

    @Test
    fun rejectsOversizedManifest() {
        val data = "data.json" to "{}".toByteArray()
        val atLimit = goodManifest.padEnd(BackupArchive.MAX_MANIFEST_BYTES).toByteArray()
        val parsed = BackupArchive.readZipBytes(zipOf("manifest.json" to atLimit, data), BackupAppTag.GATEWAY)
        assertEquals("1.0.0", parsed.manifest.appVersion)

        assertTrue(refusal("manifest.json" to atLimit + ' '.code.toByte(), data).contains("manifest.json is larger"))
    }

    @Test
    fun rejectsOversizedDataAndUnknownEntries() {
        val manifest = "manifest.json" to goodManifest.toByteArray()
        val tooBig = ByteArray(BackupArchive.MAX_DATA_BYTES + 1)
        assertTrue(refusal(manifest, "data.json" to tooBig).contains("data.json is larger"))
        assertTrue(refusal("notes.txt" to tooBig, manifest).contains("notes.txt is larger"))
    }

    @Test
    fun rejectsFormatVersionsBelowOne() {
        for (version in listOf(0, -1)) {
            val manifest = """{"formatVersion":$version,"app":"gateway","appVersion":"1.0.0","createdAtMs":1}"""
            val message = refusal("manifest.json" to manifest.toByteArray(), "data.json" to "{}".toByteArray())
            assertTrue(message, message.contains("format version $version"))
        }
    }

    @Test
    fun rejectsEncryptedBackups() {
        val manifest = """{"encrypted":true,"app":"gateway","appVersion":"1.0.0","createdAtMs":1}"""
        val message = refusal("manifest.json" to manifest.toByteArray(), "data.json" to "{}".toByteArray())
        assertEquals("Encrypted backups are not supported by this version.", message)
    }

    @Test
    fun fileNamesUseUtcWhateverTheTimeZone() {
        val before = TimeZone.getDefault()
        try {
            for (zone in listOf("UTC", "Asia/Manila", "America/New_York")) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone))
                assertEquals(zone, "20231114-221320", BackupStore.fileStamp(1_700_000_000_000L))
            }
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test
    fun prunesOldestBackupsAndIgnoresUnrelatedFiles() {
        assertTrue(BackupStore.isManagedBackupFile("sms-gateway-backup-20261215-100000-manual.zip", "sms-gateway-backup"))
        assertFalse(BackupStore.isManagedBackupFile("gateway-sms-companion-backup-20261215-100000-manual.zip", "sms-gateway-backup"))
        assertFalse(BackupStore.isManagedBackupFile("notes.txt", "sms-gateway-backup"))

        val files = listOf(
            "sms-gateway-backup-20261210-100000-scheduled.zip" to 10L,
            "sms-gateway-backup-20261211-100000-scheduled.zip" to 20L,
            "sms-gateway-backup-20261212-100000-preupdate.zip" to 30L,
            "sms-gateway-backup-20261213-100000-manual.zip" to 40L,
            "sms-gateway-backup-20261214-100000-scheduled.zip" to 50L,
        )
        val toDelete = BackupStore.selectFilesToPrune(files, keepLast = 3)
        assertEquals(
            listOf(
                "sms-gateway-backup-20261211-100000-scheduled.zip",
                "sms-gateway-backup-20261210-100000-scheduled.zip",
            ),
            toDelete,
        )
    }
}
