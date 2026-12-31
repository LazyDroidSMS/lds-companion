package io.github.jpbaking.smsgateway.companion.api

import java.io.IOException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody

// What the gateway's two APIs have in common: how to reach them, and what can go wrong on the way.

/** Where one of the two APIs is, and what it takes to be let in. */
@Serializable
data class GatewayConfig(
    /** Normalized, without a trailing slash or `/api/v1`. */
    val baseUrl: String,
    /** An API key, or an admin key for the admin API. */
    val apiKey: String,
    /** SHA-256 fingerprint of a self-signed gateway certificate to trust, or null. */
    val pinnedSha256: String? = null,
    /** Optional Cloudflare Access service-token credentials. Both must be set to send them. */
    val accessClientId: String? = null,
    val accessClientSecret: String? = null,
) {
    /** Without the secrets, in case it ends up in a log. */
    override fun toString() = "GatewayConfig($baseUrl)"
}

/** The gateway answered with an error status. */
class ApiException(val code: Int, message: String, val accessRefused: Boolean = false) : IOException(message)

fun Throwable.isCertificateProblem(): Boolean =
    generateSequence(this) { it.cause }.any { it is CertificateException || it is SSLException && it.message.orEmpty().contains("certificate", true) }

/** The HTTP side of a client: certificates, Cloudflare Access and error messages. The key is up to the client. */
internal class Connection(private val config: GatewayConfig) {
    val http: OkHttpClient = Tls.apply(
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // The gateway never redirects. Following one would send the key and any Access
            // headers (custom headers, which OkHttp keeps across hosts) to wherever the redirect points.
            .followRedirects(false)
            .followSslRedirects(false),
        config.pinnedSha256,
    ).build()

    /** The address of something in the API. Every part of [path] stays one part, whatever is in it. */
    fun url(vararg path: String): HttpUrl.Builder =
        config.baseUrl.toHttpUrl().newBuilder().addPathSegment("api").addPathSegment("v1").apply { path.forEach(::addPathSegment) }

    fun request(path: String): Request.Builder = request((config.baseUrl + path).toHttpUrl())

    fun request(url: HttpUrl): Request.Builder = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .apply {
            val id = config.accessClientId?.trim()?.takeIf { it.isNotEmpty() }
            val secret = config.accessClientSecret?.trim()?.takeIf { it.isNotEmpty() }
            if (id != null && secret != null) {
                header("CF-Access-Client-Id", id)
                header("CF-Access-Client-Secret", secret)
            }
        }

    /** Reads the body away from the main thread: unless it's short, most of it is still on its way when the headers are here. */
    suspend fun call(req: Request): String = withContext(Dispatchers.IO) {
        http.newCall(req).await().use {
            if (!it.isSuccessful) throw errorFor(it)
            readUpTo(it.body, MAX_BODY_BYTES)
        }
    }
}

internal val JSON_BODY = "application/json; charset=utf-8".toMediaType()

/** Far more than a full page of messages. Without a limit, whatever answers at the address could use up the memory of this phone. */
internal const val MAX_BODY_BYTES = 16L * 1024 * 1024

/** An error only has a sentence to say. */
internal const val MAX_ERROR_BYTES = 64L * 1024

/** All of [body], unless it's longer than [max] bytes. No more than that is ever kept. */
internal fun readUpTo(body: ResponseBody, max: Long): String {
    if (body.contentLength() > max || body.source().request(max + 1)) throw IOException("Response from gateway is too large")
    return body.string()
}

internal fun errorFor(response: Response): ApiException {
    // Only the start of a longer one: the status still counts, and so does what kind of page it is.
    val text = runCatching { response.peekBody(MAX_ERROR_BYTES).string() }.getOrNull().orEmpty()
    val message = runCatching { apiJson.decodeFromString(ErrorBody.serializer(), text).error }.getOrNull()
    if (message == null && isAccessRefusal(response, text)) {
        return ApiException(
            response.code,
            "Cloudflare Access refused the request. Check the Access client ID and secret.",
            accessRefused = true,
        )
    }
    return ApiException(
        response.code,
        message ?: when (response.code) {
            401 -> "The gateway didn't accept the key"
            in 300..399 -> "The address answered with a redirect, so it isn't the gateway itself. " +
                "Enter the gateway's own URL."
            404 -> "Not found"
            else -> "The gateway answered ${response.code}"
        },
    )
}

private fun isAccessRefusal(response: Response, bodyText: String): Boolean {
    if (response.code in 300..399) {
        return response.header("Location").orEmpty().contains("cloudflareaccess.com", ignoreCase = true)
    }
    if (response.code == 403) {
        val contentType = response.header("Content-Type").orEmpty()
        if (contentType.contains("json", ignoreCase = true)) return false
        return contentType.contains("html", ignoreCase = true) || bodyText.isNotBlank()
    }
    return false
}

internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            cont.resume(response) { _, r, _ -> r.close() }
        }

        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { cancel() }
}
