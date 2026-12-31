package io.github.jpbaking.smsgateway.companion.api

import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl
import okhttp3.RequestBody.Companion.toRequestBody

/** Talks to the admin port of a gateway (see the gateway's docs/admin-api.md). Fails with an [IOException] whose message is for people. */
class AdminClient(val config: GatewayConfig) {
    private val connection = Connection(config)

    suspend fun status(): AdminStatus = get("status")
    suspend fun settings(): AdminSettings = get("settings")
    suspend fun keys(): List<ApiKey> = get("keys")
    suspend fun webhooks(): List<Webhook> = get("webhooks")
    suspend fun statistics(range: String): Statistics = read(connection.call(request(connection.url("stats").addQueryParameter("range", range).build()).build()))
    suspend fun tunnelLog(): List<String> = get<TunnelLog>("tunnel", "log").lines

    suspend fun start(): AdminStatus = read(send("POST", url("start")))
    suspend fun stop(): AdminStatus = read(send("POST", url("stop")))
    suspend fun backUp(): AdminStatus = read(send("POST", url("backup")))
    suspend fun checkForUpdate(): AdminStatus = read(send("POST", url("update", "check")))
    suspend fun installUpdate(): AdminStatus = read(send("POST", url("update", "install")))

    /** Only what is in [changes], by the names of [AdminSettings] and `tunnelToken`. */
    suspend fun change(vararg changes: Pair<String, Any>): AdminSettings = read(send("PATCH", url("settings"), fields(*changes)))

    suspend fun createKey(name: String, scopes: List<String>): ApiKey = read(send("POST", url("keys"), apiJson.encodeToString(NewApiKey(name, scopes))))
    suspend fun switchKey(id: String, on: Boolean): ApiKey = read(send("PATCH", url("keys", safeId(id)), fields("enabled" to on)))
    suspend fun setScopes(id: String, scopes: List<String>): ApiKey = read(send("PATCH", url("keys", safeId(id)), """{"scopes":${apiJson.encodeToString(scopes)}}"""))
    suspend fun setLimits(id: String, limits: SendLimits): ApiKey = read(send("PATCH", url("keys", safeId(id)), body(limits)))
    suspend fun regenerateKey(id: String): ApiKey = read(send("POST", url("keys", safeId(id), "regenerate")))
    suspend fun revokeKey(id: String) { send("DELETE", url("keys", safeId(id))) }

    suspend fun addWebhook(webhook: NewWebhook): Webhook = read(send("POST", url("webhooks"), apiJson.encodeToString(webhook)))
    suspend fun switchWebhook(id: String, on: Boolean): Webhook = read(send("PATCH", url("webhooks", safeId(id)), fields("enabled" to on)))
    suspend fun deleteWebhook(id: String) { send("DELETE", url("webhooks", safeId(id))) }

    /** Asks what the phone can do first, because an older version would only say that there is no such address. */
    suspend fun deleteMessage(id: String) {
        val message = url("messages", safeId(id))
        val status = status()
        if (DELETE_MESSAGES !in status.features) {
            throw ApiException(404, "Deleting texts from here needs LazyDroidSMS 1.7.0 or newer on the phone. It has ${status.version}.")
        }
        try {
            send("DELETE", message)
        } catch (e: ApiException) {
            // Somebody else was faster.
            if (e.code != 404) throw e
        }
    }

    /** The first question to a new address, whose answers help to find out what is wrong with it. */
    suspend fun check(): AdminStatus = try {
        status()
    } catch (e: ApiException) {
        throw when {
            e.accessRefused -> e
            e.code == 401 -> ApiException(401, "This key isn't accepted there. Is this the address of the admin page, and a key from Connect \u2192 Admin page?")
            e.code == 404 -> ApiException(404, NOT_THERE)
            else -> e
        }
    }

    private fun url(vararg path: String): HttpUrl = connection.url(*path).build()

    /** IDs come from the phone. One that reads like a path must not turn a request into another one. "." would simply vanish from the address. */
    private fun safeId(id: String): String {
        if (id.isBlank() || id == "." || ".." in id || '/' in id || '\\' in id) throw IOException("The phone gave this an ID that can't be used.")
        return id
    }

    private fun request(url: HttpUrl) = connection.request(url).header("Authorization", "Bearer ${config.apiKey}")

    private suspend inline fun <reified T> get(vararg path: String): T = read(connection.call(request(url(*path)).build()))

    private suspend fun send(method: String, url: HttpUrl, body: String = ""): String =
        connection.call(request(url).method(method, body.toRequestBody(JSON_BODY)).build())

    /** Anything else than LazyDroidSMS may answer there, for example with a web page. */
    private inline fun <reified T> read(text: String): T = try {
        apiJson.decodeFromString<T>(text)
    } catch (e: SerializationException) {
        throw IOException(NOT_THERE, e)
    }

    private fun fields(vararg fields: Pair<String, Any>): String = apiJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            for ((name, value) in fields) put(
                name,
                when (value) {
                    is Boolean -> JsonPrimitive(value)
                    is Number -> JsonPrimitive(value)
                    else -> JsonPrimitive(value.toString())
                },
            )
        },
    )

    /** Written out, because [apiJson] leaves out what is null. Here, no countries means all of them, and has to be said. */
    private fun body(limits: SendLimits) = """{"countries":${limits.countries?.let { apiJson.encodeToString(it) }},""" +
        """"maxParts":${limits.maxParts},"ratePerMinute":${limits.ratePerMinute},"ratePerDay":${limits.ratePerDay}}"""

    private companion object {
        const val DELETE_MESSAGES = "delete-messages"
        const val NOT_THERE = "The admin page isn't at this address. It has its own port, usually 9001 (8088 if the app is from before version 1.8.0), and has to be on in the gateway app under Connect."
    }
}
