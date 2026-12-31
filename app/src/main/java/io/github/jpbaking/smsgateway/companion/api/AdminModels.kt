package io.github.jpbaking.smsgateway.companion.api

import kotlinx.serialization.Serializable

// What the admin API answers (see the gateway's docs/admin-api.md). Times are milliseconds since 1970, by the phone's clock.

@Serializable
data class AdminStatus(
    val time: Long,
    val version: String,
    /** What this version can do, see [AdminClient.deleteMessage], [knowsRoutes] and [limitsKeys]. */
    val features: List<String> = emptyList(),
    val connection: AdminConnection = AdminConnection(),
    val server: ServerStatus,
    val phone: PhoneStatus,
    val sims: List<AdminSim> = emptyList(),
    val tunnel: TunnelStatus,
    val today: TextsToday,
    val usage: Usage,
    val apiKeys: Int = 0,
    val webhooks: Int = 0,
    /** Apps that follow the event stream right now. */
    val listeners: Int = 0,
    val backup: BackupStatus,
    val update: UpdateStatus,
    val problems: List<Problem> = emptyList(),
) {
    val running: Boolean get() = server.state == "running"

    /** Since LazyDroidSMS 1.8.0, the phone finds its hostnames itself, and always lets Tailscale in. Before, there were settings for that. */
    val knowsRoutes: Boolean get() = "tunnel-routes" in features

    /** Before that, an API key could send as much as it liked. */
    val limitsKeys: Boolean get() = "send-limits" in features

    /** Something goes on there that is over soon. */
    val moving: Boolean get() = update.activity != "idle" || backup.running || tunnel.state == "connecting"
}

/** How this app gets to the phone. */
@Serializable
data class AdminConnection(val cloudflare: Boolean = false, val access: Boolean = false, val key: String = "")

@Serializable
data class ServerStatus(
    /** `running`, `stopped` or `failed`. */
    val state: String,
    val problem: String? = null,
    val addresses: List<Address> = emptyList(),
)

/** [from] is `internet` or `local`. */
@Serializable
data class Address(val from: String, val url: String)

@Serializable
data class PhoneStatus(
    val model: String,
    val android: String,
    val batteryPercent: Int? = null,
    val charging: Boolean? = null,
    val batteryCelsius: Double? = null,
)

@Serializable
data class AdminSim(
    val subscriptionId: Int,
    val slot: Int,
    val displayName: String? = null,
    val carrierName: String? = null,
    val number: String? = null,
    val isDefaultSms: Boolean = false,
)

@Serializable
data class TunnelStatus(
    /** `off`, `connecting`, `connected` or `problem`. */
    val state: String,
    val problem: String? = null,
    val connections: Int = 0,
    /** The public hostnames of the API and of the admin page. */
    val apiHostname: String? = null,
    val adminHostname: String? = null,
)

/** Texts since midnight on the phone. */
@Serializable
data class TextsToday(val received: Int, val sent: Int, val failed: Int, val onTheWay: Int = 0, val bySim: List<SimTexts> = emptyList())

@Serializable
data class SimTexts(val slot: Int? = null, val received: Int, val sent: Int)

/** What LazyDroidSMS itself needs right now. */
@Serializable
data class Usage(
    /** Of all cores together. Null the first time somebody asks. */
    val cpuPercent: Double? = null,
    val memoryBytes: Long,
    val phoneMemoryBytes: Long,
    val phoneFreeMemoryBytes: Long,
    val diskBytes: Long? = null,
    val phoneDiskBytes: Long,
    val phoneFreeDiskBytes: Long,
)

@Serializable
data class BackupStatus(
    /** Whether somebody has chosen a folder on the phone. */
    val folder: Boolean,
    val folderName: String? = null,
    val running: Boolean = false,
    val lastAt: Long? = null,
    val lastFile: String? = null,
    val problem: String? = null,
)

@Serializable
data class UpdateStatus(
    /** `idle`, `checking`, `downloading` or `installing`. */
    val activity: String,
    val percent: Int? = null,
    /** The newer version, if there is one. */
    val available: String? = null,
    val notesUrl: String? = null,
    /** Whether it installs without anybody at the phone. */
    val alone: Boolean = false,
    val checkedAt: Long? = null,
    val problem: String? = null,
)

/** [id] stays the same in later versions, the [message] may not. */
@Serializable
data class Problem(val id: String, val message: String)

@Serializable
data class AdminSettings(
    val startOnBoot: Boolean,
    val port: Int,
    val listenMode: String,
    /** Only a setting before [AdminStatus.knowsRoutes], like [tunnelHostname]. */
    val allowTailscale: Boolean = true,
    val httpsEnabled: Boolean,
    val httpsPort: Int,
    val eventStream: Boolean,
    val webhooksPhoneOnly: Boolean,
    val webhookRetrySeconds: Int,
    val webhookRetryHours: Int,
    val retentionDays: Int,
    val tunnel: Boolean,
    val hasTunnelToken: Boolean,
    val tunnelHostname: String = "",
    val autoUpdate: Boolean,
    val updateFrequency: String,
    val updateWifiOnly: Boolean,
    val backup: Boolean,
    val backupFrequency: String,
    val backupKeep: Int,
)

@Serializable
data class ApiKey(
    val id: String,
    val name: String,
    /** How the key starts. */
    val prefix: String,
    val scopes: List<String>,
    val enabled: Boolean,
    val needsReview: Boolean = false,
    val createdAt: Long,
    val lastUsedAt: Long? = null,
    /** Two letters each, or null for every country. For the next three, 0 is no limit. Only since [AdminStatus.limitsKeys]. */
    val countries: List<String>? = null,
    val maxParts: Int = 0,
    val ratePerMinute: Int = 0,
    val ratePerDay: Int = 0,
    /** The key itself. Only in the answer that makes it. */
    val key: String? = null,
) {
    override fun toString() = "ApiKey($name)"
}

/** How much a key may send, as in [ApiKey]. */
data class SendLimits(val countries: List<String>?, val maxParts: Int, val ratePerMinute: Int, val ratePerDay: Int)

@Serializable
data class NewApiKey(val name: String, val scopes: List<String>)

@Serializable
data class Webhook(
    val id: String,
    val url: String,
    val events: List<String> = emptyList(),
    val headers: List<WebhookHeader> = emptyList(),
    val insecure: Boolean = false,
    val enabled: Boolean,
    /** `api`, `admin`, `phone` or `unknown`. */
    val createdVia: String = "unknown",
    /** The name of the key that added it. */
    val createdBy: String? = null,
    /** What signs the deliveries. Only in the answer that adds the webhook. */
    val secret: String? = null,
) {
    override fun toString() = "Webhook($url)"
}

@Serializable
data class WebhookHeader(val key: String)

@Serializable
data class NewWebhook(val url: String, val events: List<String>, val insecure: Boolean)

@Serializable
data class Statistics(
    /** `day`, `week` or `month`. */
    val range: String,
    val columns: List<StatisticsColumn>,
    val received: Int,
    val sent: Int,
    val delivered: Int,
    val failed: Int,
    val onTheWay: Int = 0,
    val parts: Int,
    val byKey: List<Tally> = emptyList(),
    val bySim: List<SimTexts> = emptyList(),
    val failures: List<Tally> = emptyList(),
    /** Messages are kept for so many days, 0 for ever. */
    val retentionDays: Int = 0,
) {
    /** All that was sent, or tried to. */
    val outgoing: Int get() = sent + failed + onTheWay
}

/** One hour or day. [name] says which, and [short] fits below a chart. */
@Serializable
data class StatisticsColumn(
    val name: String,
    val short: String,
    val received: Int,
    val sent: Int,
    val failed: Int,
    val parts: Int,
    val cpuPercent: Double? = null,
    val memoryBytes: Double? = null,
    val diskBytes: Double? = null,
)

@Serializable
data class Tally(val name: String? = null, val count: Int)

@Serializable
data class TunnelLog(val lines: List<String>)
