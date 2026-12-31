package io.github.jpbaking.smsgateway.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Identifies which app produced a backup archive so backups cannot be restored into the wrong app. */
object BackupAppTag {
    const val GATEWAY = "gateway"
    const val COMPANION = "companion"
}

/** Metadata stored as `manifest.json` inside every backup `.zip`. */
@Serializable
data class BackupManifest(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val app: String,
    val appVersion: String,
    val createdAtMs: Long,
    val reason: String = "manual",
    val encrypted: Boolean = false,
    val summary: String = "",
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

data class ParsedBackupArchive(
    val manifest: BackupManifest,
    val dataJson: String,
)

class BackupException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Reads and writes unencrypted `.zip` backup archives containing `manifest.json` and `data.json`.
 */
object BackupArchive {
    const val MANIFEST_ENTRY = "manifest.json"
    const val DATA_ENTRY = "data.json"
    const val MIME_ZIP = "application/zip"

    // A backup file can come from anywhere, and a small zip can unpack to gigabytes.
    internal const val MAX_ENTRIES = 16
    internal const val MAX_MANIFEST_BYTES = 64 * 1024
    internal const val MAX_DATA_BYTES = 64 * 1024 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun writeZip(output: OutputStream, manifest: BackupManifest, dataJson: String) {
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zip.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry(DATA_ENTRY))
            zip.write(dataJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    fun toZipBytes(manifest: BackupManifest, dataJson: String): ByteArray =
        ByteArrayOutputStream().also { writeZip(it, manifest, dataJson) }.toByteArray()

    fun readZip(input: InputStream, expectedAppTag: String): ParsedBackupArchive {
        var manifestRaw: String? = null
        var dataRaw: String? = null

        ZipInputStream(input).use { zip ->
            var entries = 0
            var entry = zip.nextEntry
            while (entry != null) {
                if (++entries > MAX_ENTRIES) {
                    throw BackupException("Not a valid backup file (more than $MAX_ENTRIES entries).")
                }
                when (val name = entry.name) {
                    MANIFEST_ENTRY -> {
                        if (manifestRaw != null) throw duplicate(name)
                        manifestRaw = readEntryBytes(zip, name, MAX_MANIFEST_BYTES).toString(Charsets.UTF_8)
                    }
                    DATA_ENTRY -> {
                        if (dataRaw != null) throw duplicate(name)
                        dataRaw = readEntryBytes(zip, name, MAX_DATA_BYTES).toString(Charsets.UTF_8)
                    }
                    // Skipping an entry unpacks it too, so it gets a limit as well.
                    else -> copyEntry(zip, name, MAX_DATA_BYTES, output = null)
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val manifestText = manifestRaw
            ?: throw BackupException("Not a valid backup file (missing $MANIFEST_ENTRY).")
        val dataText = dataRaw
            ?: throw BackupException("Not a valid backup file (missing $DATA_ENTRY).")

        val manifest = try {
            json.decodeFromString<BackupManifest>(manifestText)
        } catch (e: Exception) {
            throw BackupException("Could not read backup manifest.", e)
        }

        if (manifest.app != expectedAppTag) {
            val foundLabel = when (manifest.app) {
                BackupAppTag.GATEWAY -> "LazyDroidSMS"
                BackupAppTag.COMPANION -> "LDS Companion"
                else -> manifest.app
            }
            throw BackupException("This backup belongs to $foundLabel and cannot be restored into this app.")
        }

        if (manifest.formatVersion <= 0) {
            throw BackupException("Not a valid backup file (format version ${manifest.formatVersion}).")
        }

        if (manifest.formatVersion > BackupManifest.CURRENT_FORMAT_VERSION) {
            throw BackupException(
                "Backup format v${manifest.formatVersion} is newer than this app supports " +
                    "(v${BackupManifest.CURRENT_FORMAT_VERSION}). Update the app first.",
            )
        }

        if (manifest.encrypted) {
            throw BackupException("Encrypted backups are not supported by this version.")
        }

        return ParsedBackupArchive(manifest = manifest, dataJson = dataText)
    }

    private fun duplicate(name: String) = BackupException("Not a valid backup file (more than one $name).")

    private fun readEntryBytes(zip: ZipInputStream, name: String, maxBytes: Int): ByteArray =
        ByteArrayOutputStream().also { copyEntry(zip, name, maxBytes, it) }.toByteArray()

    /** Unpacks the current entry into [output], or nowhere if null. Counts the bytes itself, as the size in the zip can be wrong. */
    private fun copyEntry(zip: ZipInputStream, name: String, maxBytes: Int, output: OutputStream?) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = zip.read(buffer)
            if (read < 0) return
            total += read
            if (total > maxBytes) {
                throw BackupException("Not a valid backup file ($name is larger than ${maxBytes / 1024} KiB).")
            }
            output?.write(buffer, 0, read)
        }
    }

    fun readZipBytes(bytes: ByteArray, expectedAppTag: String): ParsedBackupArchive =
        readZip(ByteArrayInputStream(bytes), expectedAppTag)
}
