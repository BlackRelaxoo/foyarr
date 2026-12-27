package io.github.blackrelaxoo.foyarr.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A Jellyfin server address as the person typed it, normalised to a base URL without trailing
 * slash. `example.com` becomes `https://example.com`, `http://192.0.2.1:8096/jellyfin/` becomes
 * `http://192.0.2.1:8096/jellyfin`.
 */
@JvmInline
value class ServerAddress private constructor(val baseUrl: HttpUrl) {

    val host: String get() = baseUrl.host

    /** Resolves a server path such as `System/Info/Public` against the base URL. */
    fun resolve(path: String): HttpUrl =
        baseUrl.newBuilder().addPathSegments(path.trimStart('/')).build()

    override fun toString(): String = baseUrl.toString()

    companion object {
        fun parse(input: String): ServerAddress? {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
            val url = withScheme.toHttpUrlOrNull() ?: return null
            if (url.host.isEmpty()) return null
            val segments = url.pathSegments.filter { it.isNotEmpty() }
            val base = url.newBuilder()
                .query(null)
                .fragment(null)
                .username("")
                .password("")
                .encodedPath("/")
                .apply { segments.forEach { addPathSegment(it) } }
                .build()
            return ServerAddress(base)
        }

        fun of(url: HttpUrl): ServerAddress = requireNotNull(parse(url.toString())) { "Invalid server URL" }
    }
}
