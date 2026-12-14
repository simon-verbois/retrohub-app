package ovh.verbois.retrohub.api

/**
 * Normalizes what the player types: "retrohub.example.org" becomes "https://retrohub.example.org".
 * Plain HTTP is only accepted when the player writes it explicitly (local test server).
 */
object ServerAddress {
    fun normalize(input: String): String? {
        var value = input.trim().trimEnd('/')
        if (value.isEmpty() || value.any { it.isWhitespace() }) return null
        if (!value.contains("://")) value = "https://$value"
        val scheme = value.substringBefore("://").lowercase()
        if (scheme != "https" && scheme != "http") return null
        var rest = value.substringAfter("://")
        // RetroHub is served at the root: the address of a site page or of the API is reduced to it.
        rest = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = rest.substringBefore('/').substringBefore(':')
        if (host.isEmpty() || host.startsWith('.') || host.endsWith('.')) return null
        return "$scheme://$rest"
    }

    /** A relative server address ("/api/v1/...") becomes absolute. */
    fun resolve(server: String, url: String): String = when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("/") -> server.trimEnd('/') + url
        else -> server.trimEnd('/') + "/" + url
    }
}
