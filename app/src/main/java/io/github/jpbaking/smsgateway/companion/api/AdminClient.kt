package io.github.jpbaking.smsgateway.companion.api

import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.RequestBody.Companion.toRequestBody

/** Talks to the admin port of a gateway (see the gateway's docs/admin-api.md). Fails with an [IOException] whose message is for people. */
class AdminClient(val config: GatewayConfig) {
    private val connection = Connection(config)

    suspend fun status(): AdminStatus = get("status")
    suspend fun settings(): AdminSettings = get("settings")
    suspend fun keys(): List<ApiKey> = get("keys")
    suspend fun webhooks(): List<Webhook> = get("webhooks")
    suspend fun statistics(range: String): Statistics = get("stats?range=$range")
    suspend fun tunnelLog(): List<String> = get<TunnelLog>("tunnel/log").lines

    suspend fun start(): AdminStatus = read(send("POST", "start"))
    suspend fun stop(): AdminStatus = read(send("POST", "stop"))
    suspend fun backUp(): AdminStatus = read(send("POST", "backup"))
    suspend fun checkForUpdate(): AdminStatus = read(send("POST", "update/check"))
    suspend fun installUpdate(): AdminStatus = read(send("POST", "update/install"))

    /** Only what is in [changes], by the names of [AdminSettings] and `tunnelToken`. */
    suspend fun change(vararg changes: Pair<String, Any>): AdminSettings = read(send("PATCH", "settings", fields(*changes)))

    suspend fun createKey(name: String, scopes: List<String>): ApiKey = read(send("POST", "keys", apiJson.encodeToString(NewApiKey(name, scopes))))
    suspend fun switchKey(id: String, on: Boolean): ApiKey = read(send("PATCH", "keys/$id", fields("enabled" to on)))
    suspend fun setScopes(id: String, scopes: List<String>): ApiKey = read(send("PATCH", "keys/$id", """{"scopes":${apiJson.encodeToString(scopes)}}"""))
    suspend fun regenerateKey(id: String): ApiKey = read(send("POST", "keys/$id/regenerate"))
    suspend fun revokeKey(id: String) { send("DELETE", "keys/$id") }

    suspend fun addWebhook(webhook: NewWebhook): Webhook = read(send("POST", "webhooks", apiJson.encodeToString(webhook)))
    suspend fun switchWebhook(id: String, on: Boolean): Webhook = read(send("PATCH", "webhooks/$id", fields("enabled" to on)))
    suspend fun deleteWebhook(id: String) { send("DELETE", "webhooks/$id") }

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

    private fun request(path: String) = connection.request("/api/v1/$path").header("Authorization", "Bearer ${config.apiKey}")

    private suspend inline fun <reified T> get(path: String): T = read(connection.call(request(path).build()))

    private suspend fun send(method: String, path: String, body: String = ""): String =
        connection.call(request(path).method(method, body.toRequestBody(JSON_BODY)).build())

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

    private companion object {
        const val NOT_THERE = "The admin page isn't at this address. It has its own port, usually 8088, and has to be on in the gateway app under Connect."
    }
}
