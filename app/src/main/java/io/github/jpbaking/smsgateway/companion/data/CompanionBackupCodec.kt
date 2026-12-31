package io.github.jpbaking.smsgateway.companion.data

import io.github.jpbaking.smsgateway.backup.BackupAppTag
import io.github.jpbaking.smsgateway.backup.BackupException
import io.github.jpbaking.smsgateway.backup.BackupManifest
import io.github.jpbaking.smsgateway.backup.BackupPayload
import io.github.jpbaking.smsgateway.backup.ParsedBackupArchive
import io.github.jpbaking.smsgateway.companion.BuildConfig
import io.github.jpbaking.smsgateway.companion.CompanionApp
import io.github.jpbaking.smsgateway.companion.api.GatewayConfig
import io.github.jpbaking.smsgateway.companion.api.GatewayUrl
import io.github.jpbaking.smsgateway.companion.api.Tls
import io.github.jpbaking.smsgateway.companion.ui.sendable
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
 * the local device's Android Keystore ([SecretBox]) on restore. Admin logins are left out: with one, whoever finds the file
 * could take over the phone.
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
        app.sessions.update { now -> restoredPhones(restored, snapshot.inUse, now) }
        for (session in app.sessions.state.value.all) {
            restored.first { it.id == session.id }.let { session.readState.replaceAll(it.readBaseline, it.readUpTo) }
        }
    }

    /** A phone that is still here keeps its admin login, as the backup has none. */
    internal fun restoredPhones(restored: List<PhoneSnapshot>, inUse: String?, now: Phones) = Phones(
        restored.map { phone ->
            val gateway = phone.gateway.toConfig()
            // The first phone always has the same ID. So with another address, it can be another one.
            Phone(phone.id, phone.name, gateway, now.all.firstOrNull { it.id == phone.id && sameAddress(it.gateway.baseUrl, gateway.baseUrl) }?.admin)
        },
        inUse ?: restored.singleOrNull()?.id,
    )

    /** The one in the backup has been cleaned up. The one that is saved here can be from a version that did it differently. */
    private fun sameAddress(a: String, b: String) = a == b || GatewayUrl.normalize(a).let { it != null && it == GatewayUrl.normalize(b) }

    /** Also from a backup with only one phone. An ID becomes the name of a file, so it has to be one that this app could have made. So does all the rest: anybody can change a backup. */
    internal fun phonesIn(snapshot: CompanionBackupSnapshot): List<PhoneSnapshot> {
        val phones = snapshot.phones
            ?: listOfNotNull(snapshot.gateway?.let { PhoneSnapshot(Phone.FIRST, null, it, snapshot.readBaseline, snapshot.readUpTo) })
        if (phones.any { !ID.matches(it.id) } || phones.distinctBy { it.id }.size < phones.size) unusable()
        val checked = phones.map(::checked)
        // The same rules as for a phone that somebody enters.
        val all = Phones(checked.map { Phone(it.id, it.name, it.gateway.toConfig()) })
        if (all.all.any { all.problem(it) != null }) unusable()
        return checked
    }

    private fun checked(phone: PhoneSnapshot): PhoneSnapshot {
        val gateway = phone.gateway
        if (gateway.apiKey.isBlank() || listOfNotNull(gateway.apiKey, gateway.accessClientId, gateway.accessClientSecret).any { it != sendable(it) }) unusable()
        if (phone.readUpTo.size > MAX_READ_STATES) unusable()
        return phone.copy(
            gateway = gateway.copy(
                baseUrl = GatewayUrl.normalize(gateway.baseUrl) ?: unusable(),
                pinnedSha256 = gateway.pinnedSha256?.let { Tls.normalizeFingerprint(it) ?: unusable() },
            ),
        )
    }

    private fun unusable(): Nothing = throw BackupException("Backup data is corrupted or unreadable.")

    /** Far more conversations than anybody has with one phone. */
    private const val MAX_READ_STATES = 10_000

    private val ID = Regex("[A-Za-z0-9-]{1,64}")
}
