package io.github.jpbaking.smsgateway.companion.api

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object GatewayUrl {
    private const val ADMIN_PORT = "9001"
    private const val ADMIN_HTTPS_PORT = "9444"

    /** Where the admin page is if the messages are at the usual port. The first two are from before LazyDroidSMS 1.8.0. */
    private val ADMIN_PORTS = mapOf("8080" to "8088", "8443" to "8444", "9000" to ADMIN_PORT, "9443" to ADMIN_HTTPS_PORT)
    private val HTTPS_PORT = Regex(":\\d*44[34]$")
    private val ipv4 = Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d+)?(/.*)?$""")
    private val SLASHES = setOf('/', '\\')
    private val localhost = Regex("""^localhost(:\d+)?(/.*)?$""", RegexOption.IGNORE_CASE)
    private val loopback = Regex("""^127(\.(25[0-5]|2[0-4]\d|1?\d?\d)){3}$""")

    /**
     * Cleans up what was typed into the gateway URL box: trims it, drops a query, a trailing `/` or
     * `/api/v1`, and adds a scheme when there is none (`http://` for an IP address, which is how
     * the gateway serves the LAN by default, unless the port is one for HTTPS, and `https://` for
     * anything else, such as a tunnel host name). Returns null when nothing usable is left, and for
     * an address with a user name or password: it can look like another one.
     */
    fun normalize(input: String): String? {
        // The admin page puts the name of the open page behind a #.
        var url = input.trim().substringBefore('#').substringBefore('?')
        if (url.isEmpty()) return null
        if (!url.contains("://")) {
            val plain = (ipv4.matches(url) || localhost.matches(url)) && !HTTPS_PORT.containsMatchIn(url.substringBefore('/'))
            url = (if (plain) "http://" else "https://") + url
        }
        // The HTTP client would skip any more slashes, and take what follows for the host.
        if (url.substringAfter("://").firstOrNull() in SLASHES) return null
        // Nothing could ask an address that the HTTP client can't read.
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        val path = parsed.encodedPath.trimEnd('/').removeSuffix("/api/v1").trimEnd('/')
        return parsed.newBuilder().encodedPath("/").build().toString().trimEnd('/') + path
    }

    /** Where the admin page of a gateway on the local network probably is. A tunnel has another name for it, which nobody can guess. */
    fun guessAdmin(gateway: String): String? {
        val host = Regex("^(https?)://([0-9.]+|localhost)(?::(\\d+))?$").find(gateway) ?: return null
        val (scheme, name, port) = host.destructured
        return "$scheme://$name:" + (ADMIN_PORTS[port] ?: if (scheme == "https") ADMIN_HTTPS_PORT else ADMIN_PORT)
    }

    /**
     * True for a normalized `http://` URL to anything but this phone itself: the API key and every
     * message then cross the network unencrypted.
     */
    fun isUnencrypted(normalized: String): Boolean {
        val url = normalized.toHttpUrlOrNull() ?: return false
        return url.scheme == "http" && !isLoopbackHost(url.host)
    }

    /** Not every name that starts with `127.` or `localhost` is this phone. */
    private fun isLoopbackHost(host: String): Boolean = host == "localhost" || host == "::1" || loopback.matches(host)
}
