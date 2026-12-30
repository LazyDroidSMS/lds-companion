package io.github.jpbaking.smsgateway.companion.api

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object GatewayUrl {
    private const val ADMIN_PORT = "9001"
    private const val ADMIN_HTTPS_PORT = "9444"

    /** Where the admin page is if the messages are at the usual port. The first two are from before LazyDroidSMS 1.8.0. */
    private val ADMIN_PORTS = mapOf("8080" to "8088", "8443" to "8444", "9000" to ADMIN_PORT, "9443" to ADMIN_HTTPS_PORT)
    private val HTTPS_PORT = Regex(":\\d*44[34]$")
    private val ipv4 = Regex("""^(\d{1,3}\.){3}\d{1,3}(:\d+)?(/.*)?$""")

    /**
     * Cleans up what was typed into the gateway URL box: trims it, drops a trailing `/` or
     * `/api/v1`, and adds a scheme when there is none (`http://` for an IP address, which is how
     * the gateway serves the LAN by default, unless the port is one for HTTPS, and `https://` for
     * anything else, such as a tunnel host name). Returns null when nothing usable is left.
     */
    fun normalize(input: String): String? {
        // The admin page puts the name of the open page behind a #.
        var url = input.trim().substringBefore('#')
        if (url.isEmpty()) return null
        if (!url.contains("://")) {
            val plain = (ipv4.matches(url) || url.startsWith("localhost")) && !HTTPS_PORT.containsMatchIn(url.substringBefore('/'))
            url = (if (plain) "http://" else "https://") + url
        }
        url = url.trimEnd('/')
        if (url.endsWith("/api/v1")) url = url.removeSuffix("/api/v1").trimEnd('/')
        val scheme = url.substringBefore("://").lowercase()
        if (scheme != "http" && scheme != "https") return null
        val rest = url.substringAfter("://")
        if (rest.isEmpty() || rest.startsWith("/")) return null
        // Nothing could ask an address that the HTTP client can't read.
        return "$scheme://$rest".takeIf { it.toHttpUrlOrNull() != null }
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
        if (!normalized.startsWith("http://")) return false
        val authority = normalized.removePrefix("http://").substringBefore('/')
        val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
        return host != "localhost" && host != "[::1]" && !host.startsWith("127.")
    }
}
