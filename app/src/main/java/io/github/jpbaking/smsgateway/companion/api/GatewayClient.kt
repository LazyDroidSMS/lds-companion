package io.github.jpbaking.smsgateway.companion.api

import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources

/** What the event stream reports, in order. */
sealed interface StreamSignal {
    data object Open : StreamSignal
    data class Event(val id: String?, val type: String?, val data: String) : StreamSignal
}

class GatewayClient(val config: GatewayConfig) {
    private val connection = Connection(config)

    // The gateway pings every 30 s, so a stream silent for much longer than that is dead.
    private val streamHttp: OkHttpClient = connection.http.newBuilder()
        .readTimeout(75, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun request(path: String) = connection.request(path).header("X-API-Key", config.apiKey)

    suspend fun health(): Health = apiJson.decodeFromString(Health.serializer(), connection.call(request("/health").build()))

    suspend fun sims(): List<Sim> =
        apiJson.decodeFromString(ListSerializer(Sim.serializer()), connection.call(request("/api/v1/sims").build()))

    suspend fun messages(limit: Int, offset: Int): MessagePage =
        apiJson.decodeFromString(
            MessagePage.serializer(),
            connection.call(request("/api/v1/messages?limit=$limit&offset=$offset").build()),
        )

    suspend fun send(body: SendRequest): Message {
        val json = apiJson.encodeToString(SendRequest.serializer(), body)
        val req = request("/api/v1/messages").post(json.toRequestBody(JSON_BODY)).build()
        return apiJson.decodeFromString(Message.serializer(), connection.call(req))
    }

    /**
     * The gateway's event stream. Completes when the gateway closes it, and fails with
     * [ApiException] for an error status (404 while the stream is turned off on the gateway) or
     * an [IOException] when the connection drops.
     */
    fun events(lastEventId: Long?): Flow<StreamSignal> = callbackFlow {
        val req = request("/api/v1/events")
            .header("Accept", "text/event-stream")
            .apply { if (lastEventId != null) header("Last-Event-ID", lastEventId.toString()) }
            .build()
        val listener = object : EventSourceListener() {
            override fun onOpen(eventSource: EventSource, response: Response) {
                trySendBlocking(StreamSignal.Open)
            }

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                // Waits while the buffer is full. A dropped event would be a text that never shows up, as later ones move the last id on.
                trySendBlocking(StreamSignal.Event(id, type, data))
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val error = when {
                    response != null && !response.isSuccessful -> errorFor(response)
                    t != null -> t
                    response != null -> IOException("Not an event stream (${response.header("Content-Type")})")
                    else -> IOException("Event stream failed")
                }
                close(error)
            }
        }
        val source = EventSources.createFactory(streamHttp).newEventSource(req, listener)
        awaitClose { source.cancel() }
    }.buffer(MAX_WAITING_EVENTS)

    companion object {
        /** So many events can wait to be shown. Then the gateway has to wait. */
        private const val MAX_WAITING_EVENTS = 256

        /**
         * The certificate at [baseUrl], if neither Android nor the user trusts it yet. Asked before anything else, and without the key.
         * [pinned] is the fingerprint that the user has trusted before.
         */
        suspend fun strangeCertificate(baseUrl: String, pinned: String?): X509Certificate? {
            if (!baseUrl.startsWith("https://")) return null
            try {
                withContext(Dispatchers.IO) {
                    val client = Tls.apply(OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).followRedirects(false), pinned).build()
                    client.newCall(Request.Builder().url("$baseUrl/health").build()).await().close()
                }
                return null
            } catch (e: IOException) {
                if (!e.isCertificateProblem()) throw e
            }
            return fetchCertificate(baseUrl)
        }

        /**
         * Connects to [baseUrl] without checking its certificate, only to read the certificate,
         * so the user can compare its fingerprint with the gateway's and choose to trust it.
         */
        suspend fun fetchCertificate(baseUrl: String): X509Certificate {
            val inspect = Tls.InspectOnly()
            val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(inspect), SecureRandom()) }
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .sslSocketFactory(context.socketFactory, inspect)
                .hostnameVerifier { _, _ -> true }
                .build()
            withContext(Dispatchers.IO) { client.newCall(Request.Builder().url("$baseUrl/health").build()).await().close() }
            return inspect.presented
                ?: throw IOException("The gateway didn't present a certificate. Is the URL https://?")
        }
    }
}
