package io.github.jpbaking.smsgateway.companion.data

import io.github.jpbaking.smsgateway.backup.BackupAppTag
import io.github.jpbaking.smsgateway.backup.BackupException
import io.github.jpbaking.smsgateway.backup.BackupManifest
import io.github.jpbaking.smsgateway.backup.BackupPayload
import io.github.jpbaking.smsgateway.backup.ParsedBackupArchive
import io.github.jpbaking.smsgateway.companion.BuildConfig
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** The first three are what versions up to 1.5.1 know. For them, they hold the phone in use. */
@Serializable
data class CompanionBackupSnapshot(
    val gateway: GatewayConfigSnapshot? = null,
    val readBaseline: Long = 0L,
    val readUpTo: Map<String, Long> = emptyMap(),
    val phones: List<PhoneSnapshot>? = null,
    val inUse: String? = null,
)

@Serializable
data class PhoneSnapshot(
    val id: String,
    val name: String? = null,
    val gateway: GatewayConfigSnapshot,
    val readBaseline: Long = 0L,
    val readUpTo: Map<String, Long> = emptyMap(),
)

@Serializable
data class GatewayConfigSnapshot(
    val baseUrl: String,
    val apiKey: String,
    val pinnedSha256: String? = null,
    val accessClientId: String? = null,
    val accessClientSecret: String? = null,
) {
    fun toConfig() = GatewayConfig(baseUrl, apiKey, pinnedSha256, accessClientId, accessClientSecret)

    companion object {
        fun of(config: GatewayConfig) =
            GatewayConfigSnapshot(config.baseUrl, config.apiKey, config.pinnedSha256, config.accessClientId, config.accessClientSecret)
    }
}

/**
 * Exports and restores logical Companion backups.
 *
 * Plaintext secrets are written inside the unencrypted `.zip` on export and re-encrypted with
 * the local device's Android Keystore ([SecretBox]) on restore.
 */
object CompanionBackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(snapshot: CompanionBackupSnapshot): String = json.encodeToString(snapshot)

    fun decode(dataJson: String): CompanionBackupSnapshot = try {
        json.decodeFromString<CompanionBackupSnapshot>(dataJson)
    } catch (e: Exception) {
        throw BackupException("Backup data is corrupted or unreadable.", e)
    }

    suspend fun export(app: CompanionApp, reason: String): BackupPayload = withContext(Dispatchers.IO) {
        val sessions = app.sessions.state.value
        val phones = sessions.all.map { session ->
            val phone = session.phone.value
            PhoneSnapshot(phone.id, phone.name, GatewayConfigSnapshot.of(phone.gateway), session.readState.baseline.value, session.readState.readUpTo.value)
        }
        val inUse = phones.firstOrNull { it.id == sessions.inUse?.id }
        val snapshot = CompanionBackupSnapshot(
            gateway = inUse?.gateway,
            readBaseline = inUse?.readBaseline ?: 0L,
            readUpTo = inUse?.readUpTo.orEmpty(),
            phones = phones,
            inUse = inUse?.id,
        )
        val summary = when (phones.size) {
            0 -> "No gateway configured"
            1 -> "Gateway: ${phones.single().gateway.baseUrl}"
            else -> "${phones.size} phones: ${phones.joinToString { it.name ?: it.gateway.baseUrl }}"
        } + ", ${phones.sumOf { it.readUpTo.size }} conversation read states"
        val manifest = BackupManifest(
            app = BackupAppTag.COMPANION,
            appVersion = BuildConfig.VERSION_NAME,
            createdAtMs = System.currentTimeMillis(),
            reason = reason,
            encrypted = false,
            summary = summary,
        )
        BackupPayload(manifest = manifest, dataJson = encode(snapshot))
    }

    suspend fun restore(app: CompanionApp, archive: ParsedBackupArchive) = withContext(Dispatchers.IO) {
        val snapshot = decode(archive.dataJson)
        val restored = phonesIn(snapshot)
        app.sessions.update { Phones(restored.map { Phone(it.id, it.name, it.gateway.toConfig()) }, snapshot.inUse ?: restored.singleOrNull()?.id) }
        for (session in app.sessions.state.value.all) {
            restored.first { it.id == session.id }.let { session.readState.replaceAll(it.readBaseline, it.readUpTo) }
        }
    }

    /** Also from a backup with only one phone. An ID becomes the name of a file, so it has to be one that this app could have made. */
    internal fun phonesIn(snapshot: CompanionBackupSnapshot): List<PhoneSnapshot> {
        val phones = snapshot.phones
            ?: listOfNotNull(snapshot.gateway?.let { PhoneSnapshot(Phone.FIRST, null, it, snapshot.readBaseline, snapshot.readUpTo) })
        if (phones.any { !ID.matches(it.id) } || phones.distinctBy { it.id }.size < phones.size) throw BackupException("Backup data is corrupted or unreadable.")
        return phones
    }

    private val ID = Regex("[A-Za-z0-9-]{1,64}")
}
